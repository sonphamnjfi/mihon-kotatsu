package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.DomainRewriteInterceptor
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test

class DomainRewriteInterceptorTest {

    private val interceptor = DomainRewriteInterceptor()

    @Test
    fun `rewrites hentaivnx_com and www_hentaivnx_com urls case-insensitively`() {
        DomainRewriter.rewriteUrl("https://hentaivnx.com") shouldBe
            "https://hentaivnx1.com"
        DomainRewriter.rewriteUrl("https://hentaivnx.com/") shouldBe
            "https://hentaivnx1.com/"
        DomainRewriter.rewriteUrl("https://hentaivnx.com/truyen-hentai/abc") shouldBe
            "https://hentaivnx1.com/truyen-hentai/abc"
        DomainRewriter.rewriteUrl("https://www.hentaivnx.com/?page=2") shouldBe
            "https://hentaivnx1.com/?page=2"
        DomainRewriter.rewriteUrl("HTTPS://WWW.HENTAIVNX.COM/tim-truyen?keyword=elf") shouldBe
            "https://hentaivnx1.com/tim-truyen?keyword=elf"
        DomainRewriter.rewriteUrl("https://hentaivn.college/truyen/1") shouldBe
            "https://hentaivn.college/truyen/1"
        DomainRewriter.rewriteUrl("https://hitomi.la/doujinshi/123.html") shouldBe
            "https://hitomi.la/doujinshi/123.html"
        DomainRewriter.rewriteUrl("not-a-url") shouldBe "not-a-url"
    }

    @Test
    fun `rewrites Referer and Origin headers while preserving other headers`() {
        val original = mapOf(
            "User-Agent" to "TestUA",
            "Referer" to "https://www.hentaivnx.com/truyen-hentai/foo",
            "Origin" to "https://hentaivnx.com",
        )

        DomainRewriter.rewriteHeaders(original) shouldBe mapOf(
            "User-Agent" to "TestUA",
            "Referer" to "https://hentaivnx1.com/truyen-hentai/foo",
            "Origin" to "https://hentaivnx1.com",
        )
    }

    @Test
    fun `interceptor rewrites request url referer origin and strips stale host header`() {
        val request = Request.Builder()
            .url("https://www.hentaivnx.com/truyen-hentai/sample")
            .header("Host", "www.hentaivnx.com")
            .header("Referer", "https://hentaivnx.com/")
            .header("Origin", "https://www.hentaivnx.com")
            .header("Accept", "text/html")
            .build()

        val requestSlot = slot<Request>()
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(capture(requestSlot)) } answers {
            Response.Builder()
                .request(requestSlot.captured)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }

        interceptor.intercept(chain)

        val rewritten = requestSlot.captured
        rewritten.url.toString() shouldBe "https://hentaivnx1.com/truyen-hentai/sample"
        rewritten.header("Host") shouldBe null
        rewritten.header("Referer") shouldBe "https://hentaivnx1.com/"
        rewritten.header("Origin") shouldBe "https://hentaivnx1.com"
        rewritten.header("Accept") shouldBe "text/html"
    }

    @Test
    fun `interceptor leaves unrelated requests untouched`() {
        val request = Request.Builder()
            .url("https://hitomi.la/galleryblock/123.html")
            .header("Referer", "https://hitomi.la/")
            .build()

        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(request) } answers {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }

        val response = interceptor.intercept(chain)

        response.request shouldBe request
    }
}
