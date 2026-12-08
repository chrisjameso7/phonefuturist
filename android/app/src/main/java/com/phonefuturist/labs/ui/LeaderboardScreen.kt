package com.phonefuturist.labs.ui

import com.phonefuturist.labs.i18n.tr

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.phonefuturist.labs.bench.fetchBoard

private val forms = listOf("phone" to "Phones", "foldable" to "Foldables", "tablet" to "Tablets")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen() {
    var form by rememberSaveable { mutableIntStateOf(0) }
    var test by rememberSaveable { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<Result<List<BoardRow>>?>(null) }
    var testRows by remember { mutableStateOf<Result<List<com.phonefuturist.labs.bench.TestBoardRow>>?>(null) }
    var open by remember { mutableStateOf<BoardRow?>(null) }
    open?.let { DevicePage(it, onClose = { open = null }) }
    LaunchedEffect(form, test, reload) {
        if (test == 0) { rows = null; rows = fetchBoard(forms[form].first) }
        else { testRows = null; testRows = com.phonefuturist.labs.bench.fetchTestBoard(tests[test].first, forms[form].first) }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Leaderboard", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                forms.forEachIndexed { i, (_, label) ->
                    SegmentedButton(selected = form == i, onClick = { form = i }, shape = SegmentedButtonDefaults.itemShape(i, forms.size)) { Text(label) }
                }
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                tests.forEachIndexed { i, (_, label) ->
                    SegmentedButton(selected = test == i, onClick = { test = i }, shape = SegmentedButtonDefaults.itemShape(i, tests.size)) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Text(
                when (test) {
                    1 -> "Median PF Bench Full multi-core score per model. Runs need the photo test and can't be on a charger."
                    2 -> "Median PF Volume score per model, from 1-minute runs. Runs on a charger don't count."
                    else -> "Median PF Bench score per model, from the PF Labs app. Runs on a charger don't count."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (test != 0) {
            val t = testRows
            when {
                t == null -> item { Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
                t.isFailure -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Couldn't load the leaderboard.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { reload++ }) { Text("Try again") }
                    }
                }
                t.getOrThrow().isEmpty() -> item { Text("No results yet. Run the test and post yours to start the board.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else -> itemsIndexed(t.getOrThrow()) { i, row -> TestBoardItem(i + 1, row, volume = test == 2) }
            }
            return@LazyColumn
        }
        val r = rows
        when {
            r == null -> item { Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
            r.isFailure -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Couldn't load the leaderboard.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { reload++ }) { Text("Try again") }
                }
            }
            r.getOrThrow().isEmpty() -> item { Text("No results yet. Run PF Bench and post yours to start the board.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> itemsIndexed(r.getOrThrow()) { i, row -> BoardItem(i + 1, row, onClick = { open = row }) }
        }
    }
}

private val tests = listOf("bench" to "PF Bench", "full" to "Full", "volume" to "Volume")

@Composable
private fun TestBoardItem(rank: Int, row: com.phonefuturist.labs.bench.TestBoardRow, volume: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("$rank", Modifier.width(24.dp), style = Mono.copy(fontSize = 14.sp), color = if (rank <= 3) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(row.device, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    row.chip,
                    if (volume) tr("Stability {0}%", row.b) else tr("Single-core {0}", "%,d".format(row.b)),
                    tr("{0} runs", row.runs),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("%,d".format(row.a), style = Mono.copy(fontSize = 16.sp))
    }
}

@Composable
private fun BoardItem(rank: Int, row: BoardRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("$rank", Modifier.width(24.dp), style = Mono.copy(fontSize = 14.sp), color = if (rank <= 3) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(row.device, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(row.chip, "${row.runs} run${if (row.runs == 1) "" else "s"}").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("%,d".format(row.overall), style = Mono.copy(fontSize = 16.sp))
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
                if (mine) Text("This is your phone's model. Run PF Bench to see how yours compares with the median.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        },
    )
}
