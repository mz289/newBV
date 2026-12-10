package dev.frost819.newbv.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * [BiliMediaRangeInterceptor.requiredRangeHeader] 的单元测试。
 *
 * 覆盖 B 站 CDN 的 Range 风控规则：只有「GET + 无 Range + 媒体域名」才补
 * `bytes=0-`；API、图片、已有 Range、非 GET 一律保持原样。
 */
class BiliMediaRangeInterceptorTest {
    @Test
    fun `adds open ended range for bili media host without range`() {
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "upos-sz-mirrorcosov.bilivideo.com",
                existingRange = null,
            ),
        ).isEqualTo("bytes=0-")
    }

    @Test
    fun `adds range for akamai and pcdn hosts`() {
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "upos-hz-mirrorakam.akamaized.net",
                existingRange = null,
            ),
        ).isEqualTo("bytes=0-")
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "b-baaa45b86fg3tch6cg12ggiub844c.edge.mountaintoys.cn",
                existingRange = null,
            ),
        ).isEqualTo("bytes=0-")
    }

    @Test
    fun `keeps existing range untouched`() {
        // seek/续读时 media3 自己会写 Range，重复补头会让 CDN 拒绝或错读
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "upos-sz-mirrorcos.bilivideo.com",
                existingRange = "bytes=1048576-",
            ),
        ).isNull()
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "upos-sz-mirrorcos.bilivideo.com",
                existingRange = "bytes=0-1048575",
            ),
        ).isNull()
    }

    @Test
    fun `ignores non GET methods`() {
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "HEAD",
                host = "upos-sz-mirrorcos.bilivideo.com",
                existingRange = null,
            ),
        ).isNull()
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "POST",
                host = "upos-sz-mirrorcos.bilivideo.com",
                existingRange = null,
            ),
        ).isNull()
    }

    @Test
    fun `ignores non media hosts`() {
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "api.bilibili.com",
                existingRange = null,
            ),
        ).isNull()
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "i0.hdslb.com",
                existingRange = null,
            ),
        ).isNull()
        // 只认「.后缀」边界，防止 evil-bilivideo.com 这类伪造域名命中
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "GET",
                host = "evil-bilivideo.com",
                existingRange = null,
            ),
        ).isNull()
    }

    @Test
    fun `host match is case insensitive`() {
        assertThat(
            BiliMediaRangeInterceptor.requiredRangeHeader(
                method = "get",
                host = "UPOS-SZ-MIRRORCOS.BILIVIDEO.COM",
                existingRange = null,
            ),
        ).isEqualTo("bytes=0-")
    }
}
