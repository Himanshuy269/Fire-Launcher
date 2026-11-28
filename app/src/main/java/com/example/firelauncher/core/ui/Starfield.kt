/*
 * Adapted from Unbloat-Your-TV (Lite Home) — Starfield.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.core.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.random.Random

/** Holo Ring starfield: ~170 points flying at the camera. Sleeps after [IDLE_MS] without input. */
class Starfield(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val n = 170
    private val x = FloatArray(n)
    private val y = FloatArray(n)
    private val z = FloatArray(n)
    private val near = FloatArray(n * 2)
    private val mid = FloatArray(n * 2)
    private val far = FloatArray(n * 2)
    private val streaks = FloatArray(n * 4)
    private val nearPaint = Paint().apply { color = 0xFFDDF2FF.toInt(); strokeWidth = 3.2f }
    private val midPaint = Paint().apply { color = 0xB4BEE6FF.toInt(); strokeWidth = 2.2f }
    private val farPaint = Paint().apply { color = 0x6EBEE6FF; strokeWidth = 1.6f }
    private val streakPaint = Paint().apply { color = 0xCCCFEBFF.toInt(); strokeWidth = 2.4f }
    private var speed = BASE
    private var target = BASE
    private var running = false
    private var lastPoke = 0L

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        for (i in 0 until n) seed(i, Random.nextFloat() * w)
    }

    private fun seed(i: Int, depth: Float) {
        x[i] = (Random.nextFloat() - 0.5f) * width * 2
        y[i] = (Random.nextFloat() - 0.5f) * height * 2
        z[i] = depth.coerceAtLeast(1f)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(BG)
        if (width == 0) return
        speed += (target - speed) * 0.1f
        val w = width.toFloat()
        val focal = w * 0.26f
        val cx = w / 2
        val cy = height * 0.43f
        var nn = 0; var nm = 0; var nf = 0; var ns = 0
        val warp = speed > BASE * 4
        for (i in 0 until n) {
            val k0 = focal / z[i]
            val px0 = x[i] * k0 + cx
            val py0 = y[i] * k0 + cy
            z[i] -= speed
            if (z[i] < 1f) { seed(i, w); continue }
            val k = focal / z[i]
            val px = x[i] * k + cx
            val py = y[i] * k + cy
            if (warp) {
                streaks[ns++] = px0; streaks[ns++] = py0; streaks[ns++] = px; streaks[ns++] = py
            } else when {
                z[i] < w / 3 -> { near[nn++] = px; near[nn++] = py }
                z[i] < w * 2 / 3 -> { mid[nm++] = px; mid[nm++] = py }
                else -> { far[nf++] = px; far[nf++] = py }
            }
        }
        if (ns > 0) c.drawLines(streaks, 0, ns, streakPaint)
        c.drawPoints(far, 0, nf, farPaint)
        c.drawPoints(mid, 0, nm, midPaint)
        c.drawPoints(near, 0, nn, nearPaint)

        val awake = SystemClock.uptimeMillis() - lastPoke < IDLE_MS || speed > BASE * 1.05f
        if (running && awake) postInvalidateDelayed(if (warp) 16 else 45) else running = false
    }

    /** Wake the animation (called on any remote key). */
    fun poke() {
        lastPoke = SystemClock.uptimeMillis()
        if (!running) {
            running = true
            if (isAttachedToWindow) invalidate() else post { if (running) invalidate() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (running) post { if (running) invalidate() }
    }

    fun pause() { running = false }

    fun warp() {
        target = BASE * 22
        poke()
        postDelayed({ target = BASE }, 650)
    }

    fun calm() { target = BASE; speed = BASE }

    private companion object {
        const val BG = 0xFF02040B.toInt()
        const val BASE = 3.2f
        const val IDLE_MS = 6_000L
    }
}
