package com.example.firelauncher.feature.remote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import com.example.firelauncher.R
import com.example.firelauncher.core.data.LauncherPrefs
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import com.example.firelauncher.core.ui.displayBounds
import com.example.firelauncher.core.ui.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Manages the system-wide floating right-edge handle and expandable remote control panel
 * using [WindowManager] (`TYPE_APPLICATION_OVERLAY`).
 *
 * Designed to stay unobtrusive over third-party Fire TV apps while allowing mouse clicks and
 * vertical edge dragging without stealing focus or blocking underlying app interaction.
 */
class FloatingRemoteOverlay(
    private val context: Context,
    private val actionHandler: FloatingRemoteActionHandler,
) {
    private val appContext = context.applicationContext
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val interpolator = DecelerateInterpolator(1.6f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoCollapseRunnable = Runnable { collapse() }

    private var rootView: View? = null
    private var panelView: View? = null
    private var handleTarget: View? = null
    private var handlePill: View? = null
    private var backBtn: View? = null
    private var homeBtn: View? = null
    private var controlsBtn: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isShowing: Boolean = false
    private var isExpanded: Boolean = false
    private var collapsedY: Int = 0
    private var yFraction: Float = LauncherPrefs.getFloatingRemoteYFraction(appContext)
    private var animationToken: Int = 0
    private var lastHoverExpandElapsedMs: Long = 0L

    private val accessibilityListener: () -> Unit = {
        updateAccessibilityButtonStates()
    }

    fun isOverlayShowing(): Boolean = isShowing && rootView != null

    @SuppressLint("InflateParams")
    fun show() {
        if (isOverlayShowing()) return
        if (rootView != null) hide()

        val root = LayoutInflater.from(context).inflate(R.layout.floating_remote_overlay, null)
        val panel = root.findViewById<View>(R.id.remote_panel)
        val target = root.findViewById<View>(R.id.remote_handle_target)
        val pill = root.findViewById<View>(R.id.remote_handle_pill)
        val back = root.findViewById<View>(R.id.btn_remote_back)
        val home = root.findViewById<View>(R.id.btn_remote_home)
        val playPause = root.findViewById<View>(R.id.btn_remote_play_pause)
        val controls = root.findViewById<View>(R.id.btn_remote_controls)
        val volUp = root.findViewById<View>(R.id.btn_remote_vol_up)
        val volDown = root.findViewById<View>(R.id.btn_remote_vol_down)
        val collapseBtn = root.findViewById<View>(R.id.btn_remote_collapse)

        rootView = root
        panelView = panel
        handleTarget = target
        handlePill = pill
        backBtn = back
        homeBtn = home
        controlsBtn = controls
        isExpanded = false
        yFraction = LauncherPrefs.getFloatingRemoteYFraction(appContext)

        bindHandleInteractions(target, pill)
        bindRemoteButtons(back, home, playPause, controls, volUp, volDown, collapseBtn)

        val params = createLayoutParams()
        layoutParams = params

        applyGeometry()

        val attached = runCatching {
            windowManager.addView(root, params)
            true
        }.onFailure { t ->
            Log.e(TAG, "Unable to attach floating remote overlay", t)
        }.getOrDefault(false)

        if (!attached) {
            clearReferences()
            return
        }

        isShowing = true
        HomeRedirectAccessibilityService.addStateListener(accessibilityListener)
        updateAccessibilityButtonStates()
    }

    fun hide() {
        cancelAutoCollapse()
        mainHandler.removeCallbacksAndMessages(null)
        actionHandler.release()
        HomeRedirectAccessibilityService.removeStateListener(accessibilityListener)
        animationToken++
        panelView?.animate()?.cancel()
        handlePill?.animate()?.cancel()

        val view = rootView
        if (view != null) {
            runCatching {
                windowManager.removeViewImmediate(view)
            }.onFailure {
                runCatching { windowManager.removeView(view) }
            }
        }
        clearReferences()
    }

    fun onDisplayMetricsChanged() {
        if (!isOverlayShowing()) return
        applyGeometry()
        safeUpdateLayout()
    }

    private fun clearReferences() {
        rootView = null
        panelView = null
        handleTarget = null
        handlePill = null
        backBtn = null
        homeBtn = null
        controlsBtn = null
        layoutParams = null
        isShowing = false
        isExpanded = false
    }

    @SuppressLint("RtlHardcoded")
    private fun createLayoutParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.RIGHT
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = WINDOW_TITLE
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindHandleInteractions(target: View, pill: View) {
        target.setOnHoverListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER -> {
                    pill.animate().scaleX(1.25f).scaleY(1.06f).setDuration(120).start()
                    if (!isExpanded) {
                        lastHoverExpandElapsedMs = SystemClock.elapsedRealtime()
                        expand()
                    } else {
                        scheduleAutoCollapse()
                    }
                }
                MotionEvent.ACTION_HOVER_MOVE -> {
                    if (!isExpanded) {
                        lastHoverExpandElapsedMs = SystemClock.elapsedRealtime()
                        expand()
                    }
                }
                MotionEvent.ACTION_HOVER_EXIT -> {
                    pill.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
            }
            false
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawY = 0f
        var startCollapsedY = 0
        var dragging = false

        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelAutoCollapse()
                    finishPendingCollapseAnimation()
                    downRawY = event.rawY
                    startCollapsedY = collapsedY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downRawY
                    if (!dragging && abs(dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        updatePositionByDelta(startCollapsedY, dy)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        dragging = false
                        LauncherPrefs.setFloatingRemoteYFraction(appContext, yFraction)
                        if (isExpanded) scheduleAutoCollapse()
                    } else {
                        v.performClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        LauncherPrefs.setFloatingRemoteYFraction(appContext, yFraction)
                    }
                    if (isExpanded) scheduleAutoCollapse()
                    true
                }
                else -> false
            }
        }

        target.setOnClickListener {
            val recentlyHoverExpanded =
                isExpanded && (SystemClock.elapsedRealtime() - lastHoverExpandElapsedMs < HOVER_CLICK_GRACE_MS)
            if (recentlyHoverExpanded) {
                scheduleAutoCollapse()
            } else {
                toggleExpanded()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindRemoteButtons(
        back: View,
        home: View,
        playPause: View,
        controls: View,
        volUp: View,
        volDown: View,
        collapseBtn: View,
    ) {
        panelView?.setOnHoverListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER && isExpanded) {
                scheduleAutoCollapse()
            }
            false
        }

        val slopPx = context.dp(8).toFloat()
        val buttons = listOf(back, home, playPause, controls, volUp, volDown, collapseBtn)
        buttons.forEach { btn ->
            btn.setOnHoverListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER -> {
                        v.isHovered = true
                        v.isSelected = true
                        v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(100).start()
                        if (isExpanded) scheduleAutoCollapse()
                    }
                    MotionEvent.ACTION_HOVER_EXIT -> {
                        v.isHovered = false
                        v.isSelected = false
                        v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    }
                }
                false
            }
            btn.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelAutoCollapse()
                        v.isPressed = true
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val inside = event.x >= -slopPx && event.x <= v.width + slopPx &&
                            event.y >= -slopPx && event.y <= v.height + slopPx
                        v.isPressed = inside
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val inside = event.x >= -slopPx && event.x <= v.width + slopPx &&
                            event.y >= -slopPx && event.y <= v.height + slopPx
                        v.isPressed = false
                        if (inside) {
                            v.performClick()
                        } else if (isExpanded) {
                            scheduleAutoCollapse()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        if (isExpanded) scheduleAutoCollapse()
                        true
                    }
                    else -> false
                }
            }
        }

        back.setOnClickListener {
            scheduleAutoCollapse()
            actionHandler.performBack(context)
        }
        home.setOnClickListener {
            scheduleAutoCollapse()
            actionHandler.performHome(context)
        }
        playPause.setOnClickListener {
            scheduleAutoCollapse()
            actionHandler.performPlayPause(context)
        }
        controls.setOnClickListener {
            collapse()
            mainHandler.postDelayed({
                actionHandler.performShowPlayerControls(context)
            }, COLLAPSE_DURATION_MS + 30L)
        }
        volUp.setOnClickListener {
            scheduleAutoCollapse()
            actionHandler.adjustVolume(context, AudioManager.ADJUST_RAISE)
        }
        volDown.setOnClickListener {
            scheduleAutoCollapse()
            actionHandler.adjustVolume(context, AudioManager.ADJUST_LOWER)
        }
        collapseBtn.setOnClickListener { collapse() }
    }

    private fun toggleExpanded() {
        if (isExpanded) collapse() else expand()
    }

    private fun expand() {
        val panel = panelView ?: return
        if (isExpanded) {
            scheduleAutoCollapse()
            return
        }

        isExpanded = true
        animationToken++
        panel.animate().cancel()
        resetPanelButtonStates(panel)
        panel.visibility = View.VISIBLE
        updateAccessibilityButtonStates()

        applyGeometry()
        safeUpdateLayout()

        panel.alpha = 0f
        panel.translationX = context.dp(12).toFloat()
        panel.scaleX = 0.94f
        panel.scaleY = 0.94f
        panel.animate()
            .alpha(1f)
            .translationX(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(EXPAND_DURATION_MS)
            .setInterpolator(interpolator)
            .start()

        scheduleAutoCollapse()
    }

    private fun collapse() {
        cancelAutoCollapse()
        val panel = panelView ?: return
        if (!isExpanded) return

        isExpanded = false
        val token = ++animationToken
        panel.animate().cancel()
        panel.animate()
            .alpha(0f)
            .translationX(context.dp(10).toFloat())
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(COLLAPSE_DURATION_MS)
            .setInterpolator(interpolator)
            .withEndAction {
                if (token != animationToken || isExpanded || !isOverlayShowing()) return@withEndAction
                finishPendingCollapseAnimation()
            }
            .start()
    }

    private fun finishPendingCollapseAnimation() {
        val panel = panelView ?: return
        if (isExpanded || panel.visibility != View.VISIBLE) return
        animationToken++
        panel.animate().cancel()
        resetPanelButtonStates(panel)
        panel.visibility = View.GONE
        panel.alpha = 1f
        panel.translationX = 0f
        panel.scaleX = 1f
        panel.scaleY = 1f
        applyGeometry()
        safeUpdateLayout()
    }

    private fun updatePositionByDelta(startCollapsedY: Int, deltaY: Float) {
        val target = handleTarget ?: return
        val (_, screenH) = screenSize()
        val marginV = context.dp(EDGE_VERTICAL_MARGIN_DP)
        val (_, handleH) = measureView(target)
        val minY = marginV
        val maxY = (screenH - handleH - marginV).coerceAtLeast(minY)

        val nextY = (startCollapsedY + deltaY).roundToInt().coerceIn(minY, maxY)
        yFraction = if (maxY > minY) {
            ((nextY - minY).toFloat() / (maxY - minY).toFloat()).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        applyGeometry()
        safeUpdateLayout()
    }

    private fun applyGeometry() {
        val panel = panelView ?: return
        val target = handleTarget ?: return
        val params = layoutParams ?: return

        val (_, screenH) = screenSize()
        val verticalMargin = context.dp(EDGE_VERTICAL_MARGIN_DP)
        val (_, handleH) = measureView(target)

        val minY = verticalMargin
        val maxY = (screenH - handleH - verticalMargin).coerceAtLeast(minY)
        collapsedY = minY + ((maxY - minY) * yFraction).roundToInt()

        val targetLp = target.layoutParams as FrameLayout.LayoutParams
        if (!isExpanded || panel.visibility != View.VISIBLE) {
            targetLp.topMargin = 0
            target.layoutParams = targetLp
            params.y = collapsedY
            return
        }

        val panelLp = panel.layoutParams as FrameLayout.LayoutParams
        val pillWidth = handlePill?.let { measureView(it).first } ?: context.dp(4)
        panelLp.rightMargin = target.paddingRight + pillWidth + context.dp(PANEL_HANDLE_GAP_DP)
        panel.layoutParams = panelLp

        val (_, panelH) = measureView(panel)
        val maxPanelTop = (screenH - panelH - verticalMargin).coerceAtLeast(verticalMargin)
        val desiredPanelTop = collapsedY + (handleH - panelH) / 2
        val panelTop = desiredPanelTop.coerceIn(verticalMargin, maxPanelTop)
        val windowTop = minOf(panelTop, collapsedY)

        panelLp.topMargin = panelTop - windowTop
        panel.layoutParams = panelLp

        targetLp.topMargin = collapsedY - windowTop
        target.layoutParams = targetLp

        params.y = windowTop
    }

    private fun scheduleAutoCollapse() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        if (isExpanded && isOverlayShowing()) {
            mainHandler.postDelayed(autoCollapseRunnable, AUTO_COLLAPSE_DELAY_MS)
        }
    }

    private fun cancelAutoCollapse() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
    }

    private fun safeUpdateLayout() {
        val view = rootView ?: return
        val params = layoutParams ?: return
        if (!isShowing) return
        runCatching {
            windowManager.updateViewLayout(view, params)
        }.onFailure { t ->
            Log.w(TAG, "Failed to update overlay layout", t)
        }
    }

    private fun resetPanelButtonStates(panel: View) {
        val group = panel as? android.view.ViewGroup ?: return
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            child.isHovered = false
            child.isSelected = false
            child.scaleX = 1f
            child.scaleY = 1f
        }
    }

    private fun updateAccessibilityButtonStates() {
        val alpha = if (actionHandler.isAccessibilityReady()) 1f else 0.45f
        backBtn?.alpha = alpha
        homeBtn?.alpha = alpha
        controlsBtn?.alpha = alpha
    }

    private fun measureView(view: View): Pair<Int, Int> {
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(spec, spec)
        return view.measuredWidth to view.measuredHeight
    }

    private fun screenSize(): Pair<Int, Int> = context.displayBounds(windowManager)

    private companion object {
        const val TAG = "FloatingRemoteOverlay"
        const val WINDOW_TITLE = "FireLauncherFloatingRemote"
        const val EDGE_VERTICAL_MARGIN_DP = 12
        const val PANEL_HANDLE_GAP_DP = 8
        const val EXPAND_DURATION_MS = 160L
        const val COLLAPSE_DURATION_MS = 120L
        const val AUTO_COLLAPSE_DELAY_MS = 5_000L
        const val HOVER_CLICK_GRACE_MS = 500L
    }
}
