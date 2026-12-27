package com.phonefuturist.labs.flight

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.phonefuturist.labs.device.BatteryMonitor
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.Reading
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * PF Performance Flight Recorder: once a second during a test, records each CPU cluster's clock,
 * battery temperature, voltage, current and level, and Android's thermal status, plus the test's
 * stages as markers. Uses the same readings as the rest of the app; anything a phone hides is
 * recorded as missing, never estimated.
 */
data class FlightSample(
    val t: Float,                 // seconds since the start
    val clusterMhz: List<Int?>,   // average current clock per cluster, fastest cluster first
    val tempC: Double?,
    val voltageMv: Int?,
    val currentMa: Int?,          // + charging, − discharging
    val level: Int?,
    val thermal: String?,
) {
    /** Battery power in watts (− = drawing from the battery), when both readings exist. */
    val watts: Double? get() = if (voltageMv != null && currentMa != null) voltageMv / 1000.0 * currentMa / 1000.0 else null
}

data class FlightMark(val t: Float, val label: String)

data class Flight(
    val id: Long,                 // start time, ms
    val test: String,             // "PF Bench", "Throttling test", "PF Volume"
    val durationS: Float,
    val clusterMaxMhz: List<Int?>,
    val samples: List<FlightSample>,
    val marks: List<FlightMark>,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id); put("test", test); put("durationS", durationS.toDouble())
        put("clusterMaxMhz", JSONArray(clusterMaxMhz.map { it ?: JSONObject.NULL }))
        put("samples", JSONArray(samples.map { s ->
            JSONObject().apply {
                put("t", s.t.toDouble()); put("mhz", JSONArray(s.clusterMhz.map { it ?: JSONObject.NULL }))
                put("temp", s.tempC ?: JSONObject.NULL); put("mv", s.voltageMv ?: JSONObject.NULL)
                put("ma", s.currentMa ?: JSONObject.NULL); put("level", s.level ?: JSONObject.NULL)
                put("thermal", s.thermal ?: JSONObject.NULL)
            }
        }))
        put("marks", JSONArray(marks.map { JSONObject().put("t", it.t.toDouble()).put("label", it.label) }))
    }.toString()

    fun toCsv(): String = buildString {
        val clusters = clusterMaxMhz.indices
        append((listOf("seconds") + clusters.map { "cluster_${it + 1}_mhz" } + listOf("battery_c", "voltage_mv", "current_ma", "watts", "battery_percent", "thermal_status", "stage")).joinToString(","))
        samples.forEach { s ->
            val stage = marks.lastOrNull { it.t <= s.t }?.label?.replace("\"", "\"\"")
            val cells = listOf<Any?>(s.t) + clusters.map { s.clusterMhz.getOrNull(it) } +
                listOf(s.tempC, s.voltageMv, s.currentMa, s.watts, s.level, s.thermal, stage?.let { "\"$it\"" })
            append("\n").append(cells.joinToString(",") { it?.toString() ?: "" })
        }
        append("\n")
    }

    companion object {
        fun fromJson(text: String): Flight {
            val o = JSONObject(text)
            fun JSONObject.intOrNull(k: String) = if (isNull(k)) null else getInt(k)
            val max = o.getJSONArray("clusterMaxMhz")
            val ss = o.getJSONArray("samples")
            val ms = o.getJSONArray("marks")
            return Flight(
                id = o.getLong("id"), test = o.getString("test"), durationS = o.getDouble("durationS").toFloat(),
                clusterMaxMhz = (0 until max.length()).map { if (max.isNull(it)) null else max.getInt(it) },
                samples = (0 until ss.length()).map { i ->
                    val s = ss.getJSONObject(i)
                    val mhz = s.getJSONArray("mhz")
                    FlightSample(
                        t = s.getDouble("t").toFloat(),
                        clusterMhz = (0 until mhz.length()).map { if (mhz.isNull(it)) null else mhz.getInt(it) },
                        tempC = if (s.isNull("temp")) null else s.getDouble("temp"),
                        voltageMv = s.intOrNull("mv"), currentMa = s.intOrNull("ma"), level = s.intOrNull("level"),
                        thermal = if (s.isNull("thermal")) null else s.getString("thermal"),
                    )
                },
                marks = (0 until ms.length()).map { val m = ms.getJSONObject(it); FlightMark(m.getDouble("t").toFloat(), m.getString("label")) },
            )
        }
    }
}

class FlightRecorder private constructor(private val context: Context, private val test: String) {
    private val reader = DeviceReader(context)
    private val startedAt = System.currentTimeMillis()
    private val startNs = System.nanoTime()
    private val samples = java.util.Collections.synchronizedList(mutableListOf<FlightSample>())
    private val marks = java.util.Collections.synchronizedList(mutableListOf<FlightMark>())
    @Volatile private var running = true
    private val clusters: List<Pair<Int?, List<Int>>>

    init {
        val n = com.phonefuturist.labs.bench.CpuTopology.count()
        fun maxFreq(cpu: Int) = runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt() / 1000 }.getOrNull()
        clusters = (0 until n).groupBy { maxFreq(it) }.entries.sortedByDescending { it.key ?: 0 }.map { it.key to it.value }
        thread(name = "pf-flight-recorder", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            while (running) {
                runCatching { samples += sample() }
                Thread.sleep(1000)
            }
        }
    }

    private fun now() = (System.nanoTime() - startNs) / 1e9f

    private fun sample(): FlightSample {
        val cur = reader.currentMhz()
        val mhz = clusters.map { (_, cpus) -> cpus.mapNotNull { cur.getOrNull(it) }.takeIf { it.isNotEmpty() }?.average()?.toInt() }
        val b = reader.battery()
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val current = (b.currentMa as? Reading.Available)?.value
            ?: runCatching { BatteryMonitor.readCurrent(context.getSystemService(BatteryManager::class.java), status) }.getOrNull()
        return FlightSample(
            t = now(), clusterMhz = mhz,
            tempC = (b.temperatureC as? Reading.Available)?.value,
            voltageMv = (b.voltageMv as? Reading.Available)?.value,
            currentMa = current,
            level = (b.levelPercent as? Reading.Available)?.value,
            thermal = (reader.thermalStatus() as? Reading.Available)?.value,
        )
    }

    /** Marks a stage of the test ("GPU", "Photo editing"); repeated labels are ignored. */
    fun mark(label: String) {
        val base = label.substringBefore(" (")
        if (marks.lastOrNull()?.label != base) marks += FlightMark(now(), base)
    }

    /** Stops recording and saves it. Recordings under 5 seconds are dropped. */
    fun stop(): Flight? {
        if (!running) return null
        running = false
        val flight = Flight(startedAt, test, now(), clusters.map { it.first }, samples.toList(), marks.toList())
        if (flight.durationS < 5 || flight.samples.size < 3) return null
        FlightStore.save(context, flight)
        return flight
    }

    companion object {
        fun start(context: Context, test: String) = FlightRecorder(context.applicationContext, test)
    }
}

/** Recordings on this phone only: files/flights/<id>.json, the latest 30. */
object FlightStore {
    private const val KEEP = 30
    private fun dir(context: Context) = File(context.filesDir, "flights").apply { mkdirs() }

    fun save(context: Context, f: Flight) {
        File(dir(context), "${f.id}.json").writeText(f.toJson())
        list(context).drop(KEEP).forEach { File(dir(context), "${it.id}.json").delete() }
    }

    data class Entry(val id: Long, val test: String, val durationS: Float)

    /** Newest first, read lightly (no samples). */
    fun list(context: Context): List<Entry> = dir(context).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { f -> runCatching { val o = JSONObject(f.readText()); Entry(o.getLong("id"), o.getString("test"), o.getDouble("durationS").toFloat()) }.getOrNull() }
        .sortedByDescending { it.id }

    fun load(context: Context, id: Long): Flight? = runCatching { Flight.fromJson(File(dir(context), "$id.json").readText()) }.getOrNull()

    fun delete(context: Context, id: Long) { File(dir(context), "$id.json").delete() }
}
