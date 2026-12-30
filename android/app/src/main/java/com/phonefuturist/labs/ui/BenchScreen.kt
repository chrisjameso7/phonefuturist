package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.share.ShareSpec

import com.phonefuturist.labs.share.ShareScore

import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr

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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonefuturist.labs.bench.BenchResult
import com.phonefuturist.labs.bench.BenchState
import com.phonefuturist.labs.bench.BenchViewModel
import com.phonefuturist.labs.bench.PostState
import com.phonefuturist.labs.bench.ResultPoster
import com.phonefuturist.labs.shared.AppPost
import com.phonefuturist.labs.bench.Stage
import com.phonefuturist.labs.shared.BenchScoring
import com.phonefuturist.labs.shared.Reading
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BenchScreen(vm: BenchViewModel, large: Boolean) {
    val state by vm.state.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val posts by vm.posts.collectAsStateWithLifecycle()

    val view = LocalView.current
    DisposableEffect(state is BenchState.Running) {
        view.keepScreenOn = state is BenchState.Running
        onDispose { view.keepScreenOn = false }
    }

    val pad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)
    val main: LazyListScope.() -> Unit = {
        item { PageHeader("PF Bench") }
        when (val s = state) {
            is BenchState.Running -> item { RunningCard(s, onCancel = vm::cancel) }
            is BenchState.Failed -> item { FailedCard(s.message, onRetry = vm::start) }
            else -> item { StartCard(onStart = vm::start) }
        }
        if (state !is BenchState.Running && history.isNotEmpty()) {
            val comparable = history.filter { it.version == history.first().version }.reversed()
            if (comparable.size >= 2) item {
                if (Pro.locked) ProTeaser("See how your scores change over time.")
                else HistoryChart(listOf("Single-core" to comparable.map { it.singleCore }, "Multi-core" to comparable.map { it.multiCore }))
            }
            item { SectionLabel("Your runs", Modifier.padding(start = 4.dp, top = 8.dp)) }
            items(history, key = { it.timestamp }) { r -> HistoryRow(r, selected = (state as? BenchState.Done)?.result == r, onClick = { vm.show(r) }) }
        }
    }
    val done = state as? BenchState.Done
    // The run to compare with: the newest older one measured the same way.
    val before = done?.result?.let { r -> history.firstOrNull { it.version == r.version && it.timestamp < r.timestamp } }
    // Back from a result returns to the runs list before leaving PF Bench.
    androidx.activity.compose.BackHandler(enabled = done != null) { vm.reset() }
    val corePost = savedPost("bench:${done?.result?.timestamp ?: 0}")
    val realPost = savedPost("full:${done?.result?.timestamp ?: 0}")
    // A run isn't fully posted until its real work is too.
    val donePost = if (done?.result?.real?.complete == true && realPost == PostState.Idle) PostState.Idle else corePost

    if (large) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(Modifier.weight(1f), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp), content = main)
            LazyColumn(Modifier.weight(1f), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (done != null) resultItems(done.result, before, posts[done.result.timestamp] ?: donePost, onPost = { vm.post(done.result) }, onRunAgain = vm::start, onDelete = { vm.delete(done.result) })
                else item { StagesCard(null) }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (done != null) {
                item { PageHeader(runDate(done.result.timestamp), parent = "PF Bench", onBack = vm::reset) }
                resultItems(done.result, before, posts[done.result.timestamp] ?: donePost, onPost = { vm.post(done.result) }, onRunAgain = vm::start, onDelete = { vm.delete(done.result) })
            } else main()
        }
    }
}

@Composable
private fun StartCard(onStart: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val warnings = androidx.compose.runtime.remember { com.phonefuturist.labs.bench.BenchRunner(context).warnings() }
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            warnings.forEach { w ->
                Text("• $w", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Text("About 6 minutes. Your scores come in the first minute, then real work like photos, maps and documents.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Text("Unplug, close other apps and start above 20% battery.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Run PF Bench", fontWeight = FontWeight.SemiBold) }
        }
    }
    StagesCard(null)
}

@Composable
private fun StagesCard(running: BenchState.Running?) {
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Stage.entries.forEach { st ->
                val now = running?.stage
                val doneStage = now != null && st.ordinal < now.ordinal
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        st == now -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                        doneStage -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                        else -> androidx.compose.material3.Text("%02d".format(st.ordinal + 1), Modifier.width(20.dp), style = Mono.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(st.label, fontWeight = if (st == now) FontWeight.SemiBold else FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
                        Text(st.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningCard(s: BenchState.Running, onCancel: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val total = Stage.progress(s.stage, s.progress)
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(s.step ?: "Running · ${s.stage.label}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            s.scores?.let { r ->
                ReadingRow("CPU single-core", Reading.Available(r.singleCore), { "%,d".format(it) }, divider = false)
                ReadingRow("CPU multi-core", Reading.Available(r.multiCore), { "%,d".format(it) })
            }
            LinearProgressIndicator(progress = { total }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
            Text("You can leave the app. The test keeps running.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onCancel, enabled = !s.stopping, modifier = Modifier.fillMaxWidth()) {
                Text(if (s.stopping) "Finishing…" else if (s.scores != null) "Finish now, keep the scores" else "Cancel")
            }
        }
    }
    StagesCard(s)
}

@Composable
private fun FailedCard(message: String, onRetry: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Run not counted", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        }
    }
}

@Composable
private fun HistoryRow(r: BenchResult, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .panelSurface()
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.timestamp)), style = MaterialTheme.typography.bodyMedium)
            Text(conditions(r), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Num("%,d / %,d".format(r.singleCore, r.multiCore))
    }
}

internal fun conditions(r: BenchResult): String = listOfNotNull(
    r.startTempC?.let { String.format(Locale.US, "%.0f °C start", it) },
    if (r.charging) "charging" else null,
    if (r.coverage < 1.0) "${Math.round(r.coverage * 100)}% coverage" else null,
).joinToString(" · ").ifEmpty { "Full run" }

/** "27 Dec, 13:08", in the phone's own order and clock. */
@Composable
internal fun runDate(at: Long): String {
    val flags = android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or
        android.text.format.DateUtils.FORMAT_ABBREV_MONTH or android.text.format.DateUtils.FORMAT_NO_YEAR
    return android.text.format.DateUtils.formatDateTime(androidx.compose.ui.platform.LocalContext.current, at, flags)
}

private fun LazyListScope.resultItems(r: BenchResult, before: BenchResult?, post: PostState, onPost: () -> Unit, onRunAgain: () -> Unit, onDelete: () -> Unit) {
    item { ResultActions(onRunAgain, { info -> benchShareSpec(r, info) }, onDelete) }
    item { Scores(r, before) }
    item { PartsTable(r, before) }
    item { AmongPhones(r) }
    item { RunDetails(r) }
    item { PostResultCard(AppPost.boardReason(r.charging, r.coverage), post, onPost) }
    realWorkItems(r)
    item { SystemInfoSections(rememberSystemInfo()) }
    item {
        DetailGroup("CPU") {
            r.clusters.forEachIndexed { i, c ->
                ReadingRow("Cluster ${i + 1} · ${c.cores} × ${c.maxMhz?.let { "$it MHz" } ?: "?"}", Reading.Available(c.score), { "%,d".format(it) }, divider = i > 0)
            }
            r.clusters.forEachIndexed { i, c ->
                c.singleAvgMhz?.let { ReadingRow("Cluster ${i + 1} clock during single-core", Reading.Available(it), { mhz -> "$mhz MHz avg" + (c.maxMhz?.let { m -> " of $m" } ?: "") }) }
            }
            r.singleSpread?.let { ReadingRow("Run-to-run spread", Reading.Available(it), { v -> String.format(Locale.US, "%.1f%%", v * 100) }) }
            r.scaling?.let { ReadingRow("All cores vs one fast core", Reading.Available(it), { v -> String.format(Locale.US, "%.2f×", v) }) }
            r.clusters.forEachIndexed { i, c ->
                c.multiAvgMhz?.let { ReadingRow("Cluster ${i + 1} clock during multi-core", Reading.Available(it), { mhz -> "$mhz MHz avg" + (c.maxMhz?.let { m -> " of $m" } ?: "") }) }
            }
            BenchScoring.workloads.forEachIndexed { i, w ->
                r.workloadMs.getOrNull(i)?.let { ReadingRow("${w.label} · ${w.detail}", Reading.Available(it), { ms -> String.format(Locale.US, "%,d · %.0f ms", BenchScoring.workloadScore(i, ms), ms) }) }
            }
            ReadingRow("Multi-core threads", Reading.Available(r.threads))
        }
    }
    item {
        DetailGroup("GPU, memory and storage") {
            ReadingRow("GPU", Reading.Available(r.gpuName ?: r.gpuSkipped ?: "Not run"), divider = false)
            r.gflops?.let { ReadingRow("Compute", Reading.Available(it), { g -> String.format(Locale.US, "%.0f GFLOPS · %s", g, r.gpuApi ?: "") }) }
            ReadingRow("Memory bandwidth", Reading.Available(r.memoryGbps), { String.format(Locale.US, "%.1f GB/s", it) })
            ReadingRow("Memory latency", Reading.Available(r.latencyNs), { String.format(Locale.US, "%.0f ns", it) })
            r.storageReadMbps?.let { ReadingRow("Sequential read", Reading.Available(it), { v -> String.format(Locale.US, "%.0f MB/s", v) }) }
            r.storageWriteMbps?.let { ReadingRow("Sequential write", Reading.Available(it), { v -> String.format(Locale.US, "%.0f MB/s", v) }) }
            r.storageIops?.let { ReadingRow("Random 4K read", Reading.Available(it), { v -> String.format(Locale.US, "%,.0f IOPS", v) }) }
            if (r.storageReadMbps != null && !r.storageDirect) {
                Text("This phone refused direct reads, so storage speeds may include RAM caching.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** What the phone does with real work: each test on one core and on every core. */
private fun LazyListScope.realWorkItems(r: BenchResult) {
    val real = r.real
    if (real == null) {
        r.realSkipped?.let { why -> item { DetailGroup("Real work") { Text(why, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) } } }
        return
    }
    item {
        DetailGroup("Real work") {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text("Test", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("One core", Modifier.weight(0.5f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("All cores", Modifier.weight(0.5f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            real.tests.forEach { t ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Column(Modifier.padding(vertical = 12.dp)) {
                    RealWorkRow(t.label, t.single, if (t.id == "gpu") null else t.multi)
                    Text(t.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Column(Modifier.padding(vertical = 12.dp)) { RealWorkRow("All CPU tests", real.singleCore, real.multiCore) }
            Text(
                buildString {
                    append(tr("Took {0} min {1} s. ", real.durationS / 60, real.durationS % 60))
                    if (!real.complete) append(I18n.t("The photo, GPU, Wikipedia and navigation tests need the Play Store version."))
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun RealWorkRow(label: String, one: Int, every: Int?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
    Text("%,d".format(one), Modifier.weight(if (every == null) 1f else 0.5f), style = Mono.copy(fontSize = 16.sp))
    if (every != null) Text("%,d".format(every), Modifier.weight(0.5f), style = Mono.copy(fontSize = 16.sp))
}

@Composable
private fun DetailGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Panel(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 2.dp), spacing = 0.dp) { content() }
    }
}

/** Multi-core and single-core lead; they count up when a result appears. */
@Composable
private fun Scores(r: BenchResult, before: BenchResult?) {
    val reveal = remember(r.timestamp) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(r.timestamp) { reveal.animateTo(1f, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    fun note(now: Int, then: Int?): String = when {
        then == null -> I18n.t("First run")
        now > then -> tr("{0} more than last run", "%,d".format(now - then))
        now < then -> tr("{0} less than last run", "%,d".format(then - now))
        else -> I18n.t("Same as last run")
    }
    ScoreHero(r.multiCore, note(r.multiCore, before?.multiCore), r.singleCore, note(r.singleCore, before?.singleCore), reveal.value)
}

/** Every part with its score, and the run before beside it. */
@Composable
private fun PartsTable(r: BenchResult, before: BenchResult?) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun head(text: String, m: Modifier) = Text(text, m, style = MaterialTheme.typography.labelSmall, color = quiet, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    @Composable fun line(name: String, now: Int?, then: Int?, why: String? = null) = ReadoutRow(name, if (now == null) why ?: "Not run" else null) {
        Num(now?.let { "%,d".format(it) } ?: "–", Modifier.width(58.dp))
        if (before != null) {
            Num(then?.let { "%,d".format(it) } ?: "–", Modifier.width(58.dp), color = quiet)
            if (now != null && then != null) ChangeText(now, then, Modifier.width(48.dp)) else Num("", Modifier.width(48.dp))
        }
    }
    RowsPanel(listOf(
        row {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Part", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = quiet)
                head("Score", Modifier.width(58.dp))
                if (before != null) { head("Last run", Modifier.width(58.dp)); head("Change", Modifier.width(48.dp)) }
            }
        },
        row { line("Overall", r.overall, before?.overall) },
        row { line("GPU", r.gpu, before?.gpu, r.gpuSkipped) },
        row { line("Memory", r.memory, before?.memory) },
        row { line("Storage · not in overall", r.storage, before?.storage, r.storageSkipped) },
    ))
}

/** Where this score sits among the models on the public board. Shows nothing when it can't be loaded. */
@Composable
private fun AmongPhones(r: BenchResult) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var rows by remember { androidx.compose.runtime.mutableStateOf<List<com.phonefuturist.labs.bench.BoardRow>>(emptyList()) }
    LaunchedEffect(Unit) {
        val form = com.phonefuturist.labs.device.DeviceReader(context).profile().formFactor.name.lowercase()
        rows = com.phonefuturist.labs.bench.fetchBoard(form).getOrDefault(emptyList())
    }
    val others = rows.filterNot { it.modelCode.equals(android.os.Build.MODEL, ignoreCase = true) }
    if (others.isEmpty()) return
    val best = maxOf(others.maxOf { it.multiCore }, r.multiCore)
    val ranked = others.sortedByDescending { it.multiCore }
    // The nearest phone on each side, and the fastest one, so the bars mean something.
    val near = listOfNotNull(ranked.first(), ranked.lastOrNull { it.multiCore > r.multiCore }, ranked.firstOrNull { it.multiCore <= r.multiCore }).distinct()
    val bars = (near.map { Triple(shortName(it.device), it.multiCore, false) } + Triple(I18n.t("This phone"), r.multiCore, true)).sortedByDescending { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Among other phones", tr("{0} tested", others.size))
        Column(Modifier.fillMaxWidth().panelSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            bars.forEach { (name, score, mine) -> CompareBar(name, score, best, mine) }
            Text(tr("Faster than {0} of {1}, multi-core", others.count { it.multiCore < r.multiCore }, others.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The conditions a run happened in, said plainly, with a warning when they hurt it. */
@Composable
private fun RunDetails(r: BenchResult) {
    fun c(v: Double?) = v?.let { String.format(Locale.US, "%.0f", it) } ?: "?"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Run details")
        Panel(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp), spacing = 0.dp) {
            val warn = com.phonefuturist.labs.ui.theme.LocalPfExtras.current.warn
            InfoRow("Power", if (r.charging) "Charging" else "On battery", divider = false, valueColor = if (r.charging) warn else MaterialTheme.colorScheme.onSurface)
            r.singleSpread?.let { InfoRow("Steadiness", if (r.unsteady) "Unsteady" else "Steady", valueColor = if (r.unsteady) warn else MaterialTheme.colorScheme.onSurface) }
            if (r.coverage < 1.0) InfoRow("Tests that ran", "${Math.round(r.coverage * 100)}%", valueColor = warn)
            InfoRow("Battery temperature", "${c(r.startTempC)} → ${c(r.endTempC)} °C")
            InfoRow("Thermal status", listOf(r.thermalStart, r.thermalEnd).joinToString(" → ") { it?.let(I18n::t) ?: "?" })
            if (r.powerSaver) InfoRow("Battery saver", "On", valueColor = warn)
            InfoRow("Duration", String.format(Locale.US, "%.0f s", r.durationS))
            InfoRow("Version", r.version.replace("pf-bench-native-", "PF Bench "))
        }
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        if (r.unsteady) Text("The speed moved around during this run. Close other apps and run it again for a cleaner score.", Modifier.padding(horizontal = 4.dp), color = quiet, style = MaterialTheme.typography.bodySmall)
        Text("Scores are provisional until calibration.", Modifier.padding(horizontal = 4.dp), color = quiet, style = MaterialTheme.typography.bodySmall)
    }
}

/** Shows "Posted" for a result this phone already posted, even after the screen was closed. */
@Composable
fun savedPost(key: String): PostState {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(key) { ResultPoster.saved(context, key)?.let { PostState.Done(it) } ?: PostState.Idle }
}

@Composable
fun PostResultCard(reason: String?, post: PostState, onPost: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Leaderboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            when (post) {
                PostState.Idle -> {
                    Text(
                        reason ?: "Post anonymously. The board shows each model's median.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = onPost, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Post result") }
                    // Only seen when a run wasn't posted by itself, so the setting behind that is right here.
                    com.phonefuturist.labs.settings.AppSettings.let { ToggleRow(I18n.t("Post results automatically"), it.autoPost, it::changeAutoPost) }
                }
                PostState.Posting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Posting…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is PostState.Done -> when (val o = post.outcome) {
                    is ResultPoster.Outcome.Posted -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when {
                                !o.counted -> I18n.t("Posted, but it won't count on the board.") + " " + I18n.t(o.reason ?: reason ?: "Google Play couldn't confirm this is the Play Store app on a genuine phone.")
                                o.verified -> "Posted and verified by Google Play."
                                else -> "Posted."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                        )
                        // Nothing about the run itself stops it counting, so asking Play again can fix it.
                        if (!o.counted && reason == null) {
                            o.playError?.let { Text(tr("Play error {0}", it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                            OutlinedButton(onClick = onPost, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                        }
                    }
                    is ResultPoster.Outcome.Refused -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(o.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onPost, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                    }
                }
            }
        }
    }
}

private fun benchShareSpec(r: BenchResult, info: com.phonefuturist.labs.device.SystemInfo) = ShareSpec(
    test = "PF Bench",
    device = info.displayName,
    chip = info.chip,
    system = "${info.modelId} · ${info.summary()}",
    hero = ShareScore("Single-core", r.singleCore),
    headline = listOf(ShareScore("Multi-core", r.multiCore)),
    scores = listOfNotNull(
        ShareScore("Overall", r.overall),
        r.gpu?.let { ShareScore("GPU", it) }, ShareScore("Memory", r.memory), r.storage?.let { ShareScore("Storage", it) },
    ) + r.clusters.mapIndexed { i, c -> ShareScore("Cluster ${i + 1} (${c.cores} cores)", c.score) },
    footnote = r.version,
    timestamp = r.timestamp,
    info = info,
    run = benchRunRows(r),
)

private fun benchRunRows(r: BenchResult): List<Pair<String, String>> = listOfNotNull(
    "Duration" to String.format(java.util.Locale.US, "%.0f s", r.durationS),
    "Threads" to "${r.threads}",
    r.real?.let { "Real work, one core / all cores" to "%,d / %,d".format(it.singleCore, it.multiCore) },
    r.gpuName?.let { "GPU" to listOfNotNull(it, r.gpuApi).joinToString(" · ") },
    "Memory bandwidth" to String.format(java.util.Locale.US, "%.1f GB/s", r.memoryGbps),
    r.storageReadMbps?.let { rd -> "Storage read / write" to String.format(java.util.Locale.US, "%.0f / %.0f MB/s", rd, r.storageWriteMbps ?: 0.0) },
    r.startTempC?.let { t -> "Battery temperature" to (String.format(java.util.Locale.US, "%.1f °C", t) + (r.endTempC?.let { e -> String.format(java.util.Locale.US, " → %.1f °C", e) } ?: "")) },
    "Charger" to if (r.charging) "Plugged in" else "Not plugged in",
    if (r.powerSaver) "Battery saver" to "On" else null,
    if (r.unsteady) "Steadiness" to "Unsteady: scores varied between runs" else null,
)
