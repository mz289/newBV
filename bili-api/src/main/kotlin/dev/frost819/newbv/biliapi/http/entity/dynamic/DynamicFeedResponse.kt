package dev.frost819.newbv.biliapi.http.entity.dynamic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 全类型动态列表响应（`/x/polymer/web-dynamic/v1/feed/all?type=all`）。
 *
 * 与只覆盖视频投稿的 [DynamicData] 不同，本模型所有字段均可缺省：
 * Web 接口对不同动态类型返回的模块/字段差异很大，缺省时按纯文字降级。
 */
@Serializable
data class DynamicFeedListResponse(
    @SerialName("has_more")
    val hasMore: Boolean = false,
    val offset: String = "",
    @SerialName("update_baseline")
    val updateBaseline: String = "",
    @SerialName("update_num")
    val updateNum: Int = 0,
    val items: List<DynamicFeedItemJson> = emptyList(),
)

/** 单条动态（全类型，字段全可选）。 */
@Serializable
data class DynamicFeedItemJson(
    @SerialName("id_str")
    val idStr: String = "",
    val type: String = "",
    val visible: Boolean = true,
    val modules: DynamicModulesJson = DynamicModulesJson(),
    val basic: DynamicBasicJson? = null,
    /** 转发动态的原动态。 */
    val orig: DynamicFeedItemJson? = null,
) {
    /** 操作区（评论 id/类型、跳转 rid）。 */
    @Serializable
    data class DynamicBasicJson(
        @SerialName("comment_id_str")
        val commentIdStr: String = "",
        @SerialName("comment_type")
        val commentType: Int = 0,
        @SerialName("rid_str")
        val ridStr: String = "",
    )

    /** 模块集合。 */
    @Serializable
    data class DynamicModulesJson(
        @SerialName("module_author")
        val moduleAuthor: DynamicAuthorJson? = null,
        @SerialName("module_dynamic")
        val moduleDynamic: DynamicContentJson? = null,
        @SerialName("module_stat")
        val moduleStat: DynamicStatJson? = null,
    )

    /** 作者模块。 */
    @Serializable
    data class DynamicAuthorJson(
        val mid: Long = 0L,
        val name: String = "",
        val face: String = "",
        @SerialName("pub_time")
        val pubTime: String = "",
        @SerialName("pub_ts")
        val pubTs: Long = 0L,
    )

    /** 动态内容模块。 */
    @Serializable
    data class DynamicContentJson(
        val desc: DynamicDescJson? = null,
        val major: DynamicMajorJson? = null,
    ) {
        /** 富文本正文（这里只取纯文本）。 */
        @Serializable
        data class DynamicDescJson(
            val text: String = "",
        )
    }

    /** 主要内容（`major.type` 决定字段）。 */
    @Serializable
    data class DynamicMajorJson(
        val type: String = "",
        val archive: ArchiveJson? = null,
        val draw: DrawJson? = null,
        val article: ArticleJson? = null,
        val live: LiveJson? = null,
        val music: MusicJson? = null,
        val courses: CoursesJson? = null,
        val common: CommonJson? = null,
        val opus: OpusJson? = null,
    ) {
        /** 视频投稿。 */
        @Serializable
        data class ArchiveJson(
            val aid: String = "",
            val bvid: String = "",
            val cover: String = "",
            val title: String = "",
            @SerialName("jump_url")
            val jumpUrl: String = "",
            val stat: StatJson? = null,
        ) {
            @Serializable
            data class StatJson(
                val play: String = "",
                val danmaku: String = "",
            )
        }

        /** 图文（九宫格）。 */
        @Serializable
        data class DrawJson(
            val id: Long = 0L,
            val items: List<DrawItemJson> = emptyList(),
        ) {
            @Serializable
            data class DrawItemJson(
                val src: String = "",
                val width: Int = 0,
                val height: Int = 0,
            )
        }

        /** 专栏。 */
        @Serializable
        data class ArticleJson(
            val id: Long = 0L,
            val title: String = "",
            val desc: String = "",
            val covers: List<String> = emptyList(),
            @SerialName("jump_url")
            val jumpUrl: String = "",
        )

        /** 直播。 */
        @Serializable
        data class LiveJson(
            val id: Long = 0L,
            val title: String = "",
            val cover: String = "",
            @SerialName("jump_url")
            val jumpUrl: String = "",
        )

        /** 音频。 */
        @Serializable
        data class MusicJson(
            val id: Long = 0L,
            val title: String = "",
            val cover: String = "",
            @SerialName("jump_url")
            val jumpUrl: String = "",
        )

        /** 课程。 */
        @Serializable
        data class CoursesJson(
            val id: Long = 0L,
            val title: String = "",
            val cover: String = "",
            @SerialName("jump_url")
            val jumpUrl: String = "",
        )

        /** 通用卡（漫画/活动等）。 */
        @Serializable
        data class CommonJson(
            val id: Long = 0L,
            val title: String = "",
            val cover: String = "",
            @SerialName("jump_url")
            val jumpUrl: String = "",
        )

        /** 图文/专栏混合（新版 opus）。 */
        @Serializable
        data class OpusJson(
            @SerialName("jump_url")
            val jumpUrl: String = "",
            val title: String = "",
        )
    }

    /** 计数模块。 */
    @Serializable
    data class DynamicStatJson(
        val comment: StatItemJson? = null,
        val forward: StatItemJson? = null,
        val like: StatItemJson? = null,
    ) {
        @Serializable
        data class StatItemJson(
            val count: Long = 0L,
        )
    }
}
