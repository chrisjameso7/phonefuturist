package com.phonefuturist.labs.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Palette from the PF Labs design canvas.
private val Blue = Color(0xFF1E7BFF)
private val Cyan = Color(0xFF3FB8FF)

private val Dark = darkColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFF12294A), onPrimaryContainer = Color(0xFFA9C8F5),
    secondary = Cyan, onSecondary = Color(0xFF00131F),
    background = Color(0xFF0E1316), onBackground = Color(0xFFEEF3F6),
    surface = Color(0xFF0E1316), onSurface = Color(0xFFEEF3F6),
    surfaceContainerLowest = Color(0xFF0B0F12),
    surfaceContainerLow = Color(0xFF12181B),
    surfaceContainer = Color(0xFF161D21),
    surfaceContainerHigh = Color(0xFF1C252B),
    surfaceContainerHighest = Color(0xFF263038),
    onSurfaceVariant = Color(0xFF8C9AA4),
    outline = Color(0xFF263038), outlineVariant = Color(0xFF1C252B),
    error = Color(0xFFF2555A),
)

private val Light = lightColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FB), onPrimaryContainer = Color(0xFF0B3A7A),
    secondary = Color(0xFF0A86C8), onSecondary = Color.White,
    background = Color(0xFFF4F7F9), onBackground = Color(0xFF0E1316),
    surface = Color(0xFFF4F7F9), onSurface = Color(0xFF0E1316),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FBFC),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE9EEF2),
    surfaceContainerHighest = Color(0xFFDCE3E8),
    onSurfaceVariant = Color(0xFF5B6873),
    outline = Color(0xFFD5DDE3), outlineVariant = Color(0xFFE9EEF2),
    error = Color(0xFFD93A40),
)

@Immutable
data class PfExtras(val good: Color, val warn: Color, val bad: Color)

val LocalPfExtras = staticCompositionLocalOf { PfExtras(Color(0xFF4ED6A0), Color(0xFFF5B94A), Color(0xFFF2555A)) }

private val PfShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PfTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = PfShapes, content = content)
}
