package dev.frost819.newbv.biliapi.entity.user

import bilibili.app.interfaces.v1.CursorItem
import dev.frost819.newbv.biliapi.http.entity.history.HistoryV2Item

// TODO 暂时仅解析 UGC 和 PGC
data class HistoryData(
    val cursor: Long,
    val data: List<HistoryItem>,
) {
    companion object {
        /**
         * Web 通道（旧版接口 /x/v2/history）。
         *
         * [nextPage] 复用为 cursor 语义的「下一页页码」：返回空列表时置 0
         * （ViewModel 以 cursor != 0 判定是否还有更多）。
         */
        fun fromHistoryV2(
            items: List<HistoryV2Item>,
            nextPage: Long,
        ) = HistoryData(
            cursor = nextPage,
            data =
                items
                    .filter { it.business == "archive" || it.business == "pgc" }
                    .map { HistoryItem.fromHistoryV2Item(it) },
        )

        fun fromHistoryResponse(data: bilibili.app.interfaces.v1.CursorV2Reply) =
            HistoryData(
                cursor = data.cursor.max,
                data =
                    data.itemsList
                        .filter {
                            it.cardItemCase == CursorItem.CardItemCase.CARD_UGC ||
                                it.cardItemCase == CursorItem.CardItemCase.CARD_OGV
                        }.map { HistoryItem.fromHistoryItem(it) },
            )
    }
}

data class HistoryItem(
    val oid: Long,
    val bvid: String,
    val cid: Long,
    val kid: Long,
    val epid: Int?,
    val seasonId: Int?,
    val title: String,
    val cover: String,
    val author: String,
    val mid: Long?,
    val duration: Int,
    val progress: Int,
    val type: HistoryItemType,
    /** 播放数（仅 App 通道 gRPC CardUGC 提供，Web 通道与 OGV 记录缺失为 -1）。 */
    val play: Int = -1,
    /** 联合投稿标识文案（如「等联合创作」），仅 Web 旧版接口提供；非联合投稿为空。 */
    val cooperation: String = "",
) {
    companion object {
        fun fromHistoryV2Item(item: HistoryV2Item) =
            HistoryItem(
                oid = item.aid,
                bvid = item.bvid,
                cid = item.cid,
                kid = item.kid,
                epid = null,
                seasonId = null,
                title = item.title,
                cover = item.pic,
                author = item.owner?.name ?: "",
                mid = item.owner?.mid,
                duration = item.duration,
                progress = item.progress,
                type =
                    when (item.business) {
                        "archive" -> HistoryItemType.Archive
                        "pgc" -> HistoryItemType.Pgc
                        else -> HistoryItemType.Unknown
                    },
                cooperation =
                    if (item.rights?.isCooperation == 1) {
                        "等联合创作"
                    } else {
                        ""
                    },
            )

        @Suppress("RemoveRedundantQualifierName")
        fun fromHistoryItem(item: bilibili.app.interfaces.v1.CursorItem) =
            HistoryItem(
                oid = item.oid,
                bvid =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.bvid
                        CursorItem.CardItemCase.CARD_OGV -> ""
                        else -> ""
                    },
                cid =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.cid
                        CursorItem.CardItemCase.CARD_OGV -> 0
                        else -> 0
                    },
                kid = item.kid,
                epid = null,
                // App 历史接口不提供 season id（item.kid 是历史记录 id，非 season id）
                seasonId = null,
                title = item.title,
                cover =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.cover
                        CursorItem.CardItemCase.CARD_OGV -> item.cardOgv.cover
                        else -> ""
                    },
                author =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.name
                        CursorItem.CardItemCase.CARD_OGV -> ""
                        else -> ""
                    },
                mid =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.mid
                        CursorItem.CardItemCase.CARD_OGV -> null
                        else -> null
                    },
                duration =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.duration.toInt()
                        CursorItem.CardItemCase.CARD_OGV -> item.cardOgv.duration.toInt()
                        else -> 0
                    },
                progress =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> item.cardUgc.progress.toInt()
                        CursorItem.CardItemCase.CARD_OGV -> item.cardOgv.progress.toInt()
                        else -> 0
                    },
                type =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC -> HistoryItemType.Archive
                        CursorItem.CardItemCase.CARD_OGV -> HistoryItemType.Pgc
                        else -> HistoryItemType.Unknown
                    },
                play =
                    when (item.cardItemCase) {
                        CursorItem.CardItemCase.CARD_UGC ->
                            item.cardUgc.view.takeIf { it > 0 }?.toInt() ?: -1
                        else -> -1
                    },
            )
    }
}

enum class HistoryItemType {
    Unknown,
    Archive,
    Pgc,
}
