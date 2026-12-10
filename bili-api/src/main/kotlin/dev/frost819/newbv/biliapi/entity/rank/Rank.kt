package dev.frost819.newbv.biliapi.entity.rank

import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.http.entity.video.RankingVideo
import dev.frost819.newbv.biliapi.http.util.smartDate

/**
 * 排行榜分区。
 *
 * [rid] 为 `/x/web-interface/ranking/v2` 的 `rid` 参数（ legacy 分区 tid，与 UGC 二级分区的
 * channelId 不是同一套编号）。仅收录匿名实测可用的分区；`番剧/综艺/连载动画` 等在该端点返回 -400，故不收录。
 *
 * @property rid 分区 tid，0 为全站
 * @property label 显示名
 */
enum class RankRegion(
    val rid: Int,
    val label: String,
) {
    All(0, "全站"),
    Douga(1, "动画"),
    Music(3, "音乐"),
    Dance(129, "舞蹈"),
    Game(4, "游戏"),
    Knowledge(36, "知识"),
    Tech(188, "科技"),
    Sport(234, "运动"),
    Car(223, "汽车"),
    Life(160, "生活"),
    Food(211, "美食"),
    Animal(217, "动物圈"),
    Kichiku(119, "鬼畜"),
    Fashion(155, "时尚"),
    Ent(5, "娱乐"),
    Movie(181, "影视"),
    Documentary(177, "纪录片"),
    Film(23, "电影"),
}

/**
 * 排行榜视频（名次 + 统一卡片模型）。
 *
 * @property rank 名次（从 1 开始）
 * @property item 统一视频卡片模型
 */
data class RankVideo(
    val rank: Int,
    val item: UgcItem,
)

/**
 * 排行榜数据。
 *
 * @property note 榜单说明文案（如「根据稿件内容质量、近期的数据综合展示，动态更新」）
 * @property list 带名次的视频列表
 */
data class RankVideoData(
    val note: String,
    val list: List<RankVideo>,
)

/** 把排行榜响应转换为带名次的视频列表（名次 = 下标 + 1）。 */
fun List<RankingVideo>.toRankVideos(): List<RankVideo> =
    mapIndexed { index, video ->
        RankVideo(
            rank = index + 1,
            item =
                UgcItem(
                    aid = video.aid,
                    bvid = video.bvid,
                    title = video.title,
                    cover = video.pic,
                    author = video.owner.name,
                    authorMid = video.owner.mid.takeIf { it != 0L },
                    play = video.stat.view,
                    danmaku = video.stat.danmaku,
                    duration = video.duration,
                    pubTime = video.pubdate.toInt().smartDate,
                ),
        )
    }
