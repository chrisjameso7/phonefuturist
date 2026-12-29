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

// Instrument tokens (Dec 2026): neutral greys, one PF blue accent, hairlines instead of shadows,
// no gradients. Numbers in IBM Plex Mono, everything else in Inter.
private val Blue = Color(0xFF128FFF)

private val Dark = darkColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFF0B2A4A), onPrimaryContainer = Color(0xFFCFE6FF),
    secondary = Blue, onSecondary = Color.White,
    tertiary = Color(0xFF8A8A90),
    background = Color(0xFF0A0A0B), onBackground = Color(0xFFF2F2F3),
    surface = Color(0xFF0A0A0B), onSurface = Color(0xFFF2F2F3),
    surfaceContainerLowest = Color(0xFF070708),
    surfaceContainerLow = Color(0xFF101012),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1B1B1E),
    surfaceContainerHighest = Color(0xFF232326),
    onSurfaceVariant = Color(0xFFA3A3AA),
    outline = Color(0xFF26262A), outlineVariant = Color(0xFF1B1B1E),
    error = Color(0xFFF2555A),
)

private val Light = lightColorScheme(
    primary = Color(0xFF075BCF), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF), onPrimaryContainer = Color(0xFF06345F),
    secondary = Color(0xFF075BCF), onSecondary = Color.White,
    tertiary = Color(0xFF6B6B72),
    background = Color(0xFFF4F4F5), onBackground = Color(0xFF111113),
    surface = Color(0xFFF4F4F5), onSurface = Color(0xFF111113),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEDEDEF),
    surfaceContainerHighest = Color(0xFFE3E3E6),
    onSurfaceVariant = Color(0xFF6B6B72),
    outline = Color(0xFFE1E1E4), outlineVariant = Color(0xFFEDEDEF),
    error = Color(0xFFD93A40),
)

@Immutable
data class PfExtras(val good: Color, val warn: Color, val bad: Color)

val LocalPfExtras = staticCompositionLocalOf { PfExtras(Color(0xFF128FFF), Color(0xFFF5B94A), Color(0xFFF2555A)) }

private val PfShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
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
        headlineLarge = base.headlineLarge.inter(22, FontWeight.SemiBold, -0.4),
        headlineMedium = base.headlineMedium.inter(22, FontWeight.SemiBold, -0.4),
        headlineSmall = base.headlineSmall.inter(20, FontWeight.SemiBold, -0.3),
        titleLarge = base.titleLarge.inter(18, FontWeight.SemiBold, -0.2),
        titleMedium = base.titleMedium.inter(16, FontWeight.SemiBold, -0.1),
        titleSmall = base.titleSmall.inter(15, FontWeight.SemiBold, 0.0),
        bodyLarge = base.bodyLarge.inter(16, tracking = -0.1),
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
