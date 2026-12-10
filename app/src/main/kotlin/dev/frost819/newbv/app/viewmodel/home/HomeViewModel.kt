package dev.frost819.newbv.app.viewmodel.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.frost819.newbv.app.data.AccountRepositoryImpl
import dev.frost819.newbv.app.viewmodel.common.LOAD_TIMEOUT_MS
import dev.frost819.newbv.app.viewmodel.common.rethrowUnlessTimeout
import dev.frost819.newbv.biliapi.entity.home.RecommendPage
import dev.frost819.newbv.biliapi.entity.rank.PopularVideoPage
import dev.frost819.newbv.biliapi.entity.rank.RankRegion
import dev.frost819.newbv.biliapi.entity.rank.RankVideo
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.user.DynamicVideo
import dev.frost819.newbv.biliapi.repositories.RecommendVideoRepository
import dev.frost819.newbv.biliapi.repositories.UserRepository
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/**
 * 首页 Tab 状态。
 */
data class HomeUiState(
    val recommendItems: List<UgcItem> = emptyList(),
    val recommendLoading: Boolean = false,
    val recommendHasMore: Boolean = true,
    val recommendError: Boolean = false,
    val popularItems: List<UgcItem> = emptyList(),
    val popularLoading: Boolean = false,
    val popularHasMore: Boolean = true,
    val popularError: Boolean = false,
    val dynamicItems: List<DynamicVideo> = emptyList(),
    val dynamicLoading: Boolean = false,
    val dynamicHasMore: Boolean = true,
    val dynamicError: Boolean = false,
    val rankItems: List<RankVideo> = emptyList(),
    val rankRegion: RankRegion = RankRegion.All,
    val rankNote: String = "",
    val rankLoading: Boolean = false,
    val rankError: Boolean = false,
    val isLogin: Boolean = false,
    val currentUid: Long = 0L,
)

/**
 * 首页 ViewModel。
 *
 * 管理推荐、热门、动态、排行四个 Tab 的数据加载、分页、刷新。
 * 使用 [StateFlow] 暴露状态，UI 通过 [uiState] 观察。
 *
 * @property recommendVideoRepository 推荐/热门数据仓库。
 * @property userRepository 动态数据仓库。
 * @property accountRepository 账户仓库（监听登录状态变化）。
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val recommendVideoRepository: RecommendVideoRepository,
        private val userRepository: UserRepository,
        private val accountRepository: AccountRepositoryImpl,
    ) : ViewModel() {
        private val logger = Loggers.get("HomeViewModel")

        private val _uiState = MutableStateFlow(HomeUiState())
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        private var recommendNextPage = RecommendPage()
        private var popularNextPage = PopularVideoPage()
        private var dynamicCurrentPage = 0
        private var dynamicHistoryOffset: String? = null
        private var dynamicUpdateBaseline: String? = null
        private var recommendJob: Job? = null
        private var popularJob: Job? = null
        private var dynamicJob: Job? = null
        private var rankJob: Job? = null

        init {
            _uiState.update { it.copy(isLogin = Prefs.isLogin, currentUid = Prefs.uid) }
            loadRecommend()
            loadPopular()
            if (Prefs.isLogin) loadDynamic()
            // 排行榜不个性化、不随账号变化，仅在该 Tab 首次进入时加载；
            // 若它被设为首页置顶 Tab，初始进入不会触发 onTabSelected，需在此主动加载
            if (Prefs.firstHomeTopNavItem == dev.frost819.newbv.data.datastore.HomeTopNavItem.Ranking) {
                loadRanking()
            }

            viewModelScope.launch {
                accountRepository.uiState
                    .map { it.uid to it.isLogin }
                    .distinctUntilChanged()
                    .collect { (uid, isLogin) ->
                        if (isLogin != _uiState.value.isLogin) {
                            _uiState.update { it.copy(currentUid = uid) }
                            updateLoginState(isLogin)
                        } else if (isLogin && uid != 0L && uid != _uiState.value.currentUid) {
                            onUserSwitched(uid)
                        }
                    }
            }
        }

        /**
         * 加载推荐视频。
         *
         * 列表为空时视为首次加载，连续请求直到 >= 24 条或达到 3 次上限；
         * 列表非空时视为加载更多，只请求一页。
         *
         * 每页请求使用独立的 [LOAD_TIMEOUT_MS] 超时：首次补齐首屏时某一页超时
         * 不应导致已加载的数据被标记为失败（避免"部分列表 + 报错"）。仅当列表
         * 最终为空时才置 [HomeUiState.recommendError]。
         */
        fun loadRecommend() {
            if (recommendJob?.isActive == true || !_uiState.value.recommendHasMore) return
            recommendJob =
                viewModelScope.launch {
                    val current = _uiState.value
                    if (current.recommendLoading) return@launch

                    _uiState.update { it.copy(recommendLoading = true, recommendError = false) }

                    // 首次加载（列表为空）需要连续请求补齐首屏；已有数据时每次只追加一页，
                    val isFirstLoad = current.recommendItems.isEmpty()
                    val maxLoadCount = if (isFirstLoad) 3 else 1
                    var loadCount = 0
                    var failed = false
                    while (loadCount < maxLoadCount) {
                        val data =
                            try {
                                withTimeout(LOAD_TIMEOUT_MS) {
                                    recommendVideoRepository.getRecommendVideos(
                                        page = recommendNextPage,
                                        preferApiType = Prefs.apiType,
                                    )
                                }
                            } catch (error: TimeoutCancellationException) {
                                logger.error(error) { "Load recommend videos timeout" }
                                failed = true
                                break
                            } catch (error: CancellationException) {
                                // 非超时的取消（如 ViewModel cleared）必须重新抛出，否则破坏取消机制
                                throw error
                            } catch (error: Throwable) {
                                logger.error(error) { "Failed to load recommend videos" }
                                failed = true
                                break
                            }

                        currentCoroutineContext().ensureActive()
                        recommendNextPage = data.nextPage
                        if (data.items.isEmpty()) {
                            _uiState.update { it.copy(recommendHasMore = false) }
                            break
                        }
                        _uiState.update {
                            it.copy(recommendItems = it.recommendItems + data.items)
                        }
                        loadCount++
                        if (!isFirstLoad || _uiState.value.recommendItems.size >= 24) break
                    }

                    // 首屏补齐失败时，只要已拿到部分数据就静默停止（避免"部分列表 + 报错"）；
                    // 加载更多失败则照常报错，让底部提示可重试
                val hasItems = _uiState.value.recommendItems.isNotEmpty()
                val showError = failed && (!hasItems || !isFirstLoad)
                currentCoroutineContext().ensureActive()
                    _uiState.update { it.copy(recommendLoading = false, recommendError = showError) }
                }
        }

        /**
         * 清空推荐数据并重新加载。
         */
        fun refreshRecommend() {
            recommendJob?.cancel()
            recommendNextPage = RecommendPage()
            _uiState.update {
                it.copy(
                    recommendItems = emptyList(),
                    recommendLoading = false,
                    recommendHasMore = true,
                    recommendError = false,
                )
            }
            loadRecommend()
        }

        /**
         * 加载更多热门视频。
         *
         * 超过 [LOAD_TIMEOUT_MS] 未返回时标记为加载失败。
         */
        fun loadPopular() {
            if (popularJob?.isActive == true || !_uiState.value.popularHasMore) return
            popularJob =
                viewModelScope.launch {
                    val current = _uiState.value
                    if (current.popularLoading) return@launch

                    _uiState.update { it.copy(popularLoading = true, popularError = false) }

                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            val data =
                                recommendVideoRepository.getPopularVideos(
                                    page = popularNextPage,
                                    preferApiType = Prefs.apiType,
                                )
                            currentCoroutineContext().ensureActive()
                            popularNextPage = data.nextPage
                            _uiState.update {
                                it.copy(
                                    popularItems = it.popularItems + data.list,
                                    popularHasMore = !data.noMore,
                                )
                            }
                        }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    currentCoroutineContext().ensureActive()
                        logger.error(error) { "Failed to load popular videos" }
                        _uiState.update { it.copy(popularError = true) }
                    }

                    _uiState.update { it.copy(popularLoading = false) }
                }
        }

        /**
         * 清空热门数据并重新加载。
         */
        fun refreshPopular() {
            popularJob?.cancel()
            popularNextPage = PopularVideoPage()
            _uiState.update {
                it.copy(popularItems = emptyList(), popularLoading = false, popularHasMore = true, popularError = false)
            }
            loadPopular()
        }

        /**
         * 加载更多动态视频。
         *
         * 需要登录，未登录时不执行。
         * 超过 [LOAD_TIMEOUT_MS] 未返回时标记为加载失败。
         */
        fun loadDynamic() {
            if (!_uiState.value.isLogin || dynamicJob?.isActive == true) return
            dynamicJob =
                viewModelScope.launch {
                    val current = _uiState.value
                    if (current.dynamicLoading || !current.dynamicHasMore) return@launch

                    _uiState.update { it.copy(dynamicLoading = true, dynamicError = false) }

                    val nextPage = dynamicCurrentPage + 1
                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            val data =
                                userRepository.getDynamicVideos(
                                    page = nextPage,
                                    offset = dynamicHistoryOffset.orEmpty(),
                                    updateBaseline = dynamicUpdateBaseline.orEmpty(),
                                    preferApiType = Prefs.apiType,
                                )
                            currentCoroutineContext().ensureActive()
                            dynamicCurrentPage = nextPage
                            dynamicHistoryOffset = data.historyOffset
                            dynamicUpdateBaseline = data.updateBaseline
                            _uiState.update {
                                it.copy(
                                    dynamicItems = it.dynamicItems + data.videos,
                                    dynamicHasMore = data.hasMore,
                                )
                            }
                        }
                }.onFailure { error ->
                    error.rethrowUnlessTimeout()
                    currentCoroutineContext().ensureActive()
                        logger.error(error) { "Failed to load dynamic videos" }
                        _uiState.update { it.copy(dynamicError = true) }
                    }

                    _uiState.update { it.copy(dynamicLoading = false) }
                }
        }

        /**
         * 清空动态数据并重新加载。
         */
        fun refreshDynamic() {
            dynamicJob?.cancel()
            dynamicCurrentPage = 0
            dynamicHistoryOffset = null
            dynamicUpdateBaseline = null
            _uiState.update {
                it.copy(dynamicItems = emptyList(), dynamicLoading = false, dynamicHasMore = true, dynamicError = false)
            }
            loadDynamic()
        }

        // region Ranking

        /**
         * 加载当前分区的排行榜。
         *
         * 排行榜接口单次返回全量（最多 100 条，无分页）；超过 [LOAD_TIMEOUT_MS] 未返回时标记为加载失败。
         * 已有加载在进行时忽略重复请求（Tab 重复进入、刷新连点）。
         */
        fun loadRanking() {
            if (rankJob?.isActive == true) return
            rankJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(rankLoading = true, rankError = false) }

                    runCatching {
                        withTimeout(LOAD_TIMEOUT_MS) {
                            val data =
                                recommendVideoRepository.getRankingVideos(
                                    rid = _uiState.value.rankRegion.rid,
                                )
                            currentCoroutineContext().ensureActive()
                            _uiState.update {
                                it.copy(rankItems = data.list, rankNote = data.note)
                            }
                        }
                    }.onFailure { error ->
                        error.rethrowUnlessTimeout()
                        currentCoroutineContext().ensureActive()
                        logger.error(error) { "Failed to load ranking videos" }
                        _uiState.update { it.copy(rankError = true) }
                    }

                    _uiState.update { it.copy(rankLoading = false) }
                }
        }

        /**
         * 切换排行榜分区并重新加载。
         *
         * @param region 目标分区；与当前相同时忽略（Tab 切回、重组重入）。
         */
        fun selectRankRegion(region: RankRegion) {
            if (_uiState.value.rankRegion == region) return
            rankJob?.cancel()
            _uiState.update {
                it.copy(
                    rankRegion = region,
                    rankItems = emptyList(),
                    rankNote = "",
                    rankError = false,
                )
            }
            loadRanking()
        }

        /** 清空排行榜数据并重新加载。 */
        fun refreshRanking() {
            rankJob?.cancel()
            _uiState.update {
                it.copy(rankItems = emptyList(), rankNote = "", rankError = false)
            }
            loadRanking()
        }

        // endregion

        /**
         * 刷新指定 Tab 的数据。
         *
         * @param tab 目标 Tab。
         */
        fun refresh(tab: dev.frost819.newbv.data.datastore.HomeTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Recommend -> refreshRecommend()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Popular -> refreshPopular()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Dynamics -> refreshDynamic()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Ranking -> refreshRanking()
            }
        }

        /**
         * 加载指定 Tab 的更多数据。
         *
         * @param tab 目标 Tab。
         */
        fun loadMore(tab: dev.frost819.newbv.data.datastore.HomeTopNavItem) {
            when (tab) {
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Recommend -> loadRecommend()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Popular -> loadPopular()
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Dynamics -> loadDynamic()
                // 排行榜单次全量返回，无分页，滚动到底不触发加载
                dev.frost819.newbv.data.datastore.HomeTopNavItem.Ranking -> Unit
            }
        }

        /**
         * 更新登录状态（登录/登出时调用）。
         */
        fun updateLoginState(isLogin: Boolean) {
            _uiState.update { it.copy(isLogin = isLogin) }
            if (isLogin) {
                if (_uiState.value.dynamicItems.isEmpty()) loadDynamic()
            } else {
                dynamicJob?.cancel()
                dynamicCurrentPage = 0
                dynamicHistoryOffset = null
                dynamicUpdateBaseline = null
                _uiState.update {
                    it.copy(
                        dynamicItems = emptyList(),
                        dynamicLoading = false,
                        dynamicHasMore = true,
                        dynamicError = false,
                        currentUid = 0L,
                    )
                }
            }
        }

        /**
         * 切换用户后刷新所有数据。
         *
         * 清空推荐/热门/动态列表并重新加载，确保展示新用户的个性化内容。
         *
         * @param uid 新用户 UID。
         */
        private fun onUserSwitched(uid: Long) {
            _uiState.update { it.copy(currentUid = uid) }
            refreshRecommend()
            refreshPopular()
            refreshDynamic()
        }
    }
