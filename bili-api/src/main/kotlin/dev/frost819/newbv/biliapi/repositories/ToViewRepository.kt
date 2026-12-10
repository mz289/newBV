package dev.frost819.newbv.biliapi.repositories

import dev.frost819.newbv.biliapi.entity.ApiType
import dev.frost819.newbv.biliapi.entity.user.ToViewData
import dev.frost819.newbv.biliapi.http.BiliHttpApi

class ToViewRepository(
    private val authRepository: AuthRepository,
) {
    private fun requireCsrf(): String =
        authRepository.biliJct?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("bili_jct is empty")

    private fun requireAccessToken(): String =
        authRepository.accessToken?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("access_token is empty")

    suspend fun getToView(
        cursor: Long,
        preferApiType: ApiType,
    ): ToViewData =
        when (authRepository.effectiveApiType(preferApiType, "to-view")) {
            ApiType.Web -> {
                val data =
                    BiliHttpApi
                        .getToView(
                            // viewAt = cursor,
                        ).getResponseData()
                ToViewData.fromToViewResponse(data)
            }

            ApiType.App -> {
                val data =
                    BiliHttpApi
                        .getToView(
                            accessKey = requireAccessToken(),
                        ).getResponseData()
                ToViewData.fromToViewResponse(data)
            }
        }

    suspend fun addToView(
        aid: Long,
        bvid: String? = null,
        preferApiType: ApiType,
    ) {
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "to-view")) {
                ApiType.Web ->
                    BiliHttpApi.addToView(avid = aid, bvid = bvid, csrf = requireCsrf())
                ApiType.App ->
                    BiliHttpApi.addToViewWithAccessKey(
                        avid = aid,
                        bvid = bvid,
                        accessKey = requireAccessToken(),
                    )
            }
        if (!success) throw Exception("添加到稍后再看失败：$message")
    }

    /**
     * 批量删除稍后再看。
     *
     * @param aids 稿件 avid 列表（空列表直接忽略，不发请求）
     */
    suspend fun delToViewBatch(
        aids: List<Long>,
        preferApiType: ApiType,
    ) {
        if (aids.isEmpty()) return
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "to-view")) {
                ApiType.Web -> BiliHttpApi.delToViewBatch(aids = aids, csrf = requireCsrf())
                ApiType.App -> BiliHttpApi.delToViewBatch(aids = aids, accessKey = requireAccessToken())
            }
        if (!success) throw Exception("批量删除稍后再看失败：$message")
    }

    /** 清空稍后再看列表。 */
    suspend fun clearToView(
        preferApiType: ApiType,
    ) {
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "to-view")) {
                ApiType.Web -> BiliHttpApi.clearToView(csrf = requireCsrf())
                ApiType.App -> BiliHttpApi.clearToView(accessKey = requireAccessToken())
            }
        if (!success) throw Exception("清空稍后再看失败：$message")
    }

    suspend fun delToView(
        aid: Long,
        viewed: Boolean = false,
        preferApiType: ApiType,
    ) {
        val (success, message) =
            when (authRepository.effectiveApiType(preferApiType, "to-view")) {
                ApiType.Web ->
                    BiliHttpApi.delToView(viewed = viewed, avid = aid, csrf = requireCsrf())
                ApiType.App ->
                    BiliHttpApi.delToViewWithAccessKey(
                        viewed = viewed,
                        avid = aid,
                        accessKey = requireAccessToken(),
                    )
            }
        if (!success) throw Exception("删除稍后再看失败：$message")
    }
}
