package com.phonefuturist.labs

import android.app.Application
import com.phonefuturist.labs.crash.CrashReports

class PfLabsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        com.phonefuturist.labs.settings.AppSettings.init(this)
        com.phonefuturist.labs.pro.Pro.init(this)
        val at = 1798373313000L
        com.phonefuturist.labs.fingerprint.LabStore.saveCamera(this, com.phonefuturist.labs.fingerprint.LabStore.Camera(com.phonefuturist.labs.shared.CameraScoring.Measured(651, 921, 408, 400, 657, 1920, 1080, 30, 2293, 10035), 7.0, "H.264", at))
        val r = com.phonefuturist.labs.bench.BenchResult(at, "pf-bench-native-4", "Samsung Galaxy A06", 694, 460, 1659, 360, 843, 111, 1.0, emptyList(), emptyList(), 8, null, null, null, null, 0.0, 0.0, null, null, null, false, null, 42.0, null, null, null, false, 60.0, singleSpread = 0.16)
        Thread { kotlinx.coroutines.runBlocking { runCatching { com.phonefuturist.labs.bench.BenchDb.get(this@PfLabsApp).runs().insert(com.phonefuturist.labs.bench.BenchRun.of(r)) } } }.start()
    }
}
