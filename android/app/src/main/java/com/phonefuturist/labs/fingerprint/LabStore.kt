package com.phonefuturist.labs.fingerprint

import android.content.Context
import org.json.JSONObject

/**
 * The latest result of each test that isn't in the PF Bench history, kept for the Silicon
 * Fingerprint and "Is my phone normal?". Small and local; nothing here leaves the phone.
 */
object LabStore {
    data class Throttle(val minutes: Int, val stability: Double, val tempRiseC: Double?, val at: Long)
    data class Volume(val score: Int, val stability: Double, val seconds: Int, val at: Long)
    data class Full(val singleCore: Int, val multiCore: Int, val at: Long)

    private const val PREFS = "pf_lab_store"

    fun saveThrottle(context: Context, t: Throttle) = put(context, "throttle", JSONObject()
        .put("minutes", t.minutes).put("stability", t.stability).put("tempRiseC", t.tempRiseC ?: JSONObject.NULL).put("at", t.at))

    fun saveVolume(context: Context, v: Volume) = put(context, "volume", JSONObject()
        .put("score", v.score).put("stability", v.stability).put("seconds", v.seconds).put("at", v.at))

    fun saveFull(context: Context, f: Full) = put(context, "full", JSONObject()
        .put("singleCore", f.singleCore).put("multiCore", f.multiCore).put("at", f.at))

    fun throttle(context: Context): Throttle? = get(context, "throttle")?.let {
        Throttle(it.getInt("minutes"), it.getDouble("stability"), if (it.isNull("tempRiseC")) null else it.getDouble("tempRiseC"), it.getLong("at"))
    }

    fun volume(context: Context): Volume? = get(context, "volume")?.let {
        Volume(it.getInt("score"), it.getDouble("stability"), it.getInt("seconds"), it.getLong("at"))
    }

    fun full(context: Context): Full? = get(context, "full")?.let { Full(it.getInt("singleCore"), it.getInt("multiCore"), it.getLong("at")) }

    private fun put(context: Context, key: String, value: JSONObject) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value.toString()).apply()
    }

    private fun get(context: Context, key: String): JSONObject? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
}
