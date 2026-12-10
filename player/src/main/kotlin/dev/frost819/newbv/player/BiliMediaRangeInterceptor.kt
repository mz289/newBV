package dev.frost819.newbv.player

import okhttp3.Interceptor
import okhttp3.Response

/**
 * B 站媒体请求 Range 头补齐拦截器。
 *
 * 2026-10 起 B 站部分媒体 CDN（腾讯云 EdgeOne 备份站、Akamai）会把「整文件 GET 且不带
 * Range」的请求当成爬虫拦截：EdgeOne 返回非标准 HTTP 567（Restricted Access），Akamai
 * 返回 403。带 `Range: bytes=0-` 的同一请求则正常返回 206 与媒体数据。
 *
 * ExoPlayer 的 `OkHttpDataSource` 在「position=0 且长度未知」时按设计不发送 Range
 * （media3 `HttpUtil.buildRangeRequestHeader` 此时返回 null），所以第三方播放器会在被
 * 分到这些 CDN 的视频上直接起播失败 —— 表现为「部分视频能播、部分一直转圈/Source error」，
 * 因为 B 站按视频/请求随机分配 CDN。
 *
 * 这里只给「GET + 尚无 Range + B 站媒体域名」的请求补一个开区间 `Range: bytes=0-`：
 * - 语义等价于整文件 GET：服务端忽略 Range 时仍返回 200，不改变读取范围；
 * - 已有 Range（seek/续读时 media3 会写 `bytes=N-` 或闭区间）一律不动；
 * - 非媒体域名（API / 图片 / 字幕）不碰。
 *
 * 对应改动只挂在播放器专用的 OkHttpClient 上（[OkHttpUtil.generateCustomSslOkHttpClient]），
 * 不影响 bili-api 的接口请求。
 */
class BiliMediaRangeInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val range =
            requiredRangeHeader(request.method, request.url.host, request.header("Range"))
                ?: return chain.proceed(request)
        val builder = request.newBuilder().header("Range", range)
        if (request.header("Accept") == null) {
            builder.header("Accept", "*/*")
        }
        return chain.proceed(builder.build())
    }

    companion object {
        /** B 站媒体域名后缀（upos 主站 / 备份站 / Akamai / PCDN）。 */
        private val MEDIA_HOST_SUFFIXES =
            listOf(
                ".bilivideo.com",
                ".bilivideo.cn",
                ".akamaized.net",
                ".mountaintoys.cn",
            )

        /**
         * 计算需要补的 Range 值。
         *
         * @return `bytes=0-` 表示需要补开区间；null 表示保持原请求不变。
         */
        internal fun requiredRangeHeader(
            method: String,
            host: String,
            existingRange: String?,
        ): String? {
            if (!method.equals("GET", ignoreCase = true)) return null
            if (existingRange != null) return null
            val lowerHost = host.lowercase()
            if (MEDIA_HOST_SUFFIXES.none { lowerHost.endsWith(it) }) return null
            return "bytes=0-"
        }
    }
}
