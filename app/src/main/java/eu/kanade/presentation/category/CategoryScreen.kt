package eu.kanade.presentation.category

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.components.AllFavoritesCategoryItem
import eu.kanade.presentation.category.components.CategoryListItem
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.category.CategoryListModel
import eu.kanade.tachiyomi.ui.category.CategoryScreenState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.plus

@Composable
fun CategoryScreen(
    state: CategoryScreenState.Success,
    onClickCreate: () -> Unit,
    onClickEdit: (Category) -> Unit,
    onToggleAllFavoritesVisibility: () -> Unit,
    onChangeOrder: (Category, Int) -> Unit,
    navigateUp: () -> Unit,
) {
    val lazyListState = rememberLazyListState()
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.kotatsu_manage_categories),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onClickCreate,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Add,
                    contentDescription = stringResource(MR.strings.kotatsu_create_list),
                )
            }
        },
    ) { paddingValues ->
        CategoryContent(
            state = state,
            lazyListState = lazyListState,
            paddingValues = paddingValues,
            onClickEdit = onClickEdit,
            onToggleAllFavoritesVisibility = onToggleAllFavoritesVisibility,
            onChangeOrder = onChangeOrder,
        )
    }
}

@Composable
private fun CategoryContent(
    state: CategoryScreenState.Success,
    lazyListState: LazyListState,
    paddingValues: PaddingValues,
    onClickEdit: (Category) -> Unit,
    onToggleAllFavoritesVisibility: () -> Unit,
    onChangeOrder: (Category, Int) -> Unit,
) {
    val categoriesState = remember { state.items.toMutableStateList() }
    val reorderableState = rememberReorderableLazyListState(lazyListState, paddingValues) { from, to ->
        val fromIndex = categoriesState.indexOfFirst { it.category.key == from.key }
        val toIndex = categoriesState.indexOfFirst { it.category.key == to.key }
        if (fromIndex != -1 && toIndex != -1) {
            val item = categoriesState.removeAt(fromIndex)
            categoriesState.add(toIndex, item)
            onChangeOrder(item.category, toIndex)
        }
    }

    LaunchedEffect(state.items) {
        if (!reorderableState.isAnyItemDragging) {
            categoriesState.clear()
            categoriesState.addAll(state.items)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 0.dp),
        state = lazyListState,
        contentPadding = paddingValues + PaddingValues(top = 4.dp, bottom = 88.dp),
    ) {
        item(key = ALL_FAVORITES_HEADER_KEY) {
            AllFavoritesCategoryItem(
                mangaCount = state.allFavoritesCount,
                previewCovers = state.allFavoritesCovers,
                visibleOnShelf = state.showAllFavoritesTab,
                onToggleVisibility = onToggleAllFavoritesVisibility,
            )
        }
        items(
            items = categoriesState,
            key = { item: CategoryListModel -> item.category.key },
        ) { item ->
            ReorderableItem(reorderableState, item.category.key) {
                CategoryListItem(
                    modifier = Modifier.animateItem(),
                    item = item,
                    onEdit = { onClickEdit(item.category) },
                )
            }
        }
    }
}

private const val ALL_FAVORITES_HEADER_KEY = "all_favorites_category_header"

private val Category.key inline get() = "category-$id"
