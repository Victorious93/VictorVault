package com.victorious.vault.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Green = Color(0xFF00E676)
private val Bg = Color(0xFF0B0F0C)
private val Surface = Color(0xFF131A15)

private val colors = darkColorScheme(
    primary = Green,
    onPrimary = Color(0xFF00210E),
    secondary = Color(0xFF7CDBA0),
    background = Bg,
    onBackground = Color(0xFFDDE6DF),
    surface = Surface,
    onSurface = Color(0xFFDDE6DF),
    surfaceVariant = Color(0xFF1C251F),
    onSurfaceVariant = Color(0xFFB4C2B8),
    error = Color(0xFFFF6E6E),
)

private val typography = Typography(
    headlineSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
)

@Composable
fun VictorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
