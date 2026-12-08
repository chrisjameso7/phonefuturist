package com.phonefuturist.labs.crash

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import com.phonefuturist.labs.bench.SITE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Catches crashes so testers can send them. Kotlin/Java crashes are written to a file by an
 * uncaught-exception handler; native crashes and ANRs come from Android's exit records (API 30+).
 * Nothing leaves the phone until the person taps Send report.
 */
object CrashReports {
    data class Report(val kind: String, val description: String, val trace: String, val appVersion: String, val screen: String?, val at: Long)

    private const val PREFS = "pf-crash"
    private const val MAX_TRACE = 30_000

    private fun file(context: Context) = File(context.filesDir, "crash/last.json")
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun appVersion(context: Context): String = runCatching {
        val p = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
        "${p.versionName} ($code)"
    }.getOrDefault("unknown")

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val screen = prefs(app).getString("screen", null)
                val trace = "Thread: ${thread.name}\nScreen: ${screen ?: "unknown"}\n\n" + Log.getStackTraceString(error)
                write(app, Report("java", "${error.javaClass.name}: ${error.message}".take(500), trace.take(MAX_TRACE), appVersion(app), screen, System.currentTimeMillis()))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Called on navigation, so a native crash can still say which screen was open. */
    fun setScreen(context: Context, name: String) {
        runCatching { prefs(context).edit().putString("screen", name).apply() }
    }

    private fun write(context: Context, r: Report) {
        val f = file(context)
        f.parentFile?.mkdirs()
        f.writeText(JSONObject().apply {
            put("kind", r.kind); put("description", r.description); put("trace", r.trace)
            put("appVersion", r.appVersion); put("screen", r.screen ?: ""); put("at", r.at)
        }.toString())
    }

    /** The crash from the last session, if there is one the person hasn't seen yet. */
    fun pending(context: Context): Report? = runCatching { pendingUnsafe(context) }.getOrNull()

    private fun pendingUnsafe(context: Context): Report? {
        val seen = prefs(context).getLong("seen", 0L)
        file(context).takeIf { it.exists() }?.let { f ->
            val o = JSONObject(f.readText())
            val at = o.optLong("at")
            if (at > seen) return Report(o.optString("kind"), o.optString("description"), o.optString("trace"), o.optString("appVersion"), o.optString("screen").ifEmpty { null }, at)
        }
        if (Build.VERSION.SDK_INT < 30) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        // A first run only marks the present as seen, so old crashes from before this build aren't shown.
        if (seen == 0L) { markSeen(context); return null }
        val exit = am.getHistoricalProcessExitReasons(context.packageName, 0, 5).firstOrNull {
            it.timestamp > seen && it.reason in setOf(ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH)
        } ?: return null
        val kind = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
            ApplicationExitInfo.REASON_ANR -> "anr"
            else -> "java"
        }
        val raw = runCatching { exit.traceInputStream?.use { readCapped(it, 512 * 1024) } }.getOrNull()
        val body = when {
            raw == null -> ""
            kind == "native" -> printable(raw)   // a tombstone protobuf: keep its readable strings (signal, libraries, functions)
            else -> String(raw, Charsets.UTF_8)
        }
        val screen = prefs(context).getString("screen", null)
        val trace = "Exit: ${exit.description ?: "none"}\nStatus: ${exit.status}\nImportance: ${exit.importance}\nScreen: ${screen ?: "unknown"}\n\n$body"
        return Report(kind, (exit.description ?: kind).take(500), trace.take(MAX_TRACE), appVersion(context), screen, exit.timestamp)
    }

    private fun readCapped(input: java.io.InputStream, cap: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
        while (out.size() < cap) { val n = input.read(buf, 0, minOf(buf.size, cap - out.size())); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    private fun printable(bytes: ByteArray): String {
        val out = StringBuilder(); val run = StringBuilder(); var last = ""
        fun flush() {
            if (run.length >= 4) { val s = run.toString(); if (s != last) { out.append(s).append('\n'); last = s } }
            run.setLength(0)
        }
        for (b in bytes) { val c = b.toInt() and 0xff; if (c in 32..126) run.append(c.toChar()) else flush() }
        flush()
        return out.toString()
    }

    fun markSeen(context: Context) {
        runCatching {
            prefs(context).edit().putLong("seen", System.currentTimeMillis()).apply()
            file(context).delete()
        }
    }

    suspend fun send(context: Context, r: Report): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
            val body = JSONObject().apply {
                put("kind", r.kind); put("appVersion", r.appVersion); put("sdk", Build.VERSION.SDK_INT)
                put("manufacturer", Build.MANUFACTURER); put("model", Build.MODEL); put("soc", soc)
                put("screen", r.screen ?: ""); put("description", r.description); put("trace", r.trace)
            }.toString().toByteArray()
            val c = URL("$SITE/api/app/crash").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body) }
            val ok = c.responseCode in 200..299
            c.disconnect()
            ok
        }.getOrDefault(false)
    }
}
