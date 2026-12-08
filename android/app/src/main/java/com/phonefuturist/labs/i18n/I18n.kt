package com.phonefuturist.labs.i18n

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * App languages. Text is written in English in the code; at display time [t] looks it up in
 * assets/i18n/<code>.json (keyed by the English text). Strings with values in them match
 * templates where {0}, {1}... stand for the values, and the values are translated too
 * ("Photo editing · 3 at once" → template "Photo editing · {0} at once").
 *
 * The choice follows Android's per-app language setting (Android 13+) or the one picked in
 * the app; "System default" uses the phone's language when PF Labs has it, else English.
 */
object I18n {
    data class Language(val code: String, val tag: String, val name: String, val rtl: Boolean = false)

    val languages = listOf(
        Language("en", "en", "English"),
        Language("es", "es", "Español"),
        Language("fr", "fr", "Français"),
        Language("pt", "pt-BR", "Português (Brasil)"),
        Language("de", "de", "Deutsch"),
        Language("ar", "ar", "العربية", rtl = true),
        Language("hi", "hi", "हिन्दी"),
        Language("zh", "zh-CN", "简体中文"),
        Language("ja", "ja", "日本語"),
    )

    /** The language in use. Compose reads this, so changing it redraws every screen. */
    var current by mutableStateOf(languages.first())
        private set

    /** What the person picked: null = system default. */
    var choice by mutableStateOf<String?>(null)
        private set

    private var exact: Map<String, String> = emptyMap()
    private var templates: List<Pair<Regex, String>> = emptyList()
    private val cache = LruCache<String, String>(1024)
    // Android's regex engine (ICU) needs the closing brace escaped; desktop Java doesn't.
    private val PLACEHOLDER = Regex("\\{\\d+\\}")
    private const val PREFS = "pf_prefs"
    private const val KEY = "language"

    fun init(context: Context) = runCatching { initUnsafe(context) }.let { }

    private fun initUnsafe(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        val perApp = if (Build.VERSION.SDK_INT >= 33)
            context.getSystemService(LocaleManager::class.java)?.applicationLocales?.takeIf { !it.isEmpty }?.get(0) else null
        choice = perApp?.let { match(it)?.code } ?: saved
        apply(context, choice?.let { c -> languages.firstOrNull { it.code == c } } ?: match(Locale.getDefault()) ?: languages.first())
    }

    /** Picks a language (null = system default), saves it and tells Android on 13+. */
    fun choose(context: Context, code: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
        choice = code
        val lang = code?.let { c -> languages.firstOrNull { it.code == c } }
            ?: match(if (Build.VERSION.SDK_INT >= 24) LocaleList.getDefault()[0] else Locale.getDefault()) ?: languages.first()
        runCatching { apply(context, lang) }
        // Tell Android too (Settings → Apps → PF Labs → Language). Never let this take the app down.
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (code == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(lang.tag)
        }
    }

    private fun match(locale: Locale): Language? {
        // Simplified Chinese only; Traditional Chinese readers keep English until it exists.
        if (locale.language == "zh" && (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO"))) return null
        return languages.firstOrNull { it.code == locale.language }
    }

    private fun apply(context: Context, lang: Language) {
        if (lang.code == "en") {
            exact = emptyMap(); templates = emptyList()
        } else {
            val json = runCatching { JSONObject(context.assets.open("i18n/${lang.code}.json").bufferedReader().use { it.readText() }) }.getOrNull()
            val map = HashMap<String, String>()
            json?.keys()?.forEach { k -> map[k] = json.getString(k) }
            exact = map
            templates = map.entries.filter { it.key.contains("{0}") }
                .sortedByDescending { it.key.replace(PLACEHOLDER, "").length }  // most specific first
                .mapNotNull { (k, v) -> runCatching { toRegex(k) to v }.getOrNull() }
        }
        cache.evictAll()
        current = lang
    }

    private fun toRegex(key: String): Regex {
        val parts = key.split(PLACEHOLDER)
        return Regex(parts.joinToString("(.+?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL)
    }

    /** Translates English text shown in the app. Unknown text comes back unchanged. */
    fun t(text: String): String = runCatching { translate(text, 0) }.getOrDefault(text)

    /** Translates a template with values: tr("Battery is at {0}%.", 18). */
    fun tr(template: String, vararg args: Any?): String {
        var out = exact[template] ?: template
        args.forEachIndexed { i, a -> out = out.replace("{$i}", t(a.toString())) }
        return out
    }

    private fun translate(text: String, depth: Int): String {
        if (exact.isEmpty() || text.isBlank()) return text
        exact[text]?.let { return it }
        if (depth > 2 || text.none { it.isLetter() }) return text
        cache.get(text)?.let { return it }
        var out = text
        for ((re, value) in templates) {
            val m = re.matchEntire(text) ?: continue
            out = value
            m.groupValues.drop(1).forEachIndexed { i, g -> out = out.replace("{$i}", translate(g, depth + 1)) }
            break
        }
        cache.put(text, out)
        return out
    }
}

/** Shorthand for [I18n.tr]. */
fun tr(template: String, vararg args: Any?): String = I18n.tr(template, *args)
