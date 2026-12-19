/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HomeUi.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.home

import android.app.Activity
import android.view.View
import com.example.firelauncher.core.model.Tile

/** Host callbacks provided by MainActivity to the active home theme. */
interface HomeHost {
    val activity: Activity
    val favs: List<Tile>
    val ps5: Tile?
    fun colour(t: Tile): Int
    fun addTile(): Tile
    fun open(t: Tile)
    fun openPs5()
    fun moreMenu(anchor: View)
    fun favouriteMenu(anchor: View, index: Int, restore: View)
}

/** A home-screen look. Reads [HomeHost.favs] / [HomeHost.ps5]; calls back into the host for actions. */
interface HomeUi {
    /** Rebuild; [focus] = favourite index to focus, or -1 to leave focus where it is. */
    fun render(focus: Int)
    fun focusHome()
    fun updateNotificationBadge(count: Int) {}
    fun start() {}
    fun stop() {}
    fun resume() {}
    fun poke() {}
    fun refreshStatus() {}
}
