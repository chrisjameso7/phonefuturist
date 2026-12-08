package com.phonefuturist.labs.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.bench.SITE
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** PF Silicon Atlas: every chip with its benchmarks, measured efficiency and sourced specs. */
data class AtlasSpec(val value: String, val status: String, val source: String?, val note: String?)
data class AtlasCurve(val points: List<Pair<Float, Float>>, val protocol: String, val source: String)
data class AtlasChip(
    val name: String, val maker: String,
    val gb6Single: Int?, val gb6Multi: Int?, val antutu: Int?,
    val cpu: AtlasCurve?, val gpu: AtlasCurve?,
    val specs: List<Pair<String, AtlasSpec>>, val aliases: List<String>,
)

private suspend fun fetchAtlas(): Result<List<AtlasChip>> = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("$SITE/api/app/atlas").openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 20_000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(text).getJSONArray("chips")
        fun curve(o: JSONObject?): AtlasCurve? = o?.let {
            val pts = it.getJSONArray("points")
            AtlasCurve((0 until pts.length()).map { i -> pts.getJSONObject(i).let { p -> p.getDouble("w").toFloat() to p.getDouble("score").toFloat() } },
                it.getString("protocol"), it.getString("source"))
        }
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val b = o.optJSONObject("benchmarks")
            val e = o.getJSONObject("efficiency")
            val s = o.getJSONObject("specs")
            val fields = listOf("process" to "Process", "cpu" to "CPU", "gpu" to "GPU", "cache" to "Cache", "memory" to "Memory", "npu" to "NPU", "announced" to "Announced")
            AtlasChip(
                name = o.getString("name"), maker = o.getString("maker"),
                gb6Single = b?.getInt("gb6Single"), gb6Multi = b?.getInt("gb6Multi"), antutu = b?.getInt("antutu11"),
                cpu = curve(e.optJSONObject("cpu")), gpu = curve(e.optJSONObject("gpu")),
                specs = fields.mapNotNull { (k, label) ->
                    s.optJSONObject(k)?.let { label to AtlasSpec(it.getString("value"), it.getString("status"), it.optString("source").ifEmpty { null }, it.optString("note").ifEmpty { null }) }
                },
                aliases = s.optJSONArray("aliases")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            )
        }
    }
}

private val compareColors = listOf(Color(0xFF3FB8FF), Color(0xFFFFB547), Color(0xFF9B8CFF))

@Composable
fun AtlasScreen() {
    val context = LocalContext.current
    var chips by remember { mutableStateOf<Result<List<AtlasChip>>?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) { chips = null; chips = fetchAtlas() }
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val compare = remember { mutableStateListOf<String>() }
    val list = chips?.getOrNull().orEmpty()
    // This phone's chip, matched by the model numbers Android reports.
    val mine = remember(list) {
        val ids = listOfNotNull(
            if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else null,
            android.os.Build.HARDWARE,
            runCatching { java.io.File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Hardware") }?.substringAfter(":")?.trim() }.getOrNull(),
        ).map { it.lowercase() }
        list.firstOrNull { c -> c.aliases.any { a -> ids.any { id -> id.contains(a.lowercase()) || a.lowercase().contains(id) && id.length >= 6 } } }?.name
    }

    list.firstOrNull { it.name == open }?.let { chip ->
        ChipPage(chip, isMine = chip.name == mine, onBack = { open = null })
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Silicon Atlas", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Every chip with its benchmarks, measured efficiency and specs. Each spec says whether it's confirmed by the maker, rumoured or unknown, with its source.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) }, placeholder = { Text("Search chips") },
            )
        }
        if (compare.size >= 2) item {
            val picked = compare.mapNotNull { n -> list.firstOrNull { it.name == n } }
            EfficiencyCompare(picked)
        }
        when {
            chips == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            chips!!.isFailure -> item {
                Column {
                    Text("Couldn't load the Atlas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { reload++ }) { Text("Try again") }
                }
            }
            else -> {
                if (compare.isEmpty()) item {
                    Text("Tap a chip for its page, or tick up to three to compare their efficiency.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val shown = list.filter { query.isBlank() || it.name.contains(query, true) || it.maker.contains(query, true) }
                    .sortedByDescending { it.name == mine }
                items(shown, key = { it.name }) { c ->
                    val picked = c.name in compare
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { open = c.name }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                androidx.compose.material3.Text(c.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (c.name == mine) Tag(I18n.t("This phone"))
                            }
                            Text(
                                listOfNotNull(c.maker, c.gb6Single?.let { tr("GB6 {0} / {1}", it, c.gb6Multi ?: 0) },
                                    if (c.specs.isNotEmpty()) I18n.t("Specs checked") else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        if (c.cpu != null) FilterChip(
                            selected = picked,
                            onClick = { if (picked) compare.remove(c.name) else if (compare.size < 3) compare.add(c.name) },
                            label = { Text(if (picked) "Comparing" else "Compare") },
                        )
                    }
                }
            }
        }
        item {
            Text(
                "Benchmarks: NanoReview. Efficiency: Geekerwan / SoCPK, chip power during the benchmark (not whole-phone battery drain). Specs: chip makers and launch coverage, linked on each chip.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ChipPage(c: AtlasChip, isMine: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = I18n.t("Back")) }
                Column(Modifier.weight(1f)) {
                    androidx.compose.material3.Text(c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(c.maker + if (isMine) " · " + I18n.t("This phone") else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (c.gb6Single != null) item {
            GlassHero(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf("Single-core" to c.gb6Single, "Multi-core" to (c.gb6Multi ?: 0), "AnTuTu 11" to (c.antutu ?: 0)).forEach { (l, v) ->
                        Column(Modifier.weight(1f)) {
                            androidx.compose.material3.Text("%,d".format(v), style = Mono.copy(fontSize = 20.sp), maxLines = 1)
                            Text(l, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text("Geekbench 6 and AnTuTu 11, typical scores from NanoReview.", Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Specifications", Modifier.padding(start = 4.dp))
                Card(Modifier.fillMaxWidth()) {
                    if (c.specs.isEmpty()) Text("Not checked yet. The Atlas only lists specs it can source.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Column {
                        c.specs.forEachIndexed { i, (label, s) ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    StatusTag(s.status)
                                }
                                androidx.compose.material3.Text(s.value, style = MaterialTheme.typography.bodyLarge)
                                s.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                s.source?.let { url ->
                                    androidx.compose.material3.Text(Uri.parse(url).host ?: url, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) })
                                }
                            }
                        }
                    }
                }
            }
        }
        c.cpu?.let { item { EfficiencyChart("CPU efficiency", listOf(c.name to it), it.protocol) } }
        c.gpu?.let { item { EfficiencyChart("GPU efficiency", listOf(c.name to it), it.protocol) } }
        if (c.cpu == null && c.gpu == null) item {
            Text("No measured efficiency curves for this chip yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StatusTag(status: String) {
    val (label, color) = when (status) {
        "confirmed" -> "Confirmed" to MaterialTheme.colorScheme.secondary
        "rumoured" -> "Rumoured" to Color(0xFFFFB547)
        "estimated" -> "Estimated" to MaterialTheme.colorScheme.tertiary
        else -> "Unknown" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(label, Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun EfficiencyCompare(picked: List<AtlasChip>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EfficiencyChart("CPU efficiency", picked.mapNotNull { c -> c.cpu?.let { c.name to it } }, "Geekbench 6 multi-core")
        val gpus = picked.mapNotNull { c -> c.gpu?.let { c.name to it } }
        if (gpus.size >= 2) EfficiencyChart("GPU efficiency", gpus, "3DMark Steel Nomad Light")
    }
}

/** Score against chip power: further up and to the left is more efficient. */
@Composable
private fun EfficiencyChart(title: String, curves: List<Pair<String, AtlasCurve>>, protocol: String) {
    val grid = MaterialTheme.colorScheme.outline
    val maxW = curves.flatMap { it.second.points }.maxOfOrNull { it.first }?.let { it * 1.05f } ?: 1f
    val maxS = curves.flatMap { it.second.points }.maxOfOrNull { it.second }?.let { it * 1.05f } ?: 1f
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    curves.forEachIndexed { i, (name, _) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(compareColors[i % compareColors.size]))
                            androidx.compose.material3.Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                androidx.compose.material3.Text("%,d".format(maxS.toInt()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = I18n.t(title) }) {
                    for (k in 0..3) {
                        val y = size.height * k / 3f
                        drawLine(grid.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 1f)
                        val x = size.width * k / 3f
                        drawLine(grid.copy(alpha = 0.3f), Offset(x, 0f), Offset(x, size.height), 1f)
                    }
                    curves.forEachIndexed { i, (_, curve) ->
                        val color = compareColors[i % compareColors.size]
                        val path = Path()
                        curve.points.forEachIndexed { k, (w, s) ->
                            val p = Offset(size.width * w / maxW, size.height * (1 - s / maxS))
                            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                            drawCircle(color, 3.dp.toPx(), p)
                        }
                        drawPath(path, color, style = Stroke(2.dp.toPx()))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Text("0 W", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.Text(String.format(java.util.Locale.US, "%.0f W", maxW), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(tr("{0} score against chip power. Higher and further left is more efficient.", protocol),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
