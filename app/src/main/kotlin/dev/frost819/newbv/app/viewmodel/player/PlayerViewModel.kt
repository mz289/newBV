package dev.frost819.newbv.app.viewmodel.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.VideoInfoRepository
import dev.frost819.newbv.app.entity.player.ChapterMark
import dev.frost819.newbv.app.entity.player.VideoAspectRatio
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.sponsorblock.PendingSponsorSkip
import dev.frost819.newbv.app.sponsorblock.SponsorBlockApi
import dev.frost819.newbv.app.sponsorblock.SponsorBlockCategoryStyle
import dev.frost819.newbv.app.sponsorblock.SponsorSegment
import dev.frost819.newbv.app.sponsorblock.buildSponsorBlockProgressMarks
import dev.frost819.newbv.app.ui.action.player.MediaProfileSettingAction
import dev.frost819.newbv.app.ui.component.settings.displayName
import dev.frost819.newbv.app.ui.state.player.MediaProfileState
import dev.frost819.newbv.app.ui.state.player.PlaybackGuide
import dev.frost819.newbv.app.ui.state.player.PlayerState
import dev.frost819.newbv.app.ui.state.player.PlayerUiEffect
import dev.frost819.newbv.app.ui.state.player.PlayerUiState
import dev.frost819.newbv.app.ui.state.player.SeekerState
import dev.frost819.newbv.app.util.PlaybackCandidate
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.app.util.VideoCapabilityProvider
import dev.frost819.newbv.app.util.VideoDecodeProfile
import dev.frost819.newbv.app.util.collectCodecs
import dev.frost819.newbv.app.util.findTrack
import dev.frost819.newbv.app.util.orderQualities
import dev.frost819.newbv.app.util.pickDecodableProfile
import dev.frost819.newbv.app.util.toPlaybackLoadErrorMessage
import dev.frost819.newbv.app.util.trackMatchesCodec
import dev.frost819.newbv.app.viewmodel.common.rethrowUnlessTimeout
import dev.frost819.newbv.biliapi.entity.DashVideo
import dev.frost819.newbv.biliapi.entity.PlayData
import dev.frost819.newbv.biliapi.entity.video.VideoPage
import dev.frost819.newbv.biliapi.repositories.AuthRepository
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.ActionAfterPlay
import dev.frost819.newbv.data.datastore.Audio
import dev.frost819.newbv.data.datastore.Prefs
import dev.frost819.newbv.data.datastore.Resolution
import dev.frost819.newbv.data.datastore.SkipPolicy
import dev.frost819.newbv.data.datastore.VideoCodec
import dev.frost819.newbv.player.CdnClassify
import dev.frost819.newbv.player.VideoPlayerListener
import dev.frost819.newbv.player.VideoPlayerOptions
import dev.frost819.newbv.player.impl.exo.ExoMediaPlayer
import dev.frost819.newbv.player.impl.exo.ExoPlayerFactory
import dev.frost819.newbv.player.isNetworkError
import dev.frost819.newbv.player.racing.CdnRacingRegistry
import dev.frost819.newbv.player.toPlaybackErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val PLAYER_ACTION_TIMEOUT_MS = 10_000L

/** 同时观看人数刷新间隔（cid 就绪后周期轮询）。 */
private const val ONLINE_WATCH_REFRESH_MS = 60_000L
/** PGC 会员专享剧集的试看提示。 */
private const val PGC_PREVIEW_TIP = "该剧集为大会员专享内容，当前为试看片段，开通大会员后可观看完整剧集"

/** 充电专属视频的试看提示。 */
private const val CHARGE_PREVIEW_TIP = "该视频为充电专属内容，当前为试看片段，开通充电后可观看完整视频"

/** UGC 付费视频的通用试看提示。 */
private const val PAID_PREVIEW_TIP = "视频需付费，当前为试看片段"

/**
 * 音频解码失败时的回退顺序。
 *
 * 只回退 AAC 三档：Dolby Atmos / Hi-Res 的高码率压缩帧才是设备解码器输入缓冲
 * 溢出的来源（实测 32KB），换画质或视频编码都无效。
 */
private val AUDIO_FALLBACK_ORDER = listOf(Audio.A192K, Audio.A132K, Audio.A64K)

/**
 * 播放器主 ViewModel。
 *
 * 管理视频播放器生命周期、URL 解析与播放、进度同步、心跳上报、
 * 播放结束动作、上下集切换。
 *
 * 不管理弹幕播放器（由 [DanmakuViewModel] 管理）和字幕（由 [SubtitleViewModel] 管理），
 * 但会通过 UI 层协调与它们同步。
 *
 * @param videoPlayRepository 播放数据仓库（URL、弹幕、字幕、蒙版、心跳、缩略图）
 * @param videoInfoRepository 视频信息共享仓库（分集列表、详情）
 * @param authRepository 鉴权仓库（会话凭证）
 * @param favoriteRepository 视频收藏仓库
 * @param sponsorBlockApi SponsorBlock 片段查询 API（BilibiliSponsorBlock 社区服务器）
 * @param exoPlayerFactory ExoPlayer 工厂
 * @param videoCapabilityProvider 设备视频解码能力查询器（选流时过滤超能力组合）
 * @param cdnRacingRegistry CDN 换宿注册表（主机池/熔断状态与播放侧成败回报）
 */
@HiltViewModel
class PlayerViewModel
    @Inject
    constructor(
        private val videoPlayRepository: VideoPlayRepository,
        val videoInfoRepository: VideoInfoRepository,
        private val authRepository: AuthRepository,
        private val exoPlayerFactory: ExoPlayerFactory,
        private val videoCapabilityProvider: VideoCapabilityProvider,
        private val favoriteRepository: FavoriteRepository,
        private val sponsorBlockApi: SponsorBlockApi,
        private val cdnRacingRegistry: CdnRacingRegistry,
    ) : ViewModel() {
        private val logger = Loggers.get("PlayerViewModel")

        /** 视频播放器实例，供 Compose `AndroidView` 绑定。 */
        var videoPlayer: ExoMediaPlayer? by mutableStateOf(null)
            private set

        /**
         * 本播放会话是否已完成首次加载（视频详情、弹幕、播放地址）。
         *
         * 播放页被详情/UP 主空间覆盖后再返回时，页面会重新组合，但 ViewModel 与播放器仍然存活，
         * 据此跳过重复加载，避免从头播放。
         */
        var isSessionStarted: Boolean = false
            private set

        /** 标记播放会话已完成首次加载，见 [isSessionStarted]。 */
        fun markSessionStarted() {
            isSessionStarted = true
        }

        private var playData: PlayData? = null

        /** 投屏接收的直链媒体（非空时走外部媒体播放链路）。 */
        private var externalMediaUrl: String? = null

        /** 直链媒体是否指向 B 站 CDN（决定播放请求是否附带 B 站 Referer/UA）。 */
        private var externalBilibiliMedia: Boolean = false

        /** 本次播放已尝试过的「画质|编码」组合，用于解码回退去重与终止。 */
        private val attemptedDecodeProfiles = mutableSetOf<String>()

        /** 本次播放已尝试过的音轨，用于音频解码回退去重与终止。 */
        private val attemptedAudioFallbacks = mutableSetOf<Audio>()

        /** 当前视频轨道的 CDN 候选（官方过滤后的顺序，原始 URL 为最终兜底）。 */
        private var videoCdnCandidates: List<String> = emptyList()

        /** 当前音频轨道的 CDN 候选。 */
        private var audioCdnCandidates: List<String> = emptyList()

        /** 运行时 CDN 回退已尝试到的候选下标。 */
        private var cdnFallbackIndex = 0

        private val detachedWorkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _uiState = MutableStateFlow(PlayerUiState())
        val uiState = _uiState.asStateFlow()

        private val _seekerState = MutableStateFlow(SeekerState())
        val seekerState = _seekerState.asStateFlow()

        /** 当前视频共享状态（交互 + 历史）。 */
        val videoSharedState = videoInfoRepository.videoSharedState

        private val _uiEffect = MutableSharedFlow<PlayerUiEffect>()
        val uiEffect = _uiEffect.asSharedFlow()

        /**
         * 切换视频时发出的事件流。
         *
         * UI 层（[VideoPlayerScreen]）收集此流，在切换视频时协调
         * [DanmakuViewModel] 和 [SubtitleViewModel] 的重载。
         */
        private val _videoSwitchEvent = MutableSharedFlow<VideoSwitchEvent>(extraBufferCapacity = 1)
        val videoSwitchEvent = _videoSwitchEvent.asSharedFlow()

        private var seekerUpdateJob: Job? = null
        private var debugInfoUpdateJob: Job? = null
        private var heartbeatJob: Job? = null
        private var loadVideoJob: Job? = null
        private var backToStartCountdownJob: Job? = null
        private var playNextCountdownJob: Job? = null
        private var shortcutTipJob: Job? = null
        private var previewTipCountdownJob: Job? = null
        private var onlineWatchJob: Job? = null
        private var sponsorBlockTipJob: Job? = null
        private var chapterLoadJob: Job? = null

        // ===== SponsorBlock =====

        /** 当前视频的社区片段（BilibiliSponsorBlock 社区服务器，按 BVID 查询）。 */
        private var sponsorSegments: List<SponsorSegment> = emptyList()

        /** 本次播放已处理（自动跳过/确认跳过）的片段，不再重复触发。 */
        private val handledSponsorSegmentIds = mutableSetOf<String>()

        /** 用户按返回键忽略的片段；移出片段区间后恢复，再次进入会重新提示。 */
        private val dismissedSponsorSegmentIds = mutableSetOf<String>()

        /**
         * 切换视频事件。
         *
         * @param aid 新视频 AV 号
         * @param cid 新视频 CID
         */
        data class VideoSwitchEvent(
            val aid: Long,
            val cid: Long,
        )

        private val videoPlayerListener =
            object : VideoPlayerListener {
                override fun onError(error: Exception) {
                    logger.info { "onError: $error" }
                    // 仅网络类错误换 CDN 有意义：解码 / 音频管线错误换源地址不会改善，
                    // 直接进入错误态（音频回退由 onAudioDecodeUnsupported 单独处理）
                    if (Prefs.autoSelectCdn && error.isNetworkError() && tryNextCdnFallback()) return
                    // 其余错误进入错误态
                    failPlayback(error.toPlaybackErrorMessage())
                }

                override fun onVideoDecodeUnsupported() {
                    logger.info {
                        "onVideoDecodeUnsupported: qn=${_uiState.value.mediaProfileState.qualityId}, " +
                            "codec=${_uiState.value.mediaProfileState.videoCodec}"
                    }
                    viewModelScope.launch { handleDecodeUnsupported() }
                }

                override fun onAudioDecodeUnsupported() {
                    logger.info {
                        "onAudioDecodeUnsupported: audio=${_uiState.value.mediaProfileState.audio}, " +
                            "codec=${_uiState.value.mediaProfileState.videoCodec}"
                    }
                    viewModelScope.launch { handleAudioUnsupported() }
                }

                override fun onReady() {
                    logger.info { "onReady" }
                    // 起播成功回报给竞速注册表：重置当前主机的连续失败计数
                    videoCdnCandidates.getOrNull(cdnFallbackIndex)?.let(cdnRacingRegistry::notePlaybackSuccess)
                    _uiState.update { it.copy(playerState = PlayerState.Ready) }
                    updatePlaySpeed(forceUpdate = true)
                    startSeekerUpdater()
                    startDebugInfoUpdater()
                }

                override fun onPlay() {
                    logger.info { "onPlay" }
                    _uiState.update { it.copy(playerState = PlayerState.Playing, isBuffering = false) }
                    if (_uiState.value.lastPlayed > 0) {
                        seekToLastPlayed()
                        _uiState.update { it.copy(lastPlayed = 0) }
                    }
                }

                override fun onPause() {
                    logger.info { "onPause" }
                    // 出错后 ExoPlayer 会紧跟着回调 isPlaying=false，不能把错误态覆盖成暂停态
                    if (_uiState.value.playerState is PlayerState.Error) return
                    _uiState.update { it.copy(playerState = PlayerState.Paused) }
                }

                override fun onBuffering() {
                    logger.info { "onBuffering" }
                    _uiState.update { it.copy(isBuffering = true) }
                }

                override fun onEnd() {
                    logger.info { "onEnd" }
                    stopSeekerUpdater()
                    stopDebugInfoUpdater()
                    // BUFFERING→ENDED 之间没有 READY，isBuffering 必须在此回收，
                    // 否则播放结束后 PlayStateTips 永远显示转圈（它只看 isBuffering）
                    _uiState.update { it.copy(playerState = PlayerState.Ended, isBuffering = false) }
                    viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.PlayEnded) }
                }
            }

        /**
         * 初始化播放器状态。
         *
         * @param aid 视频 AV 号
         * @param cid 视频 CID
         * @param epid 番剧分集 ID（UGC 为 null）
         * @param title 视频标题
         * @param lastPlayed 上次播放位置（秒）
         * @param authorMid UP 主 mid
         * @param authorName UP 主名称
         */
        fun init(
            aid: Long,
            cid: Long,
            epid: Int?,
            title: String,
            lastPlayed: Int,
            authorMid: Long = 0,
            authorName: String,
        ) {
            _uiState.update {
                it.copy(
                    aid = aid,
                    cid = cid,
                    epid = epid.takeIf { it != null && it != 0 },
                    title = title,
                    lastPlayed = lastPlayed,
                    authorMid = authorMid,
                    authorName = authorName,
                    // 按用户偏好重置媒体格式，避免沿用上一个视频的画质/编码
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = Prefs.defaultQuality.code,
                            videoCodec = Prefs.defaultVideoCodec,
                            audio = Prefs.defaultAudio,
                        ),
                )
            }

            // 同时观看人数观察者：监听 cid 变化即时拉取，就绪后周期刷新
            startOnlineWatchingObserver()

            // SponsorBlock 片段观察者：详情就绪（拿到 BVID）后拉取片段
            startSponsorBlockObserver()

            // 章节观察者：cid 就绪后拉取该分 P 的章节看点
            startChapterObserver()
        }

        /**
         * 初始化为外部直链媒体播放（投屏接收的非站内视频）。
         *
         * 外部媒体无站内身份（aid/cid = 0），弹幕、字幕、历史、心跳、
         * 相关视频均不适用；播放地址由 [playExternalMedia] 直接交给播放器。
         *
         * @param mediaUrl 媒体直链
         * @param title 标题（投屏元数据或 URL 兜底）
         * @param lastPlayed 起播位置（秒，投屏续播）
         * @param isBilibiliMedia 直链是否指向 B 站 CDN
         */
        fun initExternalMedia(
            mediaUrl: String,
            title: String,
            lastPlayed: Int,
            isBilibiliMedia: Boolean,
        ) {
            externalMediaUrl = mediaUrl
            externalBilibiliMedia = isBilibiliMedia
            _uiState.update {
                it.copy(
                    aid = 0,
                    cid = 0,
                    epid = null,
                    title = title,
                    lastPlayed = lastPlayed,
                    authorMid = 0,
                    authorName = "",
                    mediaProfileState = MediaProfileState(),
                    availableQuality = emptyMap(),
                    availableVideoCodec = emptyList(),
                    availableAudio = emptyList(),
                    isExternalMedia = true,
                )
            }
        }

        /**
         * 加载视频详情（相关视频、历史进度等）。
         *
         * 视频列表由详情页在导航前通过 [VideoInfoRepository] 填充。
         * 若播放器直接打开（无详情页上下文），列表为空，仅加载详情用于相关视频和历史。
         *
         * 未指定 cid 时恢复当前视频的历史分 P，否则保留明确选择的分 P。
         * 仅当最终 cid 与该视频的历史 cid 一致时应用断点进度。
         *
         * @param aid 视频 AV 号
         */
        suspend fun loadVideoDetail(
            aid: Long,
            bvid: String = "",
        ) {
            videoInfoRepository.loadVideoDetail(aid, Prefs.apiType, bvid)
            val detail = videoInfoRepository.videoDetail.value
            // 仅采纳属于当前视频的历史，避免误用其它 aid 的进度
            val matched = videoInfoRepository.videoSharedState.value?.takeIf { it.aid == aid }
            val historyCid = matched?.lastPlayedCid ?: 0L
            val historyTime = matched?.lastPlayedTime ?: 0

            _uiState.update { state ->
                val targetCid =
                    when {
                        // 已指定分 P：保留（点击指定分 P 进入时必须播放所选分 P）
                        state.cid != 0L -> state.cid
                        // 未指定且存在历史：恢复到上次看的分 P
                        historyCid != 0L -> historyCid
                        // 无历史：使用详情默认（第一个）分 P
                        else -> detail?.cid ?: state.cid
                    }
                state.copy(
                    cid = targetCid,
                    // 仅当目标就是历史分 P（且未看完）时才应用断点进度
                    lastPlayed = if (targetCid == historyCid && historyTime > 0) historyTime else 0,
                    authorMid = detail?.author?.mid ?: state.authorMid,
                    authorName = detail?.author?.name ?: state.authorName,
                )
            }
        }

        /**
         * 启动同时观看人数观察者（[init] 时启动，随播放器会话存续）。
         *
         * 响应式监听 uiState 的 cid 变化：cid 就绪（直进时详情返回、
         * init 携带有效 cid、播放器内切集）时立即拉取，之后按
         * [ONLINE_WATCH_REFRESH_MS] 周期刷新。
         * [collectLatest] 保证切集瞬间取消旧 cid 的在途请求与等待。
         * 每轮循环读取实时 uiState，防御 cid 中途失效的边界情况。
         * 请求失败静默忽略（保留现有文案），绝不影响播放（参考 blbl 降级策略）。
         */
        private fun startOnlineWatchingObserver() {
            onlineWatchJob?.cancel()
            onlineWatchJob =
                viewModelScope.launch {
                    _uiState
                        .map { it.cid }
                        .filter { it > 0L }
                        .distinctUntilChanged()
                        .collectLatest {
                            while (isActive) {
                                val state = _uiState.value
                                if (state.cid > 0L && state.aid > 0L) {
                                    fetchOnlineWatching(state)
                                }
                                delay(ONLINE_WATCH_REFRESH_MS)
                            }
                        }
                }
        }

        /**
         * 拉取一次同时观看人数并更新 uiState。
         *
         * @param state 当前 UI 状态（提供 aid/cid）
         */
        private suspend fun fetchOnlineWatching(state: PlayerUiState) {
            runCatching {
                withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                    videoInfoRepository.getOnlineWatchingText(
                        aid = state.aid,
                        cid = state.cid,
                        preferApiType = Prefs.apiType,
                    )
                }
            }.onSuccess { text ->
                if (text != null) _uiState.update { it.copy(onlineWatching = text) }
            }.onFailure { error ->
                error.rethrowUnlessTimeout()
                logger.error(error) { "Failed to fetch online watching count" }
            }
        }

        /** 停止同时观看人数观察者。 */
        private fun stopOnlineWatchingPolling() {
            onlineWatchJob?.cancel()
            onlineWatchJob = null
        }

        // ===== SponsorBlock（片段跳过） =====

        /**
         * 启动 SponsorBlock 片段观察者（[init] 时启动，随播放器会话存续）。
         *
         * 响应式监听视频详情的 BVID 变化：详情就绪（拿到 BVID）后拉取社区片段并
         * 更新进度条色块。切集时详情重载会触发重新拉取；直进播放器时详情在
         * [loadVideoDetail] 完成后才就绪，同样能覆盖。
         *
         * 详情归属校验（详情 aid 与当前 aid 一致）防止切集瞬间
         * 旧详情的 BVID 拉出新视频的片段。
         */
        private fun startSponsorBlockObserver() {
            viewModelScope.launch {
                videoInfoRepository.videoDetail
                    .map { detail ->
                        val state = _uiState.value
                        detail
                            ?.bvid
                            .orEmpty()
                            .takeIf { bvid ->
                                bvid.isNotEmpty() &&
                                    !state.isExternalMedia &&
                                    state.aid > 0L &&
                                    detail?.aid == state.aid
                            }.orEmpty()
                    }.distinctUntilChanged()
                    .collectLatest { bvid ->
                        // 片段状态随视频重置
                        handledSponsorSegmentIds.clear()
                        dismissedSponsorSegmentIds.clear()
                        _uiState.update { it.copy(pendingSponsorSkip = null, sponsorBlockTip = null) }

                        sponsorSegments = loadSponsorSegments(bvid)
                        _uiState.update {
                            it.copy(sponsorBlockMarks = buildSponsorBlockProgressMarks(sponsorSegments))
                        }
                        if (sponsorSegments.isNotEmpty()) {
                            logger.info { "SponsorBlock loaded ${sponsorSegments.size} segments for $bvid" }
                        } else {
                            // 空结果与"没跑查询"区分开，便于排查服务不可达/无片段
                            logger.info { "SponsorBlock: no segments for $bvid" }
                        }
                    }
            }
        }

        /**
         * 拉取当前视频的社区片段。
         *
         * 总开关关闭或 BVID 缺失（番剧等）时返回空列表；
         * 网络失败由 API 层兜底为空列表，绝不影响播放。
         *
         * @param bvid 视频 BV 号，空串表示不查询
         */
        private suspend fun loadSponsorSegments(bvid: String): List<SponsorSegment> {
            if (!Prefs.sponsorBlockEnabled || bvid.isEmpty()) return emptyList()
            return runCatching {
                withTimeout(PLAYER_ACTION_TIMEOUT_MS) { sponsorBlockApi.getSegments(bvid) }
            }.onFailure { error ->
                error.rethrowUnlessTimeout()
                logger.warn { "Failed to load sponsor segments: $error" }
            }.getOrDefault(emptyList())
        }

        /**
         * 检测当前播放位置是否落入需处理的片段（seeker 更新循环内每 100ms 调用）。
         *
         * - 待确认片段：离开片段窗口后自动清除提示
         * - 策略为自动跳过：seek 到片段结束并短暂提示
         * - 策略为手动确认：显示提示，等待确认键/返回键
         *
         * 仅在播放中检测（暂停/缓冲/出错/结束时不动），且位置超过
         * [PlayerConstants.SPONSOR_BLOCK_MIN_ACTIVATION_MS] 才激活，
         * 避免起播瞬间误触发。
         */
        private fun checkSponsorBlockSegments() {
            if (!Prefs.sponsorBlockEnabled || sponsorSegments.isEmpty()) return
            val player = videoPlayer ?: return
            val state = _uiState.value
            if (state.isExternalMedia || state.playerState != PlayerState.Playing) return
            val positionMs = player.currentPosition.coerceAtLeast(0L)

            // 已忽略的片段移出区间后恢复可提示状态
            dismissedSponsorSegmentIds.removeAll { id ->
                sponsorSegments.firstOrNull { it.id == id }?.contains(positionMs) != true
            }

            state.pendingSponsorSkip?.let { pending ->
                if (positionMs !in pending.startPositionMs..<pending.targetPositionMs) {
                    _uiState.update { it.copy(pendingSponsorSkip = null, sponsorBlockTip = null) }
                }
                return
            }

            if (positionMs < PlayerConstants.SPONSOR_BLOCK_MIN_ACTIVATION_MS) return

            val segment =
                sponsorSegments.firstOrNull {
                    it.contains(positionMs) &&
                        it.id !in handledSponsorSegmentIds &&
                        it.id !in dismissedSponsorSegmentIds
                } ?: return

            when (Prefs.sponsorBlockPolicy(segment.category)) {
                SkipPolicy.Auto -> {
                    handledSponsorSegmentIds += segment.id
                    logger.info {
                        "SponsorBlock auto skip ${segment.category} " +
                            "[${segment.startMs}-${segment.endMs}] at $positionMs"
                    }
                    seekToTime(segment.endMs)
                    showSponsorBlockTip("已跳过${SponsorBlockCategoryStyle.displayName(segment.category)}片段")
                }

                SkipPolicy.Prompt -> {
                    _uiState.update {
                        it.copy(
                            pendingSponsorSkip =
                                PendingSponsorSkip(
                                    segmentId = segment.id,
                                    startPositionMs = segment.startMs,
                                    targetPositionMs = segment.endMs,
                                    category = segment.category,
                                ),
                            sponsorBlockTip =
                                "发现${SponsorBlockCategoryStyle.displayName(segment.category)}片段，按 OK 键跳过",
                        )
                    }
                }

                SkipPolicy.Disabled -> Unit
            }
        }

        /**
         * 显示 SponsorBlock 提示并自动消退；新提示覆盖旧提示并重新计时。
         */
        private fun showSponsorBlockTip(text: String) {
            sponsorBlockTipJob?.cancel()
            _uiState.update { it.copy(sponsorBlockTip = text, pendingSponsorSkip = null) }
            sponsorBlockTipJob =
                viewModelScope.launch {
                    delay(PlayerConstants.SPONSOR_BLOCK_TIP_DURATION_MS)
                    _uiState.update { it.copy(sponsorBlockTip = null) }
                }
        }

        /** 确认跳过当前待确认片段（确认键触发；无待确认片段时为空操作）。 */
        fun confirmSponsorSkip() {
            val pending = _uiState.value.pendingSponsorSkip ?: return
            handledSponsorSegmentIds += pending.segmentId
            logger.info { "SponsorBlock manual skip ${pending.category} to ${pending.targetPositionMs}" }
            seekToTime(pending.targetPositionMs)
            showSponsorBlockTip("已跳过片段")
        }

        /** 忽略当前待确认片段（返回键触发）；再次进入片段会重新提示。 */
        fun dismissSponsorSkip() {
            val pending = _uiState.value.pendingSponsorSkip ?: return
            dismissedSponsorSegmentIds += pending.segmentId
            _uiState.update { it.copy(pendingSponsorSkip = null, sponsorBlockTip = null) }
        }

        // ===== 章节（view_points 看点） =====

        /**
         * 启动章节观察者（[init] 时启动，随播放器会话存续）。
         *
         * 响应式监听 uiState 的 cid 变化：cid 就绪（直进时详情返回、init 携带有效
         * cid、播放器内切集/切 P）时拉取该分 P 的章节列表。
         * [collectLatest] 保证切换瞬间取消旧 cid 的在途请求。
         * 请求失败静默兜底为空列表，绝不影响播放。
         */
        private fun startChapterObserver() {
            chapterLoadJob?.cancel()
            chapterLoadJob =
                viewModelScope.launch {
                    _uiState
                        .map { it.cid }
                        .filter { it > 0L }
                        .distinctUntilChanged()
                        .collectLatest { cid ->
                            val state = _uiState.value
                            // 章节状态随视频/分 P 重置
                            _uiState.update { it.copy(chapterMarks = emptyList()) }
                            if (state.isExternalMedia || state.aid <= 0L) return@collectLatest
                            val marks = loadChapterMarks(state.aid, cid)
                            _uiState.update { it.copy(chapterMarks = marks) }
                            if (marks.isNotEmpty()) {
                                logger.info { "Chapters loaded ${marks.size} for cid=$cid" }
                            }
                        }
                }
        }

        /**
         * 拉取章节列表并换算为毫秒标记。
         *
         * @param aid 视频 AV 号
         * @param cid 视频 CID（章节按分 P 独立）
         */
        private suspend fun loadChapterMarks(
            aid: Long,
            cid: Long,
        ): List<ChapterMark> =
            runCatching {
                withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                    videoPlayRepository
                        .getViewPoints(aid, cid)
                        .map { point ->
                            ChapterMark(
                                startMs = (point.from * 1000).toLong(),
                                endMs = (point.to * 1000).toLong(),
                                title = point.content,
                            )
                        }.sortedBy { it.startMs }
                }
            }.onFailure { error ->
                error.rethrowUnlessTimeout()
                logger.warn { "Failed to load chapters: $error" }
            }.getOrDefault(emptyList())

        /**
         * 初始化视频播放器实例。
         *
         * 根据 Prefs 中的 API 类型设置 User-Agent 和 Referer，
         * 创建 ExoPlayer 并绑定事件监听器。
         */
        fun initVideoPlayer(context: Context) {
            if (videoPlayer != null) return
            val apiType = Prefs.apiType
            // 外部直链：B 站 CDN 链接需要 B 站 Referer 防盗链，其余用通用 UA
            val userAgent =
                if (_uiState.value.isExternalMedia) {
                    if (externalBilibiliMedia) {
                        PlayerConstants.WEB_USER_AGENT
                    } else {
                        "Mozilla/5.0"
                    }
                } else {
                    PlayerConstants.getUserAgent(apiType)
                }
            val referer =
                if (_uiState.value.isExternalMedia) {
                    PlayerConstants.WEB_REFERER.takeIf { externalBilibiliMedia }
                } else {
                    PlayerConstants.getReferer(apiType)
                }
            val options =
                VideoPlayerOptions(
                    userAgent = userAgent,
                    referer = referer,
                    enableSoftwareVideoDecoder = Prefs.enableSoftwareVideoDecoder,
                    cdnRacingEnabled = Prefs.autoSelectCdn,
                    loudnessNormalize = Prefs.loudnessNormalize,
                )

            val newPlayer = exoPlayerFactory.create(context.applicationContext, options)
            newPlayer.setPlayerEventListener(videoPlayerListener)
            newPlayer.setLoudnessNormalizeEnabled(Prefs.loudnessNormalize)
            videoPlayer = newPlayer
            _uiState.update { it.copy(loudnessNormalize = Prefs.loudnessNormalize) }

            val initialSpeed = Prefs.defaultPlaySpeed.speed
            _uiState.update { it.copy(playSpeed = initialSpeed) }
            newPlayer.speed = initialSpeed
        }

        /** 释放播放器资源，同步进度到 B 站。 */
        fun detachPlayer() {
            syncProgress(scope = detachedWorkScope, isDetaching = true)
            videoPlayer?.release()
            videoPlayer = null
            stopSeekerUpdater()
            stopDebugInfoUpdater()
            stopOnlineWatchingPolling()
        }

        /** 播放/暂停切换。 */
        fun togglePlayPause() {
            val player = videoPlayer ?: return
            if (player.isPlaying) {
                player.pause()
            } else {
                player.start()
            }
        }

        /** 暂停视频，不改变其它播放器设置。 */
        fun pausePlayback() {
            if (videoPlayer?.isPlaying == true) videoPlayer?.pause()
        }

        /** 恢复视频播放。 */
        fun resumePlayback() {
            if (videoPlayer?.isPlaying != true) videoPlayer?.start()
        }

        /**
         * 切换音量均衡（响度归一）并持久化。
         *
         * 运行中即时生效：处理器常驻音频链，仅切换内部透传标志，无需重建播放器。
         *
         * @param enabled 是否开启
         */
        fun setLoudnessNormalize(enabled: Boolean) {
            Prefs.loudnessNormalize = enabled
            videoPlayer?.setLoudnessNormalizeEnabled(enabled)
            _uiState.update { it.copy(loudnessNormalize = enabled) }
        }

        /** 切换当前视频点赞状态，并同步详情页。 */
        fun toggleVideoLike() {
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val current =
                videoInfoRepository.videoSharedState.value
                    ?.takeIf { it.aid == aid }
                    ?.liked ?: false
            viewModelScope.launch {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        videoInfoRepository.setVideoLiked(aid = aid, like = !current)
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to toggle video like: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("点赞失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 为当前视频投一枚硬币，并同步详情页。 */
        fun sendVideoCoin() {
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            viewModelScope.launch {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        videoInfoRepository.sendVideoCoin(aid = aid)
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to send video coin: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("投币失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 收藏当前视频到默认收藏夹，并同步详情页。 */
        fun toggleVideoFavorite() {
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val current =
                videoInfoRepository.videoSharedState.value
                    ?.takeIf { it.aid == aid }
                    ?.favorited ?: false
            viewModelScope.launch {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        val folders =
                            favoriteRepository.getAllFavoriteFolderMetadataList(
                                mid = authRepository.mid ?: error("未登录"),
                                rid = aid,
                                preferApiType = Prefs.apiType,
                            )
                        val selected = folders.filter { it.videoInThisFav }.map { it.id }
                        val defaultFolder = folders.firstOrNull { it.title == "默认收藏夹" }?.id
                        if (current) {
                            favoriteRepository.updateVideoToFavoriteFolder(
                                aid = aid,
                                addMediaIds = emptyList(),
                                delMediaIds = selected,
                                preferApiType = Prefs.apiType,
                            )
                        } else {
                            favoriteRepository.updateVideoToFavoriteFolder(
                                aid = aid,
                                addMediaIds = listOfNotNull(defaultFolder),
                                delMediaIds = emptyList(),
                                preferApiType = Prefs.apiType,
                            )
                        }
                    }
                }.onSuccess {
                    videoInfoRepository.updateVideoActionState(aid = aid, favorited = !current)
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to toggle video favorite: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("收藏失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 执行当前视频一键三连，并同步详情页。 */
        fun oneClickTripleAction() {
            val aid = _uiState.value.aid.takeIf { it > 0L } ?: return
            val bvid = videoInfoRepository.videoDetail.value?.bvid
            viewModelScope.launch {
                runCatching {
                    withTimeout(PLAYER_ACTION_TIMEOUT_MS) {
                        videoInfoRepository.sendOneClickTriple(aid = aid, bvid = bvid)
                    }
                }.onSuccess { _ ->
                    _uiEffect.emit(PlayerUiEffect.ShowToast("一键三连"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to send one-click triple action: aid=$aid" }
                    _uiEffect.emit(PlayerUiEffect.ShowToast("一键三连失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /** 跳转到指定位置（毫秒）。 */
        fun seekToTime(time: Long) {
            videoPlayer?.seekTo(time)
            _seekerState.update { it.copy(currentTime = time) }
        }

        /** 回到开头。 */
        fun backToStart() {
            backToStartCountdownJob?.cancel()
            _uiState.update { it.copy(showBackToStart = false) }
            videoPlayer?.seekTo(0)
        }

        /** 立即播放下一集。 */
        fun playNextNow() {
            playNextCountdownJob?.cancel()
            _uiState.update { it.copy(showSkipToNextEp = false) }
            val target = findNextPlayTarget()
            if (target != null) {
                playNextTarget(target)
            } else {
                showShortcutTip("没有下一集")
            }
        }

        /** 立即播放上一集。 */
        fun playPreviousNow() {
            playNextCountdownJob?.cancel()
            _uiState.update { it.copy(showSkipToNextEp = false) }
            val target = findPreviousPlayTarget()
            if (target != null) {
                playNextTarget(target)
            } else {
                showShortcutTip("没有上一集")
            }
        }

        /**
         * 显示快捷键提示；新的提示会覆盖旧提示并重新计时。
         *
         * @param key 触发按键的显示名（如 "A"、"MENU"），为 null 时仅显示文本。
         */
        fun showShortcutTip(
            text: String,
            key: String? = null,
        ) {
            shortcutTipJob?.cancel()
            _uiState.update { it.copy(shortcutTipText = text, shortcutTipKey = key) }
            shortcutTipJob =
                viewModelScope.launch {
                    delay(PlayerConstants.PLAYER_TIP_DURATION_MS)
                    _uiState.update { it.copy(shortcutTipText = null, shortcutTipKey = null) }
                }
        }

        /** 取消自动播放下一集。 */
        fun cancelPlayNext() {
            playNextCountdownJob?.cancel()
            _uiState.update { it.copy(showSkipToNextEp = false) }
        }

        /**
         * 播放结束后的统一入口。
         *
         * 循环模式回到开头，否则根据 [Prefs.actionAfterPlay] 决定后续动作。
         */
        fun onPlaybackEnded() {
            // 重播/切集时允许片段重新触发（循环回到开头需要再次跳过）
            handledSponsorSegmentIds.clear()
            dismissedSponsorSegmentIds.clear()
            if (_uiState.value.isLooping) {
                backToStart()
            } else {
                checkAndPlayNext()
            }
        }

        /**
         * 播放结束后的检查逻辑。
         *
         * 根据 Prefs.actionAfterPlay 决定：暂停 / 播放下一集 / 退出 / 播放相关视频。
         */
        fun checkAndPlayNext() {
            when (Prefs.actionAfterPlay) {
                ActionAfterPlay.Pause -> return
                ActionAfterPlay.Exit -> {
                    viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.FinishActivity) }
                    return
                }
                ActionAfterPlay.PlayRelated -> {
                    val firstRelated = videoInfoRepository.relatedVideos.value.firstOrNull()
                    if (firstRelated != null) {
                        startNextEpisodeCountdown(
                            NextPlayTarget.VideoItem(
                                VideoListItem(
                                    aid = firstRelated.aid,
                                    cid = firstRelated.cid,
                                    title = firstRelated.title,
                                ),
                            ),
                        )
                        return
                    }
                }
                ActionAfterPlay.PlayNext -> { /* 继续执行 */ }
            }

            val nextTarget = findNextPlayTarget()
            if (nextTarget != null) {
                startNextEpisodeCountdown(nextTarget)
            } else {
                viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.FinishActivity) }
            }
        }

        /**
         * 切换播放视频。
         *
         * 同步旧视频进度，更新 UI 状态，重新加载资源。
         * 通过 [videoSwitchEvent] 通知 UI 层协调弹幕/字幕重载。
         */
        fun playNewVideo(newVideo: VideoListItem) {
            videoPlayer?.pause()

            val state = _uiState.value
            val shouldUpdateDetail = state.aid != newVideo.aid
            val shouldUpdateList = videoInfoRepository.videoList.value.none { it.aid == newVideo.aid }

            syncProgress(viewModelScope)

            // 清空旧视频状态，防止新视频加载失败时残留旧数据
            playData = null
            stopSeekerUpdater()
            stopDebugInfoUpdater()
            handledSponsorSegmentIds.clear()
            dismissedSponsorSegmentIds.clear()
            sponsorBlockTipJob?.cancel()

            _uiState.update {
                it.copy(
                    aid = newVideo.aid,
                    cid = newVideo.cid,
                    epid = newVideo.epid,
                    title = newVideo.title,
                    // 作者信息立即取列表项携带值（相关视频卡片已有），详情加载完成后以详情为准覆盖；
                    // 缺失时置空而不是沿用，避免 UP 主页仍指向上一个视频的 UP 主
                    authorMid = newVideo.authorMid ?: 0L,
                    authorName = newVideo.authorName.orEmpty(),
                    lastPlayed = 0,
                    isBuffering = true,
                    playerState = PlayerState.Ready,
                    videoShot = null,
                    availableQuality = emptyMap(),
                    availableVideoCodec = emptyList(),
                    availableAudio = emptyList(),
                    onlineWatching = "",
                    previewTipText = null,
                    showSkipToNextEp = false,
                    showBackToStart = false,
                    shortcutTipText = null,
                    shortcutTipKey = null,
                    pendingSponsorSkip = null,
                    sponsorBlockTip = null,
                    chapterMarks = emptyList(),
                    mediaProfileState =
                        MediaProfileState(
                            qualityId = Prefs.defaultQuality.code,
                            videoCodec = Prefs.defaultVideoCodec,
                            audio = Prefs.defaultAudio,
                        ),
                )
            }
            resetFallbackState()

            // 通知 UI 层重载弹幕/字幕（非阻塞，避免卡住 playNewVideo）
            viewModelScope.launch { _videoSwitchEvent.emit(VideoSwitchEvent(newVideo.aid, newVideo.cid)) }

            // 异步加载详情 + 历史进度（不阻塞 playVideoWithResources）
            if (shouldUpdateDetail) {
                viewModelScope.launch {
                    videoInfoRepository.loadVideoDetail(newVideo.aid, Prefs.apiType)
                    val detail = videoInfoRepository.videoDetail.value?.takeIf { it.aid == newVideo.aid }
                    // 仅当历史 cid 与当前播放 cid 一致时才应用断点续播
                    val sharedState = videoInfoRepository.videoSharedState.value
                    val historyCid = sharedState?.lastPlayedCid ?: 0L
                    val historyTime = sharedState?.lastPlayedTime ?: 0
                    _uiState.update { state ->
                        // 快速连续切换时，过期视频的详情不得覆盖当前视频的状态
                        if (state.aid != newVideo.aid) return@update state
                        state.copy(
                            lastPlayed =
                                if (historyCid == newVideo.cid && historyTime > 0) {
                                    historyTime
                                } else {
                                    state.lastPlayed
                                },
                            // 详情中的作者信息最权威，覆盖列表项携带的初值
                            authorMid = detail?.author?.mid ?: state.authorMid,
                            authorName = detail?.author?.name ?: state.authorName,
                        )
                    }
                }
            }
            if (shouldUpdateList) {
                videoInfoRepository.updateVideoList(listOf(newVideo))
            }

            loadVideoWithResources()
        }

        /** 发送心跳（进度上报）。 */
        fun trySendHeartbeat() {
            syncProgress(scope = viewModelScope, updateLocal = false)
        }

        /**
         * 加载视频资源并开始播放。
         *
         * 并行加载：播放地址 + 弹幕 + 字幕 + 蒙版 + 缩略图 + 分 P。
         */
        fun loadVideoWithResources() {
            val state = _uiState.value
            val aid = state.aid
            val cid = state.cid
            val epid = state.epid

            // 进入加载即置缓冲态：从首帧组合到 ExoPlayer prepare()（STATE_BUFFERING 回调）
            // 之间隔着详情/弹幕/字幕/playurl 多次串行网络请求，若沿用初始 isBuffering=false，
            // 该窗口会命中 PlayStateTips 的暂停图标分支（!isPlaying && !isBuffering && !isError），
            // 表现为起播前先“卡”在暂停态一两秒。与 playNewVideo/切档路径的预置行为对齐。
            // 失败路径由 catch / failPlayback 统一回收 isBuffering = false，不会卡加载圈。
            _uiState.update { it.copy(isBuffering = true) }

            loadVideoJob?.cancel()
            loadVideoJob =
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        resolveUrlsAndPlay(aid, cid, epid ?: 0)
                        launch { updateVideoShot() }
                        launch { updateVideoPages() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.error(e) { "Loading video data error: $e" }
                        val message = e.toPlaybackLoadErrorMessage()
                        _uiState.update {
                            it.copy(
                                playerState = PlayerState.Error(message, classifyPlaybackGuide(message)),
                                isBuffering = false,
                            )
                        }
                    }
                }
        }

        /**
         * 播放外部直链媒体（外部媒体链路，不走 URL 解析）。
         *
         * 须在 [initVideoPlayer] 之后调用；断点续播由 onPlay 监听器
         * 依据 [PlayerUiState.lastPlayed] 统一处理。
         */
        fun playExternalMedia() {
            val url = externalMediaUrl ?: return
            // 与 loadVideoWithResources 同理：prepare() 前的网络/装载窗口预置缓冲态
            _uiState.update { it.copy(isBuffering = true) }
            loadVideoJob?.cancel()
            loadVideoJob =
                viewModelScope.launch {
                    executePlayback(MediaUrls(url, null))
                }
        }

        /** 更新播放速度。 */
        fun updatePlaySpeed(
            speed: Float? = null,
            forceUpdate: Boolean = false,
        ) {
            val currentSpeed = _uiState.value.playSpeed
            val targetSpeed = speed ?: currentSpeed
            if (!forceUpdate && currentSpeed == targetSpeed) return
            _uiState.update { it.copy(playSpeed = targetSpeed) }
            videoPlayer?.speed = targetSpeed
        }

        /** 更新宽高比。 */
        fun updateVideoAspectRatio(ratio: VideoAspectRatio) {
            _uiState.update { it.copy(aspectRatio = ratio) }
        }

        /** 切换循环播放。 */
        fun toggleLoop() {
            _uiState.update { it.copy(isLooping = !it.isLooping) }
        }

        /**
         * 更新媒体格式（画质/编码/音轨）。
         *
         * 如果当前正在播放，会暂停、重新解析 URL、恢复进度后继续播放。
         */
        fun updateMediaProfile(action: MediaProfileSettingAction) {
            val old = _uiState.value.mediaProfileState
            val new =
                when (action) {
                    is MediaProfileSettingAction.SetQuality -> old.copy(qualityId = action.qualityId)
                    is MediaProfileSettingAction.SetVideoCodec -> old.copy(videoCodec = action.codec)
                    is MediaProfileSettingAction.SetAudio -> old.copy(audio = action.audio)
                }
            if (old == new) return

            // 用户手动切换，重置回退状态，避免误判为「已尝试」
            resetFallbackState()

            // 同步刷新该画质下的可用编码列表（编码菜单随画质联动）
            _uiState.update {
                it.copy(
                    mediaProfileState = new,
                    availableVideoCodec = codecsFor(new.qualityId),
                )
            }

            videoPlayer?.let { player ->
                // resolveMediaUrls 在开启自动选源时会做测速（挂起），需放入协程
                viewModelScope.launch {
                    player.pause()
                    val currentPosition = player.currentPosition
                    // 切换期间清掉旧错误态：否则错误浮层会盖住新的加载状态，看起来像点了没反应
                    _uiState.update { it.copy(playerState = PlayerState.Ready, isBuffering = true) }
                    val mediaUrls = resolveMediaUrls(new.qualityId, new.videoCodec, new.audio)
                    if (mediaUrls == null) {
                        failPlayback("视频源解析失败，请稍后重试")
                        return@launch
                    }
                    replayMedia(mediaUrls, currentPosition)
                }
            }
        }

        // ── 解码回退 ──────────────────────────────────────────────

        /**
         * 清除回退状态（切集 / 手动切换媒体格式时调用）。
         *
         * 视频编码回退与音轨回退都按「一次播放意图」计数，换片或换档后应重新获得机会。
         */
        private fun resetFallbackState() {
            attemptedDecodeProfiles.clear()
            attemptedAudioFallbacks.clear()
        }

        /**
         * 用新的媒体地址在指定位置续播。
         *
         * @param urls 重新解析出的视频 / 音频地址
         * @param position 续播位置（毫秒），0 表示从头播放
         */
        private fun replayMedia(
            urls: MediaUrls,
            position: Long,
        ) {
            val player = videoPlayer ?: return
            player.pause()
            player.playUrl(urls.videoUrl, urls.audioUrl)
            player.prepare()
            if (position > 0) player.seekTo(position)
            player.start()
        }

        /**
         * 处理「当前编码本机解码不了」：按候选顺序回退到下一个未尝试的组合并重播。
         *
         * 每次回退 toast 提示用户；候选组合（画质 × 编码）被穷尽后上报播放错误。
         * 由于每个组合只会被尝试一次（[attemptedDecodeProfiles] 去重），
         * 而候选空间有限，循环必然终止，无需额外次数上限。
         */
        private suspend fun handleDecodeUnsupported() {
            val state = _uiState.value
            val current = state.mediaProfileState
            attemptedDecodeProfiles.add(profileKey(current.qualityId, current.videoCodec))

            val next = nextDecodeCandidate(current)
            if (next == null) {
                failPlayback("解码器不支持该视频")
                return
            }

            val qualityName = Resolution.fromCode(next.quality).displayName
            val codecName = next.codec.displayName
            _uiEffect.emit(PlayerUiEffect.ShowToast("当前编码不受支持，正在回退到 $qualityName · $codecName"))

            val urls = resolveMediaUrls(next.quality, next.codec, current.audio)
            val player =
                videoPlayer ?: run {
                    failPlayback("播放器未初始化")
                    return
                }
            if (urls == null) {
                failPlayback("视频源解析失败")
                return
            }

            val position = player.currentPosition
            _uiState.update {
                it.copy(
                    mediaProfileState =
                        it.mediaProfileState.copy(
                            qualityId = next.quality,
                            videoCodec = next.codec,
                        ),
                    availableVideoCodec = codecsFor(next.quality),
                    isBuffering = true,
                )
            }
            replayMedia(urls, position)
        }

        /**
         * 处理「当前音轨本机解码不了」：回退到下一档未尝试的 AAC 音轨并从原位置续播。
         *
         * 触发来源是 [VideoPlayerListener.onAudioDecodeUnsupported]，典型场景是
         * Dolby Atmos / Hi-Res 的压缩帧超出设备解码器输入缓冲。每个音轨只会被尝试一次
         * （[attemptedAudioFallbacks] 去重），候选穷尽后上报播放错误。
         */
        private suspend fun handleAudioUnsupported() {
            val current = _uiState.value.mediaProfileState
            attemptedAudioFallbacks.add(current.audio)

            val next =
                nextAudioCandidate(current.audio) ?: run {
                    failPlayback("音频解码失败，请在播放器菜单中切换音轨")
                    return
                }
            val player =
                videoPlayer ?: run {
                    failPlayback("播放器未初始化")
                    return
                }
            val urls = resolveMediaUrls(current.qualityId, current.videoCodec, next)
            if (urls == null) {
                failPlayback("视频源解析失败")
                return
            }

            _uiEffect.emit(PlayerUiEffect.ShowToast("当前音轨解码失败，已切换到 ${next.displayName}"))
            val position = player.currentPosition
            _uiState.update {
                it.copy(
                    mediaProfileState = it.mediaProfileState.copy(audio = next),
                    isBuffering = true,
                )
            }
            replayMedia(urls, position)
        }

        /**
         * 计算下一个可回退的音轨。
         *
         * 按 [AUDIO_FALLBACK_ORDER] 取第一个「未尝试过且服务端确实提供」的音轨；
         * `availableAudio` 尚未填充时（早期状态）退化为按编码顺序尝试。
         */
        private fun nextAudioCandidate(current: Audio): Audio? {
            val available = _uiState.value.availableAudio
            return AUDIO_FALLBACK_ORDER.firstOrNull { candidate ->
                candidate != current &&
                    candidate !in attemptedAudioFallbacks &&
                    (available.isEmpty() || candidate in available)
            }
        }

        /**
         * 计算下一个可回退的「画质 + 编码」组合。
         *
         * 优先返回本机判定可解码且未尝试过的组合；若能力判定认为全部不可解码，
         * 则退而求其次返回任意未尝试过的组合（能力判定可能因厂商实现而偏差）。
         */
        private fun nextDecodeCandidate(current: MediaProfileState): PlaybackCandidate? {
            val data = playData ?: return null
            val qualities = orderQualities(data.dashVideos.map { it.quality }, Prefs.defaultQuality.code)
            val codecOrder =
                listOf(
                    Prefs.defaultVideoCodec,
                    VideoCodec.HEVC,
                    VideoCodec.AV1,
                    VideoCodec.AVC,
                    VideoCodec.DVH1,
                ).distinct()

            // 按画质序 × 编码序生成候选，排除当前项与已尝试项；
            // requireDecodable=true 时再排除本机判定不可解码的项
            fun filteredCandidates(requireDecodable: Boolean): List<PlaybackCandidate> =
                qualities.flatMap { quality ->
                    val available = codecsFor(quality).toSet()
                    codecOrder
                        .filter { it in available }
                        .mapNotNull { codec ->
                            if (quality == current.qualityId && codec == current.videoCodec) return@mapNotNull null
                            if (profileKey(quality, codec) in attemptedDecodeProfiles) return@mapNotNull null
                            if (requireDecodable) {
                                val track = trackFor(quality, codec) ?: return@mapNotNull null
                                val decodable =
                                    videoCapabilityProvider.isDecodable(
                                        VideoDecodeProfile(
                                            codec = codec,
                                            width = track.width,
                                            height = track.height,
                                            frameRate = track.frameRate.toFloatOrNull(),
                                            codecs = track.codecs,
                                        ),
                                    )
                                if (!decodable) return@mapNotNull null
                            }
                            PlaybackCandidate(quality, codec)
                        }
                }

            return filteredCandidates(requireDecodable = true).firstOrNull()
                ?: filteredCandidates(requireDecodable = false).firstOrNull()
        }

        /** 置播放错误状态。 */
        private fun failPlayback(message: String) {
            _uiState.update {
                it.copy(
                    playerState = PlayerState.Error(message),
                    isBuffering = false,
                )
            }
        }

        /** 「画质|编码」组合键。 */
        private fun profileKey(
            quality: Int,
            codec: VideoCodec,
        ): String = "$quality|${codec.name}"

        // ── 私有方法 ──────────────────────────────────────────────

        private suspend fun resolveUrlsAndPlay(
            aid: Long,
            cid: Long,
            epid: Int = 0,
        ) {
            try {
                val mediaUrls = fetchMediaUrls(aid, cid, epid)
                withContext(Dispatchers.Main) { executePlayback(mediaUrls) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to load media: ${e.message}" }
                throw IllegalStateException(e.message, e)
            }
        }

        private suspend fun fetchMediaUrls(
            aid: Long,
            cid: Long,
            epid: Int,
        ): MediaUrls {
            val config = loadPlaybackConfig(aid, cid, epid)
            return resolveMediaUrls(config.qn, config.codec, config.audio)
                ?: throw IllegalStateException("视频源解析失败")
        }

        private suspend fun loadPlaybackConfig(
            aid: Long,
            cid: Long,
            epid: Int = 0,
        ): PlaybackConfig {
            val apiType = Prefs.apiType
            // PGC 剧集走专用播放通道（epid 分流），会员专享内容才有试看流/明确的权限错误
            val playData =
                videoPlayRepository.getPlayData(
                    aid = aid,
                    cid = cid,
                    preferApiType = apiType,
                    epid = epid,
                )
            this.playData = playData

            // 竞速层播种：playinfo 提到的所有 upgcxcode 主机进入换宿池
            // （PR #31：「Every host a playinfo names becomes a candidate」）
            if (Prefs.autoSelectCdn) {
                playData.dashVideos.forEach { video ->
                    cdnRacingRegistry.learnMediaUrl(video.baseUrl)
                    video.backUrl.forEach(cdnRacingRegistry::learnMediaUrl)
                }
                playData.dashAudios.forEach { audio ->
                    cdnRacingRegistry.learnMediaUrl(audio.baseUrl)
                    audio.backUrl.forEach(cdnRacingRegistry::learnMediaUrl)
                }
                playData.dolby?.let { dolby ->
                    cdnRacingRegistry.learnMediaUrl(dolby.baseUrl)
                    dolby.backUrl.forEach(cdnRacingRegistry::learnMediaUrl)
                }
                playData.flac?.let { flac ->
                    cdnRacingRegistry.learnMediaUrl(flac.baseUrl)
                    flac.backUrl.forEach(cdnRacingRegistry::learnMediaUrl)
                }
            }

            val resolutionMap =
                playData.dashVideos.associate { video ->
                    video.quality to Resolution.fromCode(video.quality).name
                }

            val availableAudioList =
                buildList {
                    addAll(playData.dashAudios.map { Audio.fromCode(it.codecId) })
                    playData.dolby?.let { add(Audio.fromCode(it.codecId)) }
                    playData.flac?.let { add(Audio.fromCode(it.codecId)) }
                }.distinct()

            val requestedQualityId = calculateTargetQuality(resolutionMap.keys, Prefs.defaultQuality.code)
            // 能力感知选流：目标画质优先、逐档降级；同档按编码偏好，取第一个本机可解码的组合
            val candidate = pickProfile(requestedQualityId)
            val targetQualityId = candidate?.quality ?: requestedQualityId
            val availableCodecs = codecsFor(targetQualityId)
            val targetCodec =
                candidate?.codec
                    ?: Prefs.defaultVideoCodec.takeIf { it in availableCodecs }
                    ?: availableCodecs.minByOrNull { it.ordinal }
            val targetAudio = calculateTargetAudio(availableAudioList, Prefs.defaultAudio)

            // 因设备解码能力而降档时提示用户实际使用的组合（服务端缺档不提示）
            decodeFallbackNotice(
                requestedQualityId = requestedQualityId,
                selected = candidate,
                preferredCodec = Prefs.defaultVideoCodec,
                targetQualityCodecs = availableCodecs,
            )?.let { message ->
                viewModelScope.launch { _uiEffect.emit(PlayerUiEffect.ShowToast(message)) }
            }

            _uiState.update {
                it.copy(
                    availableQuality = resolutionMap,
                    availableVideoCodec = availableCodecs,
                    availableAudio = availableAudioList,
                    mediaProfileState =
                        it.mediaProfileState.copy(
                            qualityId = targetQualityId,
                            videoCodec = targetCodec ?: VideoCodec.AVC,
                            audio = targetAudio,
                        ),
                )
            }

            if (playData.needPay) startShowPreviewTipCountdown(previewTipText(_uiState.value))

            return PlaybackConfig(qn = targetQualityId, codec = targetCodec, audio = targetAudio)
        }

        /**
         * 按内容类型确定试看提示文案。
         *
         * PGC 剧集为大会员专享；UGC 按已就绪的视频详情区分充电专属与通用付费，
         * 详情尚未就绪时先显示通用文案，详情到达后由 [startShowPreviewTipCountdown] 修正。
         */
        private fun previewTipText(state: PlayerUiState): String {
            if (state.isPgc) return PGC_PREVIEW_TIP
            val detail = videoInfoRepository.videoDetail.value
            if (detail != null && detail.aid == state.aid && detail.isUpowerExclusive) {
                return CHARGE_PREVIEW_TIP
            }
            return PAID_PREVIEW_TIP
        }

        /**
         * 按接口错误信息归类无播放权限的类型。
         *
         * B 站的权限错误（如“大会员专享限制”“充电专属视频”）
         * 在 Web 与 App 通道均以业务 message 透出，按关键词归类即可稳定覆盖。
         */
        private fun classifyPlaybackGuide(message: String?): PlaybackGuide? {
            val text = message ?: return null
            return when {
                text.contains("充电") -> PlaybackGuide.Charge
                text.contains("大会员") || text.contains("会员") -> PlaybackGuide.Vip
                text.contains("付费") || text.contains("购买") -> PlaybackGuide.Paid
                else -> null
            }
        }

        private fun calculateTargetQuality(
            available: Set<Int>,
            default: Int,
        ): Int {
            if (available.contains(default)) return default
            val sorted = available.sorted()
            return sorted.findLast { it <= default } ?: sorted.firstOrNull() ?: 0
        }

        private fun calculateTargetAudio(
            available: List<Audio>,
            default: Audio,
        ): Audio {
            if (available.contains(default)) return default
            return when {
                default == Audio.ADolbyAtoms && available.contains(Audio.AHiRes) -> Audio.AHiRes
                default == Audio.AHiRes && available.contains(Audio.ADolbyAtoms) -> Audio.ADolbyAtoms
                available.contains(Audio.A192K) -> Audio.A192K
                available.contains(Audio.A132K) -> Audio.A132K
                available.contains(Audio.A64K) -> Audio.A64K
                else -> available.firstOrNull() ?: Audio.A132K
            }
        }

        /** 指定画质下的可用编码（对当前 [playData] 取，空播放数据返回空）。 */
        private fun codecsFor(qualityId: Int): List<VideoCodec> =
            playData?.let { collectCodecs(it, qualityId) } ?: emptyList()

        /** 查找指定画质 + 编码的 DASH 流（对当前 [playData] 取）。 */
        private fun trackFor(
            quality: Int,
            codec: VideoCodec,
        ): DashVideo? = playData?.let { findTrack(it, quality, codec) }

        /** 能力感知选流（对当前 [playData] 取）。 */
        private fun pickProfile(requestedQualityId: Int): PlaybackCandidate? =
            playData?.let {
                pickDecodableProfile(
                    data = it,
                    requestedQualityId = requestedQualityId,
                    preferredCodec = Prefs.defaultVideoCodec,
                    capabilityProvider = videoCapabilityProvider,
                )
            }

        private suspend fun resolveMediaUrls(
            qn: Int? = null,
            codec: VideoCodec? = null,
            audio: Audio? = null,
        ): MediaUrls? {
            val data = playData ?: return null
            val state = _uiState.value
            val targetQn = qn ?: state.mediaProfileState.qualityId
            val targetCodec = codec ?: state.mediaProfileState.videoCodec
            val targetAudio = audio ?: state.mediaProfileState.audio

            // 优先按目标画质 + 目标编码匹配（Web 用 codecs 串，App 退用 codecId），
            // 再退到同画质任意流，最后才全局兜底。
            val foundVideo =
                data.dashVideos.firstOrNull { it.quality == targetQn && trackMatchesCodec(it, targetCodec) }
                    ?: data.dashVideos.firstOrNull { it.quality == targetQn }
                    ?: data.dashVideos.firstOrNull()
                    ?: return null

            val videoUrls = mutableListOf<String?>()
            videoUrls.add(foundVideo.baseUrl)
            videoUrls.addAll(foundVideo.backUrl)

            val audioItem =
                data.dashAudios.find { it.codecId == targetAudio.code }
                    ?: data.dolby.takeIf { it?.codecId == targetAudio.code }
                    ?: data.flac.takeIf { it?.codecId == targetAudio.code }
                    ?: data.dashAudios.minByOrNull { it.codecId }

            val audioUrls = mutableListOf<String>()
            audioItem?.baseUrl?.let { audioUrls.add(it) }
            audioUrls.addAll(audioItem?.backUrl ?: emptyList())

            val videoCandidates = officialCdnCandidates(videoUrls.filterNotNull())
            val audioCandidates = officialCdnCandidates(audioUrls)

            // PR #31 thread-ripper 方案：主机选择由 RacingDataSource 在每个媒体请求上
            // 换宿竞速完成，测量发生在真实下载里。候选保持官方过滤后的顺序
            // （原始 URL 仍是原生回退的最终兜底）；播放成败经注册表回报主机模型。
            videoCdnCandidates = videoCandidates
            audioCdnCandidates = audioCandidates
            cdnFallbackIndex = 0

            val videoUrl = videoCdnCandidates.firstOrNull() ?: return null
            val audioUrl = audioCdnCandidates.firstOrNull()

            _uiState.update { it.copy(videoHeight = foundVideo.height, videoWidth = foundVideo.width) }
            return MediaUrls(videoUrl, audioUrl)
        }

        private fun executePlayback(mediaUrls: MediaUrls) {
            val player =
                videoPlayer ?: run {
                    logger.error { "VideoPlayer is not initialized!" }
                    // 预置的 isBuffering=true 需要有出口：播放器缺失时明确进入错误态，
                    // 避免缓冲圈永久悬挂
                    failPlayback("播放器未初始化")
                    return
                }
            player.playUrl(mediaUrls.videoUrl, mediaUrls.audioUrl)
            player.prepare()
            player.start()
        }

        private suspend fun updateVideoShot() {
            val state = _uiState.value
            runCatching {
                val shot =
                    videoPlayRepository.getVideoShot(
                        aid = state.aid,
                        cid = state.cid,
                        preferApiType = Prefs.apiType,
                    )
                _uiState.update { it.copy(videoShot = shot) }
            }.onFailure { logger.warn { "Load video shot failed: $it" } }
        }

        private suspend fun updateVideoPages() {
            videoInfoRepository.updateUgcPages(Prefs.apiType)
        }

        private fun syncProgress(
            scope: CoroutineScope,
            updateLocal: Boolean = true,
            isDetaching: Boolean = false,
        ) {
            val player = videoPlayer ?: return
            val state = _uiState.value
            // 外部直链媒体无站内身份，历史/心跳上报无意义
            if (state.aid <= 0L || state.cid <= 0L) return
            val currentTime = (player.currentPosition.coerceAtLeast(0) / 1000).toInt()
            val totalTime = (player.duration.coerceAtLeast(0) / 1000).toInt()
            val reportTime =
                if (totalTime > 0 && currentTime >= totalTime) {
                    -1
                } else {
                    currentTime
                }

            if (updateLocal) {
                videoInfoRepository.updateHistory(reportTime, state.cid)
            }

            if (!Prefs.incognitoMode) {
                heartbeatJob?.cancel()
                heartbeatJob =
                    scope.launch(Dispatchers.IO) {
                        try {
                            if (isDetaching) {
                                withTimeout(PlayerConstants.HEARTBEAT_DETACH_TIMEOUT_MS) {
                                    uploadHistory(state, reportTime)
                                }
                            } else {
                                uploadHistory(state, reportTime)
                            }
                        } catch (e: Exception) {
                            logger.warn { "Failed to upload history: $e" }
                        }
                    }
            }
        }

        private suspend fun uploadHistory(
            state: PlayerUiState,
            time: Int,
        ) {
            try {
                val apiType = Prefs.apiType
                videoPlayRepository.sendHeartbeat(
                    aid = state.aid,
                    cid = state.cid,
                    time = time,
                    preferApiType = apiType,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn { "Send heartbeat failed: $e" }
            }
        }

        private fun seekToLastPlayed() {
            // 历史接口和 UiState 以秒保存进度，播放器 seek API 使用毫秒。
            val time = _uiState.value.lastPlayed.toLong() * 1000L
            videoPlayer?.seekTo(time)
            _uiState.update { it.copy(showBackToStart = true) }
            backToStartCountdownJob?.cancel()
            backToStartCountdownJob =
                viewModelScope.launch {
                    delay(PlayerConstants.COUNTDOWN_DURATION_MS)
                    _uiState.update { it.copy(showBackToStart = false) }
                }
        }

        private fun startSeekerUpdater() {
            if (seekerUpdateJob?.isActive == true) return
            seekerUpdateJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        updateSeekerState()
                        checkSponsorBlockSegments()
                        delay(PlayerConstants.SEEKER_UPDATE_INTERVAL_MS)
                    }
                }
        }

        private fun stopSeekerUpdater() {
            seekerUpdateJob?.cancel()
            seekerUpdateJob = null
        }

        /**
         * 启动调试信息轮询（仅 [Prefs.showPlayerDebugInfo] 开启时）。
         *
         * 独立于 seekerUpdater，以 500ms 间隔运行，避免无谓开销。
         */
        private fun startDebugInfoUpdater() {
            if (!Prefs.showPlayerDebugInfo) return
            if (debugInfoUpdateJob?.isActive == true) return
            debugInfoUpdateJob =
                viewModelScope.launch(Dispatchers.Main) {
                    while (isActive) {
                        val player = videoPlayer ?: break
                        _seekerState.update { it.copy(debugInfo = player.debugInfo) }
                        delay(500)
                    }
                }
        }

        private fun stopDebugInfoUpdater() {
            debugInfoUpdateJob?.cancel()
            debugInfoUpdateJob = null
        }

        private fun updateSeekerState() {
            val player = videoPlayer ?: return
            _seekerState.update {
                it.copy(
                    totalDuration = player.duration.coerceAtLeast(0L),
                    currentTime = player.currentPosition.coerceAtLeast(0L),
                    bufferedPercentage = player.bufferedPercentage,
                )
            }
        }

        /**
         * 过滤出官方 CDN 候选地址。
         *
         * 按 [CdnClassify.isP2pUrl] 过滤 P2P / PCDN（mcdn/szbdyd/纯 IP/`os=mcdn` 镜像外壳/
         * 302 系/七牛等），优先使用官方 CDN；若全部被过滤则回退原列表。
         */
        private fun officialCdnCandidates(urls: List<String>): List<String> {
            val filtered = urls.filterNot { CdnClassify.isP2pUrl(it) }
            return filtered.ifEmpty { urls }
        }

        /**
         * 尝试切换到下一个候选 CDN 地址重播。
         *
         * 仅在开启自动选源且仍有未尝试的候选时生效。保留当前播放位置，
         * 切换成功返回 `true`，无候选可用返回 `false`（由调用方上报错误）。
         */
        private fun tryNextCdnFallback(): Boolean {
            val player = videoPlayer ?: return false
            // 把失败回报给竞速注册表：该主机按 STALL 冷却退避，连续失败会逐步拉长冷却时间
            videoCdnCandidates.getOrNull(cdnFallbackIndex)?.let(cdnRacingRegistry::notePlaybackFailure)
            val nextIndex = cdnFallbackIndex + 1
            val videoUrl = videoCdnCandidates.getOrNull(nextIndex) ?: return false
            cdnFallbackIndex = nextIndex
            val audioUrl = audioCdnCandidates.firstOrNull()
            val position = player.currentPosition
            logger.info { "CDN fallback #$nextIndex -> $videoUrl" }
            viewModelScope.launch {
                _uiEffect.emit(PlayerUiEffect.ShowToast("当前播放线路异常，已切换到备用线路"))
            }
            _uiState.update { it.copy(isBuffering = true) }
            player.playUrl(videoUrl, audioUrl)
            player.prepare()
            if (position > 0) player.seekTo(position)
            player.start()
            return true
        }

        private fun findNextPlayTarget(): NextPlayTarget? {
            val state = _uiState.value
            val videoList = videoInfoRepository.videoList.value
            val index = videoList.indexOfFirst { it.aid == state.aid }
            if (index == -1) return null

            val current = videoList.getOrNull(index)
            if (current?.ugcPages?.isNotEmpty() == true) {
                val innerIndex = current.ugcPages.indexOfFirst { it.cid == state.cid }
                if (innerIndex != -1 && innerIndex + 1 < current.ugcPages.size) {
                    return NextPlayTarget.UgcPage(current, current.ugcPages[innerIndex + 1])
                }
            }
            if (index + 1 < videoList.size) return NextPlayTarget.VideoItem(videoList[index + 1])
            return null
        }

        private fun findPreviousPlayTarget(): NextPlayTarget? {
            val state = _uiState.value
            val videoList = videoInfoRepository.videoList.value
            val index = videoList.indexOfFirst { it.aid == state.aid }
            if (index == -1) return null

            val current = videoList.getOrNull(index)
            if (current?.ugcPages?.isNotEmpty() == true) {
                val innerIndex = current.ugcPages.indexOfFirst { it.cid == state.cid }
                if (innerIndex > 0) return NextPlayTarget.UgcPage(current, current.ugcPages[innerIndex - 1])
            }
            if (index > 0) {
                val prev = videoList[index - 1]
                val prevLastPage = prev.ugcPages?.lastOrNull()
                return if (prevLastPage != null) {
                    NextPlayTarget.UgcPage(prev, prevLastPage)
                } else {
                    NextPlayTarget.VideoItem(prev)
                }
            }
            return null
        }

        private fun startNextEpisodeCountdown(target: NextPlayTarget) {
            playNextCountdownJob?.cancel()
            playNextCountdownJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(showSkipToNextEp = true) }
                    delay(PlayerConstants.COUNTDOWN_DURATION_MS)
                    playNextTarget(target)
                    _uiState.update { it.copy(showSkipToNextEp = false) }
                }
        }

        private fun startShowPreviewTipCountdown(initialText: String) {
            previewTipCountdownJob?.cancel()
            previewTipCountdownJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(previewTipText = initialText) }
                    // 充电专属信息随视频详情异步就绪（详情与播放地址并行加载），
                    // 先前展示的通用付费文案在详情确认后修正为充电专属文案
                    if (initialText == PAID_PREVIEW_TIP) {
                        val detail =
                            withTimeoutOrNull(PLAYER_ACTION_TIMEOUT_MS) {
                                videoInfoRepository.videoDetail
                                    .firstOrNull { it != null && it.aid == _uiState.value.aid && it.isUpowerExclusive }
                            }
                        if (detail != null && _uiState.value.previewTipText == PAID_PREVIEW_TIP) {
                            _uiState.update { it.copy(previewTipText = CHARGE_PREVIEW_TIP) }
                        }
                    }
                    delay(PlayerConstants.COUNTDOWN_DURATION_MS)
                    _uiState.update { it.copy(previewTipText = null) }
                }
        }

        private fun playNextTarget(target: NextPlayTarget) {
            when (target) {
                is NextPlayTarget.UgcPage ->
                    playNewVideo(
                        VideoListItem(aid = target.parentVideo.aid, cid = target.page.cid, title = target.title),
                    )
                is NextPlayTarget.VideoItem ->
                    playNewVideo(
                        VideoListItem(
                            aid = target.video.aid,
                            cid = target.video.cid,
                            title = target.title,
                            epid = target.video.epid,
                        ),
                    )
            }
        }

        private sealed interface NextPlayTarget {
            val title: String

            data class UgcPage(
                val parentVideo: VideoListItem,
                val page: VideoPage,
            ) : NextPlayTarget {
                override val title: String = page.title
            }

            data class VideoItem(
                val video: VideoListItem,
            ) : NextPlayTarget {
                override val title: String = video.title
            }
        }

        private data class PlaybackConfig(
            val qn: Int,
            val codec: VideoCodec?,
            val audio: Audio,
        )

        private data class MediaUrls(
            val videoUrl: String,
            val audioUrl: String?,
        )

        override fun onCleared() {
            // 退出页面时才真正释放播放器（进入详情等覆盖页面不会走到这里）
            detachPlayer()
            super.onCleared()
            // 不取消 detachedWorkScope：退出前的最后一次进度上报需要在 VM 清理后继续完成，由超时兜底
        }
    }

/**
 * 生成起播自动选流因设备解码能力受限而降档时的提示文案。
 *
 * 只在「服务端提供、但本机解不了」时提示：
 * - 画质：[requestedQualityId] 取自服务端可用画质，选中画质低于它说明目标画质因能力被放弃；
 * - 编码：偏好编码在选中画质下可选却未被选中，说明是能力限制而非服务端缺档。
 *
 * 服务端本身不提供的画质 / 编码不提示，避免把资源缺失误报成设备限制。
 *
 * @param requestedQualityId 服务端可用且最接近用户偏好的画质（qn）
 * @param selected 能力感知选流选中的组合；null 表示能力判定无可用组合（交由运行时回退提示）
 * @param preferredCodec 用户偏好的编码
 * @param targetQualityCodecs 选中画质下服务端提供的编码
 * @return 提示文案；无需提示时返回 null
 */
internal fun decodeFallbackNotice(
    requestedQualityId: Int,
    selected: PlaybackCandidate?,
    preferredCodec: VideoCodec,
    targetQualityCodecs: List<VideoCodec>,
): String? {
    if (selected == null) return null
    val qualityDowngraded = selected.quality < requestedQualityId
    val codecDowngraded = selected.codec != preferredCodec && preferredCodec in targetQualityCodecs
    if (!qualityDowngraded && !codecDowngraded) return null

    val unsupported =
        buildList {
            if (qualityDowngraded) add(Resolution.fromCode(requestedQualityId).displayName)
            if (codecDowngraded) add(preferredCodec.displayName)
        }
    val actual =
        buildList {
            if (qualityDowngraded) add(Resolution.fromCode(selected.quality).displayName)
            if (codecDowngraded) add(selected.codec.displayName)
        }
    return "当前设备不支持 ${unsupported.joinToString(" · ")}，已切换到 ${actual.joinToString(" · ")}"
}
