package com.phonefuturist.labs.ui.liquid

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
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
    // Clip to the card so the aurora never shows as a square behind it (same as the blur version).
    val shape = RoundedCornerShape(28.dp)
    Box(modifier.clip(shape).border(1.dp, Color.White.copy(alpha = 0.10f), shape)) {
        background(Modifier.matchParentSize().layerBackdrop(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxWidth()
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(14.dp.toPx())
                            lens(16.dp.toPx(), 36.dp.toPx(), depthEffect = true)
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

/** The floating tab bar as Liquid Glass: drag the selection like a drop of water between tabs. */
data class LiquidTab(val label: String, val icon: ImageVector)

@Composable
fun LiquidTabBar(
    backdrop: Backdrop,
    tabs: List<LiquidTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The tab bar watches the selection through snapshot state, so hand it one stable lambda
    // that reads state; a fresh lambda per recomposition would reset its drag animation.
    val selectedState = androidx.compose.runtime.rememberUpdatedState(selected)
    val readSelected = remember { { selectedState.value } }
    LiquidBottomTabs(
        selectedTabIndex = readSelected,
        onTabSelected = onSelect,
        backdrop = backdrop,
        tabsCount = tabs.size,
        modifier = modifier,
    ) {
        tabs.forEachIndexed { i, t ->
            LiquidBottomTab(onClick = { onSelect(i) }) {
                Icon(t.icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
                Text(com.phonefuturist.labs.i18n.I18n.t(t.label), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            }
        }
    }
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
