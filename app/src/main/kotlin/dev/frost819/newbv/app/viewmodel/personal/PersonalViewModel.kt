package dev.frost819.newbv.app.viewmodel.personal

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.entity.personal.FavoriteSortOrder
import dev.frost819.newbv.app.viewmodel.common.LOAD_TIMEOUT_MS
import dev.frost819.newbv.app.viewmodel.common.rethrowUnlessTimeout
import dev.frost819.newbv.biliapi.entity.CollectedFavoriteFolder
import dev.frost819.newbv.biliapi.entity.CollectedFavoriteType
import dev.frost819.newbv.biliapi.entity.FavoriteFolderData
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.FavoriteItem
import dev.frost819.newbv.biliapi.entity.FavoriteItemType
import dev.frost819.newbv.biliapi.entity.season.FollowingSeason
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonStatus
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.HistoryRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** PersonalViewModel 的 UI 效果（一次性事件）。 */
sealed interface PersonalUiEffect {
    data class ShowToast(
        val message: String,
    ) : PersonalUiEffect
}

/** 收藏夹新建/编辑弹窗状态。 */
sealed interface FavoriteFolderDialogState {
    /** 新建收藏夹。 */
    data object Create : FavoriteFolderDialogState

    /**
     * 编辑收藏夹。
     *
     * @property folder 编辑目标；[loadingInfo] 为 true 时 [folder] 是列表接口的精简数据，
     *   完整信息（简介/隐私）仍在加载，加载完成后替换为完整数据
     */
    data class Edit(
        val folder: FavoriteFolderMetadata,
        val loadingInfo: Boolean,
    ) : FavoriteFolderDialogState
}

/**
 * 个人页 UI 状态。
 *
 * 管理稍后再看、历史、收藏、订阅、追番五个 Tab 的数据。
 *
 * @property toViewItems 稍后再看列表。
 * @property toViewLoading 稍后再看加载中。
 * @property toViewError 稍后再看加载失败。
 * @property historyItems 历史列表。
 * @property historyLoading 历史加载中。
 * @property historyError 历史加载失败。
 * @property historyHasMore 历史是否还有更多。
 * @property favoriteFolders 收藏夹列表。
 * @property favoriteItems 当前收藏夹视频列表。
 * @property favoriteLoading 收藏加载中。
 * @property favoriteError 收藏加载失败。
 * @property favoriteHasMore 收藏夹是否还有更多。
 * @property currentFolderId 当前选中的收藏夹 ID。
 * @property subscriptionFolders 订阅（收藏的收藏夹/合集）列表。
 * @property subscriptionLoading 订阅列表加载中。
 * @property subscriptionError 订阅列表加载失败。
 * @property subscriptionHasMore 订阅列表是否还有更多。
 * @property subscriptionItems 当前订阅夹/合集内容视频列表。
 * @property subscriptionItemsLoading 订阅内容加载中。
 * @property subscriptionItemsError 订阅内容加载失败。
 * @property subscriptionItemsHasMore 订阅内容是否还有更多。
 * @property currentSubscriptionFolder 当前进入的订阅夹/合集，null 表示停留在订阅列表。
 * @property followingSeasons 追番列表。
 * @property followingLoading 追番加载中。
 * @property followingError 追番加载失败。
 * @property followingHasMore 追番是否还有更多。
 * @property followingType 追番类型筛选。
 * @property followingStatus 追番状态筛选。
 * @property isLogin 是否已登录。
 * @property toViewSelectionMode 稍后再看多选模式。
 * @property toViewSelectedAids 稍后再看已选 aid 集合。
 * @property toViewBusy 稍后再看批量操作执行中。
 * @property historySelectionMode 历史记录多选模式。
 * @property historySelectedKeys 历史记录已选 key 集合（`类型_oid`）。
 * @property historyBusy 历史记录批量操作执行中。
 * @property favoriteFolderDialog 收藏夹新建/编辑弹窗状态，null 表示未打开。
 * @property favoriteFolderError 收藏夹弹窗内的错误文案。
 * @property favoriteFolderBusy 收藏夹管理操作执行中。
 */
data class PersonalUiState(
    val toViewItems: List<ToViewItem> = emptyList(),
    val toViewLoading: Boolean = false,
    val toViewError: Boolean = false,
    val historyItems: List<HistoryItem> = emptyList(),
    val historyLoading: Boolean = false,
    val historyError: Boolean = false,
    val historyHasMore: Boolean = true,
    val favoriteFolders: List<FavoriteFolderMetadata> = emptyList(),
    val favoriteItems: List<FavoriteItem> = emptyList(),
    val favoriteLoading: Boolean = false,
    val favoriteError: Boolean = false,
    val favoriteHasMore: Boolean = true,
    val currentFolderId: Long = -1L,
    val favoriteSortOrder: FavoriteSortOrder = FavoriteSortOrder.RecentFav,
    val subscriptionFolders: List<CollectedFavoriteFolder> = emptyList(),
    val subscriptionLoading: Boolean = false,
    val subscriptionError: Boolean = false,
    val subscriptionHasMore: Boolean = true,
    val subscriptionItems: List<FavoriteItem> = emptyList(),
    val subscriptionItemsLoading: Boolean = false,
    val subscriptionItemsError: Boolean = false,
    val subscriptionItemsHasMore: Boolean = false,
    val currentSubscriptionFolder: CollectedFavoriteFolder? = null,
    val subscriptionSortOrder: FavoriteSortOrder = FavoriteSortOrder.RecentFav,
    val followingSeasons: List<FollowingSeason> = emptyList(),
    val followingLoading: Boolean = false,
    val followingError: Boolean = false,
    val followingHasMore: Boolean = true,
    val followingType: FollowingSeasonType = FollowingSeasonType.Bangumi,
    val followingStatus: FollowingSeasonStatus = FollowingSeasonStatus.All,
    val isLogin: Boolean = false,
    val toViewSelectionMode: Boolean = false,
    val toViewSelectedAids: Set<Long> = emptySet(),
    val toViewBusy: Boolean = false,
    val historySelectionMode: Boolean = false,
    val historySelectedKeys: Set<String> = emptySet(),
    val historyBusy: Boolean = false,
    val favoriteFolderDialog: FavoriteFolderDialogState? = null,
    val favoriteFolderError: String? = null,
    val favoriteFolderBusy: Boolean = false,
)

/** 历史记录条目的稳定 key：业务类型 + 目标 id（同一视频的多条记录视为同一条）。 */
internal fun historyItemKey(item: HistoryItem): String = "${item.type.name}_${item.oid}"

/**
 * 个人页 ViewModel。
 *
 * 管理稍后再看、历史、收藏、订阅、追番五个 Tab 的数据加载、分页、刷新。
 * 使用 [StateFlow] 暴露状态，UI 通过 [uiState] 观察。
 *
 * @property toViewRepository 稍后再看仓库。
 * @property historyRepository 历史仓库。
 * @property favoriteRepository 收藏仓库。
 * @property seasonRepository 追番仓库。
 */
@HiltViewModel
class PersonalViewModel
    @Inject
    constructor(
        private val toViewRepository: ToViewRepository,
        private val historyRepository: HistoryRepository,
        private val favoriteRepository: FavoriteRepository,
        private val seasonRepository: SeasonRepository,
    ) : ViewModel() {
        private val logger = Loggers.get("PersonalViewModel")

        private val _effect = MutableSharedFlow<PersonalUiEffect>()
        val effect = _effect.asSharedFlow()

        private val _uiState = MutableStateFlow(PersonalUiState())
        val uiState: StateFlow<PersonalUiState> = _uiState.asStateFlow()

        private var historyCursor: Long = 0L
        private var favoritePageNumber: Int = 1
        private var subscriptionPageNumber: Int = 1
        private var subscriptionItemsPageNumber: Int = 1
        private var followingPageNumber: Int = 1
        private var followingTotal: Int = 0

        init {
            _uiState.update { it.copy(isLogin = Prefs.isLogin) }
            if (Prefs.isLogin) {
                loadToView()
                loadHistory()
                loadFavoriteFolders()
                loadSubscriptionFolders()
                loadFollowingSeasons()
            }
        }

        // region ToView

        /**
         * 加载稍后再看列表。
         *
         * 稍后再看接口不支持分页，一次性加载全部。
         */
        fun loadToView() {
            viewModelScope.launch {
                if (_uiState.value.toViewLoading) return@launch

                _uiState.update { it.copy(toViewLoading = true, toViewError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        toViewRepository.getToView(
                            cursor = 0,
                            preferApiType = Prefs.apiType,
                        ).data
                    }
                }.onSuccess { items ->
                    _uiState.update { it.copy(toViewItems = items) }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load toview" }
                    _uiState.update { it.copy(toViewError = true) }
                }

                _uiState.update { it.copy(toViewLoading = false) }
            }
        }

        /**
         * 删除稍后再看项（原地移除，保持焦点不丢失）。
         *
         * @param aid 视频 AV 号。
         */
        fun delToView(
            aid: Long,
            viewed: Boolean = false,
        ) {
            viewModelScope.launch {
                runCatching {
                    toViewRepository.delToView(
                        aid = aid,
                        viewed = viewed,
                        preferApiType = Prefs.apiType,
                    )
                    _uiState.update { state ->
                        state.copy(toViewItems = state.toViewItems.filterNot { it.oid == aid })
                    }
                    _effect.emit(PersonalUiEffect.ShowToast("已移除稍后再看"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to delete toview $aid" }
                    _effect.emit(PersonalUiEffect.ShowToast("移除失败: ${error.message ?: "未知错误"}"))
                }
            }
        }

        /**
         * 刷新稍后再看列表。
         */
        fun refreshToView() {
            exitToViewSelectionMode()
            _uiState.update { it.copy(toViewItems = emptyList(), toViewError = false) }
            loadToView()
        }

        /** 进入/退出稍后再看多选模式（切换时清空已选）。 */
        fun toggleToViewSelectionMode() {
            _uiState.update {
                it.copy(
                    toViewSelectionMode = !it.toViewSelectionMode,
                    toViewSelectedAids = emptySet(),
                )
            }
        }

        private fun exitToViewSelectionMode() {
            _uiState.update { it.copy(toViewSelectionMode = false, toViewSelectedAids = emptySet()) }
        }

        /**
         * 多选模式下切换一条稍后再看的选中状态。
         *
         * 非多选模式时忽略（卡片点击应走播放）。
         *
         * @param aid 稿件 aid
         */
        fun toggleToViewSelected(aid: Long) {
            if (!_uiState.value.toViewSelectionMode) return
            _uiState.update {
                it.copy(
                    toViewSelectedAids =
                        if (aid in it.toViewSelectedAids) {
                            it.toViewSelectedAids - aid
                        } else {
                            it.toViewSelectedAids + aid
                        },
                )
            }
        }

        /** 全选/取消全选稍后再看（已全选时取消全选）。 */
        fun selectAllToView() {
            val state = _uiState.value
            if (!state.toViewSelectionMode) return
            val all = state.toViewItems.map { it.oid }.toSet()
            _uiState.update {
                it.copy(toViewSelectedAids = if (it.toViewSelectedAids == all) emptySet() else all)
            }
        }

        /**
         * 批量删除已选的稍后再看。
         *
         * 成功后原地移除并清空选择；列表删空时自动退出多选模式。
         */
        fun deleteSelectedToView() {
            val selected = _uiState.value.toViewSelectedAids
            if (selected.isEmpty() || _uiState.value.toViewBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(toViewBusy = true) }
                runCatching {
                    toViewRepository.delToViewBatch(aids = selected.toList(), preferApiType = Prefs.apiType)
                }.onSuccess {
                    _uiState.update { state ->
                        val remaining = state.toViewItems.filterNot { it.oid in selected }
                        state.copy(
                            toViewItems = remaining,
                            toViewSelectedAids = emptySet(),
                            toViewSelectionMode = remaining.isNotEmpty(),
                        )
                    }
                    _effect.emit(PersonalUiEffect.ShowToast("已删除 ${selected.size} 个视频"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to batch delete toview" }
                    _effect.emit(PersonalUiEffect.ShowToast("删除失败: ${error.message ?: "未知错误"}"))
                }
                _uiState.update { it.copy(toViewBusy = false) }
            }
        }

        /** 清空稍后再看列表（成功后退出多选模式）。 */
        fun clearToView() {
            if (_uiState.value.toViewBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(toViewBusy = true) }
                runCatching {
                    toViewRepository.clearToView(preferApiType = Prefs.apiType)
                }.onSuccess {
                    exitToViewSelectionMode()
                    _uiState.update { it.copy(toViewItems = emptyList()) }
                    _effect.emit(PersonalUiEffect.ShowToast("已清空稍后再看"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to clear toview" }
                    _effect.emit(PersonalUiEffect.ShowToast("清空失败: ${error.message ?: "未知错误"}"))
                }
                _uiState.update { it.copy(toViewBusy = false) }
            }
        }

        // endregion

        // region History

        /**
         * 加载更多历史记录。
         *
         * 使用 cursor 分页，首次加载 cursor=0。
         * 超过 [LOAD_TIMEOUT_MS] 未返回时标记为加载失败。
         */
        fun loadHistory() {
            viewModelScope.launch {
                val current = _uiState.value
                if (current.historyLoading || !current.historyHasMore) return@launch

                _uiState.update { it.copy(historyLoading = true, historyError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val data =
                            historyRepository.getHistories(
                                cursor = historyCursor,
                                preferApiType = Prefs.apiType,
                            )
                        historyCursor = data.cursor
                        _uiState.update {
                            it.copy(
                                historyItems = it.historyItems + data.data,
                                historyHasMore = data.cursor != 0L,
                            )
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load history" }
                    _uiState.update { it.copy(historyError = true) }
                }

                _uiState.update { it.copy(historyLoading = false) }
            }
        }

        /**
         * 刷新历史记录。
         */
        fun refreshHistory() {
            historyCursor = 0L
            _uiState.update {
                it.copy(
                    historyItems = emptyList(),
                    historyHasMore = true,
                    historyError = false,
                    historySelectionMode = false,
                    historySelectedKeys = emptySet(),
                )
            }
            loadHistory()
        }

        /** 进入/退出历史记录多选模式（切换时清空已选）。 */
        fun toggleHistorySelectionMode() {
            _uiState.update {
                it.copy(
                    historySelectionMode = !it.historySelectionMode,
                    historySelectedKeys = emptySet(),
                )
            }
        }

        /**
         * 多选模式下切换一条历史记录的选中状态。
         *
         * @param item 历史记录条目
         */
        fun toggleHistorySelected(item: HistoryItem) {
            if (!_uiState.value.historySelectionMode) return
            val key = historyItemKey(item)
            _uiState.update {
                it.copy(
                    historySelectedKeys =
                        if (key in it.historySelectedKeys) {
                            it.historySelectedKeys - key
                        } else {
                            it.historySelectedKeys + key
                        },
                )
            }
        }

        /** 全选/取消全选历史记录（已全选时取消全选）。 */
        fun selectAllHistory() {
            val state = _uiState.value
            if (!state.historySelectionMode) return
            val all = state.historyItems.map { historyItemKey(it) }.toSet()
            _uiState.update {
                it.copy(historySelectedKeys = if (it.historySelectedKeys == all) emptySet() else all)
            }
        }

        /**
         * 删除已选的历史记录。
         *
         * 历史删除接口按条调用：逐条删除并汇总结果，成功项原地移除；
         * 列表删空时自动退出多选模式。部分失败时提示成功/失败条数。
         */
        fun deleteSelectedHistory() {
            val state = _uiState.value
            val targets = state.historyItems.filter { historyItemKey(it) in state.historySelectedKeys }
            if (targets.isEmpty() || state.historyBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(historyBusy = true) }
                val removedKeys = mutableListOf<String>()
                var failedCount = 0
                for (item in targets) {
                    runCatching {
                        historyRepository.deleteHistory(item = item, preferApiType = Prefs.apiType)
                    }.onSuccess {
                        removedKeys += historyItemKey(item)
                    }.onFailure { error ->
                        error.rethrowUnlessTimeout()
                        failedCount++
                        logger.error(error) { "Failed to delete history ${item.oid}" }
                    }
                }
                _uiState.update { current ->
                    val remaining = current.historyItems.filterNot { historyItemKey(it) in removedKeys }
                    current.copy(
                        historyItems = remaining,
                        historySelectedKeys = emptySet(),
                        historySelectionMode = remaining.isNotEmpty(),
                    )
                }
                val message =
                    if (failedCount == 0) {
                        "已删除 ${removedKeys.size} 条记录"
                    } else {
                        "已删除 ${removedKeys.size} 条，${failedCount} 条失败"
                    }
                _effect.emit(PersonalUiEffect.ShowToast(message))
                _uiState.update { it.copy(historyBusy = false) }
            }
        }

        /** 清空全部历史记录（成功后退出多选模式）。 */
        fun clearHistory() {
            if (_uiState.value.historyBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(historyBusy = true) }
                runCatching {
                    historyRepository.clearHistory(preferApiType = Prefs.apiType)
                }.onSuccess {
                    _uiState.update {
                        it.copy(
                            historyItems = emptyList(),
                            historyHasMore = false,
                            historySelectionMode = false,
                            historySelectedKeys = emptySet(),
                        )
                    }
                    _effect.emit(PersonalUiEffect.ShowToast("已清空历史记录"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to clear history" }
                    _effect.emit(PersonalUiEffect.ShowToast("清空失败: ${error.message ?: "未知错误"}"))
                }
                _uiState.update { it.copy(historyBusy = false) }
            }
        }

        // endregion

        // region Favorite

        /**
         * 加载收藏夹列表。
         *
         * 加载完成后自动加载第一个收藏夹的视频列表（在收藏夹请求完成、
         * loading 标志复位后发起，避免被 [loadFavoriteItems] 的 loading
         * 卫语句丢弃）。
         */
        fun loadFavoriteFolders() {
            loadFavoriteFolders(keepCurrent = false)
        }

        /**
         * 加载收藏夹列表的内部实现。
         *
         * @param keepCurrent 为 true 时保留仍然存在的当前收藏夹（编辑/置顶后回到原夹），
         *   当前夹已不存在时回退到第一个；为 false 时总是选中第一个
         */
        private fun loadFavoriteFolders(keepCurrent: Boolean) {
            viewModelScope.launch {
                if (_uiState.value.favoriteLoading) return@launch

                _uiState.update { it.copy(favoriteLoading = true, favoriteError = false) }

                var firstFolderId: Long? = null
                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val mid = Prefs.uid
                        val folders =
                            favoriteRepository.getAllFavoriteFolderMetadataList(
                                mid = mid,
                                preferApiType = Prefs.apiType,
                            )
                        _uiState.update { it.copy(favoriteFolders = folders) }
                        if (folders.isNotEmpty()) {
                            val previousId = _uiState.value.currentFolderId
                            firstFolderId =
                                if (keepCurrent) {
                                    folders.firstOrNull { it.id == previousId }?.id ?: folders.first().id
                                } else {
                                    folders.first().id
                                }
                            _uiState.update { it.copy(currentFolderId = firstFolderId) }
                        } else {
                            _uiState.update { it.copy(currentFolderId = -1L) }
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load favorite folders" }
                    _uiState.update { it.copy(favoriteError = true) }
                }

                _uiState.update { it.copy(favoriteLoading = false) }
                // loading 复位后再发起首个收藏夹的视频加载，
                // 否则会被 loadFavoriteItems 的 favoriteLoading 卫语句静默丢弃
                firstFolderId?.let { loadFavoriteItems(it, forceRefresh = true) }
            }
        }

        /**
         * 加载收藏夹视频列表。
         *
         * @param folderId 收藏夹 ID。
         * @param forceRefresh 是否强制刷新（切换收藏夹时为 true）。
         */
        fun loadFavoriteItems(
            folderId: Long,
            forceRefresh: Boolean = false,
        ) {
            viewModelScope.launch {
                val current = _uiState.value
                if (current.favoriteLoading) return@launch

                if (forceRefresh || folderId != current.currentFolderId) {
                    favoritePageNumber = 1
                    _uiState.update {
                        it.copy(
                            favoriteItems = emptyList(),
                            favoriteHasMore = true,
                            favoriteError = false,
                            currentFolderId = folderId,
                        )
                    }
                }

                if (!current.favoriteHasMore && !forceRefresh) return@launch

                _uiState.update { it.copy(favoriteLoading = true, favoriteError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val data: FavoriteFolderData =
                            favoriteRepository.getFavoriteFolderData(
                                mediaId = folderId,
                                pageNumber = favoritePageNumber,
                                preferApiType = Prefs.apiType,
                                order = _uiState.value.favoriteSortOrder.apiValue,
                            )
                        favoritePageNumber++
                        val videoItems =
                            data.medias.filter {
                                it.type ==
                                    dev.frost819.newbv.biliapi.entity.FavoriteItemType.Video
                            }
                        _uiState.update {
                            it.copy(
                                favoriteItems = it.favoriteItems + videoItems,
                                favoriteHasMore = data.hasMore,
                            )
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load favorite items for folder $folderId" }
                    _uiState.update { it.copy(favoriteError = true) }
                }

                _uiState.update { it.copy(favoriteLoading = false) }
            }
        }

        /**
         * 刷新收藏夹列表。
         */
        fun refreshFavorite() {
            _uiState.update {
                it.copy(
                    favoriteFolders = emptyList(),
                    favoriteItems = emptyList(),
                    favoriteHasMore = true,
                    favoriteError = false,
                    currentFolderId = -1L,
                )
            }
            loadFavoriteFolders()
        }

        /**
         * 切换收藏夹内容排序。
         *
         * 服务端按 [order] 全量排序后分页，切换时重置分页重新加载当前收藏夹；
         * 排序未变化时忽略（切换收藏夹 Tab 等场景的重组重入）。
         */
        fun selectFavoriteSortOrder(order: FavoriteSortOrder) {
            if (_uiState.value.favoriteSortOrder == order) return
            _uiState.update { it.copy(favoriteSortOrder = order) }
            val folderId = _uiState.value.currentFolderId
            if (folderId != -1L) {
                loadFavoriteItems(folderId, forceRefresh = true)
            }
        }

        // region 收藏夹管理

        /** 打开「新建收藏夹」弹窗。 */
        fun showCreateFavoriteFolderDialog() {
            _uiState.update {
                it.copy(favoriteFolderDialog = FavoriteFolderDialogState.Create, favoriteFolderError = null)
            }
        }

        /**
         * 打开「编辑收藏夹」弹窗。
         *
         * 列表接口不下发简介，先用列表数据打开弹窗并立即拉取完整信息回填
         * （加载完成前保存会用列表数据，简介可能被清空，故弹窗在加载中禁用保存）。
         *
         * @param folder 目标收藏夹
         */
        fun showEditFavoriteFolderDialog(folder: FavoriteFolderMetadata) {
            _uiState.update {
                it.copy(
                    favoriteFolderDialog = FavoriteFolderDialogState.Edit(folder, loadingInfo = true),
                    favoriteFolderError = null,
                )
            }
            viewModelScope.launch {
                val info =
                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            favoriteRepository.getFolderInfo(mediaId = folder.id, preferApiType = Prefs.apiType)
                        }
                    }.onFailure { error ->
                        error.rethrowUnlessTimeout()
                        logger.warn { "Load favorite folder info failed: $error" }
                    }.getOrNull()
                // 仅当用户仍停留在同一收藏夹的编辑弹窗时回填（期间可能已关闭或切换目标）
                _uiState.update { state ->
                    val dialog = state.favoriteFolderDialog
                    if (dialog is FavoriteFolderDialogState.Edit && dialog.folder.id == folder.id) {
                        state.copy(
                            favoriteFolderDialog =
                                FavoriteFolderDialogState.Edit(
                                    folder = info ?: dialog.folder,
                                    loadingInfo = false,
                                ),
                        )
                    } else {
                        state
                    }
                }
            }
        }

        /**
         * 保存收藏夹弹窗（新建或编辑）。
         *
         * 成功后关闭弹窗并重载收藏夹列表（编辑时保留当前夹）；失败时弹窗保持打开并显示错误。
         *
         * @param title 标题
         * @param intro 简介
         * @param isPrivate 是否仅自己可见
         */
        fun confirmFavoriteFolderDialog(
            title: String,
            intro: String,
            isPrivate: Boolean,
        ) {
            val dialog = _uiState.value.favoriteFolderDialog ?: return
            if (_uiState.value.favoriteFolderBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(favoriteFolderBusy = true, favoriteFolderError = null) }
                runCatching {
                    when (dialog) {
                        FavoriteFolderDialogState.Create ->
                            favoriteRepository.createFolder(
                                title = title,
                                intro = intro,
                                isPrivate = isPrivate,
                                preferApiType = Prefs.apiType,
                            )

                        is FavoriteFolderDialogState.Edit ->
                            favoriteRepository.editFolder(
                                mediaId = dialog.folder.id,
                                title = title,
                                intro = intro,
                                isPrivate = isPrivate,
                                preferApiType = Prefs.apiType,
                            )
                    }
                }.onSuccess {
                    val isEdit = dialog is FavoriteFolderDialogState.Edit
                    _uiState.update { it.copy(favoriteFolderDialog = null) }
                    loadFavoriteFolders(keepCurrent = isEdit)
                    _effect.emit(PersonalUiEffect.ShowToast(if (isEdit) "已保存" else "已新建收藏夹"))
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Save favorite folder failed" }
                    _uiState.update { it.copy(favoriteFolderError = error.message ?: "未知错误") }
                }
                _uiState.update { it.copy(favoriteFolderBusy = false) }
            }
        }

        /** 关闭收藏夹弹窗（保存进行中不可关闭）。 */
        fun dismissFavoriteFolderDialog() {
            if (_uiState.value.favoriteFolderBusy) return
            _uiState.update { it.copy(favoriteFolderDialog = null, favoriteFolderError = null) }
        }

        /**
         * 删除收藏夹。
         *
         * 删除的是当前夹时先清空内容区，再重载列表（会自动选中第一个夹）。
         *
         * @param folder 目标收藏夹
         */
        fun deleteFavoriteFolder(folder: FavoriteFolderMetadata) {
            launchFolderAction(
                successMessage = "已删除收藏夹",
                action = {
                    favoriteRepository.deleteFolders(mediaIds = listOf(folder.id), preferApiType = Prefs.apiType)
                },
            ) {
                if (_uiState.value.currentFolderId == folder.id) {
                    _uiState.update { it.copy(currentFolderId = -1L, favoriteItems = emptyList()) }
                }
                loadFavoriteFolders()
            }
        }

        /**
         * 清理收藏夹内失效内容，完成后重载当前夹的视频列表。
         *
         * @param folder 目标收藏夹（须为当前夹，否则只清理不重载）
         */
        fun cleanFavoriteFolderInvalid(folder: FavoriteFolderMetadata) {
            launchFolderAction(
                successMessage = "已清理失效内容",
                action = {
                    favoriteRepository.cleanFolderInvalidResources(
                        mediaId = folder.id,
                        preferApiType = Prefs.apiType,
                    )
                },
            ) {
                if (_uiState.value.currentFolderId == folder.id) {
                    loadFavoriteItems(folder.id, forceRefresh = true)
                }
            }
        }

        /**
         * 置顶收藏夹，完成后重载列表并保持在当前夹。
         *
         * @param folder 目标收藏夹
         */
        fun topFavoriteFolder(folder: FavoriteFolderMetadata) {
            launchFolderAction(
                successMessage = "已置顶",
                action = {
                    favoriteRepository.topFolder(mediaId = folder.id, preferApiType = Prefs.apiType)
                },
            ) {
                loadFavoriteFolders(keepCurrent = true)
            }
        }

        /**
         * 收藏夹管理操作的统一执行器：置忙 → 执行 → 成功回调 + 提示 / 失败提示 → 复位。
         *
         * @param successMessage 成功提示文案
         * @param action 实际操作（抛异常视为失败）
         * @param onSuccess 成功后的收尾（重载列表等）
         */
        private fun launchFolderAction(
            successMessage: String,
            action: suspend () -> Unit,
            onSuccess: () -> Unit = {},
        ) {
            if (_uiState.value.favoriteFolderBusy) return
            viewModelScope.launch {
                _uiState.update { it.copy(favoriteFolderBusy = true) }
                runCatching { action() }
                    .onSuccess {
                        onSuccess()
                        _effect.emit(PersonalUiEffect.ShowToast(successMessage))
                    }
                    .onFailure { error ->
                        error.rethrowUnlessTimeout()
                        logger.error(error) { "Favorite folder action failed" }
                        _effect.emit(
                            PersonalUiEffect.ShowToast("操作失败: ${error.message ?: "未知错误"}"),
                        )
                    }
                _uiState.update { it.copy(favoriteFolderBusy = false) }
            }
        }

        // endregion

        // region Subscription（我的订阅：订阅的收藏夹/合集）

        /**
         * 加载订阅（收藏的收藏夹/合集）列表。
         *
         * 使用页码分页，每页 20 条。
         */
        fun loadSubscriptionFolders() {
            viewModelScope.launch {
                val current = _uiState.value
                if (current.subscriptionLoading || !current.subscriptionHasMore) return@launch

                _uiState.update { it.copy(subscriptionLoading = true, subscriptionError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val data =
                            favoriteRepository.getCollectedFavoriteFolderList(
                                mid = Prefs.uid,
                                pageNumber = subscriptionPageNumber,
                            )
                        subscriptionPageNumber++
                        _uiState.update {
                            it.copy(
                                subscriptionFolders = it.subscriptionFolders + data.folders,
                                subscriptionHasMore = data.hasMore,
                            )
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load subscription folders" }
                    _uiState.update { it.copy(subscriptionError = true) }
                }

                _uiState.update { it.copy(subscriptionLoading = false) }
            }
        }

        /**
         * 加载订阅夹/合集的视频列表。
         *
         * 订阅的收藏夹走收藏夹详情接口，订阅的合集走合集内容接口。
         *
         * @param folder 订阅夹/合集。
         * @param forceRefresh 是否强制刷新（进入订阅夹时为 true）。
         */
        fun loadSubscriptionItems(
            folder: CollectedFavoriteFolder,
            forceRefresh: Boolean = false,
        ) {
            viewModelScope.launch {
                val current = _uiState.value
                if (current.subscriptionItemsLoading) return@launch

                if (forceRefresh || folder != current.currentSubscriptionFolder) {
                    subscriptionItemsPageNumber = 1
                    _uiState.update {
                        it.copy(
                            subscriptionItems = emptyList(),
                            subscriptionItemsHasMore = true,
                            subscriptionItemsError = false,
                            currentSubscriptionFolder = folder,
                        )
                    }
                }

                if (!_uiState.value.subscriptionItemsHasMore && !forceRefresh) return@launch

                _uiState.update { it.copy(subscriptionItemsLoading = true, subscriptionItemsError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val data: FavoriteFolderData =
                            if (folder.type == CollectedFavoriteType.Season) {
                                favoriteRepository.getCollectedSeasonData(
                                    seasonId = folder.id,
                                    pageNumber = subscriptionItemsPageNumber,
                                )
                            } else {
                                favoriteRepository.getFavoriteFolderData(
                                    mediaId = folder.id,
                                    pageNumber = subscriptionItemsPageNumber,
                                    preferApiType = Prefs.apiType,
                                    order = _uiState.value.subscriptionSortOrder.apiValue,
                                )
                            }
                        subscriptionItemsPageNumber++
                        val videoItems = data.medias.filter { it.type == FavoriteItemType.Video }
                        _uiState.update {
                            it.copy(
                                subscriptionItems = it.subscriptionItems + videoItems,
                                subscriptionItemsHasMore = data.hasMore,
                            )
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load subscription items for folder ${folder.id}" }
                    _uiState.update { it.copy(subscriptionItemsError = true) }
                }

                _uiState.update { it.copy(subscriptionItemsLoading = false) }
            }
        }

        /**
         * 退出当前订阅夹/合集，返回订阅列表。
         */
        fun exitSubscriptionFolder() {
            _uiState.update {
                it.copy(
                    subscriptionItems = emptyList(),
                    subscriptionItemsHasMore = false,
                    subscriptionItemsError = false,
                    currentSubscriptionFolder = null,
                )
            }
        }

        /**
         * 切换订阅夹内容排序（仅订阅的收藏夹生效；合集接口不支持排序）。
         *
         * 服务端按 [order] 全量排序后分页，切换时重置分页重新加载当前订阅夹。
         */
        fun selectSubscriptionSortOrder(order: FavoriteSortOrder) {
            if (_uiState.value.subscriptionSortOrder == order) return
            _uiState.update { it.copy(subscriptionSortOrder = order) }
            _uiState.value.currentSubscriptionFolder
                ?.takeIf { it.type == CollectedFavoriteType.Folder }
                ?.let { loadSubscriptionItems(it, forceRefresh = true) }
        }

        /**
         * 刷新订阅列表。
         */
        fun refreshSubscription() {
            subscriptionPageNumber = 1
            subscriptionItemsPageNumber = 1
            _uiState.update {
                it.copy(
                    subscriptionFolders = emptyList(),
                    subscriptionHasMore = true,
                    subscriptionError = false,
                    subscriptionItems = emptyList(),
                    subscriptionItemsHasMore = false,
                    subscriptionItemsError = false,
                    currentSubscriptionFolder = null,
                )
            }
            loadSubscriptionFolders()
        }

        // endregion

        // region FollowingSeason

        /**
         * 加载更多追番列表。
         *
         * 使用页码分页，每页 30 条。
         */
        fun loadFollowingSeasons() {
            viewModelScope.launch {
                val current = _uiState.value
                if (current.followingLoading || !current.followingHasMore) return@launch

                _uiState.update { it.copy(followingLoading = true, followingError = false) }

                runCatching {
                    withTimeout(LOAD_TIMEOUT_MS) {
                        val data =
                            seasonRepository.getFollowingSeasons(
                                type = current.followingType,
                                status = current.followingStatus,
                                pageNumber = followingPageNumber,
                                preferApiType = Prefs.apiType,
                            )
                        followingPageNumber++
                        followingTotal = data.total
                        _uiState.update {
                            it.copy(
                                followingSeasons = it.followingSeasons + data.list,
                                followingHasMore = it.followingSeasons.size + data.list.size < followingTotal,
                            )
                        }
                    }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    logger.error(error) { "Failed to load following seasons" }
                    _uiState.update { it.copy(followingError = true) }
                }

                _uiState.update { it.copy(followingLoading = false) }
            }
        }

        /**
         * 设置追番筛选条件并重新加载。
         *
         * @param type 类型（Bangumi/Cinema）。
         * @param status 状态（All/Want/Watching/Watched）。
         */
        fun setFollowingFilter(
            type: FollowingSeasonType,
            status: FollowingSeasonStatus,
        ) {
            followingPageNumber = 1
            followingTotal = 0
            _uiState.update {
                it.copy(
                    followingType = type,
                    followingStatus = status,
                    followingSeasons = emptyList(),
                    followingHasMore = true,
                    followingError = false,
                )
            }
            loadFollowingSeasons()
        }

        /**
         * 刷新追番列表。
         */
        fun refreshFollowingSeasons() {
            followingPageNumber = 1
            followingTotal = 0
            _uiState.update {
                it.copy(
                    followingSeasons = emptyList(),
                    followingHasMore = true,
                    followingError = false,
                )
            }
            loadFollowingSeasons()
        }

        // endregion

        /**
         * 刷新指定 Tab 的数据。
         *
         * @param tab 目标 Tab。
         */
        fun refresh(tab: dev.frost819.newbv.data.datastore.PersonalTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView -> refreshToView()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.History -> refreshHistory()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.Favorite -> refreshFavorite()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.Subscription -> refreshSubscription()
                dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingSeason -> refreshFollowingSeasons()
            }
        }
    }
