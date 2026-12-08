package com.phonefuturist.labs.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.fingerprint.ThermalSession
import com.phonefuturist.labs.fingerprint.thermalSessions
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * PF Thermal Intelligence: how this phone heats up, when it slows, how far it falls and how
 * fast it recovers, across every throttling session. Measured on this phone; the Thermal
 * Simulator (a model of hypothetical phones) stays a separate tool.
 */
@Composable
fun ThermalScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val sessions = remember { LabStore.thermalSessions(context) }
    val latest = sessions.firstOrNull()
    val previous = sessions.getOrNull(1)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Thermal Intelligence", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(
                    "How your phone heats up, when it starts slowing, how far it falls and how quickly it recovers, from your own throttling tests.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (latest == null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("No sessions yet. Run the throttling test with Measure recovery on; 10 minutes is a good start.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { open(Screen.Throttle) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Open the throttling test") }
                    }
                }
            }
            return@LazyColumn
        }
        item { Verdict(latest) }
        item { InfoGroup("Latest session", insights(latest)) }
        if (previous != null) item { Compare(latest, previous) }
        if (sessions.size >= 2) item {
            val ordered = sessions.reversed()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Sustained speed across sessions", Modifier.padding(start = 4.dp))
                Card(Modifier.fillMaxWidth()) {
                    LineChart(
                        series = listOf(
                            Series(I18n.t("Lowest vs best window"), ordered.map { (it.stability * 100).toFloat() }, MaterialTheme.colorScheme.primary),
                            Series(I18n.t("After rest"), ordered.map { s -> s.recoveryShare?.let { (it * 100).toFloat() } }, MaterialTheme.colorScheme.secondary),
                        ),
                        yMin = 0f, yMax = 100f, yLabel = { "${it.roundToInt()}%" },
                        describe = I18n.t("Sustained speed across sessions"),
                    )
                }
            }
        }
        item { SectionLabel("Sessions", Modifier.padding(start = 4.dp)) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    sessions.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                androidx.compose.material3.Text(
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.at)),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(tr("{0}-minute test", s.minutes) + (s.tempRiseC?.let { " · " + String.format(Locale.US, "+%.1f °C", it) } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            androidx.compose.material3.Text(pct(s.stability), style = Mono.copy(fontSize = 16.sp))
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Temperatures are the battery's: Android doesn't share chip temperatures or a heat map. Thermal status is what Android itself reports. The Flight Recorder keeps the full timeline of each session.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun pct(v: Double) = "${(v * 100).roundToInt()}%"
private fun mmss(sec: Int) = "${sec / 60}:${"%02d".format(sec % 60)}"

@Composable
private fun Verdict(s: ThermalSession) {
    GlassHero(Modifier.fillMaxWidth()) {
        SectionLabel("Sustained speed")
        androidx.compose.material3.Text(pct(s.stability), style = Mono.copy(fontSize = 44.sp))
        val recovers = s.recoveryShare?.let { it >= 0.95 }
        Text(
            when {
                s.stability >= 0.9 -> "Cool under pressure: it keeps nearly all of its speed under long load."
                s.stability >= 0.75 -> if (recovers == true) "Slows when hot, but bounces back quickly after a rest." else "Slows noticeably when hot and takes a while to recover."
                else -> if (recovers == true) "Throttles hard under long load, though short bursts stay fast." else "Throttles hard and stays slow while it's warm. Expect long games and exports to suffer."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun insights(s: ThermalSession): List<Pair<String, String>> = listOfNotNull(
    I18n.t("Test length") to tr("{0} min", s.minutes),
    I18n.t("Starts slowing (below 90%)") to (s.throttleAtSec?.let { tr("after {0}", mmss(it)) } ?: I18n.t("Never")),
    I18n.t("Lowest vs best window") to pct(s.stability),
    I18n.t("At the end") to pct(s.finalShare),
    s.tempStartC?.let { a -> s.tempEndC?.let { b -> I18n.t("Battery temperature") to String.format(Locale.US, "%.0f → %.0f °C", a, b) } },
    s.tempRiseC?.let { I18n.t("Heating rate") to String.format(Locale.US, "%.1f °C/min", it / s.minutes) },
    I18n.t("Android thermal status") to (s.worstThermal?.let { w -> I18n.t(w) + (s.hotAtSec?.let { " · " + tr("from {0}", mmss(it)) } ?: "") } ?: I18n.t("Not reported")),
    s.recoveryShare?.let { I18n.t("Speed after a 2-minute rest") to pct(it) },
    s.recoveryTempDropC?.let { I18n.t("Battery cooled by") to String.format(Locale.US, "%.1f °C", it) },
)

@Composable
private fun Compare(a: ThermalSession, b: ThermalSession) {
    val rows = listOfNotNull(
        Triple("Lowest vs best window", a.stability, b.stability),
        Triple("At the end", a.finalShare, b.finalShare),
        a.recoveryShare?.let { x -> b.recoveryShare?.let { y -> Triple("After rest", x, y) } },
    )
    InfoGroup(
        "Compared with the previous session",
        rows.map { (label, x, y) ->
            val d = ((x - y) * 100).roundToInt()
            I18n.t(label) to "${pct(x)}  (" + (if (d >= 0) "+" else "") + d + ")"
        } + listOfNotNull(
            if (a.minutes != b.minutes) I18n.t("Note") to I18n.t("Different test lengths") else null,
        ),
    )
}
