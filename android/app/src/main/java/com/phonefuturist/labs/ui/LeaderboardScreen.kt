package com.phonefuturist.labs.ui

import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.bench.BoardRow
import com.phonefuturist.labs.bench.TestBoardRow
import com.phonefuturist.labs.bench.fetchBoard
import com.phonefuturist.labs.bench.fetchTestBoard
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextAlign

private val forms = listOf("phone" to "Phones", "foldable" to "Foldables", "tablet" to "Tablets")
private val tests = listOf("bench" to "PF Bench", "volume" to "PF Volume", "camera" to "Camera")
private val orders = listOf("Single-core first", "Multi-core first", "Overall first")

/** One line of the board, whichever test it came from. */
private class Line(val device: String, val modelCode: String?, val chip: String?, val runs: Int, val first: Int, val second: String, val bench: BoardRow?) {
    val mine: Boolean get() = modelCode != null && modelCode.equals(android.os.Build.MODEL, ignoreCase = true)
}

@Composable
fun LeaderboardScreen() {
    var form by rememberSaveable { mutableIntStateOf(0) }
    var test by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<Result<List<BoardRow>>?>(null) }
    var testRows by remember { mutableStateOf<Result<List<TestBoardRow>>?>(null) }
    var open by remember { mutableStateOf<BoardRow?>(null) }
    open?.let { DevicePage(it, onClose = { open = null }) }
    LaunchedEffect(form, test, reload) {
        if (test == 0) { rows = null; rows = fetchBoard(forms[form].first) }
        else { testRows = null; testRows = fetchTestBoard(tests[test].first, forms[form].first) }
    }
    val lines: Result<List<Line>>? = if (test == 0) rows?.map { all ->
        when (order) { 0 -> all.sortedByDescending { it.singleCore }; 1 -> all.sortedByDescending { it.multiCore }; else -> all.sortedByDescending { it.overall } }.map {
            Line(it.device, it.modelCode, it.chip, it.runs, if (order == 2) it.overall else it.singleCore, "%,d".format(it.multiCore), it)
        }
    } else testRows?.map { all -> all.map { Line(it.device, it.modelCode, it.chip, it.runs, it.a, if (test == 1) "${it.b}%" else "%,d".format(it.b), null) } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageHeader("Leaderboard") }
        item { LineTabs(tests.map { it.second }, test) { test = it } }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Picker(forms.map { it.second }, form) { form = it }
                Spacer(Modifier.weight(1f))
                if (test == 0) Picker(orders, order) { order = it }
            }
        }
        when {
            lines == null -> item { Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
            lines.isFailure -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Couldn't load the leaderboard.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { reload++ }) { Text("Try again") }
                }
            }
            lines.getOrThrow().isEmpty() -> item { Text("No results yet. Run the test and post yours to start the board.", Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> {
                val all = lines.getOrThrow()
                val top = all.maxOf { if (test == 0 && order == 1) it.bench!!.multiCore else it.first }.coerceAtLeast(1)
                item {
                    val first = all.first()
                    val multi = test == 0 && order == 1
                    LeaderCard(
                        shortName(first.device), "%,d".format(if (multi) first.bench!!.multiCore else first.first),
                        if (test != 0) "Score" else if (multi) "Multi-core" else if (order == 2) "Overall" else "Single-core",
                        onClick = first.bench?.let { b -> { open = b } },
                    )
                }
                if (all.size > 1) item {
                    RowsPanel(
                        listOf(row { BoardHead(if (test == 0) (if (order == 2) "Overall" else "Single") else "Score", when (test) { 0 -> "Multi"; 1 -> "Stability"; else -> "Speed" }) }) +
                            all.drop(1).mapIndexed { i, l ->
                                row { BoardLine(i + 2, l, (if (test == 0 && order == 1) l.bench!!.multiCore else l.first).toFloat() / top, onClick = l.bench?.let { b -> { open = b } }) }
                            },
                    )
                }
                item {
                    Text(
                        if (test == 2) "Median camera score per model: speed and video, not photo quality." else "Each phone shows its median. Only runs that Google Play confirmed, on battery, are counted.",
                        Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (test == 0 && all.size >= 2) item { CompareTwo(all.mapNotNull { it.bench }) }
            }
        }
    }
}

/** A word with an arrow that opens a short menu. */
@Composable
private fun Picker(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable { shown = true }.height(44.dp).padding(start = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(options[selected], style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), maxLines = 1)
            Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = shown, onDismissRequest = { shown = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem(text = { Text(o, fontWeight = if (i == selected) FontWeight.SemiBold else null) }, onClick = { shown = false; onSelect(i) }) }
        }
    }
}

private val rankWidth = 24.dp
private val numberWidth = 62.dp

@Composable
private fun BoardHead(first: String, second: String) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Phone", Modifier.weight(1f).padding(start = rankWidth), style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1)
        listOf(first, second).forEach { Text(it, Modifier.width(numberWidth), style = MaterialTheme.typography.labelSmall, color = quiet, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun BoardLine(rank: Int, l: Line, share: Float, onClick: (() -> Unit)?) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Num("$rank", Modifier.width(rankWidth - 6.dp), size = 13, color = quiet, align = TextAlign.Start)
        Column(Modifier.weight(1f)) {
            Text(shortName(l.device), style = MaterialTheme.typography.bodyMedium, fontWeight = if (l.mine) FontWeight.SemiBold else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (l.mine) I18n.t("This phone") else l.chip, tr("{0} runs", l.runs).takeIf { l.runs > 1 }).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            ThinBar(share, highlighted = l.mine, modifier = Modifier.padding(top = 7.dp))
        }
        Num("%,d".format(l.first), Modifier.width(numberWidth))
        Num(l.second, Modifier.width(numberWidth), color = quiet)
    }
}

/** Two phones from the board, part by part. Starts with this phone when it's on the board. */
@Composable
private fun CompareTwo(all: List<BoardRow>) {
    val mine = all.indexOfFirst { it.modelCode.equals(android.os.Build.MODEL, ignoreCase = true) }
    var a by remember(all) { mutableIntStateOf(if (mine >= 0) mine else 0) }
    var b by remember(all) { mutableIntStateOf(if (mine == 0 || mine < 0) 1 else 0) }
    val names = all.map { it.device }
    val left = all[a]; val right = all[b]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Compare two phones")
        Column(Modifier.fillMaxWidth().panelSurface()) {
            listOf(Triple(names, a) { i: Int -> a = i }, Triple(names, b) { i: Int -> b = i }).forEach { (n, at, pick) ->
                Box(Modifier.padding(horizontal = 12.dp)) { Picker(n, at, pick) }
            }
            listOf(
                Triple("Single-core", left.singleCore as Int?, right.singleCore as Int?), Triple("Multi-core", left.multiCore as Int?, right.multiCore as Int?),
                Triple("GPU", left.gpu, right.gpu), Triple("Memory", left.memory, right.memory), Triple("Storage", left.storage, right.storage),
            ).forEach { (part, x, y) ->
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline)
                ReadoutRow(part) {
                    // The higher number of each pair stands out.
                    listOf(x to y, y to x).forEach { (own, other) ->
                        Num(own?.let { "%,d".format(it) } ?: "–", Modifier.width(numberWidth), color = if ((own ?: 0) >= (other ?: 0)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** A model's page: its medians from everyone who posted, and how this phone compares when it's the same model. */
@Composable
private fun DevicePage(row: BoardRow, onClose: () -> Unit) {
    val mine = row.modelCode != null && row.modelCode.equals(android.os.Build.MODEL, ignoreCase = true)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        title = { Text(row.device) },
        text = {
            Column {
                Text(listOfNotNull(row.chip, row.modelCode, "${row.runs} run${if (row.runs == 1) "" else "s"}").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ReadingRow("Overall (median)", com.phonefuturist.labs.shared.Reading.Available(row.overall), { "%,d".format(it) }, divider = false)
                ReadingRow("CPU single-core", com.phonefuturist.labs.shared.Reading.Available(row.singleCore), { "%,d".format(it) })
                ReadingRow("CPU multi-core", com.phonefuturist.labs.shared.Reading.Available(row.multiCore), { "%,d".format(it) })
                row.gpu?.let { ReadingRow("GPU", com.phonefuturist.labs.shared.Reading.Available(it), { v -> "%,d".format(v) }) }
                row.memory?.let { ReadingRow("Memory", com.phonefuturist.labs.shared.Reading.Available(it), { v -> "%,d".format(v) }) }
                row.storage?.let { ReadingRow("Storage", com.phonefuturist.labs.shared.Reading.Available(it), { v -> "%,d".format(v) }) }
                if (mine) Text("This is your phone's model.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        },
    )
}
