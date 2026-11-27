package com.nimbus.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import com.nimbus.launcher.util.dp
import kotlin.math.max

/**
 * Old-TV screen-off: the screen folds into a bright horizontal line, the line shrinks to a dot and
 * the dot fades, then the phone locks. About 0.4 s, drawn with a few rects (no bitmaps, no layers).
 */
class ScreenOffView(context: Context) : View(context) {
    private var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init { isClickable = true }

    fun play(end: () -> Unit) {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { end() }
            })
            start()
        }
    }

    private fun ease(x: Float) = x * x * (3 - 2 * x)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val e1 = ease((t / 0.5f).coerceIn(0f, 1f))           // fold to a line
        val e2 = ease(((t - 0.5f) / 0.32f).coerceIn(0f, 1f)) // line to a dot
        val e3 = ((t - 0.82f) / 0.18f).coerceIn(0f, 1f)      // dot fades
        val bandH = max(h * (1f - e1), 3f.dp)
        val bandW = max(w * (1f - e2), 6f.dp)
        val cx = w / 2; val cy = h / 2
        val top = cy - bandH / 2; val bot = cy + bandH / 2
        val left = cx - bandW / 2; val right = cx + bandW / 2
        p.color = Color.BLACK
        c.drawRect(0f, 0f, w, top, p)
        c.drawRect(0f, bot, w, h, p)
        c.drawRect(0f, top, left, bot, p)
        c.drawRect(right, top, w, bot, p)
        // The picture brightens as it folds, then becomes a white line and dot
        p.color = Color.WHITE
        p.alpha = (255 * (0.08f + 0.92f * e1) * (1f - e3)).toInt()
        c.drawRoundRect(left, top, right, bot, bandH / 2, bandH / 2, p)
        if (e3 > 0f) {
            p.color = Color.BLACK; p.alpha = (255 * e3).toInt()
            c.drawRect(left, top, right, bot, p)
        }
    }
}
