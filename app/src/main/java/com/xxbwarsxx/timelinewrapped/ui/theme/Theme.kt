package com.xxbwarsxx.timelinewrapped.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WrappedColors = darkColorScheme(
    primary = Color(0xFFB7A5FF),
    onPrimary = Color(0xFF24105E),
    secondary = Color(0xFF8EE6D1),
    onSecondary = Color(0xFF00382F),
    tertiary = Color(0xFFFFC58C),
    background = Color(0xFF090A12),
    onBackground = Color(0xFFF4F1FF),
    surface = Color(0xFF121420),
    onSurface = Color(0xFFF4F1FF),
    surfaceVariant = Color(0xFF202234),
    onSurfaceVariant = Color(0xFFC1C2D3),
    error = Color(0xFFFF8A91)
)

@Composable
fun TimelineWrappedTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WrappedColors, content = content)
}
