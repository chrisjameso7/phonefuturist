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
import androidx.compose.foundation.layout.Arrangement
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

/** Instrument look: a flat surface. Kept under the old name so existing screens need no change. */
@Composable
fun Aurora(modifier: Modifier = Modifier, colors: List<Color> = emptyList()) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer))
}

/** The lead card on a screen: a flat surface with generous padding. No glow, no gradient. */
@Composable
fun GlassHero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Frosted material for bars that float over scrolling content. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun Modifier.frosted(state: HazeState): Modifier =
    this.hazeChild(state, HazeMaterials.ultraThin(MaterialTheme.colorScheme.surfaceContainerHigh))
