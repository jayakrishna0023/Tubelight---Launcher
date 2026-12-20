package com.nimbus.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.dp
import kotlin.math.abs

/** iOS page dots inside a subtle glass pill. Tapping it opens Spotlight (iOS 16+ behaviour). */
class PageIndicator(context: Context) : View(context) {
    var count = 1
        set(v) { field = v; invalidate() }
    var position = 0f
        set(v) { field = v; invalidate() }
    var showSearch = true

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()

    init { Glass.register(this) }

    override fun onDraw(canvas: Canvas) {
        val searchW = if (showSearch) 18f.dp else 0f
        // Many pages: the dots move closer together instead of running off the screen
        val room = (width - 60f.dp - searchW).coerceAtLeast(0f)
        val gap = if (count > 1) minOf(15f.dp, room / (count - 1)) else 0f
        val r = if (count > 1) minOf(3.6f.dp, gap * 0.36f) else 3.6f.dp
        val total = (count - 1) * gap + searchW
        val pillW = total + 26f.dp
        val pillH = minOf(24f.dp, height.toFloat())
        val cx = width / 2f
        val cy = height / 2f
        Glass.draw(canvas, this, cx - pillW / 2, cy - pillH / 2, cx + pillW / 2, cy + pillH / 2, pillH / 2, Glass.Kind.PILL)
        var x = cx - total / 2
        if (showSearch) {
            canvas.save()
            val s = 12f.dp
            canvas.translate(x - s / 2, cy - s / 2)
            canvas.scale(s / 24f, s / 24f)
            paint.color = Glass.contentColor
            paint.alpha = 220
            Glyphs.draw(canvas, Glyph.SEARCH, paint, 2.8f)
            canvas.restore()
            x += searchW
        }
        for (i in 0 until count) {
            val d = abs(position - i).coerceAtMost(1f)
            paint.color = Glass.contentColor
            paint.alpha = (255 * (1f - 0.62f * d)).toInt()
            canvas.drawCircle(x + i * gap, cy, r, paint)
        }
    }
}
