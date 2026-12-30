package com.yashpandit.eventradar.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Crisp 24dp monochrome vector icons not bundled in material-icons-core. */
object RadarIcons {

    val Ticket: ImageVector by lazy {
        ImageVector.Builder("Ticket", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 8.5f)
                lineTo(3f, 7f)
                curveTo(3f, 5.9f, 3.9f, 5f, 5f, 5f)
                lineTo(19f, 5f)
                curveTo(20.1f, 5f, 21f, 5.9f, 21f, 7f)
                lineTo(21f, 8.5f)
                curveTo(19.3f, 8.5f, 18f, 9.8f, 18f, 12f)
                curveTo(18f, 14.2f, 19.3f, 15.5f, 21f, 15.5f)
                lineTo(21f, 17f)
                curveTo(21f, 18.1f, 20.1f, 19f, 19f, 19f)
                lineTo(5f, 19f)
                curveTo(3.9f, 19f, 3f, 18.1f, 3f, 17f)
                lineTo(3f, 15.5f)
                curveTo(4.7f, 15.5f, 6f, 14.2f, 6f, 12f)
                curveTo(6f, 9.8f, 4.7f, 8.5f, 3f, 8.5f)
                close()
                moveTo(13f, 8f)
                lineTo(13f, 10f)
                moveTo(13f, 12f)
                lineTo(13f, 14f)
                moveTo(13f, 16f)
                lineTo(13f, 16.5f)
            }
        }.build()
    }

    val Briefcase: ImageVector by lazy {
        ImageVector.Builder("Briefcase", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 9f)
                curveTo(3.45f, 9f, 3f, 9.45f, 3f, 10f)
                lineTo(3f, 18f)
                curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f)
                lineTo(19f, 20f)
                curveTo(20.1f, 20f, 21f, 19.1f, 21f, 18f)
                lineTo(21f, 10f)
                curveTo(21f, 9.45f, 20.55f, 9f, 20f, 9f)
                close()
                moveTo(9f, 9f)
                lineTo(9f, 6.5f)
                curveTo(9f, 5.67f, 9.67f, 5f, 10.5f, 5f)
                lineTo(13.5f, 5f)
                curveTo(14.33f, 5f, 15f, 5.67f, 15f, 6.5f)
                lineTo(15f, 9f)
                moveTo(3f, 13.5f)
                lineTo(21f, 13.5f)
            }
        }.build()
    }

    val Clock: ImageVector by lazy {
        ImageVector.Builder("Clock", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
                curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
                curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
                curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
                close()
                moveTo(12f, 7f)
                lineTo(12f, 12f)
                lineTo(15.5f, 14f)
            }
        }.build()
    }

    val Alert: ImageVector by lazy {
        ImageVector.Builder("Alert", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                lineTo(21f, 19.5f)
                lineTo(3f, 19.5f)
                close()
                moveTo(12f, 9.5f)
                lineTo(12f, 13.5f)
                moveTo(12f, 16.5f)
                lineTo(12f, 16.8f)
            }
        }.build()
    }

    val CloudOff: ImageVector by lazy {
        ImageVector.Builder("CloudOff", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 18f)
                lineTo(17.5f, 18f)
                curveTo(19.43f, 18f, 21f, 16.43f, 21f, 14.5f)
                curveTo(21f, 12.74f, 19.7f, 11.29f, 18f, 11.04f)
                curveTo(17.75f, 7.65f, 14.92f, 5f, 11.5f, 5f)
                curveTo(9.82f, 5f, 8.29f, 5.63f, 7.14f, 6.67f)
                moveTo(3f, 3f)
                lineTo(21f, 21f)
                moveTo(5.6f, 10.6f)
                curveTo(4.1f, 11.05f, 3f, 12.45f, 3f, 14.1f)
                curveTo(3f, 16.25f, 4.57f, 18f, 6.5f, 18f)
            }
        }.build()
    }
}
