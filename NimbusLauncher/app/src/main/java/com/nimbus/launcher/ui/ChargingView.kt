package com.nimbus.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp

/**
 * iPhone-style charging animation on the Home Screen when you plug in: a glowing ring fills up to
 * your battery level with a bolt and the percentage, then fades away (about 2 s, tap to skip).
 */
class ChargingView(context: Context, private val level: Int) : View(context) {
    private var t = 0f
    private var fade = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private var done: (() -> Unit)? = null
    private var anim: ValueAnimator? = null

    init { isClickable = true }

    fun play(end: () -> Unit) {
        done = end
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2200; interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                fade = if (t < 0.12f) t / 0.12f else if (t > 0.82f) (1f - t) / 0.18f else 1f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { done?.invoke(); done = null } })
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) anim?.end()
        return true
    }

    private fun a(c: Int, f: Float = 1f) = (c and 0x00FFFFFF) or (((Color.alpha(c) * fade * f).toInt().coerceIn(0, 255)) shl 24)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h * 0.45f
        val r = minOf(w, h) * 0.24f
        p.style = Paint.Style.FILL
        p.color = a(0xB3000000.toInt()); c.drawRect(0f, 0f, w, h, p)
        val green = if (level <= 20) 0xFFFF9F0A.toInt() else 0xFF30D158.toInt()
        // soft glow that breathes
        val glow = 0.5f + 0.5f * kotlin.math.sin(t * 6f).toFloat()
        p.color = a(green, 0.16f + 0.1f * glow); c.drawCircle(cx, cy, r * 1.25f, p)
        // track + fill
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 14f.dp
        p.color = a(0x33FFFFFF); c.drawCircle(cx, cy, r, p)
        val fill = (minOf(1f, t / 0.55f)).let { x -> 1f - (1f - x) * (1f - x) } * (level / 100f)
        p.color = a(green)
        rf.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rf, -90f, 360f * fill.coerceAtLeast(0.01f), false, p)
        p.style = Paint.Style.FILL
        // bolt
        c.save(); val s = r * 0.62f; c.translate(cx - s / 2, cy - s / 2 - r * 0.12f); c.scale(s / 24f, s / 24f)
        p.color = a(Color.WHITE); Glyphs.draw(c, Glyph.BOLT, p, 2f); c.restore()
        p.color = a(Color.WHITE); p.textAlign = Paint.Align.CENTER; p.typeface = Fonts.bold; p.textSize = 30f.sp
        c.drawText("${(level * minOf(1f, t / 0.55f)).toInt()}%", cx, cy + r * 0.5f, p)
        p.typeface = Fonts.medium; p.textSize = 16f.sp; p.color = a(0xCCFFFFFF.toInt())
        c.drawText("Charging", cx, cy + r + 44f.dp, p)
    }
}
