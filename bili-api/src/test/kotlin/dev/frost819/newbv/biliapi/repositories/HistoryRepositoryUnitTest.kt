package dev.frost819.newbv.biliapi.repositories

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
import dev.frost819.newbv.biliapi.http.BiliHttpApi
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import dev.frost819.newbv.biliapi.http.entity.history.HistoryV2Item
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * [HistoryRepository] 的单元测试。
 *
 * 通过 MockK 模拟 [BiliHttpApi] 单例，验证历史记录获取与过滤逻辑。
 * 不依赖真实网络。仅测试 Web API 路径（App 路径依赖 gRPC）。
 *
 * Web 通道走旧版接口 /x/v2/history（带 rights.is_cooperation，cursor 接口
 * 不返回联合投稿信息）；cursor 参数复用为「下一页页码」：0=首页，
 * 返回空列表时置 0 表示加载完。
 */
class HistoryRepositoryUnitTest {
    private lateinit var repository: HistoryRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var channelRepository: ChannelRepository

    @BeforeEach
    fun setUp() {
        mockkObject(BiliHttpApi)
        authRepository = AuthRepository()
        authRepository.sessionData = "test-sessdata"
        channelRepository = ChannelRepository()
        repository = HistoryRepository(authRepository, channelRepository)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(BiliHttpApi)
    }

    private fun fakeV2Item(
        aid: Long,
        title: String,
        business: String = "archive",
        isCooperation: Int = 0,
    ) = HistoryV2Item(
        aid = aid,
        bvid = "BV1xx411c7mD",
        cid = 456L,
        pic = "https://example.com/cover.jpg",
        title = title,
        duration = 300,
        rights = HistoryV2Item.Rights(isCooperation = isCooperation),
        owner = HistoryV2Item.Owner(mid = 789L, name = "UP主", face = "https://example.com/face.jpg"),
        progress = 60,
        kid = aid,
        business = business,
    )

    @Test
    fun `getHistories Web maps v2 items and cooperation label`() =
        runTest {
            coEvery { BiliHttpApi.getHistoryV2(any(), any()) } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data =
                        listOf(
                            fakeV2Item(aid = 1L, title = "联合投稿视频", isCooperation = 1),
                            fakeV2Item(aid = 2L, title = "普通视频"),
                            fakeV2Item(aid = 3L, title = "番剧", business = "pgc"),
                        ),
                )

            val result = repository.getHistories(cursor = 0L, preferApiType = ApiType.Web)

            // 首页（cursor=0）→ 下一页页码 1
            assertThat(result.cursor).isEqualTo(1L)
            assertThat(result.data).hasSize(3)
            assertThat(result.data[0].title).isEqualTo("联合投稿视频")
            assertThat(result.data[0].type).isEqualTo(HistoryItemType.Archive)
            assertThat(result.data[0].cooperation).isEqualTo("等联合创作")
            assertThat(result.data[1].cooperation).isEmpty()
            assertThat(result.data[2].type).isEqualTo(HistoryItemType.Pgc)
        }

    @Test
    fun `getHistories Web derives page number from cursor`() =
        runTest {
            coEvery { BiliHttpApi.getHistoryV2(any(), any()) } returns
                BiliResponse(code = 0, message = "", data = emptyList())

            repository.getHistories(cursor = 2L, preferApiType = ApiType.Web)

            coVerify { BiliHttpApi.getHistoryV2(pageNumber = 3, pageSize = 20) }
        }

    @Test
    fun `getHistories Web returns exhausted cursor when page is empty`() =
        runTest {
            coEvery { BiliHttpApi.getHistoryV2(any(), any()) } returns
                BiliResponse(code = 0, message = "", data = emptyList())

            val result = repository.getHistories(cursor = 5L, preferApiType = ApiType.Web)

            assertThat(result.data).isEmpty()
            // 空页 → cursor 置 0，ViewModel 据此停止加载
            assertThat(result.cursor).isEqualTo(0L)
        }

    @Test
    fun `getHistories Web filters non archive and pgc items`() =
        runTest {
            coEvery { BiliHttpApi.getHistoryV2(any(), any()) } returns
                BiliResponse(
                    code = 0,
                    message = "",
                    data =
                        listOf(
                            fakeV2Item(aid = 1L, title = "稿件"),
                            fakeV2Item(aid = 2L, title = "剧集", business = "pgc"),
                            fakeV2Item(aid = 3L, title = "未知类型", business = "live"),
                        ),
                )

            val result = repository.getHistories(cursor = 0L, preferApiType = ApiType.Web)

            assertThat(result.data).hasSize(2)
            assertThat(result.data[0].title).isEqualTo("稿件")
            assertThat(result.data[1].title).isEqualTo("剧集")
        }
}
