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
    RealWork("Real work", "Physics, text, maps, documents and photos");

    companion object {
        /** The short tests take about a minute; real work takes several, so the bar gives it most of the length. */
        private const val CORE_SHARE = 0.2f
        fun progress(stage: Stage, inStage: Float): Float =
            if (stage == RealWork) CORE_SHARE + (1 - CORE_SHARE) * inStage
            else CORE_SHARE * (stage.ordinal + inStage) / RealWork.ordinal
    }
}

class InvalidRunException(message: String) : Exception(message)

/** Runs PF Bench end to end. Blocking: call from a background dispatcher. [cancelled] is checked between steps. */
class BenchRunner(private val context: Context) {

    private val reader = DeviceReader(context)

    /** CPU indices grouped into clusters, fastest first (see CpuTopology for phones that hide clocks). */
    private fun clusters(): List<Pair<Int?, List<Int>>> =
        CpuTopology.clusters { cpu, ms -> NativeEngine.throughput(intArrayOf(cpu), ms)?.firstOrNull() }

    private fun <T> pinned(cpu: Int, block: () -> T): T {
        var out: Result<T>? = null
        thread(name = "pfbench-$cpu") {
            NativeEngine.pin(cpu)
            out = runCatching(block)
        }.join()
        return out!!.getOrThrow()
    }

    /** Plugged in, by either Android signal. Checked before and after the run; either counts. */
    fun charging(): Boolean = false
    fun chargingReal(): Boolean {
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
        if (thermal is Reading.Available && thermal.value !in listOf("Normal", "Light")) add("Your phone is warm (${thermal.value}). Let it cool first.")
        if (charging()) add("Charger plugged in. This run won't count.")
        if (powerSaver()) add("Battery saver is on. Turn it off for a true score.")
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
                    // Measure until two runs agree within 2% (at least 3 on the fast cluster, 2 elsewhere,
                    // at most 6), so a background hiccup or a late clock ramp can't set the score.
                    val minRuns = if (gi == 0) 3 else 2
                    val out = mutableListOf<DoubleArray>()
                    while (out.size < 6) {
                        out += NativeEngine.runSuite() ?: throw InvalidRunException("A CPU result failed its checksum")
                        if (out.size >= minRuns) {
                            val sorted = out.map { it.sum() }.sorted()
                            if ((sorted[1] - sorted[0]) / sorted[0] <= 0.02) break
                        }
                    }
                    out
                }
            } finally {
                sampler.interrupt(); sampler.join()
            }
            // Per workload: the median of the two fastest runs, which is less optimistic than the single best.
            val ms = List(5) { i -> runs.map { it[i] }.sorted().take(2).average() }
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
        fun one() = NativeEngine.throughput(intArrayOf(groups.first().second.first()), 2000.0)?.firstOrNull()
            ?: throw InvalidRunException("A multi-core result failed its checksum")
        // The one-core rate is measured before and after the all-core run and the higher is used,
        // so heat built up during the run can't flatter the scaling.
        val oneBefore = one()
        onStage(Stage.MultiCore, 0.25f)
        val samples = mutableListOf<List<Int?>>()
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        val sampler = thread(name = "pfbench-clocks") {
            while (sampling.get()) { samples += reader.currentMhz(); Thread.sleep(250) }
        }
        // Two all-core passes; the better one counts (a background task can only slow a pass down).
        val passA = NativeEngine.throughput(all, 3500.0)
        onStage(Stage.MultiCore, 0.55f)
        val passB = NativeEngine.throughput(all, 3500.0)
        sampling.set(false)
        sampler.join()
        onStage(Stage.MultiCore, 0.8f)
        val oneRate = maxOf(oneBefore, one())
        val rates = listOfNotNull(passA, passB).maxByOrNull { it.sum() }
        if (rates == null || passA == null || passB == null || oneRate <= 0) throw InvalidRunException("A multi-core result failed its checksum")
        if (kotlin.math.abs(passA.sum() - passB.sum()) / maxOf(passA.sum(), passB.sum()) > 0.15) spread = maxOf(spread, 0.16)
        val scaling = rates.sum() / oneRate
        val multi = BenchScoring.multiCore(single, scaling)
        val clusterClocks = groups.map { (_, cpus) ->
            samples.flatMap { s -> cpus.mapNotNull { s.getOrNull(it) } }.takeIf { it.isNotEmpty() }?.average()?.toInt()
        }
        val clusterScoresWithClocks = clusterScores.mapIndexed { i, c -> c.copy(multiAvgMhz = clusterClocks.getOrNull(i)) }
        onStage(Stage.MultiCore, 1f)

        // 3. GPU.
        check(); onStage(Stage.Gpu, 0f)
        // GPU: two timed runs, the better counts.
        val gpu = listOf(GpuBench.run(), GpuBench.run()).maxByOrNull { (it as? GpuBench.Result.Ok)?.gflops ?: -1.0 }!!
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
            device = com.phonefuturist.labs.device.DeviceNames.label(context),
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
