package eu.kanade.presentation.category.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.category.CategoryListModel
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.roundedfilled.Visibility
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import sh.calvin.reorderable.ReorderableCollectionItemScope
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun AllFavoritesCategoryItem(
    mangaCount: Int,
    previewCovers: List<Manga>,
    visibleOnShelf: Boolean,
    onToggleVisibility: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleVisibility)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryCoverStack(covers = previewCovers)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(MR.strings.kotatsu_all_favorites_categories),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(MR.strings.kotatsu_category_items_count, mangaCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleVisibility) {
            Icon(
                imageVector = if (visibleOnShelf) {
                    MaterialSymbols.RoundedFilled.Visibility
                } else {
                    MaterialSymbols.RoundedFilled.VisibilityOff
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ReorderableCollectionItemScope.CategoryListItem(
    item: CategoryListModel,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(start = 16.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryCoverStack(covers = item.previewCovers)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = item.category.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.kotatsu_category_items_count, item.mangaCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.checkNewChapters) {
                    Icon(
                        imageVector = CategoryIcons.NotificationsOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (!item.showOnBookshelf) {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        IconButton(onClick = onEdit) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Edit,
                contentDescription = stringResource(MR.strings.kotatsu_edit_list),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = CategoryIcons.DragIndicator,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(12.dp)
                .draggableHandle(),
        )
    }
}

@Composable
private fun CategoryCoverStack(
    covers: List<Manga>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(width = 58.dp, height = 64.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        CategoryCoverLayer(
            manga = covers.getOrNull(2),
            dimAlpha = 0.28f,
            placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .width(38.dp)
                .offset(x = 14.dp, y = 2.dp)
                .graphicsLayer { rotationZ = 7f },
        )
        CategoryCoverLayer(
            manga = covers.getOrNull(1),
            dimAlpha = 0.14f,
            placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .width(40.dp)
                .offset(x = 7.dp, y = 1.dp)
                .graphicsLayer { rotationZ = 3.5f },
        )
        CategoryCoverLayer(
            manga = covers.getOrNull(0),
            dimAlpha = 0f,
            placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.width(42.dp),
        )
    }
}

@Composable
private fun CategoryCoverLayer(
    manga: Manga?,
    dimAlpha: Float,
    placeholderColor: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(7.dp)
    if (manga != null) {
        Box(
            modifier = modifier
                .aspectRatio(MangaCover.Book.ratio)
                .clip(shape),
        ) {
            MangaCover.Book(
                data = manga,
                modifier = Modifier.fillMaxSize(),
                shape = shape,
            )
            if (dimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha)),
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .aspectRatio(MangaCover.Book.ratio)
                .clip(shape)
                .background(placeholderColor),
        )
    }
}
