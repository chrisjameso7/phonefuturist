package com.phonefuturist.labs.ui.liquid

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/** Real Liquid Glass (lens refraction) needs RuntimeShader, Android 13+. Older phones keep the frosted blur. */
val LiquidGlassAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** On when the phone can do it and the user picked Liquid Glass in Settings; otherwise the live blur. */
val LiquidGlassSupported: Boolean
    get() = LiquidGlassAvailable && com.phonefuturist.labs.settings.AppSettings.glassStyle == com.phonefuturist.labs.settings.GlassStyle.Liquid

/** The backdrop a glass element inside a [LiquidHero] can refract. Null outside one or on old Android. */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** PF Liquid Glass fill: rgba(22,27,36,0.62) on dark, a light veil on light. */
@Composable
fun glassFill(): Color =
    if (MaterialTheme.colorScheme.background.red < 0.5f) Color(0xFF161B24).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.55f)

/**
 * A glass card that bends the moving colour behind it. Edges refract (lens), the surface
 * saturates what's behind (vibrancy), and a press squashes it and lights up where the finger is.
 */
@Composable
fun LiquidHero(
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.(Modifier) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { InteractiveHighlight(animationScope = scope) }
    val fill = glassFill()
    Box(modifier) {
        background(Modifier.matchParentSize().clip(RoundedCornerShape(28.dp)).layerBackdrop(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxWidth()
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { RoundedCornerShape(28.dp) },
                        highlight = { com.kyant.backdrop.highlight.Highlight.Default.copy(alpha = 0.2f) },
                        effects = {
                            vibrancy()
                            blur(14.dp.toPx())
                            lens(20.dp.toPx(), 36.dp.toPx(), depthEffect = true)
                        },
                        layerBlock = {
                            val s = lerp(1f, 1f + 6.dp.toPx() / size.height, highlight.pressProgress)
                            scaleX = s; scaleY = s
                        },
                        onDrawSurface = { drawRect(fill) },
                    )
                    .then(highlight.modifier)
                    .then(highlight.gestureModifier)
                    .padding(20.dp),
                content = content,
            )
        }
    }
}

/** The floating menu's pill as Liquid Glass: it bends the page scrolling under it. */
@Composable
fun liquidBar(backdrop: Backdrop): Modifier {
    val fill = glassFill()
    return Modifier.drawBackdrop(
        backdrop = backdrop,
        shape = { androidx.compose.foundation.shape.CircleShape },
        effects = { vibrancy(); blur(8.dp.toPx()); lens(20.dp.toPx(), 20.dp.toPx()) },
        onDrawSurface = { drawRect(fill) },
    )
}

/** Primary action as a liquid button when it sits on glass; a normal button otherwise. */
@Composable
fun PfLiquidButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    val backdrop = LocalGlassBackdrop.current
    if (backdrop == null || !LiquidGlassSupported) { fallback(); return }
    LiquidButton(onClick = onClick, backdrop = backdrop, modifier = modifier, tint = MaterialTheme.colorScheme.primary) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}
