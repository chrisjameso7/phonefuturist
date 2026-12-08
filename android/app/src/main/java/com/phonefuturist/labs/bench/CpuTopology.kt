package com.phonefuturist.labs.bench

import java.io.File

/**
 * Which CPU cores the phone has and which are fastest.
 *
 * Cores come from /sys/devices/system/cpu/present, because Runtime.availableProcessors() only
 * counts cores that are online at that moment and phones switch idle cores off (a 10-core
 * Exynos 2600 can report 8). Ranking uses each core's maximum clock, then the kernel's
 * cpu_capacity. Some phones (recent Samsung Exynos models among them) hide both, and then
 * every core looked the same and the single-core test ran on core 0, a small efficiency core.
 * In that case each core is timed briefly and ranked by measured speed.
 */
object CpuTopology {
    /** Every core the phone has, online or not. */
    fun cores(): List<Int> {
        val fromSys = runCatching { parseRanges(File("/sys/devices/system/cpu/present").readText()) }.getOrNull()
        val online = Runtime.getRuntime().availableProcessors()
        return fromSys?.takeIf { it.size >= online } ?: (0 until online).toList()
    }

    fun count(): Int = cores().size

    private fun parseRanges(text: String): List<Int> = text.trim().split(',').flatMap { part ->
        val (a, b) = part.split('-').let { it[0].trim().toInt() to (it.getOrNull(1)?.trim()?.toInt() ?: it[0].trim().toInt()) }
        (a..b).toList()
    }.distinct().sorted()

    private fun readInt(path: String) = runCatching { File(path).readText().trim().toInt() }.getOrNull()

    fun maxMhz(cpu: Int): Int? =
        (readInt("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq") ?: readInt("/sys/devices/system/cpu/cpufreq/policy$cpu/cpuinfo_max_freq"))?.div(1000)

    private fun capacity(cpu: Int) = readInt("/sys/devices/system/cpu/cpu$cpu/cpu_capacity")

    /**
     * Cores grouped into clusters, fastest first. The key is the max clock in MHz when the phone
     * shows it. [probe] times one core for [ms] and returns a speed; it's only called when the
     * phone hides both the clocks and the capacities.
     */
    fun clusters(probe: (cpu: Int, ms: Double) -> Double?): List<Pair<Int?, List<Int>>> {
        val cores = cores()
        val mhz = cores.associateWith { maxMhz(it) }
        if (mhz.values.none { it == null } && mhz.values.toSet().size > 1)
            return cores.groupBy { mhz[it] }.entries.sortedByDescending { it.key ?: 0 }.map { it.key to it.value }
        val cap = cores.associateWith { capacity(it) }
        if (cap.values.none { it == null } && cap.values.toSet().size > 1)
            return cores.groupBy { cap[it] }.entries.sortedByDescending { it.key ?: 0 }.map { e -> mhz[e.value.first()] to e.value }
        if (mhz.values.none { it == null }) return listOf(mhz[cores.first()] to cores)  // genuinely one cluster

        // Hidden: time each core. Two passes, best of each, so a core still ramping up isn't misjudged.
        val speed = cores.associateWith { cpu -> (1..2).mapNotNull { probe(cpu, 300.0) }.maxOrNull() ?: 0.0 }
        val sorted = cores.filter { (speed[it] ?: 0.0) > 0 }.sortedByDescending { speed[it] }
        if (sorted.isEmpty()) return listOf(null to cores)
        val groups = mutableListOf<MutableList<Int>>()
        for (cpu in sorted) {
            val g = groups.lastOrNull()
            if (g != null && speed.getValue(cpu) >= 0.9 * speed.getValue(g.first())) g += cpu else groups += mutableListOf(cpu)
        }
        return groups.map { g -> mhz[g.first()] to g.sorted() }
    }
}
