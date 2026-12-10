package eu.kanade.tachiyomi.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object DomainRewriter {

    private val HOST_OVERRIDES = mapOf(
        "hentaivnx.com" to "hentaivnx1.com",
        "www.hentaivnx.com" to "hentaivnx1.com",
    )

    fun rewriteHost(host: String): String? {
        return HOST_OVERRIDES[host.lowercase()]
    }

    fun rewriteHttpUrl(url: HttpUrl): HttpUrl {
        val targetHost = rewriteHost(url.host) ?: return url
        return url.newBuilder()
            .host(targetHost)
            .build()
    }

    fun rewriteUrl(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val rewritten = rewriteHttpUrl(parsed)
        if (rewritten == parsed) return url
        val result = rewritten.toString()
        val hasNoTrailingSlash = !url.endsWith("/") &&
            parsed.encodedPath == "/" &&
            parsed.encodedQuery == null &&
            parsed.encodedFragment == null
        return if (hasNoTrailingSlash && result.endsWith("/")) {
            result.dropLast(1)
        } else {
            result
        }
    }

    fun rewriteHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return headers
        var changed = false
        val updated = LinkedHashMap<String, String>(headers.size)
        for ((key, value) in headers) {
            val newValue = if (key.equals("Referer", ignoreCase = true) || key.equals("Origin", ignoreCase = true)) {
                rewriteUrl(value).also { if (it != value) changed = true }
            } else {
                value
            }
            updated[key] = newValue
        }
        return if (changed) updated else headers
    }
}
