package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.FavoriteItemType
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteFolderInfo
import dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteFolderInfoListData
import dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteItem
import dev.frost819.newbv.biliapi.http.entity.user.favorite.Upper
import dev.frost819.newbv.biliapi.http.entity.user.favorite.UserFavoriteFoldersData
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * [FavoriteRepository] 的单元测试。
 *
 * 通过 MockK 模拟 [BiliHttpApi] 单例，验证收藏查询、收藏/取消收藏操作、
 * 收藏夹元数据列表获取与收藏夹内容获取的参数传递与数据转换。
 * 不依赖真实网络。
 */
class FavoriteRepositoryUnitTest {
    private lateinit var repository: FavoriteRepository
    private lateinit var authRepository: AuthRepository

    companion object {
        private const val AID = 993403941L
        private const val MID = 12345L
        private const val MEDIA_ID = 67890L
        private const val ACCESS_TOKEN = "test-access-token"
        private const val BILI_JCT = "test-bili-jct"
        private const val VIDEO_TYPE_VALUE = 2
    }

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        authRepository = AuthRepository()
        authRepository.biliJct = BILI_JCT
        authRepository.accessToken = ACCESS_TOKEN
        repository = FavoriteRepository(authRepository)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(BiliHttpApi)
    }

    // ------------------------------------------------------------------
    // checkVideoFavoured
    // ------------------------------------------------------------------

    @Test
    fun `checkVideoFavoured returns true when Web API returns true`() =
        runTest {
            coEvery { BiliHttpApi.checkVideoFavoured(any(), any()) } returns true

            val result = repository.checkVideoFavoured(aid = AID, preferApiType = ApiType.Web)

            assertThat(result).isTrue()
        }

    @Test
    fun `checkVideoFavoured returns false when Web API returns false`() =
        runTest {
            coEvery { BiliHttpApi.checkVideoFavoured(any(), any()) } returns false

            val result = repository.checkVideoFavoured(aid = AID, preferApiType = ApiType.Web)

            assertThat(result).isFalse()
        }

    @Test
    fun `checkVideoFavoured Web does not pass accessKey`() =
        runTest {
            coEvery { BiliHttpApi.checkVideoFavoured(any(), any()) } returns true

            repository.checkVideoFavoured(aid = AID, preferApiType = ApiType.Web)

            coVerify { BiliHttpApi.checkVideoFavoured(eq(AID), isNull()) }
        }

    // ------------------------------------------------------------------
    // updateVideoToFavoriteFolder
    // ------------------------------------------------------------------

    @Test
    fun `updateVideoToFavoriteFolder Web passes both add and del mediaIds with csrf`() =
        runTest {
            coJustRun { BiliHttpApi.setVideoToFavorite(any(), any(), any(), any(), any(), any()) }
            val addMediaIds = listOf(100L)
            val delMediaIds = listOf(200L)

            repository.updateVideoToFavoriteFolder(
                aid = AID,
                addMediaIds = addMediaIds,
                delMediaIds = delMediaIds,
                preferApiType = ApiType.Web,
            )

            coVerify {
                BiliHttpApi.setVideoToFavorite(
                    avid = eq(AID),
                    type = eq(VIDEO_TYPE_VALUE),
                    addMediaIds = eq(addMediaIds),
                    delMediaIds = eq(delMediaIds),
                    accessKey = isNull(),
                    csrf = eq(BILI_JCT),
                )
            }
        }

    // ------------------------------------------------------------------
    // getAllFavoriteFolderMetadataList
    // ------------------------------------------------------------------

    @Test
    fun `getAllFavoriteFolderMetadataList Web maps folders and returns list`() =
        runTest {
            val folderData =
                UserFavoriteFoldersData(
                    count = 2,
                    list =
                        listOf(
                            UserFavoriteFoldersData.UserFavoriteFolder(
                                id = 1001L,
                                fid = 10L,
                                mid = MID,
                                attr = 0,
                                title = "folder-1",
                                favState = 1,
                                mediaCount = 5,
                            ),
                            UserFavoriteFoldersData.UserFavoriteFolder(
                                id = 1002L,
                                fid = 20L,
                                mid = MID,
                                attr = 0,
                                title = "folder-2",
                                favState = 0,
                                mediaCount = 0,
                            ),
                        ),
                )
            coEvery {
                BiliHttpApi.getAllFavoriteFoldersInfo(any(), any(), any(), any())
            } returns BiliResponse(code = 0, message = "", data = folderData)

            val result = repository.getAllFavoriteFolderMetadataList(mid = MID, preferApiType = ApiType.Web)

            assertThat(result).hasSize(2)
            assertThat(result[0].title).isEqualTo("folder-1")
            assertThat(result[0].videoInThisFav).isTrue()
            assertThat(result[0].mediaCount).isEqualTo(5)
            assertThat(result[1].videoInThisFav).isFalse()
        }

    @Test
    fun `getAllFavoriteFolderMetadataList Web passes mid, type and rid`() =
        runTest {
            coEvery {
                BiliHttpApi.getAllFavoriteFoldersInfo(any(), any(), any(), any())
            } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data = UserFavoriteFoldersData(count = 0, list = emptyList()),
                )

            repository.getAllFavoriteFolderMetadataList(
                mid = MID,
                type = FavoriteItemType.Video,
                rid = AID,
                preferApiType = ApiType.Web,
            )

            coVerify {
                BiliHttpApi.getAllFavoriteFoldersInfo(
                    mid = eq(MID),
                    type = eq(FavoriteItemType.Video.value),
                    rid = eq(AID),
                    accessKey = isNull(),
                )
            }
        }

    // ------------------------------------------------------------------
    // getFavoriteFolderData
    // ------------------------------------------------------------------

    @Test
    fun `getFavoriteFolderData Web returns mapped FavoriteFolderData`() =
        runTest {
            val listData =
                FavoriteFolderInfoListData(
                    info = favoriteFolderInfo(favState = 1, mediaCount = 3),
                    medias = listOf(fakeFavoriteItem(id = 1L), fakeFavoriteItem(id = 2L)),
                    hasMore = true,
                )
            coEvery {
                BiliHttpApi.getFavoriteList(any(), any(), any(), any(), any(), any(), any(), any(), any())
            } returns BiliResponse(code = 0, message = "", data = listData)

            val result =
                repository.getFavoriteFolderData(
                    mediaId = MEDIA_ID,
                    pageSize = 20,
                    pageNumber = 1,
                    preferApiType = ApiType.Web,
                )

            assertThat(result.info.title).isEqualTo("test-folder")
            assertThat(result.info.videoInThisFav).isTrue()
            assertThat(result.medias).hasSize(2)
            assertThat(result.hasMore).isTrue()
        }

    // ------------------------------------------------------------------
    // 收藏夹管理（getFolderInfo / createFolder / editFolder / deleteFolders / clean / top）
    // ------------------------------------------------------------------

    @Test
    fun `getFolderInfo maps intro and attr bits`() =
        runTest {
            val info =
                favoriteFolderInfo(favState = 0, mediaCount = 3)
                    .copy(attr = 0x01 or 0x02, intro = "夹简介")
            coEvery { BiliHttpApi.getFavoriteFolderInfo(any(), any()) } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data = FavoriteFolderInfoListData(info = info, medias = emptyList(), hasMore = false),
                )

            val result = repository.getFolderInfo(MEDIA_ID, preferApiType = ApiType.Web)

            assertThat(result.id).isEqualTo(info.id)
            assertThat(result.intro).isEqualTo("夹简介")
            assertThat(result.isPrivate).isTrue()
            assertThat(result.isDefault).isFalse()
            coVerify(exactly = 1) { BiliHttpApi.getFavoriteFolderInfo(eq(MEDIA_ID), isNull()) }
        }

    @Test
    fun `getFolderInfo maps default public folder`() =
        runTest {
            val info = favoriteFolderInfo(favState = 0, mediaCount = 0).copy(attr = 0)
            coEvery { BiliHttpApi.getFavoriteFolderInfo(any(), any()) } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data = FavoriteFolderInfoListData(info = info, medias = emptyList(), hasMore = false),
                )

            val result = repository.getFolderInfo(MEDIA_ID, preferApiType = ApiType.Web)

            assertThat(result.isPrivate).isFalse()
            assertThat(result.isDefault).isTrue()
        }

    @Test
    fun `createFolder Web passes title intro privacy and csrf`() =
        runTest {
            coEvery { BiliHttpApi.addFavoriteFolder(any(), any(), any(), any(), any()) } returns Pair(true, "")

            repository.createFolder("新夹", "简介", isPrivate = true, preferApiType = ApiType.Web)

            coVerify(exactly = 1) {
                BiliHttpApi.addFavoriteFolder(eq("新夹"), eq("简介"), eq(1), eq(BILI_JCT), isNull())
            }
        }

    @Test
    fun `createFolder App passes accessKey`() =
        runTest {
            coEvery { BiliHttpApi.addFavoriteFolder(any(), any(), any(), any(), any()) } returns Pair(true, "")

            repository.createFolder("新夹", "", isPrivate = false, preferApiType = ApiType.App)

            coVerify(exactly = 1) {
                BiliHttpApi.addFavoriteFolder(eq("新夹"), eq(""), eq(0), isNull(), eq(ACCESS_TOKEN))
            }
        }

    @Test
    fun `createFolder throws when API returns failure`() =
        runTest {
            coEvery { BiliHttpApi.addFavoriteFolder(any(), any(), any(), any(), any()) } returns
                Pair(false, "title too long")

            val error =
                assertThrows<Exception> {
                    repository.createFolder("新夹", "", isPrivate = false, preferApiType = ApiType.Web)
                }

            assertThat(error.message).contains("新建收藏夹失败")
        }

    @Test
    fun `editFolder Web passes mediaId title intro privacy and csrf`() =
        runTest {
            coEvery { BiliHttpApi.editFavoriteFolder(any(), any(), any(), any(), any(), any()) } returns
                Pair(true, "")

            repository.editFolder(MEDIA_ID, "改名", "新简介", isPrivate = false, preferApiType = ApiType.Web)

            coVerify(exactly = 1) {
                BiliHttpApi.editFavoriteFolder(
                    eq(MEDIA_ID),
                    eq("改名"),
                    eq("新简介"),
                    eq(0),
                    eq(BILI_JCT),
                    isNull(),
                )
            }
        }

    @Test
    fun `deleteFolders Web passes joined mediaIds and csrf`() =
        runTest {
            coEvery { BiliHttpApi.delFavoriteFolders(any(), any(), any()) } returns Pair(true, "")

            repository.deleteFolders(listOf(1001L, 1002L), preferApiType = ApiType.Web)

            coVerify(exactly = 1) {
                BiliHttpApi.delFavoriteFolders(eq(listOf(1001L, 1002L)), eq(BILI_JCT), isNull())
            }
        }

    @Test
    fun `deleteFolders skips request when list is empty`() =
        runTest {
            repository.deleteFolders(emptyList(), preferApiType = ApiType.Web)

            coVerify(exactly = 0) { BiliHttpApi.delFavoriteFolders(any(), any(), any()) }
        }

    @Test
    fun `deleteFolders throws when API returns failure`() =
        runTest {
            coEvery { BiliHttpApi.delFavoriteFolders(any(), any(), any()) } returns
                Pair(false, "default folder")

            val error =
                assertThrows<Exception> {
                    repository.deleteFolders(listOf(MEDIA_ID), preferApiType = ApiType.Web)
                }

            assertThat(error.message).contains("删除收藏夹失败")
        }

    @Test
    fun `cleanFolderInvalidResources App passes accessKey`() =
        runTest {
            coEvery { BiliHttpApi.cleanFavoriteFolder(any(), any(), any()) } returns Pair(true, "")

            repository.cleanFolderInvalidResources(MEDIA_ID, preferApiType = ApiType.App)

            coVerify(exactly = 1) {
                BiliHttpApi.cleanFavoriteFolder(eq(MEDIA_ID), isNull(), eq(ACCESS_TOKEN))
            }
        }

    @Test
    fun `topFolder Web passes mediaId and csrf`() =
        runTest {
            coEvery { BiliHttpApi.topFavoriteFolder(any(), any(), any()) } returns Pair(true, "")

            repository.topFolder(MEDIA_ID, preferApiType = ApiType.Web)

            coVerify(exactly = 1) {
                BiliHttpApi.topFavoriteFolder(eq(MEDIA_ID), eq(BILI_JCT), isNull())
            }
        }

    @Test
    fun `topFolder throws when API returns failure`() =
        runTest {
            coEvery { BiliHttpApi.topFavoriteFolder(any(), any(), any()) } returns
                Pair(false, "not owner")

            val error = assertThrows<Exception> { repository.topFolder(MEDIA_ID, preferApiType = ApiType.Web) }

            assertThat(error.message).contains("置顶收藏夹失败")
        }

    // ------------------------------------------------------------------
    // 测试夹具
    // ------------------------------------------------------------------

    private fun favoriteFolderInfo(
        favState: Int,
        mediaCount: Int,
    ) = FavoriteFolderInfo(
        id = 1001L,
        fid = 10L,
        mid = MID,
        attr = 0,
        title = "test-folder",
        cover = "http://cover.test",
        upper = Upper(mid = MID, name = "up", face = "http://face.test"),
        coverType = 0,
        cntInfo =
            dev.frost819.newbv.biliapi.http.entity.user.favorite
                .CntInfo(collect = 0, play = 0),
        type = 11,
        intro = "",
        ctime = 0,
        mtime = 0,
        state = 0,
        favState = favState,
        likeState = 0,
        mediaCount = mediaCount,
    )

    private fun fakeFavoriteItem(id: Long) =
        FavoriteItem(
            id = id,
            type = 2,
            title = "video-$id",
            cover = "http://cover.test/$id",
            intro = "",
            page = 1,
            duration = 100,
            upper = Upper(mid = MID, name = "up", face = "http://face.test"),
            attr = 0,
            cntInfo =
                dev.frost819.newbv.biliapi.http.entity.user.favorite
                    .CntInfo(collect = 0, play = 0),
            link = "http://link.test/$id",
            ctime = 0,
            pubtime = 0,
            favTime = 0,
            bvid = "BV$id",
        )
}
