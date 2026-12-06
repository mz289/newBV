package dev.frost819.newbv.biliapi.http.entity.history

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 旧版历史记录条目（GET /x/v2/history）。
 *
 * 与 cursor 接口不同，本接口返回完整稿件对象（rights/owner 等），
 * 因此携带联合投稿标记（rights.is_cooperation）——历史卡片显示
 * 「等联合创作」依赖该字段。
 *
 * 顶部 progress/view_at/kid/business 等为历史记录元数据，
 * 其余为稿件对象字段。文档：docs/historytoview/history.md。
 *
 * 注意：rights 不能复用 [dev.frost819.newbv.biliapi.http.entity.video.VideoRights]——
 * 其 arc_pay/seen0 等字段必填，而本接口的 rights 对象不含这些键，会解析崩溃。
 */
@Serializable
data class HistoryV2Item(
    val aid: Long = 0,
    val bvid: String = "",
    val cid: Long = 0,
    val pic: String = "",
    val title: String = "",
    val duration: Int = 0,
    val rights: Rights? = null,
    val owner: Owner? = null,
    /** 观看进度（秒），-1 表示已看完。 */
    val progress: Int = -1,
    /** 历史记录条目 id。 */
    val kid: Long = 0,
    /** 业务类型：archive=稿件 pgc=剧集。 */
    val business: String = "archive",
) {
    /** 稿件属性标志（本接口只关心联合投稿标记，其余键忽略）。 */
    @Serializable
    data class Rights(
        @SerialName("is_cooperation")
        val isCooperation: Int = 0,
    )

    /** UP 主信息。 */
    @Serializable
    data class Owner(
        val mid: Long = 0,
        val name: String = "",
        val face: String = "",
    )
}
