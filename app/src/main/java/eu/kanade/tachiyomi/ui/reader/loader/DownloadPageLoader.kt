package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import mihon.core.archive.archiveReader
import tachiyomi.domain.manga.model.Manga

/**
 * Loader used to load a chapter from the downloaded chapters.
 */
internal class DownloadPageLoader(
    private val context: Context,
    private val chapter: ReaderChapter,
    private val manga: Manga,
    private val source: Source,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
) : PageLoader() {

    private var archivePageLoader: ArchivePageLoader? = null

    override var isLocal: Boolean = true

    override suspend fun getPages(): List<ReaderPage> {
        val dbChapter = chapter.chapter
        return when (
            val chapterDownload = downloadProvider.findChapterDownload(
                chapterName = dbChapter.name,
                chapterScanlator = dbChapter.scanlator,
                chapterUrl = dbChapter.url,
                mangaTitle = manga.title,
                source = source,
                author = manga.author,
                artist = manga.artist,
            )
        ) {
            is DownloadProvider.ChapterDownload.MergedArchive -> {
                getPagesFromArchive(chapterDownload.archiveFile, "${chapterDownload.chapterEntryDir}/")
            }
            is DownloadProvider.ChapterDownload.LegacyFile -> {
                getPagesFromArchive(chapterDownload.file)
            }
            is DownloadProvider.ChapterDownload.LegacyDir, null -> {
                getPagesFromDirectory()
            }
        }
    }

    override fun recycle() {
        super.recycle()
        archivePageLoader?.recycle()
    }

    private suspend fun getPagesFromArchive(file: UniFile, entryDirPrefix: String? = null): List<ReaderPage> {
        val loader = ArchivePageLoader(file.archiveReader(context), entryDirPrefix).also { archivePageLoader = it }
        return loader.getPages()
    }

    private suspend fun getPagesFromDirectory(): List<ReaderPage> {
        val pages = downloadManager.buildPageList(source, manga, chapter.chapter)
        return pages.map { page ->
            ReaderPage(page.index, page.url, page.imageUrl) {
                context.contentResolver.openInputStream(page.uri ?: Uri.EMPTY)!!
            }.apply {
                status = Page.State.Ready
            }
        }
    }

    override suspend fun loadPage(page: ReaderPage) {
        archivePageLoader?.loadPage(page)
    }
}
