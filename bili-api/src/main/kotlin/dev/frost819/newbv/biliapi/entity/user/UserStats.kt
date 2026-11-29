package dev.frost819.newbv.biliapi.entity.user

/**
 * 用户公开数据（UP 主页头部展示用）。
 *
 * 来源：GET /x/web-interface/card（匿名可访问）。
 *
 * @property follower 粉丝数。
 * @property likeNum 获赞数。
 * @property archiveCount 投稿数。
 */
data class UserCardStats(
    val follower: Int,
    val likeNum: Int,
    val archiveCount: Int,
)
