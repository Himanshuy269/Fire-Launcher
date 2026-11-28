/*
 * Adapted from Unbloat-Your-TV (Lite Home)
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.core.model

import android.graphics.drawable.Drawable
import android.media.tv.TvInputInfo

/** A home/grid tile: an app (id = package) or an HDMI input (id = "input:<name>", port = "HDMI 3"). */
class Tile(
    val id: String,
    val label: String,
    val subtitle: String,
    val art: Drawable,
    val crop: Boolean,
    val icon: Drawable = art,
    val port: String? = null,
)

/** An HDMI input; CEC devices (e.g. "PlayStation 5") sit behind a physical port ("HDMI 3"). */
class Input(val name: String, val port: String, val info: TvInputInfo)

/** An item inside the floating Hold-OK / Menu card. */
class LauncherAction(val icon: Int, val text: CharSequence, val run: () -> Unit)
