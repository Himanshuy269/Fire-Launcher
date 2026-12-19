package com.example.firelauncher.core.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.LauncherPrefs

/**
 * Launches FireLauncher after device boot on Fire OS 7 (Android 9 / API 28) when enabled.
 * Fires an initial launch shortly after boot and a follow-up check so Amazon's own boot-time
 * launcher initialization does not cover FireLauncher.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != ACTION_QUICKBOOT_POWERON) return

        val appCtx = context.applicationContext
        FloatingRemoteManager.syncServiceState(appCtx)

        if (!LauncherPrefs.isLaunchOnBootEnabled(appCtx)) {
            Log.i(TAG, "Boot launch is disabled in FireLauncher settings; skipping.")
            return
        }

        Log.i(TAG, "Received $action; launching FireLauncher immediately.")
        tryLaunch(appCtx, "immediate")

        val pendingResult = goAsync()
        val handler = Handler(Looper.getMainLooper())

        handler.postDelayed({
            tryLaunch(appCtx, "follow-up-1")
        }, FOLLOW_UP_1_DELAY_MS)

        handler.postDelayed({
            try {
                tryLaunch(appCtx, "follow-up-2")
            } finally {
                pendingResult.finish()
            }
        }, FOLLOW_UP_2_DELAY_MS)
    }

    private fun tryLaunch(appCtx: Context, stage: String) {
        if (!LauncherPrefs.isLaunchOnBootEnabled(appCtx)) return
        if (HomeRedirectAccessibilityService.isLauncherVisible()) {
            Log.i(TAG, "FireLauncher already visible at $stage check; skipping.")
            return
        }
        val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        runCatching {
            appCtx.startActivity(launchIntent)
            Log.i(TAG, "FireLauncher started at $stage boot check via startActivity.")
        }.onFailure {
            runCatching {
                val pi = PendingIntent.getActivity(
                    appCtx,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                pi.send()
                Log.i(TAG, "FireLauncher started at $stage boot check via PendingIntent.")
            }.onFailure { t ->
                Log.e(TAG, "Failed to start FireLauncher at $stage boot check", t)
            }
        }
    }

    companion object {
        private const val TAG = "FireLauncherBoot"
        private const val FOLLOW_UP_1_DELAY_MS = 2_500L
        private const val FOLLOW_UP_2_DELAY_MS = 5_000L
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
