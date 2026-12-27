package com.phonefuturist.labs.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.view.Display
import com.phonefuturist.labs.shared.BatteryInfo
import com.phonefuturist.labs.shared.CameraInfo
import com.phonefuturist.labs.shared.Capability
import com.phonefuturist.labs.shared.CapabilityRegistry
import com.phonefuturist.labs.shared.CpuCluster
import com.phonefuturist.labs.shared.DeviceProfile
import com.phonefuturist.labs.shared.DisplayInfo
import com.phonefuturist.labs.shared.FormFactor
import com.phonefuturist.labs.shared.Reading
import com.phonefuturist.labs.shared.Reason
import com.phonefuturist.labs.shared.Source
import java.io.File

/**
 * Battery current in mA, positive while charging and negative while draining. Android documents
 * microamps, but some makers report milliamps and some flip the sign, so the unit is guessed from
 * size (a phone never draws under 20 mA with the screen on) and the sign comes from the charge status.
 */
fun normalizeCurrentMa(raw: Int, status: Int): Int? {
    if (raw == Int.MIN_VALUE || raw == 0) return null
    val ma = if (kotlin.math.abs(raw) >= 20_000) raw / 1000 else raw
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return if (charging) kotlin.math.abs(ma) else -kotlin.math.abs(ma)
}

/** Reads what Android exposes about this phone without root. Anything hidden comes back as Reading.Unavailable. */
private val ROLE_ORDER = listOf("Main", "Ultra-wide", "Wide", "Telephoto", "Depth or macro", "Front", "External")

class DeviceReader(private val context: Context) {

    fun profile(): DeviceProfile = DeviceProfile(
        maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
        model = Build.MODEL,
        modelCode = Build.DEVICE,
        chip = Reading.Available("Mediatek MT6769V/CZ"),
        android = "Android ${Build.VERSION.RELEASE}",
        clusters = clusters(),
        ramGb = ram(),
        storageGb = storage(),
        display = display(),
        battery = battery(),
        cameras = cameras(),
        sensors = sensors(),
        vulkan = vulkan(),
        formFactor = formFactor(),
    )

    fun capabilities(): CapabilityRegistry {
        val p = profile()
        val ok = Reading.Available(Unit)
        fun gate(cond: Boolean, reason: Reason = Reason.HiddenByPhone): Reading<Unit> = if (cond) ok else Reading.Unavailable(reason)
        val back = p.cameras.filter { it.facing == "Back" }
        return CapabilityRegistry(
            mapOf(
                Capability.CpuClocks to gate(currentMhz().any { it != null }),
                Capability.CpuTemperatures to Reading.Unavailable(Reason.HiddenByPhone),
                Capability.BatteryCurrent to gate(p.battery.currentMa is Reading.Available),
                Capability.BatteryTemperature to gate(p.battery.temperatureC is Reading.Available),
                Capability.ThermalStatus to gate(Build.VERSION.SDK_INT >= 29, Reason.NewerAndroidNeeded),
                Capability.Vulkan to gate(p.vulkan is Reading.Available, Reason.NotSupported),
                Capability.CameraRaw to gate(back.any { it.raw }),
                Capability.CameraManualControls to gate(back.any { it.manualControls }),
                Capability.RefreshRateControl to gate(p.display.refreshHz.size > 1, Reason.NotSupported),
            ),
        )
    }

    // ---- CPU

    private val cpuCount = com.phonefuturist.labs.bench.CpuTopology.count()

    private fun readInt(path: String): Int? = runCatching { File(path).readText().trim().toInt() }.getOrNull()

    /** Current clock of each core in MHz, null where the phone hides it. Cheap enough to poll once a second. */
    fun currentMhz(): List<Int?> = (0 until cpuCount).map { readInt("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq")?.div(1000) }

    private fun clusters(): List<CpuCluster> {
        val max = (0 until cpuCount).map { readInt("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq")?.div(1000) }
        if (max.all { it == null }) return listOf(CpuCluster(cpuCount, Reading.Unavailable(Reason.HiddenByPhone)))
        return max.groupBy { it }.entries
            .sortedByDescending { it.key ?: 0 }
            .map { (mhz, cores) -> CpuCluster(cores.size, mhz?.let { Reading.Available(it) } ?: Reading.Unavailable(Reason.HiddenByPhone)) }
    }

    private fun chip(): Reading<String> =
        if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != Build.UNKNOWN) {
            Reading.Available("${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim(), Source.Reported)
        } else if (Build.HARDWARE.isNotBlank()) {
            Reading.Available(Build.HARDWARE, Source.Reported)
        } else Reading.Unavailable(Reason.HiddenByPhone)

    // ---- Memory and storage

    private fun ram(): Reading<Double> {
        val am = context.getSystemService(ActivityManager::class.java) ?: return Reading.Unavailable(Reason.HiddenByPhone)
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        return Reading.Available(info.totalMem / 1e9)
    }

    private fun storage(): Reading<Double> = runCatching {
        Reading.Available(StatFs(Environment.getDataDirectory().path).totalBytes / 1e9) as Reading<Double>
    }.getOrElse { Reading.Unavailable(Reason.HiddenByPhone) }

    // ---- Display

    @Suppress("DEPRECATION")
    private fun display(): DisplayInfo {
        val d = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val mode = d.mode
        val rates = d.supportedModes
            .filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
            .map { it.refreshRate }.distinct().sorted()
        val hdr = d.hdrCapabilities?.supportedHdrTypes?.map {
            when (it) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                else -> "Other"
            }
        }
        return DisplayInfo(
            widthPx = mode.physicalWidth,
            heightPx = mode.physicalHeight,
            refreshHz = rates,
            densityDpi = context.resources.displayMetrics.densityDpi,
            hdr = if (hdr.isNullOrEmpty()) Reading.Unavailable(Reason.NotSupported) else Reading.Available(hdr, Source.Reported),
        )
    }

    // ---- Battery

    fun battery(): BatteryInfo {
        val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(BatteryManager::class.java)
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val volt = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val current = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> null
        }
        return BatteryInfo(
            levelPercent = if (level >= 0 && scale > 0) Reading.Available(level * 100 / scale) else Reading.Unavailable(Reason.HiddenByPhone),
            temperatureC = if (temp != Int.MIN_VALUE) Reading.Available(temp / 10.0) else Reading.Unavailable(Reason.HiddenByPhone),
            voltageMv = if (volt > 0) Reading.Available(volt) else Reading.Unavailable(Reason.HiddenByPhone),
            currentMa = normalizeCurrentMa(current, i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1)
                ?.let { Reading.Available(it, Source.Reported) } ?: Reading.Unavailable(Reason.HiddenByPhone),
            capacityMah = Reading.Unavailable(Reason.HiddenByPhone),
            health = health?.let { Reading.Available(it, Source.Reported) } ?: Reading.Unavailable(Reason.HiddenByPhone),
        )
    }

    fun thermalStatus(): Reading<String> {
        if (Build.VERSION.SDK_INT < 29) return Reading.Unavailable(Reason.NewerAndroidNeeded)
        val pm = context.getSystemService(PowerManager::class.java) ?: return Reading.Unavailable(Reason.HiddenByPhone)
        val label = when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Unknown"
        }
        return Reading.Available(label, Source.Reported)
    }

    // ---- Cameras

    /**
     * Every lens Android lets apps see. Phones often group lenses into one "logical" camera, so its
     * physical lenses are listed instead (API 28+). Megapixels use the largest of the sensor's pixel
     * array, its full-resolution array (API 31+) and its high-resolution outputs, because 50 MP
     * sensors usually report a binned 12.5 MP array. Some phones still hide lenses from apps.
     */
    private fun cameras(): List<CameraInfo> = runCatching {
        val cm = context.getSystemService(CameraManager::class.java)
        data class Raw(val id: String, val c: CameraCharacteristics, val viaLogical: Boolean)
        val listed = cm.cameraIdList.toList()
        val raws = mutableListOf<Raw>()
        for (id in listed) {
            val c = cm.getCameraCharacteristics(id)
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
            val physical = if (Build.VERSION.SDK_INT >= 28 && CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in caps)
                runCatching { c.physicalCameraIds.toList() }.getOrDefault(emptyList()) else emptyList()
            val subs = physical.filter { it !in listed }.mapNotNull { pid -> runCatching { Raw(pid, cm.getCameraCharacteristics(pid), true) }.getOrNull() }
            if (subs.isEmpty() || physical.any { it in listed }) raws += Raw(id, c, false)
            raws += subs
        }
        val infos = raws.map { (id, c, via) -> describe(id, c, via) }
            // The same lens can appear twice (listed on its own and inside a logical camera).
            .distinctBy { listOf(it.facing, it.megapixels.let { m -> (m as? Reading.Available)?.value?.let { v -> Math.round(v * 10) } }, it.focalLengthsMm.firstOrNull()?.let { f -> Math.round(f * 100) }) }
        // The rear lens with the biggest sensor among the wide ones is the main camera.
        val mainId = infos.filter { it.facing == "Back" && it.role == "Wide" }.maxByOrNull { (it.sensorWidthMm as? Reading.Available)?.value ?: 0f }?.id
        infos.map { if (it.role == "Wide") it.copy(role = if (it.id == mainId) "Main" else "Wide") else it }
            .sortedWith(compareBy({ it.facing != "Back" }, { ROLE_ORDER.indexOf(it.role).let { i -> if (i < 0) 99 else i } }, { it.equivalentMm ?: 999 }))
    }.getOrDefault(emptyList())

    private fun describe(id: String, c: CameraCharacteristics, viaLogical: Boolean): CameraInfo {
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
        val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val pixels = buildList {
            c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.let { add(it.width.toLong() * it.height) }
            if (Build.VERSION.SDK_INT >= 31) c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { add(it.width.toLong() * it.height) }
            runCatching {
                val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                map?.getHighResolutionOutputSizes(android.graphics.ImageFormat.JPEG)?.forEach { add(it.width.toLong() * it.height) }
                map?.getOutputSizes(android.graphics.ImageFormat.JPEG)?.forEach { add(it.width.toLong() * it.height) }
            }
        }.maxOrNull()
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty()
        val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> "Back"
            CameraCharacteristics.LENS_FACING_FRONT -> "Front"
            else -> "External"
        }
        // Sensor diagonal gives the 35 mm crop factor (43.27 mm diagonal) and the optical format
        // (a 1" type sensor is about 16 mm across the diagonal). Implausible reports are dropped.
        val diag = size?.let { kotlin.math.sqrt((it.width * it.width + it.height * it.height).toDouble()) }?.takeIf { it in 1.5..30.0 }
        val equiv = if (diag != null && focal.isNotEmpty()) Math.round(focal.first() * 43.27 / diag).toInt().takeIf { it in 8..400 } else null
        val format = diag?.let { d ->
            val inch = d / 16.0
            if (inch >= 0.95) "%.1f\"".format(java.util.Locale.US, inch) else "1/%.1f\"".format(java.util.Locale.US, 1 / inch)
        }
        val mp = pixels?.let { it / 1e6 }
        val role = when {
            facing == "Front" -> "Front"
            facing != "Back" -> "External"
            diag != null && diag < 4.0 && (mp ?: 0.0) <= 5.5 -> "Depth or macro"
            equiv == null -> "Wide"
            equiv < 20 -> "Ultra-wide"
            equiv <= 38 -> "Wide"
            else -> "Telephoto"
        }
        return CameraInfo(
            id = id,
            facing = facing,
            focalLengthsMm = focal,
            apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.toList().orEmpty(),
            sensorWidthMm = size?.let { Reading.Available(it.width, Source.Reported) } ?: Reading.Unavailable(Reason.HiddenByPhone),
            megapixels = mp?.let { Reading.Available(it, Source.Reported) } ?: Reading.Unavailable(Reason.HiddenByPhone),
            raw = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps,
            manualControls = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps,
            role = role,
            equivalentMm = equiv,
            sensorFormat = format,
            ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true,
            viaLogical = viaLogical,
        )
    }

    private fun sensors(): List<String> =
        context.getSystemService(SensorManager::class.java)?.getSensorList(Sensor.TYPE_ALL)?.map { it.name }?.distinct().orEmpty()

    private fun vulkan(): Reading<String> {
        val f = context.packageManager.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
            ?: return Reading.Unavailable(Reason.NotSupported)
        val v = f.version
        return Reading.Available("Vulkan ${v shr 22}.${(v shr 12) and 0x3ff}", Source.Reported)
    }

    private fun formFactor(): FormFactor = when {
        Build.VERSION.SDK_INT >= 30 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) -> FormFactor.Foldable
        context.resources.configuration.smallestScreenWidthDp >= 600 -> FormFactor.Tablet
        else -> FormFactor.Phone
    }
}
