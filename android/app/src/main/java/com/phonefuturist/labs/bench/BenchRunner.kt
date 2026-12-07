package com.phonefuturist.labs.bench

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.StatFs
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.shared.BenchScoring
import com.phonefuturist.labs.shared.Reading
import java.io.File
import kotlin.concurrent.thread

enum class Stage(val label: String, val detail: String) {
    SingleCore("CPU single-core", "Each core cluster on its own"),
    MultiCore("CPU multi-core", "Every core at once"),
    Gpu("GPU", "Compute shader, FP32"),
    Memory("Memory", "Bandwidth and latency"),
    Storage("Storage", "Sequential and random reads"),
}

class InvalidRunException(message: String) : Exception(message)

/** Runs PF Bench end to end. Blocking: call from a background dispatcher. [cancelled] is checked between steps. */
class BenchRunner(private val context: Context) {

    private val reader = DeviceReader(context)

    private fun maxFreq(cpu: Int): Int? =
        runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt() / 1000 }.getOrNull()

    /** CPU indices grouped by max clock, fastest cluster first. */
    private fun clusters(): List<Pair<Int?, List<Int>>> {
        val n = Runtime.getRuntime().availableProcessors()
        return (0 until n).groupBy { maxFreq(it) }.entries.sortedByDescending { it.key ?: 0 }.map { it.key to it.value }
    }

    private fun <T> pinned(cpu: Int, block: () -> T): T {
        var out: Result<T>? = null
        thread(name = "pfbench-$cpu") {
            NativeEngine.pin(cpu)
            out = runCatching(block)
        }.join()
        return out!!.getOrThrow()
    }

    /** Plugged in, by either Android signal. Checked before and after the run; either counts. */
    private fun charging(): Boolean {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val bm = context.getSystemService(BatteryManager::class.java)
        return plugged || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL || (bm?.isCharging == true)
    }

    private fun powerSaver(): Boolean = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    /** Things that will make this run read low, shown before it starts. */
    fun warnings(): List<String> = buildList {
        val thermal = reader.thermalStatus()
        if (thermal is Reading.Available && thermal.value !in listOf("Normal", "Light")) add("Your phone is warm (${thermal.value}). Let it cool for a few minutes or it will slow itself down during the test.")
        if (charging()) add("The charger is plugged in. Runs on a charger don't count on the leaderboard.")
        if (powerSaver()) add("Battery saver is on and limits speed. Turn it off for a true score.")
        val level = (reader.battery().levelPercent as? Reading.Available)?.value
        if (level != null && level < 20) add("Battery is at $level%. Some phones slow down below 20%.")
    }

    fun run(onStage: (Stage, Float) -> Unit, cancelled: () -> Boolean): BenchResult {
        fun check() { if (cancelled()) throw InterruptedException() }
        val t0 = System.currentTimeMillis()
        val startTemp = (reader.battery().temperatureC as? Reading.Available)?.value
        val thermalStart = (reader.thermalStatus() as? Reading.Available)?.value
        val chargingStart = charging()
        val powerSaverStart = powerSaver()
        val profile = reader.profile()

        // 1. Single-core, per cluster, on one pinned core:
        //    - warm up for ~1.5 s (1 s on slower clusters) so the governor has ramped the core to full speed;
        //    - then three measured runs on the fastest cluster (two elsewhere), best time per workload;
        //    - the core's clock is sampled throughout, and runs that disagree by >15% are flagged unsteady.
        onStage(Stage.SingleCore, 0f)
        val groups = clusters()
        val clusterScores = mutableListOf<ClusterScore>()
        var bestMs: List<Double> = emptyList()
        var spread = 0.0
        groups.forEachIndexed { gi, (mhz, cpus) ->
            check()
            val cpu = cpus.first()
            val clocks = mutableListOf<Int>()
            val sampling = java.util.concurrent.atomic.AtomicBoolean(false)
            val sampler = thread(name = "pfbench-single-clock") {
                while (true) {
                    if (sampling.get()) reader.currentMhz().getOrNull(cpu)?.let { clocks += it }
                    if (Thread.currentThread().isInterrupted) break
                    try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                }
            }
            val runs = try {
                pinned(cpu) {
                    val warmUntil = System.nanoTime() + (if (gi == 0) 1_500L else 1_000L) * 1_000_000
                    do { NativeEngine.runSuite() ?: throw InvalidRunException("A CPU result failed its checksum") } while (System.nanoTime() < warmUntil)
                    sampling.set(true)
                    (0 until if (gi == 0) 3 else 2).map { NativeEngine.runSuite() ?: throw InvalidRunException("A CPU result failed its checksum") }
                }
            } finally {
                sampler.interrupt(); sampler.join()
            }
            val ms = List(5) { i -> runs.minOf { it[i] } }
            if (gi == 0) {
                bestMs = ms
                val totals = runs.map { it.sum() }
                spread = (totals.max() - totals.min()) / totals.min()
            }
            clusterScores += ClusterScore(mhz, cpus.size, BenchScoring.singleCore(ms), singleAvgMhz = clocks.takeIf { it.isNotEmpty() }?.average()?.toInt())
            onStage(Stage.SingleCore, (gi + 1f) / groups.size)
        }
        val single = clusterScores.first().score

        // 2. Multi-core: the small suite on one fast core, then on every core at once, with clocks recorded.
        //    multi = single × scaling, so the score reflects how well the chip scales across its cores.
        check(); onStage(Stage.MultiCore, 0f)
        val all = groups.flatMap { it.second }.sorted().toIntArray()
        val oneRate = NativeEngine.throughput(intArrayOf(groups.first().second.first()), 2500.0)?.firstOrNull()
            ?: throw InvalidRunException("A multi-core result failed its checksum")
        onStage(Stage.MultiCore, 0.35f)
        val samples = mutableListOf<List<Int?>>()
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        val sampler = thread(name = "pfbench-clocks") {
            while (sampling.get()) { samples += reader.currentMhz(); Thread.sleep(250) }
        }
        val rates = NativeEngine.throughput(all, 5000.0)
        sampling.set(false)
        sampler.join()
        if (rates == null || oneRate <= 0) throw InvalidRunException("A multi-core result failed its checksum")
        val scaling = rates.sum() / oneRate
        val multi = BenchScoring.multiCore(single, scaling)
        val clusterClocks = groups.map { (_, cpus) ->
            samples.flatMap { s -> cpus.mapNotNull { s.getOrNull(it) } }.takeIf { it.isNotEmpty() }?.average()?.toInt()
        }
        val clusterScoresWithClocks = clusterScores.mapIndexed { i, c -> c.copy(multiAvgMhz = clusterClocks.getOrNull(i)) }
        onStage(Stage.MultiCore, 1f)

        // 3. GPU.
        check(); onStage(Stage.Gpu, 0f)
        val gpu = GpuBench.run()
        onStage(Stage.Gpu, 1f)

        // 4. Memory.
        check(); onStage(Stage.Memory, 0f)
        val gbps = NativeEngine.memoryBandwidth(64, 8)
        onStage(Stage.Memory, 0.5f)
        val latency = NativeEngine.memoryLatency(64, 4_000_000)
        onStage(Stage.Memory, 1f)

        // 5. Storage: 256 MB, skipped when space is short.
        check(); onStage(Stage.Storage, 0f)
        val dir = context.cacheDir
        val free = runCatching { StatFs(dir.path).availableBytes }.getOrDefault(0L)
        val storage = if (free > 1_000_000_000L) NativeEngine.storage(File(dir, "pfbench.tmp").path, 256) else null
        val storageSkipped = when {
            free <= 1_000_000_000L -> "Needs 1 GB of free space"
            storage == null -> "This phone blocked the storage test"
            else -> null
        }
        onStage(Stage.Storage, 1f)

        val gpuScore = (gpu as? GpuBench.Result.Ok)?.let { BenchScoring.gpu(it.gflops) }
        val memScore = BenchScoring.memory(gbps)
        val storageScore = storage?.let { BenchScoring.storage(it[1], it[0], it[2]) }
        val card = BenchScoring.card(single, multi, gpuScore, memScore, storageScore)

        return BenchResult(
            timestamp = System.currentTimeMillis(),
            version = BenchScoring.version.id,
            device = "${profile.maker} ${profile.model}",
            overall = card.overall ?: 0,
            singleCore = single, multiCore = multi, gpu = gpuScore, memory = memScore, storage = storageScore,
            coverage = card.coverage,
            clusters = clusterScoresWithClocks, workloadMs = bestMs, threads = all.size,
            gflops = (gpu as? GpuBench.Result.Ok)?.gflops,
            gpuName = (gpu as? GpuBench.Result.Ok)?.renderer,
            gpuApi = (gpu as? GpuBench.Result.Ok)?.api,
            gpuSkipped = (gpu as? GpuBench.Result.Failed)?.reason,
            memoryGbps = gbps, latencyNs = latency,
            storageWriteMbps = storage?.get(0), storageReadMbps = storage?.get(1), storageIops = storage?.get(2),
            storageDirect = (storage?.get(3) ?: 0.0) > 0.5, storageSkipped = storageSkipped,
            startTempC = startTemp,
            endTempC = (reader.battery().temperatureC as? Reading.Available)?.value,
            thermalStart = thermalStart,
            thermalEnd = (reader.thermalStatus() as? Reading.Available)?.value,
            charging = chargingStart || charging(),
            durationS = (System.currentTimeMillis() - t0) / 1000.0,
            scaling = scaling,
            powerSaver = powerSaverStart || powerSaver(),
            singleSpread = spread,
        )
    }
}
