package com.andon0v.opentorque.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AutomotiveIcons {

    val Dashboard: ImageVector by lazy {
        ImageVector.Builder(
            name = "Dashboard",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Outer gauge arc
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.93f, 18.07f)
                arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.07f, 18.07f)
            }
            // Needle
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 14f)
                lineTo(16f, 9.5f)
            }
            // Center hub
            path(fill = SolidColor(Color.Black)) {
                moveTo(10.5f, 14f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 13.5f, 14f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10.5f, 14f)
                close()
            }
            // Tick marks
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 5.5f)
                lineTo(12f, 7f)
                moveTo(6.2f, 12f)
                lineTo(7.7f, 12f)
                moveTo(16.3f, 12f)
                lineTo(17.8f, 12f)
            }
        }.build()
    }

    val Warning: ImageVector by lazy {
        ImageVector.Builder(
            name = "Warning",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.29f, 3.86f)
                lineTo(1.82f, 18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 3.53f, 21f)
                lineTo(20.47f, 21f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 22.18f, 18f)
                lineTo(13.71f, 3.86f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 10.29f, 3.86f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 9f)
                lineTo(12f, 13.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(10.9f, 17f)
                arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 13.1f, 17f)
                arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10.9f, 17f)
                close()
            }
        }.build()
    }

    val CheckCircle: ImageVector by lazy {
        ImageVector.Builder(
            name = "CheckCircle",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 12f)
                arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 21f, 12f)
                arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 3f, 12f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.5f, 12.2f)
                lineTo(11f, 14.7f)
                lineTo(15.8f, 9.6f)
            }
        }.build()
    }

    val Scan: ImageVector by lazy {
        ImageVector.Builder(
            name = "Scan",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 8f)
                lineTo(4f, 5.5f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5.5f, 4f)
                lineTo(8f, 4f)

                moveTo(16f, 4f)
                lineTo(18.5f, 4f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20f, 5.5f)
                lineTo(20f, 8f)

                moveTo(20f, 16f)
                lineTo(20f, 18.5f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 18.5f, 20f)
                lineTo(16f, 20f)

                moveTo(8f, 20f)
                lineTo(5.5f, 20f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4f, 18.5f)
                lineTo(4f, 16f)

                moveTo(7f, 12f)
                lineTo(17f, 12f)
            }
        }.build()
    }

    val Clear: ImageVector by lazy {
        ImageVector.Builder(
            name = "Clear",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                lineTo(20f, 7f)
                moveTo(9f, 7f)
                lineTo(9f, 4.5f)
                lineTo(15f, 4.5f)
                lineTo(15f, 7f)
                moveTo(6f, 7f)
                lineTo(7f, 19.5f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, 8.5f, 21f)
                lineTo(15.5f, 21f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, 17f, 19.5f)
                lineTo(18f, 7f)
                moveTo(10f, 11f)
                lineTo(10f, 17f)
                moveTo(14f, 11f)
                lineTo(14f, 17f)
            }
        }.build()
    }

    val Bluetooth: ImageVector by lazy {
        ImageVector.Builder(
            name = "Bluetooth",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 7.5f)
                lineTo(17.5f, 16.5f)
                lineTo(12f, 21f)
                lineTo(12f, 3f)
                lineTo(17.5f, 7.5f)
                lineTo(6.5f, 16.5f)
            }
        }.build()
    }

    val Refresh: ImageVector by lazy {
        ImageVector.Builder(
            name = "Refresh",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 12f)
                arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 17.66f, 6.34f)
                moveTo(20f, 4f)
                lineTo(20f, 8f)
                lineTo(16f, 8f)
            }
        }.build()
    }

    val Simulator: ImageVector by lazy {
        ImageVector.Builder(
            name = "Simulator",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 7f)
                lineTo(17f, 7f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19f, 9f)
                lineTo(19f, 15f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 17f, 17f)
                lineTo(7f, 17f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 15f)
                lineTo(5f, 9f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 7f, 7f)
                close()
                moveTo(9f, 4f)
                lineTo(9f, 7f)
                moveTo(15f, 4f)
                lineTo(15f, 7f)
                moveTo(9f, 17f)
                lineTo(9f, 20f)
                moveTo(15f, 17f)
                lineTo(15f, 20f)
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "Settings",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 12f)
                arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15f, 12f)
                arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 9f, 12f)
                close()
                moveTo(12f, 2.5f)
                lineTo(12f, 5.2f)
                moveTo(12f, 18.8f)
                lineTo(12f, 21.5f)
                moveTo(2.5f, 12f)
                lineTo(5.2f, 12f)
                moveTo(18.8f, 12f)
                lineTo(21.5f, 12f)
                moveTo(5.3f, 5.3f)
                lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f)
                lineTo(18.7f, 18.7f)
                moveTo(18.7f, 5.3f)
                lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f)
                lineTo(5.3f, 18.7f)
            }
        }.build()
    }

    val Terminal: ImageVector by lazy {
        ImageVector.Builder(
            name = "Terminal",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 6f, 4f)
                lineTo(18f, 4f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20f, 6f)
                lineTo(20f, 18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 18f, 20f)
                lineTo(6f, 20f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4f, 18f)
                close()
                moveTo(8f, 10f)
                lineTo(11f, 12.5f)
                lineTo(8f, 15f)
                moveTo(13f, 15f)
                lineTo(16.5f, 15f)
            }
        }.build()
    }

    val Copy: ImageVector by lazy {
        ImageVector.Builder(
            name = "Copy",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 9f)
                lineTo(18f, 9f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20f, 11f)
                lineTo(20f, 19f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 18f, 21f)
                lineTo(11f, 21f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 9f, 19f)
                close()
                moveTo(6f, 15f)
                lineTo(5f, 15f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 3f, 13f)
                lineTo(3f, 5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 3f)
                lineTo(13f, 3f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 15f, 5f)
                lineTo(15f, 6f)
            }
        }.build()
    }

    val Share: ImageVector by lazy {
        ImageVector.Builder(
            name = "Share",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 6f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 20f, 6f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16f, 6f)
                close()
                moveTo(4f, 12f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 8f, 12f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 4f, 12f)
                close()
                moveTo(16f, 18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 20f, 18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16f, 18f)
                close()
                moveTo(7.8f, 11f)
                lineTo(16.2f, 7f)
                moveTo(7.8f, 13f)
                lineTo(16.2f, 17f)
            }
        }.build()
    }

    val Folder: ImageVector by lazy {
        ImageVector.Builder(
            name = "Folder",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 5f)
                lineTo(9.5f, 5f)
                lineTo(11.5f, 7.5f)
                lineTo(19f, 7.5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 21f, 9.5f)
                lineTo(21f, 17.5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19f, 19.5f)
                lineTo(5f, 19.5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 3f, 17.5f)
                close()
            }
        }.build()
    }

    val FreezeFrame: ImageVector by lazy {
        ImageVector.Builder(
            name = "FreezeFrame",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 21f)
                moveTo(3f, 12f)
                lineTo(21f, 12f)
                moveTo(5.6f, 5.6f)
                lineTo(18.4f, 18.4f)
                moveTo(18.4f, 5.6f)
                lineTo(5.6f, 18.4f)
            }
        }.build()
    }

    val Wifi: ImageVector by lazy {
        ImageVector.Builder(
            name = "Wifi",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(2.5f, 9.5f)
                quadTo(12f, 2.5f, 21.5f, 9.5f)
                moveTo(6f, 13f)
                quadTo(12f, 8.2f, 18f, 13f)
                moveTo(9.5f, 16.5f)
                quadTo(12f, 14.3f, 14.5f, 16.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 18.5f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 21.5f)
                arcTo(1.5f, 1.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 18.5f)
                close()
            }
        }.build()
    }

    val Usb: ImageVector by lazy {
        ImageVector.Builder(
            name = "Usb",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 19f)
                moveTo(9.5f, 5.5f)
                lineTo(12f, 3f)
                lineTo(14.5f, 5.5f)
                moveTo(12f, 15f)
                lineTo(7f, 12f)
                lineTo(7f, 9.5f)
                moveTo(12f, 12.5f)
                lineTo(17f, 9.5f)
                lineTo(17f, 7.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 18.5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 22.5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 18.5f)
                close()
            }
        }.build()
    }

    val Timer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Timer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 2.5f)
                lineTo(15f, 2.5f)
                moveTo(12f, 6f)
                arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12.01f, 6f)
                close()
                moveTo(12f, 13.5f)
                lineTo(15.5f, 10f)
            }
        }.build()
    }

    /**
     * Universal multi-transport connection hub icon (representing Bluetooth, Wi-Fi, USB OTG & Simulator)
     * for the main Connection navigation tab without pulling in `material-icons-extended`.
     */
    val ConnectionHub: ImageVector by lazy {
        ImageVector.Builder(
            name = "ConnectionHub",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Spokes connecting the central adapter hub to three peripheral transport nodes
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 9f)
                lineTo(12f, 5.5f)
                moveTo(9.4f, 13.5f)
                lineTo(6.2f, 16.5f)
                moveTo(14.6f, 13.5f)
                lineTo(17.8f, 16.5f)
            }
            // Central hub circle + 3 transport nodes
            path(fill = SolidColor(Color.Black)) {
                // Center node (r=3 at 12,12)
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 15f)
                arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 9f)
                close()
                // Top node (r=2.2 at 12,4.2)
                moveTo(12f, 2f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 6.4f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 2f)
                close()
                // Bottom-left node (r=2.2 at 5,18)
                moveTo(5f, 15.8f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 5f, 20.2f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 5f, 15.8f)
                close()
                // Bottom-right node (r=2.2 at 19,18)
                moveTo(19f, 15.8f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 19f, 20.2f)
                arcTo(2.2f, 2.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 19f, 15.8f)
                close()
            }
        }.build()
    }
}
