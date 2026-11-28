package com.example.firelauncher.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.LauncherPrefs

/**
 * Listens for Amazon's stock launcher ([AMAZON_LAUNCHER_PKG]) entering the foreground
 * on Fire OS 7 and brings [MainActivity] forward when Home Button Redirect is enabled.
 *
 * Android 9 enforces a 5-second app-switch cooldown after [android.view.KeyEvent.KEYCODE_HOME]
 * ("Activity start request from <uid> stopped"), so this service attempts an immediate redirect
 * (for boot/back transitions) and schedules a follow-up check after the 5s cooldown expires.
 *
 * Does not disable, uninstall, or modify Amazon's system launcher.
 */
class HomeRedirectAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastRedirectElapsedMs: Long = 0L
    private var currentForegroundPkg: String? = null

    private val delayedRedirectRunnable = Runnable {
        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return@Runnable
        if (launcherVisible) return@Runnable
        if (currentForegroundPkg != AMAZON_LAUNCHER_PKG) return@Runnable
        if (SystemClock.elapsedRealtime() < suppressUntilElapsedMs) return@Runnable
        Log.i(TAG, "Post-cooldown redirect to FireLauncher.")
        bringFireLauncherToFront()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceConnected = true
        Log.i(TAG, "HomeRedirectAccessibilityService connected.")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        serviceConnected = false
        handler.removeCallbacks(delayedRedirectRunnable)
        Log.w(TAG, "HomeRedirectAccessibilityService unbound/disconnected.")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        currentForegroundPkg = pkg

        if (pkg == packageName) {
            launcherVisible = true
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        // Another package is now the foreground window, so FireLauncher is no longer on top.
        launcherVisible = false

        // Never redirect away from Fire TV Settings or App Info.
        if (pkg in SETTINGS_PACKAGES) {
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return
        if (pkg != AMAZON_LAUNCHER_PKG) {
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now < suppressUntilElapsedMs) return
        if (now - lastRedirectElapsedMs < REDIRECT_DEBOUNCE_MS) return

        lastRedirectElapsedMs = now
        Log.i(TAG, "Detected $AMAZON_LAUNCHER_PKG in foreground; redirecting to FireLauncher.")
        bringFireLauncherToFront()

        // Android 9 blocks background startActivity for 5s after KEYCODE_HOME; retry right after cooldown.
        handler.removeCallbacks(delayedRedirectRunnable)
        handler.postDelayed(delayedRedirectRunnable, HOME_COOLDOWN_RETRY_MS)
    }

    override fun onInterrupt() {
        Log.w(TAG, "HomeRedirectAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        serviceConnected = false
        handler.removeCallbacks(delayedRedirectRunnable)
        super.onDestroy()
    }

    private fun bringFireLauncherToFront() {
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
            startActivity(intent)
        }.onFailure { t ->
            Log.e(TAG, "Failed to bring FireLauncher to front", t)
        }
    }

    companion object {
        private const val TAG = "HomeRedirectA11y"
        private const val AMAZON_LAUNCHER_PKG = "com.amazon.tv.launcher"
        private const val REDIRECT_DEBOUNCE_MS = 600L
        private const val HOME_COOLDOWN_RETRY_MS = 5_200L
        private const val SETTINGS_TRANSITION_GRACE_MS = 1_800L

        private val SETTINGS_PACKAGES = setOf(
            "com.amazon.tv.settings.v2",
            "com.amazon.tv.settings",
            "com.amazon.device.settings",
            "com.android.settings",
        )

        @Volatile
        private var suppressUntilElapsedMs: Long = 0L

        @Volatile
        private var launcherVisible: Boolean = false

        @Volatile
        private var serviceConnected: Boolean = false

        fun setLauncherVisible(visible: Boolean) {
            launcherVisible = visible
        }

        fun isLauncherVisible(): Boolean = launcherVisible

        /** Briefly suppresses home redirect while transitioning into Fire TV Settings/App Info. */
        fun suppressForSettings(durationMs: Long = SETTINGS_TRANSITION_GRACE_MS) {
            suppressUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        /** Verifies live AccessibilityService state on the device (never cached across APK updates). */
        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(context, HomeRedirectAccessibilityService::class.java)
            val byManager = runCatching {
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    ?.any { it.resolveInfo?.serviceInfo?.let { s -> ComponentName(s.packageName, s.name) } == expected }
                    ?: false
            }.getOrDefault(false)
            if (byManager) return true

            return runCatching {
                val enabled = Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0,
                )
                if (enabled != 1) return@runCatching false
                val services = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                ) ?: return@runCatching false
                services.split(':').any {
                    it.equals(expected.flattenToString(), ignoreCase = true) ||
                        it.equals(expected.flattenToShortString(), ignoreCase = true)
                }
            }.getOrDefault(false)
        }
    }
}
