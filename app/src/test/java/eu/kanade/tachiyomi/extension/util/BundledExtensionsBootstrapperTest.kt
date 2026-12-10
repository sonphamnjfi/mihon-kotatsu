package eu.kanade.tachiyomi.extension.util

import android.content.Context
import android.content.res.AssetManager
import eu.kanade.domain.source.service.SourcePreferences
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import kotlinx.coroutines.test.runTest
import mihon.domain.extension.repository.ExtensionStoreRepository
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.ByteArrayInputStream
import java.io.File

class BundledExtensionsBootstrapperTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `fresh install unpacks all bundled extensions and records seeded files`() = runTest {
        val preferences = SourcePreferences(InMemoryPreferenceStore())
        val stores = mockk<ExtensionStoreRepository>()
        coEvery { stores.getAll() } returns emptyList()
        coEvery { stores.upsert(any()) } just runs

        val bundledFiles = arrayOf(
            "eu.kanade.tachiyomi.extension.all.cosplaytele.ext",
            "eu.kanade.tachiyomi.extension.en.manhwa18.ext",
            "eu.kanade.tachiyomi.extension.vi.hentaivnx.ext",
        )
        val context = mockContext(bundledFiles)

        val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
        bootstrapper.bootstrapIfNeeded()

        val extsDir = File(tempDir, "exts")
        extsDir.list().orEmpty().toList() shouldContainExactlyInAnyOrder bundledFiles.toList()
        preferences.bundledExtensionsSeeded.get() shouldBe true
        preferences.seededBundledExtensionFiles.get() shouldContainExactlyInAnyOrder bundledFiles.toList()
        coVerify(exactly = 2) { stores.upsert(any()) }
    }

    @Test
    fun `v1 upgrade unpacks only newly added bundled extensions without reinstalling removed legacy ones`() = runTest {
        val preferences = SourcePreferences(InMemoryPreferenceStore())
        preferences.bundledExtensionsSeeded.set(true)

        val stores = mockk<ExtensionStoreRepository>()
        val bundledFiles = arrayOf(
            "eu.kanade.tachiyomi.extension.vi.damconuong.ext",
            "eu.kanade.tachiyomi.extension.all.hitomi.ext",
            "eu.kanade.tachiyomi.extension.all.cosplaytele.ext",
            "eu.kanade.tachiyomi.extension.en.manhwa18.ext",
        )
        val context = mockContext(bundledFiles)

        val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
        bootstrapper.bootstrapIfNeeded()

        val extsDir = File(tempDir, "exts")
        extsDir.list().orEmpty().toList() shouldContainExactlyInAnyOrder listOf(
            "eu.kanade.tachiyomi.extension.all.cosplaytele.ext",
            "eu.kanade.tachiyomi.extension.en.manhwa18.ext",
        )
        preferences.seededBundledExtensionFiles.get() shouldBe
            BundledExtensionsBootstrapper.LEGACY_V1_BUNDLED_FILES + setOf(
                "eu.kanade.tachiyomi.extension.all.cosplaytele.ext",
                "eu.kanade.tachiyomi.extension.en.manhwa18.ext",
            )
        coVerify(exactly = 0) { stores.upsert(any()) }

        // User uninstalls CosplayTele later; subsequent bootstrap must not re-install it
        File(extsDir, "eu.kanade.tachiyomi.extension.all.cosplaytele.ext").delete()
        bootstrapper.bootstrapIfNeeded()

        extsDir.list().orEmpty().toList() shouldContainExactlyInAnyOrder listOf(
            "eu.kanade.tachiyomi.extension.en.manhwa18.ext",
        )
    }

    private fun mockContext(assetFiles: Array<String>): Context {
        val assetManager = mockk<AssetManager>()
        every { assetManager.list("bundled_extensions") } returns assetFiles
        every { assetManager.open(any()) } answers {
            ByteArrayInputStream("fake-apk-bytes".toByteArray())
        }
        return mockk<Context> {
            every { filesDir } returns tempDir
            every { assets } returns assetManager
        }
    }
}
