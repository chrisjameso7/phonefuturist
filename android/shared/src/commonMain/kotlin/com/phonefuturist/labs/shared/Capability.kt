package com.phonefuturist.labs.shared

/**
 * The measurement capability registry. Every reading the app shows carries one of these states,
 * so a value a phone hides is labelled as hidden instead of being guessed or left blank.
 */
sealed interface Reading<out T> {
    data class Available<T>(val value: T, val source: Source = Source.Measured) : Reading<T>
    data class Unavailable(val reason: Reason) : Reading<Nothing>
    data class NeedsPermission(val permission: String) : Reading<Nothing>
}

enum class Source { Measured, Reported, Estimated }

enum class Reason(val label: String) {
    HiddenByPhone("This phone does not expose it"),
    NotSupported("Not supported on this phone"),
    NewerAndroidNeeded("Needs a newer Android version"),
    NotMeasuredYet("Not measured yet"),
}

/** A named capability the app can check before offering a feature. */
enum class Capability(val label: String) {
    CpuClocks("CPU clock speeds"),
    CpuTemperatures("Per-core temperatures"),
    BatteryCurrent("Battery current"),
    BatteryTemperature("Battery temperature"),
    ThermalStatus("Android thermal status"),
    Vulkan("Vulkan GPU tests"),
    CameraRaw("RAW capture"),
    CameraManualControls("Manual camera controls"),
    RefreshRateControl("Refresh-rate checks"),
}

class CapabilityRegistry(private val states: Map<Capability, Reading<Unit>>) {
    fun state(c: Capability): Reading<Unit> = states[c] ?: Reading.Unavailable(Reason.NotMeasuredYet)
    fun has(c: Capability): Boolean = state(c) is Reading.Available
    val all: Map<Capability, Reading<Unit>> get() = Capability.entries.associateWith(::state)
}
