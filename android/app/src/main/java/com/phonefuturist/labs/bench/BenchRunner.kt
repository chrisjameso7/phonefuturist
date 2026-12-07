package com.phonefuturist.labs.bench

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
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

    private fun charging(): Boolean {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    fun run(onStage: (Stage, Float) -> Unit, cancelled: () -> Boolean): BenchResult {
        fun check() { if (cancelled()) throw InterruptedException() }
        val t0 = System.currentTimeMillis()
        val startTemp = (reader.battery().temperatureC as? Reading.Available)?.value
        val thermalStart = (reader.thermalStatus() as? Reading.Available)?.value
        val profile = reader.profile()

        // 1. Single-core: warm up, then best of two on the fastest cluster; one run on each other cluster.
        onStage(Stage.SingleCore, 0f)
        val groups = clusters()
        val clusterScores = mutableListOf<ClusterScore>()
        var bestMs: List<Double> = emptyList()
        groups.forEachIndexed { gi, (mhz, cpus) ->
            check()
            val cpu = cpus.first()
            val ms = pinned(cpu) {
                if (gi == 0) NativeEngine.runSuite() ?: throw InvalidRunException("A CPU result failed its checksum")
                val runs = (0 until if (gi == 0) 2 else 1).map { NativeEngine.runSuite() ?: throw InvalidRunException("A CPU result failed its checksum") }
                List(5) { i -> runs.minOf { it[i] } }
            }
            if (gi == 0) bestMs = ms
            clusterScores += ClusterScore(mhz, cpus.size, BenchScoring.singleCore(ms))
            onStage(Stage.SingleCore, (gi + 1f) / groups.size)
        }
        val single = clusterScores.first().score

        // 2. Multi-core: every CPU runs the full suite at once, one thread pinned per core.
        check(); onStage(Stage.MultiCore, 0f)
        val all = groups.flatMap { it.second }.sorted().toIntArray()
        val wall = NativeEngine.runMulti(all)
        if (wall < 0) throw InvalidRunException("A multi-core result failed its checksum")
        val multi = BenchScoring.multiCore(all.size, wall)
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
            clusters = clusterScores, workloadMs = bestMs, threads = all.size,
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
            charging = charging(),
            durationS = (System.currentTimeMillis() - t0) / 1000.0,
        )
    }
}
