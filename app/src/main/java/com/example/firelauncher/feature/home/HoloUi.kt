/*
 * Adapted from Unbloat-Your-TV (Lite Home) — HoloUi.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.home

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import com.example.firelauncher.R
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.LauncherPrefs
import com.example.firelauncher.core.data.SystemStatusRepository
import com.example.firelauncher.core.model.Tile
import com.example.firelauncher.core.ui.CutCorner
import com.example.firelauncher.core.ui.Fonts
import com.example.firelauncher.core.ui.Glow
import com.example.firelauncher.core.ui.Shine
import com.example.firelauncher.core.ui.Starfield
import com.example.firelauncher.core.ui.Textures
import com.example.firelauncher.core.ui.dp
import com.example.firelauncher.core.ui.ease
import com.example.firelauncher.core.ui.holdOk
import com.example.firelauncher.core.ui.withAlpha
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Sci-fi HUD: favourites on a 3D arc over a starfield; HUD chips below. */
class HoloUi(private val host: HomeHost, root: FrameLayout) : HomeUi {
    private class Card(val view: FrameLayout, val tag: TextView, val shine: Shine)

    private val a = host.activity

    init { a.layoutInflater.inflate(R.layout.holo, root, true) }

    private val width = a.resources.displayMetrics.widthPixels.toFloat()
    private val stars: Starfield = root.findViewById(R.id.holo_stars)
    private val tint = Glow(root.findViewById(R.id.holo_tint), 0.5f, 0.42f, width * 0.55f, 0x59)
    private val cardGlowView: ImageView = root.findViewById(R.id.holo_card_glow)
    private val cardGlow = Glow(cardGlowView, 0.5f, 0.5f, a.dp(200).toFloat(), 0x8C)
    private val floor = Glow(root.findViewById(R.id.holo_floor), 0.5f, 0.5f, a.dp(320).toFloat(), 0x80)
    private val ring: FrameLayout = root.findViewById(R.id.holo_ring)
    private val title: TextView = root.findViewById(R.id.holo_title)
    private val hint: TextView = root.findViewById(R.id.holo_hint)
    private val warp: TextView = root.findViewById(R.id.holo_warp)
    private val flash: View = root.findViewById(R.id.holo_flash)
    private val chipPs5: TextView = root.findViewById(R.id.holo_chip_ps5)
    private val moreChip: TextView = root.findViewById(R.id.holo_chip_more)
    private val wifiChip: TextView = root.findViewById(R.id.holo_wifi_btn)
    private val menuBadge: TextView = root.findViewById(R.id.holo_menu_badge)
    private val sysHud: TextView = root.findViewById(R.id.holo_sys)
    private val timeClock: TextClock = root.findViewById(R.id.holo_time)
    private val weatherHud: TextView = root.findViewById(R.id.holo_weather)
    private val aqiHud: TextView = root.findViewById(R.id.holo_aqi)
    private val hudHandler = Handler(Looper.getMainLooper())
    private val hudTicker = object : Runnable {
        override fun run() {
            sysHud.text = SystemStatusRepository.buildHudLine(a)
            hudHandler.postDelayed(this, HUD_REFRESH_MS)
        }
    }
    private val mono = Fonts.mono(a)
    private var tiles = listOf<Tile>()
    private var cards = listOf<Card>()
    private var idx = 0
    private var launching = false

    init {
        listOf(R.id.holo_sys, R.id.holo_weather, R.id.holo_aqi, R.id.holo_date, R.id.holo_hint).forEach { root.findViewById<TextView>(it).typeface = mono }
        timeClock.apply {
            typeface = Fonts.orbitron(a, 500)
            setShadowLayer(a.dp(6).toFloat(), 0f, 0f, 0x9978DCFF.toInt())
        }
        title.typeface = Fonts.orbitron(a, 800)
        warp.typeface = Fonts.orbitron(a, 600)

        ring.setOnClickListener { tiles.getOrNull(idx)?.let(::launch) }
        ring.setOnLongClickListener {
            if (idx < host.favs.size) {
                host.favouriteMenu(cards[idx].view, idx, ring)
                true
            } else {
                false
            }
        }
        val hold = holdOk { if (idx < host.favs.size) host.favouriteMenu(cards[idx].view, idx, ring) }
        ring.setOnKeyListener { v, code, e ->
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (e.action == KeyEvent.ACTION_DOWN) move(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
                true
            } else if (code == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_DOWN) {
                if (idx < host.favs.size) host.favouriteMenu(cards[idx].view, idx, ring) else host.moreMenu(moreChip)
                true
            } else {
                hold.onKey(v, code, e)
            }
        }
        ring.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            arrange(true)
            if (focused) tiles.getOrNull(idx)?.let(::titleFor)
        }
        ring.nextFocusDownId = R.id.holo_chip_ps5

        chip(chipPs5, R.drawable.ic_gamepad, PS_BLUE, "PLAYSTATION 5", { "${host.ps5?.port ?: ""} · OK TO SWITCH" }) {
            stars.warp()
            host.openPs5()
        }
        chip(moreChip, R.drawable.ic_grid, CYAN, "MENU", { "ALL APPS · SETTINGS · THEME" }) { host.moreMenu(moreChip) }
        chip(
            wifiChip,
            R.drawable.ic_wifi,
            CYAN,
            "WI-FI",
            { "${wifiChip.text} · OK FOR WI-FI SETTINGS" },
        ) { AppRepository.openWifiSettings(a) }
        moreChip.nextFocusRightId = R.id.holo_wifi_btn
        wifiChip.nextFocusLeftId = R.id.holo_chip_more
        wifiChip.nextFocusUpId = R.id.holo_ring
        wifiChip.nextFocusDownId = R.id.holo_wifi_btn
    }

    override fun render(focus: Int) {
        tiles = host.favs + listOfNotNull(host.addTile().takeIf { host.favs.size < AppRepository.MAX_FAVS })
        ring.removeAllViews()
        cards = tiles.mapIndexed(::card)
        cards.forEach { ring.addView(it.view, FrameLayout.LayoutParams(a.dp(220), a.dp(124), Gravity.CENTER)) }
        idx = (if (focus >= 0) focus else idx).coerceIn(0, tiles.lastIndex)
        chipPs5.visibility = if (host.ps5 != null) View.VISIBLE else View.GONE
        chipPs5.text = "PS5 · ${host.ps5?.port ?: ""}".uppercase()
        ring.nextFocusDownId = if (host.ps5 != null) R.id.holo_chip_ps5 else R.id.holo_chip_more
        arrange(false)
        if (focus >= 0) ring.requestFocus()
        if (ring.isFocused) titleFor(tiles[idx])
    }

    override fun focusHome() {
        idx = 0
        ring.requestFocus()
        arrange(true)
        tiles.firstOrNull()?.let(::titleFor)
    }

    override fun start() {
        stars.poke()
        arrange(false)
        refreshStatus()
        hudHandler.removeCallbacks(hudTicker)
        hudHandler.postDelayed(hudTicker, HUD_REFRESH_MS)
    }

    override fun stop() {
        hudHandler.removeCallbacks(hudTicker)
        stars.pause()
        cards.forEach { it.shine.run(false) }
    }

    override fun resume() {
        refreshStatus()
        var needsArrange = false
        if (launching) {
            launching = false
            warp.alpha = 0f
            flash.alpha = 0f
            stars.calm()
            needsArrange = true
        }
        // Restore focus to the ring whenever no view in this UI has it.
        if (!ring.isFocused && cards.none { it.view.isFocused } &&
            !moreChip.isFocused && !chipPs5.isFocused && !wifiChip.isFocused
        ) {
            focusHome()
        } else if (needsArrange) {
            arrange(false)
        }
    }

    override fun poke() = stars.poke()

    override fun refreshStatus() {
        val fmt = if (LauncherPrefs.is24HourClock(a)) "HH:mm:ss" else "h:mm:ss a"
        timeClock.format12Hour = fmt
        timeClock.format24Hour = fmt
        sysHud.text = SystemStatusRepository.buildHudLine(a)
        val wifi = SystemStatusRepository.wifiStatus(a)
        wifiChip.text = wifi.name
        wifiChip.alpha = if (wifi.connected) 1f else 0.65f
        SystemStatusRepository.fetchEnvironmentAsync(a) { env ->
            weatherHud.post {
                val summary = env.weatherText
                if (summary.isNullOrBlank()) {
                    weatherHud.visibility = View.GONE
                } else {
                    weatherHud.text = summary
                    weatherHud.visibility = View.VISIBLE
                }
                val aqi = env.aqi
                if (aqi == null) {
                    aqiHud.visibility = View.GONE
                } else {
                    aqiHud.text = "AQI ${aqi.value} ${aqi.label}"
                    aqiHud.setTextColor(aqi.color)
                    aqiHud.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun updateNotificationBadge(count: Int) {
        val safeCount = count.coerceAtLeast(0)
        if (safeCount > 0) {
            menuBadge.text = if (safeCount > 99) "99+" else safeCount.toString()
            menuBadge.visibility = View.VISIBLE
        } else {
            menuBadge.visibility = View.GONE
        }
    }

    fun menuAnchor(): View = moreChip

    private fun move(delta: Int) {
        val next = (idx + delta).coerceIn(0, tiles.lastIndex)
        if (next == idx) return
        idx = next
        arrange(true)
        titleFor(tiles[idx])
    }

    // Place cards on an arc around a centre behind the screen; perspective via scale.
    private fun arrange(animate: Boolean) {
        val on = ring.isFocused
        val r = a.dp(560).toFloat()
        val p = a.dp(950).toFloat()
        cards.forEachIndexed { i, card ->
            val d = i - idx
            val rad = Math.toRadians(d * STEP.toDouble())
            val depth = (r * (1 - cos(rad))).toFloat()
            val proj = p / (p + depth)
            val s = proj * if (d == 0) 1.08f else 0.86f
            val tx = (r * sin(rad)).toFloat() * proj
            val alpha = when (abs(d)) { 0 -> 1f; 1 -> 0.55f; 2 -> 0.22f; else -> 0f }
            val v = card.view
            v.translationZ = -depth
            if (animate) {
                v.animate().translationX(tx).scaleX(s).scaleY(s).rotationY(-d * STEP * 0.9f).alpha(alpha)
                    .setDuration(260).setInterpolator(ease).withLayer().start()
            } else {
                v.animate().cancel()
                v.translationX = tx; v.scaleX = s; v.scaleY = s; v.rotationY = -d * STEP * 0.9f; v.alpha = alpha
            }
            card.tag.animate().alpha(if (d == 0 && on) 1f else 0f).setDuration(200).start()
            card.shine.run(d == 0 && on)
        }
        tiles.getOrNull(idx)?.let {
            val c = host.colour(it)
            cardGlow.set(c, 180)
            floor.set(c, 220)
        }
        cardGlowView.animate().alpha(if (on) 1f else 0.35f).setDuration(180).withLayer().start()
    }

    private fun card(i: Int, t: Tile): Card {
        val c = host.colour(t)
        val shine = Shine()
        val inner = FrameLayout(a).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(withAlpha(c, 0x55), 0xE6060A16.toInt())).apply {
                cornerRadius = a.dp(10).toFloat()
                setStroke(a.dp(1.5f), withAlpha(c, 0xC8))
            }
            clipToOutline = true
            a.dp(3).let { setPadding(it, it, it, it) }
            foreground = shine
            addView(ImageView(a).apply {
                setImageDrawable(t.art)
                scaleType = if (t.crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                if (!t.crop) a.dp(30).let { setPadding(it, it, it, it) }
                if (t.id == ADD_ID) imageTintList = ColorStateList.valueOf(CYAN)
            }, FrameLayout.LayoutParams(-1, -1))
        }
        val tag = TextView(a).apply {
            text = "%02d // %s".format(i + 1, t.port ?: if (t.id == ADD_ID) "NEW" else "APP")
            typeface = mono
            textSize = 9f
            letterSpacing = 0.25f
            setTextColor(blend(c, Color.WHITE, 0.4f))
            translationY = -a.dp(18).toFloat()
            alpha = 0f
        }
        val view = FrameLayout(a).apply {
            clipChildren = false
            outlineProvider = null
            cameraDistance = 12000 * a.resources.displayMetrics.density
            addView(inner, FrameLayout.LayoutParams(-1, -1))
            addView(tag, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        }
        return Card(view, tag, shine)
    }

    private fun titleFor(t: Tile) {
        val sub = when {
            t.id == ADD_ID -> t.subtitle
            t.port != null -> "${t.port} · OK to switch"
            else -> a.getString(R.string.holo_launch)
        }
        show(t.label, sub, host.colour(t))
    }

    private fun show(name: String, sub: String, colour: Int) {
        val text = name.uppercase()
        if (title.text != text) {
            title.text = text
            title.alpha = 0f
            title.translationY = a.dp(14).toFloat()
            title.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(ease).withLayer().start()
        }
        title.setShadowLayer(a.dp(6).toFloat(), 0f, 0f, withAlpha(colour, 0xCC))
        hint.text = "▸ ${sub.uppercase()} ◂"
        tint.set(colour, 180)
    }

    private fun chip(v: TextView, icon: Int, accent: Int, name: String, sub: () -> String, onClick: () -> Unit) {
        val cut = a.dp(7).toFloat()
        val line = a.dp(1).toFloat()
        v.typeface = mono
        v.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), CutCorner(accent, accent, cut, line))
            addState(intArrayOf(), CutCorner(0x660A1E32, withAlpha(accent, 0x70), cut, line))
        }
        val fg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(if (accent == PS_BLUE) Color.WHITE else 0xFF02121C.toInt(), blend(accent, Color.WHITE, 0.35f)),
        )
        v.setTextColor(fg)
        a.getDrawable(icon)!!.mutate().let {
            it.setBounds(0, 0, a.dp(14), a.dp(14))
            v.setCompoundDrawablesRelative(it, null, null, null)
        }
        v.compoundDrawableTintList = fg
        v.nextFocusUpId = R.id.holo_ring
        v.setOnClickListener { onClick() }
        v.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            val lift = if (focused) -a.dp(3).toFloat() else 0f
            v.animate().translationY(lift).setDuration(200).setInterpolator(ease).start()
            if (v === moreChip) {
                menuBadge.animate().translationY(lift).setDuration(200).setInterpolator(ease).start()
            }
            if (focused) show(name, sub(), accent)
        }
    }

    private fun launch(t: Tile) {
        host.open(t)
    }

    private fun blend(c: Int, with: Int, t: Float) = Color.rgb(
        (Color.red(c) * (1 - t) + Color.red(with) * t).toInt(),
        (Color.green(c) * (1 - t) + Color.green(with) * t).toInt(),
        (Color.blue(c) * (1 - t) + Color.blue(with) * t).toInt(),
    )

    private companion object {
        const val ADD_ID = "add"
        const val STEP = 28f
        const val HUD_REFRESH_MS = 5_000L
        val CYAN = 0xFF7FE3FF.toInt()
        val PS_BLUE = 0xFF0A84FF.toInt()
    }
}
