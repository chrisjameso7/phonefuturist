package com.phonefuturist.labs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

data class Series(val label: String, val values: List<Float?>, val color: Color)

/** A simple line chart over time. Gaps (null) break the line. [describe] is read by screen readers. */
@Composable
fun LineChart(series: List<Series>, yMin: Float, yMax: Float, yLabel: (Float) -> String, describe: String, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outline
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(yLabel(yMax), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                series.filter { it.label.isNotEmpty() }.forEach { Text("● ${it.label}", style = MaterialTheme.typography.labelSmall, color = it.color) }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = describe }) {
            val span = (yMax - yMin).takeIf { it > 0f } ?: 1f
            for (k in 0..3) {
                val y = size.height * k / 3f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            series.forEach { s ->
                val n = s.values.size
                if (n < 2) return@forEach
                val path = Path()
                var pen = false
                s.values.forEachIndexed { i, v ->
                    if (v == null) { pen = false; return@forEachIndexed }
                    val x = size.width * i / (n - 1).toFloat()
                    val y = size.height * (1f - ((v - yMin) / span).coerceIn(0f, 1f))
                    if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                    pen = true
                }
                drawPath(path, s.color, style = Stroke(width = 2.5.dp.toPx()))
            }
        }
        Text(yLabel(yMin), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Scores across runs, oldest first, with the latest run against the one before it. */
@Composable
fun HistoryChart(lines: List<Pair<String, List<Int>>>) {
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSurfaceVariant)
    val top = lines.maxOf { it.second.max() }
    Panel {
        SectionLabel("Across your runs")
        LineChart(
            series = lines.mapIndexed { i, (label, v) -> Series(com.phonefuturist.labs.i18n.I18n.t(label), v.map { it.toFloat() }, colors[i % colors.size]) },
            yMin = 0f, yMax = (top * 1.1f).coerceAtLeast(1f), yLabel = { "%,d".format(it.toInt()) },
            describe = com.phonefuturist.labs.i18n.I18n.t("Scores across your runs"),
        )
        SectionLabel("Latest against the run before")
        Column {
            lines.forEachIndexed { i, (label, v) ->
                val now = v.last(); val before = v[v.size - 2]
                val change = if (before > 0) (now - before) * 100.0 / before else 0.0
                InfoRow(label, "%,d → %,d (%+.1f%%)".format(before, now, change), divider = i > 0)
            }
        }
    }
}
