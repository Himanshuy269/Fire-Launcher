/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HomeActivity.kt menu overlay
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.menu

import android.app.Activity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.firelauncher.R
import com.example.firelauncher.core.model.LauncherAction
import com.example.firelauncher.core.ui.dp
import com.example.firelauncher.core.ui.ease

/**
 * Floating Hold-OK / Menu card anchored near the focused tile or chip.
 * Focus is trapped inside while open.
 */
class ContextMenuController(
    private val activity: Activity,
    private val menuLayer: View,
    private val menuCard: LinearLayout,
    private val menuTitle: TextView,
) {
    private var menuRestore: View? = null

    val isOpen: Boolean
        get() = menuLayer.visibility == View.VISIBLE

    fun show(
        anchor: View,
        heading: String,
        actions: List<LauncherAction>,
        restore: View = anchor,
        focusIndex: Int = 0,
    ) {
        if (actions.isEmpty()) return
        menuRestore = restore
        menuTitle.text = heading
        while (menuCard.childCount > 1) menuCard.removeViewAt(1)
        val items = actions.map { action ->
            activity.layoutInflater.inflate(R.layout.menu_item, menuCard, false).apply {
                id = View.generateViewId()
                findViewById<ImageView>(R.id.icon).setImageResource(action.icon)
                findViewById<TextView>(R.id.text).text = action.text
                setOnClickListener {
                    close()
                    action.run()
                }
                menuCard.addView(this)
            }
        }
        items.forEach {
            it.nextFocusLeftId = it.id
            it.nextFocusRightId = it.id
        }
        items.first().nextFocusUpId = items.first().id
        items.last().nextFocusDownId = items.last().id

        menuLayer.visibility = View.VISIBLE
        menuCard.measure(
            View.MeasureSpec.makeMeasureSpec(activity.resources.getDimensionPixelSize(R.dimen.menu_w), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        val loc = IntArray(2).also(anchor::getLocationInWindow)
        val maxX = activity.resources.displayMetrics.widthPixels - menuCard.measuredWidth - activity.dp(24)
        val above = loc[1] - menuCard.measuredHeight - activity.dp(24)
        val fitsAbove = above > activity.dp(24)
        menuCard.x = loc[0].coerceIn(activity.dp(24), maxX.coerceAtLeast(activity.dp(24))).toFloat()
        menuCard.y = (if (fitsAbove) above else loc[1] + (anchor.height * anchor.scaleY).toInt() + activity.dp(24)).toFloat()
        menuCard.pivotX = 0f
        menuCard.pivotY = if (fitsAbove) menuCard.measuredHeight.toFloat() else 0f
        menuCard.alpha = 0f
        menuCard.scaleX = 0.92f
        menuCard.scaleY = 0.92f
        menuCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(ease).start()
        menuLayer.alpha = 0f
        menuLayer.animate().alpha(1f).setDuration(180).start()
        items[focusIndex.coerceIn(0, items.lastIndex)].requestFocus()
    }

    fun close() {
        menuLayer.visibility = View.GONE
        menuRestore?.requestFocus()
        menuRestore = null
    }
}
