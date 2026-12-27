package com.phonefuturist.labs.ui

import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.passport.Check
import com.phonefuturist.labs.passport.CheckStatus
import com.phonefuturist.labs.passport.Passport
import com.phonefuturist.labs.passport.PassportCheck
import com.phonefuturist.labs.passport.PassportShare
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Device Passport: a dated health check of this phone, compared with the last one, shareable as a signed report. */
@Composable
fun PassportScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(Passport.history(context)) }
    var running by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var sharedTick by remember { mutableStateOf(0) }
    val share = remember { PassportShare(context) }
    val latest = history.firstOrNull()
    val previous = history.getOrNull(1)

    fun run() {
        running = true; message = null
        scope.launch {
            val c = runCatching { Passport.run(context) }.getOrNull()
            if (c != null) { Passport.save(context, c); history = Passport.history(context) }
            else message = I18n.t("The check couldn't finish. Try again.")
            running = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PageHeader("Device Passport")
                Text("A dated health check of this phone that you can keep or share.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (latest == null) {
            item {
                GlassHero(Modifier.fillMaxWidth()) {
                    MonoCaps("Before you buy, sell or repair")
                    Text("Software, battery, storage, cameras, sensors and speed in one check. About a minute.",
                        style = MaterialTheme.typography.titleMedium)
                    PillButton(if (running) "Checking…" else "Run a check", Modifier.fillMaxWidth(), enabled = !running, onClick = ::run)
                }
            }
        } else {
            item { Summary(latest, running, ::run) }
            item { SectionLabel("Checks", Modifier.padding(start = 4.dp)) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        latest.checks.forEachIndexed { i, c ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            CheckLine(c)
                        }
                    }
                }
            }
            if (previous != null) {
                val changes = compare(previous, latest)
                item { SectionLabel(I18n.t("Since ${date(previous.createdAt)}"), Modifier.padding(start = 4.dp, top = 4.dp)) }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        if (changes.isEmpty()) Text("Nothing has changed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else Column {
                            changes.forEachIndexed { i, (label, value) -> InfoRow(label, value, divider = i > 0) }
                        }
                    }
                }
            }
            item { SectionLabel("Share", Modifier.padding(start = 4.dp, top = 4.dp)) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val done = remember(latest.createdAt, sharedTick) { share.shared(latest) }
                        Text(
                            if (done == null) "Make a public link to this check. Google Play confirms it came from this app on this phone, unedited. Anyone with the link can see it."
                            else "This check has a public link. Anyone with it can see the report.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                        )
                        if (Pro.locked && done == null) ProNote(ProFeature.PassportShare, "Shareable reports are part of Pro.")
                        PillButton(
                            when { sharing -> "Signing…"; done == null -> "Share signed report"; else -> "Share link" },
                            Modifier.fillMaxWidth(), enabled = !sharing, icon = Icons.Rounded.Share,
                        ) {
                            if (done == null && !Pro.canUse(ProFeature.PassportShare)) { Pro.show(); return@PillButton }
                            sharing = true; message = null
                            scope.launch {
                                when (val r = share.share(latest)) {
                                    is PassportShare.Result.Shared -> {
                                        sharedTick++; Pro.markTried(ProFeature.PassportShare)
                                        if (!r.verified) message = I18n.t("Shared. Google Play couldn't verify this phone, so the report says Not verified.")
                                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                            .putExtra(Intent.EXTRA_TEXT, I18n.t("Device Passport for my ${latest.model}: ${r.url}"))
                                        context.startActivity(Intent.createChooser(send, null))
                                    }
                                    is PassportShare.Result.Failed -> message = I18n.t(r.message)
                                }
                                sharing = false
                            }
                        }
                        if (done != null) PillButton("Remove public link", Modifier.fillMaxWidth(), primary = false, enabled = !sharing) {
                            sharing = true
                            scope.launch {
                                message = if (share.remove(latest)) I18n.t("Link removed.") else I18n.t("Couldn't remove the link. Check your connection.")
                                sharedTick++; sharing = false
                            }
                        }
                    }
                }
            }
        }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodyMedium) } }
        item {
            Text(
                "What Android reports on the day of the check. Battery capacity is an estimate from the phone's own charge counter. Hidden by this phone means the maker doesn't let apps read it. Checks stay on this phone unless you share one.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun date(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(ms))

@Composable
private fun Summary(c: PassportCheck, running: Boolean, run: () -> Unit) {
    GlassHero(Modifier.fillMaxWidth()) {
        MonoCaps(date(c.createdAt))
        Text("${c.maker} ${c.model}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            when (c.warnings) { 0 -> I18n.t("Nothing needs attention."); 1 -> I18n.t("1 thing needs attention."); else -> I18n.t("${c.warnings} things need attention.") },
            color = if (c.warnings == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleMedium,
        )
        PillButton(if (running) "Checking…" else "Run a new check", Modifier.fillMaxWidth(), primary = false, enabled = !running, icon = Icons.Rounded.Refresh, onClick = run)
    }
}

@Composable
private fun CheckLine(c: Check) {
    val (mark, fill) = when (c.status) {
        CheckStatus.Ok -> "✓" to MaterialTheme.colorScheme.primary
        CheckStatus.Warn -> "!" to MaterialTheme.colorScheme.error
        CheckStatus.Info -> "•" to Color.Transparent
        CheckStatus.Unknown -> "?" to Color.Transparent
        CheckStatus.Todo -> "–" to Color.Transparent
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.padding(top = 1.dp).size(22.dp).background(fill, RoundedCornerShape(7.dp))
                .border(1.dp, if (fill == Color.Transparent) MaterialTheme.colorScheme.outline else fill, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(mark, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                color = if (fill == Color.Transparent) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.label, fontWeight = FontWeight.SemiBold)
            if (c.detail.isNotEmpty()) Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(c.value, style = Mono.copy(fontSize = 14.sp), textAlign = TextAlign.End, modifier = Modifier.weight(0.9f),
            color = if (c.status == CheckStatus.Unknown || c.status == CheckStatus.Todo) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
    }
}

/** What moved between two checks, in plain words. Only numbers both checks have. */
private fun compare(old: PassportCheck, new: PassportCheck): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    fun pair(key: String): Pair<Double, Double>? {
        val a = old.metrics[key] ?: return null; val b = new.metrics[key] ?: return null
        return a to b
    }
    fun signed(d: Double, unit: String) = (if (d > 0) "+" else "−") + "${abs(d).roundToInt()}$unit"
    pair("capacityPct")?.let { (a, b) -> if (abs(b - a) >= 1) out += I18n.t("Battery capacity") to "${a.roundToInt()}% → ${b.roundToInt()}%" }
    pair("cycles")?.let { (a, b) -> if (b != a) out += I18n.t("Charge cycles") to signed(b - a, "") }
    pair("storageFreeGb")?.let { (a, b) -> if (abs(b - a) >= 1) out += I18n.t("Free storage") to signed(b - a, " GB") }
    pair("benchOverall")?.let { (a, b) -> if (b != a) out += "PF Bench" to "${a.roundToInt()} → ${b.roundToInt()}" }
    if (old.securityPatch != new.securityPatch && new.securityPatch != null) out += I18n.t("Security update") to (new.securityPatch)
    if (old.android != new.android) out += "Android" to "${old.android} → ${new.android}"
    new.checks.forEach { c ->
        val before = old.checks.firstOrNull { it.id == c.id }
        if (before != null && before.status != CheckStatus.Warn && c.status == CheckStatus.Warn) out += c.label to I18n.t("New warning")
    }
    return out
}
