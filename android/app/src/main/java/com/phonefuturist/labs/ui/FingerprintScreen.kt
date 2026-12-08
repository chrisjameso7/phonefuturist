package com.phonefuturist.labs.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import com.phonefuturist.labs.bench.BenchDb
import com.phonefuturist.labs.bench.BoardRow
import com.phonefuturist.labs.bench.fetchBoard
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.fingerprint.Fingerprint
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FingerprintScreen() {
    val context = LocalContext.current
    val runs by remember { BenchDb.get(context).runs().all() }.collectAsState(initial = null)
    val bench = runs?.firstOrNull()?.result
    val throttle = remember { LabStore.throttle(context) }
    val volume = remember { LabStore.volume(context) }
    val dims = remember(bench, throttle, volume) { Fingerprint.build(bench, throttle, volume) }

    // The same model on the leaderboard, for the median overlay and "Is my phone normal?".
    var model by remember { mutableStateOf<Result<BoardRow?>?>(null) }
    LaunchedEffect(Unit) {
        val form = DeviceReader(context).profile().formFactor.name.lowercase()
        model = fetchBoard(form).map { rows -> rows.firstOrNull { it.modelCode.equals(android.os.Build.MODEL, ignoreCase = true) } }
    }
    val median = model?.getOrNull()?.let { Fingerprint.median(it.singleCore, it.multiCore, it.gpu, it.memory, it.storage) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Silicon Fingerprint", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Your phone as a shape across eight dimensions, built from your own test results instead of one number.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            GlassHero(Modifier.fillMaxWidth()) {
                Radar(dims, median, Modifier.fillMaxWidth().aspectRatio(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Legend(MaterialTheme.colorScheme.primary, "This phone")
                    if (median != null) Legend(MaterialTheme.colorScheme.tertiary, "Model median")
                }
            }
        }
        item { NormalCard(bench, model) }
        item { SectionLabel("Dimensions", Modifier.padding(start = 4.dp)) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    dims.forEachIndexed { i, d ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(d.label, fontWeight = FontWeight.SemiBold)
                                Text(if (d.value == null) d.missingHint else d.source, style = MaterialTheme.typography.bodySmall,
                                    color = if (d.value == null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(d.display, style = Mono.copy(fontSize = 17.sp))
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Scores use 1,000 as the reference phone; consistency, sustained and thermal are percentages. Thermal uses the battery temperature, because Android doesn't share chip temperatures.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Radar(dims: List<Fingerprint.Dimension>, median: Map<String, Double?>?, modifier: Modifier) {
    val grid = MaterialTheme.colorScheme.outline
    val fill = MaterialTheme.colorScheme.primary
    val other = MaterialTheme.colorScheme.tertiary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labels = dims.map { I18n.t(it.label) }
    val grow = remember(dims) { Animatable(0f) }
    LaunchedEffect(dims) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val description = dims.joinToString(", ") { "${it.label} ${it.display}" }
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = labelColor)
    Canvas(modifier.semantics { contentDescription = description }) {
        val n = dims.size
        val center = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 * 0.70f
        fun point(i: Int, radius: Float): Offset {
            val a = -PI / 2 + 2 * PI * i / n
            return Offset(center.x + (cos(a) * r * radius).toFloat(), center.y + (sin(a) * r * radius).toFloat())
        }
        // Rings and spokes.
        for (ring in 1..4) {
            val path = Path()
            for (i in 0 until n) { val p = point(i, ring / 4f); if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            path.close()
            drawPath(path, grid.copy(alpha = 0.6f), style = Stroke(1.dp.toPx()))
        }
        for (i in 0 until n) drawLine(grid.copy(alpha = 0.6f), center, point(i, 1f), 1.dp.toPx())
        // Model median (dashed), only where the board has the dimension.
        median?.let { m ->
            val pts = dims.mapIndexedNotNull { i, d -> m[d.id]?.let { v -> point(i, Fingerprint.radius(d.kind, v) * grow.value) } }
            if (pts.size >= 3) {
                val path = Path().apply { pts.forEachIndexed { k, p -> if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
                drawPath(path, other, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
        }
        // This phone: missing dimensions sit at the centre so the shape stays honest.
        val mine = Path()
        dims.forEachIndexed { i, d -> val p = point(i, (d.radius ?: 0f) * grow.value); if (i == 0) mine.moveTo(p.x, p.y) else mine.lineTo(p.x, p.y) }
        mine.close()
        drawPath(mine, fill.copy(alpha = 0.28f))
        drawPath(mine, fill, style = Stroke(2.5.dp.toPx()))
        dims.forEachIndexed { i, d -> d.radius?.let { drawCircle(fill, 4.dp.toPx(), point(i, it * grow.value)) } }
        // Labels.
        labels.forEachIndexed { i, label ->
            val layout = textMeasurer.measure(label, labelStyle)
            val p = point(i, 1.22f)
            drawText(layout, topLeft = Offset(p.x - layout.size.width / 2, p.y - layout.size.height / 2))
        }
    }
}

/** "Is my phone normal?": this phone's latest PF Bench against the median of the same model. */
@Composable
private fun NormalCard(bench: com.phonefuturist.labs.bench.BenchResult?, model: Result<BoardRow?>?) {
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Is my phone normal?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val row = model?.getOrNull()
            when {
                bench == null -> Text("Run PF Bench first, then come back to compare with other phones of the same model.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                model == null -> Text("Loading the leaderboard…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                model.isFailure -> Text("Couldn't load the leaderboard.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                row == null -> Text("No one else has posted this model yet. Post your PF Bench result to start its median.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                else -> {
                    val parts = listOfNotNull(
                        Triple("CPU single-core", bench.singleCore, row.singleCore),
                        Triple("CPU multi-core", bench.multiCore, row.multiCore),
                        row.gpu?.let { m -> bench.gpu?.let { Triple("GPU", it, m) } },
                        row.memory?.let { Triple("Memory", bench.memory, it) },
                    )
                    val diffs = parts.map { (_, mine, med) -> (mine - med).toDouble() / med }
                    val worst = diffs.minOrNull() ?: 0.0
                    val verdict = when {
                        worst >= -0.10 -> "Yes. Your phone performs like other phones of this model."
                        worst >= -0.20 -> "Mostly. Part of it is a little slower than usual for this model."
                        else -> "Something is holding it back. Part of it is well below other phones of this model."
                    }
                    Text(verdict, fontWeight = FontWeight.SemiBold,
                        color = if (worst >= -0.10) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                    parts.zip(diffs).forEach { (p, d) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.first, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            androidx.compose.material3.Text("%,d".format(p.second) + "  ", style = Mono.copy(fontSize = 15.sp))
                            androidx.compose.material3.Text(
                                (if (d >= 0) "+" else "") + (d * 100).roundToInt() + "%",
                                style = Mono.copy(fontSize = 15.sp),
                                color = if (d >= -0.10) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    Text(
                        tr("Compared with the median of {0} results for this model.", row.runs) +
                            if (row.runs < 3) " " + I18n.t("That's only a few results, so treat it as rough.") else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    if (worst < -0.10) Text(
                        "Common causes: heat, battery saver, a low battery, apps working in the background, or a run on the charger. Let it cool, close other apps and run PF Bench again.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
