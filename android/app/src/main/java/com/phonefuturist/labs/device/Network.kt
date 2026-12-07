package com.phonefuturist.labs.device

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import com.phonefuturist.labs.bench.SITE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class NetworkInfo(
    val transport: String,
    val wifiStandard: String?,
    val wifiLinkMbps: Int?,
    val wifiBandGhz: String?,
    val wifiRssi: Int?,
    val operator: String?,
    val cellDbm: Int?,
    val cellLevel: Int?,
    val metered: Boolean,
)

data class SpeedResult(val pingMs: Double, val downMbps: Double, val upMbps: Double)

object Network {
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun info(context: Context): NetworkInfo {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
        var standard: String? = null; var link: Int? = null; var band: String? = null; var rssi: Int? = null
        if (transport == "Wi-Fi") runCatching {
            val wi = context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo
            link = wi.linkSpeed.takeIf { it > 0 }
            rssi = wi.rssi.takeIf { it in -127..0 }
            band = when (wi.frequency) { in 2400..2500 -> "2.4 GHz"; in 4900..5900 -> "5 GHz"; in 5925..7125 -> "6 GHz"; else -> null }
            if (Build.VERSION.SDK_INT >= 30) standard = when (wi.wifiStandard) {
                4 -> "Wi-Fi 4 (802.11n)"; 5 -> "Wi-Fi 5 (802.11ac)"; 6 -> "Wi-Fi 6 (802.11ax)"; 8 -> "Wi-Fi 7 (802.11be)"; 1 -> "802.11a/b/g"; else -> null
            }
        }
        var op: String? = null; var dbm: Int? = null; var level: Int? = null
        runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            op = tm.networkOperatorName.takeIf { it.isNotBlank() }
            if (Build.VERSION.SDK_INT >= 29) tm.signalStrength?.let { ss ->
                level = ss.level
                dbm = ss.cellSignalStrengths.firstOrNull()?.dbm?.takeIf { it in -150..-20 }
            }
        }
        return NetworkInfo(transport, standard, link, band, rssi, op, dbm, level, cm?.isActiveNetworkMetered ?: true)
    }

    /** Ping, download and upload against phonefuturist.com. About 35 MB of data. */
    suspend fun speedTest(onStep: (String) -> Unit): Result<SpeedResult> = withContext(Dispatchers.IO) {
        runCatching {
            onStep("Ping")
            val pings = (0 until 6).map {
                val t0 = System.nanoTime()
                val c = URL("$SITE/api/app/speed?ping").openConnection() as HttpURLConnection
                c.useCaches = false; c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.inputStream.use { it.readBytes() }; c.disconnect()
                (System.nanoTime() - t0) / 1e6
            }.drop(1).sorted()
            val ping = pings[pings.size / 2]

            onStep("Download")
            val bytes = 25_000_000
            val d = URL("$SITE/api/app/speed?bytes=$bytes").openConnection() as HttpURLConnection
            d.useCaches = false; d.connectTimeout = 15_000; d.readTimeout = 30_000
            val buf = ByteArray(64 * 1024)
            var got = 0L; var t0 = 0L
            d.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    if (t0 == 0L) t0 = System.nanoTime() // start after the first bytes, so latency doesn't count
                    else got += n
                }
            }
            d.disconnect()
            val down = got * 8 / ((System.nanoTime() - t0) / 1e9) / 1e6

            onStep("Upload")
            val up = 10_000_000
            val u = URL("$SITE/api/app/speed").openConnection() as HttpURLConnection
            u.requestMethod = "POST"; u.doOutput = true; u.setFixedLengthStreamingMode(up)
            u.connectTimeout = 15_000; u.readTimeout = 60_000
            u.setRequestProperty("content-type", "application/octet-stream")
            val chunk = ByteArray(64 * 1024).also { java.util.Random(7).nextBytes(it) }
            val tu = System.nanoTime()
            u.outputStream.use { out -> var sent = 0; while (sent < up) { val n = minOf(chunk.size, up - sent); out.write(chunk, 0, n); sent += n } }
            u.inputStream.use { it.readBytes() }
            val upMbps = up * 8 / ((System.nanoTime() - tu) / 1e9) / 1e6
            u.disconnect()
            SpeedResult(ping, down, upMbps)
        }
    }
}
