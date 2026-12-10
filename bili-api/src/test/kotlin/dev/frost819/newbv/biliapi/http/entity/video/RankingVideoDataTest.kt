package dev.frost819.newbv.biliapi.http.entity.video

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.entity.rank.toRankVideos
import dev.frost819.newbv.biliapi.http.entity.BiliResponse
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/**
 * [RankingVideoData] 的 JSON 级反序列化测试。
 *
 * 用真实接口响应样本验证：排行榜条目**不含 `pages` 字段**，专用精简实体必须能完整解析，
 * 且多词 snake_case 字段（无）与嵌套 owner/stat 不被静默丢弃；同时校验名次映射。
 */
class RankingVideoDataTest {
    /** 与 [dev.frost819.newbv.biliapi.http.BiliHttpApi] 同参的 Json 配置。 */
    private val json =
        Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
        }

    @Test
    fun `decodes real ranking v2 response`() {
        val raw =
            checkNotNull(javaClass.getResourceAsStream("/ranking/ranking_v2_sample.json"))
                .readBytes()
                .decodeToString()

        val wrapper = json.decodeFromString<BiliResponse<RankingVideoData>>(raw)

        assertThat(wrapper.code).isEqualTo(0)
        assertThat(wrapper.data!!.note).contains("动态更新")
        assertThat(wrapper.data!!.list).hasSize(2)

        val first = wrapper.data!!.list[0]
        assertThat(first.aid).isGreaterThan(0L)
        assertThat(first.bvid).startsWith("BV")
        assertThat(first.title).isNotEmpty()
        assertThat(first.pic).startsWith("http")
        assertThat(first.duration).isGreaterThan(0)
        assertThat(first.pubdate).isGreaterThan(0L)
        assertThat(first.owner.mid).isGreaterThan(0L)
        assertThat(first.owner.name).isNotEmpty()
        assertThat(first.stat.view).isGreaterThan(0)
        assertThat(first.stat.danmaku).isAtLeast(0)
    }

    @Test
    fun `toRankVideos assigns rank by index and maps UgcItem`() {
        val raw =
            checkNotNull(javaClass.getResourceAsStream("/ranking/ranking_v2_sample.json"))
                .readBytes()
                .decodeToString()
        val data = json.decodeFromString<BiliResponse<RankingVideoData>>(raw).data!!

        val ranked = data.list.toRankVideos()

        assertThat(ranked).hasSize(2)
        assertThat(ranked[0].rank).isEqualTo(1)
        assertThat(ranked[1].rank).isEqualTo(2)
        val item = ranked[0].item
        assertThat(item.aid).isEqualTo(data.list[0].aid)
        assertThat(item.bvid).isEqualTo(data.list[0].bvid)
        assertThat(item.author).isEqualTo(data.list[0].owner.name)
        assertThat(item.authorMid).isEqualTo(data.list[0].owner.mid)
        assertThat(item.cover).isEqualTo(data.list[0].pic)
        assertThat(item.play).isEqualTo(data.list[0].stat.view)
        assertThat(item.danmaku).isEqualTo(data.list[0].stat.danmaku)
        assertThat(item.duration).isEqualTo(data.list[0].duration)
        assertThat(item.pubTime).isNotNull()
    }

    @Test
    fun `decodes minimal payload with all-default entity`() {
        val data = json.decodeFromString<RankingVideoData>("""{"list":[{}],"note":""}""")

        assertThat(data.list).hasSize(1)
        assertThat(data.list[0].aid).isEqualTo(0L)
        assertThat(data.list[0].owner.name).isEmpty()
        assertThat(data.list[0].stat.view).isEqualTo(0)
    }
}
