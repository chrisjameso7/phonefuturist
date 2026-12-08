package com.phonefuturist.labs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.phonefuturist.labs.i18n.tr
import java.util.Locale
import kotlin.math.roundToInt

/**
 * PF Display Laboratory (advanced): a measured frame-rate test plus guided visual checks for
 * grayscale, colour and uniformity. Without a colorimeter these are visual checks, not lab
 * measurements; only the frame rate is measured.
 */
@Composable
fun DisplayLabScreen() {
    var fullscreen by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Display Laboratory", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item { FrameRateCard() }
        item { StepsCard("Dark grayscale", dark = true) }
        item { StepsCard("Light grayscale", dark = false) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Colour ramps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Smooth from dark to full colour, with no bands or tint shifts.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    listOf(Color.Red, Color.Green, Color.Blue, Color.Cyan, Color.Magenta, Color.Yellow).forEach { c ->
                        Canvas(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp))) {
                            val n = 64
                            for (i in 0 until n) {
                                val f = i / (n - 1f)
                                drawRect(Color(c.red * f, c.green * f, c.blue * f), Offset(size.width * i / n, 0f), Size(size.width / n + 1, size.height))
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Uniformity grid", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Tap any zone that looks darker or tinted.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Grey 50%" to "u50", "Grey 10%" to "u10", "White" to "u100").forEach { (l, k) ->
                            OutlinedButton(onClick = { fullscreen = k }) { Text(l) }
                        }
                    }
                }
            }
        }
    }
    fullscreen?.let { mode -> UniformityGrid(level = when (mode) { "u10" -> 0.1f; "u100" -> 1f; else -> 0.5f }, onClose = { fullscreen = null }) }
}

/** Measures the real frame rate from frame timestamps while something moves on screen. */
@Composable
private fun FrameRateCard() {
    var running by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var x by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val stamps = mutableListOf<Long>()
        val start = withFrameNanos { it }
        var now = start
        while (now - start < 3_000_000_000L) {
            now = withFrameNanos { it }
            stamps += now
            x = ((now - start) / 1e9f * 0.8f) % 1f
        }
        val gaps = stamps.zipWithNext { a, b -> (b - a) / 1e6 }.sorted()
        val median = gaps[gaps.size / 2]
        val fps = 1000 / median
        val drops = gaps.count { it > median * 1.5 }
        result = String.format(Locale.US, "%.0f", fps) + "|" + drops + "|" + gaps.size
        running = false
    }
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Frame rate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.background)) {
                if (running) Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color.White, Offset(size.width * x, 0f), Size(18.dp.toPx(), size.height))
                }
            }
            result?.split("|")?.let { (fps, drops, frames) ->
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Text("$fps Hz", style = Mono.copy(fontSize = 34.sp))
                    Text(tr("{0} dropped of {1} frames", drops, frames), Modifier.padding(bottom = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(onClick = { running = true }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Text(if (running) "Measuring…" else "Measure")
            }
        }
    }
}

/** 16 steps near black or white; you tap the first step you can tell apart. */
@Composable
private fun StepsCard(title: String, dark: Boolean) {
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Tap the first square you can tell apart from the edge.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().background(if (dark) Color.Black else Color.White).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 1..16) {
                    // Steps of 1/255 from the edge: 1 is nearly invisible, 16 is easy.
                    val v = if (dark) i / 255f else 1f - i / 255f
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).background(Color(v, v, v))
                            .then(if (picked == i) Modifier.background(Color(v, v, v)).padding(1.dp) else Modifier)
                            .clickable { picked = i },
                    )
                }
            }
            picked?.let { p ->
                Text(
                    tr("Step {0}", p) + " · " + when { p <= 2 -> "Excellent"; p <= 5 -> "Good"; p <= 9 -> "Fair"; else -> "Crushed" }.let { com.phonefuturist.labs.i18n.I18n.t(it) },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun UniformityGrid(level: Float, onClose: () -> Unit) {
    val marked = remember { mutableStateListOf<Int>() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(level, level, level))) {
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until 3) Row(Modifier.weight(1f)) {
                    for (c in 0 until 3) {
                        val i = r * 3 + c
                        Box(
                            Modifier.weight(1f).fillMaxSize().clickable { if (i in marked) marked.remove(i) else marked.add(i) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (i in marked) androidx.compose.material3.Text("✕", color = if (level > 0.5f) Color.Black else Color.White, fontSize = 28.sp)
                        }
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.material3.Text(
                    if (marked.isEmpty()) com.phonefuturist.labs.i18n.I18n.t("Even") else tr("{0} zones marked", marked.size),
                    color = if (level > 0.5f) Color.Black else Color.White,
                )
                OutlinedButton(onClick = onClose) { Text("Close") }
            }
        }
    }
}
