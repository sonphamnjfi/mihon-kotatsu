package eu.kanade.tachiyomi.ui.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.category.components.CategoryDeleteDialog
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.RadioMenuItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.core.metro.AppCoroutineScope
import mihon.core.navigation.CategoryEditRoute
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import tachiyomi.domain.category.interactor.DeleteCategory
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.library.model.LibrarySort
import tachiyomi.domain.library.model.plus
import tachiyomi.domain.library.model.sort
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun CategoryEditScreen(categoryId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<CategoryEditViewModel, CategoryEditViewModel.Factory> {
        create(categoryId = categoryId)
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val missing by viewModel.missing.collectAsStateWithLifecycle()

    LaunchedEffect(missing) {
        if (missing) {
            navigator.pop()
        }
    }

    val currentState = state
    if (currentState == null) {
        LoadingScreen()
        return
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(
                    if (currentState.isCreate) MR.strings.kotatsu_create_list else MR.strings.kotatsu_edit_list,
                ),
                navigateUp = navigator::pop,
                navigationIcon = MaterialSymbols.Rounded.Close,
                actions = {
                    if (!currentState.isCreate) {
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            enabled = !currentState.isSaving,
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Delete,
                                contentDescription = stringResource(MR.strings.delete_category),
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.save(onSaved = navigator::pop) },
                        enabled = currentState.canSave,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text(text = stringResource(MR.strings.kotatsu_save))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = currentState.name,
                onValueChange = viewModel::updateName,
                singleLine = true,
                label = { Text(text = stringResource(MR.strings.name)) },
                isError = currentState.nameAlreadyExists,
                supportingText = if (currentState.nameAlreadyExists) {
                    { Text(text = stringResource(MR.strings.error_category_exists)) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = stringResource(sortLabelRes(currentState.sortType)),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(text = stringResource(MR.strings.kotatsu_sort_by)) },
                    trailingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { sortMenuExpanded = true },
                )
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    sortOptions.forEach { (type, labelRes) ->
                        RadioMenuItem(
                            text = { Text(text = stringResource(labelRes)) },
                            isChecked = currentState.sortType == type,
                        ) {
                            sortMenuExpanded = false
                            viewModel.updateSortType(type)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.updateCheckNewChapters(!currentState.checkNewChapters) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.kotatsu_check_new_chapters),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                )
                Switch(
                    checked = currentState.checkNewChapters,
                    onCheckedChange = viewModel::updateCheckNewChapters,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.updateShowOnBookshelf(!currentState.showOnBookshelf) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.kotatsu_show_on_bookshelf),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                )
                Switch(
                    checked = currentState.showOnBookshelf,
                    onCheckedChange = viewModel::updateShowOnBookshelf,
                )
            }
        }
    }

    if (showDeleteDialog) {
        CategoryDeleteDialog(
            onDismissRequest = { showDeleteDialog = false },
            onDelete = { viewModel.delete(onDeleted = navigator::pop) },
            category = currentState.originalName.ifEmpty { currentState.name },
        )
    }
}

@AssistedInject
class CategoryEditViewModel(
    @Assisted private val categoryId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val categoryRepository: CategoryRepository,
    private val getCategories: GetCategories,
    private val deleteCategory: DeleteCategory,
    private val libraryPreferences: LibraryPreferences,
) : ViewModel() {

    val state: StateFlow<CategoryEditUiState?>
        field = MutableStateFlow<CategoryEditUiState?>(null)

    val missing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val allUserCategories = getCategories.await().filterNot(Category::isSystemCategory)
            val existingNames = allUserCategories
                .filter { it.id != categoryId }
                .map { it.name }

            if (categoryId == CategoryEditRoute.NEW_CATEGORY_ID) {
                state.value = CategoryEditUiState(
                    isCreate = true,
                    originalName = "",
                    name = "",
                    sortType = LibrarySort.Type.DateAdded,
                    sortDirection = LibrarySort.Direction.Descending,
                    checkNewChapters = true,
                    showOnBookshelf = true,
                    existingNames = existingNames,
                )
                return@launch
            }

            val category = allUserCategories.find { it.id == categoryId } ?: categoryRepository.get(categoryId)
            if (category == null || category.isSystemCategory) {
                missing.value = true
                return@launch
            }

            state.value = CategoryEditUiState(
                isCreate = false,
                originalName = category.name,
                name = category.name,
                sortType = category.sort.type,
                sortDirection = category.sort.direction,
                checkNewChapters = libraryPreferences.isCategoryCheckNewChaptersEnabled(category.id),
                showOnBookshelf = libraryPreferences.isCategoryVisibleOnShelf(category.id),
                existingNames = existingNames,
            )
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(categoryId: Long): CategoryEditViewModel
    }

    fun updateName(name: String) {
        state.update { it?.copy(name = name) }
    }

    fun updateSortType(type: LibrarySort.Type) {
        state.update { current ->
            if (current == null) return@update null
            val direction = if (type == current.sortType) {
                current.sortDirection
            } else {
                defaultDirectionFor(type)
            }
            current.copy(sortType = type, sortDirection = direction)
        }
    }

    fun updateCheckNewChapters(enabled: Boolean) {
        state.update { it?.copy(checkNewChapters = enabled) }
    }

    fun updateShowOnBookshelf(visible: Boolean) {
        state.update { it?.copy(showOnBookshelf = visible) }
    }

    fun save(onSaved: () -> Unit) {
        val current = state.value ?: return
        if (!current.canSave) return

        state.update { it?.copy(isSaving = true) }
        val trimmedName = current.name.trim()
        val flags = current.sortType + current.sortDirection

        appScope.launch(Dispatchers.IO) {
            try {
                if (current.isCreate) {
                    categoryRepository.insert(NewCategory(name = trimmedName, flags = flags))
                    val created = categoryRepository.getAll()
                        .filterNot(Category::isSystemCategory)
                        .lastOrNull { it.name == trimmedName }
                    if (created != null) {
                        libraryPreferences.setCategoryCheckNewChapters(created.id, current.checkNewChapters)
                        libraryPreferences.setCategoryVisibleOnShelf(created.id, current.showOnBookshelf)
                    }
                } else {
                    if (trimmedName != current.originalName) {
                        categoryRepository.updateName(categoryId = categoryId, name = trimmedName)
                    }
                    categoryRepository.updateFlags(categoryId = categoryId, flags = flags)
                    libraryPreferences.setCategoryCheckNewChapters(categoryId, current.checkNewChapters)
                    libraryPreferences.setCategoryVisibleOnShelf(categoryId, current.showOnBookshelf)
                }
                withContext(Dispatchers.Main) {
                    onSaved()
                }
            } finally {
                state.update { it?.copy(isSaving = false) }
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        if (categoryId == CategoryEditRoute.NEW_CATEGORY_ID) return
        state.update { it?.copy(isSaving = true) }
        appScope.launch(Dispatchers.IO) {
            deleteCategory.await(categoryId)
            withContext(Dispatchers.Main) {
                onDeleted()
            }
        }
    }
}

@Immutable
data class CategoryEditUiState(
    val isCreate: Boolean,
    val originalName: String,
    val name: String,
    val sortType: LibrarySort.Type,
    val sortDirection: LibrarySort.Direction,
    val checkNewChapters: Boolean,
    val showOnBookshelf: Boolean,
    val existingNames: List<String>,
    val isSaving: Boolean = false,
) {
    val trimmedName: String
        get() = name.trim()

    val nameAlreadyExists: Boolean
        get() = trimmedName.isNotEmpty() && existingNames.any { it == trimmedName }

    val canSave: Boolean
        get() = !isSaving && trimmedName.isNotEmpty() && !nameAlreadyExists
}

private val sortOptions = listOf(
    LibrarySort.Type.DateAdded to MR.strings.kotatsu_sort_date_added,
    LibrarySort.Type.Alphabetical to MR.strings.action_sort_alpha,
    LibrarySort.Type.LastRead to MR.strings.action_sort_last_read,
    LibrarySort.Type.LatestChapter to MR.strings.action_sort_latest_chapter,
    LibrarySort.Type.LastUpdate to MR.strings.action_sort_last_manga_update,
    LibrarySort.Type.UnreadCount to MR.strings.action_sort_unread_count,
    LibrarySort.Type.TotalChapters to MR.strings.action_sort_total,
    LibrarySort.Type.ChapterFetchDate to MR.strings.action_sort_chapter_fetch_date,
    LibrarySort.Type.Random to MR.strings.action_sort_random,
)

private fun sortLabelRes(type: LibrarySort.Type): StringResource {
    return sortOptions.firstOrNull { it.first == type }?.second ?: MR.strings.kotatsu_sort_date_added
}

private fun defaultDirectionFor(type: LibrarySort.Type): LibrarySort.Direction {
    return when (type) {
        LibrarySort.Type.Alphabetical, LibrarySort.Type.Random -> LibrarySort.Direction.Ascending
        else -> LibrarySort.Direction.Descending
    }
}
