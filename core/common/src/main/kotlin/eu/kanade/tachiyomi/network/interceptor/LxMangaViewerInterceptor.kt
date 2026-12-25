package eu.kanade.tachiyomi.network.interceptor

import eu.kanade.tachiyomi.network.LxMangaViewerCompat
import eu.kanade.tachiyomi.network.LxMangaViewerCompat.ViewerParams
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

class LxMangaViewerInterceptor(
    private val shouldShim: () -> Boolean = { true },
) : Interceptor {

    private val lock = Any()
    private val byKid = lruMap()
    private val byUrl = lruMap()

    @Volatile
    private var latestParams: ViewerParams? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!LxMangaViewerCompat.isLxMangaHost(request.url.host) || !shouldShim()) {
            return chain.proceed(request)
        }

        val url = request.url
        val isChapterPage = request.method == "GET" &&
            url.pathSegments.size >= 3 &&
            url.pathSegments[0] == "truyen"
        val isGetToken = url.encodedPath == "/get_token"
        val isLivewire = request.method == "POST" &&
            url.encodedPath == "/livewire/message/chapter-viewer-images"

        if (!isChapterPage && !isGetToken && !isLivewire) {
            return chain.proceed(request)
        }

        val livewireKid = if (isLivewire) peekManifestKid(request) else null
        val response = chain.proceed(request)
        if (!response.isSuccessful || !response.header("Content-Encoding").isNullOrEmpty()) {
            return response
        }

        val originalBody = response.body
        val mediaType = originalBody.contentType()
        val bodyText = originalBody.string()

        val rewrittenText = try {
            when {
                isChapterPage -> handleChapterPage(request, bodyText)
                isGetToken -> handleGetToken(request, bodyText)
                else -> handleLivewire(request, livewireKid, bodyText)
            }
        } catch (_: Exception) {
            bodyText
        }

        return response.newBuilder()
            .body(rewrittenText.toResponseBody(mediaType))
            .removeHeader("Content-Length")
            .removeHeader("Transfer-Encoding")
            .build()
    }

    private fun handleChapterPage(request: Request, bodyText: String): String {
        val result = LxMangaViewerCompat.rewriteChapterHtml(bodyText) ?: return bodyText
        val chapterKey = LxMangaViewerCompat.normalizeChapterUrl(request.url.toString())
        synchronized(lock) {
            latestParams = result.params
            chapterKey?.let { byUrl[it] = result.params }
            result.params.mfKid?.let { byKid[it] = result.params }
            result.extraKids.forEach { byKid[it] = result.params }
        }
        return result.html
    }

    private fun handleGetToken(request: Request, bodyText: String): String {
        val kid = request.url.queryParameter("kid")
        val refererKey = LxMangaViewerCompat.normalizeChapterUrl(request.header("Referer"))
        val params = lookupParams(kid, refererKey) ?: return bodyText
        return LxMangaViewerCompat.rewriteTokenResponse(bodyText, params)
    }

    private fun handleLivewire(request: Request, manifestKid: String?, bodyText: String): String {
        val refererKey = LxMangaViewerCompat.normalizeChapterUrl(request.header("Referer"))
        val params = lookupParams(manifestKid, refererKey) ?: return bodyText
        return LxMangaViewerCompat.rewriteLivewireResponse(bodyText, params)
    }

    private fun lookupParams(kid: String?, refererKey: String?): ViewerParams? {
        synchronized(lock) {
            if (!kid.isNullOrEmpty()) {
                byKid[kid]?.let { return it }
            }
            if (!refererKey.isNullOrEmpty()) {
                byUrl[refererKey]?.let { return it }
            }
            return latestParams
        }
    }

    private fun peekManifestKid(request: Request): String? {
        val body = request.body ?: return null
        if (body.isDuplex() || body.isOneShot()) return null
        return try {
            val buffer = Buffer()
            body.writeTo(buffer)
            REQUEST_MANIFEST_KID_REGEX.find(buffer.readUtf8())?.groupValues?.get(1)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 48
        private val REQUEST_MANIFEST_KID_REGEX = Regex(""""manifestKid"\s*:\s*"([^"]+)"""")

        private fun lruMap(): LinkedHashMap<String, ViewerParams> {
            return object : LinkedHashMap<String, ViewerParams>(MAX_CACHE_ENTRIES, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ViewerParams>?): Boolean {
                    return size > MAX_CACHE_ENTRIES
                }
            }
        }
    }
}
