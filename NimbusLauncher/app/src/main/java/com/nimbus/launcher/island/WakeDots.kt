package com.nimbus.launcher.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Nothing-style wake animation: when the screen turns on, a ring of glowing dots ripples out from
 * the front camera across a dot grid and fades (about 0.9 s). Drawn in a window that ignores
 * touches, so you can unlock straight away.
 */
class WakeDots(private val ctx: Context, private val cx: Float, private val cy: Float, private val overlay: Boolean = false) : View(ctx) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private val step = 22f * ctx.resources.displayMetrics.density
    private val dot = 2.4f * ctx.resources.displayMetrics.density

    fun play() {
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            if (overlay) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; title = "TubelightWake" }
        try { wm.addView(this, lp) } catch (e: Exception) { return }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900; interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { try { wm.removeView(this@WakeDots) } catch (_: Exception) {} }
            })
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val maxR = hypot(maxOf(cx, w - cx), maxOf(cy, h - cy))
        val r = maxR * t
        val band = step * 3.2f
        val fade = if (t > 0.7f) (1f - t) / 0.3f else 1f
        var y = (cy % step)
        while (y < h) {
            var x = (cx % step)
            while (x < w) {
                val d = abs(hypot(x - cx, y - cy) - r)
                if (d < band) {
                    val a = (1f - d / band) * fade
                    p.color = ((a * 230).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
                    c.drawCircle(x, y, dot * (0.6f + 0.6f * (1f - d / band)), p)
                }
                x += step
            }
            y += step
        }
    }
}
