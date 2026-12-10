package dev.frost819.newbv.app.ui.screen.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import dev.frost819.newbv.app.entity.player.VideoListItem
import dev.frost819.newbv.app.ui.component.comment.CommentDialogMode
import dev.frost819.newbv.app.ui.component.comment.CommentsDialog
import dev.frost819.newbv.app.ui.component.player.VideoInteractionDialog
import dev.frost819.newbv.app.ui.component.player.VideoPlayerController
import dev.frost819.newbv.app.ui.component.rememberDoublePressExit
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.app.ui.component.videocard.isPgc
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.navigation.navigateFromVideoCard
import dev.frost819.newbv.app.ui.navigation.navigateToVideoDetailFromPlayer
import dev.frost819.newbv.app.ui.state.player.PlayerOverlayState
import dev.frost819.newbv.app.ui.state.player.PlayerState
import dev.frost819.newbv.app.util.PlayerConstants
import dev.frost819.newbv.app.util.ToastUtils
import dev.frost819.newbv.app.util.VideoShotImageCache
import dev.frost819.newbv.app.viewmodel.comment.CommentViewModel
import dev.frost819.newbv.app.viewmodel.player.DanmakuViewModel
import dev.frost819.newbv.app.viewmodel.player.PlayerViewModel
import dev.frost819.newbv.app.viewmodel.player.SubtitleViewModel
import dev.frost819.newbv.biliapi.entity.danmaku.DanmakuMaskFrame
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.danmaku.component.DanmakuPlayerCompose
import dev.frost819.newbv.danmaku.util.DanmakuMaskFinder
import dev.frost819.newbv.danmaku.util.calculateMaskDelay
import dev.frost819.newbv.danmaku.util.danmakuMask
import dev.frost819.newbv.player.BvVideoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlin.math.absoluteValue

/**
 * 视频播放器页面。
 *
 * 收集 5 个 ViewModel 的状态，组装 UI 层并传递给 [VideoPlayerController]。
 * 管理播放器生命周期、心跳、弹幕蒙版更新循环。
 */
@Composable
fun VideoPlayerScreen(
    navController: NavController,
    playerViewModel: PlayerViewModel = hiltViewModel(),
    danmakuViewModel: DanmakuViewModel = hiltViewModel(),
    subtitleViewModel: SubtitleViewModel = hiltViewModel(),
    commentViewModel: CommentViewModel = hiltViewModel(),
) {
    val logger = Loggers.get("VideoPlayerScreen")
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val videoPlayer = playerViewModel.videoPlayer
    val danmakuPlayer = danmakuViewModel.danmakuPlayer

    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val seekerState = playerViewModel.seekerState.collectAsStateWithLifecycle()
    val danmakuState by danmakuViewModel.danmakuState.collectAsStateWithLifecycle()
    val danmakuMask by danmakuViewModel.danmakuMask.collectAsStateWithLifecycle()
    val subtitleState by subtitleViewModel.subtitleState.collectAsStateWithLifecycle()
    val subtitleId by subtitleViewModel.subtitleId.collectAsStateWithLifecycle()
    val subtitleData by subtitleViewModel.subtitleData.collectAsStateWithLifecycle()
    val subtitleList by subtitleViewModel.subtitleList.collectAsStateWithLifecycle()
    val secondarySubtitleId by subtitleViewModel.secondarySubtitleId.collectAsStateWithLifecycle()
    val secondarySubtitleData by subtitleViewModel.secondarySubtitleData.collectAsStateWithLifecycle()
    val sharedState by playerViewModel.videoSharedState.collectAsStateWithLifecycle()

    // 播放列表与相关视频：直接观察共享仓库
    val videoInfoRepository = playerViewModel.videoInfoRepository
    val videoList by videoInfoRepository.videoList.collectAsStateWithLifecycle()
    val relatedVideosRaw by videoInfoRepository.relatedVideos.collectAsStateWithLifecycle()
    val videoDetailAid =
        videoInfoRepository.videoDetail
            .collectAsStateWithLifecycle()
            .value
            ?.aid

    val maskFinder = remember { DanmakuMaskFinder() }
    var currentDanmakuMaskFrame by remember { mutableStateOf<DanmakuMaskFrame?>(null) }
    var showInteractionDialog by remember { mutableStateOf(false) }
    var showCommentsDialog by remember { mutableStateOf(false) }
    var resumeAfterComments by remember { mutableStateOf(false) }
    var resumeAfterInteraction by remember { mutableStateOf(false) }

    val videoShotCache by remember(uiState.videoShot) { mutableStateOf(VideoShotImageCache()) }

    // 覆盖层聚合状态（弹幕/字幕/列表）与播放核心状态分离传给控制器
    val overlayState =
        remember(
            danmakuState,
            subtitleState,
            subtitleId,
            subtitleData,
            subtitleList,
            secondarySubtitleId,
            secondarySubtitleData,
            videoList,
            relatedVideosRaw,
            uiState.aid,
        ) {
            PlayerOverlayState(
                danmakuState = danmakuState,
                subtitleState = subtitleState,
                subtitleId = subtitleId,
                subtitleData = subtitleData,
                secondarySubtitleId = secondarySubtitleId,
                secondarySubtitleData = secondarySubtitleData,
                subtitleList = subtitleList,
                videoList = videoList,
                // 仅当详情归属当前视频时展示，防止切集瞬间闪现旧相关视频
                relatedVideos =
                    if (videoDetailAid == uiState.aid && uiState.aid != 0L) {
                        relatedVideosRaw.map { VideoCardData.fromRelatedVideo(it) }
                    } else {
                        emptyList()
                    },
            )
        }

    // UI Effect 收集
    LaunchedEffect(Unit) {
        playerViewModel.uiEffect.collect { effect ->
            when (effect) {
                dev.frost819.newbv.app.ui.state.player.PlayerUiEffect.FinishActivity -> {
                    navController.popBackStack()
                }
                is dev.frost819.newbv.app.ui.state.player.PlayerUiEffect.ShowToast -> {
                    ToastUtils.show(context, effect.message)
                }
                dev.frost819.newbv.app.ui.state.player.PlayerUiEffect.PlayEnded -> {
                    playerViewModel.onPlaybackEnded()
                }
            }
        }
    }

    // 切换视频事件：协调弹幕/字幕/蒙版重载
    LaunchedEffect(Unit) {
        playerViewModel.videoSwitchEvent.collect { event ->
            danmakuViewModel.clearDanmaku()
            // 切集瞬间历史进度尚未异步加载，通常从第 1 段开始；
            // 断点续播 seek 后由下方进度同步驱动目标段加载
            danmakuViewModel.loadDanmaku(
                aid = event.aid,
                cid = event.cid,
                initialPositionMs = uiState.lastPlayed.toLong() * 1000,
            )
            danmakuViewModel.loadDanmakuMask()
            subtitleViewModel.clearSubtitle()
            subtitleViewModel.loadSubtitleList(event.aid, event.cid)
        }
    }

    // 弹幕时间轴同步：喂入视频位置，VM 内驱动分段加载并按位置跳变自动对齐引擎时钟
    LaunchedEffect(Unit) {
        playerViewModel.seekerState
            .map { it.currentTime }
            .collect { danmakuViewModel.onVideoPositionChanged(it) }
    }

    // 弹幕运行同步：视频播放中且未缓冲且弹幕开启时弹幕运行，其余情况（暂停/出错/结束/缓冲/关闭）暂停
    LaunchedEffect(uiState.playerState, uiState.isBuffering, danmakuState.enabled) {
        if (danmakuState.enabled && uiState.playerState == PlayerState.Playing && !uiState.isBuffering) {
            danmakuViewModel.play()
        } else {
            danmakuViewModel.pause()
        }
    }

    // 默认倍速、菜单、快捷键与投屏均由播放速度状态同步到弹幕引擎。
    LaunchedEffect(uiState.playSpeed) {
        danmakuViewModel.updateSpeed(uiState.playSpeed)
    }

    // 心跳循环（5s 延迟后，每 15s 发送）
    LaunchedEffect(Unit) {
        delay(PlayerConstants.HEARTBEAT_INITIAL_DELAY_MS)
        while (isActive) {
            if (uiState.playerState == PlayerState.Playing) {
                playerViewModel.trySendHeartbeat()
            }
            delay(PlayerConstants.HEARTBEAT_INTERVAL_MS)
        }
    }

    // 弹幕蒙版更新循环
    LaunchedEffect(danmakuState.maskEnabled, danmakuMask) {
        if (!danmakuState.maskEnabled || danmakuMask == null) {
            currentDanmakuMaskFrame = null
            return@LaunchedEffect
        }
        maskFinder.reset()
        val mask = danmakuMask ?: return@LaunchedEffect
        var lastCheckTime = -1L
        while (isActive) {
            val currentTime = seekerState.value.currentTime
            val isPlaying = uiState.playerState == PlayerState.Playing
            val isTimeJumping = (currentTime - lastCheckTime).absoluteValue > 200
            if (isPlaying || isTimeJumping) {
                val foundFrame = maskFinder.findFrame(mask, currentTime)
                if (currentDanmakuMaskFrame != foundFrame) {
                    currentDanmakuMaskFrame = foundFrame
                }
                lastCheckTime = currentTime
                val delayTime = calculateMaskDelay(foundFrame, currentTime, isPlaying)
                delay(delayTime)
            } else {
                delay(500L)
            }
        }
    }

    // 生命周期管理：离开或切到后台时暂停；回到页面/前台不自动续播，保持暂停由用户手动开始
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> {
                        if (playerViewModel.uiState.value.playerState == PlayerState.Playing) {
                            playerViewModel.togglePlayPause()
                        }
                    }
                    else -> {}
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 双击退出：TV 遥控器（Controller onExit）和非 TV（BackHandler）共用同一计时器
    val handleBack =
        rememberDoublePressExit(
            onExit = { navController.popBackStack() },
            message = "再按一次退出播放",
        )
    BackHandler { handleBack() }

    VideoPlayerController(
        modifier = Modifier.fillMaxSize(),
        isPgc = uiState.isPgc,
        isLooping = uiState.isLooping,
        videoShotCache = videoShotCache,
        uiState = uiState,
        overlayState = overlayState,
        seekerState = seekerState,
        onPlay = {
            logger.info { "[PLAYBACK] play aid=${uiState.aid}, cid=${uiState.cid}" }
            playerViewModel.togglePlayPause()
        },
        onPause = {
            logger.info { "[PLAYBACK] pause aid=${uiState.aid}, cid=${uiState.cid}" }
            playerViewModel.togglePlayPause()
        },
        onExit = {
            logger.info { "[PLAYBACK] exit aid=${uiState.aid}, cid=${uiState.cid}" }
            handleBack()
        },
        onGoTime = { time ->
            logger.info { "[PLAYBACK] seek aid=${uiState.aid}, cid=${uiState.cid}, positionMs=$time" }
            // 弹幕引擎时钟由进度喂入按位置跳变自动对齐，无需在此单独通知弹幕
            playerViewModel.seekToTime(time)
        },
        onBackToStart = { playerViewModel.backToStart() },
        onCancelSkipToNextEp = { playerViewModel.cancelPlayNext() },
        onConfirmSponsorSkip = {
            logger.info { "[PLAYBACK] sponsorSkip confirm aid=${uiState.aid}" }
            playerViewModel.confirmSponsorSkip()
        },
        onDismissSponsorSkip = {
            logger.info { "[PLAYBACK] sponsorSkip dismiss aid=${uiState.aid}" }
            playerViewModel.dismissSponsorSkip()
        },
        onPlayNewVideo = { item: VideoListItem ->
            logger.info { "[PLAYBACK] switch aid=${item.aid}, cid=${item.cid}" }
            playerViewModel.playNewVideo(item)
        },
        onPlayPrevious = { playerViewModel.playPreviousNow() },
        onPlayNext = { playerViewModel.playNextNow() },
        onToggleLoop = {
            logger.info { "[PLAYBACK] loopToggle enabled=${!uiState.isLooping}" }
            playerViewModel.toggleLoop()
        },
        onToggleSubtitle = { subtitleViewModel.toggleSubtitle() },
        onGoToUpPage = {
            logger.info { "[NAV] playerToUp mid=${uiState.authorMid}" }
            navController.navigate(UserSpaceRoute(mid = uiState.authorMid, name = uiState.authorName)) {
                launchSingleTop = true
            }
        },
        onGoToVideoDetail = {
            logger.info { "[NAV] playerToVideoDetail aid=${uiState.aid}" }
            navController.navigateToVideoDetailFromPlayer(uiState.aid)
        },
        onShowInteraction = {
            logger.info { "[CARD] openVideoInteraction aid=${uiState.aid}" }
            resumeAfterInteraction = uiState.playerState == PlayerState.Playing
            playerViewModel.pausePlayback()
            danmakuViewModel.pause()
            showInteractionDialog = true
        },
        onShowComments = {
            logger.info { "[CARD] openComments aid=${uiState.aid}" }
            resumeAfterComments = uiState.playerState == PlayerState.Playing
            playerViewModel.pausePlayback()
            danmakuViewModel.pause()
            showCommentsDialog = true
        },
        onMediaProfileSettingChange = { action -> playerViewModel.updateMediaProfile(action) },
        onAspectRatioChange = { ratio -> playerViewModel.updateVideoAspectRatio(ratio) },
        onPlaySpeedChange = { speed ->
            logger.info { "[PLAYBACK] speedChange aid=${uiState.aid}, speed=$speed" }
            playerViewModel.updatePlaySpeed(speed)
        },
        onDanmakuSettingChange = { action -> danmakuViewModel.updateDanmakuState(action) },
        onSubtitleChange = { subtitle -> subtitleViewModel.selectSubtitle(subtitle.id) },
        onSecondarySubtitleChange = { subtitle -> subtitleViewModel.selectSecondarySubtitle(subtitle.id) },
        onLoudnessNormalizeChange = { enabled -> playerViewModel.setLoudnessNormalize(enabled) },
        onSubtitleSettingChange = { action -> subtitleViewModel.updateSubtitleState(action) },
        onRelatedVideoClicked = { video: VideoCardData ->
            logger.info { "[CARD] relatedVideo aid=${video.avid}, cid=${video.cid ?: 0L}, epid=${video.epid}" }
            if (video.isPgc) {
                navController.navigateFromVideoCard(video)
            } else {
                playerViewModel.playNewVideo(
                    VideoListItem(
                        aid = video.avid,
                        cid = video.cid ?: 0,
                        title = video.title,
                        authorMid = video.upMid,
                        authorName = video.upName,
                    ),
                )
            }
        },
        onToggleDanmaku = { danmakuViewModel.toggleDanmaku() },
        onShowShortcutTip = { key, text -> playerViewModel.showShortcutTip(text, key) },
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            // 视频画面
            val aspectRatio =
                uiState.aspectRatio.ratio ?: run {
                    if (uiState.videoWidth > 0 && uiState.videoHeight > 0) {
                        uiState.videoWidth.toFloat() / uiState.videoHeight.toFloat()
                    } else {
                        16f / 9f
                    }
                }

            if (videoPlayer != null) {
                BvVideoPlayer(
                    modifier = Modifier.fillMaxHeight().aspectRatio(aspectRatio),
                    videoPlayer = videoPlayer,
                )
            }

            // 弹幕层：关闭时整层不挂载（只改 alpha 仍会每帧空跑引擎与整层重绘）；
            // 重新开启时 AndroidView 重新组合并经 update 回调 bindView
            if (danmakuPlayer != null && danmakuState.enabled) {
                DanmakuPlayerCompose(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .alpha(danmakuState.alpha)
                            .danmakuMask(
                                frame = currentDanmakuMaskFrame,
                                aspectRatio = aspectRatio,
                            ),
                    danmakuPlayer = danmakuPlayer,
                )
            }
        }
    }

    if (showInteractionDialog) {
        VideoInteractionDialog(
            actionState = sharedState?.takeIf { it.aid == uiState.aid },
            onLike = { playerViewModel.toggleVideoLike() },
            onCoin = { playerViewModel.sendVideoCoin() },
            onFavorite = { playerViewModel.toggleVideoFavorite() },
            onOneClickTriple = { playerViewModel.oneClickTripleAction() },
            onDismiss = {
                showInteractionDialog = false
                if (resumeAfterInteraction) {
                    playerViewModel.resumePlayback()
                    danmakuViewModel.play()
                }
                resumeAfterInteraction = false
            },
        )
    }

    if (showCommentsDialog) {
        CommentsDialog(
            aid = uiState.aid,
            mode = CommentDialogMode.Player,
            viewModel = commentViewModel,
            onDismiss = {
                showCommentsDialog = false
                if (resumeAfterComments) {
                    playerViewModel.resumePlayback()
                    danmakuViewModel.play()
                }
                resumeAfterComments = false
            },
        )
    }
}
