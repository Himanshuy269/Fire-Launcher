package com.example.firelauncher.feature.notifications

import android.app.Activity
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import com.example.firelauncher.R
import com.example.firelauncher.core.data.NotificationRepository
import com.example.firelauncher.core.model.NotificationItem

/**
 * Manages the full-screen Notifications overlay panel opened from Menu -> Notifications.
 * Supports D-Pad focus navigation and Bluetooth mouse clicks/hover.
 */
class NotificationsPanelController(
    private val activity: Activity,
    private val themeRoot: View,
    private val panel: View,
    private val subtitle: TextView,
    private val accessBtn: TextView,
    private val clearBtn: TextView,
    private val closeBtn: TextView,
    private val listContainer: LinearLayout,
    private val onUiStop: () -> Unit,
    private val onUiStartAndFocus: () -> Unit,
) {
    val isOpen: Boolean
        get() = panel.isVisible

    init {
        accessBtn.setOnClickListener {
            when (NotificationRepository.openNotificationListenerSettings(activity)) {
                NotificationRepository.ListenerSettingsResult.OPENED_LISTENER_SETTINGS -> {
                    Toast.makeText(activity, R.string.notifications_access_needed, Toast.LENGTH_LONG).show()
                }
                NotificationRepository.ListenerSettingsResult.OPENED_FALLBACK_SETTINGS,
                NotificationRepository.ListenerSettingsResult.FAILED -> {
                    Toast.makeText(activity, R.string.notifications_access_fireos_fallback, Toast.LENGTH_LONG).show()
                }
            }
        }
        clearBtn.setOnClickListener {
            NotificationRepository.clearAll()
        }
        closeBtn.setOnClickListener {
            hide()
        }
    }

    fun show() {
        onUiStop()
        themeRoot.visibility = View.GONE
        panel.visibility = View.VISIBLE
        NotificationRepository.refresh()
        render(requestInitialFocus = true)
    }

    fun hide() {
        if (!isOpen) return
        panel.visibility = View.GONE
        listContainer.removeAllViews()
        themeRoot.visibility = View.VISIBLE
        onUiStartAndFocus()
    }

    fun refreshIfOpen() {
        if (isOpen) render(requestInitialFocus = false)
    }

    private fun render(requestInitialFocus: Boolean) {
        val granted = NotificationRepository.isAccessGranted(activity)
        val items = NotificationRepository.items
        val hasClearable = items.any { it.isClearable }

        accessBtn.visibility = if (granted) View.GONE else View.VISIBLE
        clearBtn.visibility = if (granted && hasClearable) View.VISIBLE else View.GONE
        subtitle.text = when {
            !granted -> activity.getString(R.string.notifications_access_needed)
            items.isEmpty() -> activity.getString(R.string.notifications_empty)
            else -> activity.getString(R.string.notifications_active_count, items.size)
        }

        listContainer.removeAllViews()
        items.forEach { item ->
            listContainer.addView(buildRow(item))
        }

        if (requestInitialFocus) {
            val firstTarget = when {
                !granted -> accessBtn
                listContainer.isNotEmpty() -> listContainer.getChildAt(0).findViewById(R.id.notif_main)
                else -> closeBtn
            }
            firstTarget?.requestFocus()
        }
    }

    private fun buildRow(item: NotificationItem): View {
        val row = activity.layoutInflater.inflate(R.layout.notification_item, listContainer, false)
        val main = row.findViewById<View>(R.id.notif_main)
        val icon = row.findViewById<ImageView>(R.id.notif_icon)
        val app = row.findViewById<TextView>(R.id.notif_app)
        val time = row.findViewById<TextView>(R.id.notif_time)
        val title = row.findViewById<TextView>(R.id.notif_title)
        val text = row.findViewById<TextView>(R.id.notif_text)
        val dismissBtn = row.findViewById<View>(R.id.notif_dismiss)

        icon.setImageDrawable(NotificationRepository.loadAppIcon(activity, item.packageName))
        app.text = item.appName
        time.text = formatTime(item.postTime)
        title.text = item.title
        if (item.text.isNotBlank()) {
            text.text = item.text
            text.visibility = View.VISIBLE
        } else {
            text.visibility = View.GONE
        }

        main.setOnClickListener {
            hide()
            NotificationRepository.openNotification(activity, item)
        }
        dismissBtn.visibility = if (item.isClearable) View.VISIBLE else View.GONE
        dismissBtn.setOnClickListener {
            NotificationRepository.dismiss(item.key)
        }
        return row
    }

    private fun formatTime(postTime: Long): CharSequence {
        if (postTime <= 0L) return ""
        val now = System.currentTimeMillis()
        if (now - postTime < DateUtils.MINUTE_IN_MILLIS) {
            return activity.getString(R.string.just_now)
        }
        return DateUtils.getRelativeTimeSpanString(
            postTime,
            now,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        )
    }
}
