package eu.kanade.tachiyomi.extension.util

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.source.service.SourcePreferences
import logcat.LogPriority
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.util.system.logcat
import java.io.File

/**
 * Seeds the offline bundled extensions and their trusted extension stores on first launch.
 *
 * Gated by [SourcePreferences.bundledExtensionsSeeded] so extensions remain fully uninstallable
 * and are not re-installed if the user later removes them.
 */
@Inject
@SingleIn(AppScope::class)
class BundledExtensionsBootstrapper(
    private val context: Context,
    private val preferences: SourcePreferences,
    private val extensionStoreRepository: ExtensionStoreRepository,
) {

    suspend fun bootstrapIfNeeded() = bootstrapIfNeeded(::inspectArchive)

    internal suspend fun bootstrapIfNeeded(inspectArchive: (File) -> ArchiveMetadata?) {
        val wasSeededBefore = preferences.bundledExtensionsSeeded.get()
        var previouslySeeded = preferences.seededBundledExtensionFiles.get()
        if (previouslySeeded.isEmpty() && wasSeededBefore) {
            previouslySeeded = LEGACY_V1_BUNDLED_FILES
            preferences.seededBundledExtensionFiles.set(previouslySeeded)
        }

        val assetFiles = try {
            context.assets.list(BUNDLED_ASSET_DIR)
                .orEmpty()
                .filter { it.endsWith(EXT_SUFFIX) }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to list bundled extension assets" }
            return
        }

        if (!wasSeededBefore) {
            seedDefaultStores()
            ensureBundledLanguagesEnabled()
        }

        val extsDir = File(context.filesDir, "exts").apply { mkdirs() }
        val newFiles = assetFiles.filter { it !in previouslySeeded }
        val existingInstalledFiles = assetFiles.filter {
            it in previouslySeeded && File(extsDir, it).exists()
        }

        if (newFiles.isEmpty() && existingInstalledFiles.isEmpty()) {
            if (!wasSeededBefore) {
                preferences.bundledExtensionsSeeded.set(true)
            }
            return
        }

        val copyResult = copyBundledExtensions(extsDir, newFiles, inspectArchive)
        if (existingInstalledFiles.isNotEmpty()) {
            upgradeInstalledExtensions(extsDir, existingInstalledFiles, inspectArchive)
        }
        if (copyResult.seededFiles.isNotEmpty()) {
            preferences.seededBundledExtensionFiles.getAndSet { it + copyResult.seededFiles }
        }
        if (copyResult.allCopied && !wasSeededBefore) {
            preferences.bundledExtensionsSeeded.set(true)
        }
    }

    private suspend fun seedDefaultStores() {
        val existingUrls = try {
            extensionStoreRepository.getAll().mapTo(HashSet()) { it.indexUrl }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read existing extension stores" }
            emptySet()
        }

        DEFAULT_STORES.forEach { store ->
            if (store.indexUrl !in existingUrls) {
                try {
                    extensionStoreRepository.upsert(store)
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Failed to seed extension store ${store.name}" }
                }
            }
        }
    }

    private fun ensureBundledLanguagesEnabled() {
        if (preferences.enabledLanguages.isSet()) {
            preferences.enabledLanguages.getAndSet { it + BUNDLED_LANGUAGES }
        }
    }

    private fun copyBundledExtensions(
        extsDir: File,
        assetFiles: List<String>,
        inspectArchive: (File) -> ArchiveMetadata?,
    ): CopyResult {
        if (assetFiles.isEmpty()) {
            return CopyResult(allCopied = true, seededFiles = emptySet())
        }

        var allCopied = true
        val seededFiles = mutableSetOf<String>()

        assetFiles.forEach { fileName ->
            val target = File(extsDir, fileName)
            if (target.exists()) {
                tryUpgradeSingleExtension(extsDir, fileName, target, inspectArchive)
                if (target.canWrite()) {
                    target.setReadOnly()
                }
                seededFiles.add(fileName)
                return@forEach
            }

            val staged = File(extsDir, "$fileName.part")
            try {
                unpackAssetToFile(fileName, staged)
                staged.setReadOnly()
                if (!staged.renameTo(target)) {
                    throw IllegalStateException("Unable to move ${staged.name} to ${target.name}")
                }
                seededFiles.add(fileName)
            } catch (e: Exception) {
                allCopied = false
                logcat(LogPriority.ERROR, e) { "Failed to unpack bundled extension $fileName" }
            } finally {
                if (staged.exists()) {
                    staged.delete()
                }
            }
        }

        return CopyResult(allCopied = allCopied, seededFiles = seededFiles)
    }

    private fun upgradeInstalledExtensions(
        extsDir: File,
        assetFiles: List<String>,
        inspectArchive: (File) -> ArchiveMetadata?,
    ) {
        assetFiles.forEach { fileName ->
            val target = File(extsDir, fileName)
            if (!target.exists()) return@forEach
            tryUpgradeSingleExtension(extsDir, fileName, target, inspectArchive)
            if (target.canWrite()) {
                target.setReadOnly()
            }
        }
    }

    private fun tryUpgradeSingleExtension(
        extsDir: File,
        fileName: String,
        target: File,
        inspectArchive: (File) -> ArchiveMetadata?,
    ) {
        val staged = File(extsDir, "$fileName.part")
        try {
            unpackAssetToFile(fileName, staged)
            val installed = inspectArchive(target)
            val bundled = inspectArchive(staged)
            if (shouldUpgrade(installed, bundled)) {
                staged.setReadOnly()
                replaceTargetAtomically(staged, target)
                logcat(LogPriority.INFO) {
                    "Upgraded bundled extension $fileName from v${installed?.versionCode} to v${bundled?.versionCode}"
                }
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to check or upgrade bundled extension $fileName" }
        } finally {
            if (staged.exists()) {
                staged.delete()
            }
        }
    }

    private fun shouldUpgrade(installed: ArchiveMetadata?, bundled: ArchiveMetadata?): Boolean {
        if (installed == null || bundled == null) return false
        if (bundled.versionCode <= installed.versionCode) return false
        if (installed.signatures.isEmpty() || bundled.signatures.isEmpty()) return false
        return bundled.signatures.containsAll(installed.signatures)
    }

    private fun unpackAssetToFile(fileName: String, staged: File) {
        if (staged.exists()) {
            staged.delete()
        }
        context.assets.open("$BUNDLED_ASSET_DIR/$fileName").use { input ->
            staged.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun replaceTargetAtomically(staged: File, target: File) {
        if (staged.renameTo(target)) return

        val backup = File(target.parentFile, "${target.name}.bak")
        if (backup.exists()) {
            backup.setWritable(true)
            backup.delete()
        }
        target.setWritable(true)
        if (!target.renameTo(backup)) {
            target.setReadOnly()
            throw IllegalStateException("Unable to back up ${target.name} for upgrade")
        }
        if (!staged.renameTo(target)) {
            backup.renameTo(target)
            if (target.canWrite()) {
                target.setReadOnly()
            }
            throw IllegalStateException("Unable to replace ${target.name} with ${staged.name}")
        }
        if (backup.exists()) {
            backup.setWritable(true)
            backup.delete()
        }
    }

    private fun inspectArchive(file: File): ArchiveMetadata? {
        return try {
            val pkgInfo = ExtensionLoader.getArchivePackageInfo(context, file) ?: return null
            val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
            val signatures = ExtensionLoader.getSignatures(pkgInfo).orEmpty()
            ArchiveMetadata(versionCode = versionCode, signatures = signatures)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to inspect extension archive ${file.name}" }
            null
        }
    }

    internal data class ArchiveMetadata(
        val versionCode: Long,
        val signatures: List<String>,
    )

    private data class CopyResult(
        val allCopied: Boolean,
        val seededFiles: Set<String>,
    )

    companion object {
        private const val BUNDLED_ASSET_DIR = "bundled_extensions"
        private const val EXT_SUFFIX = ".ext"

        private val BUNDLED_LANGUAGES = setOf("all", "en", "vi", "pt-BR")

        internal val LEGACY_V1_BUNDLED_FILES = setOf(
            "eu.kanade.tachiyomi.extension.vi.damconuong.ext",
            "eu.kanade.tachiyomi.extension.vi.lxhentai.ext",
            "eu.kanade.tachiyomi.extension.vi.hentaicube.ext",
            "eu.kanade.tachiyomi.extension.vi.hentaivnreal.ext",
            "eu.kanade.tachiyomi.extension.vi.nhattruyen.ext",
            "eu.kanade.tachiyomi.extension.en.omegascans.ext",
            "eu.kanade.tachiyomi.extension.vi.mehentai.ext",
            "eu.kanade.tachiyomi.extension.vi.sayhentai.ext",
            "eu.kanade.tachiyomi.extension.vi.vihentai.ext",
            "eu.kanade.tachiyomi.extension.all.misskon.ext",
            "eu.kanade.tachiyomi.extension.all.fourkhd.ext",
            "eu.kanade.tachiyomi.extension.en.hentai4free.ext",
            "eu.kanade.tachiyomi.extension.pt.mundohentai.ext",
            "eu.kanade.tachiyomi.extension.vi.goctruyentranhvui.ext",
            "eu.kanade.tachiyomi.extension.vi.hentaivnx.ext",
            "eu.kanade.tachiyomi.extension.vi.hv2tcomics.ext",
            "eu.kanade.tachiyomi.extension.vi.truyenhentai18.ext",
            "eu.kanade.tachiyomi.extension.all.nhentai.ext",
            "eu.kanade.tachiyomi.extension.all.hitomi.ext",
        )

        private val DEFAULT_STORES = listOf(
            ExtensionStore(
                indexUrl = "https://github.com/keiyoushi/extensions/raw/repo/index.pb",
                name = "Keiyoushi",
                badgeLabel = "KEI",
                signingKey = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2",
                contact = ExtensionStore.Contact(
                    website = "https://keiyoushi.github.io",
                    discord = "https://discord.gg/3FbCpdKbdY",
                ),
                isLegacy = false,
                extensionListUrl = null,
                iconUrl = "https://keiyoushi.github.io/android-chrome-192x192.png",
            ),
            ExtensionStore(
                indexUrl = "https://github.com/yuzono/cursed-manga-repo/raw/repo/index.pb",
                name = "Cursed Yūzōnō",
                badgeLabel = "Cursed",
                signingKey = "a5e2027162d4b7294d54fd069af923eee4078cc097765d3a0d84a747d3a8356e",
                contact = ExtensionStore.Contact(
                    website = "https://yuzono.github.io",
                    discord = "https://discord.gg/85MZhUX688",
                ),
                isLegacy = false,
                extensionListUrl = null,
                iconUrl = "https://avatars.githubusercontent.com/u/209217388?v=4",
            ),
        )
    }
}
