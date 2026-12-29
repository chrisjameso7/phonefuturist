package com.phonefuturist.labs.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.ui.theme.LocalPfExtras

/** Set by PfApp while a screen is open on top of a tab; PageHeader shows a back button when it's there. */
val LocalBack = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Screen title row: round back button, bold title, and a mono tag or step label on the right. */
@Composable
fun PageHeader(title: String, modifier: Modifier = Modifier, tag: String? = null, step: String? = null, parent: String? = null, onBack: (() -> Unit)? = null) {
    val back = onBack ?: LocalBack.current
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (back != null) Box(
            Modifier.padding(start = 0.dp).size(44.dp).clip(CircleShape).clickable(onClick = back), contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, I18n.t("Back"), Modifier.padding(start = 3.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurface) }
        if (parent != null) {
            Text(parent, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            androidx.compose.material3.Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(title, Modifier.weight(1f).padding(start = if (back == null) 4.dp else 0.dp), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (tag != null) Tag(tag)
        if (step != null) MonoCaps(step, color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
fun CircleButton(icon: ImageVector, description: String?, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, iconSize: Dp = 22.dp, iconOffset: Dp = 0.dp, filled: Color? = null) {
    Box(
        modifier.size(size).clip(CircleShape)
            .background(filled ?: MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, Modifier.padding(start = iconOffset).size(iconSize), tint = MaterialTheme.colorScheme.onSurface) }
}

/** Small quiet label: "Step 1 of 3". */
@Composable
fun MonoCaps(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, size: Int = 12) {
    androidx.compose.material3.Text(
        I18n.t(text), modifier, color = color, maxLines = 1,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = (size + 1).sp),
    )
}

/** Card with a hairline border. Content is laid out in a column. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), spacing: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().panelSurface().padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Full-width pill button. Primary is solid blue; secondary is a dark pill with a hairline border. */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "pill")
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        primary -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        primary -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier.height(48.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(bg)
            .then(if (!primary) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape) else Modifier)
            .clickable(enabled = enabled, interactionSource = press, indication = ripple(), onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two or three options in a dark track; the chosen one sits on a raised surface. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 60.dp) {
    Row(
        modifier.fillMaxWidth().height(minOf(height, 48.dp)).clip(PanelShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outline, PanelShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent, label = "seg")
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(bg).clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A choice row: name on the left, mono spec on the right; the chosen row is blue-tinted with a blue edge. */
@Composable
fun OptionRow(title: String, spec: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = PanelShape
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        androidx.compose.material3.Text(spec, style = Mono.copy(fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A setting that is on or off, with a switch so the state is never in doubt. The whole row is tappable. */
@Composable
fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = PanelShape
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), shape)
            .toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = null)
    }
}

data class Stat(val value: String, val label: String, val color: Color? = null)

/** Big mono numbers side by side, split by hairlines. Used under hero images and in results. */
@Composable
fun StatStrip(stats: List<Stat>, modifier: Modifier = Modifier, valueSize: Int = 30) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        stats.forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                androidx.compose.material3.Text(s.value, style = Mono.copy(fontSize = valueSize.sp), color = s.color ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text(s.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

/** Label on the left, value on the right, hairline between rows. */
@Composable
fun InfoRow(label: String, value: String, divider: Boolean = true, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column {
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The value sits at the edge and wraps before it squeezes the label.
            val style = if (value.firstOrNull()?.isDigit() == true) Mono.copy(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal) else MaterialTheme.typography.bodyMedium
            Text(value, Modifier.widthIn(max = 190.dp), style = style, color = valueColor, textAlign = TextAlign.End)
        }
    }
}

/** A checklist line: green tick when done, mono reading on the right. */
@Composable
fun CheckRow(label: String, value: String?, done: Boolean) {
    val good = LocalPfExtras.current.good
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (done) good.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = if (done) good else MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) androidx.compose.material3.Text(value, style = Mono.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Thin line chart with no axes, for live readouts and result cards. [dashedAt] draws a faint reference line. */
@Composable
fun Sparkline(values: List<Float>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.secondary, dashedAt: Float? = null, min: Float? = null, max: Float? = null) {
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val lo = min ?: values.min(); val hi = (max ?: values.max()).let { if (it - lo < 1e-3f) lo + 1f else it }
        fun y(v: Float) = size.height - (v - lo) / (hi - lo) * size.height
        dashedAt?.let { d ->
            val yy = y(d)
            var x = 0f
            while (x < size.width) { drawLine(grid, Offset(x, yy), Offset(minOf(x + 6.dp.toPx(), size.width), yy), 1.dp.toPx()); x += 12.dp.toPx() }
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * size.width / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** A flat track with a blue marker at [value] (0..100) and ticks at the quarters. */
@Composable
fun GradientGauge(value: Int, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val mark = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val h = 6.dp.toPx(); val top = (size.height - h) / 2
        drawRoundRect(track, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
        for (q in 1..3) drawRect(tick.copy(alpha = 0.5f), topLeft = Offset(size.width * q / 4f - 1f, top - 4.dp.toPx()), size = androidx.compose.ui.geometry.Size(2f, h + 8.dp.toPx()))
        val mx = (value.coerceIn(0, 100) / 100f) * size.width
        drawRoundRect(mark, topLeft = Offset(mx - 2.dp.toPx(), 0f), size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
    }
}

/** Horizontal meter used for result breakdowns. */
@Composable
fun Meter(fraction: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}


/** Home's opening: each block rises into place a beat after the one above, once per app launch. */
object Entrance { var played = false }

fun Modifier.entrance(index: Int): Modifier = composed {
    val anim = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (Entrance.played) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (anim.value < 1f) {
            kotlinx.coroutines.delay(90L + index * 70L)
            anim.animateTo(1f, androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }
    graphicsLayer {
        alpha = anim.value
        translationY = (1f - anim.value) * 36.dp.toPx()
        val s = 0.97f + 0.03f * anim.value
        scaleX = s; scaleY = s
    }
}
