package eu.kanade.tachiyomi.ui.category

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.category.interactor.CreateCategoryWithName
import tachiyomi.domain.category.interactor.DeleteCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.RenameCategory
import tachiyomi.domain.category.interactor.ReorderCategory
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class CategoryViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val getCategories: GetCategories,
    private val getLibraryManga: GetLibraryManga,
    private val libraryPreferences: LibraryPreferences,
    private val createCategoryWithName: CreateCategoryWithName,
    private val deleteCategory: DeleteCategory,
    private val reorderCategory: ReorderCategory,
    private val renameCategory: RenameCategory,
) : ViewModel() {

    private val _events: Channel<CategoryEvent> = Channel()
    val events = _events.receiveAsFlow()

    private val dialog = MutableStateFlow<CategoryDialog?>(null)

    private val categoryPrefsFlow = combine(
        libraryPreferences.showAllFavoritesCategory.changes(),
        libraryPreferences.hiddenCategories.changes(),
        libraryPreferences.updateCategories.changes(),
        libraryPreferences.updateCategoriesExclude.changes(),
    ) { showAllFavoritesTab, hidden, included, excluded ->
        CategoryPrefs(
            showAllFavoritesTab = showAllFavoritesTab,
            hidden = hidden,
            included = included,
            excluded = excluded,
        )
    }

    val state: StateFlow<CategoryScreenState> = combine(
        getCategories.subscribe(),
        getLibraryManga.subscribe(),
        categoryPrefsFlow,
        dialog,
    ) { categories, libraryManga, prefs, dialog ->
        val sortedLibrary = libraryManga.sortedByDescending { it.manga.favoriteAt?.toEpochMilliseconds() ?: 0L }
        val mangaByCategory = mutableMapOf<Long, MutableList<Manga>>()
        sortedLibrary.forEach { item ->
            item.categories.forEach { categoryId ->
                mangaByCategory.getOrPut(categoryId) { mutableListOf() }.add(item.manga)
            }
        }

        val userCategories = categories.filterNot(Category::isSystemCategory)
        val items = userCategories.map { category ->
            val categoryManga = mangaByCategory[category.id].orEmpty()
            CategoryListModel(
                category = category,
                mangaCount = categoryManga.size,
                previewCovers = categoryManga.take(3),
                checkNewChapters = libraryPreferences.isCategoryCheckNewChaptersEnabled(
                    categoryId = category.id,
                    included = prefs.included,
                    excluded = prefs.excluded,
                ),
                showOnBookshelf = libraryPreferences.isCategoryVisibleOnShelf(
                    categoryId = category.id,
                    hidden = prefs.hidden,
                ),
            )
        }

        CategoryScreenState.Success(
            allFavoritesCount = sortedLibrary.size,
            allFavoritesCovers = sortedLibrary.take(3).map { it.manga },
            showAllFavoritesTab = prefs.showAllFavoritesTab,
            items = items,
            dialog = dialog,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), CategoryScreenState.Loading)

    fun toggleShowAllFavoritesTab() {
        val current = libraryPreferences.showAllFavoritesCategory.get()
        libraryPreferences.showAllFavoritesCategory.set(!current)
    }

    fun createCategory(name: String) {
        viewModelScope.launch {
            when (createCategoryWithName.await(name)) {
                is CreateCategoryWithName.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun deleteCategory(categoryId: Long) {
        viewModelScope.launch {
            // The deletion finishes even if the screen is left while it runs
            when (appScope.async { deleteCategory.await(categoryId = categoryId) }.await()) {
                is DeleteCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun changeOrder(category: Category, newIndex: Int) {
        viewModelScope.launch {
            when (reorderCategory.await(category, newIndex)) {
                is ReorderCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun renameCategory(category: Category, name: String) {
        viewModelScope.launch {
            when (renameCategory.await(category, name)) {
                is RenameCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun showDialog(dialog: CategoryDialog) {
        this.dialog.update { dialog }
    }

    fun dismissDialog() {
        dialog.update { null }
    }

    private data class CategoryPrefs(
        val showAllFavoritesTab: Boolean,
        val hidden: Set<String>,
        val included: Set<String>,
        val excluded: Set<String>,
    )
}

@Immutable
data class CategoryListModel(
    val category: Category,
    val mangaCount: Int,
    val previewCovers: List<Manga>,
    val checkNewChapters: Boolean,
    val showOnBookshelf: Boolean,
)

sealed interface CategoryDialog {
    data object Create : CategoryDialog
    data class Rename(val category: Category) : CategoryDialog
    data class Delete(val category: Category) : CategoryDialog
}

sealed interface CategoryEvent {
    sealed class LocalizedMessage(val stringRes: StringResource) : CategoryEvent
    data object InternalError : LocalizedMessage(MR.strings.internal_error)
}

sealed interface CategoryScreenState {

    @Immutable
    data object Loading : CategoryScreenState

    @Immutable
    data class Success(
        val allFavoritesCount: Int,
        val allFavoritesCovers: List<Manga>,
        val showAllFavoritesTab: Boolean,
        val items: List<CategoryListModel>,
        val dialog: CategoryDialog? = null,
    ) : CategoryScreenState {

        val isEmpty: Boolean
            get() = items.isEmpty() && allFavoritesCount == 0
    }
}
