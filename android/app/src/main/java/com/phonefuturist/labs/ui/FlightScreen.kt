package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.flight.Flight
import com.phonefuturist.labs.flight.FlightSample
import com.phonefuturist.labs.flight.FlightStore
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** PF Performance Flight Recorder: every test run, recorded as synced timelines. */
@Composable
fun FlightScreen() {
    val context = LocalContext.current
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var version by remember { mutableStateOf(0) }
    val entries = remember(version) { FlightStore.list(context) }
    val open = remember(openId) { openId?.let { FlightStore.load(context, it) } }
    if (open != null) {
        FlightDetail(open, onBack = { openId = null }, onDelete = { FlightStore.delete(context, open.id); openId = null; version++ })
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PageHeader("Flight Recorder")
                Text(
                    "Every run, second by second.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (entries.isEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Text("No recordings yet. Run any test and it will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(if (Pro.locked) entries.take(1) else entries, key = { it.id }) { e ->
            Card(Modifier.fillMaxWidth(), onClick = { openId = e.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(e.test, fontWeight = FontWeight.SemiBold)
                        androidx.compose.material3.Text(
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.id)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Text(duration(e.durationS), style = Mono.copy(fontSize = 15.sp))
                }
            }
        }
        if (Pro.locked && entries.size > 1) item { ProTeaser(tr("{0} earlier runs are saved. Pro opens them all.", entries.size - 1)) }
    }
}

/** Shares the run as a spreadsheet file, one row per sample. */
private fun exportFlight(context: android.content.Context, f: Flight) {
    val file = java.io.File(context.cacheDir, "share").apply { mkdirs() }.resolve("pf-labs-flight-${f.id}.csv")
    file.writeText(f.toCsv())
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv")
        .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
}

private fun duration(s: Float): String = "${(s / 60).toInt()}:${"%02d".format((s % 60).toInt())}"

private val clusterColors = listOf(Color(0xFF3FB8FF), Color(0xFF1E7BFF), Color(0xFF9B8CFF), Color(0xFF5ED3B0))

@Composable
private fun FlightDetail(f: Flight, onBack: () -> Unit, onDelete: () -> Unit) {
    // One scrub position (0..1 of the run) shared by every chart, so they read together.
    var scrub by remember { mutableFloatStateOf(-1f) }
    val at: FlightSample? = if (scrub < 0) null else f.samples.minByOrNull { kotlin.math.abs(it.t / f.durationS - scrub) }
    val maxMhz = (f.clusterMaxMhz.filterNotNull().maxOrNull() ?: f.samples.flatMap { it.clusterMhz.filterNotNull() }.maxOrNull() ?: 1).toFloat()
    val temps = f.samples.mapNotNull { it.tempC }
    val watts = f.samples.mapNotNull { it.watts }
    val levels = f.samples.mapNotNull { it.level }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = I18n.t("Back")) }
                Column(Modifier.weight(1f)) {
                    Text(f.test, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.id)) + " · " + duration(f.durationS),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // Readout at the scrub position.
        item {
            GlassHero(Modifier.fillMaxWidth()) {
                if (at == null) {
                    Text("Drag across a chart to read values.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                } else {
                    val stage = f.marks.lastOrNull { it.t <= at.t }?.label
                    androidx.compose.material3.Text(duration(at.t) + (stage?.let { " · " + I18n.t(it) } ?: ""), fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        at.clusterMhz.forEachIndexed { i, m ->
                            Readout(tr("Cluster {0}", i + 1), m?.let { "$it MHz" } ?: "—", clusterColors[i % clusterColors.size], Modifier.weight(1f))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Readout(I18n.t("Battery"), at.tempC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "—", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                        Readout(I18n.t("Watts"), at.watts?.let { String.format(Locale.US, "%.2f W", kotlin.math.abs(it)) } ?: "—", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                        Readout(I18n.t("Level"), at.level?.let { "$it%" } ?: "—", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    }
                    at.thermal?.let { Text(tr("Thermal status: {0}", I18n.t(it)), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        item {
            Timeline(
                title = "CPU clocks", unit = "MHz", f = f, scrub = scrub, onScrub = { scrub = it }, yMax = maxMhz, yMin = 0f,
                lines = f.clusterMaxMhz.indices.map { c -> f.samples.map { it.clusterMhz.getOrNull(c)?.toFloat() } to clusterColors[c % clusterColors.size] },
            )
        }
        if (temps.isNotEmpty()) item {
            Timeline(
                title = "Battery temperature", unit = "°C", f = f, scrub = scrub, onScrub = { scrub = it },
                yMin = (temps.min() - 1).toFloat(), yMax = (temps.max() + 1).toFloat(),
                lines = listOf(f.samples.map { it.tempC?.toFloat() } to MaterialTheme.colorScheme.error),
            )
        }
        item {
            if (watts.isNotEmpty()) Timeline(
                title = "Battery power", unit = "W", f = f, scrub = scrub, onScrub = { scrub = it },
                yMin = 0f, yMax = (watts.maxOf { kotlin.math.abs(it) } * 1.1).toFloat().coerceAtLeast(0.5f),
                lines = listOf(f.samples.map { s -> s.watts?.let { kotlin.math.abs(it).toFloat() } } to MaterialTheme.colorScheme.tertiary),
            ) else Card(Modifier.fillMaxWidth()) {
                Text("This phone hides its battery current, so power can't be recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (levels.size >= 2) item {
            Timeline(
                title = "Battery level", unit = "%", f = f, scrub = scrub, onScrub = { scrub = it },
                yMin = (levels.min() - 2).toFloat().coerceAtLeast(0f), yMax = (levels.max() + 2).toFloat().coerceAtMost(100f),
                lines = listOf(f.samples.map { it.level?.toFloat() } to MaterialTheme.colorScheme.secondary),
            )
        }
        item { ThermalStrip(f, scrub) { scrub = it } }
        if (f.marks.isNotEmpty()) item {
            InfoGroup("Stages", f.marks.map { I18n.t(it.label) to duration(it.t) })
        }
        item {
            Text(
                "",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            val context = LocalContext.current
            PillButton("Export as CSV", Modifier.fillMaxWidth(), primary = false) { if (Pro.locked) Pro.show() else exportFlight(context, f) }
        }
        item { TextButton(onClick = onDelete) { Text("Delete recording", color = MaterialTheme.colorScheme.error) } }
    }
}

@Composable
private fun Readout(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        androidx.compose.material3.Text(value, style = Mono.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        androidx.compose.material3.Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/** A chart over the run's time with stage ticks and the shared scrub line. */
@Composable
private fun Timeline(
    title: String, unit: String, f: Flight, scrub: Float, onScrub: (Float) -> Unit,
    yMin: Float, yMax: Float, lines: List<Pair<List<Float?>, Color>>,
) {
    val grid = MaterialTheme.colorScheme.outline
    val cursor = MaterialTheme.colorScheme.onSurface
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(title, Modifier.weight(1f).padding(start = 4.dp))
            androidx.compose.material3.Text("${yMin.toInt()}–${yMax.toInt()} " + unit, style = MaterialTheme.typography.labelSmall, color = mark)
        }
        Card(Modifier.fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxWidth().height(130.dp)
                    .semantics { contentDescription = I18n.t(title) }
                    .pointerInput(f.id) {
                        detectTapGestures { onScrub((it.x / size.width).coerceIn(0f, 1f)) }
                    }
                    .pointerInput(f.id) {
                        detectDragGestures { change, _ -> onScrub((change.position.x / size.width).coerceIn(0f, 1f)) }
                    },
            ) {
                val span = (yMax - yMin).takeIf { it > 0 } ?: 1f
                for (k in 0..3) { val y = size.height * k / 3f; drawLine(grid.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 1f) }
                f.marks.forEach { m -> val x = size.width * m.t / f.durationS; drawLine(mark.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()) }
                lines.forEach { (values, color) ->
                    val path = Path(); var pen = false
                    values.forEachIndexed { i, v ->
                        if (v == null) { pen = false; return@forEachIndexed }
                        val x = size.width * f.samples[i].t / f.durationS
                        val y = size.height * (1f - ((v - yMin) / span).coerceIn(0f, 1f))
                        if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                        pen = true
                    }
                    drawPath(path, color, style = Stroke(2.dp.toPx()))
                }
                if (scrub >= 0) { val x = size.width * scrub; drawLine(cursor, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx()) }
            }
        }
    }
}

/** Android's thermal status through the run as a coloured strip. */
@Composable
private fun ThermalStrip(f: Flight, scrub: Float, onScrub: (Float) -> Unit) {
    if (f.samples.none { it.thermal != null }) return
    val colors = mapOf(
        "Normal" to Color(0xFF2E7D5B), "Light" to Color(0xFF7DA83A), "Moderate" to Color(0xFFD9A400),
        "Severe" to Color(0xFFE0702E), "Critical" to Color(0xFFD23B3B), "Emergency" to Color(0xFF9B1C1C), "Shutdown" to Color(0xFF5A0D0D),
    )
    val cursor = MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Thermal status", Modifier.padding(start = 4.dp))
        Box(Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            Canvas(Modifier.fillMaxSize().pointerInput(f.id) { detectTapGestures { onScrub((it.x / size.width).coerceIn(0f, 1f)) } }) {
                f.samples.zipWithNext().forEach { (a, b) ->
                    val c = colors[a.thermal] ?: return@forEach
                    drawRect(c, Offset(size.width * a.t / f.durationS, 0f), androidx.compose.ui.geometry.Size(size.width * (b.t - a.t) / f.durationS + 1f, size.height))
                }
                if (scrub >= 0) { val x = size.width * scrub; drawLine(cursor, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx()) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            f.samples.mapNotNull { it.thermal }.distinct().forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(colors[s] ?: Color.Gray))
                    Text(s, style = MaterialTheme.typography.labelSmall, color = colors[s] ?: Color.Gray)
                }
            }
        }
    }
}
