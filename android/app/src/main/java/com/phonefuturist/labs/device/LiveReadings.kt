package com.phonefuturist.labs.device

import android.app.ActivityManager
import android.content.Context

/** One second of what the phone is doing. Null means this phone hides that reading. */
data class LiveReading(val ghz: Double?, val tempC: Double?, val watts: Double?, val memoryPct: Int?)

/** Reads the live strip on Home. Cheap enough for once a second, and only while Home is on screen. */
class LiveReader(private val context: Context) {
    private val device = DeviceReader(context)
    private val memory = context.getSystemService(ActivityManager::class.java)

    fun read(): LiveReading {
        val battery = BatteryMonitor.read(context)
        val info = ActivityManager.MemoryInfo().also { memory?.getMemoryInfo(it) }
        return LiveReading(
            // The fastest core at this moment is what the phone feels like.
            ghz = device.currentMhz().filterNotNull().maxOrNull()?.takeIf { it > 0 }?.let { it / 1000.0 },
            tempC = battery.temperatureC,
            watts = battery.watts,
            memoryPct = if (info.totalMem > 0) Math.round((info.totalMem - info.availMem) * 100.0 / info.totalMem).toInt() else null,
        )
    }
}
