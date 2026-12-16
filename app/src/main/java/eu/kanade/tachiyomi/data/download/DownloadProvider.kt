package eu.kanade.tachiyomi.data.download

import android.content.ContentResolver
import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.displayName
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.lang.Hash.md5
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.archiveReader
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * This class is used to provide the directories and merged archives where downloads should be saved.
 * Normal sources save to: /<root downloads dir>/<source name>/<manga title>.cbz
 * Author-grouped sources (nhentai, hitomi.la) save to:
 * /<root downloads dir>/<source name>/<author name>/<manga title>.cbz
 *
 * @param context the application context.
 */
@Inject
@SingleIn(AppScope::class)
class DownloadProvider(
    private val context: Context,
    private val storageManager: StorageManager,
    private val libraryPreferences: LibraryPreferences,
) {

    private val downloadsDir: UniFile?
        get() = storageManager.getDownloadsDirectory()

    private val archiveLocks = ConcurrentHashMap<String, Mutex>()

    private fun archiveMutex(parentDir: UniFile, mangaFileName: String): Mutex {
        val key = "${parentDir.uri}/$mangaFileName"
        return archiveLocks.computeIfAbsent(key) { Mutex() }
    }

    /**
     * Returns true when downloads for [source] should be grouped under an author folder.
     */
    fun isAuthorGroupedSource(source: Source): Boolean {
        val name = source.name.lowercase()
        if ("nhentai" in name || "hitomi" in name) return true
        val baseUrl = (source as? HttpSource)?.baseUrl?.lowercase().orEmpty()
        return "nhentai" in baseUrl || "hitomi" in baseUrl
    }

    /**
     * Returns the sanitized artist folder name for Hitomi/NHentai downloads,
     * falling back to [UNKNOWN_AUTHOR_DIR_NAME] when no artist is present.
     */
    fun getAuthorDirName(
        @Suppress("UNUSED_PARAMETER") author: String?,
        artist: String?,
    ): String {
        val raw = artist?.trim('.', ' ')?.takeIf { it.isNotEmpty() }
            ?: UNKNOWN_AUTHOR_DIR_NAME
        return DiskUtil.buildValidFilename(
            raw,
            disallowNonAscii = libraryPreferences.disallowNonAsciiFilenames.get(),
        )
    }

    /**
     * Returns the merged archive file name (`<MangaTitle>.cbz`) for a manga.
     */
    fun getMangaArchiveFileName(mangaTitle: String): String {
        return "${getMangaDirName(mangaTitle)}.cbz"
    }

    /**
     * Returns or creates the parent directory where `<MangaTitle>.cbz` should live.
     */
    internal suspend fun getMangaArchiveParentDir(manga: Manga, source: Source): Result<UniFile> =
        withContext(Dispatchers.IO) { createMangaArchiveParentDir(manga, source) }

    private fun createMangaArchiveParentDir(manga: Manga, source: Source): Result<UniFile> {
        val sourceDir = createSourceDir(source).getOrElse { return Result.failure(it) }
        if (!isAuthorGroupedSource(source)) {
            return Result.success(sourceDir)
        }

        val authorDirName = getAuthorDirName(manga.author, manga.artist)
        val authorDir = sourceDir.createDirectory(authorDirName)
        if (authorDir == null) {
            val displayablePath = sourceDir.displayablePath + "/$authorDirName"
            logcat(LogPriority.ERROR) { "Failed to create author download directory: $displayablePath" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_directory, displayablePath)),
            )
        }
        return Result.success(authorDir)
    }

    private fun createSourceDir(source: Source): Result<UniFile> {
        val downloadsDir = downloadsDir
        if (downloadsDir == null) {
            logcat(LogPriority.ERROR) { "Failed to create download directory" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_download_directory)),
            )
        }

        val sourceDirName = getSourceDirName(source)
        val sourceDir = downloadsDir.createDirectory(sourceDirName)
        if (sourceDir == null) {
            val displayablePath = downloadsDir.displayablePath + "/$sourceDirName"
            logcat(LogPriority.ERROR) { "Failed to create source download directory: $displayablePath" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_directory, displayablePath)),
            )
        }
        return Result.success(sourceDir)
    }

    /**
     * Returns the download directory for a manga. For internal use only.
     *
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the manga.
     */
    internal suspend fun getMangaDir(mangaTitle: String, source: Source): Result<UniFile> =
        withContext(Dispatchers.IO) { createMangaDir(mangaTitle, source) }

    private fun createMangaDir(mangaTitle: String, source: Source): Result<UniFile> {
        val downloadsDir = downloadsDir
        if (downloadsDir == null) {
            logcat(LogPriority.ERROR) { "Failed to create download directory" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_download_directory)),
            )
        }

        val sourceDirName = getSourceDirName(source)
        val sourceDir = downloadsDir.createDirectory(sourceDirName)
        if (sourceDir == null) {
            val displayablePath = downloadsDir.displayablePath + "/$sourceDirName"
            logcat(LogPriority.ERROR) { "Failed to create source download directory: $displayablePath" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_directory, displayablePath)),
            )
        }

        val mangaDirName = getMangaDirName(mangaTitle)
        val mangaDir = sourceDir.createDirectory(mangaDirName)
        if (mangaDir == null) {
            val displayablePath = sourceDir.displayablePath + "/$mangaDirName"
            logcat(LogPriority.ERROR) { "Failed to create manga download directory: $displayablePath" }
            return Result.failure(
                IOException(context.stringResource(MR.strings.storage_failed_to_create_directory, displayablePath)),
            )
        }

        return Result.success(mangaDir)
    }

    /**
     * Returns the download directory for a source if it exists.
     *
     * @param source the source to query.
     */
    suspend fun findSourceDir(source: Source): UniFile? = withContext(Dispatchers.IO) {
        downloadsDir?.findFile(getSourceDirName(source))
    }

    /**
     * Returns the download directory for a manga if it exists.
     *
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the manga.
     */
    suspend fun findMangaDir(mangaTitle: String, source: Source): UniFile? = withContext(Dispatchers.IO) {
        findSourceDir(source)?.findFile(getMangaDirName(mangaTitle))
    }

    /**
     * Returns the merged `.cbz` archive for a manga if it exists on disk.
     */
    suspend fun findMangaArchive(
        mangaTitle: String,
        source: Source,
        author: String? = null,
        artist: String? = null,
    ): UniFile? = withContext(Dispatchers.IO) {
        val sourceDir = findSourceDir(source) ?: return@withContext null
        val archiveName = getMangaArchiveFileName(mangaTitle)
        if (!isAuthorGroupedSource(source)) {
            return@withContext sourceDir.findFile(archiveName)?.takeIf { it.isFile }
        }

        val expectedAuthorDir = sourceDir.findFile(getAuthorDirName(author, artist))
        expectedAuthorDir?.findFile(archiveName)?.takeIf { it.isFile }?.let { return@withContext it }

        // Fallback across sibling author folders in case metadata was updated or omitted by the caller
        sourceDir.listFiles().orEmpty()
            .asSequence()
            .filter { it.isDirectory }
            .mapNotNull { it.findFile(archiveName)?.takeIf { file -> file.isFile } }
            .firstOrNull()
    }

    /**
     * Lists distinct chapter folder prefixes stored inside a merged manga archive.
     */
    fun listArchiveChapterDirs(archiveFile: UniFile): Set<String> {
        if (!archiveFile.isFile || archiveFile.length() <= 0L) return emptySet()
        return try {
            archiveFile.archiveReader(context).use { reader ->
                reader.useEntries { entries ->
                    entries
                        .filter { it.isFile && '/' in it.name }
                        .map { it.name.substringBefore('/') }
                        .filter { it.isNotBlank() }
                        .toSet()
                }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Failed to list chapters inside archive: ${archiveFile.name}" }
            emptySet()
        }
    }

    /**
     * Finds a downloaded chapter either inside a merged manga `.cbz` archive or in a legacy location.
     */
    suspend fun findChapterDownload(
        chapterName: String,
        chapterScanlator: String?,
        chapterUrl: String,
        mangaTitle: String,
        source: Source,
        author: String? = null,
        artist: String? = null,
    ): ChapterDownload? = withContext(Dispatchers.IO) {
        val archiveFile = findMangaArchive(mangaTitle, source, author, artist)
        if (archiveFile != null) {
            val archiveDirsByLower = listArchiveChapterDirs(archiveFile)
                .associateBy { it.lowercase() }
            val matchedDir = matchChapterDirName(
                chapterName = chapterName,
                chapterScanlator = chapterScanlator,
                chapterUrl = chapterUrl,
                archiveDirsByLower = archiveDirsByLower,
            )
            if (matchedDir != null) {
                return@withContext ChapterDownload.MergedArchive(archiveFile, matchedDir)
            }
        }

        val legacyDir = findChapterDir(chapterName, chapterScanlator, chapterUrl, mangaTitle, source)
        when {
            legacyDir == null -> null
            legacyDir.isFile -> ChapterDownload.LegacyFile(legacyDir)
            else -> ChapterDownload.LegacyDir(legacyDir)
        }
    }

    private fun matchChapterDirName(
        chapterName: String,
        chapterScanlator: String?,
        chapterUrl: String,
        archiveDirsByLower: Map<String, String>,
    ): String? {
        if (archiveDirsByLower.isEmpty()) return null
        return getValidChapterDirNames(chapterName, chapterScanlator, chapterUrl)
            .asSequence()
            .map { it.removeSuffix(".cbz").lowercase() }
            .distinct()
            .mapNotNull { archiveDirsByLower[it] }
            .firstOrNull()
    }

    /**
     * Merges a chapter's staged files into `<MangaTitle>.cbz` under `<chapterDirName>/`.
     */
    suspend fun mergeChapterIntoArchive(
        parentDir: UniFile,
        mangaTitle: String,
        chapterDirName: String,
        chapterTmpDir: UniFile,
    ): UniFile = withContext(Dispatchers.IO) {
        val mangaFileName = getMangaDirName(mangaTitle)
        val archiveName = "$mangaFileName.cbz"
        archiveMutex(parentDir, mangaFileName).withLock {
            val chapterFiles = chapterTmpDir.listFiles().orEmpty()
                .filter { it.isFile && !it.name.isNullOrBlank() }
                .sortedBy { it.name }

            rewriteArchive(parentDir, archiveName) { existingArchive, zos ->
                if (existingArchive != null) {
                    ZipInputStream(BufferedInputStream(existingArchive.openInputStream())).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (entry.isDirectory) continue
                            val entryTopDir = entry.name.substringBefore('/')
                            if ('/' in entry.name && entryTopDir.equals(chapterDirName, ignoreCase = true)) {
                                continue
                            }
                            zos.putNextEntry(ZipEntry(entry.name))
                            zis.copyTo(zos)
                            zos.closeEntry()
                        }
                    }
                }

                for (file in chapterFiles) {
                    val fileName = file.name ?: continue
                    zos.putNextEntry(ZipEntry("$chapterDirName/$fileName"))
                    file.openInputStream().use { input ->
                        input.copyTo(zos)
                    }
                    zos.closeEntry()
                }
            }
        }
    }

    /**
     * Removes [chapters] from a merged manga archive. Returns true if the archive no longer exists on disk.
     */
    suspend fun removeChaptersFromArchive(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): Boolean = withContext(Dispatchers.IO) {
        val archiveFile = findMangaArchive(manga.title, source, manga.author, manga.artist)
            ?: return@withContext true
        val parentDir = archiveFile.parentFile ?: return@withContext false
        val mangaFileName = getMangaDirName(manga.title)
        val archiveName = archiveFile.name ?: getMangaArchiveFileName(manga.title)

        archiveMutex(parentDir, mangaFileName).withLock {
            val currentArchive = parentDir.findFile(archiveName)?.takeIf { it.isFile }
                ?: return@withLock true
            val existingDirs = listArchiveChapterDirs(currentArchive)
            if (existingDirs.isEmpty()) {
                currentArchive.delete()
                return@withLock true
            }

            val existingByLower = existingDirs.associateBy { it.lowercase() }
            val matchedDirs = chapters.mapNotNullTo(HashSet()) { chapter ->
                matchChapterDirName(
                    chapterName = chapter.name,
                    chapterScanlator = chapter.scanlator,
                    chapterUrl = chapter.url,
                    archiveDirsByLower = existingByLower,
                )?.lowercase()
            }
            if (matchedDirs.isEmpty()) {
                return@withLock false
            }

            if (matchedDirs.size >= existingByLower.size) {
                currentArchive.delete()
                return@withLock true
            }

            var wroteAnyEntry = false
            rewriteArchive(parentDir, archiveName) { existingArchive, zos ->
                if (existingArchive != null) {
                    ZipInputStream(BufferedInputStream(existingArchive.openInputStream())).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (entry.isDirectory) continue
                            val entryTopDir = entry.name.substringBefore('/').lowercase()
                            if ('/' in entry.name && entryTopDir in matchedDirs) {
                                continue
                            }
                            zos.putNextEntry(ZipEntry(entry.name))
                            zis.copyTo(zos)
                            zos.closeEntry()
                            wroteAnyEntry = true
                        }
                    }
                }
            }

            if (!wroteAnyEntry) {
                parentDir.findFile(archiveName)?.delete()
                true
            } else {
                false
            }
        }
    }

    /**
     * Renames a chapter directory inside a merged manga archive when chapter metadata changes.
     */
    suspend fun renameChapterInArchive(
        manga: Manga,
        source: Source,
        oldChapter: Chapter,
        newChapterDirName: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val archiveFile = findMangaArchive(manga.title, source, manga.author, manga.artist)
            ?: return@withContext false
        val parentDir = archiveFile.parentFile ?: return@withContext false
        val mangaFileName = getMangaDirName(manga.title)
        val archiveName = archiveFile.name ?: getMangaArchiveFileName(manga.title)

        archiveMutex(parentDir, mangaFileName).withLock {
            val currentArchive = parentDir.findFile(archiveName)?.takeIf { it.isFile }
                ?: return@withLock false
            val existingByLower = listArchiveChapterDirs(currentArchive).associateBy { it.lowercase() }
            val matchedOldDir = matchChapterDirName(
                chapterName = oldChapter.name,
                chapterScanlator = oldChapter.scanlator,
                chapterUrl = oldChapter.url,
                archiveDirsByLower = existingByLower,
            ) ?: return@withLock false

            if (matchedOldDir == newChapterDirName) {
                return@withLock false
            }

            val oldPrefix = "$matchedOldDir/"
            rewriteArchive(parentDir, archiveName) { existingArchive, zos ->
                if (existingArchive != null) {
                    ZipInputStream(BufferedInputStream(existingArchive.openInputStream())).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (entry.isDirectory) continue
                            val targetName = if (entry.name.startsWith(oldPrefix, ignoreCase = true)) {
                                "$newChapterDirName/${entry.name.substring(oldPrefix.length)}"
                            } else {
                                entry.name
                            }
                            zos.putNextEntry(ZipEntry(targetName))
                            zis.copyTo(zos)
                            zos.closeEntry()
                        }
                    }
                }
            }
            true
        }
    }

    private inline fun rewriteArchive(
        parentDir: UniFile,
        archiveName: String,
        writeEntries: (existingArchive: UniFile?, zos: ZipOutputStream) -> Unit,
    ): UniFile {
        val tmpName = "$archiveName${Downloader.TMP_DIR_SUFFIX}"
        val bakName = "$archiveName.bak"
        parentDir.findFile(tmpName)?.delete()
        parentDir.findFile(bakName)?.delete()

        val existingArchive = parentDir.findFile(archiveName)?.takeIf { it.isFile }
        val tmpFile = parentDir.createFile(tmpName)
            ?: throw IOException("Failed to create temporary archive: $tmpName")

        try {
            ZipOutputStream(BufferedOutputStream(tmpFile.openOutputStream())).use { zos ->
                zos.setLevel(Deflater.NO_COMPRESSION)
                writeEntries(existingArchive, zos)
            }

            val backedUp = if (existingArchive != null) {
                if (existingArchive.renameTo(bakName)) {
                    true
                } else {
                    existingArchive.delete()
                    false
                }
            } else {
                false
            }

            if (!tmpFile.renameTo(archiveName)) {
                if (backedUp) {
                    parentDir.findFile(bakName)?.renameTo(archiveName)
                }
                tmpFile.delete()
                throw IOException("Failed to finalize archive: $archiveName")
            }

            if (backedUp) {
                parentDir.findFile(bakName)?.delete()
            }

            return parentDir.findFile(archiveName) ?: tmpFile
        } catch (e: Throwable) {
            tmpFile.delete()
            throw e
        }
    }

    fun deleteDirIfEmpty(dir: UniFile?): Boolean {
        if (dir == null || !dir.isDirectory) return false
        val children = dir.listFiles().orEmpty()
        if (children.any { it.name != DiskUtil.NOMEDIA_FILE }) {
            return false
        }
        children.forEach { it.delete() }
        return dir.delete()
    }

    /**
     * Returns the download directory for a chapter if it exists.
     *
     * @param chapterName the name of the chapter to query.
     * @param chapterScanlator scanlator of the chapter to query
     * @param chapterUrl url of the chapter to query
     * @param mangaTitle the title of the manga to query.
     * @param source the source of the chapter.
     */
    suspend fun findChapterDir(
        chapterName: String,
        chapterScanlator: String?,
        chapterUrl: String,
        mangaTitle: String,
        source: Source,
    ): UniFile? = withContext(Dispatchers.IO) {
        val mangaDir = findMangaDir(mangaTitle, source)
        getValidChapterDirNames(chapterName, chapterScanlator, chapterUrl).asSequence()
            .mapNotNull { mangaDir?.findFile(it) }
            .firstOrNull()
    }

    /**
     * Returns a list of downloaded directories for the chapters that exist.
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    suspend fun findChapterDirs(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): Pair<UniFile?, List<UniFile>> = withContext(Dispatchers.IO) {
        val mangaDir = findMangaDir(manga.title, source) ?: return@withContext null to emptyList()
        mangaDir to findChapterDirs(chapters, mangaDir).values.toList()
    }

    /**
     * Returns the ids of the chapters whose download exists on disk (in merged archive or legacy folders).
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapters.
     * @param source the source of the chapters.
     */
    suspend fun findDownloadedChapterIds(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): Set<Long> = withContext(Dispatchers.IO) {
        val result = HashSet<Long>()
        val archiveFile = findMangaArchive(manga.title, source, manga.author, manga.artist)
        if (archiveFile != null) {
            val archiveDirsByLower = listArchiveChapterDirs(archiveFile)
                .associateBy { it.lowercase() }
            chapters.forEach { chapter ->
                if (
                    matchChapterDirName(
                        chapterName = chapter.name,
                        chapterScanlator = chapter.scanlator,
                        chapterUrl = chapter.url,
                        archiveDirsByLower = archiveDirsByLower,
                    ) != null
                ) {
                    result += chapter.id
                }
            }
        }

        val mangaDir = findMangaDir(manga.title, source)
        if (mangaDir != null) {
            result += findChapterDirs(chapters, mangaDir).keys
        }

        result
    }

    sealed interface ChapterDownload {
        data class MergedArchive(val archiveFile: UniFile, val chapterEntryDir: String) : ChapterDownload
        data class LegacyFile(val file: UniFile) : ChapterDownload
        data class LegacyDir(val dir: UniFile) : ChapterDownload
    }

    /**
     * Returns the download directory of each chapter that has one, keyed by chapter id.
     *
     * A chapter is looked for under every name it may have been downloaded with, with the chapters looked up in
     * parallel. On a storage access framework directory each lookup is a content resolver query, so from
     * [LIST_CHAPTER_DIRS_MIN_CHAPTERS] chapters on the directory is listed once instead and the names are matched
     * against the listing, ignoring case as the lookups do. Plain file directories are always looked up by name, as
     * their listing can leave out files another app created.
     *
     * @param chapters the chapters to query.
     * @param mangaDir the download directory of the chapters' manga.
     */
    private suspend fun findChapterDirs(chapters: List<Chapter>, mangaDir: UniFile): Map<Long, UniFile> {
        val isDocumentTree = mangaDir.uri.scheme == ContentResolver.SCHEME_CONTENT
        if (isDocumentTree && chapters.size >= LIST_CHAPTER_DIRS_MIN_CHAPTERS) {
            val chapterDirs = mangaDir.listFiles().orEmpty()
                .filter { it.name != null }
                .associateByTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) { it.name!! }
            return chapters
                .mapNotNull { chapter -> chapter.findDir { chapterDirs[it] }?.let { chapter.id to it } }
                .toMap()
        }
        return coroutineScope {
            chapters
                .map { chapter ->
                    async(chapterDirLookupDispatcher) { chapter.findDir(mangaDir::findFile)?.let { chapter.id to it } }
                }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }
    }

    private fun Chapter.findDir(find: (String) -> UniFile?): UniFile? {
        return getValidChapterDirNames(name, scanlator, url).firstNotNullOfOrNull(find)
    }

    /**
     * Returns the download directory name for a source.
     *
     * @param source the source to query.
     */
    fun getSourceDirName(source: Source): String {
        return DiskUtil.buildValidFilename(
            source.displayName,
            disallowNonAscii = libraryPreferences.disallowNonAsciiFilenames.get(),
        )
    }

    /**
     * Returns the download directory name for a manga.
     *
     * @param mangaTitle the title of the manga to query.
     */
    fun getMangaDirName(mangaTitle: String): String {
        return DiskUtil.buildValidFilename(
            mangaTitle,
            disallowNonAscii = libraryPreferences.disallowNonAsciiFilenames.get(),
        )
    }

    /**
     * Returns the chapter directory name for a chapter.
     *
     * @param chapterName the name of the chapter to query.
     * @param chapterScanlator scanlator of the chapter to query.
     * @param chapterUrl url of the chapter to query.
     */
    fun getChapterDirName(
        chapterName: String,
        chapterScanlator: String?,
        chapterUrl: String,
        disallowNonAsciiFilenames: Boolean = libraryPreferences.disallowNonAsciiFilenames.get(),
        enableChapterNameHash: Boolean = libraryPreferences.enableChapterNameHash.get(),
    ): String {
        return ChapterDirNameParts(chapterName, chapterScanlator, chapterUrl)
            .dirName(disallowNonAsciiFilenames, enableChapterNameHash)
    }

    /**
     * Returns list of names that might have been previously used as
     * the directory name for a chapter.
     * Add to this list if naming pattern ever changes.
     */
    private fun getLegacyChapterDirNames(parts: ChapterDirNameParts): Set<String> {
        val chapterNameV1 = DiskUtil.buildValidFilename(
            when {
                !parts.chapterScanlator.isNullOrBlank() -> "${parts.chapterScanlator}_${parts.chapterName}"
                else -> parts.chapterName
            },
        )

        // Generate all possible legacy directory name variations by combining
        // different states of non-ASCII filenames and chapter name hash settings.
        // This ensures that chapters downloaded under any past configuration
        // combination can still be successfully found.
        val booleanPairPermutation = listOf(false to false, false to true, true to false, true to true)
        val othersChapterDirNames = booleanPairPermutation
            .map { (disallowNonAsciiFilenames, enableChapterNameHash) ->
                parts.dirName(disallowNonAsciiFilenames, enableChapterNameHash)
            }
        val splitChapterDirNames = booleanPairPermutation
            .map { (disallowNonAsciiFilenames, enableChapterNameHash) ->
                parts.splitDirName(disallowNonAsciiFilenames, enableChapterNameHash, sanitizeScanlator = true)
            }

        // Scanlators weren't sanitized for a while. One with a "/" nested its folder, so it was never found anyway.
        val scanlator = parts.chapterScanlator
        val unsanitizedScanlatorChapterDirNames = if (scanlator != null && '/' !in scanlator) {
            booleanPairPermutation.map { (disallowNonAsciiFilenames, enableChapterNameHash) ->
                parts.splitDirName(disallowNonAsciiFilenames, enableChapterNameHash, sanitizeScanlator = false)
            }
        } else {
            emptyList()
        }

        return buildSet {
            // Chapter name without hash (unable to handle duplicate
            // chapter names)
            add(chapterNameV1)
            addAll(othersChapterDirNames)
            addAll(splitChapterDirNames)
            addAll(unsanitizedScanlatorChapterDirNames)
        }
    }

    fun isChapterDirNameChanged(oldChapter: Chapter, newChapter: Chapter): Boolean {
        return getChapterDirName(oldChapter.name, oldChapter.scanlator, oldChapter.url) !=
            getChapterDirName(newChapter.name, newChapter.scanlator, newChapter.url)
    }

    /**
     * Returns valid downloaded chapter directory names.
     *
     * @param chapter the domain chapter object.
     */
    fun getValidChapterDirNames(chapterName: String, chapterScanlator: String?, chapterUrl: String): List<String> {
        val parts = ChapterDirNameParts(chapterName, chapterScanlator, chapterUrl)
        val chapterDirName = parts.dirName(
            disallowNonAscii = libraryPreferences.disallowNonAsciiFilenames.get(),
            enableHash = libraryPreferences.enableChapterNameHash.get(),
        )
        val legacyChapterDirNames = getLegacyChapterDirNames(parts)

        return buildList {
            // Folder of images
            add(chapterDirName)
            // Archived chapters
            add("$chapterDirName.cbz")

            // any legacy names
            legacyChapterDirNames.forEach {
                add(it)
                add("$it.cbz")
            }
        }
    }
}

private const val UNKNOWN_AUTHOR_DIR_NAME = "NA"

private const val LIST_CHAPTER_DIRS_MIN_CHAPTERS = 50

private const val CHAPTER_DIR_LOOKUP_PARALLELISM = 8

private val chapterDirLookupDispatcher = Dispatchers.IO.limitedParallelism(CHAPTER_DIR_LOOKUP_PARALLELISM)

/**
 * The parts of a chapter's directory name, each computed once however many name variations are built from them.
 */
private class ChapterDirNameParts(chapterName: String, chapterScanlator: String?, private val chapterUrl: String) {

    /** The chapter name, or a placeholder when it's blank. */
    val chapterName = chapterName.ifBlank { "Chapter" }

    /** Chapters without a scanlator store it as empty, while downloaded folders were named from a missing one. */
    val chapterScanlator = chapterScanlator?.ifBlank { null }

    private val hashSuffix by lazy(LazyThreadSafetyMode.NONE) { "_${md5(chapterUrl).take(6)}" }

    private val sanitizedScanlator by lazy(LazyThreadSafetyMode.NONE) {
        chapterScanlator?.let { DiskUtil.buildValidFilename(it) }
    }

    private val validDirNames = arrayOfNulls<String>(2)

    private val validChapterNames = arrayOfNulls<String>(2)

    fun dirName(disallowNonAscii: Boolean, enableHash: Boolean): String {
        val index = if (disallowNonAscii) 1 else 0
        val dirName = validDirNames[index]
            // The scanlator and the name are made valid together, as every version before 0.21.0 did
            ?: DiskUtil.buildValidFilename(
                if (chapterScanlator.isNullOrBlank()) chapterName else "${chapterScanlator}_$chapterName",
                // Subtract 7 bytes for hash and underscore, 4 bytes for .cbz
                DiskUtil.MAX_FILE_NAME_BYTES - 11,
                disallowNonAscii,
            )
                .also { validDirNames[index] = it }
        return if (enableHash) dirName + hashSuffix else dirName
    }

    /**
     * The name 0.21.0 and 0.21.1 gave a chapter, which made only the chapter name valid and so differs for names
     * starting with a space or dot, long names, and non-ASCII scanlators.
     */
    fun splitDirName(disallowNonAscii: Boolean, enableHash: Boolean, sanitizeScanlator: Boolean): String {
        return buildString {
            if (!chapterScanlator.isNullOrBlank()) {
                // A "/" in the scanlator would otherwise nest the chapter in a folder of its own
                append(if (sanitizeScanlator) sanitizedScanlator else chapterScanlator)
                append("_")
            }
            append(validChapterName(disallowNonAscii))
            if (enableHash) append(hashSuffix)
        }
    }

    private fun validChapterName(disallowNonAscii: Boolean): String {
        val index = if (disallowNonAscii) 1 else 0
        return validChapterNames[index]
            // Subtract 7 bytes for hash and underscore, 4 bytes for .cbz
            ?: DiskUtil.buildValidFilename(chapterName, DiskUtil.MAX_FILE_NAME_BYTES - 11, disallowNonAscii)
                .also { validChapterNames[index] = it }
    }
}
