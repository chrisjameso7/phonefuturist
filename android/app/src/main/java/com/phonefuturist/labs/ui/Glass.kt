package com.phonefuturist.labs.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.cos
import kotlin.math.sin

/**
 * Live blur. Haze blurs whatever is drawn behind an element in real time (RenderEffect on
 * Android 12+, a frosted tint on older versions). Used for the floating nav and hero cards.
 */

/** Slowly drifting colour light, meant to sit behind frosted glass. */
@Composable
fun Aurora(modifier: Modifier = Modifier, colors: List<Color> = auroraColors()) {
    val t by rememberInfiniteTransition(label = "aurora").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Canvas(modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        val r = size.maxDimension * 0.55f
        colors.forEachIndexed { i, c ->
            val phase = t + i * 2.1f
            val center = Offset(
                size.width * (0.5f + 0.38f * cos(phase * (1 + i * 0.3f))),
                size.height * (0.5f + 0.42f * sin(phase * (1.2f - i * 0.2f))),
            )
            drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center, r), r, center)
        }
    }
}

@Composable
fun auroraColors(): List<Color> = with(MaterialTheme.colorScheme) {
    listOf(primary.copy(alpha = 0.55f), tertiary.copy(alpha = 0.45f), secondary.copy(alpha = 0.4f))
}

/** A card of frosted glass over drifting colour. Content sits on the glass. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassHero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (com.phonefuturist.labs.ui.liquid.LiquidGlassSupported) {
        // Android 13+: real Liquid Glass that refracts the drifting aurora behind it.
        com.phonefuturist.labs.ui.liquid.LiquidHero(modifier, background = { m -> Aurora(m) }, content = content)
        return
    }
    val state = remember { HazeState() }
    val shape = RoundedCornerShape(28.dp)
    Box(modifier.clip(shape).border(1.dp, Color.White.copy(alpha = 0.10f), shape)) {
        Aurora(Modifier.matchParentSize().haze(state))
        Column(
            Modifier.fillMaxWidth()
                .hazeChild(state, HazeMaterials.thin(MaterialTheme.colorScheme.surfaceContainer))
                .padding(20.dp),
            content = content,
        )
    }
}

/** Frosted material for bars that float over scrolling content. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun Modifier.frosted(state: HazeState): Modifier =
    this.hazeChild(state, HazeMaterials.ultraThin(MaterialTheme.colorScheme.surfaceContainerHigh))
