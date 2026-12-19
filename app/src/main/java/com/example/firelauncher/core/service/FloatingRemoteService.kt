package com.example.firelauncher.core.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Display
import com.example.firelauncher.MainActivity
import com.example.firelauncher.R
import com.example.firelauncher.core.data.LauncherPrefs
import com.example.firelauncher.feature.remote.FloatingRemoteActionHandler
import com.example.firelauncher.feature.remote.FloatingRemoteOverlay

/**
 * Foreground service hosting the system-wide [FloatingRemoteOverlay] so it remains active
 * across application switches (YouTube, Netflix, Prime Video, etc.) and survives Fire TV
 * background memory pressure.
 */
class FloatingRemoteService : Service() {

    private var overlay: FloatingRemoteOverlay? = null
    private var displayManager: DisplayManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                overlay?.onDisplayMetricsChanged()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()

        if (!shouldRun()) {
            stopSelf()
            return
        }

        overlay = FloatingRemoteOverlay(this, FloatingRemoteActionHandler()).also { it.show() }
        displayManager = getSystemService(DisplayManager::class.java)?.also { dm ->
            dm.registerDisplayListener(displayListener, mainHandler)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !shouldRun()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlay == null) {
            overlay = FloatingRemoteOverlay(this, FloatingRemoteActionHandler())
        }
        overlay?.show()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onDisplayMetricsChanged()
    }

    override fun onDestroy() {
        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null
        overlay?.hide()
        overlay = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun shouldRun(): Boolean =
        LauncherPrefs.isFloatingRemoteEnabled(this) && FloatingRemoteManager.canDrawOverlays(this)

    private fun startForegroundCompat() {
        ensureNotificationChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_remote_home)
            .setContentTitle(getString(R.string.remote_notification_title))
            .setContentText(getString(R.string.remote_notification_text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.remote_notification_channel),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_STOP = "com.example.firelauncher.action.STOP_FLOATING_REMOTE"
        private const val CHANNEL_ID = "floating_remote_channel"
        private const val NOTIFICATION_ID = 4102

        fun startIntent(context: Context): Intent =
            Intent(context, FloatingRemoteService::class.java)
    }
}
