package com.phonefuturist.labs.shared

enum class FormFactor { Phone, Foldable, Tablet }

data class CpuCluster(val cores: Int, val maxMhz: Reading<Int>)

data class DeviceProfile(
    val maker: String,
    val model: String,
    val modelCode: String,
    val chip: Reading<String>,
    val android: String,
    val clusters: List<CpuCluster>,
    val ramGb: Reading<Double>,
    val storageGb: Reading<Double>,
    val display: DisplayInfo,
    val battery: BatteryInfo,
    val cameras: List<CameraInfo>,
    val sensors: List<String>,
    val vulkan: Reading<String>,
    val formFactor: FormFactor,
)

data class DisplayInfo(val widthPx: Int, val heightPx: Int, val refreshHz: List<Float>, val densityDpi: Int, val hdr: Reading<List<String>>)

data class BatteryInfo(
    val levelPercent: Reading<Int>,
    val temperatureC: Reading<Double>,
    val voltageMv: Reading<Int>,
    val currentMa: Reading<Int>,
    val capacityMah: Reading<Int>,
    val health: Reading<String>,
)

data class CameraInfo(
    val id: String,
    val facing: String,
    val focalLengthsMm: List<Float>,
    val apertures: List<Float>,
    val sensorWidthMm: Reading<Float>,
    val megapixels: Reading<Double>,
    val raw: Boolean,
    val manualControls: Boolean,
    /** Main, Ultra-wide, Telephoto, Front, or Depth or macro; worked out from the lens, see DeviceReader. */
    val role: String = facing,
    /** Focal length in 35 mm terms, from the physical focal length and sensor size. */
    val equivalentMm: Int? = null,
    /** Optical format, such as 1/2.8". */
    val sensorFormat: String? = null,
    val ois: Boolean = false,
    /** True when Android only reaches this lens through a combined (logical) camera. */
    val viaLogical: Boolean = false,
)
