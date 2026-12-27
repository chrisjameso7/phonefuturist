package com.phonefuturist.labs.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.bench.SITE
import com.phonefuturist.labs.i18n.tr
import com.phonefuturist.labs.pro.Pro
import com.phonefuturist.labs.pro.ProFeature

private val inPro = listOf(
    "Camera Lab" to "Speed breakdown, video, sharpness and X-ray",
    "Long tests" to "10 and 20 minute throttling, recovery check and PF Volume stress",
    "History" to "Charts and comparisons for PF Bench, camera and heat",
    "Flight Recorder" to "Every run, with export",
    "Battery" to "Recorded charging curves and drain",
    "Device Passport" to "Signed reports you can share",
)

@Composable
fun ProScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    fun browse(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    fun buy(id: String) { (context as? Activity)?.let { Pro.buy(it, id) } }
    val monthly = Pro.monthlyPrice
    val lifetime = Pro.lifetimePrice

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { PageHeader("PF Labs Pro") }
        item {
            Text(
                if (Pro.active) "Pro is on. Thank you for supporting PF Labs." else "The free tests tell you how good your phone is. Pro tells you why.",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        item {
            Panel(padding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), spacing = 0.dp) {
                inPro.forEach { (name, what) ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        Text(what, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (lifetime != null && Pro.playPlan != Pro.LIFETIME && !(Pro.accountPro && Pro.playPlan == null)) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(tr("Pay once, {0}", lifetime), Modifier.fillMaxWidth()) { buy(Pro.LIFETIME) }
                Text(
                    if (Pro.playPlan == Pro.MONTHLY) "Yours for good. Cancel the monthly plan in Google Play after you buy this." else "Yours for good. No renewals.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (monthly != null && !Pro.active) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(tr("{0} a month", monthly), Modifier.fillMaxWidth(), primary = false) { buy(Pro.MONTHLY) }
                Text(
                    tr("Renews every month at {0} until you cancel. Cancel any time in Google Play.", monthly),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (monthly == null && lifetime == null && !Pro.active) item {
            Text("Google Play isn't offering Pro on this phone right now.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Pro.note?.let { n ->
            item {
                Text(
                    when (n) {
                        Pro.Note.Pending -> "Your payment is still processing. Pro turns on when Google Play confirms it."
                        Pro.Note.Failed -> "Google Play couldn't finish that. Try again."
                        Pro.Note.NothingToRestore -> "No Pro purchase found on this Google account."
                        Pro.Note.Restored -> "Pro is restored."
                    },
                    color = if (n == Pro.Note.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                )
            }
        }
        if (com.phonefuturist.labs.account.AccountRepository.get(context).session.value == null) item {
            Panel {
                Text("Sign in to keep Pro with your PhoneFuturist account.", style = MaterialTheme.typography.bodyMedium)
                PillButton("Sign in", Modifier.fillMaxWidth(), primary = false) { open(Screen.Account) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { Pro.restore() }) { Text("Restore purchase") }
                if (Pro.playPlan == Pro.MONTHLY) TextButton(onClick = {
                    browse("https://play.google.com/store/account/subscriptions?sku=${Pro.MONTHLY}&package=${context.packageName}")
                }) { Text("Manage plan") }
                TextButton(onClick = { browse("$SITE/privacy/labs") }) { Text("Privacy") }
            }
        }
    }
}

/** Runs a Pro tool, or explains Pro once the free try is used. A try in progress is never cut off. */
@Composable
fun ProGate(feature: ProFeature, title: String, what: String, content: @Composable () -> Unit) {
    val allowed by rememberSaveable { mutableStateOf(Pro.canUse(feature)) }
    if (allowed || !Pro.locked) { content(); return }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { PageHeader(title) }
        item { ProTeaser(what, "You've used your free try.") }
    }
}

/** Says what Pro adds here, with one way to get it. */
@Composable
fun ProTeaser(what: String, note: String = "") {
    Panel {
        MonoCaps("PF Labs Pro")
        Text(what, style = MaterialTheme.typography.titleMedium)
        Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        PillButton("See Pro", Modifier.fillMaxWidth()) { Pro.show() }
    }
}

/** One line beside a Pro option inside a free tool. */
@Composable
fun ProNote(feature: ProFeature, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pro.tag(feature)?.let { Tag(it) }
        Text(
            if (Pro.canUse(feature)) "This is part of Pro. Your first one is free." else text,
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
    }
}
