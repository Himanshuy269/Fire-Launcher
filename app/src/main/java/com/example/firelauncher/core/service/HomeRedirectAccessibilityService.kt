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
 * Listens for Amazon's stock Home screen ([AMAZON_LAUNCHER_PKG] + HomeActivity) entering the foreground
 * on Fire OS 7 and brings [MainActivity] forward when Home Button Redirect is enabled.
 *
 * Note: On Fire OS 7, Fire TV Settings (`com.amazon.tv.launcher/.ui.SettingsActivity`) shares the
 * `com.amazon.tv.launcher` package name with Amazon Home (`HomeActivity_vNext`), so we inspect
 * [AccessibilityEvent.getClassName] and only redirect when the actual Home activity is active.
 *
 * Does not disable, uninstall, or modify Amazon's system launcher.
 */
class HomeRedirectAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastRedirectElapsedMs: Long = 0L
    private var currentForegroundPkg: String? = null
    private var currentForegroundCls: String? = null

    private val delayedRedirectRunnable = Runnable {
        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return@Runnable
        if (launcherVisible) return@Runnable
        if (!isAmazonHomeWindow(currentForegroundPkg, currentForegroundCls)) return@Runnable
        if (SystemClock.elapsedRealtime() < suppressUntilElapsedMs) return@Runnable
        Log.i(TAG, "Post-cooldown redirect to FireLauncher (from $currentForegroundCls).")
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
        val cls = event.className?.toString().orEmpty()
        currentForegroundPkg = pkg
        currentForegroundCls = cls

        if (pkg == packageName) {
            launcherVisible = true
            inSettingsSession = false
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        // Another package is now the foreground window, so FireLauncher is no longer on top.
        launcherVisible = false

        // Never redirect away while a Settings package/class is the active foreground window.
        if (pkg in SETTINGS_PACKAGES || isSettingsClass(cls)) {
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return
        if (!isAmazonHomeWindow(pkg, cls)) {
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now < suppressUntilElapsedMs) return
        if (now - lastRedirectElapsedMs < REDIRECT_DEBOUNCE_MS) return

        lastRedirectElapsedMs = now
        Log.i(TAG, "Detected Amazon Home ($pkg/$cls) in foreground; redirecting to FireLauncher.")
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

    private fun isSettingsClass(cls: String): Boolean =
        cls.contains("Settings", ignoreCase = true) ||
            cls.contains("Accessibility", ignoreCase = true)

    private fun isAmazonHomeWindow(pkg: String?, cls: String?): Boolean {
        if (pkg != AMAZON_LAUNCHER_PKG) return false
        val className = cls.orEmpty()
        if (isSettingsClass(className)) return false
        // Redirect only for the actual Amazon Home activity (not Settings or sub-dialogs in the same package).
        return className.contains("HomeActivity", ignoreCase = true)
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

        @Volatile
        private var inSettingsSession: Boolean = false

        fun setLauncherVisible(visible: Boolean) {
            launcherVisible = visible
            if (visible) inSettingsSession = false
        }

        fun isLauncherVisible(): Boolean = launcherVisible

        /** Temporarily suppresses home redirect during the transition to Settings/App Info. */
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
