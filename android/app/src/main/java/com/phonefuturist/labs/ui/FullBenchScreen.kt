package com.phonefuturist.labs.ui

import com.phonefuturist.labs.share.ShareSpec

import com.phonefuturist.labs.share.ShareScore

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonefuturist.labs.bench.FullBenchViewModel
import com.phonefuturist.labs.bench.FullResult
import com.phonefuturist.labs.bench.FullState
import com.phonefuturist.labs.i18n.tr

@Composable
fun FullBenchScreen(vm: FullBenchViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    var showCredits by rememberSaveable { mutableStateOf(false) }
    val warnings = remember(state) { if (state is FullState.Idle) vm.warnings() else emptyList() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PF Bench Full", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Heavier, real-world tests: a game physics step, text and data processing, and editing real 12 MP photos. Takes about 3 to 5 minutes.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (vm.photos == null) item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Test data not installed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "The photo test needs the data that comes with the Google Play version. This copy will run the physics and text tests only.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        when (val s = state) {
            FullState.Idle -> {
                items(warnings) { w -> Text(w, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                item { Button(onClick = vm::start, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Run PF Bench Full", fontWeight = FontWeight.SemiBold) } }
            }
            is FullState.Running -> item {
                val p by animateFloatAsState(s.progress, spring(dampingRatio = 1f, stiffness = 120f), label = "progress")
                GlassHero(Modifier.fillMaxWidth()) {
                    Text(s.stage, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    Text("Keep the app open and the screen on. Don't touch the phone until it finishes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = vm::stop, modifier = Modifier.padding(top = 12.dp)) { Text("Stop") }
                }
            }
            is FullState.Failed -> item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Run not counted", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(s.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = vm::reset) { Text("Try again") }
                    }
                }
            }
            is FullState.Done -> {
                item { FullHero(s.result) }
                item { ShareButton { info -> fullShareSpec(s.result, info) } }
                item {
                    val r = s.result
                    val post by vm.post.collectAsState()
                    val reason = when {
                        r.photosMissing -> "Runs without the photo test don't count on the board."
                        r.charging -> "The charger is plugged in. Runs on a charger don't count on the leaderboard."
                        else -> null
                    }
                    PostResultCard(reason, post) { vm.postResult(r) }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                Text("Test", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("One core", Modifier.weight(0.5f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("All cores", Modifier.weight(0.5f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            s.result.tests.forEach { t ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                Column(Modifier.padding(vertical = 12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(t.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                        Text("%,d".format(t.single), Modifier.weight(0.5f), style = Mono.copy(fontSize = 16.sp))
                                        Text("%,d".format(t.multi), Modifier.weight(0.5f), style = Mono.copy(fontSize = 16.sp))
                                    }
                                    Text(t.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                item {
                    val r = s.result
                    Text(
                        buildString {
                            append(tr("{0} cores used", r.threads))
                            if (r.photoWorkers > 0) append(tr(", {0} photos at once (limited by free memory)", r.photoWorkers))
                            append(tr(". Took {0} min {1} s. ", r.durationS / 60, r.durationS % 60))
                            if (r.photosMissing) append(tr("Photo test skipped: test data not installed. "))
                            append(tr("Scores are provisional ({0}) and don't compare with regular PF Bench scores.", r.version))
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item { SystemInfoSections(rememberSystemInfo()) }
                items(s.result.warnings) { w -> Text(w, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                item { OutlinedButton(onClick = vm::reset, modifier = Modifier.fillMaxWidth()) { Text("Run again") } }
            }
        }
        vm.photos?.let { set ->
            item {
                Text(
                    if (showCredits) "Hide photo credits" else "Photo credits (${set.credits.size} photos from Wikimedia Commons)",
                    Modifier.clickable { showCredits = !showCredits }.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
                )
            }
            if (showCredits) items(set.credits) { c -> CreditRow(c.title, c.author, c.licence, c.source) }
        }
    }
}

@Composable
private fun FullHero(r: FullResult) {
    val reveal = remember(r) { Animatable(0f) }
    LaunchedEffect(r) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    GlassHero(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("Single-core" to r.singleCore, "Multi-core" to r.multiCore).forEach { (label, v) ->
                Column(Modifier.weight(1f)) {
                    Text("%,d".format((v * reveal.value).toInt()), style = Mono.copy(fontSize = 34.sp))
                    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CreditRow(title: String, author: String, licence: String, source: String) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source))) }.padding(vertical = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        Text("$author · $licence · cropped and resized", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
}

private fun fullShareSpec(r: FullResult, info: com.phonefuturist.labs.device.SystemInfo) = ShareSpec(
    test = "PF Bench Full",
    device = info.displayName,
    chip = info.chip,
    system = "${info.modelId} · ${info.summary()}",
    hero = ShareScore("Multi-core", r.multiCore),
    scores = listOf(ShareScore("Single-core", r.singleCore)) + r.tests.map { ShareScore(it.label, it.multi) },
    footnote = r.version,
)
