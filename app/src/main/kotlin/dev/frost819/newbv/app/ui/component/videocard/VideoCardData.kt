package dev.frost819.newbv.app.ui.component.videocard

import dev.frost819.newbv.app.util.formatHourMinSec
import dev.frost819.newbv.app.util.toWanString
import dev.frost819.newbv.biliapi.entity.ugc.UgcItem
import dev.frost819.newbv.biliapi.entity.user.DynamicVideo
import dev.frost819.newbv.biliapi.entity.user.HistoryItem
import dev.frost819.newbv.biliapi.entity.user.ToViewItem
import dev.frost819.newbv.biliapi.entity.video.RelatedVideo
import dev.frost819.newbv.biliapi.http.util.toSmartDate

/**
 * 视频卡片数据。
 *
 * 用于 [SmallVideoCard] 的展示数据，由 [dev.frost819.newbv.biliapi.entity.ugc.UgcItem]
 * 或 [dev.frost819.newbv.biliapi.entity.user.DynamicVideo] 转换而来。
 *
 * @property avid 视频 AV 号。
 * @property bvid 视频 BV 号（用于 API 查询，部分大 AV 号需通过 BV 号查询）。
 * @property cid 视频 CID。
 * @property epid 番剧 EP ID（PGC 动态时有值）。
 * @property title 视频标题。
 * @property cover 封面 URL。
 * @property upName UP 主名称。
 * @property upMid UP 主 MID。
 * @property cooperation 联合投稿标识文案（如「等联合创作」），空串表示非联合投稿。
 * @property playString 播放数显示字符串（已格式化）。
 * @property danmakuString 弹幕数显示字符串（已格式化）。
 * @property timeString 时长显示字符串（已格式化）。
 * @property pubTime 发布时间显示字符串。
 * @property progress 播放进度比例（0.0–1.0），null 表示不显示进度条。
 * @property badge 付费类角标（“充电专属”“付费”等），null 表示无角标。
 */
data class VideoCardData(
    val avid: Long,
    val bvid: String = "",
    val cid: Long? = null,
    val epid: Int? = null,
    val title: String,
    val cover: String,
    val upName: String,
    val upMid: Long? = null,
    val cooperation: String = "",
    val playString: String = "",
    val danmakuString: String = "",
    val timeString: String = "",
    val pubTime: String? = null,
    val progress: Float? = null,
    val badge: String? = null,
) {
    companion object {
        /**
         * 由相关视频 [RelatedVideo] 转换。
         *
         * 番剧条目只保留 EP ID（用于跳转番剧详情），UGC 条目携带 cid。
         */
        fun fromRelatedVideo(related: RelatedVideo): VideoCardData =
            VideoCardData(
                avid = related.aid,
                cid = related.cid,
                epid = related.epid?.takeIf { related.jumpToSeason },
                title = related.title,
                cover = related.cover,
                upName = related.author?.name ?: "",
                upMid = related.author?.mid,
                playString = related.view.toWanString(),
                danmakuString = related.danmaku.toWanString(),
                timeString = (related.duration * 1000L).formatHourMinSec(),
                pubTime = related.pubdate.toSmartDate(),
            )

        /** 由首页推荐/热门条目 [UgcItem] 转换。 */
        fun fromUgcItem(item: UgcItem): VideoCardData =
            VideoCardData(
                avid = item.aid,
                bvid = item.bvid,
                title = item.title,
                cover = item.cover,
                playString = item.play.takeIf { it != -1 }.toWanString(),
                danmakuString = item.danmaku.takeIf { it != -1 }.toWanString(),
                timeString = (item.duration * 1000L).formatHourMinSec(),
                upName = item.author,
                upMid = item.authorMid,
                cooperation = item.cooperation,
                pubTime = item.pubTime,
            )

        /** 由动态视频条目 [DynamicVideo] 转换。 */
        fun fromDynamicVideo(item: DynamicVideo): VideoCardData =
            VideoCardData(
                avid = item.aid,
                bvid = item.bvid ?: "",
                cid = item.cid,
                epid = item.epid,
                title = item.title,
                cover = item.cover,
                playString = item.play.takeIf { it != -1 }.toWanString(),
                danmakuString = item.danmaku.takeIf { it != -1 }.toWanString(),
                timeString = (item.duration * 1000L).formatHourMinSec(),
                upName = item.author,
                upMid = item.authorMid,
                pubTime = item.pubTime,
            )

        /**
         * 由历史记录条目 [HistoryItem] 转换。
         *
         * 已看完（progress == -1）显示"已看完 / 总时长"并拉满进度条；
         * 有进度显示"已看 / 总时长"，否则只显示总时长。
         */
        fun fromHistoryItem(item: HistoryItem): VideoCardData {
            val durationMs = item.duration * 1000L
            val watched = item.progress == -1
            val progressRatio =
                when {
                    watched -> 1f
                    item.duration > 0 -> item.progress.toFloat() / item.duration.toFloat()
                    else -> null
                }
            val timeString =
                when {
                    watched -> "已看完 / ${durationMs.formatHourMinSec()}"
                    item.progress > 0 && item.duration > 0 ->
                        "${(item.progress * 1000L).formatHourMinSec()} / ${durationMs.formatHourMinSec()}"
                    else -> durationMs.formatHourMinSec()
                }
            return VideoCardData(
                avid = item.oid,
                bvid = item.bvid,
                cid = item.cid,
                epid = item.epid,
                title = item.title,
                cover = item.cover,
                playString = item.play.toWanString(),
                danmakuString = "",
                timeString = timeString,
                upName = item.author,
                upMid = item.mid,
                progress = progressRatio,
                cooperation = item.cooperation,
            )
        }

        /**
         * 由稍后再看条目 [ToViewItem] 转换。
         *
         * 已看完（progress == -1，看过后又被加入稍后再看）拉满进度条并标记"已看完"。
         */
        fun fromToViewItem(item: ToViewItem): VideoCardData {
            val durationMs = item.duration * 1000L
            val watched = item.progress == -1
            val progressRatio =
                when {
                    watched -> 1f
                    item.duration > 0 -> item.progress.toFloat() / item.duration.toFloat()
                    else -> null
                }
            val timeString =
                when {
                    watched -> "已看完 / ${durationMs.formatHourMinSec()}"
                    item.progress > 0 && item.duration > 0 ->
                        "${(item.progress * 1000L).formatHourMinSec()} / ${durationMs.formatHourMinSec()}"
                    else -> durationMs.formatHourMinSec()
                }
            return VideoCardData(
                avid = item.oid,
                bvid = item.bvid,
                cid = item.cid,
                epid = item.epid,
                title = item.title,
                cover = item.cover,
                playString = "",
                danmakuString = "",
                timeString = timeString,
                upName = item.author,
                upMid = item.mid,
                progress = progressRatio,
            )
        }
    }
}

/** 视频卡是否为番剧（有有效 EP ID）。 */
val VideoCardData.isPgc: Boolean get() = (epid ?: 0) != 0
