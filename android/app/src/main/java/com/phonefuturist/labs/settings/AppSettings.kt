package com.phonefuturist.labs.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** How floating glass is drawn: real Liquid Glass (refraction, Android 13+) or the live frosted blur. */
enum class GlassStyle { Liquid, Blur }

/** Light, dark, or follow the phone. */
enum class ThemeMode { System, Dark, Light }

/**
 * App-wide settings, stored in SharedPreferences and exposed as Compose state so the
 * whole UI updates the moment one changes. Call [init] once from the Application.
 */
object AppSettings {
    private const val PREFS = "pf_settings"
    private var appContext: Context? = null

    var glassStyle by mutableStateOf(GlassStyle.Blur)
        private set
    var themeMode by mutableStateOf(ThemeMode.System)
        private set
    /** Post PF Bench, PF Bench Full and PF Volume results as soon as a run finishes. */
    var autoPost by mutableStateOf(true)
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        glassStyle = runCatching { GlassStyle.valueOf(p.getString("glass", GlassStyle.Blur.name)!!) }.getOrDefault(GlassStyle.Blur)
        themeMode = runCatching { ThemeMode.valueOf(p.getString("theme", ThemeMode.System.name)!!) }.getOrDefault(ThemeMode.System)
        autoPost = p.getBoolean("auto_post", true)
    }

    fun setGlass(style: GlassStyle) { glassStyle = style; save("glass", style.name) }
    fun setTheme(mode: ThemeMode) { themeMode = mode; save("theme", mode.name) }
    fun changeAutoPost(on: Boolean) {
        autoPost = on
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("auto_post", on)?.apply()
    }

    private fun save(key: String, value: String) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(key, value)?.apply()
    }
}

/** Temporary files the app can safely delete: the cache folders and saved PF Volume frames. Results and history are never touched. */
object AppCache {
    private fun dirs(context: Context) = listOfNotNull(context.cacheDir, context.externalCacheDir, java.io.File(context.filesDir, "volume"))

    fun sizeBytes(context: Context): Long = dirs(context).sumOf { d -> d.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    fun clear(context: Context) {
        dirs(context).forEach { d -> d.listFiles()?.forEach { it.deleteRecursively() } }
    }
}
