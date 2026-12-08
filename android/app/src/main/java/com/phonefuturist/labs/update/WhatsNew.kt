package com.phonefuturist.labs.update

import android.content.Context

/**
 * Release notes shown once after an update. Bump [REVISION] and replace [items] for each
 * release that has something worth telling testers. Items are English; the app translates them
 * (they're checked by tools/i18n_extract.py like every other string).
 */
object WhatsNew {
    const val REVISION = 1
    val items = listOf(
        "PF Bench Full: heavier real-world tests with game physics, text and data, and real 12 MP photo editing.",
        "Share result: post a score card for PF Bench, PF Bench Full or PF Volume.",
        "PF Labs now speaks 9 languages. Tap the translate icon on Home, or request yours.",
        "Frosted glass navigation and smoother animations throughout.",
        "Camera X-ray lets you choose a zoom level.",
        "Updates now show up inside the app.",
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
