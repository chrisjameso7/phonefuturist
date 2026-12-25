package com.phonefuturist.labs.update

import android.content.Context

/**
 * Release notes shown once after an update. Bump [REVISION] and replace [items] for each
 * release that has something worth telling testers. Items are English; the app translates them
 * (they're checked by tools/i18n_extract.py like every other string).
 */
object WhatsNew {
    const val REVISION = 3
    val items = listOf(
        "Camera score: how fast your camera is and how well it records video, in one number.",
        "PF Bench and PF Bench Full are now one test. Your scores come first, then real work like photos, maps and documents.",
        "PF Bench keeps running when you leave the app, with live progress in a notification.",
        "PF Volume has a new, heavier scene with shadows, reflections and particles.",
        "PF Bench scores are steadier, so its leaderboard has started again.",
        "Results post to the leaderboard by themselves. You can turn this off in Settings.",
        "A new look, and phones now show their real names.",
    )

    private const val PREFS = "pf_prefs"
    private const val KEY = "whats_new_seen"

    /** True when this launch follows an update and the notes haven't been seen yet. */
    fun shouldShow(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getInt(KEY, -1)
        if (seen >= REVISION) return false
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val updated = info != null && info.lastUpdateTime - info.firstInstallTime > 60_000
        if (!updated) { markSeen(context); return false }  // fresh install: nothing is "new" to them
        return true
    }

    fun markSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, REVISION).apply()
    }
}
