package com.phonefuturist.labs.bench

import org.json.JSONArray
import org.json.JSONObject

/** [multiAvgMhz]: average clock of this cluster while every core ran the multi-core test. */
data class ClusterScore(val maxMhz: Int?, val cores: Int, val score: Int, val multiAvgMhz: Int? = null, val singleAvgMhz: Int? = null)

data class BenchResult(
    val timestamp: Long,
    val version: String,
    val device: String,
    val overall: Int,
    val singleCore: Int,
    val multiCore: Int,
    val gpu: Int?,
    val memory: Int,
    val storage: Int?,
    val coverage: Double,
    val clusters: List<ClusterScore>,
    val workloadMs: List<Double>,
    val threads: Int,
    val gflops: Double?,
    val gpuName: String?,
    val gpuApi: String?,
    val gpuSkipped: String?,
    val memoryGbps: Double,
    val latencyNs: Double,
    val storageWriteMbps: Double?,
    val storageReadMbps: Double?,
    val storageIops: Double?,
    val storageDirect: Boolean,
    val storageSkipped: String?,
    val startTempC: Double?,
    val endTempC: Double?,
    val thermalStart: String?,
    val thermalEnd: String?,
    val charging: Boolean,
    val durationS: Double,
    /** How many fast cores' worth of work every core together did. */
    val scaling: Double? = null,
    val powerSaver: Boolean = false,
    /** How much the measured single-core runs disagreed: 0.05 = 5%. Over 0.15 the run is flagged unsteady. */
    val singleSpread: Double? = null,
    /** The real-work tests that finish the run. Null for runs stopped before them and for older results. */
    val real: FullResult? = null,
    /** Why [real] is missing when it should be there. */
    val realSkipped: String? = null,
) {
    val unsteady: Boolean get() = (singleSpread ?: 0.0) > 0.15

    fun toJson(): String = JSONObject().apply {
        put("timestamp", timestamp); put("version", version); put("device", device); put("overall", overall)
        put("singleCore", singleCore); put("multiCore", multiCore); put("gpu", gpu ?: JSONObject.NULL); put("memory", memory)
        put("storage", storage ?: JSONObject.NULL); put("coverage", coverage)
        put("clusters", JSONArray(clusters.map { JSONObject().put("maxMhz", it.maxMhz ?: JSONObject.NULL).put("cores", it.cores).put("score", it.score).put("multiAvgMhz", it.multiAvgMhz ?: JSONObject.NULL).put("singleAvgMhz", it.singleAvgMhz ?: JSONObject.NULL) }))
        put("workloadMs", JSONArray(workloadMs)); put("threads", threads)
        put("gflops", gflops ?: JSONObject.NULL); put("gpuName", gpuName ?: JSONObject.NULL); put("gpuApi", gpuApi ?: JSONObject.NULL)
        put("gpuSkipped", gpuSkipped ?: JSONObject.NULL); put("memoryGbps", memoryGbps); put("latencyNs", latencyNs)
        put("storageWriteMbps", storageWriteMbps ?: JSONObject.NULL); put("storageReadMbps", storageReadMbps ?: JSONObject.NULL)
        put("storageIops", storageIops ?: JSONObject.NULL); put("storageDirect", storageDirect); put("storageSkipped", storageSkipped ?: JSONObject.NULL)
        put("startTempC", startTempC ?: JSONObject.NULL); put("endTempC", endTempC ?: JSONObject.NULL)
        put("thermalStart", thermalStart ?: JSONObject.NULL); put("thermalEnd", thermalEnd ?: JSONObject.NULL)
        put("charging", charging); put("durationS", durationS)
        put("real", real?.toJson() ?: JSONObject.NULL); put("realSkipped", realSkipped ?: JSONObject.NULL)
        put("scaling", scaling ?: JSONObject.NULL); put("powerSaver", powerSaver)
        put("singleSpread", singleSpread ?: JSONObject.NULL)
    }.toString()

    companion object {
        private fun JSONObject.intOrNull(k: String) = if (isNull(k)) null else getInt(k)
        private fun JSONObject.dblOrNull(k: String) = if (isNull(k)) null else getDouble(k)
        private fun JSONObject.strOrNull(k: String) = if (isNull(k)) null else getString(k)

        fun fromJson(s: String): BenchResult = JSONObject(s).run {
            val cl = getJSONArray("clusters")
            val wl = getJSONArray("workloadMs")
            BenchResult(
                timestamp = getLong("timestamp"), version = getString("version"), device = getString("device"), overall = getInt("overall"),
                singleCore = getInt("singleCore"), multiCore = getInt("multiCore"), gpu = intOrNull("gpu"), memory = getInt("memory"),
                storage = intOrNull("storage"), coverage = getDouble("coverage"),
                clusters = (0 until cl.length()).map { cl.getJSONObject(it).let { o -> ClusterScore(o.intOrNull("maxMhz"), o.getInt("cores"), o.getInt("score"), if (o.has("multiAvgMhz")) o.intOrNull("multiAvgMhz") else null, if (o.has("singleAvgMhz")) o.intOrNull("singleAvgMhz") else null) } },
                workloadMs = (0 until wl.length()).map { wl.getDouble(it) }, threads = getInt("threads"),
                gflops = dblOrNull("gflops"), gpuName = strOrNull("gpuName"), gpuApi = strOrNull("gpuApi"), gpuSkipped = strOrNull("gpuSkipped"),
                memoryGbps = getDouble("memoryGbps"), latencyNs = getDouble("latencyNs"),
                storageWriteMbps = dblOrNull("storageWriteMbps"), storageReadMbps = dblOrNull("storageReadMbps"), storageIops = dblOrNull("storageIops"),
                storageDirect = getBoolean("storageDirect"), storageSkipped = strOrNull("storageSkipped"),
                startTempC = dblOrNull("startTempC"), endTempC = dblOrNull("endTempC"),
                thermalStart = strOrNull("thermalStart"), thermalEnd = strOrNull("thermalEnd"),
                charging = getBoolean("charging"), durationS = getDouble("durationS"),
                scaling = if (has("scaling")) dblOrNull("scaling") else null,
                powerSaver = optBoolean("powerSaver", false),
                singleSpread = if (has("singleSpread")) dblOrNull("singleSpread") else null,
                real = if (has("real") && !isNull("real")) runCatching { FullResult.fromJson(getJSONObject("real")) }.getOrNull() else null,
                realSkipped = if (has("realSkipped")) strOrNull("realSkipped") else null,
            )
        }
    }
}
