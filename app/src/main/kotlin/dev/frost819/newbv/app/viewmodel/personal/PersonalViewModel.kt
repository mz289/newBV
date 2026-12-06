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
)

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
            _uiState.update { it.copy(toViewItems = emptyList(), toViewError = false) }
            loadToView()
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
                                // 按页码分页时观看行为会使条目跨页移动，按 oid 去重防重复卡片
                                historyItems = (it.historyItems + data.data).distinctBy { item -> item.oid },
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
                it.copy(historyItems = emptyList(), historyHasMore = true, historyError = false)
            }
            loadHistory()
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
                            firstFolderId = folders.first().id
                            _uiState.update { it.copy(currentFolderId = firstFolderId) }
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
