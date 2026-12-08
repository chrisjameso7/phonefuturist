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
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.phonefuturist.labs.R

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

/** Inter for the interface, IBM Plex Mono for numbers and labels (both SIL OFL, see Licences). */
val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_bold, FontWeight.ExtraBold),
)
val PlexMono = FontFamily(
    Font(R.font.plex_mono_regular, FontWeight.Normal),
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_medium, FontWeight.SemiBold),
)

private val PfType = Typography().let { base ->
    fun TextStyle.inter(size: Int? = null, weight: FontWeight? = null, tracking: Double? = null) = copy(
        fontFamily = InterFamily,
        fontSize = size?.sp ?: fontSize,
        fontWeight = weight ?: fontWeight,
        letterSpacing = tracking?.sp ?: letterSpacing,
    )
    Typography(
        displayLarge = base.displayLarge.inter(weight = FontWeight.Bold, tracking = -1.0),
        displayMedium = base.displayMedium.inter(weight = FontWeight.Bold, tracking = -0.8),
        displaySmall = base.displaySmall.inter(weight = FontWeight.Bold, tracking = -0.5),
        headlineLarge = base.headlineLarge.inter(30, FontWeight.Bold, -0.6),
        headlineMedium = base.headlineMedium.inter(26, FontWeight.Bold, -0.4),
        headlineSmall = base.headlineSmall.inter(22, FontWeight.Bold, -0.3),
        titleLarge = base.titleLarge.inter(20, FontWeight.SemiBold, -0.2),
        titleMedium = base.titleMedium.inter(17, FontWeight.SemiBold, -0.1),
        titleSmall = base.titleSmall.inter(15, FontWeight.SemiBold, 0.0),
        bodyLarge = base.bodyLarge.inter(17, tracking = -0.1),
        bodyMedium = base.bodyMedium.inter(15, tracking = 0.0),
        bodySmall = base.bodySmall.inter(13, tracking = 0.0),
        labelLarge = base.labelLarge.inter(15, FontWeight.SemiBold, 0.0),
        labelMedium = base.labelMedium.inter(13, FontWeight.Medium, 0.0),
        labelSmall = base.labelSmall.inter(12, FontWeight.Medium, 0.0),
    )
}

@Composable
fun PfTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = PfShapes, typography = PfType, content = content)
}
