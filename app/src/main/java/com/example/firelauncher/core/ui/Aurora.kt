/*
 * Adapted from Unbloat-Your-TV (Lite Home) — Aurora.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.core.ui

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos

/**
 * Liquid Glass background: four drifting colour blobs drawn on the CPU into a 192x108 bitmap at ~15 fps,
 * stretched to full screen as one opaque quad. Soft gradients survive the upscale; the GPU barely notices.
 */
class Aurora(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private class Blob(
        var colour: Int, val alpha: Int, val x: Float, val y: Float,
        val dx: Float, val dy: Float, val scale: Float, val periodMs: Long,
    )

    private val bmp = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bmp)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = Rect()
    private val argb = ArgbEvaluator()
    private val blobs = listOf(
        Blob(0xFFFF1F3D.toInt(), 0xA6, 0.18f, 0.19f, 0.20f, 0.18f, 1.2f, 22_000),
        Blob(0xFF6A2CFF.toInt(), 0x99, 0.87f, 0.28f, -0.22f, 0.24f, 0.85f, 26_000),
        Blob(0xFF00B8FF.toInt(), 0x80, 0.52f, 1.05f, 0.20f, -0.18f, 1.2f, 30_000),
        Blob(0xFFFF2FA0.toInt(), 0x66, 0.64f, 1.00f, -0.22f, -0.24f, 0.85f, 24_000),
    )
    private var from = blobs[0].colour
    private var to = from
    private var fadeStart = 0L
    private var running = false
    private var lastPoke = 0L

    fun setAccent(c: Int) {
        if (c == to) return
        from = blobs[0].colour
        to = c
        fadeStart = SystemClock.uptimeMillis()
        poke()
    }

    fun poke() {
        lastPoke = SystemClock.uptimeMillis()
        if (!running) {
            running = true
            if (isAttachedToWindow) invalidate() else post { if (running) invalidate() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // If poke() was called before we were attached (e.g. during GlassUi init),
        // kick off the draw loop now.
        if (running) post { if (running) invalidate() }
    }

    fun pause() { running = false }

    private fun paintFrame(now: Long) {
        val f = ((now - fadeStart) / FADE_MS.toFloat()).coerceIn(0f, 1f)
        blobs[0].colour = argb.evaluate(f, from, to) as Int
        canvas.drawColor(BG)
        for (b in blobs) {
            val p = ((1 - cos(2 * PI * (now % b.periodMs) / b.periodMs)) / 2).toFloat()
            val cx = (b.x + b.dx * p) * BW
            val cy = (b.y + b.dy * p) * BH
            val r = 0.30f * BW * (1 + (b.scale - 1) * p)
            paint.shader = RadialGradient(cx, cy, r, withAlpha(b.colour, b.alpha), withAlpha(b.colour, 0), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, paint)
        }
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        paintFrame(now)
        dst.set(0, 0, width, height)
        c.drawBitmap(bmp, null, dst, blit)
        if (running && now - lastPoke < IDLE_MS) postInvalidateDelayed(FRAME_MS) else running = false
    }

    private companion object {
        const val BW = 192
        const val BH = 108
        const val BG = 0xFF07070D.toInt()
        const val FRAME_MS = 66L
        const val FADE_MS = 1100L
        const val IDLE_MS = 30_000L
    }
}
