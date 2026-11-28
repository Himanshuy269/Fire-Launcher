package com.example.firelauncher.core.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.LauncherPrefs

/**
 * Optionally launches FireLauncher after device boot when enabled.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!LauncherPrefs.isLaunchOnBootEnabled(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(launchIntent) }
    }
}
