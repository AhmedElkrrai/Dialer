package com.elkrrai.dialer.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Outline icons matching the approved mockup. */
object Icons {
    val Phone = icon("M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2")
    val Outgoing = icon("M7 17L17 7M9 7h8v8")
    val Incoming = icon("M17 7L7 17M15 17H7V9")
    val Message = icon("M4 5h16v11H9l-5 4z")
    val WhatsApp = icon(
        "M3.5 20.5l1.2-4.3a8.5 8.5 0 1 1 3.1 3.1z" +
            "M9 8.5c0 3.5 3 6.5 6.5 6.5l1-1.5-2.2-1.1-.9 1c-1.3-.5-2.3-1.5-2.8-2.8l1-.9-1.1-2.2z"
    )
    val User = icon("M8 8a4 4 0 1 0 8 0a4 4 0 1 0-8 0M4 21c1-5 15-5 16 0")
    val Search = icon("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0-13 0M16 16l4.5 4.5")
    val Plus = icon("M12 5v14M5 12h14")
    val Tag = icon("M4 4h8l8 8-8 8-8-8zM8.5 8.5h.01")
    val Select = icon("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M8 12l3 3 5-6")
    val Pencil = icon("M4 20l1-4L16 5l3 3L8 19zM14 7l3 3")
    val Trash = icon("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13")
    val Back = icon("M15 5l-7 7 7 7")
    val Close = icon("M6 6l12 12M18 6L6 18")
    val Ban = icon("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M6 6l12 12")
    val Check = icon("M4 12.5l5 5L20 6.5")
    val Bell = icon("M6 17V11a6 6 0 0 1 12 0v6l1.5 1.5h-15zM10 21h4")
    val MicOff = icon("M9 6a3 3 0 0 1 6 0v5a3 3 0 0 1-6 0zM6 11a6 6 0 0 0 12 0M12 17v4M4 4l16 16")
    val Speaker = icon("M4 9v6h4l5 4V5L8 9zM17 9a4 4 0 0 1 0 6M19.5 6.5a8 8 0 0 1 0 11")
    val Bluetooth = icon("M7 8l10 8-5 4V4l5 4-10 8")
    val Pause = icon("M9 5v14M15 5v14")
    val Keypad = icon("M6 5h.01M12 5h.01M18 5h.01M6 11h.01M12 11h.01M18 11h.01M6 17h.01M12 17h.01M18 17h.01", 3.5f)
    val Backspace = icon("M9 5h12v14H9l-6-7zM12 9l6 6M18 9l-6 6")
    val Copy = icon("M9 9h11v11H9zM5 15H4V4h11v1")
    val Paste = icon("M8 5H5v16h14V5h-3M9 3h6v4H9z")
    val Moon = solidIcon("M12.3 2a10 10 0 1 0 9.7 12.6A8 8 0 0 1 12.3 2z")
    val Sun: ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes("M7 12a5 5 0 1 0 10 0a5 5 0 1 0-10 0z"), fill = SolidColor(Color.White))
            .addPath(
                pathData = addPathNodes(
                    "M12 2v2.5M12 19.5V22M2 12h2.5M19.5 12H22M4.9 4.9l1.8 1.8M17.3 17.3l1.8 1.8" +
                        "M19.1 4.9l-1.8 1.8M6.7 17.3l-1.8 1.8",
                ),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
            )
            .build()
    val Clock = icon("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 7v5l3 2")
    val Users = icon("M5.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0M2.5 20c1-5 12-5 13 0M16 5a3.5 3.5 0 0 1 0 6.5M18 15c2 .7 3.3 2.3 3.5 5")
    val Star = icon("M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1-5.4-2.9-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z")

    private fun solidIcon(path: String): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.White))
            .build()

    private fun icon(path: String, width: Float = 1.9f): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.White),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
