package dev.frost819.newbv.app.viewmodel.personal

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.entity.personal.FavoriteSortOrder
import dev.frost819.newbv.app.testutil.InMemoryPreferencesDataStore
import dev.frost819.newbv.biliapi.entity.CollectedFavoriteFolder
import dev.frost819.newbv.biliapi.entity.CollectedFavoriteType
import dev.frost819.newbv.biliapi.entity.FavoriteFolderData
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.FavoriteItem
import dev.frost819.newbv.biliapi.entity.FavoriteItemType
import dev.frost819.newbv.biliapi.entity.Upper
import dev.frost819.newbv.biliapi.entity.season.FollowingSeason
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonData
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonStatus
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.biliapi.entity.user.HistoryData
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
import dev.frost819.newbv.biliapi.entity.user.ToViewData
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItemType
import dev.frost819.newbv.biliapi.repositories.FavoriteRepository
import dev.frost819.newbv.biliapi.repositories.HistoryRepository
import dev.frost819.newbv.biliapi.repositories.SeasonRepository
import dev.frost819.newbv.biliapi.repositories.ToViewRepository
import dev.frost819.newbv.data.datastore.Prefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * [PersonalViewModel] 的单元测试。
 *
 * 验证稍后再看、历史、收藏、追番四个 Tab 的数据加载、分页、刷新、筛选逻辑。
 * 使用 MockK mock 四个 Repository。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PersonalViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var toViewRepo: ToViewRepository
    private lateinit var historyRepo: HistoryRepository
    private lateinit var favoriteRepo: FavoriteRepository
    private lateinit var seasonRepo: SeasonRepository
    private lateinit var viewModel: PersonalViewModel

    companion object {
        private lateinit var testDataStore: DataStore<Preferences>

        @JvmStatic
        @BeforeAll
        fun initPrefs() {
            Prefs.resetForTesting()
            testDataStore = InMemoryPreferencesDataStore()
            Prefs.init(testDataStore)
            Prefs.isLogin = true
        }

        @JvmStatic
        @AfterAll
        fun cleanup() {
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        Prefs.isLogin = true
        toViewRepo = mockk()
        historyRepo = mockk()
        favoriteRepo = mockk()
        seasonRepo = mockk()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): PersonalViewModel {
        viewModel =
            PersonalViewModel(
                toViewRepository = toViewRepo,
                historyRepository = historyRepo,
                favoriteRepository = favoriteRepo,
                seasonRepository = seasonRepo,
            )
        return viewModel
    }

    private fun fakeToViewItem(
        aid: Long,
        progress: Int = 100,
        duration: Int = 300,
    ) = ToViewItem(
        oid = aid,
        bvid = "BV$aid",
        cid = aid * 10,
        kid = 0,
        epid = null,
        seasonId = null,
        title = "视频 $aid",
        cover = "http://example.com/cover.jpg",
        author = "UP主",
        mid = 100L,
        duration = duration,
        progress = progress,
        type = ToViewItemType.Archive,
    )

    private fun fakeToViewData(items: List<ToViewItem>) =
        ToViewData(
            cursor = 0,
            data = items,
        )

    private fun fakeHistoryItem(
        aid: Long,
        progress: Int = 100,
        duration: Int = 300,
    ) = HistoryItem(
        oid = aid,
        bvid = "BV$aid",
        cid = aid * 10,
        kid = 0,
        epid = null,
        seasonId = null,
        title = "历史 $aid",
        cover = "http://example.com/cover.jpg",
        author = "UP主",
        mid = 100L,
        duration = duration,
        progress = progress,
        type = HistoryItemType.Archive,
    )

    private fun fakeHistoryData(
        items: List<HistoryItem>,
        cursor: Long,
    ) = HistoryData(
        cursor = cursor,
        data = items,
    )

    private fun fakeFolder(
        id: Long,
        title: String = "收藏夹$id",
    ) = FavoriteFolderMetadata(
        id = id,
        fid = id,
        mid = 1L,
        title = title,
        cover = null,
        videoInThisFav = false,
        mediaCount = 10,
    )

    private fun fakeFavoriteItem(id: Long) =
        FavoriteItem(
            id = id,
            type = FavoriteItemType.Video,
            title = "收藏 $id",
            cover = "http://example.com/cover.jpg",
            intro = "",
            page = 1,
            duration = 300,
            upper = Upper(mid = 100L, name = "UP主", face = ""),
            link = "",
            pubtime = 0L,
            bvid = "BV$id",
        )

    private fun fakeFavoriteFolderData(
        items: List<FavoriteItem>,
        hasMore: Boolean,
    ) = FavoriteFolderData(
        info = fakeFolder(1),
        medias = items,
        hasMore = hasMore,
    )

    private fun fakeFollowingSeason(id: Int) =
        FollowingSeason(
            seasonId = id,
            title = "番剧 $id",
            cover = "http://example.com/cover.jpg",
        )

    private fun fakeFollowingSeasonData(
        items: List<FollowingSeason>,
        total: Int,
    ) = FollowingSeasonData(
        list = items,
        total = total,
    )

    // region ToView

    @Test
    fun `loadToView loads items successfully`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).hasSize(2)
            assertThat(vm.uiState.value.toViewLoading).isFalse()
            assertThat(vm.uiState.value.toViewError).isFalse()
        }

    @Test
    fun `loadToView sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } throws RuntimeException("network error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).isEmpty()
            assertThat(vm.uiState.value.toViewError).isTrue()
            assertThat(vm.uiState.value.toViewLoading).isFalse()
        }

    @Test
    fun `delToView removes item from list`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)
            coEvery { toViewRepo.delToView(any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.delToView(aid = 1)
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).hasSize(1)
            assertThat(vm.uiState.value.toViewItems[0].oid).isEqualTo(2)
        }

    @Test
    fun `refreshToView clears and reloads`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeToViewItem(1))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).hasSize(1)

            val items2 = listOf(fakeToViewItem(3), fakeToViewItem(4))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items2)

            vm.refreshToView()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).hasSize(2)
            assertThat(vm.uiState.value.toViewItems[0].oid).isEqualTo(3)
        }

    // endregion

    // region History

    @Test
    fun `loadHistory loads items with cursor pagination`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeHistoryItem(1), fakeHistoryItem(2))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items1, cursor = 100)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(2)
            assertThat(vm.uiState.value.historyHasMore).isTrue()
        }

    @Test
    fun `loadHistory stops when cursor is 0`() =
        runTest(testDispatcher) {
            val items = listOf(fakeHistoryItem(1))
            coEvery { historyRepo.getHistories(any(), any()) } returns fakeHistoryData(items, cursor = 0)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(1)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    @Test
    fun `loadHistory sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } throws RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).isEmpty()
            assertThat(vm.uiState.value.historyError).isTrue()
        }

    @Test
    fun `refreshHistory resets cursor and reloads`() =
        runTest(testDispatcher) {
            val items1 = listOf(fakeHistoryItem(1))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items1, cursor = 100)

            val vm = createViewModel()
            advanceUntilIdle()

            val items2 = listOf(fakeHistoryItem(2))
            coEvery { historyRepo.getHistories(0, any()) } returns fakeHistoryData(items2, cursor = 0)

            vm.refreshHistory()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).hasSize(1)
            assertThat(
                vm.uiState.value.historyItems[0]
                    .oid,
            ).isEqualTo(2)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    // endregion

    // region Favorite

    @Test
    fun `loadFavoriteFolders loads folders and first folder items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1), fakeFolder(2))
            val items = listOf(fakeFavoriteItem(10), fakeFavoriteItem(11))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(items, hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).hasSize(2)
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1)
            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
        }

    @Test
    fun `loadFavoriteItems switches folder and loads new items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1), fakeFolder(2))
            val items1 = listOf(fakeFavoriteItem(10))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(items1, hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1)
            assertThat(vm.uiState.value.favoriteItems).hasSize(1)

            val items2 = listOf(fakeFavoriteItem(20), fakeFavoriteItem(21))
            coEvery { favoriteRepo.getFavoriteFolderData(2, any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(items2, hasMore = false)

            vm.loadFavoriteItems(2, forceRefresh = true)
            advanceUntilIdle()

            assertThat(vm.uiState.value.currentFolderId).isEqualTo(2)
            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(20)
        }

    @Test
    fun `loadFavoriteFolders sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } throws
                RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).isEmpty()
            assertThat(vm.uiState.value.favoriteError).isTrue()
        }

    @Test
    fun `selectFavoriteSortOrder reloads folder with server order`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            vm.selectFavoriteSortOrder(FavoriteSortOrder.MostPlay)
            advanceUntilIdle()

            // 排序参数透传给服务端（数据驱动排序，非本地排序）
            coVerify {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 1,
                    any(),
                    any(),
                    any(),
                    order = FavoriteSortOrder.MostPlay.apiValue,
                )
            }
            assertThat(vm.uiState.value.favoriteSortOrder).isEqualTo(FavoriteSortOrder.MostPlay)
            assertThat(vm.uiState.value.favoriteItems).hasSize(1)
        }

    @Test
    fun `selectFavoriteSortOrder ignores same order`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            val itemsBefore = vm.uiState.value.favoriteItems
            vm.selectFavoriteSortOrder(FavoriteSortOrder.RecentFav)
            advanceUntilIdle()

            // 相同排序不触发重载（切换 Tab 等重组重入场景）
            coVerify(exactly = 1) {
                favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any())
            }
            assertThat(vm.uiState.value.favoriteItems).isEqualTo(itemsBefore)
        }

    @Test
    fun `selectSubscriptionSortOrder reloads folder type with server order`() =
        runTest(testDispatcher) {
            val folder =
                CollectedFavoriteFolder(
                    id = 7,
                    title = "订阅夹",
                    cover = "https://example.com/c.jpg",
                    intro = "",
                    upper = Upper(mid = 1, name = "UP", face = ""),
                    mediaCount = 1,
                    type = CollectedFavoriteType.Folder,
                )
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            vm.loadSubscriptionItems(folder, forceRefresh = true)
            advanceUntilIdle()

            vm.selectSubscriptionSortOrder(FavoriteSortOrder.MostPlay)
            advanceUntilIdle()

            coVerify {
                favoriteRepo.getFavoriteFolderData(
                    mediaId = 7,
                    any(),
                    any(),
                    any(),
                    order = FavoriteSortOrder.MostPlay.apiValue,
                )
            }
            assertThat(vm.uiState.value.subscriptionSortOrder).isEqualTo(FavoriteSortOrder.MostPlay)
        }

    @Test
    fun `selectSubscriptionSortOrder skips season type`() =
        runTest(testDispatcher) {
            val season =
                CollectedFavoriteFolder(
                    id = 8,
                    title = "订阅合集",
                    cover = "https://example.com/s.jpg",
                    intro = "",
                    upper = Upper(mid = 1, name = "UP", face = ""),
                    mediaCount = 1,
                    type = CollectedFavoriteType.Season,
                )
            coEvery { favoriteRepo.getCollectedSeasonData(any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            vm.loadSubscriptionItems(season, forceRefresh = true)
            advanceUntilIdle()

            vm.selectSubscriptionSortOrder(FavoriteSortOrder.MostPlay)
            advanceUntilIdle()

            // 合集内容接口不支持排序：状态更新但不重载
            assertThat(vm.uiState.value.subscriptionSortOrder).isEqualTo(FavoriteSortOrder.MostPlay)
            coVerify(exactly = 1) { favoriteRepo.getCollectedSeasonData(any(), any()) }
            coVerify(exactly = 0) { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) }
        }

    // endregion

    // region FollowingSeason

    @Test
    fun `loadFollowingSeasons loads items with pagination`() =
        runTest(testDispatcher) {
            val seasons = listOf(fakeFollowingSeason(1), fakeFollowingSeason(2))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons, total = 5)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(vm.uiState.value.followingHasMore).isTrue()
        }

    @Test
    fun `loadFollowingSeasons stops when all loaded`() =
        runTest(testDispatcher) {
            val seasons = listOf(fakeFollowingSeason(1), fakeFollowingSeason(2))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons, total = 2)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(vm.uiState.value.followingHasMore).isFalse()
        }

    @Test
    fun `loadFollowingSeasons sets error on failure`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } throws
                RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).isEmpty()
            assertThat(vm.uiState.value.followingError).isTrue()
        }

    @Test
    fun `setFollowingFilter resets and reloads with new filter`() =
        runTest(testDispatcher) {
            val seasons1 = listOf(fakeFollowingSeason(1))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons1, total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(1)

            val seasons2 = listOf(fakeFollowingSeason(10), fakeFollowingSeason(11))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons2, total = 2)

            vm.setFollowingFilter(FollowingSeasonType.Cinema, FollowingSeasonStatus.Watching)
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(vm.uiState.value.followingStatus).isEqualTo(FollowingSeasonStatus.Watching)
            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
        }

    // endregion

    // region refresh(tab)

    @Test
    fun `refresh dispatches to correct tab method`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)

            val vm = createViewModel()
            advanceUntilIdle()

            val newItems = listOf(fakeToViewItem(99))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(newItems)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.ToView)
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems[0].oid).isEqualTo(99)
        }

    // endregion

    @Test
    fun `delToView with viewed true removes item from list`() =
        runTest(testDispatcher) {
            val items = listOf(fakeToViewItem(1), fakeToViewItem(2))
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(items)
            coEvery { toViewRepo.delToView(any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.delToView(aid = 1, viewed = true)
            advanceUntilIdle()

            coVerify { toViewRepo.delToView(aid = 1, viewed = true, preferApiType = any()) }
            assertThat(vm.uiState.value.toViewItems).hasSize(1)
            assertThat(vm.uiState.value.toViewItems[0].oid).isEqualTo(2)
        }

    @Test
    fun `loadHistory is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 100,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadHistory()
            advanceUntilIdle()

            coVerify(exactly = 2) { historyRepo.getHistories(any(), any()) }
        }

    @Test
    fun `loadHistory is no-op when hasMore is false`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 0,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyHasMore).isFalse()

            vm.loadHistory()
            advanceUntilIdle()

            coVerify(exactly = 1) { historyRepo.getHistories(any(), any()) }
        }

    @Test
    fun `loadFavoriteItems pagination loads multiple pages`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = true)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(1)

            vm.loadFavoriteItems(1)
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(2)
        }

    @Test
    fun `loadFavoriteItems filters non-video items`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            val videoItem = fakeFavoriteItem(10)
            val nonVideoItem = fakeFavoriteItem(11).copy(type = FavoriteItemType.Audio)
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                FavoriteFolderData(info = fakeFolder(1), medias = listOf(videoItem, nonVideoItem), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteItems).hasSize(1)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(10)
        }

    @Test
    fun `loadFavoriteItems failure sets error`() =
        runTest(testDispatcher) {
            val folders = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } throws RuntimeException("error")

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteError).isTrue()
            assertThat(vm.uiState.value.favoriteLoading).isFalse()
        }

    @Test
    fun `refreshFavorite clears and reloads`() =
        runTest(testDispatcher) {
            val folders1 = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders1
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolders).hasSize(1)

            val folders2 = listOf(fakeFolder(2, "新收藏夹"))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders2
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = false)

            vm.refreshFavorite()
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.favoriteFolders[0]
                    .id,
            ).isEqualTo(2)
            assertThat(
                vm.uiState.value.favoriteItems[0]
                    .id,
            ).isEqualTo(20)
        }

    @Test
    fun `refreshFollowingSeasons clears and reloads`() =
        runTest(testDispatcher) {
            val seasons1 = listOf(fakeFollowingSeason(1))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons1, total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(1)

            val seasons2 = listOf(fakeFollowingSeason(10), fakeFollowingSeason(11))
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(seasons2, total = 2)

            vm.refreshFollowingSeasons()
            advanceUntilIdle()

            assertThat(vm.uiState.value.followingSeasons).hasSize(2)
            assertThat(
                vm.uiState.value.followingSeasons[0]
                    .seasonId,
            ).isEqualTo(10)
        }

    @Test
    fun `loadFollowingSeasons is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadFollowingSeasons()
            advanceUntilIdle()

            coVerify(exactly = 1) { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `refresh History tab resets cursor and reloads`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(1)),
                    cursor = 100,
                )
            val vm = createViewModel()
            advanceUntilIdle()

            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(
                    listOf(fakeHistoryItem(99)),
                    cursor = 0,
                )

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.History)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.historyItems[0]
                    .oid,
            ).isEqualTo(99)
            assertThat(vm.uiState.value.historyHasMore).isFalse()
        }

    @Test
    fun `refresh Favorite tab clears and reloads`() =
        runTest(testDispatcher) {
            val folders1 = listOf(fakeFolder(1))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders1
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(10)), hasMore = false)

            val vm = createViewModel()
            advanceUntilIdle()

            val folders2 = listOf(fakeFolder(2))
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns folders2
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(listOf(fakeFavoriteItem(20)), hasMore = false)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.Favorite)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.favoriteFolders[0]
                    .id,
            ).isEqualTo(2)
        }

    @Test
    fun `refresh FollowingSeason tab clears and reloads`() =
        runTest(testDispatcher) {
            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(1)), total = 1)

            val vm = createViewModel()
            advanceUntilIdle()

            coEvery { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) } returns
                fakeFollowingSeasonData(listOf(fakeFollowingSeason(99)), total = 1)

            vm.refresh(dev.frost819.newbv.data.datastore.PersonalTopNavItem.FollowingSeason)
            advanceUntilIdle()

            assertThat(
                vm.uiState.value.followingSeasons[0]
                    .seasonId,
            ).isEqualTo(99)
        }

    @Test
    fun `init does not load data when not logged in`() =
        runTest(testDispatcher) {
            Prefs.isLogin = false
            val vm = createViewModel()
            advanceUntilIdle()

            coVerify(exactly = 0) { toViewRepo.getToView(any(), any()) }
            coVerify(exactly = 0) { historyRepo.getHistories(any(), any()) }
            coVerify(exactly = 0) { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) }
            coVerify(exactly = 0) { seasonRepo.getFollowingSeasons(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `loadToView is no-op when already loading`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns
                fakeToViewData(
                    listOf(fakeToViewItem(1)),
                )
            val vm = createViewModel()
            advanceUntilIdle()

            vm.loadToView()
            advanceUntilIdle()

            coVerify(exactly = 2) { toViewRepo.getToView(any(), any()) }
        }

    // region 多选与收藏夹管理

    @Test
    fun `toggleToViewSelectionMode enters and clears selection`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns
                fakeToViewData(listOf(fakeToViewItem(1), fakeToViewItem(2)))

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleToViewSelectionMode()
            vm.toggleToViewSelected(1)
            vm.toggleToViewSelected(2)

            assertThat(vm.uiState.value.toViewSelectionMode).isTrue()
            assertThat(vm.uiState.value.toViewSelectedAids).containsExactly(1L, 2L)

            vm.toggleToViewSelectionMode()

            assertThat(vm.uiState.value.toViewSelectionMode).isFalse()
            assertThat(vm.uiState.value.toViewSelectedAids).isEmpty()
        }

    @Test
    fun `deleteSelectedToView removes selected items and exits mode when empty`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns
                fakeToViewData(listOf(fakeToViewItem(1), fakeToViewItem(2)))
            coEvery { toViewRepo.delToViewBatch(any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleToViewSelectionMode()
            vm.toggleToViewSelected(1)
            vm.toggleToViewSelected(2)
            vm.deleteSelectedToView()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).isEmpty()
            assertThat(vm.uiState.value.toViewSelectionMode).isFalse()
            assertThat(vm.uiState.value.toViewBusy).isFalse()
            coVerify(exactly = 1) { toViewRepo.delToViewBatch(eq(listOf(1L, 2L)), any()) }
        }

    @Test
    fun `deleteSelectedToView keeps items on failure`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns
                fakeToViewData(listOf(fakeToViewItem(1)))
            coEvery { toViewRepo.delToViewBatch(any(), any()) } throws RuntimeException("network")

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleToViewSelectionMode()
            vm.toggleToViewSelected(1)
            vm.deleteSelectedToView()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).hasSize(1)
            assertThat(vm.uiState.value.toViewSelectedAids).containsExactly(1L)
            assertThat(vm.uiState.value.toViewBusy).isFalse()
        }

    @Test
    fun `clearToView clears list and exits selection mode`() =
        runTest(testDispatcher) {
            coEvery { toViewRepo.getToView(any(), any()) } returns fakeToViewData(listOf(fakeToViewItem(1)))
            coEvery { toViewRepo.clearToView(any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleToViewSelectionMode()
            vm.clearToView()
            advanceUntilIdle()

            assertThat(vm.uiState.value.toViewItems).isEmpty()
            assertThat(vm.uiState.value.toViewSelectionMode).isFalse()
            coVerify(exactly = 1) { toViewRepo.clearToView(any()) }
        }

    @Test
    fun `deleteSelectedHistory removes selected items and keeps selection mode with remaining`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(listOf(fakeHistoryItem(10), fakeHistoryItem(11)), cursor = 123)
            coEvery { historyRepo.deleteHistory(any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleHistorySelectionMode()
            vm.toggleHistorySelected(vm.uiState.value.historyItems[0])
            vm.deleteSelectedHistory()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems.map { it.oid }).containsExactly(11L)
            assertThat(vm.uiState.value.historySelectionMode).isTrue()
            assertThat(vm.uiState.value.historySelectedKeys).isEmpty()
            coVerify(exactly = 1) { historyRepo.deleteHistory(any(), any()) }
        }

    @Test
    fun `clearHistory clears list and exits selection mode`() =
        runTest(testDispatcher) {
            coEvery { historyRepo.getHistories(any(), any()) } returns
                fakeHistoryData(listOf(fakeHistoryItem(10)), cursor = 123)
            coEvery { historyRepo.clearHistory(any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.toggleHistorySelectionMode()
            vm.clearHistory()
            advanceUntilIdle()

            assertThat(vm.uiState.value.historyItems).isEmpty()
            assertThat(vm.uiState.value.historySelectionMode).isFalse()
            coVerify(exactly = 1) { historyRepo.clearHistory(any()) }
        }

    @Test
    fun `showCreateFavoriteFolderDialog and confirm create folder and close dialog`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1))
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(emptyList(), hasMore = false)
            coEvery { favoriteRepo.createFolder(any(), any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.showCreateFavoriteFolderDialog()
            assertThat(vm.uiState.value.favoriteFolderDialog).isEqualTo(FavoriteFolderDialogState.Create)

            vm.confirmFavoriteFolderDialog("新夹", "简介", isPrivate = true)
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolderDialog).isNull()
            assertThat(vm.uiState.value.favoriteFolderBusy).isFalse()
            coVerify(exactly = 1) {
                favoriteRepo.createFolder(eq("新夹"), eq("简介"), eq(true), any())
            }
        }

    @Test
    fun `showEditFavoriteFolderDialog loads full info before save`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1))
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(emptyList(), hasMore = false)
            coEvery { favoriteRepo.getFolderInfo(any(), any()) } returns
                fakeFolder(1).copy(intro = "旧简介", isPrivate = true)
            coEvery { favoriteRepo.editFolder(any(), any(), any(), any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.showEditFavoriteFolderDialog(fakeFolder(1))
            advanceUntilIdle()

            val dialog = vm.uiState.value.favoriteFolderDialog as FavoriteFolderDialogState.Edit
            assertThat(dialog.loadingInfo).isFalse()
            assertThat(dialog.folder.intro).isEqualTo("旧简介")
            assertThat(dialog.folder.isPrivate).isTrue()

            vm.confirmFavoriteFolderDialog("新标题", "新简介", isPrivate = false)
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolderDialog).isNull()
            coVerify(exactly = 1) {
                favoriteRepo.editFolder(eq(1L), eq("新标题"), eq("新简介"), eq(false), any())
            }
        }

    @Test
    fun `edit favorite folder failure keeps dialog open with error`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1))
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(emptyList(), hasMore = false)
            coEvery { favoriteRepo.getFolderInfo(any(), any()) } returns fakeFolder(1)
            coEvery { favoriteRepo.editFolder(any(), any(), any(), any(), any()) } throws
                RuntimeException("title too long")

            val vm = createViewModel()
            advanceUntilIdle()

            vm.showEditFavoriteFolderDialog(fakeFolder(1))
            advanceUntilIdle()
            vm.confirmFavoriteFolderDialog("新标题", "", isPrivate = false)
            advanceUntilIdle()

            assertThat(vm.uiState.value.favoriteFolderDialog).isInstanceOf(FavoriteFolderDialogState.Edit::class.java)
            assertThat(vm.uiState.value.favoriteFolderError).isEqualTo("title too long")
            assertThat(vm.uiState.value.favoriteFolderBusy).isFalse()
        }

    @Test
    fun `deleteFavoriteFolder calls repository and reloads folders`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(1), fakeFolder(2))
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(emptyList(), hasMore = false)
            coEvery { favoriteRepo.deleteFolders(any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()

            vm.deleteFavoriteFolder(fakeFolder(1))
            advanceUntilIdle()

            coVerify(exactly = 1) { favoriteRepo.deleteFolders(eq(listOf(1L)), any()) }
            assertThat(vm.uiState.value.favoriteFolderBusy).isFalse()
        }

    @Test
    fun `topFavoriteFolder keeps current folder after reload`() =
        runTest(testDispatcher) {
            coEvery { favoriteRepo.getAllFavoriteFolderMetadataList(any(), any(), any(), any()) } returns
                listOf(fakeFolder(2), fakeFolder(1))
            coEvery { favoriteRepo.getFavoriteFolderData(any(), any(), any(), any(), any()) } returns
                fakeFavoriteFolderData(emptyList(), hasMore = false)
            coEvery { favoriteRepo.topFolder(any(), any()) } returns Unit

            val vm = createViewModel()
            advanceUntilIdle()
            vm.loadFavoriteItems(folderId = 1, forceRefresh = true)
            advanceUntilIdle()
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1L)

            vm.topFavoriteFolder(fakeFolder(1))
            advanceUntilIdle()

            coVerify(exactly = 1) { favoriteRepo.topFolder(eq(1L), any()) }
            // 列表顺序变为 [2, 1]，仍停留在原来的 1 号收藏夹
            assertThat(vm.uiState.value.currentFolderId).isEqualTo(1L)
        }

    // endregion
}
