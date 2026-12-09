package tachiyomi.domain.category.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.model.LibrarySort
import tachiyomi.domain.library.service.LibraryPreferences

@Inject
class SeedDefaultCategories(
    private val categoryRepository: CategoryRepository,
    private val libraryPreferences: LibraryPreferences,
) {

    suspend fun await() {
        if (libraryPreferences.defaultCategoriesSeeded.get()) return

        val existingNames = categoryRepository.getAll()
            .filterNot(Category::isSystemCategory)
            .map { it.name.trim().lowercase() }
            .toSet()

        val missing = DEFAULT_CATEGORY_NAMES.filter { it.lowercase() !in existingNames }
        if (missing.isNotEmpty()) {
            categoryRepository.insertAll(
                missing.map { name ->
                    NewCategory(
                        name = name,
                        flags = DEFAULT_CATEGORY_SORT.flag,
                    )
                },
            )
        }

        libraryPreferences.defaultCategoriesSeeded.set(true)
    }

    companion object {
        val DEFAULT_CATEGORY_NAMES = listOf("Đọc sau", "VN", "En", "Save")
        val DEFAULT_CATEGORY_SORT = LibrarySort(LibrarySort.Type.DateAdded, LibrarySort.Direction.Descending)
    }
}
