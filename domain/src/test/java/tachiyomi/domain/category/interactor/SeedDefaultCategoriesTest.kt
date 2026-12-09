package tachiyomi.domain.category.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.service.LibraryPreferences

class SeedDefaultCategoriesTest {

    @Test
    fun `fresh install seeds default categories in order and marks seeded`() = runTest {
        val preferences = LibraryPreferences(InMemoryPreferenceStore())
        val repository = mockk<CategoryRepository>()
        coEvery { repository.getAll() } returns listOf(Category(0L, "", -1L, 0L))
        val insertedSlot = slot<List<NewCategory>>()
        coEvery { repository.insertAll(capture(insertedSlot)) } just runs

        val interactor = SeedDefaultCategories(repository, preferences)
        interactor.await()

        insertedSlot.captured.map { it.name } shouldBe listOf("Đọc sau", "VN", "En", "Save")
        insertedSlot.captured.all {
            it.flags == SeedDefaultCategories.DEFAULT_CATEGORY_SORT.flag
        } shouldBe true
        preferences.defaultCategoriesSeeded.get() shouldBe true

        interactor.await()
        coVerify(exactly = 1) { repository.insertAll(any()) }
    }

    @Test
    fun `partial existing categories only inserts missing names case-insensitively`() = runTest {
        val preferences = LibraryPreferences(InMemoryPreferenceStore())
        val repository = mockk<CategoryRepository>()
        coEvery { repository.getAll() } returns listOf(
            Category(0L, "", -1L, 0L),
            Category(1L, " đọc sau ", 0L, 0L),
            Category(2L, "vn", 1L, 0L),
        )
        val insertedSlot = slot<List<NewCategory>>()
        coEvery { repository.insertAll(capture(insertedSlot)) } just runs

        SeedDefaultCategories(repository, preferences).await()

        insertedSlot.captured.map { it.name } shouldBe listOf("En", "Save")
        preferences.defaultCategoriesSeeded.get() shouldBe true
    }

    @Test
    fun `category notification and bookshelf visibility preference helpers toggle cleanly`() {
        val preferences = LibraryPreferences(InMemoryPreferenceStore())

        preferences.isCategoryCheckNewChaptersEnabled(1L) shouldBe true
        preferences.setCategoryCheckNewChapters(1L, false)
        preferences.isCategoryCheckNewChaptersEnabled(1L) shouldBe false

        preferences.updateCategories.set(setOf("2"))
        preferences.isCategoryCheckNewChaptersEnabled(2L) shouldBe true
        preferences.isCategoryCheckNewChaptersEnabled(3L) shouldBe false
        preferences.setCategoryCheckNewChapters(3L, true)
        preferences.isCategoryCheckNewChaptersEnabled(3L) shouldBe true

        preferences.isCategoryVisibleOnShelf(1L) shouldBe true
        preferences.setCategoryVisibleOnShelf(1L, false)
        preferences.isCategoryVisibleOnShelf(1L) shouldBe false
        preferences.setCategoryVisibleOnShelf(1L, true)
        preferences.isCategoryVisibleOnShelf(1L) shouldBe true
    }
}
