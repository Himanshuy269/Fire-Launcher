/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HomeActivity.kt menu overlay
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.menu

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.firelauncher.R
import com.example.firelauncher.core.model.LauncherAction
import com.example.firelauncher.core.ui.dp
import com.example.firelauncher.core.ui.ease

/**
 * Floating Hold-OK / Menu card anchored near the focused tile or chip.
 * Focus is trapped inside while open, and long menus scroll within screen bounds.
 */
class ContextMenuController(
    private val activity: Activity,
    private val menuLayer: View,
    private val menuCard: LinearLayout,
    private val menuTitle: TextView,
) {
    private val menuScroll: ScrollView = menuCard.findViewById(R.id.menu_scroll)
    private val menuItems: LinearLayout = menuCard.findViewById(R.id.menu_items)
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
        menuItems.removeAllViews()
        menuScroll.layoutParams = menuScroll.layoutParams.apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val items = actions.map { action ->
            activity.layoutInflater.inflate(R.layout.menu_item, menuItems, false).apply {
                id = View.generateViewId()
                findViewById<ImageView>(R.id.icon).setImageResource(action.icon)
                findViewById<TextView>(R.id.text).text = action.text
                setOnClickListener {
                    close()
                    action.run()
                }
                menuItems.addView(this)
            }
        }
        items.forEach {
            it.nextFocusLeftId = it.id
            it.nextFocusRightId = it.id
        }
        items.first().nextFocusUpId = items.first().id
        items.last().nextFocusDownId = items.last().id

        menuLayer.visibility = View.VISIBLE
        val cardWidth = activity.resources.getDimensionPixelSize(R.dimen.menu_w)
        menuCard.measure(
            View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        val margin = activity.dp(24)
        val dm = activity.resources.displayMetrics
        val maxCardH = (dm.heightPixels - margin * 2).coerceAtLeast(activity.dp(120))
        val measuredH = menuCard.measuredHeight
        if (measuredH > maxCardH) {
            val nonScrollH = (measuredH - menuScroll.measuredHeight).coerceAtLeast(0)
            menuScroll.layoutParams = menuScroll.layoutParams.apply {
                height = (maxCardH - nonScrollH).coerceAtLeast(activity.dp(80))
            }
        }
        val cardH = minOf(measuredH, maxCardH)

        val loc = IntArray(2).also(anchor::getLocationInWindow)
        val maxX = (dm.widthPixels - menuCard.measuredWidth - margin).coerceAtLeast(margin)
        val maxY = (dm.heightPixels - cardH - margin).coerceAtLeast(margin)
        val above = loc[1] - cardH - margin
        val below = loc[1] + (anchor.height * anchor.scaleY).toInt() + margin
        val fitsAbove = above >= margin
        val targetY = when {
            fitsAbove -> above
            below <= maxY -> below
            else -> ((dm.heightPixels - cardH) / 2).coerceIn(margin, maxY)
        }

        menuCard.x = loc[0].coerceIn(margin, maxX).toFloat()
        menuCard.y = targetY.toFloat()
        menuCard.pivotX = 0f
        menuCard.pivotY = if (fitsAbove) cardH.toFloat() else 0f
        menuCard.alpha = 0f
        menuCard.scaleX = 0.92f
        menuCard.scaleY = 0.92f
        menuCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(ease).start()
        menuLayer.alpha = 0f
        menuLayer.animate().alpha(1f).setDuration(180).start()
        menuScroll.scrollTo(0, 0)
        items[focusIndex.coerceIn(0, items.lastIndex)].requestFocus()
    }

    fun close() {
        menuLayer.visibility = View.GONE
        menuRestore?.requestFocus()
        menuRestore = null
    }
}
