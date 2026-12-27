package com.phonefuturist.labs

import android.app.Application
import com.phonefuturist.labs.crash.CrashReports

class PfLabsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        com.phonefuturist.labs.settings.AppSettings.init(this)
        com.phonefuturist.labs.pro.Pro.init(this)
    }
}
