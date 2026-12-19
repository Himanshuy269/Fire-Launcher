package com.example.firelauncher.core.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.LauncherPrefs

/**
 * Coordinates [android.Manifest.permission.SYSTEM_ALERT_WINDOW] checks, Settings navigation,
 * and [FloatingRemoteService] lifecycle across Activity, Boot, and Accessibility callbacks.
 */
object FloatingRemoteManager {
    private const val TAG = "FloatingRemoteManager"

    enum class OverlaySettingsResult {
        OPENED_OVERLAY_SETTINGS,
        OPENED_FALLBACK_SETTINGS,
        FAILED,
    }

    fun canDrawOverlays(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context.applicationContext) }.getOrDefault(false)

    /** Starts [FloatingRemoteService] only when enabled and overlay permission is granted; stops it otherwise. */
    fun syncServiceState(context: Context) {
        val appCtx = context.applicationContext
        val shouldRun = LauncherPrefs.isFloatingRemoteEnabled(appCtx) && canDrawOverlays(appCtx)
        if (!shouldRun) {
            stopService(appCtx)
            return
        }

        val intent = FloatingRemoteService.startIntent(appCtx)
        runCatching {
            appCtx.startForegroundService(intent)
        }.onFailure { t ->
            Log.w(TAG, "Failed to start FloatingRemoteService", t)
        }
    }

    fun stopService(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            appCtx.stopService(FloatingRemoteService.startIntent(appCtx))
        }.onFailure { t ->
            Log.w(TAG, "Failed to stop FloatingRemoteService", t)
        }
    }

    /**
     * Guides the user to the system overlay permission screen while suppressing Home Redirect
     * and gracefully falling back if Fire OS omits or restricts `ACTION_MANAGE_OVERLAY_PERMISSION`.
     */
    fun openOverlayPermissionSettings(context: Context): OverlaySettingsResult {
        HomeRedirectAccessibilityService.suppressForSettings()

        val primaryIntents = listOf(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri(),
            ),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )
        for (intent in primaryIntents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return OverlaySettingsResult.OPENED_OVERLAY_SETTINGS
        }

        val fallbackIntents = listOf(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
        for (intent in fallbackIntents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return OverlaySettingsResult.OPENED_FALLBACK_SETTINGS
        }

        return if (AppRepository.openSystemSettings(context)) {
            OverlaySettingsResult.OPENED_FALLBACK_SETTINGS
        } else {
            OverlaySettingsResult.FAILED
        }
    }
}
