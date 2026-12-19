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
 * on Fire OS and brings [MainActivity] forward when Home Button Redirect is enabled.
 *
 * Does not disable, uninstall, or modify Amazon's system launcher.
 */
class HomeRedirectAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastRedirectElapsedMs: Long = 0L
    private var currentForegroundPkg: String? = null
    private var currentForegroundCls: String? = null
    private var retryCount: Int = 0

    private val delayedRedirectRunnable = object : Runnable {
        override fun run() {
            if (!LauncherPrefs.isHomeRedirectEnabled(this@HomeRedirectAccessibilityService)) return
            if (launcherVisible) return
            if (!isAmazonHomeWindow(currentForegroundPkg, currentForegroundCls)) return
            if (SystemClock.elapsedRealtime() < suppressUntilElapsedMs) return
            if (retryCount >= MAX_REDIRECT_RETRIES) return

            retryCount++
            Log.i(TAG, "Post-cooldown redirect #$retryCount to FireLauncher (from $currentForegroundCls).")
            bringFireLauncherToFront()

            if (!launcherVisible && isAmazonHomeWindow(currentForegroundPkg, currentForegroundCls) && retryCount < MAX_REDIRECT_RETRIES) {
                handler.postDelayed(this, RETRY_INTERVAL_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        serviceConnected = true
        runCatching {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.notificationTimeout = 50
            serviceInfo = info
        }
        Log.i(TAG, "HomeRedirectAccessibilityService connected.")
        FloatingRemoteManager.syncServiceState(this)
        notifyStateListeners()

        // Backup boot-launch trigger: if the device just booted and Launch after boot is ON,
        // bring FireLauncher up immediately without waiting for BOOT_COMPLETED timers.
        if (!bootLaunchTriggered &&
            SystemClock.elapsedRealtime() < BOOT_WINDOW_MS &&
            LauncherPrefs.isLaunchOnBootEnabled(this) &&
            !launcherVisible
        ) {
            bootLaunchTriggered = true
            Log.i(TAG, "Boot-window immediate backup launch of FireLauncher.")
            bringFireLauncherToFront()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) activeInstance = null
        serviceConnected = false
        handler.removeCallbacks(delayedRedirectRunnable)
        notifyStateListeners()
        Log.w(TAG, "HomeRedirectAccessibilityService unbound/disconnected.")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()

        // Ignore transient system overlays (volume HUD, IME, SystemUI) so they don't clear
        // the active Amazon Home state or cancel an in-flight redirect retry loop.
        if (pkg in TRANSIENT_OVERLAY_PACKAGES) return

        currentForegroundPkg = pkg
        currentForegroundCls = cls

        if (pkg == packageName) {
            launcherVisible = true
            inSettingsSession = false
            retryCount = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        // Another package is now the foreground window, so FireLauncher is no longer on top.
        launcherVisible = false

        // Never redirect away while a Settings package/class is the active foreground window.
        if (pkg in SETTINGS_PACKAGES || isSettingsClass(cls)) {
            retryCount = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        if (!LauncherPrefs.isHomeRedirectEnabled(this)) return
        if (!isAmazonHomeWindow(pkg, cls)) {
            retryCount = 0
            handler.removeCallbacks(delayedRedirectRunnable)
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now < suppressUntilElapsedMs) return
        if (now - lastRedirectElapsedMs < REDIRECT_DEBOUNCE_MS) return

        lastRedirectElapsedMs = now
        retryCount = 0
        Log.i(TAG, "Detected Amazon Home ($pkg/$cls) in foreground; redirecting to FireLauncher.")
        bringFireLauncherToFront()

        handler.removeCallbacks(delayedRedirectRunnable)
        handler.postDelayed(delayedRedirectRunnable, RETRY_INTERVAL_MS)
    }

    override fun onInterrupt() {
        Log.w(TAG, "HomeRedirectAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        serviceConnected = false
        handler.removeCallbacks(delayedRedirectRunnable)
        notifyStateListeners()
        super.onDestroy()
    }

    private fun isSettingsClass(cls: String): Boolean =
        cls.contains("Settings", ignoreCase = true) ||
            cls.contains("Accessibility", ignoreCase = true) ||
            cls.contains("Preference", ignoreCase = true) ||
            cls.contains("Wizard", ignoreCase = true) ||
            cls.contains("Setup", ignoreCase = true) ||
            cls.contains("Account", ignoreCase = true)

    private fun isAmazonHomeWindow(pkg: String?, cls: String?): Boolean {
        if (pkg != AMAZON_LAUNCHER_PKG) return false
        val className = cls.orEmpty()
        if (isSettingsClass(className)) return false
        return true
    }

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
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                pendingIntent.send()
            }.onFailure { t ->
                Log.e(TAG, "Failed to bring FireLauncher to front", t)
            }
        }
    }

    companion object {
        private const val TAG = "HomeRedirectA11y"
        private const val AMAZON_LAUNCHER_PKG = "com.amazon.tv.launcher"
        private const val REDIRECT_DEBOUNCE_MS = 80L
        private const val RETRY_INTERVAL_MS = 100L
        private const val MAX_REDIRECT_RETRIES = 60
        private const val BOOT_WINDOW_MS = 120_000L
        private const val SETTINGS_TRANSITION_GRACE_MS = 2_000L

        private val TRANSIENT_OVERLAY_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.amazon.tv.ime",
            "com.google.android.inputmethod.latin",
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
        private var inSettingsSession: Boolean = false

        @Volatile
        private var bootLaunchTriggered: Boolean = false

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

        fun performRecents(): Boolean = performGlobal(GLOBAL_ACTION_RECENTS)

        fun performCenterTap(screenWidth: Int, screenHeight: Int): Boolean {
            val service = activeInstance ?: return false
            if (screenWidth <= 0 || screenHeight <= 0) return false
            val tapPath = Path().apply {
                moveTo(screenWidth / 2f, screenHeight / 2f)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(tapPath, 0L, 60L))
                .build()
            return runCatching {
                service.dispatchGesture(gesture, null, null)
            }.onFailure {
                Log.w(TAG, "dispatchGesture failed", it)
            }.getOrDefault(false)
        }

        private fun performGlobal(action: Int): Boolean {
            val service = activeInstance ?: return false
            return runCatching { service.performGlobalAction(action) }
                .onFailure { Log.w(TAG, "performGlobalAction($action) failed", it) }
                .getOrDefault(false)
        }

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
