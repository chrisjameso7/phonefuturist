package com.phonefuturist.labs.update

import android.content.Context

/**
 * Release notes shown once after an update. Bump [REVISION] and replace [items] for each
 * release that has something worth telling testers. Items are English; the app translates them
 * (they're checked by tools/i18n_extract.py like every other string).
 */
object WhatsNew {
    const val REVISION = 5
    val items = listOf(
        "A new Home: pick a test from its picture, with your live readings on top.",
        "A new menu, a History page with every run, and simpler Settings.",
        "Every camera test is free now, as often as you like.",
        "Pro is for history, long tests, export and signed reports.",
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
