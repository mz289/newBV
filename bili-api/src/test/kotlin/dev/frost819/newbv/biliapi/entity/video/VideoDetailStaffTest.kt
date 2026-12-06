package dev.frost819.newbv.biliapi.entity.video

import bilibili.app.archive.v1.arc
import bilibili.app.archive.v1.author
import bilibili.app.view.v1.staff
import bilibili.app.view.v1.viewReply
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.biliapi.http.entity.user.Staff
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test

/**
 * 联合投稿（staff）字段链路测试。
 *
 * JSON 门禁：本仓 Json 无全局 snake_case 命名策略，多词字段（due_date/label_theme/
 * text_color 等）漏 @SerialName 会静默落默认值，必须用真实响应 JSON 做防回归。
 * staff 条目内嵌 vip/label/official 深层结构，任何必填字段缺失都会让整条 staff
 * 解析失败，进而让整份视频详情解析抛异常。
 */
class VideoDetailStaffTest {
    private val json =
        Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
        }

    /** BV1xYCPzEE6x（小佛懒羊 × 泠月霜汐 联合投稿）web 接口实测 staff 数组原文。 */
    private val realStaffJson =
        """
        [
            {
                "mid": 2552018,
                "title": "UP主",
                "name": "小佛懒羊",
                "face": "https://i2.hdslb.com/bfs/face/fbdd048374df955436552f2221dc47c9d8860579.jpg",
                "vip": {
                    "type": 1,
                    "status": 0,
                    "due_date": 1791043200000,
                    "vip_pay_type": 0,
                    "theme_type": 0,
                    "label": {
                        "path": "",
                        "text": "",
                        "label_theme": "",
                        "text_color": "",
                        "bg_style": 0,
                        "bg_color": "",
                        "border_color": "",
                        "use_img_label": true,
                        "img_label_uri_hans": "",
                        "img_label_uri_hant": "",
                        "img_label_uri_hans_static": "https://i0.hdslb.com/bfs/vip/d7b702ef65a976b20ed854cbd04cb9e27341bb79.png",
                        "img_label_uri_hant_static": "https://i0.hdslb.com/bfs/activity-plat/static/20220614/e369244d0b14644f5e1a06431e22a4d5/KJunwh19T5.png",
                        "label_id": 0,
                        "label_goto": null,
                        "img_label_uri_i18n": "",
                        "img_label_uri_i18n_static": "",
                        "label_type": 0
                    },
                    "avatar_subscript": 0,
                    "nickname_color": "",
                    "role": 0,
                    "avatar_subscript_url": "",
                    "tv_vip_status": 0,
                    "tv_vip_pay_type": 0,
                    "tv_due_date": 0,
                    "avatar_icon": {
                        "icon_resource": {}
                    },
                    "ott_info": {
                        "vip_type": 1,
                        "pay_type": 0,
                        "pay_channel_id": "",
                        "status": 0,
                        "overdue_time": 1629043200
                    },
                    "super_vip": {
                        "is_super_vip": false
                    }
                },
                "official": {
                    "role": 0,
                    "title": "",
                    "desc": "",
                    "type": -1
                },
                "follower": 1205,
                "label_style": 0
            },
            {
                "mid": 446709534,
                "title": "调校",
                "name": "泠月霜汐",
                "face": "https://i0.hdslb.com/bfs/face/2d2d6fd9798fd4580fcc0239a5c9866ccb19de6e.jpg",
                "vip": {
                    "type": 2,
                    "status": 1,
                    "due_date": 1827244800000,
                    "vip_pay_type": 1,
                    "theme_type": 0,
                    "label": {
                        "path": "http://i0.hdslb.com/bfs/vip/label_annual.png",
                        "text": "年度大会员",
                        "label_theme": "annual_vip",
                        "text_color": "#FFFFFF",
                        "bg_style": 1,
                        "bg_color": "#FB7299",
                        "border_color": "",
                        "use_img_label": true,
                        "img_label_uri_hans": "",
                        "img_label_uri_hant": "",
                        "img_label_uri_hans_static": "https://i0.hdslb.com/bfs/vip/8d4f8bfc713826a5412a0a27eaaac4d6b9ede1d9.png",
                        "img_label_uri_hant_static": "https://i0.hdslb.com/bfs/activity-plat/static/20220614/e369244d0b14644f5e1a06431e22a4d5/VEW8fCC0hg.png",
                        "label_id": -22,
                        "label_goto": {
                            "mobile": "https://big.bilibili.com/mobile/index?navhide=1&from_spmid=vipicon",
                            "pc_web": "https://account.bilibili.com/big?from_spmid=vipicon"
                        },
                        "img_label_uri_i18n": "",
                        "img_label_uri_i18n_static": "",
                        "label_type": 1
                    },
                    "avatar_subscript": 1,
                    "nickname_color": "#FB7299",
                    "role": 3,
                    "avatar_subscript_url": "",
                    "tv_vip_status": 0,
                    "tv_vip_pay_type": 0,
                    "tv_due_date": 0,
                    "avatar_icon": {
                        "icon_type": 1,
                        "icon_resource": {}
                    },
                    "ott_info": {
                        "vip_type": 0,
                        "pay_type": 0,
                        "pay_channel_id": "",
                        "status": 0,
                        "overdue_time": 0
                    },
                    "super_vip": {
                        "is_super_vip": false
                    }
                },
                "official": {
                    "role": 0,
                    "title": "",
                    "desc": "",
                    "type": -1
                },
                "follower": 340,
                "label_style": 0
            }
        ]
        """.trimIndent()

    @Test
    fun `web staff array deserializes real response`() {
        val staffList = json.decodeFromString<List<Staff>>(realStaffJson)

        assertThat(staffList).hasSize(2)
        // UP 主本人（第一项）
        assertThat(staffList[0].mid).isEqualTo(2552018L)
        assertThat(staffList[0].title).isEqualTo("UP主")
        assertThat(staffList[0].name).isEqualTo("小佛懒羊")
        assertThat(staffList[0].follower).isEqualTo(1205)
        assertThat(staffList[0].face).isNotEmpty()
        assertThat(staffList[0].vip.status).isEqualTo(0)
        assertThat(staffList[0].vip.dueDate).isEqualTo(1791043200000L)
        assertThat(staffList[0].official.type).isEqualTo(-1)
        // 合作成员（调校分工，年度大会员）
        assertThat(staffList[1].mid).isEqualTo(446709534L)
        assertThat(staffList[1].title).isEqualTo("调校")
        assertThat(staffList[1].name).isEqualTo("泠月霜汐")
        assertThat(staffList[1].follower).isEqualTo(340)
        assertThat(staffList[1].vip.dueDate).isEqualTo(1827244800000L)
        assertThat(staffList[1].vip.label.labelTheme).isEqualTo("annual_vip")
        assertThat(staffList[1].vip.label.text).isEqualTo("年度大会员")
        assertThat(staffList[1].vip.label.useImgLabel).isTrue()
        assertThat(staffList[1].vip.avatarSubscript).isEqualTo(1)
        assertThat(staffList[1].vip.nicknameColor).isEqualTo("#FB7299")
    }

    @Test
    fun `fromViewReply maps grpc staff list to domain`() {
        val grpcReply =
            viewReply {
                bvid = "BV1xx"
                arc =
                    arc {
                        aid = 1L
                        firstCid = 2L
                        author =
                            author {
                                mid = 2552018L
                                name = "小佛懒羊"
                                face = "http://face1.test"
                            }
                    }
                staff +=
                    staff {
                        mid = 2552018L
                        title = "UP主"
                        name = "小佛懒羊"
                        face = "http://face1.test"
                    }
                staff +=
                    staff {
                        mid = 446709534L
                        title = "调校"
                        name = "泠月霜汐"
                        face = "http://face2.test"
                    }
            }

        val detail = VideoDetail.fromViewReply(grpcReply)

        assertThat(detail.staff).hasSize(2)
        assertThat(detail.staff[0].mid).isEqualTo(2552018L)
        assertThat(detail.staff[0].name).isEqualTo("小佛懒羊")
        assertThat(detail.staff[0].title).isEqualTo("UP主")
        assertThat(detail.staff[0].face).isEqualTo("http://face1.test")
        assertThat(detail.staff[1].mid).isEqualTo(446709534L)
        assertThat(detail.staff[1].name).isEqualTo("泠月霜汐")
        assertThat(detail.staff[1].title).isEqualTo("调校")
    }

    @Test
    fun `fromViewReply without staff yields empty staff list`() {
        val grpcReply =
            viewReply {
                bvid = "BV1xx"
                arc =
                    arc {
                        aid = 1L
                        firstCid = 2L
                    }
            }

        val detail = VideoDetail.fromViewReply(grpcReply)

        assertThat(detail.staff).isEmpty()
    }
}
