package com.phonefuturist.labs.ui

import com.phonefuturist.labs.i18n.I18n
import com.phonefuturist.labs.i18n.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.device.Network
import com.phonefuturist.labs.device.SpeedResult
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.shared.Reason
import kotlinx.coroutines.launch
import java.util.Locale

private fun <T> opt(v: T?): Reading<T> = v?.let { Reading.Available(it) } ?: Reading.Unavailable(Reason.HiddenByPhone)

@Composable
fun NetworkScreen() {
    val context = LocalContext.current
    var info by remember { mutableStateOf(Network.info(context)) }
    var step by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Result<SpeedResult>?>(null) }
    val scope = rememberCoroutineScope()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Network", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Speed test")
                    val r = result
                    when {
                        step != null -> Text("Testing ${step!!.lowercase()}…", style = MaterialTheme.typography.titleMedium)
                        r?.isSuccess == true -> {
                            val s = r.getOrThrow()
                            Column {
                                ReadingRow("Download", Reading.Available(s.downMbps), { String.format(Locale.US, "%.1f Mbps", it) }, divider = false)
                                ReadingRow("Upload", Reading.Available(s.upMbps), { String.format(Locale.US, "%.1f Mbps", it) })
                                ReadingRow("Ping", Reading.Available(s.pingMs), { String.format(Locale.US, "%.0f ms", it) })
                            }
                        }
                        r?.isFailure == true -> Text("The test couldn't finish. Check your connection and try again.", color = MaterialTheme.colorScheme.error)
                    }
                    Text(
                        I18n.t("Measured against phonefuturist.com, so it shows your speed to a nearby Cloudflare server. Uses about 35 MB") + if (info.metered) I18n.t(" of your data plan.") else ".",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        enabled = step == null && info.transport != "Offline",
                        onClick = {
                            scope.launch {
                                result = null
                                result = Network.speedTest { step = it }
                                step = null
                                info = Network.info(context)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(if (result == null) "Run speed test" else "Run again") }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    ReadingRow("Connection", Reading.Available(info.transport), divider = false)
                    if (info.transport == "Wi-Fi") {
                        ReadingRow("Wi-Fi standard", opt(info.wifiStandard))
                        ReadingRow("Band", opt(info.wifiBandGhz))
                        ReadingRow("Link speed", opt(info.wifiLinkMbps), { "$it Mbps" })
                        ReadingRow("Wi-Fi signal", opt(info.wifiRssi), { "$it dBm" })
                    }
                    ReadingRow("Carrier", opt(info.operator))
                    ReadingRow("Mobile signal", opt(info.cellDbm), { "$it dBm" + (info.cellLevel?.let { l -> tr(" · {0} of 4 bars", l) } ?: "") })
                }
            }
        }
        item {
            Text("5G band and cell details need location permission; they'll come in a later update.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
