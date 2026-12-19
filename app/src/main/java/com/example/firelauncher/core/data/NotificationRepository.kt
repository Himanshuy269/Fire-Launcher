package com.example.firelauncher.core.data

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.provider.Settings
import androidx.appcompat.content.res.AppCompatResources
import com.example.firelauncher.R
import com.example.firelauncher.core.model.NotificationItem
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import com.example.firelauncher.core.service.LauncherNotificationListenerService
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Holds live active notifications captured by [LauncherNotificationListenerService]
 * and provides safe open/dismiss/permission helpers for the launcher UI.
 */
object NotificationRepository {
    enum class ListenerSettingsResult {
        OPENED_LISTENER_SETTINGS,
        OPENED_FALLBACK_SETTINGS,
        FAILED,
    }

    @Volatile
    var items: List<NotificationItem> = emptyList()
        private set

    val count: Int
        get() = items.size

    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun updateNotifications(next: List<NotificationItem>) {
        items = next
        listeners.forEach { listener -> runCatching { listener() } }
    }

    fun isAccessGranted(context: Context): Boolean =
        LauncherNotificationListenerService.isListenerEnabled(context)

    fun refresh() {
        LauncherNotificationListenerService.requestRefresh()
    }

    fun dismiss(key: String) {
        LauncherNotificationListenerService.dismiss(key)
    }

    fun clearAll() {
        val clearableKeys = items.filter { it.isClearable }.map { it.key }
        LauncherNotificationListenerService.dismissMany(clearableKeys)
    }

    fun openNotification(context: Context, item: NotificationItem) {
        val pi = item.contentIntent
        if (pi != null) {
            HomeRedirectAccessibilityService.suppressForSettings()
            val sent = runCatching {
                pi.send()
                true
            }.getOrDefault(false)
            if (sent) return
        }
        AppRepository.open(context, item.packageName)
    }

    fun loadAppIcon(context: Context, pkg: String): Drawable? =
        runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
            ?: runCatching { AppCompatResources.getDrawable(context, R.drawable.ic_notifications) }.getOrNull()

    fun openNotificationListenerSettings(context: Context): ListenerSettingsResult {
        HomeRedirectAccessibilityService.suppressForSettings()
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (opened) return ListenerSettingsResult.OPENED_LISTENER_SETTINGS

        return if (AppRepository.openSystemSettings(context)) {
            ListenerSettingsResult.OPENED_FALLBACK_SETTINGS
        } else {
            ListenerSettingsResult.FAILED
        }
    }
}
