package dev.frost819.newbv.biliapi.repositories

import bilibili.app.interfaces.v1.HistoryGrpcKt
import bilibili.app.interfaces.v1.clearReq
import bilibili.app.interfaces.v1.cursor
import bilibili.app.interfaces.v1.cursorV2Req
import bilibili.app.interfaces.v1.deleteReq
import bilibili.app.interfaces.v1.hisInfo
import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.HistoryData
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.HistoryItemType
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

    private fun requireCsrf(): String =
        authRepository.biliJct?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("bili_jct is empty")

    suspend fun getHistories(
        cursor: Long,
        preferApiType: ApiType,
    ): HistoryData =
        when (authRepository.effectiveApiType(preferApiType, "history")) {
            ApiType.Web -> {
                val data =
                    BiliHttpApi
                        .getHistories(
                            viewAt = cursor,
                        ).getResponseData()
                HistoryData.fromHistoryResponse(data)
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
                    ) ?: throw IllegalStateException("App gRPC channel is not initialized")
                HistoryData.fromHistoryResponse(reply)
            }
        }

    /**
     * 删除一条历史记录。
     *
     * Web 通道走 `POST /x/v2/history/delete`，`kid` 为「业务类型_目标id」：视频 archive_{aid}、
     * 剧集 pgc_{ssid}（[HistoryItem.oid]）。App 通道走 gRPC `History.Delete`，其 `kid` 是列表
     * 响应里的**历史记录 id**（[HistoryItem.kid]，非稿件 id）。
     *
     * @param item 待删除的历史记录
     * @throws IllegalArgumentException 历史条目不是视频/剧集（无法构造 Web kid）
     */
    suspend fun deleteHistory(
        item: HistoryItem,
        preferApiType: ApiType,
    ) {
        val businessName =
            when (item.type) {
                HistoryItemType.Archive -> "archive"
                HistoryItemType.Pgc -> "pgc"
                HistoryItemType.Unknown ->
                    throw IllegalArgumentException("unsupported history item type: ${item.title}")
            }
        when (authRepository.effectiveApiType(preferApiType, "history")) {
            ApiType.Web -> {
                val (success, message) =
                    BiliHttpApi.deleteHistory(
                        kid = "${businessName}_${item.oid}",
                        csrf = requireCsrf(),
                    )
                if (!success) throw Exception("删除历史记录失败：$message")
            }

            ApiType.App -> {
                historyStub
                    ?: throw IllegalStateException("App gRPC channel is not initialized")
                historyStub?.delete(
                    deleteReq {
                        hisInfo {
                            this.business = businessName
                            kid = item.kid
                        }
                    },
                )
            }
        }
    }

    /**
     * 清空历史记录（视频 + 剧集两类，与列表展示范围一致）。
     *
     * Web 通道 `POST /x/v2/history/clear` 一次清空全部；App 通道 gRPC `History.Clear`
     * 按业务类型逐类清空。
     */
    suspend fun clearHistory(
        preferApiType: ApiType,
    ) {
        when (authRepository.effectiveApiType(preferApiType, "history")) {
            ApiType.Web -> {
                val (success, message) = BiliHttpApi.clearHistory(csrf = requireCsrf())
                if (!success) throw Exception("清空历史记录失败：$message")
            }

            ApiType.App -> {
                val stub =
                    historyStub
                        ?: throw IllegalStateException("App gRPC channel is not initialized")
                listOf("archive", "pgc").forEach { businessName ->
                    stub.clear(clearReq { this.business = businessName })
                }
            }
        }
    }
}
