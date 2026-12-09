package eu.kanade.presentation.category.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object CategoryIcons {

    val NotificationsOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "NotificationsOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 22f)
                curveTo(13.1f, 22f, 14f, 21.1f, 14f, 20f)
                horizontalLineTo(10f)
                curveTo(10f, 21.1f, 10.9f, 22f, 12f, 22f)
                close()
                moveTo(18f, 16f)
                verticalLineTo(11f)
                curveTo(18f, 7.93f, 16.37f, 5.36f, 13.5f, 4.68f)
                verticalLineTo(4f)
                curveTo(13.5f, 3.17f, 12.83f, 2.5f, 12f, 2.5f)
                curveTo(11.17f, 2.5f, 10.5f, 3.17f, 10.5f, 4f)
                verticalLineTo(4.68f)
                curveTo(7.64f, 5.36f, 6f, 7.92f, 6f, 11f)
                verticalLineTo(16f)
                lineTo(4f, 18f)
                verticalLineTo(19f)
                horizontalLineTo(20f)
                verticalLineTo(18f)
                lineTo(18f, 16f)
                close()
                moveTo(16f, 17f)
                horizontalLineTo(8f)
                verticalLineTo(11f)
                curveTo(8f, 8.52f, 9.51f, 6.5f, 12f, 6.5f)
                curveTo(14.49f, 6.5f, 16f, 8.52f, 16f, 11f)
                verticalLineTo(17f)
                close()
            }
        }.build()
    }

    val DragIndicator: ImageVector by lazy {
        ImageVector.Builder(
            name = "DragIndicator",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            val radius = 1.15f
            val xs = floatArrayOf(8f, 12f, 16f)
            val ys = floatArrayOf(6f, 10f, 14f, 18f)
            path(fill = SolidColor(Color.Black)) {
                for (y in ys) {
                    for (x in xs) {
                        moveTo(x + radius, y)
                        arcTo(radius, radius, 0f, isMoreThanHalf = true, isPositiveArc = false, x - radius, y)
                        arcTo(radius, radius, 0f, isMoreThanHalf = true, isPositiveArc = false, x + radius, y)
                        close()
                    }
                }
            }
        }.build()
    }
}
