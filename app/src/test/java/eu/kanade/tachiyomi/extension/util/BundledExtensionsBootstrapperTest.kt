package eu.kanade.tachiyomi.extension.util

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.util.BundledExtensionsBootstrapper.ArchiveMetadata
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

    @Test
    fun `in-place upgrade replaces installed extension when bundled version is newer and signed identically`() =
        runTest {
            val fileName = "eu.kanade.tachiyomi.extension.vi.lxhentai.ext"
            val preferences = SourcePreferences(InMemoryPreferenceStore()).apply {
                bundledExtensionsSeeded.set(true)
                seededBundledExtensionFiles.set(setOf(fileName))
            }
            val extsDir = File(tempDir, "exts").apply { mkdirs() }
            val installedFile = File(extsDir, fileName).apply {
                writeText("old-v45")
                setReadOnly()
            }
            val stores = mockk<ExtensionStoreRepository>()
            val context = mockContext(arrayOf(fileName)) { "new-v48".toByteArray() }

            val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
            bootstrapper.bootstrapIfNeeded { file ->
                if (file.readText() == "old-v45") {
                    ArchiveMetadata(versionCode = 106045L, signatures = listOf("sig-keiyoushi"))
                } else {
                    ArchiveMetadata(versionCode = 106048L, signatures = listOf("sig-keiyoushi"))
                }
            }

            installedFile.readText() shouldBe "new-v48"
            extsDir.list().orEmpty().toList() shouldContainExactlyInAnyOrder listOf(fileName)
        }

    @Test
    fun `does not downgrade when installed version is newer or equal`() = runTest {
        val fileName = "eu.kanade.tachiyomi.extension.vi.lxhentai.ext"
        val preferences = SourcePreferences(InMemoryPreferenceStore()).apply {
            bundledExtensionsSeeded.set(true)
            seededBundledExtensionFiles.set(setOf(fileName))
        }
        val extsDir = File(tempDir, "exts").apply { mkdirs() }
        val installedFile = File(extsDir, fileName).apply {
            writeText("installed-v50")
            setReadOnly()
        }
        val stores = mockk<ExtensionStoreRepository>()
        val context = mockContext(arrayOf(fileName)) { "bundled-v48".toByteArray() }

        val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
        bootstrapper.bootstrapIfNeeded { file ->
            if (file.readText() == "installed-v50") {
                ArchiveMetadata(versionCode = 106050L, signatures = listOf("sig-keiyoushi"))
            } else {
                ArchiveMetadata(versionCode = 106048L, signatures = listOf("sig-keiyoushi"))
            }
        }

        installedFile.readText() shouldBe "installed-v50"
    }

    @Test
    fun `does not overwrite when signing certificates mismatch`() = runTest {
        val fileName = "eu.kanade.tachiyomi.extension.vi.lxhentai.ext"
        val preferences = SourcePreferences(InMemoryPreferenceStore()).apply {
            bundledExtensionsSeeded.set(true)
            seededBundledExtensionFiles.set(setOf(fileName))
        }
        val extsDir = File(tempDir, "exts").apply { mkdirs() }
        val installedFile = File(extsDir, fileName).apply {
            writeText("installed-sig-a")
            setReadOnly()
        }
        val stores = mockk<ExtensionStoreRepository>()
        val context = mockContext(arrayOf(fileName)) { "bundled-sig-b".toByteArray() }

        val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
        bootstrapper.bootstrapIfNeeded { file ->
            if (file.readText() == "installed-sig-a") {
                ArchiveMetadata(versionCode = 106045L, signatures = listOf("sig-a"))
            } else {
                ArchiveMetadata(versionCode = 106048L, signatures = listOf("sig-b"))
            }
        }

        installedFile.readText() shouldBe "installed-sig-a"
    }

    @Test
    fun `does not reinstall previously seeded extension removed by user`() = runTest {
        val fileName = "eu.kanade.tachiyomi.extension.vi.lxhentai.ext"
        val preferences = SourcePreferences(InMemoryPreferenceStore()).apply {
            bundledExtensionsSeeded.set(true)
            seededBundledExtensionFiles.set(setOf(fileName))
        }
        val extsDir = File(tempDir, "exts").apply { mkdirs() }
        val stores = mockk<ExtensionStoreRepository>()
        val context = mockContext(arrayOf(fileName)) { "bundled-v48".toByteArray() }

        val bootstrapper = BundledExtensionsBootstrapper(context, preferences, stores)
        bootstrapper.bootstrapIfNeeded {
            ArchiveMetadata(versionCode = 106048L, signatures = listOf("sig-keiyoushi"))
        }

        extsDir.list().orEmpty().toList() shouldContainExactlyInAnyOrder emptyList()
    }

    private fun mockContext(
        assetFiles: Array<String>,
        bytesForAsset: (String) -> ByteArray = { "fake-apk-bytes".toByteArray() },
    ): Context {
        val assetManager = mockk<AssetManager>()
        every { assetManager.list("bundled_extensions") } returns assetFiles
        every { assetManager.open(any()) } answers {
            ByteArrayInputStream(bytesForAsset(firstArg()))
        }
        val pm = mockk<PackageManager>()
        every { pm.getPackageArchiveInfo(any<String>(), any<Int>()) } returns null
        return mockk<Context> {
            every { filesDir } returns tempDir
            every { assets } returns assetManager
            every { packageManager } returns pm
        }
    }
}
