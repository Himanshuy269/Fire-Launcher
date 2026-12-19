package com.example.firelauncher.core.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.firelauncher.core.data.NotificationRepository
import com.example.firelauncher.core.model.NotificationItem

/**
 * Listens for active device notifications and publishes filtered, user-facing alerts
 * to [NotificationRepository] for the launcher badge and Notifications panel.
 */
class LauncherNotificationListenerService : NotificationListenerService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = Runnable { publishActiveNotifications() }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        listenerConnected = true
        Log.i(TAG, "NotificationListener connected.")
        scheduleRefresh()
    }

    override fun onListenerDisconnected() {
        if (activeInstance === this) activeInstance = null
        listenerConnected = false
        mainHandler.removeCallbacks(refreshRunnable)
        NotificationRepository.updateNotifications(emptyList())
        Log.w(TAG, "NotificationListener disconnected.")
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        listenerConnected = false
        mainHandler.removeCallbacks(refreshRunnable)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        scheduleRefresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        scheduleRefresh()
    }

    private fun scheduleRefresh() {
        mainHandler.removeCallbacks(refreshRunnable)
        mainHandler.post(refreshRunnable)
    }

    private fun publishActiveNotifications() {
        val raw = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val labelCache = HashMap<String, String>()

        val filtered = raw.mapNotNull { sbn ->
            val notification = sbn.notification ?: return@mapNotNull null
            if (!shouldDisplay(sbn, notification)) return@mapNotNull null

            val extras = notification.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)
                ?.toString()?.trim().orEmpty()
            val text = (
                extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)
                )?.toString()?.trim().orEmpty()

            if (title.isBlank() && text.isBlank()) return@mapNotNull null

            val appName = labelCache.getOrPut(sbn.packageName) {
                runCatching {
                    val info = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
                }.getOrNull() ?: sbn.packageName
            }

            NotificationItem(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                title = title.ifBlank { appName },
                text = text,
                postTime = sbn.postTime,
                isClearable = sbn.isClearable,
                contentIntent = notification.contentIntent,
            )
        }.sortedByDescending { it.postTime }

        NotificationRepository.updateNotifications(filtered)
    }

    private fun shouldDisplay(sbn: StatusBarNotification, notification: Notification): Boolean {
        val flags = notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false
        if ((flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0) {
            return false
        }
        if (notification.category == Notification.CATEGORY_RECOMMENDATION) return false
        // Ignore Android's passive "Configure physical keyboard" prompt when BT mouse/keyboard is paired.
        if (sbn.packageName == ANDROID_PKG && notification.channelId == PHYSICAL_KEYBOARD_CHANNEL) {
            return false
        }
        return true
    }

    companion object {
        private const val TAG = "LauncherNotifListener"
        private const val ANDROID_PKG = "android"
        private const val PHYSICAL_KEYBOARD_CHANNEL = "PHYSICAL_KEYBOARD"
        private const val ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners"

        @Volatile
        private var activeInstance: LauncherNotificationListenerService? = null

        @Volatile
        private var listenerConnected: Boolean = false

        fun requestRefresh() {
            activeInstance?.scheduleRefresh()
        }

        fun dismiss(key: String) {
            val service = activeInstance ?: return
            runCatching { service.cancelNotification(key) }
                .onFailure { Log.w(TAG, "Failed to dismiss notification $key", it) }
        }

        fun dismissMany(keys: List<String>) {
            val service = activeInstance ?: return
            keys.forEach { key ->
                runCatching { service.cancelNotification(key) }
            }
        }

        fun isListenerEnabled(context: Context): Boolean {
            if (listenerConnected && activeInstance != null) return true
            val expected = ComponentName(context, LauncherNotificationListenerService::class.java)
            return runCatching {
                val flat = Settings.Secure.getString(
                    context.contentResolver,
                    ENABLED_NOTIFICATION_LISTENERS,
                ) ?: return@runCatching false
                flat.split(':').any {
                    it.equals(expected.flattenToString(), ignoreCase = true) ||
                        it.equals(expected.flattenToShortString(), ignoreCase = true)
                }
            }.getOrDefault(false)
        }
    }
}
