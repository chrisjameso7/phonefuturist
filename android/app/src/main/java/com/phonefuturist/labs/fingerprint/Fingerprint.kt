package com.phonefuturist.labs.fingerprint

import com.phonefuturist.labs.bench.BenchResult
import com.phonefuturist.labs.shared.BenchScoring
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * PF Silicon Fingerprint: a phone as a profile across eight dimensions instead of one number.
 * Built only from validated results (PF Bench, the throttling test, PF Volume); it has no
 * benchmark of its own. A dimension with no result yet says which test fills it.
 */
object Fingerprint {
    enum class Kind { Score, Percent }

    data class Dimension(
        val id: String,
        val label: String,
        val value: Double?,          // score (1000 = reference) or percent
        val kind: Kind,
        val source: String,          // which test it comes from
        val missingHint: String,     // what to run when value is null
    ) {
        /** 0..1 for the radar: scores on a log scale (125 → 0, 4000 → 1), percents as-is. */
        val radius: Float? get() = value?.let {
            when (kind) {
                Kind.Score -> (ln((it / 125.0).coerceAtLeast(1.0)) / ln(32.0)).toFloat().coerceIn(0.04f, 1f)
                Kind.Percent -> (it / 100.0).toFloat().coerceIn(0.04f, 1f)
            }
        }
        val display: String get() = when {
            value == null -> "—"
            kind == Kind.Percent -> "${value.roundToInt()}%"
            else -> "%,d".format(value.roundToInt())
        }
    }

    fun build(bench: BenchResult?, throttle: LabStore.Throttle?, volume: LabStore.Volume?): List<Dimension> {
        val cpu = bench?.let { sqrt(it.singleCore.toDouble() * it.multiCore) }
        // Latency index: 100 ns = 1000, lower latency scores higher.
        val memory = bench?.let { sqrt(it.memory.toDouble() * (1000.0 * 100.0 / it.latencyNs.coerceAtLeast(1.0))) }
        val consistency = bench?.singleSpread?.let { ((1 - it) * 100).coerceIn(0.0, 100.0) }
        val sustained = throttle?.let { it.stability * 100 } ?: volume?.let { it.stability * 100 }
        // Thermal response from the battery's rise over the throttling test, per 10 minutes:
        // no rise = 100%, 20 °C or more per 10 minutes = 0%. A proxy: phones expose no chip heat map.
        val thermal = throttle?.tempRiseC?.let { rise -> (100 - rise / throttle.minutes * 10 * 5).coerceIn(0.0, 100.0) }
        return listOf(
            Dimension("cpu", "CPU", cpu, Kind.Score, "PF Bench single- and multi-core", "Run PF Bench"),
            Dimension("gpu", "GPU", bench?.gpu?.toDouble(), Kind.Score, "PF Bench GPU", if (bench == null) "Run PF Bench" else "This phone's GPU test didn't run"),
            Dimension("memory", "Memory", memory, Kind.Score, "PF Bench bandwidth and latency", "Run PF Bench"),
            Dimension("storage", "Storage", bench?.storage?.toDouble(), Kind.Score, "PF Bench storage", if (bench == null) "Run PF Bench" else "This phone's storage test didn't run"),
            Dimension("consistency", "Consistency", consistency, Kind.Percent, "Run-to-run spread in PF Bench", "Run PF Bench"),
            Dimension("sustained", "Sustained", sustained, Kind.Percent, if (throttle != null) "Throttling test" else "PF Volume stability", "Run the throttling test"),
            Dimension("thermal", "Thermal", thermal, Kind.Percent, "Battery temperature rise in the throttling test", "Run the throttling test"),
            Dimension("efficiency", "Efficiency", null, Kind.Percent, "Power readings", "Needs reliable power readings; coming later"),
        )
    }

    /** The model median as a fingerprint, for the four dimensions the leaderboard has. */
    fun median(singleCore: Int, multiCore: Int, gpu: Int?, memory: Int?, storage: Int?): Map<String, Double?> = mapOf(
        "cpu" to sqrt(singleCore.toDouble() * multiCore),
        "gpu" to gpu?.toDouble(),
        "memory" to memory?.toDouble(),
        "storage" to storage?.toDouble(),
    )

    fun radius(kind: Kind, value: Double): Float = Dimension("", "", value, kind, "", "").radius ?: 0f

    @Suppress("unused") private val ref = BenchScoring.version
}
