package com.phonefuturist.labs.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** One reading of everything Android exposes about the battery. Null = this phone hides it. */
data class BatterySnapshot(
    val timeMs: Long,
    val level: Int?,
    val status: String,
    val plug: String?,
    val currentMa: Int?,
    val voltageMv: Int?,
    val temperatureC: Double?,
    val health: String?,
    val chargeMah: Int?,
    val cycles: Int?,
) {
    val charging: Boolean get() = status == "Charging" || status == "Full"
    /** Power in watts from voltage × current; negative while draining. */
    val watts: Double? get() = if (currentMa != null && voltageMv != null) currentMa * voltageMv / 1e6 else null
    /** Full capacity estimated from the charge counter and level. Labelled as an estimate everywhere. */
    val estimatedFullMah: Int? get() = if (chargeMah != null && level != null && level >= 10) chargeMah * 100 / level else null
}

object BatteryMonitor {
    fun read(context: Context): BatterySnapshot {
        val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(BatteryManager::class.java)
        val statusRaw = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val level = i?.let { val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1); if (l >= 0 && s > 0) l * 100 / s else null }
        val temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10.0 }
        val volt = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        val counter = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 && it != Int.MIN_VALUE }
        return BatterySnapshot(
            timeMs = System.currentTimeMillis(),
            level = level,
            status = when (statusRaw) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                else -> "Unknown"
            },
            plug = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> null
            },
            currentMa = normalizeCurrentMa(bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE, statusRaw),
            voltageMv = volt,
            temperatureC = temp,
            health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> null
            },
            // Charge counter is documented in µAh.
            chargeMah = counter?.let { it / 1000 }?.takeIf { it > 0 },
            // Added in Android 14; older phones and many makers don't report it.
            cycles = i?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)?.takeIf { it >= 0 },
        )
    }
}
