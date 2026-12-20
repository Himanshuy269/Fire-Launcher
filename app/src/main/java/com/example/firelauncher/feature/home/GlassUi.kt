/*
 * Adapted from Unbloat-Your-TV (Lite Home) — GlassUi.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.feature.home

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import com.example.firelauncher.R
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.LauncherPrefs
import com.example.firelauncher.core.data.SystemStatusRepository
import com.example.firelauncher.core.model.Tile
import com.example.firelauncher.core.ui.Aurora
import com.example.firelauncher.core.ui.Shine
import com.example.firelauncher.core.ui.dp
import com.example.firelauncher.core.ui.ease
import com.example.firelauncher.core.ui.holdOk
import java.util.Calendar
import kotlin.math.abs

/** Calm and spatial: big thin clock over drifting colour, glass cards, magnifying dock. */
class GlassUi(private val host: HomeHost, private val root: FrameLayout) : HomeUi {
    private val a = host.activity

    init { a.layoutInflater.inflate(R.layout.glass, root, true) }

    private val scene: FrameLayout = root.findViewById(R.id.glass_scene)
    private val dock: LinearLayout = root.findViewById(R.id.glass_dock)
    private val label: TextView = root.findViewById(R.id.glass_label)
    private val ps5Card: View = root.findViewById(R.id.glass_ps5)
    private val zoom: ImageView = root.findViewById(R.id.glass_zoom)
    private val aurora: Aurora = root.findViewById(R.id.glass_aurora)
    private val timeClock: TextClock = root.findViewById(R.id.glass_time)
    private val weatherText: TextView = root.findViewById(R.id.glass_weather)
    private val aqiText: TextView = root.findViewById(R.id.glass_aqi)
    private val wifiBtn: View = root.findViewById(R.id.glass_wifi_btn)
    private val wifiIcon: ImageView = root.findViewById(R.id.glass_wifi_icon)
    private val wifiName: TextView = root.findViewById(R.id.glass_wifi_name)
    private var slots = listOf<View>()
    private var menuBadge: TextView? = null
    private var notificationCount = 0
    private var launching = false

    init {
        scene.cameraDistance = 20000 * a.resources.displayMetrics.density

        card(ps5Card, PS_BLUE, 0f) { host.openPs5() }
        wifiBtn.setOnClickListener { AppRepository.openWifiSettings(a) }
        wifiBtn.onFocusChangeListener = View.OnFocusChangeListener { v, focused ->
            val s = if (focused) 1.08f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(200).setInterpolator(ease).withLayer().start()
            if (focused) {
                aurora.setAccent(0xFF7FE3FF.toInt())
                tilt(1f, up = false)
            }
        }
    }

    override fun render(focus: Int) {
        dock.removeAllViews()
        menuBadge = null
        val apps = host.favs + listOfNotNull(host.addTile().takeIf { host.favs.size < AppRepository.MAX_FAVS })
        val menu = Tile(SYS_MENU, a.getString(R.string.menu_hint), "", a.getDrawable(R.drawable.ic_grid)!!, false)
        slots = apps.mapIndexed { i, t -> slot(t, i) } + separator() + slot(menu, -1)
        slots.forEach(dock::addView)
        applyNotificationBadge()

        ps5Card.visibility = if (host.ps5 != null) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.glass_ps5_sub).text = a.getString(R.string.ps5_ready, host.ps5?.port ?: "")
        slots.forEach { it.nextFocusUpId = if (host.ps5 != null) R.id.glass_ps5 else it.id }
        slots.lastOrNull()?.nextFocusRightId = R.id.glass_wifi_btn
        wifiBtn.nextFocusLeftId = slots.lastOrNull()?.id ?: R.id.glass_wifi_btn
        wifiBtn.nextFocusUpId = if (host.ps5 != null) R.id.glass_ps5 else R.id.glass_wifi_btn
        ps5Card.nextFocusDownId = slots.first().id
        if (focus >= 0) slots[focus.coerceIn(0, apps.lastIndex)].requestFocus() else magnify()
    }

    override fun focusHome() {
        slots.firstOrNull()?.requestFocus()
    }

    override fun start() {
        aurora.poke()
        refreshStatus()
    }

    override fun stop() {
        aurora.pause()
        if (launching) {
            launching = false
            zoom.animate().cancel()
            zoom.visibility = View.GONE
        }
    }

    override fun poke() = aurora.poke()

    override fun refreshStatus() {
        val fmt = if (LauncherPrefs.is24HourClock(a)) "HH:mm:ss" else "h:mm:ss a"
        timeClock.format12Hour = fmt
        timeClock.format24Hour = fmt
        val wifi = SystemStatusRepository.wifiStatus(a)
        wifiName.text = wifi.name
        wifiIcon.alpha = if (wifi.connected) 1f else 0.5f
        wifiName.alpha = if (wifi.connected) 1f else 0.65f
        SystemStatusRepository.fetchEnvironmentAsync(a) { env ->
            weatherText.post {
                val summary = env.weatherText
                if (summary.isNullOrBlank()) {
                    weatherText.visibility = View.GONE
                } else {
                    weatherText.text = summary
                    weatherText.visibility = View.VISIBLE
                }
                val aqi = env.aqi
                if (aqi == null) {
                    aqiText.visibility = View.GONE
                } else {
                    aqiText.text = "AQI ${aqi.value} · ${aqi.label}"
                    aqiText.setTextColor(aqi.color)
                    aqiText.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun updateNotificationBadge(count: Int) {
        notificationCount = count.coerceAtLeast(0)
        applyNotificationBadge()
    }

    fun menuAnchor(): View = slots.lastOrNull() ?: dock

    override fun resume() {
        refreshStatus()
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        root.findViewById<TextView>(R.id.glass_greet).setText(when (h) {
            in 5..11 -> R.string.morning
            in 12..16 -> R.string.afternoon
            in 17..21 -> R.string.evening
            else -> R.string.night
        })
        if (launching) {
            launching = false
            zoom.visibility = View.GONE
        }
        if (slots.none { it.isFocused } && !ps5Card.isFocused && !wifiBtn.isFocused) {
            focusHome()
        }
    }

    // Dock

    private fun slot(t: Tile, fav: Int): View {
        val system = fav < 0 || t.id == ADD_ID
        val c = if (system) NEUTRAL else host.colour(t)
        val icon = ImageView(a).apply {
            setImageDrawable(bake(t, system, c))
            scaleType = ImageView.ScaleType.FIT_XY
            pivotX = a.dp(32).toFloat()
            pivotY = a.dp(64).toFloat()
        }
        return FrameLayout(a).apply {
            id = View.generateViewId()
            layoutParams = LinearLayout.LayoutParams(a.dp(SLOT_W), a.dp(64))
            clipChildren = false
            isFocusable = true
            contentDescription = t.label
            addView(icon, FrameLayout.LayoutParams(a.dp(64), a.dp(64), Gravity.CENTER))
            if (t.id == SYS_MENU) {
                val badge = TextView(a).apply {
                    setBackgroundResource(R.drawable.badge_notification_yellow)
                    setTextColor(0xFF111318.toInt())
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    minWidth = a.dp(20)
                    includeFontPadding = false
                    setPadding(a.dp(5), 0, a.dp(5), 0)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    visibility = View.GONE
                }
                addView(
                    badge,
                    FrameLayout.LayoutParams(-2, a.dp(20), Gravity.TOP or Gravity.END).apply {
                        topMargin = -a.dp(4)
                        marginEnd = a.dp(2)
                    },
                )
                menuBadge = badge
            }
            setOnClickListener {
                when (t.id) {
                    SYS_MENU -> host.moreMenu(this)
                    else -> host.open(t)
                }
            }
            if (fav >= 0 && t.id != ADD_ID) {
                setOnLongClickListener {
                    host.favouriteMenu(this, fav, this)
                    true
                }
            }
            val hold = if (fav >= 0 && t.id != ADD_ID) holdOk { host.favouriteMenu(this, fav, this) } else null
            setOnKeyListener { v, code, e ->
                if (code == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_DOWN) {
                    if (fav >= 0 && t.id != ADD_ID) host.favouriteMenu(this, fav, this) else host.moreMenu(this)
                    true
                } else {
                    hold?.onKey(v, code, e) ?: false
                }
            }
            onFocusChangeListener = View.OnFocusChangeListener { v, focused ->
                if (focused) {
                    showLabel(v, t.label)
                    aurora.setAccent(c)
                    val i = slots.indexOf(v)
                    tilt((i - (slots.size - 1) / 2f) / ((slots.size - 1) / 2f), up = false)
                }
                magnify()
            }
        }
    }

    private fun separator() = View(a).apply {
        setBackgroundColor(0x40FFFFFF)
        layoutParams = LinearLayout.LayoutParams(a.dp(1), a.dp(46)).apply {
            marginStart = a.dp(8); marginEnd = a.dp(8); bottomMargin = a.dp(9)
        }
    }

    // Focused icon 1.4x, neighbours 1.12x; everything returns to 1x when the dock loses focus.
    private fun magnify() {
        val fi = slots.indexOfFirst { it.isFocused }
        slots.forEachIndexed { i, s ->
            val frame = s as? FrameLayout ?: return@forEachIndexed
            val icon = frame.getChildAt(0) ?: return@forEachIndexed
            val d = if (fi < 0) 9 else abs(i - fi)
            val sc = when (d) { 0 -> 1.4f; 1 -> 1.12f; else -> 1f }
            val ty = when (d) { 0 -> -a.dp(14); 1 -> -a.dp(4); else -> 0 }.toFloat()
            icon.animate().scaleX(sc).scaleY(sc).translationY(ty).setDuration(220).setInterpolator(ease).withLayer().start()
            if (frame.childCount > 1) {
                val badge = frame.getChildAt(1)
                val bty = when (d) { 0 -> -a.dp(20); 1 -> -a.dp(5); else -> 0 }.toFloat()
                val btx = when (d) { 0 -> a.dp(8); else -> 0 }.toFloat()
                badge.animate().translationX(btx).translationY(bty).setDuration(220).setInterpolator(ease).withLayer().start()
            }
        }
        if (fi < 0) label.animate().alpha(0f).setDuration(160).start()
    }

    private fun applyNotificationBadge() {
        val badge = menuBadge ?: return
        if (notificationCount > 0) {
            badge.text = if (notificationCount > 99) "99+" else notificationCount.toString()
            badge.visibility = View.VISIBLE
        } else {
            badge.visibility = View.GONE
        }
    }

    private fun showLabel(slot: View, text: String) {
        label.text = text
        label.post {
            label.translationX = dock.left + slot.left + slot.width / 2f - label.width / 2f
            label.translationY = a.dp(6).toFloat()
            label.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(ease).withLayer().start()
        }
    }

    // Glass cards and scene tilt

    private fun card(v: View, colour: Int, pos: Float, onClick: () -> Unit) {
        val shine = Shine()
        v.foreground = shine
        v.clipToOutline = true
        v.setOnClickListener { onClick() }
        v.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            val s = if (focused) 1.05f else 1f
            v.animate().scaleX(s).scaleY(s).translationY(if (focused) -a.dp(5).toFloat() else 0f)
                .setDuration(220).setInterpolator(ease).withLayer().start()
            shine.run(focused)
            if (focused) {
                aurora.setAccent(colour)
                tilt(pos, up = true)
            }
        }
    }

    private fun tilt(pos: Float, up: Boolean) {
        scene.animate().rotationY(pos * 2.5f).rotationX(if (up) 1.5f else -1f)
            .setDuration(450).setInterpolator(ease).withLayer().start()
    }

    // Launch: the icon's rounded square grows to fill the screen, then the app opens.
    private fun zoomFrom(src: View, bg: Drawable, img: Drawable?, then: () -> Unit) {
        if (launching) return
        launching = true
        val loc = IntArray(2).also(src::getLocationInWindow)
        val origin = IntArray(2).also(root::getLocationInWindow)
        val x0 = loc[0] - origin[0]
        val y0 = loc[1] - origin[1]
        val w0 = (src.width * src.scaleX).toInt()
        val h0 = (src.height * src.scaleY).toInt()
        val r0 = a.dp(17).toFloat()
        (bg as? GradientDrawable)?.cornerRadius = r0
        zoom.background = bg
        zoom.setImageDrawable(img)
        zoom.imageTintList = if (img != null && src !is ImageView) ColorStateList.valueOf(Color.WHITE) else null
        zoom.scaleType = ImageView.ScaleType.FIT_CENTER
        a.dp(12).let { zoom.setPadding(it, it, it, it) }
        zoom.alpha = 1f
        zoom.visibility = View.VISIBLE
        zoom.bringToFront()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 430
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                val l = (x0 * (1 - f)).toInt()
                val t = (y0 * (1 - f)).toInt()
                val r = (x0 + w0 + (root.width - x0 - w0) * f).toInt()
                val b = (y0 + h0 + (root.height - y0 - h0) * f).toInt()
                zoom.layout(l, t, r, b)
                (bg as? GradientDrawable)?.cornerRadius = r0 * (1 - f)
            }
            start()
        }
        zoom.postDelayed({
            then()
            zoom.postDelayed({
                launching = false
                zoom.visibility = View.GONE
            }, 400)
        }, 380)
    }

    // Drawables

    // Adaptive icons draw as masked paths, which low-end GPUs redraw slowly every frame; flatten once at magnified size.
    private fun bake(t: Tile, system: Boolean, c: Int): Drawable {
        val px = (a.dp(64) * 1.4f).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val r = px * 17f / 64
        cv.clipPath(Path().apply { addRoundRect(0f, 0f, px.toFloat(), px.toFloat(), r, r, Path.Direction.CW) })
        (if (system) glassSquare() else iconBg(c)).apply { setBounds(0, 0, px, px); draw(cv) }
        val icon = t.icon.constantState?.newDrawable(a.resources)?.mutate() ?: t.icon
        val pad = if (system) px * 19 / 64 else 0
        if (system) icon.setTint(Color.WHITE)
        icon.setBounds(pad, pad, px - pad, px - pad)
        icon.draw(cv)
        return BitmapDrawable(a.resources, bmp)
    }

    private fun iconBg(c: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(shade(c, 1.15f), shade(c, 0.55f))).apply {
        cornerRadius = a.dp(17).toFloat()
    }

    private fun glassSquare() = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x3DFFFFFF, 0x14FFFFFF)).apply {
        cornerRadius = a.dp(17).toFloat()
        setStroke(a.dp(1), 0x40FFFFFF)
    }

    private fun orb(c1: Int, c2: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2))

    private fun shade(c: Int, k: Float) = Color.rgb(
        (Color.red(c) * k).toInt().coerceAtMost(255),
        (Color.green(c) * k).toInt().coerceAtMost(255),
        (Color.blue(c) * k).toInt().coerceAtMost(255),
    )

    private companion object {
        const val ADD_ID = "add"
        const val SYS_MENU = "sys:menu"
        const val SLOT_W = 80
        val PS_BLUE = 0xFF0A84FF.toInt()
        val NEUTRAL = 0xFF8C9BB8.toInt()
    }
}
