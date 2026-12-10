package eu.kanade.tachiyomi.network.interceptor

import eu.kanade.tachiyomi.network.DomainRewriter
import okhttp3.Interceptor
import okhttp3.Response

class DomainRewriteInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val rewrittenUrl = DomainRewriter.rewriteHttpUrl(original.url)
        val urlChanged = rewrittenUrl != original.url

        val referer = original.header("Referer")
        val rewrittenReferer = referer?.let { DomainRewriter.rewriteUrl(it) }
        val refererChanged = rewrittenReferer != null && rewrittenReferer != referer

        val origin = original.header("Origin")
        val rewrittenOrigin = origin?.let { DomainRewriter.rewriteUrl(it) }
        val originChanged = rewrittenOrigin != null && rewrittenOrigin != origin

        if (!urlChanged && !refererChanged && !originChanged) {
            return chain.proceed(original)
        }

        val builder = original.newBuilder()
        if (urlChanged) {
            builder.url(rewrittenUrl)
            if (original.header("Host") != null) {
                builder.removeHeader("Host")
            }
        }
        if (refererChanged && rewrittenReferer != null) {
            builder.header("Referer", rewrittenReferer)
        }
        if (originChanged && rewrittenOrigin != null) {
            builder.header("Origin", rewrittenOrigin)
        }
        return chain.proceed(builder.build())
    }
}
