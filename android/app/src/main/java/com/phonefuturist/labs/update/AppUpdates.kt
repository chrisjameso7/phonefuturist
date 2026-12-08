package com.phonefuturist.labs.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google Play in-app updates (flexible): when Play has a newer version, the app offers it,
 * downloads it in the background and asks to restart. Works on closed test tracks too.
 * Sideloaded copies (not from Play) never see an update; that's expected.
 */
object AppUpdates {
    sealed interface State {
        data object None : State
        data object Available : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
    }

    private val _state = MutableStateFlow<State>(State.None)
    val state: StateFlow<State> = _state
    private var manager: AppUpdateManager? = null
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var dismissed = false

    private val listener = InstallStateUpdatedListener { s ->
        _state.value = when (s.installStatus()) {
            InstallStatus.DOWNLOADING -> State.Downloading(
                if (s.totalBytesToDownload() > 0) s.bytesDownloaded().toFloat() / s.totalBytesToDownload() else 0f)
            InstallStatus.DOWNLOADED -> State.Ready
            InstallStatus.CANCELED, InstallStatus.FAILED -> State.None
            else -> _state.value
        }
    }

    /** Call from the activity's onCreate with a StartIntentSenderForResult launcher. */
    fun attach(context: Context, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        this.launcher = launcher
        val m = manager ?: AppUpdateManagerFactory.create(context.applicationContext).also {
            manager = it
            it.registerListener(listener)
        }
        check(m)
    }

    /** Checks Play again, e.g. when the app comes back to the front. */
    fun check(m: AppUpdateManager? = manager) {
        m?.appUpdateInfo?.addOnSuccessListener { info ->
            _state.value = when {
                info.installStatus() == InstallStatus.DOWNLOADED -> State.Ready
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) && !dismissed -> State.Available
                else -> if (_state.value is State.Downloading) _state.value else State.None
            }
        }
    }

    fun startDownload() {
        val m = manager ?: return
        val l = launcher ?: return
        m.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE)
                m.startUpdateFlowForResult(info, l, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
        }
    }

    /** Installs the downloaded update; the app restarts on the new version. */
    fun restart() { manager?.completeUpdate() }

    fun dismiss() { dismissed = true; _state.value = State.None }

    fun versionName(context: Context): String = runCatching { packageInfo(context).versionName }.getOrNull() ?: "?"

    fun versionCode(context: Context): Long = runCatching {
        val p = packageInfo(context)
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
    }.getOrDefault(0L)

    private fun packageInfo(context: Context) =
        if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(context.packageName, 0)
}
