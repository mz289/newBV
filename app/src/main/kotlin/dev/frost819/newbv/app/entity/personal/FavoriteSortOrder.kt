package dev.frost819.newbv.app.entity.personal

/**
 * 收藏夹内容排序（服务端数据驱动）。
 *
 * 对应 GET /x/v3/fav/resource/list 的 `order` 参数，
 * 排序由 B 站服务端按全量数据执行，分页结果不因排序而乱序。
 *
 * @property apiValue 传给接口的 order 参数值。
 * @property label 排序行展示文案。
 */
enum class FavoriteSortOrder(
    val apiValue: String,
    val label: String,
) {
    /** 按收藏时间（接口默认序）。 */
    RecentFav("mtime", "最近收藏"),

    /** 按播放量。 */
    MostPlay("view", "最多播放"),

    /** 按投稿时间。 */
    LatestPub("pubtime", "最新投稿"),
}
