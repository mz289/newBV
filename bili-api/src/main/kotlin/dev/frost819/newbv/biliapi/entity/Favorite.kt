package dev.frost819.newbv.biliapi.entity

import dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteFolderInfoListData
import dev.frost819.newbv.biliapi.http.entity.user.favorite.UserFavoriteFoldersData
import kotlinx.serialization.Serializable

enum class FavoriteItemType(
    val value: Int,
) {
    All(0),
    Video(2),
    Audio(12),
    VideoCollection(21),
    ;

    companion object {
        fun fromValue(typeId: Int) = entries.first { it.value == typeId }
    }
}

/**
 * 收藏夹元数据
 *
 * @param id 收藏夹mlid（完整id） 收藏夹原始id+创建者mid尾号2位
 * @param fid 收藏夹原始id
 * @param mid 创建者mid
 * @param title 收藏夹标题
 * @param cover 收藏夹封面图片url
 * @param mediaCount 收藏夹内容数量
 * @param intro 收藏夹简介
 * @param isPrivate 是否私密收藏夹
 * @param isDefault 是否默认收藏夹（默认夹不可删除/置顶）
 */
data class FavoriteFolderMetadata(
    val id: Long,
    val fid: Long,
    val mid: Long,
    val title: String,
    val cover: String?,
    var videoInThisFav: Boolean,
    val mediaCount: Int,
    /** 收藏夹简介（管理操作回填用；列表接口不下发时为空串）。 */
    val intro: String = "",
    /** 是否私密收藏夹（`attr` 第 0 位：1 私有 / 0 公开）。 */
    val isPrivate: Boolean = false,
    /** 是否默认收藏夹（`attr` 第 1 位：0 默认收藏夹 / 1 其他）。默认收藏夹不可删除/置顶。 */
    val isDefault: Boolean = true,
) {
    companion object {
        fun fromHttpFavoriteFolderInfo(
            httpFavoriteFolderInfo: dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteFolderInfo,
        ): FavoriteFolderMetadata =
            FavoriteFolderMetadata(
                id = httpFavoriteFolderInfo.id,
                fid = httpFavoriteFolderInfo.fid,
                mid = httpFavoriteFolderInfo.mid,
                title = httpFavoriteFolderInfo.title,
                cover = httpFavoriteFolderInfo.cover,
                videoInThisFav = httpFavoriteFolderInfo.favState == 1,
                mediaCount = httpFavoriteFolderInfo.mediaCount,
                intro = httpFavoriteFolderInfo.intro,
                isPrivate = httpFavoriteFolderInfo.attr and 0x01 == 0x01,
                isDefault = httpFavoriteFolderInfo.attr and 0x02 == 0,
            )

        fun fromHttpUserFavoriteFolder(
            httpUserFavoriteFoldersData: UserFavoriteFoldersData.UserFavoriteFolder,
        ): FavoriteFolderMetadata =
            FavoriteFolderMetadata(
                id = httpUserFavoriteFoldersData.id,
                fid = httpUserFavoriteFoldersData.fid,
                mid = httpUserFavoriteFoldersData.mid,
                title = httpUserFavoriteFoldersData.title,
                cover = null,
                videoInThisFav = httpUserFavoriteFoldersData.favState == 1,
                mediaCount = httpUserFavoriteFoldersData.mediaCount,
                isPrivate = httpUserFavoriteFoldersData.attr and 0x01 == 0x01,
                isDefault = httpUserFavoriteFoldersData.attr and 0x02 == 0,
            )
    }
}

data class FavoriteFolderData(
    val info: FavoriteFolderMetadata,
    val medias: List<FavoriteItem>,
    val hasMore: Boolean,
) {
    companion object {
        fun fromHttpFavoriteFolderInfoListData(
            httpFavoriteFolderInfoListData: FavoriteFolderInfoListData,
        ): FavoriteFolderData =
            FavoriteFolderData(
                info =
                    FavoriteFolderMetadata.fromHttpFavoriteFolderInfo(
                        httpFavoriteFolderInfoListData.info,
                    ),
                medias =
                    httpFavoriteFolderInfoListData.medias.map {
                        FavoriteItem.fromHttpFavoriteItem(
                            it,
                        )
                    },
                hasMore = httpFavoriteFolderInfoListData.hasMore,
            )
    }
}

data class FavoriteItem(
    val id: Long,
    val type: FavoriteItemType,
    val title: String,
    val cover: String,
    val intro: String,
    val page: Int,
    val duration: Int,
    val upper: Upper,
    val link: String,
    val pubtime: Long,
    val bvid: String,
    /** 播放数（cnt_info.play）。 */
    val play: Int = -1,
    /** 弹幕数（cnt_info.danmaku）。 */
    val danmaku: Int = -1,
) {
    companion object {
        fun fromHttpFavoriteItem(
            httpFavoriteItem: dev.frost819.newbv.biliapi.http.entity.user.favorite.FavoriteItem,
        ): FavoriteItem =
            FavoriteItem(
                id = httpFavoriteItem.id,
                type = FavoriteItemType.fromValue(httpFavoriteItem.type),
                title = httpFavoriteItem.title,
                cover = httpFavoriteItem.cover,
                intro = httpFavoriteItem.intro,
                page = httpFavoriteItem.page,
                duration = httpFavoriteItem.duration,
                upper = Upper.fromHttpUpper(httpFavoriteItem.upper),
                link = httpFavoriteItem.link,
                pubtime = httpFavoriteItem.pubtime,
                bvid = httpFavoriteItem.bvid,
                play = httpFavoriteItem.cntInfo.play,
                danmaku = httpFavoriteItem.cntInfo.danmaku,
            )
    }
}

@Serializable
data class Upper(
    val mid: Long,
    val name: String,
    val face: String,
) {
    companion object {
        fun fromHttpUpper(httpUpper: dev.frost819.newbv.biliapi.http.entity.user.favorite.Upper): Upper =
            Upper(
                mid = httpUpper.mid,
                name = httpUpper.name,
                face = httpUpper.face,
            )
    }
}
