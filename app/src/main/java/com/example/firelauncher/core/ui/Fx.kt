/*
 * Adapted from Unbloat-Your-TV (Lite Home) — Fx.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.core.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.Point
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.TransitionDrawable
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextClock

/** Small shared helpers for both looks and overlays. */

val ease = DecelerateInterpolator(1.6f)

fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()

fun Context.displayBounds(wm: WindowManager = getSystemService(WindowManager::class.java)): Pair<Int, Int> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = wm.maximumWindowMetrics.bounds
        if (bounds.width() > 0 && bounds.height() > 0) return bounds.width() to bounds.height()
    }
    @Suppress("DEPRECATION")
    val size = Point()
    @Suppress("DEPRECATION")
    wm.defaultDisplay?.getRealSize(size)
    if (size.x > 0 && size.y > 0) return size.x to size.y
    val dm = resources.displayMetrics
    return dm.widthPixels to dm.heightPixels
}

fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/** Applies the 24-hour (`HH:mm`) or 12-hour (`h:mm a`) pattern without seconds. */
fun TextClock.applyClockFormat(use24Hour: Boolean) {
    val pattern = if (use24Hour) "HH:mm" else "h:mm a"
    format12Hour = pattern
    format24Hour = pattern
}

// Hold OK = repeated key-downs; fire once and swallow the key-up so it doesn't also click.
fun holdOk(cb: () -> Unit): View.OnKeyListener {
    var held = false
    return View.OnKeyListener { v, code, e ->
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return@OnKeyListener false
        when {
            e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 -> { held = false; false }
            e.action == KeyEvent.ACTION_DOWN -> {
                if (!held) { held = true; v.isPressed = false; cb() }
                true
            }
            else -> held
        }
    }
}

object Fonts {
    private val cache = HashMap<String, Typeface>()

    fun orbitron(ctx: Context, weight: Int): Typeface = cache.getOrPut("o$weight") {
        Typeface.Builder(ctx.assets, "fonts/Orbitron.ttf").setFontVariationSettings("'wght' $weight").build()
    }

    fun mono(ctx: Context): Typeface = cache.getOrPut("mono") {
        Typeface.createFromAsset(ctx.assets, "fonts/ShareTechMono.ttf")
    }
}

/** Crossfading radial glow on an ImageView; one cached drawable per colour. */
class Glow(
    private val view: ImageView,
    private val cx: Float,
    private val cy: Float,
    private val radiusPx: Float,
    private val alpha: Int,
) {
    private val cache = HashMap<Int, Drawable>()
    private var current: Drawable? = null

    fun set(colour: Int, ms: Int = 700) {
        val next = cache.getOrPut(colour) {
            GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                colors = intArrayOf(withAlpha(colour, alpha), withAlpha(colour, 0))
                setGradientCenter(cx, cy)
                gradientRadius = radiusPx
            }
        }
        if (next === current) return
        val from = current ?: ColorDrawable(Color.TRANSPARENT)
        current = next
        view.setImageDrawable(TransitionDrawable(arrayOf(from, next)).apply {
            isCrossFadeEnabled = true
            startTransition(ms)
        })
    }
}

/** A diagonal light sweep, used as a view foreground; plays one smooth sweep on focus without saturating 60fps. */
class Shine : Drawable() {
    private val paint = Paint()
    private val m = Matrix()
    private var phase = -1f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatCount = 0
        addUpdateListener { phase = it.animatedValue as Float; invalidateSelf() }
    }

    fun run(on: Boolean) {
        if (on && !anim.isStarted) anim.start()
        if (!on && anim.isStarted) { anim.cancel(); phase = -1f; invalidateSelf() }
    }

    override fun onBoundsChange(b: Rect) {
        val band = b.width() * 0.35f
        paint.shader = LinearGradient(0f, 0f, band, 0f, intArrayOf(0, 0x4DFFFFFF, 0), null, Shader.TileMode.CLAMP)
    }

    override fun draw(c: Canvas) {
        val p = phase / 0.6f
        if (phase < 0 || p > 1f) return
        val b = bounds
        val band = b.width() * 0.35f
        m.setTranslate(-band * 2 + (b.width() + band * 3) * p, 0f)
        m.postSkew(-0.33f, 0f, 0f, b.exactCenterY())
        paint.shader.setLocalMatrix(m)
        c.drawRect(b, paint)
    }

    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Drawable") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Rectangle with two cut (chamfered) corners, HUD style. */
class CutCorner(private val fill: Int, private val stroke: Int, private val cut: Float, private val strokeW: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onBoundsChange(b: Rect) {
        val h = strokeW / 2
        val l = b.left + h; val t = b.top + h; val r = b.right - h; val btm = b.bottom - h
        path.reset()
        path.moveTo(l + cut, t); path.lineTo(r, t); path.lineTo(r, btm - cut)
        path.lineTo(r - cut, btm); path.lineTo(l, btm); path.lineTo(l, t + cut); path.close()
    }

    override fun draw(c: Canvas) {
        paint.style = Paint.Style.FILL; paint.color = fill; c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = strokeW; paint.color = stroke; c.drawPath(path, paint)
    }

    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Drawable") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Tiled bitmaps drawn once and cached. */
object Textures {
    private var cachedScanlines: Drawable? = null

    fun scanlines(ctx: Context): Drawable = cachedScanlines ?: tile(
        ctx.applicationContext,
        Bitmap.createBitmap(1, 5, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, 0x0EFFFFFF)
            setPixel(0, 1, 0x0EFFFFFF)
        },
    ).also { cachedScanlines = it }

    private fun tile(ctx: Context, b: Bitmap) = BitmapDrawable(ctx.resources, b).apply {
        setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
}
