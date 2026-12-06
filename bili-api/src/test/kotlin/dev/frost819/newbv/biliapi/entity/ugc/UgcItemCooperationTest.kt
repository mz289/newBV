package dev.frost819.newbv.biliapi.entity.ugc

import bilibili.app.card.v1.base
import bilibili.app.card.v1.smallCoverV5
import bilibili.app.card.v1.up
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.video.VideoInfo
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/**
 * 热门卡片联合投稿（cooperation）字段链路测试。
 *
 * web 热门（x/web-interface/popular）不下发 staff 数组，仅以 rights.is_cooperation
 * 标记联合投稿；gRPC 热门（SmallCoverV5.up.cooperation）由服务端直接下发文案。
 * 两条路径都要把「等联合创作」带到 [UgcItem.cooperation]。
 */
class UgcItemCooperationTest {
    /** web 热门接口与 BiliHttpApi 同参的 Json 实例不可直接取用，这里以相同配置反序列化。 */
    private val json =
        Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
            prettyPrint = true
        }

    /** 实测 web 热门 pn=1 的联合投稿条目（rights.is_cooperation=1，无 staff 数组）。 */
    private val jointItemJson =
        """
            {
                "aid": 117726345431482,
                "videos": 1,
                "tid": 29,
                "tname": "音乐现场",
                "copyright": 3,
                "pic": "http://i0.hdslb.com/bfs/archive/a7c3b0b0b8638d0722d9fa32e5852dbceb050a35.jpg",
                "title": "【曾沛慈×毛不易】《好不容易》舞台｜声生不息天涯共此时",
                "pubdate": 1796362108,
                "ctime": 1796362108,
                "desc": "",
                "state": 0,
                "duration": 286,
                "mission_id": 4075546,
                "rights": {
                    "bp": 0,
                    "elec": 0,
                    "download": 0,
                    "movie": 0,
                    "pay": 0,
                    "hd5": 0,
                    "no_reprint": 0,
                    "autoplay": 1,
                    "ugc_pay": 0,
                    "is_cooperation": 1,
                    "ugc_pay_preview": 0,
                    "no_background": 0,
                    "arc_pay": 0,
                    "pay_free_watch": 0
                },
                "owner": {
                    "mid": 3546795672079131,
                    "name": "曾沛慈_TsengPets",
                    "face": "https://i0.hdslb.com/bfs/face/6de277a2d6c59e7b2876a73440e5f852a5824127.jpg"
                },
                "stat": {
                    "aid": 117726345431482,
                    "view": 1043295,
                    "danmaku": 13224,
                    "reply": 19052,
                    "favorite": 15516,
                    "coin": 27054,
                    "share": 9971,
                    "now_rank": 0,
                    "his_rank": 51,
                    "like": 36160,
                    "dislike": 0,
                    "vt": 0,
                    "vv": 1043295,
                    "fav_g": 47,
                    "like_g": 49
                },
                "dynamic": "",
                "cid": 44155273220,
                "dimension": {
                    "width": 3840,
                    "height": 2160,
                    "rotate": 0
                },
                "short_link_v2": "https://b23.tv/BV17vkWzREf3",
                "first_frame": "http://i2.hdslb.com/bfs/storyff/_00002f3zf00j7rpn82g7ift17mdlusb_firsti.jpg",
                "pub_location": "北京",
                "cover43": "http://i1.hdslb.com/bfs/archive/0ed478e6c9a117569026cc11b1350537b69999fd.jpg",
                "tidv2": 2018,
                "tnamev2": "音乐现场",
                "pid_v2": 1003,
                "pid_name_v2": "音乐",
                "attribute_v3": 4,
                "current_state": 0,
                "global_state": 0,
                "human_type_id": 1003,
                "bvid": "BV17vkWzREf3",
                "season_type": 0,
                "is_ogv": false,
                "ogv_info": null,
                "enable_vt": 0,
                "ai_rcmd": null,
                "rcmd_reason": {
                    "content": "",
                    "corner_mark": 1
                }
            }
        """.trimIndent()

    /** 实测 web 热门 pn=1 的非联合投稿条目。 */
    private val nonJointItemJson =
        """
            {
                "aid": 117727419177660,
                "videos": 1,
                "tid": 199,
                "tname": "明星舞蹈",
                "copyright": 1,
                "pic": "http://i2.hdslb.com/bfs/archive/6cc352387b2ad4f19fe9461facbca38487074a9f.jpg",
                "title": "每 天 一 遍 💃 初 恋 再 见！",
                "pubdate": 1796444700,
                "ctime": 1796378516,
                "desc": "还是被嘟嘟嘟洗脑了！！抓住最后的尾巴~~\n点赞过5w加更跳舞视频~！！！",
                "state": 0,
                "duration": 84,
                "rights": {
                    "bp": 0,
                    "elec": 0,
                    "download": 0,
                    "movie": 0,
                    "pay": 0,
                    "hd5": 0,
                    "no_reprint": 1,
                    "autoplay": 1,
                    "ugc_pay": 0,
                    "is_cooperation": 0,
                    "ugc_pay_preview": 0,
                    "no_background": 0,
                    "arc_pay": 0,
                    "pay_free_watch": 0
                },
                "owner": {
                    "mid": 15385187,
                    "name": "兔总裁s",
                    "face": "https://i2.hdslb.com/bfs/face/e37d01c3ea133d932a71299d4f86fa8d5fdf29ae.jpg"
                },
                "stat": {
                    "aid": 117727419177660,
                    "view": 693923,
                    "danmaku": 784,
                    "reply": 1006,
                    "favorite": 19222,
                    "coin": 5301,
                    "share": 1097,
                    "now_rank": 0,
                    "his_rank": 0,
                    "like": 29841,
                    "dislike": 0,
                    "vt": 0,
                    "vv": 693923,
                    "fav_g": 928,
                    "like_g": 760
                },
                "dynamic": "嘟嘟嘟嘟嘟嘟嘟~~~~",
                "cid": 44161762137,
                "dimension": {
                    "width": 3840,
                    "height": 2160,
                    "rotate": 0
                },
                "short_link_v2": "https://b23.tv/BV1aVkxzmEEW",
                "first_frame": "http://i2.hdslb.com/bfs/storyff/_00003uzl7ofu1pzc025ekvbypi17e9b_firsti.jpg",
                "pub_location": "天津",
                "cover43": "http://i2.hdslb.com/bfs/archive/c43cae6308dbb8e34e9ed1feedc257548d82b723.jpg",
                "tidv2": 2031,
                "tnamev2": "明星舞蹈",
                "pid_v2": 1004,
                "pid_name_v2": "舞蹈",
                "attribute_v3": 4,
                "current_state": 0,
                "global_state": 0,
                "human_type_id": 1004,
                "bvid": "BV1aVkxzmEEW",
                "season_type": 0,
                "is_ogv": false,
                "ogv_info": null,
                "enable_vt": 0,
                "ai_rcmd": null,
                "rcmd_reason": {
                    "content": "",
                    "corner_mark": 0
                }
            }
        """.trimIndent()

    @Test
    fun `web popular joint item maps cooperation label`() {
        val videoInfo = json.decodeFromString<VideoInfo>(jointItemJson)

        val item = UgcItem.fromVideoInfo(videoInfo)

        assertThat(item.author).isEqualTo("曾沛慈_TsengPets")
        assertThat(item.cooperation).isEqualTo("等联合创作")
    }

    @Test
    fun `web popular non-joint item maps empty cooperation`() {
        val videoInfo = json.decodeFromString<VideoInfo>(nonJointItemJson)

        val item = UgcItem.fromVideoInfo(videoInfo)

        assertThat(item.cooperation).isEmpty()
    }

    @Test
    fun `grpc small cover v5 maps up cooperation`() {
        val card =
            smallCoverV5 {
                base =
                    base {
                        param = "1000"
                        title = "标题"
                        cover = "http://cover.test"
                        idx = 1L
                    }
                up =
                    up {
                        id = 2L
                        name = "UP主"
                        cooperation = "等联合创作"
                    }
                rightDesc1 = "UP主"
            }

        val item = UgcItem.fromSmallCoverV5(card)

        assertThat(item.cooperation).isEqualTo("等联合创作")
        assertThat(item.authorMid).isEqualTo(2L)
    }

    @Test
    fun `grpc small cover v5 dedupes when author line already contains label`() {
        val card =
            smallCoverV5 {
                base =
                    base {
                        param = "1000"
                        title = "标题"
                        cover = "http://cover.test"
                        idx = 1L
                    }
                up =
                    up {
                        id = 2L
                        name = "UP主"
                        cooperation = "等联合创作"
                    }
                rightDesc1 = "UP主等联合创作"
            }

        val item = UgcItem.fromSmallCoverV5(card)

        assertThat(item.cooperation).isEmpty()
    }

    @Test
    fun `grpc small cover v5 non-joint maps empty cooperation`() {
        val card =
            smallCoverV5 {
                base =
                    base {
                        param = "1000"
                        title = "标题"
                        cover = "http://cover.test"
                        idx = 1L
                    }
                up =
                    up {
                        id = 2L
                        name = "UP主"
                    }
                rightDesc1 = "UP主"
            }

        val item = UgcItem.fromSmallCoverV5(card)

        assertThat(item.cooperation).isEmpty()
    }
}
