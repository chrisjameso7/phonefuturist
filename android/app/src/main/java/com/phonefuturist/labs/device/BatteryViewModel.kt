package com.phonefuturist.labs.device

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Live battery readings plus an optional recording session (charging curve or drain). */
class BatteryViewModel(app: Application) : AndroidViewModel(app) {
    private val _now = MutableStateFlow(BatteryMonitor.read(app))
    val now: StateFlow<BatterySnapshot> = _now.asStateFlow()
    private val _session = MutableStateFlow<List<BatterySnapshot>?>(null)
    /** Null when not recording. */
    val session: StateFlow<List<BatterySnapshot>?> = _session.asStateFlow()
    private var live: Job? = null
    private var recorder: Job? = null

    fun watch() {
        if (live?.isActive == true) return
        live = viewModelScope.launch { while (isActive) { _now.value = BatteryMonitor.read(getApplication()); delay(1000) } }
    }

    fun unwatch() { live?.cancel() }

    fun record() {
        if (recorder?.isActive == true) return
        _session.value = emptyList()
        recorder = viewModelScope.launch {
            while (isActive) {
                _session.value = (_session.value ?: emptyList()) + BatteryMonitor.read(getApplication())
                delay(5000)
            }
        }
    }

    fun stopRecording() { recorder?.cancel() }
    fun clear() { recorder?.cancel(); _session.value = null }
    val recording: Boolean get() = recorder?.isActive == true
}

/** Percent per hour between the first and last reading of a session; positive while charging. */
fun ratePerHour(s: List<BatterySnapshot>): Double? {
    val a = s.firstOrNull { it.level != null } ?: return null
    val b = s.lastOrNull { it.level != null } ?: return null
    val hours = (b.timeMs - a.timeMs) / 3_600_000.0
    if (hours < 5.0 / 60 || a.level == b.level && hours < 0.25) return null
    return (b.level!! - a.level!!) / hours
}
