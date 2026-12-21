package com.phonefuturist.labs.shared

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * PF Bench native scoring. Workloads and checksums match the web edition; reference times are
 * provisional until calibrated on reference phones, which is why native scores carry their own version
 * and never share a board with PF Bench Lite.
 */
object BenchScoring {
    /** native-4: single-core runs repeat until two agree within 2% and use the median of the two fastest; multi-core takes the better of two all-core passes against the higher one-core rate; GPU best of two.
     *  native-3: every core found and ranked by speed (phones that hide clocks), GPU dispatches chained so none can be skipped. */
    val version = ScoringVersion(id = "pf-bench-native-4", published = "2026-12")

    data class Workload(val id: String, val label: String, val detail: String, val referenceMs: Double)

    val workloads = listOf(
        Workload("integer", "Integer", "Hash mixing, 40M rounds", 140.0),
        Workload("float", "Floating point", "512 × 512 matrix multiply", 155.0),
        Workload("sort", "Sorting", "Quicksort, 1M integers", 180.0),
        Workload("compress", "Compression", "LZ77 on 16 MB of text", 175.0),
        Workload("sieve", "Primes", "Sieve up to 12 million", 140.0),
    )

    const val MEMORY_REFERENCE_GBPS = 10.0
    const val GPU_POINTS_PER_GFLOPS = 10.0
    const val STORAGE_READ_REFERENCE_MBPS = 1500.0
    const val STORAGE_WRITE_REFERENCE_MBPS = 1000.0
    const val STORAGE_IOPS_REFERENCE = 20000.0

    fun geometricMean(values: List<Double>): Int {
        val usable = values.filter { it.isFinite() && it > 0 }
        if (usable.isEmpty()) return 0
        return exp(usable.sumOf { ln(it) } / usable.size).roundToInt()
    }

    fun workloadScore(index: Int, ms: Double): Int = max(1, (1000 * workloads[index].referenceMs / max(ms, 0.01)).roundToInt())

    fun singleCore(ms: List<Double>): Int = geometricMean(ms.mapIndexed { i, t -> workloadScore(i, t).toDouble() })

    /**
     * Multi-core = single-core × how many fast cores' worth of work the whole chip does at once,
     * measured with the small suite on one fast core and then on every core together.
     */
    fun multiCore(singleCore: Int, scaling: Double): Int = max(1, (singleCore * scaling).roundToInt())

    fun memory(gbps: Double): Int = max(1, (1000 * gbps / MEMORY_REFERENCE_GBPS).roundToInt())

    fun gpu(gflops: Double): Int = max(1, (gflops * GPU_POINTS_PER_GFLOPS).roundToInt())

    fun storage(readMbps: Double, writeMbps: Double, iops: Double): Int = geometricMean(
        listOf(1000 * readMbps / STORAGE_READ_REFERENCE_MBPS, 1000 * writeMbps / STORAGE_WRITE_REFERENCE_MBPS, 1000 * iops / STORAGE_IOPS_REFERENCE),
    )

    /**
     * Overall = geometric mean of CPU single-core, multi-core, GPU and memory, the parts that ran.
     * Storage is scored and shown but kept out: budget storage would otherwise outweigh everything else.
     * A part that could not run lowers coverage instead of scoring zero.
     */
    @Suppress("UNUSED_PARAMETER")
    fun overall(single: Int?, multi: Int?, gpu: Int?, memory: Int?, storage: Int?): Int =
        geometricMean(listOfNotNull(single, multi, gpu, memory).map { it.toDouble() })

    fun card(single: Int?, multi: Int?, gpu: Int?, memory: Int?, storage: Int?): ScoreCard = ScoreCard(
        version = version,
        overall = overall(single, multi, gpu, memory, storage).takeIf { it > 0 },
        categories = listOf(
            CategoryScore("CPU single-core", single, if (single != null) 1.0 else 0.0),
            CategoryScore("CPU multi-core", multi, if (multi != null) 1.0 else 0.0),
            CategoryScore("GPU", gpu, if (gpu != null) 1.0 else 0.0),
            CategoryScore("Memory", memory, if (memory != null) 1.0 else 0.0),
            CategoryScore("Storage", storage, if (storage != null) 1.0 else 0.0),
        ),
    )
}
