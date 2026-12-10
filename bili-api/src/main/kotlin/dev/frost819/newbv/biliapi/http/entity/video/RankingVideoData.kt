package dev.frost819.newbv.biliapi.http.entity.video

import kotlinx.serialization.Serializable

/**
 * 全站/分区排行榜响应（`/x/web-interface/ranking/v2`）。
 *
 * 排行榜条目与热门接口同源但**不含 `pages` 字段**，字段集合与 [VideoInfo] 不同，
 * 因此使用专用精简实体（字段全默认），避免换端点复用必填实体触发 MissingFieldException。
 *
 * @param list 榜单条目（单次最多 100 条，无分页；名次 = 下标 + 1，响应不下发 rank 字段）
 * @param note 榜单说明文案（如「根据稿件内容质量、近期的数据综合展示，动态更新」）
 */
@Serializable
data class RankingVideoData(
    val list: List<RankingVideo> = emptyList(),
    val note: String = "",
) {
    /** 排行榜 UP 主信息。 */
    @Serializable
    data class RankingOwner(
        val mid: Long = 0,
        val name: String = "",
        val face: String = "",
    )

    /** 排行榜互动数据。 */
    @Serializable
    data class RankingStat(
        val view: Int = 0,
        val danmaku: Int = 0,
        val reply: Int = 0,
        val favorite: Int = 0,
        val coin: Int = 0,
        val share: Int = 0,
        val like: Int = 0,
    )
}

/**
 * 排行榜条目。
 *
 * @param aid 稿件 aid
 * @param bvid 稿件 bvid
 * @param title 标题
 * @param pic 封面 url
 * @param duration 时长（秒）
 * @param pubdate 投稿时间戳（秒）
 * @param tname 子分区名
 * @param owner UP 主信息
 * @param stat 互动数据
 */
@Serializable
data class RankingVideo(
    val aid: Long = 0,
    val bvid: String = "",
    val title: String = "",
    val pic: String = "",
    val duration: Int = 0,
    val pubdate: Long = 0,
    val tname: String = "",
    val owner: RankingVideoData.RankingOwner = RankingVideoData.RankingOwner(),
    val stat: RankingVideoData.RankingStat = RankingVideoData.RankingStat(),
)
