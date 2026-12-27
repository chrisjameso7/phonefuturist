package com.phonefuturist.labs.bench

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phonefuturist.labs.device.DeviceReader
import com.phonefuturist.labs.fingerprint.LabStore
import com.phonefuturist.labs.fingerprint.addThermalSession
import com.phonefuturist.labs.shared.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** One 10-second window of the throttling test. */
data class ThrottleSample(
    val atSec: Int,
    val rate: Double,
    val clusterMhz: List<Int?>,
    val batteryC: Double?,
    val thermal: String?,
)

data class ThrottleSummary(val peak: Double, val lowest: Double, val last: Double, val throttleAtSec: Int?) {
    /** Lowest window as a share of the best: 100% means no throttling at all. */
    val stability: Double get() = if (peak > 0) lowest / peak else 0.0
    val finalShare: Double get() = if (peak > 0) last / peak else 0.0
}

fun summarize(samples: List<ThrottleSample>): ThrottleSummary? {
    if (samples.isEmpty()) return null
    val peak = samples.maxOf { it.rate }
    return ThrottleSummary(peak, samples.minOf { it.rate }, samples.last().rate, samples.firstOrNull { it.rate < 0.9 * peak }?.atSec)
}

/**
 * Sustained load on every core, in 10-second windows, recording work done, cluster clocks,
 * battery temperature and Android's thermal status. Shows how fast the phone stays, not just how fast it starts.
 */
class ThrottleRunner(private val context: Context) {
    private val reader = DeviceReader(context)

    private fun maxFreq(cpu: Int): Int? =
        runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt() / 1000 }.getOrNull()

    // No speed probe here: the throttling test only uses clusters to group clock readings.
    fun clusters(): List<List<Int>> = CpuTopology.clusters { _, _ -> null }.map { it.second }

    fun run(minutes: Int, onSample: (ThrottleSample) -> Unit, cancelled: () -> Boolean) {
        val groups = clusters()
        val all = groups.flatten().sorted().toIntArray()
        val windows = minutes * 6
        for (w in 0 until windows) {
            if (cancelled()) return
            val samples = mutableListOf<List<Int?>>()
            val on = AtomicBoolean(true)
            val sampler = thread(name = "pf-throttle-clocks") { while (on.get()) { samples += reader.currentMhz(); Thread.sleep(500) } }
            val rates = NativeEngine.throughput(all, 10_000.0)
            on.set(false); sampler.join()
            if (rates == null) throw InvalidRunException("A result failed its checksum during the throttling test")
            onSample(
                ThrottleSample(
                    atSec = (w + 1) * 10,
                    rate = rates.sum(),
                    clusterMhz = groups.map { cpus -> samples.flatMap { s -> cpus.mapNotNull { s.getOrNull(it) } }.takeIf { it.isNotEmpty() }?.average()?.toInt() },
                    batteryC = (reader.battery().temperatureC as? Reading.Available)?.value,
                    thermal = (reader.thermalStatus() as? Reading.Available)?.value,
                ),
            )
        }
    }

    /**
     * Rests for [restSec] (counting down through [onTick]), then runs every core for 10 seconds.
     * Returns the burst rate and the battery temperature before and after the rest, or null if cancelled.
     */
    fun recover(restSec: Int, onTick: (Int) -> Unit, cancelled: () -> Boolean): Triple<Double, Double?, Double?>? {
        val before = (reader.battery().temperatureC as? Reading.Available)?.value
        for (left in restSec downTo 1) {
            if (cancelled()) return null
            onTick(left)
            Thread.sleep(1000)
        }
        val after = (reader.battery().temperatureC as? Reading.Available)?.value
        val all = clusters().flatten().sorted().toIntArray()
        val rates = NativeEngine.throughput(all, 10_000.0) ?: throw InvalidRunException("A result failed its checksum during the throttling test")
        return Triple(rates.sum(), before, after)
    }
}

/** After the load stops: rest, then one 10-second burst to see how much speed comes back. */
data class ThrottleRecovery(val restSec: Int, val share: Double, val tempDropC: Double?)

sealed interface ThrottleState {
    data object Ready : ThrottleState
    data class Running(val minutes: Int, val samples: List<ThrottleSample>) : ThrottleState
    data class Recovering(val minutes: Int, val samples: List<ThrottleSample>, val secondsLeft: Int) : ThrottleState
    data class Done(val minutes: Int, val samples: List<ThrottleSample>, val recovery: ThrottleRecovery? = null) : ThrottleState
    data class Failed(val message: String) : ThrottleState
}

const val RECOVERY_REST_SEC = 120

class ThrottleViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = object {
        val flow = MutableStateFlow<ThrottleState>(ThrottleState.Ready)
        var value: ThrottleState
            get() = flow.value
            set(v) {
                flow.value = v
                // Keep the latest finished run for the Silicon Fingerprint.
                if (v is ThrottleState.Done) summarize(v.samples)?.let { sum: ThrottleSummary ->
                    val temps = v.samples.mapNotNull { it.batteryC }
                    val app = getApplication<Application>()
                    com.phonefuturist.labs.fingerprint.LabStore.saveThrottle(app, com.phonefuturist.labs.fingerprint.LabStore.Throttle(
                        v.minutes, sum.stability, if (temps.size >= 2) temps.last() - temps.first() else null, System.currentTimeMillis()))
                    // And the full session for Thermal Intelligence.
                    if (v.minutes > 3 || v.recovery != null) com.phonefuturist.labs.pro.Pro.markTried(com.phonefuturist.labs.pro.ProFeature.LongThrottle)
                    LabStore.addThermalSession(app, com.phonefuturist.labs.fingerprint.ThermalSession.of(v.minutes, v.samples, v.recovery))
                }
            }
    }
    val state: StateFlow<ThrottleState> = _state.flow.asStateFlow()
    private var job: Job? = null

    fun start(minutes: Int, measureRecovery: Boolean = true) {
        if (job?.isActive == true) return
        _state.value = ThrottleState.Running(minutes, emptyList())
        job = viewModelScope.launch {
            val collected = mutableListOf<ThrottleSample>()
            val flight = com.phonefuturist.labs.flight.FlightRecorder.start(getApplication<Application>(), "Throttling test")
            try {
                withContext(Dispatchers.Default) {
                    val scope = this
                    ThrottleRunner(getApplication()).run(minutes, onSample = {
                        collected += it
                        if (scope.isActive) _state.value = ThrottleState.Running(minutes, collected.toList())
                    }, cancelled = { !scope.isActive })
                }
                if (collected.isEmpty()) { _state.value = ThrottleState.Ready; return@launch }
                var recovery: ThrottleRecovery? = null
                if (measureRecovery && collected.size >= 3) {
                    val peak = collected.maxOf { it.rate }
                    val r = withContext(Dispatchers.Default) {
                        val scope = this
                        ThrottleRunner(getApplication()).recover(RECOVERY_REST_SEC,
                            onTick = { left -> if (scope.isActive) _state.value = ThrottleState.Recovering(minutes, collected.toList(), left) },
                            cancelled = { !scope.isActive })
                    }
                    if (r != null && peak > 0) recovery = ThrottleRecovery(RECOVERY_REST_SEC, r.first / peak, r.second?.let { b -> r.third?.let { a -> b - a } })
                }
                _state.value = ThrottleState.Done(minutes, collected.toList(), recovery)
            } catch (e: InvalidRunException) {
                _state.value = ThrottleState.Failed(e.message ?: "The run failed a check")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = ThrottleState.Failed("The test stopped: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                flight.stop()
            }
        }
    }

    /** Stops early and keeps what was measured so far. */
    fun stop() {
        val s = _state.value
        job?.cancel()
        _state.value = when {
            s is ThrottleState.Running && s.samples.size >= 3 -> ThrottleState.Done(s.minutes, s.samples)
            s is ThrottleState.Recovering -> ThrottleState.Done(s.minutes, s.samples)  // skip the recovery measurement
            else -> ThrottleState.Ready
        }
    }

    fun reset() { if (job?.isActive != true) _state.value = ThrottleState.Ready }
}
