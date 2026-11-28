/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HomeActivity.kt apps panel
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.apps

import android.app.Activity
import android.view.KeyEvent
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import com.example.firelauncher.R
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.model.Tile
import com.example.firelauncher.core.ui.dp
import com.example.firelauncher.core.ui.ease
import com.example.firelauncher.core.ui.holdOk
import java.util.concurrent.Executors

/**
 * Manages the 5-column All Apps and Add-to-Home picker grid overlay.
 */
class AppsPanelController(
    private val activity: Activity,
    private val themeRoot: View,
    private val appsPanel: View,
    private val appsTitle: TextView,
    private val appsSubtitle: TextView,
    private val appsGrid: GridLayout,
    private val onOpenTile: (Tile) -> Unit,
    private val onAddFavourite: (Tile) -> Unit,
    private val onAppMenu: (View, Tile) -> Unit,
    private val onUiStop: () -> Unit,
    private val onUiStartAndFocus: () -> Unit,
) {
    private val loader = Executors.newSingleThreadExecutor()
    private var loadGeneration = 0

    var picking: Boolean = false
        private set

    val isOpen: Boolean
        get() = appsPanel.visibility == View.VISIBLE

    fun show(pick: Boolean, favourites: List<Tile>) {
        picking = pick
        val gen = ++loadGeneration
        appsTitle.setText(if (pick) R.string.add_to_home else R.string.all_apps)
        appsSubtitle.text = ""
        appsGrid.removeAllViews()
        onUiStop()
        themeRoot.visibility = View.GONE
        appsPanel.visibility = View.VISIBLE

        val pinned = favourites.map { it.id }.toSet()
        val cols = appsGrid.columnCount
        val w = (activity.resources.displayMetrics.widthPixels - activity.dp(56 * 2) - activity.dp(GAP) * cols) / cols

        loader.execute {
            val inputs = if (!pick) {
                emptyList()
            } else {
                AppRepository.inputs(activity)
                    .map { it.name }
                    .distinct()
                    .filter { it != AppRepository.PS5 }
                    .mapNotNull { AppRepository.input(activity, it) }
            }
            val items = (inputs + AppRepository.apps(activity))
                .filter { !pick || it.id !in pinned }
            appsGrid.post {
                if (gen != loadGeneration || !isOpen) return@post
                appsGrid.removeAllViews()
                items.forEach { tile ->
                    appsGrid.addView(gridTile(tile, pick), GridLayout.LayoutParams().apply {
                        width = w
                        height = w * 9 / 16
                        setMargins(0, 0, activity.dp(GAP), activity.dp(GAP))
                    })
                }
                appsGrid.getChildAt(0)?.requestFocus()
            }
        }
    }

    fun hide() {
        loadGeneration++
        appsPanel.visibility = View.GONE
        appsGrid.removeAllViews()
        themeRoot.visibility = View.VISIBLE
        onUiStartAndFocus()
    }

    private fun gridTile(t: Tile, pick: Boolean) = ImageView(activity).apply {
        setImageDrawable(t.art)
        scaleType = if (t.crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        if (!t.crop) activity.dp(22).let { setPadding(it, it, it, it) }
        setBackgroundResource(R.drawable.tile_shape)
        foreground = activity.getDrawable(R.drawable.tile_ring)
        clipToOutline = true
        alpha = 0.65f
        isFocusable = true
        contentDescription = t.label
        setOnClickListener { if (pick) onAddFavourite(t) else onOpenTile(t) }
        if (!pick) {
            setOnLongClickListener {
                onAppMenu(this, t)
                true
            }
            val hold = holdOk { onAppMenu(this, t) }
            setOnKeyListener { v, code, e ->
                if (code == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_DOWN) {
                    onAppMenu(this, t)
                    true
                } else {
                    hold.onKey(v, code, e)
                }
            }
        }
        onFocusChangeListener = View.OnFocusChangeListener { v, focused ->
            val s = if (focused) 1.12f else 1f
            v.animate().scaleX(s).scaleY(s).alpha(if (focused) 1f else 0.65f)
                .setDuration(200).setInterpolator(ease).withLayer().start()
            if (focused) appsSubtitle.text = t.label
        }
    }

    private companion object {
        const val GAP = 22
    }
}
