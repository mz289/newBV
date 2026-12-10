package dev.frost819.newbv.app.viewmodel.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.ui.action.player.SubtitleSettingAction
import dev.frost819.newbv.app.ui.state.player.SubtitleState
import dev.frost819.newbv.app.viewmodel.common.LOAD_TIMEOUT_MS
import dev.frost819.newbv.app.viewmodel.common.rethrowUnlessTimeout
import dev.frost819.newbv.biliapi.entity.video.Subtitle
import dev.frost819.newbv.biliapi.repositories.VideoPlayRepository
import dev.frost819.newbv.bilisubtitle.SubtitleParser
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/**
 * 字幕 ViewModel。
 *
 * 管理字幕列表加载、字幕轨道选择、字幕显示配置（字号/透明度/间距）。
 *
 * @param videoPlayRepository 字幕数据仓库
 * @param httpClient 共享 HTTP 客户端（用于下载字幕文件）
 */
@HiltViewModel
class SubtitleViewModel
    @Inject
    constructor(
        private val videoPlayRepository: VideoPlayRepository,
        private val httpClient: HttpClient,
    ) : ViewModel() {
        private val logger = Loggers.get("SubtitleViewModel")

        private val _subtitleState =
            MutableStateFlow(
                SubtitleState(
                    fontSize = Prefs.defaultSubtitleFontSize,
                    opacity = Prefs.defaultSubtitleBackgroundOpacity,
                    bottomPadding = Prefs.defaultSubtitleBottomPadding,
                ),
            )
        val subtitleState = _subtitleState.asStateFlow()

        private val _subtitleList = MutableStateFlow<List<Subtitle>>(emptyList())
        val subtitleList = _subtitleList.asStateFlow()

        private val _subtitleId = MutableStateFlow(-1L)
        val subtitleId = _subtitleId.asStateFlow()

        private val _subtitleData =
            MutableStateFlow<List<dev.frost819.newbv.bilisubtitle.entity.SubtitleItem>>(emptyList())
        val subtitleData = _subtitleData.asStateFlow()

        private val _secondarySubtitleId = MutableStateFlow(-1L)

        /** 副字幕轨道 id（-1 表示未开启）。 */
        val secondarySubtitleId = _secondarySubtitleId.asStateFlow()

        private val _secondarySubtitleData =
            MutableStateFlow<List<dev.frost819.newbv.bilisubtitle.entity.SubtitleItem>>(emptyList())

        /** 副字幕条目数据（主/副双语同屏时由 [BottomSubtitle] 渲染第二行）。 */
        val secondarySubtitleData = _secondarySubtitleData.asStateFlow()
        private var listJob: Job? = null
        private var trackJob: Job? = null
        private var secondaryTrackJob: Job? = null

        /**
         * 加载字幕列表。
         *
         * @param aid 视频 AV 号
         * @param cid 视频 CID
         */
        fun loadSubtitleList(
            aid: Long,
            cid: Long,
        ) {
            clearSubtitle()
            listJob = viewModelScope.launch {
                runCatching {
                    val apiType = Prefs.apiType
                    withTimeout(LOAD_TIMEOUT_MS) {
                        withContext(Dispatchers.IO) {
                            videoPlayRepository.getSubtitle(aid = aid, cid = cid, preferApiType = apiType)
                        }
                    }
                }.onSuccess { list ->
                    currentCoroutineContext().ensureActive()
                    _subtitleList.update { list }
                    logger.info { "Update subtitle size: ${list.size}" }
                }.onFailure { e ->
                    e.rethrowUnlessTimeout()
                    logger.warn { "Update subtitle failed: $e" }
                }
            }
        }

        /**
         * 切换视频时清空字幕数据。
         *
         * 调用后应接着 [loadSubtitleList] 加载新视频的字幕。
         */
        fun clearSubtitle() {
            listJob?.cancel()
            trackJob?.cancel()
            secondaryTrackJob?.cancel()
            _subtitleList.update { emptyList() }
            _subtitleId.update { -1L }
            _subtitleData.update { emptyList() }
            _secondarySubtitleId.update { -1L }
            _secondarySubtitleData.update { emptyList() }
        }

        /**
         * 选择并加载字幕轨道。
         *
         * @param id 字幕 ID，-1 表示关闭字幕
         */
        fun selectSubtitle(id: Long) {
            trackJob?.cancel()
            if (id == -1L) {
                _subtitleId.update { -1L }
                _subtitleData.update { emptyList() }
                return
            }

            val subtitle = _subtitleList.value.find { it.id == id } ?: return
            trackJob = viewModelScope.launch {
                runCatching {
                    logger.info { "Subtitle url: ${subtitle.url}" }
                    val data = withTimeout(LOAD_TIMEOUT_MS) {
                        withContext(Dispatchers.IO) {
                            val responseText = httpClient.get(subtitle.url).bodyAsText()
                            SubtitleParser.fromBccString(responseText)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    _subtitleId.update { id }
                    _subtitleData.update { data }
                }.onFailure { e ->
                    e.rethrowUnlessTimeout()
                    logger.warn { "Load subtitle failed: $e" }
                }
            }
        }

        /**
         * 选择并加载副字幕轨道（主/副双语同屏）。
         *
         * 与 [selectSubtitle] 相互独立：主字幕与副字幕可分别选择不同语言，
         * 也可只开副字幕；id = -1 关闭副字幕。
         *
         * @param id 字幕 ID，-1 表示关闭副字幕
         */
        fun selectSecondarySubtitle(id: Long) {
            secondaryTrackJob?.cancel()
            if (id == -1L) {
                _secondarySubtitleId.update { -1L }
                _secondarySubtitleData.update { emptyList() }
                return
            }

            val subtitle = _subtitleList.value.find { it.id == id } ?: return
            secondaryTrackJob = viewModelScope.launch {
                runCatching {
                    val data = withTimeout(LOAD_TIMEOUT_MS) {
                        withContext(Dispatchers.IO) {
                            val responseText = httpClient.get(subtitle.url).bodyAsText()
                            SubtitleParser.fromBccString(responseText)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    _secondarySubtitleId.update { id }
                    _secondarySubtitleData.update { data }
                }.onFailure { e ->
                    e.rethrowUnlessTimeout()
                    logger.warn { "Load secondary subtitle failed: $e" }
                }
            }
        }

        /** 切换字幕开关。 */
        fun toggleSubtitle() {
            if (_subtitleId.value != -1L) {
                selectSubtitle(-1L)
                return
            }
            _subtitleList.value.firstOrNull { it.id != -1L }?.let { selectSubtitle(it.id) }
        }

        /**
         * 更新字幕显示配置。
         *
         * 同时更新内存状态和 Prefs 持久化。
         */
        fun updateSubtitleState(action: SubtitleSettingAction) {
            val old = _subtitleState.value
            val new =
                when (action) {
                    is SubtitleSettingAction.SetFontSize -> old.copy(fontSize = action.sp)
                    is SubtitleSettingAction.SetOpacity -> old.copy(opacity = action.opacity)
                    is SubtitleSettingAction.SetBottomPadding -> old.copy(bottomPadding = action.dp)
                }
            if (old == new) return
            _subtitleState.update { new }

            when (action) {
                is SubtitleSettingAction.SetFontSize -> Prefs.defaultSubtitleFontSize = action.sp
                is SubtitleSettingAction.SetOpacity -> Prefs.defaultSubtitleBackgroundOpacity = action.opacity
                is SubtitleSettingAction.SetBottomPadding -> Prefs.defaultSubtitleBottomPadding = action.dp
            }
        }
    }
