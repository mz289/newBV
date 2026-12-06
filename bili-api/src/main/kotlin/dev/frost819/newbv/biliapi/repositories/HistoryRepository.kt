package dev.frost819.newbv.biliapi.repositories

import bilibili.app.interfaces.v1.HistoryGrpcKt
import bilibili.app.interfaces.v1.cursor
import bilibili.app.interfaces.v1.cursorV2Req
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.HistoryData
import dev.frost819.newbv.biliapi.http.BiliHttpApi

class HistoryRepository(
    private val authRepository: AuthRepository,
    private val channelRepository: ChannelRepository,
) {
    private val historyStub
        get() =
            runCatching {
                HistoryGrpcKt.HistoryCoroutineStub(channelRepository.requireDefaultChannel())
            }.getOrNull()

    suspend fun getHistories(
        cursor: Long,
        preferApiType: ApiType,
    ): HistoryData =
        when (authRepository.effectiveApiType(preferApiType, "history")) {
            ApiType.Web -> {
                // 旧版接口（/x/v2/history）返回完整稿件对象，带 rights.is_cooperation——
                // cursor 接口不返回联合投稿信息，卡片要显示「等联合创作」必须走本接口。
                // cursor 参数在本通道复用为「下一页页码」：0=首页，>0=下一页；
                // 返回空列表时置 0 表示已加载完（ViewModel 以 cursor != 0 判定 hasMore）。
                val page = (cursor + 1L).toInt()
                val items =
                    BiliHttpApi
                        .getHistoryV2(pageNumber = page)
                        .getResponseData()
                HistoryData.fromHistoryV2(
                    items = items,
                    nextPage = if (items.isEmpty()) 0L else page.toLong(),
                )
            }

            ApiType.App -> {
                val reply =
                    historyStub?.cursorV2(
                        cursorV2Req {
                            this.cursor =
                                cursor {
                                    max = cursor
                                }
                            business = "archive"
                        },
                    )
                HistoryData.fromHistoryResponse(reply!!)
            }
        }
}
