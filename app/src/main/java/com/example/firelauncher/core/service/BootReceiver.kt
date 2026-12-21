package com.example.firelauncher.core.service

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.LauncherPrefs

/**
 * Restores [FloatingRemoteService] (if permitted) and optionally launches [MainActivity]
 * once after device boot on Android TV / Fire TV without spamming startActivity calls.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != ACTION_QUICKBOOT_POWERON) return

        val appCtx = context.applicationContext
        FloatingRemoteService.syncState(appCtx)

        if (!LauncherPrefs.isLaunchOnBootEnabled(appCtx)) return
        HomeRedirectAccessibilityService.bootLaunchTriggered = true

        val pendingResult = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (LauncherPrefs.isLaunchOnBootEnabled(appCtx) &&
                    !HomeRedirectAccessibilityService.isLauncherVisible()
                ) {
                    launchHome(appCtx)
                }
            } finally {
                pendingResult.finish()
            }
        }, BOOT_LAUNCH_DELAY_MS)
    }

    private fun launchHome(appCtx: Context) {
        val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        runCatching {
            appCtx.startActivity(launchIntent)
        }.onFailure {
            runCatching {
                val pendingIntent = PendingIntent.getActivity(
                    appCtx,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val mode = if (Build.VERSION.SDK_INT >= 36) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    } else {
                        @Suppress("DEPRECATION")
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(mode)
                        .toBundle()
                    pendingIntent.send(appCtx, 0, null, null, null, null, opts)
                } else {
                    pendingIntent.send()
                }
            }.onFailure { t ->
                Log.w(TAG, "Failed to launch FireLauncher on boot", t)
            }
        }
    }

    companion object {
        private const val TAG = "FireLauncherBoot"
        private const val BOOT_LAUNCH_DELAY_MS = 2_000L
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
