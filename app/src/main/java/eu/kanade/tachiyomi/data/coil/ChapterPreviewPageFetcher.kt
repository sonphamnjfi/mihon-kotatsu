package eu.kanade.tachiyomi.data.coil

import androidx.compose.runtime.Immutable
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import mihon.data.cache.ChapterCache
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import tachiyomi.domain.source.service.SourceManager
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class ChapterPreviewPage(
    val sourceId: Long,
    val chapterId: Long,
    val pageIndex: Int,
    val pageUrl: String,
    val imageUrl: String?,
)

class ChapterPreviewPageKeyer : Keyer<ChapterPreviewPage> {
    override fun key(data: ChapterPreviewPage, options: Options): String {
        return "chapter_preview:${data.sourceId}:${data.chapterId}:${data.pageIndex}:${data.imageUrl ?: data.pageUrl}"
    }
}

class ChapterPreviewPageFetcher(
    private val data: ChapterPreviewPage,
    private val options: Options,
    private val sourceManager: SourceManager,
    private val chapterCache: ChapterCache,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val pageKey = "${data.sourceId}:${data.chapterId}:${data.pageIndex}:${data.pageUrl}"
        return concurrentRequests.apply(pageKey) {
            fetchPageImage(pageKey)
        }
    }

    private suspend fun fetchPageImage(pageKey: String): FetchResult {
        val source = sourceManager.get(data.sourceId) as? HttpSource
            ?: error("Source ${data.sourceId} not available")

        val resolvedUrl = data.imageUrl?.takeIf { it.isNotBlank() }
            ?: resolvedImageUrls[pageKey]
            ?: run {
                val page = Page(index = data.pageIndex, url = data.pageUrl, imageUrl = data.imageUrl)
                source.getImageUrl(page).also { url ->
                    if (url.isNotBlank()) {
                        resolvedImageUrls[pageKey] = url
                    }
                }
            }

        if (options.diskCachePolicy.readEnabled) {
            val cachedFile = chapterCache.getImageFile(resolvedUrl)
            if (cachedFile != null && cachedFile.exists()) {
                return SourceFetchResult(
                    source = ImageSource(
                        file = cachedFile.toOkioPath(),
                        fileSystem = FileSystem.SYSTEM,
                        diskCacheKey = resolvedUrl,
                    ),
                    mimeType = null,
                    dataSource = DataSource.DISK,
                )
            }
        }

        val page = Page(index = data.pageIndex, url = data.pageUrl, imageUrl = resolvedUrl)
        val response = source.getImage(page)
        val cachedFile = chapterCache.putImage(resolvedUrl, response, live = null)
        return SourceFetchResult(
            source = ImageSource(
                file = cachedFile.toOkioPath(),
                fileSystem = FileSystem.SYSTEM,
                diskCacheKey = resolvedUrl,
            ),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val sourceManager: SourceManager,
        private val chapterCache: ChapterCache,
    ) : Fetcher.Factory<ChapterPreviewPage> {
        override fun create(data: ChapterPreviewPage, options: Options, imageLoader: ImageLoader): Fetcher {
            return ChapterPreviewPageFetcher(
                data = data,
                options = options,
                sourceManager = sourceManager,
                chapterCache = chapterCache,
            )
        }
    }

    companion object {
        private val concurrentRequests = DeDupeConcurrentRequests<FetchResult>()
        private val resolvedImageUrls = ConcurrentHashMap<String, String>()
    }
}
