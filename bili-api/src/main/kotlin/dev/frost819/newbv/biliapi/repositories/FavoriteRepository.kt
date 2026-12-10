package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.CollectedFavoriteFolderList
import dev.frost819.newbv.biliapi.entity.FavoriteFolderData
import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata
import dev.frost819.newbv.biliapi.entity.FavoriteItemType
import dev.frost819.newbv.biliapi.entity.toFavoriteFolderData
import dev.frost819.newbv.biliapi.http.BiliHttpApi

class FavoriteRepository(
    private val authRepository: AuthRepository,
) {
    private fun requireCsrf(): String =
        authRepository.biliJct?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("bili_jct is empty")

    private fun requireAccessToken(): String =
        authRepository.accessToken?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("access_token is empty")

    // region 收藏夹管理（新建 / 编辑 / 删除 / 清理失效 / 置顶）

    /**
     * 获取收藏夹完整信息（含简介、隐私位）。
     *
     * 收藏夹列表接口不下发简介，编辑前用本接口回填，避免保存时把已有简介覆盖成空。
     */
    suspend fun getFolderInfo(
        mediaId: Long,
        preferApiType: ApiType,
    ): FavoriteFolderMetadata {
        val data =
            BiliHttpApi
                .getFavoriteFolderInfo(
                    mediaId = mediaId,
                    accessKey = authRepository.accessToken.takeIf { preferApiType == ApiType.App },
                ).getResponseData()
        return FavoriteFolderMetadata.fromHttpFavoriteFolderInfo(data.info)
    }

    /**
     * 新建收藏夹。
     *
     * @param title 标题（必填）
     * @param intro 简介
     * @param isPrivate 是否私密（false 公开）
     */
    suspend fun createFolder(
        title: String,
        intro: String,
        isPrivate: Boolean,
        preferApiType: ApiType,
    ) {
        val privacy = if (isPrivate) 1 else 0
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "favorite-folder")) {
                ApiType.Web ->
                    BiliHttpApi.addFavoriteFolder(title, intro, privacy, csrf = requireCsrf())

                ApiType.App ->
                    BiliHttpApi.addFavoriteFolder(title, intro, privacy, accessKey = requireAccessToken())
            }
        if (!success) throw Exception("新建收藏夹失败：$message")
    }

    /**
     * 编辑收藏夹（标题 / 简介 / 隐私）。
     *
     * 仅能编辑自己创建的收藏夹；[intro] 为空时服务端会清空简介。
     */
    suspend fun editFolder(
        mediaId: Long,
        title: String,
        intro: String,
        isPrivate: Boolean,
        preferApiType: ApiType,
    ) {
        val privacy = if (isPrivate) 1 else 0
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "favorite-folder")) {
                ApiType.Web ->
                    BiliHttpApi.editFavoriteFolder(mediaId, title, intro, privacy, csrf = requireCsrf())

                ApiType.App ->
                    BiliHttpApi.editFavoriteFolder(
                        mediaId,
                        title,
                        intro,
                        privacy,
                        accessKey = requireAccessToken(),
                    )
            }
        if (!success) throw Exception("编辑收藏夹失败：$message")
    }

    /** 删除收藏夹（可批量；默认收藏夹不可删除）。 */
    suspend fun deleteFolders(
        mediaIds: List<Long>,
        preferApiType: ApiType,
    ) {
        if (mediaIds.isEmpty()) return
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "favorite-folder")) {
                ApiType.Web -> BiliHttpApi.delFavoriteFolders(mediaIds, csrf = requireCsrf())
                ApiType.App -> BiliHttpApi.delFavoriteFolders(mediaIds, accessKey = requireAccessToken())
            }
        if (!success) throw Exception("删除收藏夹失败：$message")
    }

    /** 清理收藏夹内的失效内容（已删除/下架稿件）。 */
    suspend fun cleanFolderInvalidResources(
        mediaId: Long,
        preferApiType: ApiType,
    ) {
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "favorite-folder")) {
                ApiType.Web -> BiliHttpApi.cleanFavoriteFolder(mediaId, csrf = requireCsrf())
                ApiType.App -> BiliHttpApi.cleanFavoriteFolder(mediaId, accessKey = requireAccessToken())
            }
        if (!success) throw Exception("清理失效内容失败：$message")
    }

    /** 置顶收藏夹（仅自己创建的收藏夹）。 */
    suspend fun topFolder(
        mediaId: Long,
        preferApiType: ApiType,
    ) {
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "favorite-folder")) {
                ApiType.Web -> BiliHttpApi.topFavoriteFolder(mediaId, csrf = requireCsrf())
                ApiType.App -> BiliHttpApi.topFavoriteFolder(mediaId, accessKey = requireAccessToken())
            }
        if (!success) throw Exception("置顶收藏夹失败：$message")
    }

    // endregion

    suspend fun checkVideoFavoured(
        aid: Long,
        preferApiType: ApiType,
    ): Boolean =
        BiliHttpApi.checkVideoFavoured(
            avid = aid,
            accessKey = authRepository.accessToken.takeIf { preferApiType == ApiType.App },
        )

    suspend fun updateVideoToFavoriteFolder(
        aid: Long,
        addMediaIds: List<Long>,
        delMediaIds: List<Long>,
        preferApiType: ApiType,
    ) {
        BiliHttpApi.setVideoToFavorite(
            avid = aid,
            type = FavoriteItemType.Video.value,
            addMediaIds = addMediaIds,
            delMediaIds = delMediaIds,
            csrf = authRepository.biliJct.takeIf { preferApiType == ApiType.Web },
            accessKey = authRepository.accessToken.takeIf { preferApiType == ApiType.App },
        )
    }

    suspend fun getAllFavoriteFolderMetadataList(
        mid: Long,
        type: FavoriteItemType = FavoriteItemType.Video,
        rid: Long? = null,
        preferApiType: ApiType,
    ): List<FavoriteFolderMetadata> {
        val userFavoriteFoldersData =
            BiliHttpApi
                .getAllFavoriteFoldersInfo(
                    mid = mid,
                    type = type.value,
                    rid = rid,
                    accessKey = authRepository.accessToken.takeIf { preferApiType == ApiType.App },
                ).getResponseData()
        return userFavoriteFoldersData.list.map {
            FavoriteFolderMetadata.fromHttpUserFavoriteFolder(it)
        }
    }

    suspend fun getFavoriteFolderData(
        mediaId: Long,
        pageSize: Int = 20,
        pageNumber: Int = 1,
        preferApiType: ApiType,
        order: String? = null,
    ): FavoriteFolderData {
        val favoriteFolderListData =
            BiliHttpApi
                .getFavoriteList(
                    mediaId = mediaId,
                    pageSize = pageSize,
                    pageNumber = pageNumber,
                    order = order,
                    accessKey = authRepository.accessToken.takeIf { preferApiType == ApiType.App },
                ).getResponseData()
        return FavoriteFolderData.fromHttpFavoriteFolderInfoListData(favoriteFolderListData)
    }

    /**
     * 获取当前用户[mid]订阅（收藏）的收藏夹/合集列表（分页）。
     */
    suspend fun getCollectedFavoriteFolderList(
        mid: Long,
        pageSize: Int = 20,
        pageNumber: Int = 1,
    ): CollectedFavoriteFolderList {
        val collectedFavoriteFoldersData =
            BiliHttpApi
                .getCollectedFavoriteFolders(
                    mid = mid,
                    pageSize = pageSize,
                    pageNumber = pageNumber,
                ).getResponseData()
        return CollectedFavoriteFolderList.fromHttpCollectedFavoriteFoldersData(collectedFavoriteFoldersData)
    }

    /**
     * 获取订阅的合集[seasonId]内容列表。
     */
    suspend fun getCollectedSeasonData(
        seasonId: Long,
        pageSize: Int = 20,
        pageNumber: Int = 1,
    ): FavoriteFolderData {
        val favSeasonContentData =
            BiliHttpApi
                .getFavSeasonContent(
                    seasonId = seasonId,
                    pageSize = pageSize,
                    pageNumber = pageNumber,
                ).getResponseData()
        return favSeasonContentData.toFavoriteFolderData(seasonId)
    }
}
