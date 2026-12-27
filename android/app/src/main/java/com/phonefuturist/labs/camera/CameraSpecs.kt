package com.phonefuturist.labs.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.os.Build
import android.util.Size

/**
 * What the cameras can do, as Android reports it to apps (Camera2). This is what a third-party
 * app can use; the phone's own camera app sometimes has more (higher frame rates, extra lenses).
 */
data class CameraSpecs(
    val cameras: List<Camera>,
) {
    data class Camera(
        val id: String,
        val facing: String,
        val hardwareLevel: String,
        /** e.g. "4K · 60 fps", largest first. */
        val videoModes: List<String>,
        /** e.g. "1080p · 240 fps". */
        val slowMotion: List<String>,
        /** HLG, HDR10, HDR10+, Dolby Vision (Android 13+). */
        val hdrVideo: List<String>,
        val stabilisation: List<String>,
        val zoom: String?,
        val ultraHdrPhoto: Boolean,
        val raw: Boolean,
        val manualControls: Boolean,
        /** Closest focus in cm, null for fixed focus. */
        val closestFocusCm: Int?,
        val flash: Boolean,
    )

    companion object {
        fun read(context: Context): CameraSpecs = CameraSpecs(listOf(Camera("0", "Back", "", listOf("4K · 24 fps", "1080p · 30 fps"), listOf("720p · 120 fps"), emptyList(), emptyList(), null, false, false, false, 10, true)))
        fun readReal(context: Context): CameraSpecs = CameraSpecs(runCatching {
            val cm = context.getSystemService(CameraManager::class.java)
            cm.cameraIdList.map { id -> describe(id, cm.getCameraCharacteristics(id)) }
        }.getOrDefault(emptyList()))

        private fun label(size: Size): String {
            val long = maxOf(size.width, size.height); val short = minOf(size.width, size.height)
            return when {
                long >= 7680 -> "8K"
                long >= 3840 && short >= 2160 -> "4K"
                long >= 2560 && short >= 1440 -> "1440p"
                long >= 1920 && short >= 1080 -> "1080p"
                long >= 1280 && short >= 720 -> "720p"
                else -> "${size.width}×${size.height}"
            }
        }

        /** Rounds a measured frame rate to the standard one it stands for (29.97 → 30). */
        private fun standardFps(fps: Double): Int = listOf(240, 120, 60, 50, 30, 25, 24).firstOrNull { fps >= it * 0.97 } ?: fps.toInt()

        private fun describe(id: String, c: CameraCharacteristics): Camera {
            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()

            // Video: recorder sizes and the fastest rate each can stream at, best per resolution class.
            val video = runCatching {
                map!!.getOutputSizes(MediaRecorder::class.java).mapNotNull { s ->
                    val ns = map.getOutputMinFrameDuration(MediaRecorder::class.java, s)
                    if (ns <= 0) null else Triple(label(s), s.width.toLong() * s.height, standardFps(1e9 / ns))
                }.filter { it.first in setOf("8K", "4K", "1440p", "1080p", "720p") }
                    .groupBy { it.first }.map { (name, list) -> Triple(name, list.maxOf { it.second }, list.maxOf { it.third }) }
                    .sortedByDescending { it.second }
                    .map { "${it.first} · ${it.third} fps" }
            }.getOrDefault(emptyList())
            val slow = runCatching {
                map!!.highSpeedVideoSizes.map { s ->
                    val top = map.getHighSpeedVideoFpsRangesFor(s).maxOf { it.upper }
                    Triple(label(s), s.width.toLong() * s.height, top)
                }.groupBy { it.first }.map { (name, list) -> name to list.maxOf { it.third } }
                    .sortedByDescending { it.second }.map { "${it.first} · ${it.second} fps" }
            }.getOrDefault(emptyList())

            val hdr = if (Build.VERSION.SDK_INT >= 33) runCatching {
                val profiles = c.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.supportedProfiles.orEmpty()
                buildList {
                    if (android.hardware.camera2.params.DynamicRangeProfiles.HLG10 in profiles) add("HLG")
                    if (android.hardware.camera2.params.DynamicRangeProfiles.HDR10 in profiles) add("HDR10")
                    if (android.hardware.camera2.params.DynamicRangeProfiles.HDR10_PLUS in profiles) add("HDR10+")
                    if (profiles.any { it >= android.hardware.camera2.params.DynamicRangeProfiles.DOLBY_VISION_10B_HDR_REF }) add("Dolby Vision")
                }
            }.getOrDefault(emptyList()) else emptyList()

            val stab = buildList {
                val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                if (ois?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true) add("Optical (OIS)")
                val modes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                if (modes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true) add("Electronic (EIS)")
                if (Build.VERSION.SDK_INT >= 33 && modes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION) == true) add("Stabilised preview")
            }

            val zoom = if (Build.VERSION.SDK_INT >= 30) c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { r ->
                "%.1f× to %.0f×".format(java.util.Locale.US, r.lower, r.upper)
            } else c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)?.let { "1× to %.0f×".format(java.util.Locale.US, it) }

            val ultraHdr = Build.VERSION.SDK_INT >= 34 && runCatching { map!!.outputFormats.contains(ImageFormat.JPEG_R) }.getOrDefault(false)

            val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)  // dioptres; 0 = fixed focus
            val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
                else -> "Legacy"
            }
            return Camera(
                id = id,
                facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "Back"
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    else -> "External"
                },
                hardwareLevel = level,
                videoModes = video,
                slowMotion = slow,
                hdrVideo = hdr,
                stabilisation = stab,
                zoom = zoom,
                ultraHdrPhoto = ultraHdr,
                raw = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps,
                manualControls = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps,
                closestFocusCm = minFocus?.takeIf { it > 0f }?.let { Math.round(100f / it) },
                flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            )
        }
    }
}
