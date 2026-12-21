package com.phonefuturist.labs.run

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.phonefuturist.labs.MainActivity
import com.phonefuturist.labs.R
import com.phonefuturist.labs.i18n.I18n
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * A test that keeps running when you leave the app. While it runs, a foreground service holds the
 * process and shows live progress: an Android 16 Live Update (status bar chip, and Samsung's Now Bar
 * on One UI 8), or an ordinary progress notification on older phones. The app shows the same thing
 * as a small island at the top of the screen.
 */
object LiveRun {
    data class Live(val test: String, val stage: String, val progress: Float, val screen: String)

    private val _live = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = _live.asStateFlow()

    private var appContext: Context? = null

    fun update(context: Context, test: String, stage: String, progress: Float, screen: String) {
        val starting = _live.value == null
        _live.value = Live(test, stage, progress.coerceIn(0f, 1f), screen)
        if (starting) {
            appContext = context.applicationContext
            runCatching { ContextCompat.startForegroundService(context, Intent(context, LiveRunService::class.java)) }
        }
    }

    /** Ends the live progress. [summary] (e.g. "725 single-core · 1,774 multi-core") is posted as a finished notification. */
    fun end(summary: String? = null) {
        val was = _live.value ?: return
        _live.value = null
        val ctx = appContext ?: return
        if (summary != null) notifyDone(ctx, was.test, summary, was.screen)
    }

    internal const val CHANNEL = "runs"
    internal const val CHANNEL_DONE = "runs_done"

    internal fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Tests in progress"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, I18n.t("Finished tests"), NotificationManager.IMPORTANCE_DEFAULT))
    }

    internal fun openApp(context: Context, screen: String): PendingIntent = PendingIntent.getActivity(
        context, screen.hashCode(),
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("pf.live", screen),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun canNotify(context: Context) =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notifyDone(context: Context, test: String, summary: String, screen: String) {
        if (!canNotify(context)) return
        channels(context)
        val n = Notification.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(I18n.t("$test finished"))
            .setContentText(summary)
            .setContentIntent(openApp(context, screen))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(2, n)
    }
}

class LiveRunService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        LiveRun.channels(this)
        val first = LiveRun.live.value
        if (first == null) { stopSelf(); return START_NOT_STICKY }
        val n = build(first)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        scope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            LiveRun.live.sample(700).collect { live ->
                if (live == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
                } else getSystemService(NotificationManager::class.java).notify(1, build(live))
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun build(l: LiveRun.Live): Notification {
        val pct = Math.round(l.progress * 100)
        val b = Notification.Builder(this, LiveRun.CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(I18n.t(l.test))
            .setContentText(I18n.t(l.stage))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(LiveRun.openApp(this, l.screen))
        if (Build.VERSION.SDK_INT >= 36) {
            // Live Update: shows as a chip in the status bar and, on One UI 8, in the Now Bar.
            b.setStyle(Notification.ProgressStyle().setProgress(pct).setStyledByProgress(true))
            b.setShortCriticalText("$pct%")
            b.setFlag(Notification.FLAG_PROMOTED_ONGOING, true)
        } else {
            b.setProgress(100, pct, false)
        }
        return b.build()
    }
}
