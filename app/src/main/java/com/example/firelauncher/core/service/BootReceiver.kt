package com.example.firelauncher.core.service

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
 * Uses a short post-boot delay via [goAsync] so Amazon's own boot sequence settles first,
 * and single-top/reorder flags so duplicate instances are never created.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != ACTION_QUICKBOOT_POWERON) return

        val appCtx = context.applicationContext
        if (!LauncherPrefs.isLaunchOnBootEnabled(appCtx)) {
            Log.i(TAG, "Boot launch is disabled in FireLauncher settings; skipping.")
            return
        }

        if (HomeRedirectAccessibilityService.isLauncherVisible()) {
            Log.i(TAG, "FireLauncher is already visible; skipping duplicate boot launch.")
            return
        }

        Log.i(TAG, "Received $action; scheduling FireLauncher startup in ${BOOT_DELAY_MS}ms.")
        val pendingResult = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (!LauncherPrefs.isLaunchOnBootEnabled(appCtx)) {
                    Log.i(TAG, "Boot launch was disabled before timer fired; skipping.")
                    return@postDelayed
                }
                if (HomeRedirectAccessibilityService.isLauncherVisible()) {
                    Log.i(TAG, "FireLauncher already came to foreground; skipping boot launch.")
                    return@postDelayed
                }
                val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                }
                appCtx.startActivity(launchIntent)
                Log.i(TAG, "FireLauncher started successfully after boot.")
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start FireLauncher after boot", t)
            } finally {
                pendingResult.finish()
            }
        }, BOOT_DELAY_MS)
    }

    companion object {
        private const val TAG = "FireLauncherBoot"
        private const val BOOT_DELAY_MS = 2_000L
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
