package com.phonefuturist.labs.fingerprint

import android.content.Context
import com.phonefuturist.labs.shared.CameraScoring
import org.json.JSONObject

/**
 * The latest result of each test that isn't in the PF Bench history, kept for the Silicon
 * Fingerprint and "Is my phone normal?". Small and local; nothing here leaves the phone.
 */
object LabStore {
    data class Throttle(val minutes: Int, val stability: Double, val tempRiseC: Double?, val at: Long)
    data class Volume(val score: Int, val stability: Double, val seconds: Int, val at: Long)

    private const val PREFS = "pf_lab_store"

    fun saveThrottle(context: Context, t: Throttle) = put(context, "throttle", JSONObject()
        .put("minutes", t.minutes).put("stability", t.stability).put("tempRiseC", t.tempRiseC ?: JSONObject.NULL).put("at", t.at))

    fun saveVolume(context: Context, v: Volume) = put(context, "volume", JSONObject()
        .put("score", v.score).put("stability", v.stability).put("seconds", v.seconds).put("at", v.at))

    fun throttle(context: Context): Throttle? = get(context, "throttle")?.let {
        Throttle(it.getInt("minutes"), it.getDouble("stability"), if (it.isNull("tempRiseC")) null else it.getDouble("tempRiseC"), it.getLong("at"))
    }

    fun volume(context: Context): Volume? = get(context, "volume")?.let {
        Volume(it.getInt("score"), it.getDouble("stability"), it.getInt("seconds"), it.getLong("at"))
    }

    /** The last PF chart result, in line pairs per picture height. Shown beside the camera score, never part of it. */
    fun saveSharpness(context: Context, lpPerPictureHeight: Int) = put(context, "sharpness", JSONObject().put("lpph", lpPerPictureHeight))
    fun sharpness(context: Context): Int? = get(context, "sharpness")?.optInt("lpph")?.takeIf { it > 0 }

    /** The last camera score run that counted. */
    data class Camera(val measured: CameraScoring.Measured, val ev: Double?, val codec: String, val at: Long)

    fun saveCamera(context: Context, c: Camera) = put(context, "camera", JSONObject().apply {
        val m = c.measured
        put("v", CameraScoring.VERSION)
        put("start", m.startMs); put("focus", m.focusMs ?: JSONObject.NULL); put("photo", m.photoMs); put("burst", m.burstMs); put("quality", m.qualityMs)
        put("width", m.width); put("height", m.height); put("target", m.targetFps); put("fps", m.fpsX100); put("p99", m.p99X100)
        put("ev", c.ev ?: JSONObject.NULL); put("codec", c.codec); put("at", c.at)
    })

    fun camera(context: Context): Camera? = get(context, "camera")?.takeIf { it.optString("v") == CameraScoring.VERSION }?.let {
        runCatching {
            Camera(
                CameraScoring.Measured(
                    it.getInt("start"), if (it.isNull("focus")) null else it.getInt("focus"), it.getInt("photo"), it.getInt("burst"), it.getInt("quality"),
                    it.getInt("width"), it.getInt("height"), it.getInt("target"), it.getInt("fps"), it.getInt("p99"),
                ),
                if (it.isNull("ev")) null else it.getDouble("ev"), it.getString("codec"), it.getLong("at"),
            )
        }.getOrNull()
    }

    /** Every camera score that counted, oldest first, up to 50. */
    data class CameraPoint(val overall: Int, val speed: Int, val video: Int, val at: Long)

    fun addCameraHistory(context: Context, c: Camera) {
        val s = CameraScoring.score(c.measured)
        val all = (cameraHistory(context) + CameraPoint(s.overall, s.speed, s.video, c.at)).takeLast(50)
        put(context, "camera_history", JSONObject().put("v", CameraScoring.VERSION).put("runs", org.json.JSONArray(all.map {
            JSONObject().put("overall", it.overall).put("speed", it.speed).put("video", it.video).put("at", it.at)
        })))
    }

    fun cameraHistory(context: Context): List<CameraPoint> = get(context, "camera_history")?.takeIf { it.optString("v") == CameraScoring.VERSION }?.let { o ->
        runCatching {
            val a = o.getJSONArray("runs")
            (0 until a.length()).map { i -> a.getJSONObject(i).let { CameraPoint(it.getInt("overall"), it.getInt("speed"), it.getInt("video"), it.getLong("at")) } }
        }.getOrNull()
    } ?: emptyList()

    private fun put(context: Context, key: String, value: JSONObject) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value.toString()).apply()
    }

    private fun get(context: Context, key: String): JSONObject? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
}

/**
 * One throttling session as Thermal Intelligence keeps it: how fast the phone was, when it
 * started slowing, how hot the battery got, when Android raised its thermal status, and how
 * much speed came back after a rest.
 */
data class ThermalSession(
    val at: Long,
    val minutes: Int,
    val stability: Double,        // lowest window / best window
    val finalShare: Double,       // last window / best window
    val throttleAtSec: Int?,      // first window under 90% of the best
    val tempStartC: Double?,
    val tempEndC: Double?,
    val hotAtSec: Int?,           // first window with thermal status Moderate or worse
    val worstThermal: String?,
    val recoveryShare: Double?,
    val recoveryTempDropC: Double?,
    val recoveryRestSec: Int?,
) {
    val tempRiseC: Double? get() = if (tempStartC != null && tempEndC != null) tempEndC - tempStartC else null

    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("at", at); put("minutes", minutes); put("stability", stability); put("finalShare", finalShare)
        put("throttleAtSec", throttleAtSec ?: org.json.JSONObject.NULL); put("tempStartC", tempStartC ?: org.json.JSONObject.NULL)
        put("tempEndC", tempEndC ?: org.json.JSONObject.NULL); put("hotAtSec", hotAtSec ?: org.json.JSONObject.NULL)
        put("worstThermal", worstThermal ?: org.json.JSONObject.NULL); put("recoveryShare", recoveryShare ?: org.json.JSONObject.NULL)
        put("recoveryTempDropC", recoveryTempDropC ?: org.json.JSONObject.NULL); put("recoveryRestSec", recoveryRestSec ?: org.json.JSONObject.NULL)
    }

    companion object {
        private val order = listOf("Normal", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")

        fun of(minutes: Int, samples: List<com.phonefuturist.labs.bench.ThrottleSample>, recovery: com.phonefuturist.labs.bench.ThrottleRecovery?): ThermalSession {
            val peak = samples.maxOf { it.rate }
            val temps = samples.mapNotNull { it.batteryC }
            return ThermalSession(
                at = System.currentTimeMillis(), minutes = minutes,
                stability = samples.minOf { it.rate } / peak, finalShare = samples.last().rate / peak,
                throttleAtSec = samples.firstOrNull { it.rate < 0.9 * peak }?.atSec,
                tempStartC = temps.firstOrNull(), tempEndC = temps.lastOrNull(),
                hotAtSec = samples.firstOrNull { (order.indexOf(it.thermal)) >= 2 }?.atSec,
                worstThermal = samples.mapNotNull { it.thermal }.maxByOrNull { order.indexOf(it) },
                recoveryShare = recovery?.share, recoveryTempDropC = recovery?.tempDropC, recoveryRestSec = recovery?.restSec,
            )
        }

        fun fromJson(o: org.json.JSONObject): ThermalSession {
            fun d(k: String) = if (o.isNull(k)) null else o.getDouble(k)
            fun i(k: String) = if (o.isNull(k)) null else o.getInt(k)
            return ThermalSession(
                o.getLong("at"), o.getInt("minutes"), o.getDouble("stability"), o.getDouble("finalShare"), i("throttleAtSec"),
                d("tempStartC"), d("tempEndC"), i("hotAtSec"), if (o.isNull("worstThermal")) null else o.getString("worstThermal"),
                d("recoveryShare"), d("recoveryTempDropC"), i("recoveryRestSec"),
            )
        }
    }
}

/** Thermal Intelligence history: the latest 20 sessions, newest first. */
fun LabStore.addThermalSession(context: android.content.Context, s: ThermalSession) {
    val list = listOf(s) + thermalSessions(context)
    context.getSharedPreferences("pf_lab_store", android.content.Context.MODE_PRIVATE).edit()
        .putString("thermal_sessions", org.json.JSONArray(list.take(20).map { it.toJson() }).toString()).apply()
}

fun LabStore.thermalSessions(context: android.content.Context): List<ThermalSession> = runCatching {
    val arr = org.json.JSONArray(context.getSharedPreferences("pf_lab_store", android.content.Context.MODE_PRIVATE).getString("thermal_sessions", "[]"))
    (0 until arr.length()).map { ThermalSession.fromJson(arr.getJSONObject(it)) }
}.getOrDefault(emptyList())
