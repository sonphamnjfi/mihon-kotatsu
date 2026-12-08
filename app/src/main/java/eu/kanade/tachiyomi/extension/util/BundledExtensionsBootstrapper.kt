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
        if (preferences.bundledExtensionsSeeded.get()) {
            return
        }

        seedDefaultStores()
        ensureBundledLanguagesEnabled()
        val copiedAll = copyBundledExtensions()
        if (copiedAll) {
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

    private fun copyBundledExtensions(): Boolean {
        val assetFiles = try {
            context.assets.list(BUNDLED_ASSET_DIR)
                .orEmpty()
                .filter { it.endsWith(EXT_SUFFIX) }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to list bundled extension assets" }
            return false
        }

        if (assetFiles.isEmpty()) {
            return true
        }

        val extsDir = File(context.filesDir, "exts").apply { mkdirs() }
        var allCopied = true

        assetFiles.forEach { fileName ->
            val target = File(extsDir, fileName)
            if (target.exists()) {
                if (target.canWrite()) {
                    target.setReadOnly()
                }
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
            } catch (e: Exception) {
                allCopied = false
                logcat(LogPriority.ERROR, e) { "Failed to unpack bundled extension $fileName" }
            } finally {
                if (staged.exists()) {
                    staged.delete()
                }
            }
        }

        return allCopied
    }

    companion object {
        private const val BUNDLED_ASSET_DIR = "bundled_extensions"
        private const val EXT_SUFFIX = ".ext"

        private val BUNDLED_LANGUAGES = setOf("all", "en", "vi", "pt-BR")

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
