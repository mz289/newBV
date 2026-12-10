package dev.frost819.newbv.player.impl.exo

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.sqrt

/**
 * 音量均衡（响度归一）音频处理器。
 *
 * 对齐官方「音量均衡 / 适应人耳的音频响度」：按每段缓冲的 RMS 估计响度，
 * 用平滑增益把不同视频的平均响度拉向目标值（-20 dBFS），并用逐缓冲峰值限幅
 * 避免削波（不产生硬削波失真）。仅处理 16bit PCM；其他编码（如 8bit、浮点）
 * 原样透传，处理器始终挂在音频链上，开关只切换内部透传标志，
 * 因此运行时切换不需要重建 audio sink。
 *
 * 说明：这是轻量级响度均衡（非 EBU R128 全量响度计），目标是把「小声视频」
 * 抬起来、把「大声视频」压下去；不做门限/动态范围压缩的完整实现。
 */
class LoudnessNormalizeProcessor : BaseAudioProcessor() {
    companion object {
        /** 目标平均响度：-20 dBFS（满量程 32768 的约 10%）。 */
        private const val TARGET_RMS = 3276.8

        /** 增益上限（+6 dB）与下限（-12 dB）。 */
        private const val MAX_GAIN = 2.0f
        private const val MIN_GAIN = 0.25f

        /** 峰值上限（满量程的 95%），超出时整体回退增益，避免削波。 */
        private const val PEAK_LIMIT = 31129.6f

        /** 每帧增益向目标靠拢的比例（平滑约几十毫秒，避免可闻抽吸感）。 */
        private const val SMOOTHING = 0.1f

        /** 静音阈值：低于该 RMS 视为静音/底噪，不做增益调整。 */
        private const val SILENCE_RMS = 60.0
    }

    /** 开关：false 时仅透传（处理器仍需在链上，见类注释）。 */
    @Volatile
    var enabled: Boolean = false

    /** 当前平滑增益。 */
    private var gain: Float = 1f

    /** 复用的样本缓冲，避免每个音频缓冲都分配。 */
    private var scratch: ShortArray = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        // 不改变采样率/声道/编码；非 16bit 编码在 queueInput 内透传
        inputAudioFormat

    override fun isActive(): Boolean = true

    override fun onReset() {
        gain = 1f
        scratch = ShortArray(0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size < 2) {
            if (size > 0) inputBuffer.position(inputBuffer.limit())
            return
        }
        val output = replaceOutputBuffer(size)

        if (!enabled || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            // 透传：不改变样本，仅搬运
            output.put(inputBuffer)
            output.flip()
            gain = 1f
            return
        }

        val sampleCount = size / 2
        if (scratch.size < sampleCount) {
            scratch = ShortArray(sampleCount)
        }
        val samples = scratch
        inputBuffer.asShortBuffer().get(samples, 0, sampleCount)
        inputBuffer.position(inputBuffer.limit())

        // 估计本段 RMS 与峰值
        var sum = 0.0
        var peak = 0
        for (i in 0 until sampleCount) {
            val v = samples[i].toInt()
            sum += v.toDouble() * v
            val abs = if (v >= 0) v else -v
            if (abs > peak) peak = abs
        }
        val rms = sqrt(sum / sampleCount)
        if (rms > SILENCE_RMS) {
            val target = (TARGET_RMS / rms).toFloat().coerceIn(MIN_GAIN, MAX_GAIN)
            gain += (target - gain) * SMOOTHING
        }

        // 峰值限幅：本段峰值不得越过 PEAK_LIMIT（必要时整体回退增益）
        var effective = gain
        if (peak > 0 && peak * effective > PEAK_LIMIT) {
            effective = PEAK_LIMIT / peak
        }

        val out = output.asShortBuffer()
        for (i in 0 until sampleCount) {
            val scaled = (samples[i] * effective).toInt().coerceIn(-32768, 32767)
            out.put(scaled.toShort())
        }
        output.position(0)
        output.limit(size)
    }
}
