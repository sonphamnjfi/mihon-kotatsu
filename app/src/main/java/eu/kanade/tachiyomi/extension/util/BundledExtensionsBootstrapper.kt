package eu.kanade.tachiyomi.extension.util

import android.content.Context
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

    suspend fun bootstrapIfNeeded() {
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

        val pendingFiles = assetFiles.filter { it !in previouslySeeded }
        if (pendingFiles.isEmpty()) {
            if (!wasSeededBefore) {
                preferences.bundledExtensionsSeeded.set(true)
            }
            return
        }

        val copyResult = copyBundledExtensions(pendingFiles)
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

    private fun copyBundledExtensions(assetFiles: List<String>): CopyResult {
        if (assetFiles.isEmpty()) {
            return CopyResult(allCopied = true, seededFiles = emptySet())
        }

        val extsDir = File(context.filesDir, "exts").apply { mkdirs() }
        var allCopied = true
        val seededFiles = mutableSetOf<String>()

        assetFiles.forEach { fileName ->
            val target = File(extsDir, fileName)
            if (target.exists()) {
                if (target.canWrite()) {
                    target.setReadOnly()
                }
                seededFiles.add(fileName)
                return@forEach
            }

            val staged = File(extsDir, "$fileName.part")
            try {
                if (staged.exists()) {
                    staged.delete()
                }
                context.assets.open("$BUNDLED_ASSET_DIR/$fileName").use { input ->
                    staged.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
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
