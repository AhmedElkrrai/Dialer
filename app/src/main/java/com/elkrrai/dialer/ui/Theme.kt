package com.elkrrai.dialer.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF070914)
val Ink = Color(0xFFF2F4FF)
val Dim = Color(0xFF8A91B8)
val Cyan = Color(0xFF2EE6FF)
val Magenta = Color(0xFFFF3DAE)
val Violet = Color(0xFF8B5CFF)
/** Quiet hours. */
val Moon = Color(0xFFB39BFF)
val OnMoon = Color(0xFF0B0620)
val Amber = Color(0xFFFFB020)
/** Call notes. */
val NoteYellow = Color(0xFFFFD66B)
val OnNote = Color(0xFF1B1200)
val Green = Color(0xFF2DFFA0)
val Red = Color(0xFFFF4565)
val OnBright = Color(0xFF04140E)
val Glass = Color(0x12FFFFFF)
val GlassEdge = Color(0x1AFFFFFF)

val GoBrush = Brush.horizontalGradient(listOf(Green, Cyan))
val StopBrush = Brush.horizontalGradient(listOf(Red, Color(0xFFFF2D87)))
val AvatarColors = listOf(Cyan, Color(0xFF2457FF))

@Composable
fun DialerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Cyan, background = Bg, surface = Bg, onSurface = Ink),
    ) {
        CompositionLocalProvider(LocalContentColor provides Ink, content = content)
    }
}
