package com.velodl.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight vector icons so we keep APK size ultra-slim without material-icons-extended.
 */
object AppIcons {

    val Download: ImageVector by lazy {
        ImageVector.Builder("Download", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f)
                verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); lineTo(19f, 9f); close()
                moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); close()
            }
        }.build()
    }

    val Browser: ImageVector by lazy {
        ImageVector.Builder("Browser", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f); arcTo(10f, 10f, 0f, true, true, 11.99f, 2f); close()
                moveTo(2f, 12f); horizontalLineTo(22f)
                moveTo(12f, 2f); curveTo(14.5f, 4.7f, 16f, 8.2f, 16f, 12f)
                curveTo(16f, 15.8f, 14.5f, 19.3f, 12f, 22f)
                curveTo(9.5f, 19.3f, 8f, 15.8f, 8f, 12f)
                curveTo(8f, 8.2f, 9.5f, 4.7f, 12f, 2f)
            }
        }.build()
    }

    val Folder: ImageVector by lazy {
        ImageVector.Builder("Folder", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
                verticalLineTo(18f); curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(8f)
                curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f); horizontalLineTo(12f); lineTo(10f, 4f); close()
            }
        }.build()
    }

    val Music: ImageVector by lazy {
        ImageVector.Builder("Music", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 3f); verticalLineTo(13.55f)
                curveTo(11.41f, 13.21f, 10.73f, 13f, 10f, 13f)
                curveTo(7.79f, 13f, 6f, 14.79f, 6f, 17f)
                curveTo(6f, 19.21f, 7.79f, 21f, 10f, 21f)
                curveTo(12.21f, 21f, 14f, 19.21f, 14f, 17f)
                verticalLineTo(7f); horizontalLineTo(18f); verticalLineTo(3f); horizontalLineTo(12f); close()
            }
        }.build()
    }

    val Video: ImageVector by lazy {
        ImageVector.Builder("Video", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17f, 10.5f); verticalLineTo(7f); curveTo(17f, 6.45f, 16.55f, 6f, 16f, 6f)
                horizontalLineTo(4f); curveTo(3.45f, 6f, 3f, 6.45f, 3f, 7f); verticalLineTo(17f)
                curveTo(3f, 17.55f, 3.45f, 18f, 4f, 18f); horizontalLineTo(16f)
                curveTo(16.55f, 18f, 17f, 17.55f, 17f, 17f); verticalLineTo(13.5f)
                lineTo(21f, 17.5f); verticalLineTo(6.5f); lineTo(17f, 10.5f); close()
            }
        }.build()
    }

    val VideoLibrary: ImageVector by lazy {
        ImageVector.Builder("VideoLibrary", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 6f); horizontalLineTo(2f); verticalLineTo(20f)
                curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f); horizontalLineTo(18f); verticalLineTo(20f)
                horizontalLineTo(4f); verticalLineTo(6f); close()
                moveTo(20f, 2f); horizontalLineTo(8f); curveTo(6.9f, 2f, 6f, 2.9f, 6f, 4f)
                verticalLineTo(16f); curveTo(6f, 17.1f, 6.9f, 18f, 8f, 18f); horizontalLineTo(20f)
                curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(12f, 14.5f); verticalLineTo(5.5f); lineTo(18f, 10f); lineTo(12f, 14.5f); close()
            }
        }.build()
    }

    val Paste: ImageVector by lazy {
        ImageVector.Builder("Paste", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 2f); horizontalLineTo(14.82f)
                curveTo(14.4f, 0.84f, 13.3f, 0f, 12f, 0f)
                curveTo(10.7f, 0f, 9.6f, 0.84f, 9.18f, 2f)
                horizontalLineTo(5f); curveTo(3.9f, 2f, 3f, 2.9f, 3f, 4f); verticalLineTo(20f)
                curveTo(3f, 21.1f, 3.9f, 22f, 5f, 22f); horizontalLineTo(19f)
                curveTo(20.1f, 22f, 21f, 21.1f, 21f, 20f); verticalLineTo(4f)
                curveTo(21f, 2.9f, 20.1f, 2f, 19f, 2f); close()
                moveTo(19f, 20f); horizontalLineTo(5f); verticalLineTo(4f); horizontalLineTo(7f)
                verticalLineTo(7f); horizontalLineTo(17f); verticalLineTo(4f); horizontalLineTo(19f); verticalLineTo(20f); close()
            }
        }.build()
    }

    val Tune: ImageVector by lazy {
        ImageVector.Builder("Tune", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); horizontalLineTo(3f); close()
                moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); horizontalLineTo(3f); close()
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); horizontalLineTo(13f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(7f); close()
                moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(21f); close()
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f); verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); verticalLineTo(9f); close()
            }
        }.build()
    }

    val Lock: ImageVector by lazy {
        ImageVector.Builder("Lock", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f)
                curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
                curveTo(9.24f, 1f, 7f, 3.24f, 7f, 6f)
                verticalLineTo(8f); horizontalLineTo(6f)
                curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f)
                curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
                moveTo(9f, 6f); curveTo(9f, 4.34f, 10.34f, 3f, 12f, 3f)
                curveTo(13.66f, 3f, 15f, 4.34f, 15f, 6f); verticalLineTo(8f); horizontalLineTo(9f); verticalLineTo(6f); close()
            }
        }.build()
    }

    val Shield: ImageVector by lazy {
        ImageVector.Builder("Shield", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f)
                curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
                curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f)
                verticalLineTo(5f); lineTo(12f, 1f); close()
            }
        }.build()
    }

    val Trim: ImageVector by lazy {
        ImageVector.Builder("Trim", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 6f); arcTo(2.5f, 2.5f, 0f, true, true, 5.99f, 6f); close()
                moveTo(6f, 18f); arcTo(2.5f, 2.5f, 0f, true, true, 5.99f, 18f); close()
                moveTo(8f, 7.5f); lineTo(20f, 19f)
                moveTo(8f, 16.5f); lineTo(20f, 5f)
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); verticalLineTo(19f); close()
                moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); horizontalLineTo(14f); close()
            }
        }.build()
    }

    val Playlist: ImageVector by lazy {
        ImageVector.Builder("Playlist", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 10f); horizontalLineTo(14f); verticalLineTo(12f); horizontalLineTo(3f); verticalLineTo(10f); close()
                moveTo(3f, 6f); horizontalLineTo(14f); verticalLineTo(8f); horizontalLineTo(3f); verticalLineTo(6f); close()
                moveTo(3f, 14f); horizontalLineTo(10f); verticalLineTo(16f); horizontalLineTo(3f); verticalLineTo(14f); close()
                moveTo(16f, 13f); verticalLineTo(21f); lineTo(22f, 17f); lineTo(16f, 13f); close()
            }
        }.build()
    }

    val Overlay: ImageVector by lazy {
        ImageVector.Builder("Overlay", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 11f); horizontalLineTo(11f); verticalLineTo(17f); horizontalLineTo(19f); verticalLineTo(11f); close()
                moveTo(21f, 3f); horizontalLineTo(3f); curveTo(1.9f, 3f, 1f, 3.9f, 1f, 5f); verticalLineTo(19f)
                curveTo(1f, 20.1f, 1.9f, 21f, 3f, 21f); horizontalLineTo(21f)
                curveTo(22.1f, 21f, 23f, 20.1f, 23f, 19f); verticalLineTo(5f)
                curveTo(23f, 3.9f, 22.1f, 3f, 21f, 3f); close()
                moveTo(21f, 19f); horizontalLineTo(3f); verticalLineTo(5f); horizontalLineTo(21f); verticalLineTo(19f); close()
            }
        }.build()
    }
}
