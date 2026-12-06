package dev.frost819.newbv.biliapi.entity.user

import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.history.HistoryV2Item
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/**
 * 旧版历史记录条目（/x/v2/history）JSON 反序列化测试。
 *
 * JSON 门禁：rights.is_cooperation 是历史卡片「等联合创作」的唯一数据来源，
 * 多词字段漏 @SerialName 会静默落默认值，用文档示例 schema 的真实 JSON 防回归。
 */
class HistoryV2JsonTest {
    private val json =
        Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
            prettyPrint = true
        }

    /** 联合投稿条目（schema 取自 bilibili-API-collect 文档响应示例，is_cooperation=1）。 */
    private val jointItemJson =
        """
        {
            "aid": 497899395,
            "videos": 1,
            "tid": 189,
            "tname": "电脑装机",
            "copyright": 1,
            "pic": "http://i0.hdslb.com/bfs/archive/fd4e0893b234ee729cf1519876543210.jpg",
            "title": "600元的2007款iMac，如今过时了吗？",
            "pubdate": 1587727345,
            "ctime": 1587708111,
            "desc": "苹果东西是真的保值",
            "state": 0,
            "duration": 389,
            "mission_id": 13106,
            "rights": {
                "bp": 0,
                "elec": 0,
                "download": 0,
                "movie": 0,
                "pay": 0,
                "hd5": 1,
                "no_reprint": 1,
                "autoplay": 1,
                "ugc_pay": 0,
                "is_cooperation": 1,
                "ugc_pay_preview": 0,
                "no_background": 0
            },
            "owner": {
                "mid": 3391089,
                "name": "数字云糕Official",
                "face": "http://i2.hdslb.com/bfs/face/238dfbca5dda5de2d5ba95ee4e25804714e2b5e2.jpg"
            },
            "stat": {
                "aid": 497899395,
                "view": 23325,
                "danmaku": 92
            },
            "dynamic": "#IMAC##APPLE##MAC#",
            "cid": 182570131,
            "dimension": {
                "width": 1920,
                "height": 1080,
                "rotate": 0
            },
            "favorite": false,
            "type": 3,
            "sub_type": 0,
            "device": 3,
            "progress": -1,
            "view_at": 1588828357,
            "kid": 497899395,
            "business": "archive",
            "bvid": "BV1NK41157EF"
        }
        """.trimIndent()

    @Test
    fun `v2 history item parses cooperation flag and metadata`() {
        val item = json.decodeFromString<HistoryV2Item>(jointItemJson)
        val mapped = HistoryItem.fromHistoryV2Item(item)

        assertThat(mapped.oid).isEqualTo(497899395L)
        assertThat(mapped.bvid).isEqualTo("BV1NK41157EF")
        assertThat(mapped.cid).isEqualTo(182570131L)
        assertThat(mapped.title).isEqualTo("600元的2007款iMac，如今过时了吗？")
        assertThat(mapped.author).isEqualTo("数字云糕Official")
        assertThat(mapped.mid).isEqualTo(3391089L)
        assertThat(mapped.duration).isEqualTo(389)
        // 已看完（progress=-1）保持原值，展示层据此拉满进度条
        assertThat(mapped.progress).isEqualTo(-1)
        assertThat(mapped.type).isEqualTo(HistoryItemType.Archive)
        assertThat(mapped.cooperation).isEqualTo("等联合创作")
    }

    @Test
    fun `v2 history non-joint item maps empty cooperation`() {
        val item = json.decodeFromString<HistoryV2Item>(jointItemJson).copy(
            rights = json.decodeFromString<HistoryV2Item>(jointItemJson).rights?.copy(isCooperation = 0),
        )
        val mapped = HistoryItem.fromHistoryV2Item(item)

        assertThat(mapped.cooperation).isEmpty()
    }
}
