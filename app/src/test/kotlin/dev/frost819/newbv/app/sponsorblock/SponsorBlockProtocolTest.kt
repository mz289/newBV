package dev.frost819.newbv.app.sponsorblock

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * [SponsorBlockApi] v4 协议纯逻辑的单元测试。
 *
 * 覆盖哈希前缀计算（与插件 getVideoIDHash().slice(0,4) 对齐）、
 * 桶响应解析（videoID 匹配、actionType 过滤、残缺条目丢弃、UUID 兜底）。
 */
class SponsorBlockProtocolTest {
    @Test
    fun `hash prefix is first four hex chars of sha256`() {
        // 与服务端实测一致：BV1bY4y1v7Mb → 7520，BV1xx411c7mD → 4df8
        assertThat(sponsorHashPrefix("BV1bY4y1v7Mb")).isEqualTo("7520")
        assertThat(sponsorHashPrefix("BV1xx411c7mD")).isEqualTo("4df8")
        assertThat(sponsorHashPrefix("BV1GJ411x7h7")).isEqualTo("d5c2")
    }

    @Test
    fun `parse keeps only skip segments of requested video`() {
        val body =
            """
            [
              {"videoID": "BV1bY4y1v7Mb", "segments": [
                {"UUID": "u1", "category": "sponsor", "actionType": "skip", "segment": [18.913, 32.876]},
                {"UUID": "u2", "category": "music_offtopic", "actionType": "mute", "segment": [40.0, 50.0]},
                {"UUID": "u3", "category": "aigc", "actionType": "full", "segment": [0.0, 100.0]},
                {"UUID": "u4", "category": "poi_highlight", "actionType": "poi", "segment": [60.0, 70.0]},
                {"UUID": "u5", "category": "intro", "actionType": "skip", "segment": [0.0, 3.5]}
              ]},
              {"videoID": "BV17Gpb6TEkJ", "segments": [
                {"UUID": "other", "category": "sponsor", "actionType": "skip", "segment": [1.0, 2.0]}
              ]}
            ]
            """.trimIndent()

        val segments = parseSponsorBuckets(body, "BV1bY4y1v7Mb")

        assertThat(segments.map { it.id }).containsExactly("u1", "u5").inOrder()
        assertThat(segments[0].category).isEqualTo("sponsor")
        assertThat(segments[0].startMs).isEqualTo(18_913L)
        assertThat(segments[0].endMs).isEqualTo(32_876L)
        assertThat(segments[1].endMs).isEqualTo(3_500L)
    }

    @Test
    fun `parse treats missing actionType as skip and tolerates missing uuid`() {
        val body =
            """
            [
              {"videoID": "BV1xx411c7mD", "segments": [
                {"category": "sponsor", "segment": [5.0, 9.5]},
                {"UUID": "", "category": "sponsor", "actionType": "skip", "segment": [10.0, 12.0]}
              ]}
            ]
            """.trimIndent()

        val segments = parseSponsorBuckets(body, "BV1xx411c7mD")

        assertThat(segments).hasSize(2)
        assertThat(segments[0].id).isEqualTo("sponsor_5000_9500")
        assertThat(segments[1].id).isEqualTo("sponsor_10000_12000")
    }

    @Test
    fun `parse drops malformed entries`() {
        val body =
            """
            [
              {"videoID": "BV1xx411c7mD", "segments": [
                {"UUID": "short", "category": "sponsor", "actionType": "skip", "segment": [1.0]},
                {"UUID": "reversed", "category": "sponsor", "actionType": "skip", "segment": [9.0, 3.0]},
                {"UUID": "zero", "category": "sponsor", "actionType": "skip", "segment": [4.0, 4.0]},
                {"UUID": "empty", "category": "sponsor", "actionType": "skip", "segment": []}
              ]}
            ]
            """.trimIndent()

        assertThat(parseSponsorBuckets(body, "BV1xx411c7mD")).isEmpty()
    }

    @Test
    fun `parse returns empty for unknown video or invalid json`() {
        val body =
            """
            [{"videoID": "BV1other", "segments": [
              {"UUID": "x", "category": "sponsor", "actionType": "skip", "segment": [1.0, 2.0]}
            ]}]
            """.trimIndent()

        assertThat(parseSponsorBuckets(body, "BV1xx411c7mD")).isEmpty()
        assertThat(parseSponsorBuckets("<html>404</html>", "BV1xx411c7mD")).isEmpty()
        assertThat(parseSponsorBuckets("", "BV1xx411c7mD")).isEmpty()
    }

    @Test
    fun `parse matches video id case-insensitively`() {
        val body =
            """
            [{"videoID": "bv1xx411c7md", "segments": [
              {"UUID": "x", "category": "sponsor", "actionType": "skip", "segment": [1.0, 2.0]}
            ]}]
            """.trimIndent()

        assertThat(parseSponsorBuckets(body, "BV1xx411c7mD")).hasSize(1)
    }
}
