package com.phonefuturist.labs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.bench.SITE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

data class Chip(val soc: String, val maker: String, val gb6Single: Int, val gb6Multi: Int, val antutu11: Int)
data class ChipData(val chips: List<Chip>, val source: String, val accessed: String)

private suspend fun loadChips(): Result<ChipData> = withContext(Dispatchers.IO) {
    runCatching {
        val o = JSONObject(URL("$SITE/api/app/chips").readText())
        val arr = o.getJSONArray("chips")
        val src = o.getJSONObject("source")
        ChipData(
            (0 until arr.length()).map { arr.getJSONObject(it).run { Chip(getString("soc"), getString("maker"), getInt("gb6Single"), getInt("gb6Multi"), getInt("antutu11")) } },
            src.optString("publisher"), src.optString("accessedDate"),
        )
    }
}

@Composable
fun ChipsScreen() {
    var data by remember { mutableStateOf<Result<ChipData>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { data = loadChips() }
    val picked = remember { mutableStateListOf<String>() }
    var query by rememberSaveable { mutableStateOf("") }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, Color(0xFFF5B94A))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Chip compare", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        val d = data
        when {
            d == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            d.isFailure -> item {
                Column { Text("Couldn't load the chip list.", color = MaterialTheme.colorScheme.onSurfaceVariant); TextButton(onClick = { reload++ }) { Text("Try again") } }
            }
            else -> {
                val all = d.getOrThrow()
                val rows = picked.mapNotNull { name -> all.chips.firstOrNull { it.soc == name } }
                item {
                    Text("Tap up to three chips to compare. Scores from ${all.source}, ${all.accessed}. Real phones can score lower when they run hot.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                if (rows.isNotEmpty()) item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            listOf<Pair<String, (Chip) -> Int>>(
                                Pair("Geekbench 6 single-core") { c: Chip -> c.gb6Single },
                                Pair("Geekbench 6 multi-core") { c: Chip -> c.gb6Multi },
                                Pair("AnTuTu 11") { c: Chip -> c.antutu11 },
                            ).forEach { (label, metric) ->
                                val max = all.chips.maxOf(metric).toFloat()
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SectionLabel(label)
                                    rows.forEachIndexed { i, chip ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(chip.soc, Modifier.weight(0.38f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Box(Modifier.weight(0.42f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                                Box(Modifier.fillMaxHeight().fillMaxWidth(metric(chip) / max).clip(RoundedCornerShape(5.dp)).background(colors[i]))
                                            }
                                            Text("%,d".format(metric(chip)), Modifier.weight(0.2f), style = Mono.copy(fontSize = 12.sp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search chips") }, singleLine = true)
                }
                items(all.chips.filter { query.isBlank() || it.soc.contains(query, ignoreCase = true) || it.maker.contains(query, ignoreCase = true) }, key = { it.soc }) { chip ->
                    val sel = chip.soc in picked
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (sel) 22.dp else 14.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { if (sel) picked.remove(chip.soc) else if (picked.size < 3) picked.add(chip.soc) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(chip.soc, fontWeight = FontWeight.SemiBold)
                            Text(chip.maker, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("%,d".format(chip.antutu11), style = Mono.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
