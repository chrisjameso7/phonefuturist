package com.phonefuturist.labs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonefuturist.labs.bench.BenchViewModel
import com.phonefuturist.labs.passport.Passport
import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.bench.BenchResult

/** Everything this phone has measured, newest first. */
@Composable
fun HistoryScreen(vm: BenchViewModel, openRun: (BenchResult) -> Unit, open: (Screen) -> Unit, onRunBench: () -> Unit) {
    val context = LocalContext.current
    val runs by vm.history.collectAsStateWithLifecycle()
    val results = rememberLastResults()
    val others = tools.filter { it.screen != Screen.Battery && it.screen != Screen.Passport && results[it.screen] != null }
    val checks = remember { Passport.history(context).sortedByDescending { it.createdAt } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageHeader("History") }
        if (runs.isEmpty() && others.isEmpty() && checks.isEmpty()) item {
            Panel {
                Text("No results yet", style = MaterialTheme.typography.titleMedium)
                Text("Every test you run is kept here, on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PillButton("Run PF Bench", Modifier.fillMaxWidth()) { onRunBench() }
            }
        }
        if (runs.isNotEmpty()) {
            item { SectionTitle("PF Bench", "Single-core, multi-core") }
            val comparable = runs.filter { it.version == runs.first().version }.reversed()
            if (comparable.size >= 2) item {
                if (Pro.locked) ProTeaser("See how your scores change over time.")
                else HistoryChart(listOf("Single-core" to comparable.map { it.singleCore }, "Multi-core" to comparable.map { it.multiCore }))
            }
            item {
                RowsPanel(runs.take(50).map { r ->
                    row { ReadoutRow(runDate(r.timestamp), conditions(r), onClick = { openRun(r) }) { Num("%,d / %,d".format(r.singleCore, r.multiCore)) } }
                })
            }
        }
        if (others.isNotEmpty()) {
            item { SectionTitle("Other tests", "Last result") }
            item { RowsPanel(others.map { t -> row { ReadoutRow(t.name, onClick = { t.screen?.let(open) }) { Num(results[t.screen].orEmpty()) } } }) }
        }
        if (checks.isNotEmpty()) {
            item { SectionTitle("Device Passport") }
            item { RowsPanel(checks.take(20).map { c -> row { ReadoutRow(runDate(c.createdAt), onClick = { open(Screen.Passport) }) { RowAction("Open") } } }) }
        }
    }
}
