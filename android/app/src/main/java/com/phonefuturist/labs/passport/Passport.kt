package com.phonefuturist.labs.passport

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import com.phonefuturist.labs.bench.BenchDb
import com.phonefuturist.labs.bench.SITE
import com.phonefuturist.labs.device.BatteryMonitor
import com.phonefuturist.labs.device.DeviceNames
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Device Passport: one dated check of a phone's condition, kept on the phone and optionally shared as a
 * signed report. Every check says plainly when Android hides a value instead of guessing.
 */
enum class CheckStatus { Ok, Warn, Info, Unknown, Todo }

data class Check(val id: String, val label: String, val status: CheckStatus, val value: String, val detail: String = "")

data class PassportCheck(
    val createdAt: Long,
    val maker: String,
    val model: String,
    val modelCode: String,
    val chip: String?,
    val android: String,
    val securityPatch: String?,
    val checks: List<Check>,
    /** Numbers kept for comparing one check with the next. Null = not available on this phone. */
    val metrics: Map<String, Double?>,
) {
    val warnings: Int get() = checks.count { it.status == CheckStatus.Warn }

    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 1); put("createdAt", createdAt)
        put("device", JSONObject().apply {
            put("maker", maker); put("model", model); put("modelCode", modelCode)
            put("chip", chip ?: JSONObject.NULL); put("android", android); put("securityPatch", securityPatch ?: JSONObject.NULL)
        })
        put("checks", JSONArray(checks.map { c ->
            JSONObject().put("id", c.id).put("label", c.label).put("status", c.status.name.lowercase()).put("value", c.value).put("detail", c.detail)
        }))
        put("metrics", JSONObject().apply { metrics.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) } })
    }

    companion object {
        fun fromJson(o: JSONObject): PassportCheck {
            val d = o.getJSONObject("device")
            val cs = o.getJSONArray("checks")
            val m = o.getJSONObject("metrics")
            return PassportCheck(
                createdAt = o.getLong("createdAt"),
                maker = d.getString("maker"), model = d.getString("model"), modelCode = d.getString("modelCode"),
                chip = d.optString("chip").takeIf { !d.isNull("chip") }, android = d.getString("android"),
                securityPatch = d.optString("securityPatch").takeIf { !d.isNull("securityPatch") },
                checks = (0 until cs.length()).map { i ->
                    val c = cs.getJSONObject(i)
                    Check(c.getString("id"), c.getString("label"), CheckStatus.valueOf(c.getString("status").replaceFirstChar { it.uppercase() }), c.getString("value"), c.optString("detail"))
                },
                metrics = m.keys().asSequence().associateWith { k -> if (m.isNull(k)) null else m.getDouble(k) },
            )
        }
    }
}

object Passport {
    private fun file(context: Context) = File(context.filesDir, "passport/checks.json")

    /** Saved checks, newest first. Up to 30 are kept. */
    fun history(context: Context): List<PassportCheck> = runCatching {
        val a = JSONArray(file(context).readText())
        (0 until a.length()).map { PassportCheck.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun save(context: Context, check: PassportCheck) {
        val all = (listOf(check) + history(context)).take(30)
        file(context).apply { parentFile?.mkdirs() }.writeText(JSONArray(all.map { it.toJson() }).toString())
    }

    /** Median PF Bench score for this model from the public board, or null when there isn't one. */
    private suspend fun modelMedian(model: String, form: String): Int? =
        com.phonefuturist.labs.bench.fetchBoard(form).getOrNull()?.firstOrNull { it.modelCode.equals(model, ignoreCase = true) }?.overall?.takeIf { it > 0 }

    /** Signs of a rooted or modified system that an app can see. Play Integrity checks this properly when the report is shared. */
    private fun rootSigns(): List<String> {
        val signs = mutableListOf<String>()
        if (Build.TAGS?.contains("test-keys") == true) signs += "test-keys build"
        val su = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/app/Superuser.apk", "/data/adb/magisk", "/data/local/xbin/su", "/data/local/bin/su")
        if (su.any { runCatching { File(it).exists() }.getOrDefault(false) }) signs += "su or Magisk files"
        return signs
    }

    /** Design capacity as the phone reports it in its power profile. Hidden on some phones. */
    private fun designCapacityMah(context: Context): Int? = runCatching {
        val cls = Class.forName("com.android.internal.os.PowerProfile")
        val profile = cls.getConstructor(Context::class.java).newInstance(context)
        (cls.getMethod("getBatteryCapacity").invoke(profile) as Double).toInt().takeIf { it in 500..20000 }
    }.getOrNull()

    suspend fun run(context: Context): PassportCheck = withContext(Dispatchers.Default) {
        val p = DeviceReader(context).profile()
        val battery = BatteryMonitor.read(context)
        val pm = context.packageManager
        val checks = mutableListOf<Check>()
        val metrics = mutableMapOf<String, Double?>()

        // Software
        val signs = rootSigns()
        checks += if (signs.isEmpty()) Check("software", "Software", CheckStatus.Ok, "No signs of rooting", "A shared report is also checked by Google Play Integrity.")
        else Check("software", "Software", CheckStatus.Warn, "Signs of a modified system", signs.joinToString())

        // Security update age
        val patch = Build.VERSION.SECURITY_PATCH.takeIf { it.isNotBlank() }
        val ageMonths = patch?.let { runCatching { ChronoUnit.MONTHS.between(LocalDate.parse(it), LocalDate.now()) }.getOrNull() }
        metrics["patchAgeMonths"] = ageMonths?.toDouble()
        checks += when {
            patch == null -> Check("security", "Security update", CheckStatus.Unknown, "Hidden by this phone")
            ageMonths != null && ageMonths > 12 -> Check("security", "Security update", CheckStatus.Warn, patch, "Over a year old")
            else -> Check("security", "Security update", CheckStatus.Ok, patch)
        }

        // Battery health as Android reports it
        checks += when (battery.health) {
            null -> Check("battery-health", "Battery health", CheckStatus.Unknown, "Hidden by this phone")
            "Good" -> Check("battery-health", "Battery health", CheckStatus.Ok, "Good")
            else -> Check("battery-health", "Battery health", CheckStatus.Warn, battery.health)
        }

        // Battery capacity: estimate from the charge counter against the design capacity
        val design = designCapacityMah(context)
        val full = battery.estimatedFullMah
        metrics["designMah"] = design?.toDouble(); metrics["estimatedFullMah"] = full?.toDouble()
        val pct = if (design != null && full != null) (full * 100.0 / design) else null
        metrics["capacityPct"] = pct
        checks += when {
            pct == null -> Check("battery-capacity", "Battery capacity", CheckStatus.Unknown, "Hidden by this phone", "Needs the charge counter and design capacity.")
            pct >= 80 -> Check("battery-capacity", "Battery capacity", CheckStatus.Ok, "About ${pct.coerceAtMost(100.0).toInt()}%", "Estimate: $full of $design mAh")
            else -> Check("battery-capacity", "Battery capacity", CheckStatus.Warn, "About ${pct.toInt()}%", "Estimate: $full of $design mAh")
        }
        metrics["cycles"] = battery.cycles?.toDouble()
        checks += battery.cycles?.let { Check("battery-cycles", "Charge cycles", CheckStatus.Info, "$it") }
            ?: Check("battery-cycles", "Charge cycles", CheckStatus.Unknown, "Hidden by this phone")

        // Storage and memory
        val stat = android.os.StatFs(context.filesDir.absolutePath)
        val totalGb = stat.totalBytes / 1e9; val freeGb = stat.availableBytes / 1e9
        metrics["storageTotalGb"] = totalGb; metrics["storageFreeGb"] = freeGb
        checks += Check("storage", "Storage", CheckStatus.Info, String.format(java.util.Locale.US, "%.0f GB, %.0f GB free", totalGb, freeGb))
        val ram = (p.ramGb as? Reading.Available)?.value
        metrics["ramGb"] = ram
        checks += ram?.let { Check("memory", "Memory", CheckStatus.Info, String.format(java.util.Locale.US, "%.0f GB", it)) }
            ?: Check("memory", "Memory", CheckStatus.Unknown, "Hidden by this phone")

        // Display
        val maxHz = p.display.refreshHz.maxOrNull()
        metrics["refreshMaxHz"] = maxHz?.toDouble()
        checks += Check("display", "Display", CheckStatus.Info, "${p.display.widthPx} × ${p.display.heightPx}" + (maxHz?.let { " · ${it.toInt()} Hz" } ?: ""))

        // Cameras the phone exposes to apps
        val back = p.cameras.count { it.facing == "Back" }; val front = p.cameras.count { it.facing == "Front" }
        metrics["cameras"] = p.cameras.size.toDouble()
        checks += Check("cameras", "Cameras", if (back == 0) CheckStatus.Warn else CheckStatus.Info, "$back back, $front front", "Lenses Android reports to apps")

        // Key sensors and features
        val sm = context.getSystemService(SensorManager::class.java)
        fun has(type: Int) = sm?.getDefaultSensor(type) != null
        val present = listOfNotNull(
            "Accelerometer".takeIf { has(Sensor.TYPE_ACCELEROMETER) }, "Gyroscope".takeIf { has(Sensor.TYPE_GYROSCOPE) },
            "Compass".takeIf { has(Sensor.TYPE_MAGNETIC_FIELD) }, "Proximity".takeIf { has(Sensor.TYPE_PROXIMITY) },
            "Light".takeIf { has(Sensor.TYPE_LIGHT) },
            "Fingerprint".takeIf { pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) }, "NFC".takeIf { pm.hasSystemFeature(PackageManager.FEATURE_NFC) },
        )
        metrics["sensors"] = p.sensors.size.toDouble()
        checks += Check("sensors", "Sensors", CheckStatus.Info, present.joinToString(", ").ifEmpty { "None reported" })

        // Performance against phones of the same model
        val latest = BenchDb.get(context).runs().all().first().firstOrNull()
        val recent = latest?.takeIf { System.currentTimeMillis() - it.timestamp < 30L * 24 * 3600 * 1000 }
        val median = modelMedian(p.model, p.formFactor.name.lowercase())
        metrics["benchOverall"] = recent?.overall?.toDouble(); metrics["modelMedian"] = median?.toDouble()
        checks += when {
            recent == null -> Check("performance", "Performance", CheckStatus.Todo, "Run PF Bench to include this")
            median == null -> Check("performance", "Performance", CheckStatus.Info, "PF Bench ${recent.overall}", "Not enough results for this model yet")
            recent.overall.toDouble() >= median * 0.85 -> Check("performance", "Performance", CheckStatus.Ok, "PF Bench ${recent.overall}", "Typical for this model (median $median)")
            else -> Check("performance", "Performance", CheckStatus.Warn, "PF Bench ${recent.overall}", "Below this model's median of $median")
        }

        PassportCheck(
            createdAt = System.currentTimeMillis(),
            maker = p.maker,
            model = DeviceNames.lookup(context)?.removePrefix(p.maker)?.trim()?.ifEmpty { null } ?: p.model,
            modelCode = p.model,
            chip = (p.chip as? Reading.Available)?.value, android = p.android, securityPatch = patch,
            checks = checks, metrics = metrics,
        )
    }
}

/** Shares a check as a signed public report, and takes it down again. */
class PassportShare(private val context: Context) {
    sealed interface Result {
        data class Shared(val url: String, val verified: Boolean) : Result
        data class Failed(val message: String) : Result
    }

    private val prefs get() = context.getSharedPreferences("pf-passport", Context.MODE_PRIVATE)

    /** Link and delete key for a check already shared, keyed by its time. */
    fun shared(check: PassportCheck): Pair<String, String>? {
        val url = prefs.getString("url_${check.createdAt}", null) ?: return null
        return url to (prefs.getString("del_${check.createdAt}", null) ?: return null)
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    suspend fun share(check: PassportCheck): Result {
        shared(check)?.let { return Result.Shared(it.first, prefs.getBoolean("ver_${check.createdAt}", false)) }
        val poster = com.phonefuturist.labs.bench.ResultPoster(context)
        val id = poster.installId()
        val report = check.toJson().toString()
        val canonical = listOf("pf-passport-1", id, check.createdAt.toString(),
            hex(java.security.MessageDigest.getInstance("SHA-256").digest(report.toByteArray()))).joinToString("|")
        val token = poster.integrityToken(poster.nonce(canonical))
        val body = JSONObject().put("installId", id).put("report", report).put("integrityToken", token.value ?: JSONObject.NULL).toString()
        return withContext(Dispatchers.IO) {
            runCatching {
                val c = (URL("$SITE/api/app/passport").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 20_000; doOutput = true
                    setRequestProperty("content-type", "application/json")
                }
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
                c.disconnect()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (code in 200..299) {
                    val url = json.getString("url"); val verified = json.optString("integrity") == "verified"
                    prefs.edit().putString("url_${check.createdAt}", url).putString("del_${check.createdAt}", json.getString("deleteKey"))
                        .putBoolean("ver_${check.createdAt}", verified).apply()
                    Result.Shared(url, verified)
                } else Result.Failed(json.optString("error").ifEmpty { "The server said no ($code)." })
            }.getOrElse { Result.Failed("Couldn't reach PhoneFuturist. Check your connection.") }
        }
    }

    suspend fun remove(check: PassportCheck): Boolean {
        val (url, key) = shared(check) ?: return true
        val id = url.substringAfterLast('/')
        return withContext(Dispatchers.IO) {
            runCatching {
                val c = (URL("$SITE/api/app/passport").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 20_000; doOutput = true
                    setRequestProperty("content-type", "application/json")
                }
                c.outputStream.use { it.write(JSONObject().put("action", "remove").put("id", id).put("deleteKey", key).toString().toByteArray()) }
                val ok = c.responseCode in 200..299
                c.disconnect()
                if (ok) prefs.edit().remove("url_${check.createdAt}").remove("del_${check.createdAt}").remove("ver_${check.createdAt}").apply()
                ok
            }.getOrDefault(false)
        }
    }
}
