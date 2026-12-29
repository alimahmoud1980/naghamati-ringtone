package com.naghamati.ringtone.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AppIcons {

    val MusicNote: ImageVector by lazy {
        ImageVector.Builder("MusicNote", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 3f)
                verticalLineTo(13.55f)
                curveTo(11.41f, 13.21f, 10.73f, 13f, 10f, 13f)
                curveTo(7.79f, 13f, 6f, 14.79f, 6f, 17f)
                reflectiveCurveTo(7.79f, 21f, 10f, 21f)
                reflectiveCurveTo(14f, 19.21f, 14f, 17f)
                verticalLineTo(7f)
                horizontalLineTo(18f)
                verticalLineTo(3f)
                horizontalLineTo(12f)
                close()
            }
        }.build()
    }

    val FolderOpen: ImageVector by lazy {
        ImageVector.Builder("FolderOpen", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7f)
                verticalLineTo(18f)
                curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f)
                horizontalLineTo(19f)
                curveTo(20.1f, 20f, 21f, 19.1f, 21f, 18f)
                verticalLineTo(9f)
                curveTo(21f, 7.9f, 20.1f, 7f, 19f, 7f)
                horizontalLineTo(12f)
                lineTo(10f, 5f)
                horizontalLineTo(5f)
                curveTo(3.9f, 5f, 3f, 5.9f, 3f, 7f)
                close()
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(7f, 5f)
                lineTo(19f, 12f)
                lineTo(7f, 19f)
                close()
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 5f); horizontalLineTo(10f); verticalLineTo(19f); horizontalLineTo(6f); close()
                moveTo(14f, 5f); horizontalLineTo(18f); verticalLineTo(19f); horizontalLineTo(14f); close()
            }
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder("Stop", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 6f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(6f); close()
            }
        }.build()
    }

    val Loop: ImageVector by lazy {
        ImageVector.Builder("Loop", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 2f); lineTo(21f, 6f); lineTo(17f, 10f)
                moveTo(3f, 11f); verticalLineTo(9f); curveTo(3f, 7.34f, 4.34f, 6f, 6f, 6f); horizontalLineTo(21f)
                moveTo(7f, 22f); lineTo(3f, 18f); lineTo(7f, 14f)
                moveTo(21f, 13f); verticalLineTo(15f); curveTo(21f, 16.66f, 19.66f, 18f, 18f, 18f); horizontalLineTo(3f)
            }
        }.build()
    }

    val Scissors: ImageVector by lazy {
        ImageVector.Builder("Scissors", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f); curveTo(7.66f, 9f, 9f, 7.66f, 9f, 6f); curveTo(9f, 4.34f, 7.66f, 3f, 6f, 3f)
                curveTo(4.34f, 3f, 3f, 4.34f, 3f, 6f); curveTo(3f, 7.66f, 4.34f, 9f, 6f, 9f); close()
                moveTo(6f, 21f); curveTo(7.66f, 21f, 9f, 19.66f, 9f, 18f); curveTo(9f, 16.34f, 7.66f, 15f, 6f, 15f)
                curveTo(4.34f, 15f, 3f, 16.34f, 3f, 18f); curveTo(3f, 19.66f, 4.34f, 21f, 6f, 21f); close()
                moveTo(20f, 4f); lineTo(8.12f, 15.88f)
                moveTo(14.47f, 14.48f); lineTo(20f, 20f)
                moveTo(8.12f, 8.12f); lineTo(12f, 12f)
            }
        }.build()
    }

    val Bell: ImageVector by lazy {
        ImageVector.Builder("Bell", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18f, 8f)
                curveTo(18f, 4.69f, 15.31f, 2f, 12f, 2f)
                reflectiveCurveTo(6f, 4.69f, 6f, 8f)
                curveTo(6f, 15f, 3f, 17f, 3f, 17f)
                horizontalLineTo(21f)
                reflectiveCurveTo(18f, 15f, 18f, 8f)
                close()
                moveTo(13.73f, 21f)
                curveTo(13.38f, 21.6f, 12.74f, 22f, 12f, 22f)
                reflectiveCurveTo(10.62f, 21.6f, 10.27f, 21f)
            }
        }.build()
    }

    val ZoomIn: ImageVector by lazy {
        ImageVector.Builder("ZoomIn", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(11f, 4f)
                curveTo(14.87f, 4f, 18f, 7.13f, 18f, 11f)
                reflectiveCurveTo(14.87f, 18f, 11f, 18f)
                reflectiveCurveTo(4f, 14.87f, 4f, 11f)
                reflectiveCurveTo(7.13f, 4f, 11f, 4f)
                close()
                moveTo(21f, 21f); lineTo(16.2f, 16.2f)
                moveTo(11f, 8f); verticalLineTo(14f)
                moveTo(8f, 11f); horizontalLineTo(14f)
            }
        }.build()
    }

    val ZoomOut: ImageVector by lazy {
        ImageVector.Builder("ZoomOut", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(11f, 4f)
                curveTo(14.87f, 4f, 18f, 7.13f, 18f, 11f)
                reflectiveCurveTo(14.87f, 18f, 11f, 18f)
                reflectiveCurveTo(4f, 14.87f, 4f, 11f)
                reflectiveCurveTo(7.13f, 4f, 11f, 4f)
                close()
                moveTo(21f, 21f); lineTo(16.2f, 16.2f)
                moveTo(8f, 11f); horizontalLineTo(14f)
            }
        }.build()
    }

    val CheckCircle: ImageVector by lazy {
        ImageVector.Builder("CheckCircle", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(22f, 11.08f)
                verticalLineTo(12f)
                curveTo(21.99f, 17.52f, 17.51f, 22f, 12f, 22f)
                curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
                reflectiveCurveTo(6.48f, 2f, 12f, 2f)
                curveTo(13.48f, 2f, 14.91f, 2.32f, 16.2f, 2.91f)
                moveTo(22f, 4f); lineTo(12f, 14.01f); lineTo(9f, 11.01f)
            }
        }.build()
    }

    val ShieldCheck: ImageVector by lazy {
        ImageVector.Builder("ShieldCheck", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 22f)
                reflectiveCurveTo(20f, 18f, 20f, 12f)
                verticalLineTo(5f)
                lineTo(12f, 2f)
                lineTo(4f, 5f)
                verticalLineTo(12f)
                curveTo(4f, 18f, 12f, 22f, 12f, 22f)
                close()
                moveTo(9f, 12f); lineTo(11f, 14f); lineTo(15f, 10f)
            }
        }.build()
    }

    val Waveform: ImageVector by lazy {
        ImageVector.Builder("Waveform", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 10f); verticalLineTo(14f)
                moveTo(8f, 6f); verticalLineTo(18f)
                moveTo(12f, 3f); verticalLineTo(21f)
                moveTo(16f, 7f); verticalLineTo(17f)
                moveTo(20f, 10f); verticalLineTo(14f)
            }
        }.build()
    }
}
