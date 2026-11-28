package com.example.firelauncher.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens for Amazon's stock launcher ([AMAZON_LAUNCHER_PKG]) entering the foreground
 * on Fire OS 7 and brings [MainActivity] forward when Home Button Redirect is enabled.
 *
 * Does not disable, uninstall, or modify Amazon's system launcher.
 */
class HomeRedirectAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var redirectEnabled: Boolean = false
    private var lastRedirectElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        val repo = PreferencesRepository(applicationContext)
        scope.launch {
            repo.preferences.collect { prefs ->
                redirectEnabled = prefs.homeRedirectEnabled
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!redirectEnabled || event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        val now = SystemClock.elapsedRealtime()

        // Avoid redirecting while the user is interacting with Fire TV Settings or App Info.
        if (pkg in SETTINGS_PACKAGES) {
            suppressUntilElapsedMs = now + SETTINGS_GRACE_MS
            return
        }

        if (pkg != AMAZON_LAUNCHER_PKG) return
        if (now < suppressUntilElapsedMs) return
        if (now - lastRedirectElapsedMs < REDIRECT_DEBOUNCE_MS) return

        lastRedirectElapsedMs = now
        bringFireLauncherToFront()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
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
        }
    }

    companion object {
        private const val AMAZON_LAUNCHER_PKG = "com.amazon.tv.launcher"
        private const val REDIRECT_DEBOUNCE_MS = 600L
        private const val SETTINGS_GRACE_MS = 6_000L

        private val SETTINGS_PACKAGES = setOf(
            "com.amazon.tv.settings.v2",
            "com.amazon.tv.settings",
            "com.amazon.device.settings",
            "com.android.settings",
        )

        @Volatile
        private var suppressUntilElapsedMs: Long = 0L

        /** Temporarily suppresses home redirect when the user intentionally opens Settings/App Info. */
        fun suppressForSettings(durationMs: Long = 8_000L) {
            suppressUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        /** Safely checks whether this AccessibilityService is currently active on the device. */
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
