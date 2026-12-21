package com.phonefuturist.labs.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.io.File
import java.util.Locale

/**
 * The system details a result page shows, like Geekbench's "System Information" and
 * "CPU Information": what Android says about the phone, its board, CPU layout and features.
 * Everything here is readable without permissions; missing values are left out, not guessed.
 */
data class SystemInfo(
    val name: String,                 // "Galaxy A06" where the phone says so, else the model
    val maker: String,
    val modelId: String,              // SM-A065F
    val android: String,              // Android 14 (API 34)
    val board: String?,
    val hardware: String?,
    val socModel: String?,
    val governor: String?,
    val kernel: String?,
    val securityPatch: String?,
    val chip: String?,
    val cores: Int,
    val abi: String,
    val clusters: List<Pair<Int, Int?>>,  // cores, max MHz
    val features: String?,
    val ramGb: Double?,
) {
    val displayName: String get() = if (name.startsWith(maker, ignoreCase = true)) name else "$maker $name"

    /** Rows for the "System information" section. */
    fun systemRows(): List<Pair<String, String>> = listOfNotNull(
        "Operating system" to android,
        "Model" to displayName,
        "Model ID" to modelId,
        board?.let { "Motherboard" to it },
        (socModel ?: hardware)?.let { "Hardware" to it },
        governor?.let { "Governor" to it },
        kernel?.let { "Kernel" to it },
        securityPatch?.let { "Security patch" to it },
    )

    /** Rows for the "CPU information" section. */
    fun cpuRows(): List<Pair<String, String>> = listOfNotNull(
        chip?.let { "Name" to it },
        "Topology" to "1 processor, $cores cores",
        "Architecture" to abi,
    ) + clusters.mapIndexed { i, (n, mhz) ->
        "Cluster ${i + 1}" to (if (mhz != null && mhz > 0) String.format(Locale.US, "%d cores @ %.2f GHz", n, mhz / 1000.0) else "$n cores")
    } + listOfNotNull(features?.let { "Instruction sets" to it })

    fun memoryRows(): List<Pair<String, String>> = listOfNotNull(ramGb?.let { "Size" to String.format(Locale.US, "%.2f GB", it) })

    /** One line for share cards: "Android 14 · 8 cores · 4 GB RAM". */
    fun summary(): String = listOfNotNull(
        android.substringBefore(" ("),
        "$cores cores",
        ramGb?.let { "${Math.round(it)} GB RAM" },
    ).joinToString(" · ")

    companion object {
        fun read(context: Context, chip: String?): SystemInfo {
            val cores = com.phonefuturist.labs.bench.CpuTopology.count()
            val maxMhz = (0 until cores).map { cpu ->
                runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt() / 1000 }.getOrNull()
            }
            // Clusters: groups of cores sharing a max clock, fastest first.
            val clusters = maxMhz.groupBy { it }.entries.sortedByDescending { it.key ?: 0 }.map { it.value.size to it.key }
            val cpuinfo = runCatching { File("/proc/cpuinfo").readLines() }.getOrDefault(emptyList())
            val features = cpuinfo.firstOrNull { it.startsWith("Features") }?.substringAfter(":")?.trim()?.takeIf { it.isNotEmpty() }
            val ram = runCatching {
                val m = ActivityManager.MemoryInfo()
                context.getSystemService(ActivityManager::class.java).getMemoryInfo(m)
                m.totalMem / 1_073_741_824.0
            }.getOrNull()
            return SystemInfo(
                name = DeviceNames.lookup(context) ?: marketName(context) ?: Build.MODEL,
                maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                modelId = Build.MODEL,
                android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                board = Build.BOARD.takeIf { it.isNotBlank() && it != "unknown" },
                hardware = Build.HARDWARE.takeIf { it.isNotBlank() && it != "unknown" },
                socModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null,
                governor = runCatching { File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor").readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() },
                kernel = System.getProperty("os.version")?.substringBefore("-")?.takeIf { it.isNotEmpty() },
                securityPatch = Build.VERSION.SECURITY_PATCH.takeIf { it.isNotBlank() },
                chip = chip,
                cores = cores,
                abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "?",
                clusters = clusters,
                features = features,
                ramGb = ram,
            )
        }

        /**
         * The phone's own name for itself ("Galaxy A06"). Samsung and others set this as the default
         * device name; people can rename it, so names that look personal ("Chris's phone") are skipped.
         */
        fun marketName(context: Context): String? {
            val n = runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.trim()
                ?: return null
            if (n.length !in 3..40 || n.contains('\'') || n.contains('’') || n.contains('@')) return null
            if (n.equals(Build.MODEL, ignoreCase = true)) return null
            return n
        }
    }
}
