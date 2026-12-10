package dev.frost819.newbv.player.impl.exo

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [LoudnessNormalizeProcessor] 的单元测试。
 *
 * 覆盖：关闭时透传、开启时对低响度样本增益、峰值限幅不越界、非 16bit 编码透传。
 */
class LoudnessNormalizeProcessorTest {
    private val pcm16Format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)

    private fun bufferOf(samples: ShortArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        buffer.asShortBuffer().put(samples)
        buffer.position(0)
        buffer.limit(samples.size * 2)
        return buffer
    }

    private fun bytesOf(bytes: ByteArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.position(0)
        buffer.limit(bytes.size)
        return buffer
    }

    private fun readAll(processor: LoudnessNormalizeProcessor): ShortArray {
        val output = processor.output
        val shorts = ShortArray(output.remaining() / 2)
        output.asShortBuffer().get(shorts)
        output.position(output.limit())
        return shorts
    }

    @Test
    fun `disabled passes samples through unchanged`() {
        val processor = LoudnessNormalizeProcessor()
        processor.configure(pcm16Format)
        processor.flush()
        processor.enabled = false

        val input = ShortArray(512) { 1234 }
        processor.queueInput(bufferOf(input))
        val output = readAll(processor)

        assertThat(output.toList()).isEqualTo(input.toList())
    }

    @Test
    fun `enabled boosts quiet samples`() {
        val processor = LoudnessNormalizeProcessor()
        processor.configure(pcm16Format)
        processor.flush()
        processor.enabled = true

        // 连续多段低响度样本，让平滑增益收敛
        val input = ShortArray(512) { if (it % 2 == 0) 500 else -500 }
        var output = ShortArray(0)
        repeat(120) {
            processor.queueInput(bufferOf(input))
            output = readAll(processor)
        }

        val inputPeak = 500
        val outputPeak = output.maxOf { kotlin.math.abs(it.toInt()) }
        assertThat(outputPeak).isGreaterThan(inputPeak)
        // 峰值限幅：不超过满量程 95%
        assertThat(outputPeak).isAtMost(31130)
    }

    @Test
    fun `loud samples are limited below full scale`() {
        val processor = LoudnessNormalizeProcessor()
        processor.configure(pcm16Format)
        processor.flush()
        processor.enabled = true

        // 先喂安静段抬高增益，再喂接近满量程的样本，输出不得削波越界
        val quiet = ShortArray(512) { 300 }
        repeat(120) {
            processor.queueInput(bufferOf(quiet))
            readAll(processor)
        }
        val loud = ShortArray(512) { if (it % 2 == 0) 32000 else -32000 }
        processor.queueInput(bufferOf(loud))
        val output = readAll(processor)

        val outputPeak = output.maxOf { kotlin.math.abs(it.toInt()) }
        assertThat(outputPeak).isAtMost(31130)
    }

    @Test
    fun `non 16bit format passes bytes through`() {
        val processor = LoudnessNormalizeProcessor()
        processor.configure(AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_8BIT))
        processor.flush()
        processor.enabled = true

        val input = byteArrayOf(1, 2, 3, 4)
        processor.queueInput(bytesOf(input))
        val output = processor.output
        val actual = ByteArray(output.remaining())
        output.get(actual)
        output.position(output.limit())

        assertThat(actual.toList()).isEqualTo(input.toList())
    }
}
