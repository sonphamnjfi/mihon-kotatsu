package tachiyomi.domain.category.model

import java.io.Serializable

data class Category(
    val id: Long,
    val name: String,
    val order: Long,
    val flags: Long,
) : Serializable {

    val isSystemCategory: Boolean = id == UNCATEGORIZED_ID
    val isAllFavoritesCategory: Boolean = id == ALL_FAVORITES_ID

    companion object {
        const val ALL_FAVORITES_ID = -1L
        const val UNCATEGORIZED_ID = 0L
    }
}
