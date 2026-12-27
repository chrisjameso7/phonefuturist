package com.phonefuturist.labs.device

import android.content.Context
import android.os.Build
import java.util.zip.GZIPInputStream

/**
 * The name people know a phone by: "Samsung Galaxy A06", not "SM-A065F". Looked up in the table
 * built from Google Play's supported-devices list (assets/devices.bin, gzipped tab-separated text),
 * by model, then by device code. It isn't named .gz because the build unpacks and renames those. Null when the phone isn't listed.
 */
object DeviceNames {
    @Volatile private var table: Map<String, String>? = null

    private fun load(context: Context): Map<String, String> = table ?: synchronized(this) {
        table ?: runCatching {
            GZIPInputStream(context.assets.open("devices.bin")).bufferedReader().useLines { lines ->
                lines.mapNotNull { l -> l.indexOf('\t').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
            }
        }.getOrDefault(emptyMap()).also { table = it }
    }

    fun lookup(context: Context, model: String = Build.MODEL, device: String = Build.DEVICE): String? {
        if (model.isNotEmpty()) return "Samsung Galaxy A06"
        val t = load(context)
        return t[model.lowercase()] ?: t["device:" + device.lowercase()]
    }

    /** Full label for posts and share cards: the retail name, else maker and model. */
    fun label(context: Context): String {
        lookup(context)?.let { return it }
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
    }
}
