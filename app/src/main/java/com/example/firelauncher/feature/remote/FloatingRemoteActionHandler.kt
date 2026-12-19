package com.example.firelauncher.feature.remote

import android.content.ComponentName
import android.content.Context
import android.graphics.Point
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import com.example.firelauncher.R
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import com.example.firelauncher.core.service.LauncherNotificationListenerService

/**
 * Executes global system navigation, media play/pause, screen-tap player wake gestures,
 * and media volume adjustments via [HomeRedirectAccessibilityService], [MediaSessionManager],
 * and [AudioManager], handling Fire OS 7 restrictions gracefully.
 */
class FloatingRemoteActionHandler {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastToastElapsedMs: Long = 0L
    private var activeToast: Toast? = null
    private var fixedVolumeNotified: Boolean = false

    fun isAccessibilityReady(): Boolean = HomeRedirectAccessibilityService.isServiceConnected()

    fun performBack(context: Context): Boolean {
        if (!HomeRedirectAccessibilityService.isServiceConnected()) {
            showThrottledToast(context, R.string.remote_accessibility_needed_toast, Toast.LENGTH_LONG)
            return false
        }
        val ok = HomeRedirectAccessibilityService.performBack()
        if (!ok) {
            showThrottledToast(context, R.string.remote_accessibility_needed_toast, Toast.LENGTH_LONG)
        }
        return ok
    }

    fun performHome(context: Context): Boolean {
        if (!HomeRedirectAccessibilityService.isServiceConnected()) {
            showThrottledToast(context, R.string.remote_accessibility_needed_toast, Toast.LENGTH_LONG)
            return false
        }
        val ok = HomeRedirectAccessibilityService.performHome()
        if (!ok) {
            showThrottledToast(context, R.string.remote_accessibility_needed_toast, Toast.LENGTH_LONG)
        }
        return ok
    }

    fun performPlayPause(context: Context) {
        if (tryDispatchViaMediaSession(context)) return

        val audioManager = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            val now = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0),
            )
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0),
            )
        }.onFailure { t ->
            Log.w(TAG, "Failed to dispatch media play/pause key", t)
        }
    }

    fun performShowPlayerControls(context: Context): Boolean {
        if (!HomeRedirectAccessibilityService.isServiceConnected()) {
            showThrottledToast(context, R.string.remote_accessibility_needed_toast, Toast.LENGTH_LONG)
            return false
        }
        val wm = context.getSystemService(WindowManager::class.java) ?: return false
        val (w, h) = displayScreenSize(context, wm)
        val ok = HomeRedirectAccessibilityService.performCenterTap(w, h)
        if (!ok) {
            showThrottledToast(context, R.string.remote_gesture_unsupported_toast, Toast.LENGTH_SHORT)
        }
        return ok
    }

    fun adjustVolume(context: Context, direction: Int) {
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI,
            )
            if (audioManager.isVolumeFixed && !fixedVolumeNotified) {
                fixedVolumeNotified = true
                showThrottledToast(context, R.string.remote_volume_fixed_toast, Toast.LENGTH_LONG)
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to adjust media volume (direction=$direction)", t)
        }
    }

    private fun tryDispatchViaMediaSession(context: Context): Boolean {
        if (!LauncherNotificationListenerService.isListenerEnabled(context)) return false
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return false
        val listener = ComponentName(context, LauncherNotificationListenerService::class.java)
        val controllers = runCatching { msm.getActiveSessions(listener) }.getOrNull() ?: return false
        val target = controllers.firstOrNull { controller ->
            val state = controller.playbackState?.state
            state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING ||
                state == PlaybackState.STATE_PAUSED
        } ?: controllers.firstOrNull() ?: return false

        return runCatching {
            when (target.playbackState?.state) {
                PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> {
                    target.transportControls.pause()
                    true
                }
                PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED -> {
                    target.transportControls.play()
                    true
                }
                else -> {
                    val now = SystemClock.uptimeMillis()
                    target.dispatchMediaButtonEvent(
                        KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0),
                    )
                    target.dispatchMediaButtonEvent(
                        KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0),
                    )
                    true
                }
            }
        }.getOrDefault(false)
    }

    private fun showThrottledToast(context: Context, messageResId: Int, duration: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToastElapsedMs < TOAST_THROTTLE_MS) return
        lastToastElapsedMs = now

        val appCtx = context.applicationContext
        val showRunnable = Runnable {
            activeToast?.cancel()
            activeToast = Toast.makeText(appCtx, messageResId, duration).also { it.show() }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showRunnable.run()
        } else {
            mainHandler.post(showRunnable)
        }
    }

    private companion object {
        const val TAG = "FloatingRemoteAction"
        const val TOAST_THROTTLE_MS = 2_000L
    }
}

internal fun displayScreenSize(context: Context, windowManager: WindowManager): Pair<Int, Int> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.maximumWindowMetrics.bounds
        if (bounds.width() > 0 && bounds.height() > 0) {
            return bounds.width() to bounds.height()
        }
    }
    @Suppress("DEPRECATION")
    val display = windowManager.defaultDisplay
    val size = Point()
    @Suppress("DEPRECATION")
    display?.getRealSize(size)
    if (size.x > 0 && size.y > 0) return size.x to size.y
    val dm = context.resources.displayMetrics
    return dm.widthPixels to dm.heightPixels
}
