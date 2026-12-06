package dev.frost819.newbv.biliapi.entity.ugc

import dev.frost819.newbv.biliapi.http.entity.home.RcmdIndexData
import dev.frost819.newbv.biliapi.http.entity.home.RcmdTopData
import dev.frost819.newbv.biliapi.http.entity.search.SearchVideoResult
import dev.frost819.newbv.biliapi.http.util.smartDate
import dev.frost819.newbv.biliapi.http.util.toSmartDate
import dev.frost819.newbv.biliapi.util.convertStringTimeToSeconds

data class UgcItem(
    val aid: Long,
    val bvid: String = "",
    val title: String,
    val cover: String,
    val author: String,
    val authorMid: Long?,
    val play: Int,
    val danmaku: Int,
    val duration: Int,
    val idx: Int = -1,
    val pubTime: String? = null,
    /** 联合投稿标识文案（如「等联合创作」），显示在 UP 名后；非联合投稿为空。 */
    val cooperation: String = "",
) {
    companion object {
        fun fromRcmdItem(rcmdItem: RcmdIndexData.RcmdItem) =
            UgcItem(
                aid = rcmdItem.args.aid ?: 0,
                title = rcmdItem.title!!,
                cover = rcmdItem.cover!!,
                author = rcmdItem.args.upName ?: "",
                authorMid = rcmdItem.args.upId,
                play =
                    with(rcmdItem.coverLeftText1) {
                        runCatching {
                            if (this!!.endsWith("万")) {
                                (this.substring(0, this.length - 1).toDouble() * 10000).toInt()
                            } else {
                                this.toInt()
                            }
                        }.getOrDefault(-1)
                    },
                danmaku =
                    with(rcmdItem.coverLeftText2) {
                        if (this == null) return@with -1
                        runCatching {
                            if (this.endsWith("万")) {
                                (this.substring(0, this.length - 1).toDouble() * 10000).toInt()
                            } else {
                                this.toInt()
                            }
                        }.getOrDefault(-1)
                    },
                duration =
                    rcmdItem.playerArgs?.duration
                        ?: rcmdItem.coverRightText?.convertStringTimeToSeconds()
                        ?: 0,
                idx = rcmdItem.idx,
            )

        fun fromRcmdItem(rcmdItem: RcmdTopData.RcmdItem) =
            UgcItem(
                aid = rcmdItem.id,
                bvid = rcmdItem.bvid,
                title = rcmdItem.title,
                cover = rcmdItem.pic,
                author = rcmdItem.owner?.name ?: "",
                authorMid = rcmdItem.owner?.mid,
                play = rcmdItem.stat?.view ?: -1,
                danmaku = rcmdItem.stat?.danmaku ?: -1,
                duration = rcmdItem.duration,
                pubTime = rcmdItem.pubdate.smartDate,
            )

        fun fromVideoInfo(videoInfo: dev.frost819.newbv.biliapi.http.entity.video.VideoInfo) =
            UgcItem(
                aid = videoInfo.aid,
                title = videoInfo.title,
                duration = videoInfo.duration,
                author = videoInfo.owner.name,
                authorMid = videoInfo.owner.mid,
                cover = videoInfo.pic,
                // web 热门不下发 staff 数组，仅以 rights.is_cooperation 标记联合投稿
                cooperation = if (videoInfo.rights.isCooperation == 1) "等联合创作" else "",
                play = videoInfo.stat.view,
                danmaku = videoInfo.stat.danmaku,
                pubTime = videoInfo.pubdate.smartDate,
            )

        fun fromSmallCoverV5(card: bilibili.app.card.v1.SmallCoverV5): UgcItem {
            // 格式："n.n万观看 · n天前"
            val playAndPubTime = card.rightDesc2.split(" · ")
            val play = playAndPubTime.getOrNull(0)?.let { convertPlayStringToInt(it) } ?: -1
            val pubTime = playAndPubTime.getOrNull(1)

            return UgcItem(
                aid = card.base.param.toLong(),
                title = card.base.title,
                duration = card.coverRightText1.convertStringTimeToSeconds(),
                author = card.rightDesc1,
                authorMid = card.up.id,
                cover = card.base.cover,
                play = play,
                pubTime = pubTime,
                danmaku = -1,
                idx = card.base.idx.toInt(),
                // 联合投稿文案（「等联合创作」）；作者行已含该文案时去重
                cooperation =
                    card.up.cooperation
                        .takeIf { it.isNotBlank() && !card.rightDesc1.contains("联合创作") }
                        .orEmpty(),
            )
        }

        fun fromRegionRcmdArchive(archive: dev.frost819.newbv.biliapi.http.entity.region.RegionFeedRcmd.Archive) =
            UgcItem(
                aid = archive.aid,
                title = archive.title,
                duration = archive.duration,
                author = archive.author.name,
                authorMid = archive.author.mid,
                cover = archive.cover,
                play = archive.stat.view,
                danmaku = archive.stat.danmaku,
                pubTime = archive.pubdate.toSmartDate(),
            )

        /** web 分类搜索的视频结果 -> 分区条目（搜索标题含高亮标签，由展示层去 HTML）。 */
        fun fromSearchVideoResult(video: SearchVideoResult) =
            UgcItem(
                aid = video.aid,
                bvid = video.bvid,
                title = video.title,
                cover = "https:${video.pic}",
                author = video.author,
                authorMid = video.mid,
                play = video.play ?: -1,
                danmaku = video.danmaku,
                duration = video.duration.convertStringTimeToSeconds(),
                pubTime = video.pubDate.smartDate,
            )
    }
}

private fun convertPlayStringToInt(text: String): Int {
    if (text.isBlank()) return -1

    val value = text.replace("观看", "").trim()

    return try {
        when {
            value.endsWith("万") -> {
                val num = value.removeSuffix("万").toDouble()
                (num * 10_000).toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }

            value.endsWith("亿") -> {
                val num = value.removeSuffix("亿").toDouble()
                (num * 100_000_000).toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }

            else -> {
                value.toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
        }
    } catch (e: Exception) {
        -1
    }
}
