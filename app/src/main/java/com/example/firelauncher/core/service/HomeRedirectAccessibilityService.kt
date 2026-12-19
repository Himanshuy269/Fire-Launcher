package com.example.firelauncher.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.example.firelauncher.MainActivity
import com.example.firelauncher.core.data.LauncherPrefs
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Listens for Amazon's stock Home screen ([AMAZON_LAUNCHER_PKG]) entering the foreground
 * on Fire OS and brings [MainActivity] forward with sparse, bounded retries when Home Button
 * Redirect is enabled. Also provides global Back/Home actions and center-tap gestures for the
 * Floating Edge Remote.
 */
class HomeRedirectAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastRedirectElapsedMs: Long = 0L
    private var currentForegroundPkg: String? = null
    private var currentForegroundCls: String? = null
    private var retryIndex: Int = 0

    private val delayedRedirectRunnable = Runnable {
        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return@Runnable
        if (launcherVisible || !isInteractive()) return@Runnable
        if (!isAmazonHomeWindow(currentForegroundPkg, currentForegroundCls)) return@Runnable
        if (SystemClock.elapsedRealtime() < suppressUntilElapsedMs) return@Runnable

        bringFireLauncherToFront()
        scheduleNextRetry()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        serviceConnected = true
        runCatching {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.notificationTimeout = 100
            serviceInfo = info
        }
        FloatingRemoteService.syncState(this)
        notifyStateListeners()

        // Single delayed boot fallback if BOOT_COMPLETED did not already launch FireLauncher.
        if (!bootLaunchTriggered &&
            SystemClock.elapsedRealtime() < BOOT_WINDOW_MS &&
            LauncherPrefs.isLaunchOnBootEnabled(this)
        ) {
            bootLaunchTriggered = true
            handler.postDelayed({
                if (!launcherVisible && isInteractive() && LauncherPrefs.isLaunchOnBootEnabled(this)) {
                    bringFireLauncherToFront()
                }
            }, BOOT_FALLBACK_DELAY_MS)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) activeInstance = null
        serviceConnected = false
        handler.removeCallbacks(delayedRedirectRunnable)
        notifyStateListeners()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()

        if (pkg in TRANSIENT_OVERLAY_PACKAGES) return

        currentForegroundPkg = pkg
        currentForegroundCls = cls

        if (pkg == packageName) {
            launcherVisible = true
            retryIndex = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        launcherVisible = false

        if (pkg in SETTINGS_PACKAGES || isSettingsClass(cls) || !isInteractive()) {
            retryIndex = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        if (!LauncherPrefs.isHomeRedirectEnabled(this) || !isAmazonHomeWindow(pkg, cls)) {
            retryIndex = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now < suppressUntilElapsedMs || now - lastRedirectElapsedMs < REDIRECT_DEBOUNCE_MS) return

        lastRedirectElapsedMs = now
        retryIndex = 0
        handler.removeCallbacks(delayedRedirectRunnable)
        bringFireLauncherToFront()
        scheduleNextRetry()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        serviceConnected = false
        handler.removeCallbacksAndMessages(null)
        notifyStateListeners()
        super.onDestroy()
    }

    private fun scheduleNextRetry() {
        if (retryIndex >= RETRY_DELAYS_MS.size) return
        val delay = RETRY_DELAYS_MS[retryIndex++]
        handler.postDelayed(delayedRedirectRunnable, delay)
    }

    private fun isInteractive(): Boolean =
        runCatching { getSystemService(PowerManager::class.java)?.isInteractive != false }.getOrDefault(true)

    private fun isSettingsClass(cls: String): Boolean =
        cls.contains("Settings", ignoreCase = true) ||
            cls.contains("Accessibility", ignoreCase = true) ||
            cls.contains("Preference", ignoreCase = true) ||
            cls.contains("Wizard", ignoreCase = true) ||
            cls.contains("Setup", ignoreCase = true) ||
            cls.contains("Account", ignoreCase = true)

    private fun isAmazonHomeWindow(pkg: String?, cls: String?): Boolean =
        pkg == AMAZON_LAUNCHER_PKG && !isSettingsClass(cls.orEmpty())

    private fun bringFireLauncherToFront() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        runCatching {
            startActivity(intent)
        }.onFailure {
            runCatching {
                PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ).send()
            }.onFailure { t ->
                Log.w(TAG, "Failed to bring FireLauncher to front", t)
            }
        }
    }

    companion object {
        private const val TAG = "HomeRedirectA11y"
        private const val AMAZON_LAUNCHER_PKG = "com.amazon.tv.launcher"
        private const val REDIRECT_DEBOUNCE_MS = 400L
        private const val BOOT_WINDOW_MS = 90_000L
        private const val BOOT_FALLBACK_DELAY_MS = 1_500L
        private const val SETTINGS_TRANSITION_GRACE_MS = 2_000L
        private val RETRY_DELAYS_MS = longArrayOf(500L, 1_400L)

        private val TRANSIENT_OVERLAY_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.amazon.tv.ime",
            "com.google.android.inputmethod.latin",
            "com.amazon.ftv.screensaver",
        )

        private val SETTINGS_PACKAGES = setOf(
            "com.amazon.tv.settings.v2",
            "com.amazon.tv.settings",
            "com.amazon.device.settings",
            "com.android.settings",
        )

        @Volatile
        private var activeInstance: HomeRedirectAccessibilityService? = null

        @Volatile
        private var suppressUntilElapsedMs: Long = 0L

        @Volatile
        private var launcherVisible: Boolean = false

        @Volatile
        private var serviceConnected: Boolean = false

        @Volatile
        internal var bootLaunchTriggered: Boolean = false

        private val mainHandler = Handler(Looper.getMainLooper())
        private val stateListeners = CopyOnWriteArraySet<() -> Unit>()

        fun addStateListener(listener: () -> Unit) {
            stateListeners.add(listener)
        }

        fun removeStateListener(listener: () -> Unit) {
            stateListeners.remove(listener)
        }

        private fun notifyStateListeners() {
            val notify = Runnable {
                stateListeners.forEach { listener -> runCatching { listener() } }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) notify.run() else mainHandler.post(notify)
        }

        fun isServiceConnected(): Boolean = activeInstance != null && serviceConnected

        fun performBack(): Boolean = performGlobal(GLOBAL_ACTION_BACK)

        fun performHome(): Boolean = performGlobal(GLOBAL_ACTION_HOME)

        fun performCenterTap(screenWidth: Int, screenHeight: Int): Boolean {
            val service = activeInstance ?: return false
            if (screenWidth <= 0 || screenHeight <= 0) return false
            val tapPath = Path().apply { moveTo(screenWidth / 2f, screenHeight / 2f) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(tapPath, 0L, 60L))
                .build()
            return runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }

        private fun performGlobal(action: Int): Boolean {
            val service = activeInstance ?: return false
            return runCatching { service.performGlobalAction(action) }.getOrDefault(false)
        }

        fun setLauncherVisible(visible: Boolean) {
            launcherVisible = visible
        }

        fun isLauncherVisible(): Boolean = launcherVisible

        /** Temporarily suppresses home redirect during the transition to Settings/App Info. */
        fun suppressForSettings(durationMs: Long = SETTINGS_TRANSITION_GRACE_MS) {
            suppressUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        /** Verifies live AccessibilityService state on the device. */
        fun isServiceEnabled(context: Context): Boolean {
            if (serviceConnected) return true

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
