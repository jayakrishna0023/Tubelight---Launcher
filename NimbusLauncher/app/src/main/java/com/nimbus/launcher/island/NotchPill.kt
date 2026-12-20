package com.nimbus.launcher.island

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.dp
import kotlin.math.PI
import kotlin.math.sin

/** Heights of the little music bars, 0.2 to 1 of their space. */
internal object NotchBars {
    const val COUNT = 4
    private val SPEED = floatArrayOf(2.1f, 2.9f, 2.5f, 3.3f)

    fun level(bar: Int, timeMs: Long): Float {
        val t = (timeMs % 600_000L) / 1000f
        val a = sin(2 * PI * SPEED[bar % COUNT] * 0.5 * t + bar * 1.9)
        val b = sin(2 * PI * SPEED[(bar + 1) % COUNT] * 0.23 * t + bar)
        return (0.6f + 0.28f * a.toFloat() + 0.12f * b.toFloat()).coerceIn(0.2f, 1f)
    }

    /** Paused, or when motion is reduced. */
    fun still(bar: Int) = if (bar % 2 == 0) 0.35f else 0.6f
}

/** The black pill itself: a small cover or arrow, one line of text, and bars while music plays. */
internal class NotchPill(context: Context, private val canMove: () -> Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.semibold; color = Color.WHITE }
    private var label = ""
    private var shown: CharSequence = ""
    private var icon: GlyphDrawable? = null
    private var cover: Bitmap? = null
    private var coverShader: BitmapShader? = null
    private var bars = false
    private var playing = false
    private val place = Matrix()

    /** Off while something covers Home; looks again now and then instead of drawing. */
    private val tick = object : Runnable {
        override fun run() {
            removeCallbacks(this)
            if (!playing) return
            if (canMove()) invalidate() else postDelayed(this, 700)
        }
    }

    fun idle() = set("", null, null, Color.WHITE, bars = false, playing = false)
    fun money(text: String) = set(text, Glyph.DOWNLOAD, null, MONEY, bars = false, playing = false)
    fun music(title: String, art: Bitmap?, playing: Boolean) =
        set(title, if (art == null) Glyph.MUSIC else null, art, Color.WHITE, bars = true, playing = playing)

    private fun set(text: String, glyph: Glyph?, art: Bitmap?, tint: Int, bars: Boolean, playing: Boolean) {
        label = text
        type.color = tint
        icon = glyph?.let { GlyphDrawable(it, tint, 2.4f) }
        if (cover !== art) {
            cover = art
            coverShader = art?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        }
        this.bars = bars
        this.playing = playing
        removeCallbacks(tick)
        if (playing && !Anim.reduceMotion) post(tick)
        requestLayout()
        invalidate()
    }

    fun textPx(px: Float) { type.textSize = px }

    private val lead get() = if (icon != null || cover != null) height0 * 0.66f else 0f
    private val barsWidth get() = if (bars) (NotchBars.COUNT * 2.5f + (NotchBars.COUNT - 1) * 2f).dp else 0f
    private var height0 = 0f
    private fun startPad() = if (cover != null) (height0 - lead) / 2 else 11f.dp
    private fun around() = startPad() + lead + (if (lead > 0f) 7f.dp else 0f) + (if (bars) 8f.dp + barsWidth else 0f) + 12f.dp

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = MeasureSpec.getSize(heightMeasureSpec)
        height0 = h.toFloat()
        val max = MeasureSpec.getSize(widthMeasureSpec)
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) max
            else minOf(max, kotlin.math.ceil(around() + type.measureText(label)).toInt() + 1)
        shown = TextUtils.ellipsize(label, type, (w - around()).coerceAtLeast(0f), TextUtils.TruncateAt.END)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val edge = 0.5f.dp
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = NOTCH
        c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f.dp
        paint.color = EDGE
        c.drawRoundRect(edge, edge, w - edge, h - edge, h / 2, h / 2, paint)
        paint.style = Paint.Style.FILL

        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        fun from(start: Float, size: Float) = if (rtl) w - start - size else start
        var x = startPad()
        val art = cover
        if (art != null) {
            val s = lead / minOf(art.width, art.height)
            val left = from(x, lead); val top = (h - lead) / 2
            place.setScale(s, s)
            place.postTranslate(left - (art.width * s - lead) / 2, top - (art.height * s - lead) / 2)
            coverShader?.setLocalMatrix(place)
            paint.shader = coverShader
            paint.color = Color.BLACK
            c.drawCircle(left + lead / 2, h / 2, lead / 2, paint)
            paint.shader = null
        }
        icon?.let {
            val left = from(x, lead).toInt(); val top = ((h - lead) / 2).toInt()
            it.setBounds(left, top, left + lead.toInt(), top + lead.toInt())
            it.draw(c)
        }
        if (lead > 0f) x += lead + 7f.dp
        if (shown.isNotEmpty()) {
            val tw = type.measureText(shown, 0, shown.length)
            c.drawText(shown, 0, shown.length, from(x, tw), h / 2 - (type.ascent() + type.descent()) / 2, type)
        }
        if (bars) {
            val moving = playing && canMove()
            val now = SystemClock.uptimeMillis()
            val space = h * 0.46f
            val start = from(w - 12f.dp - barsWidth, barsWidth)
            paint.color = BARS
            for (i in 0 until NotchBars.COUNT) {
                val bh = space * if (moving) NotchBars.level(i, now) else NotchBars.still(i)
                val l = start + i * 4.5f.dp
                c.drawRoundRect(l, (h - bh) / 2, l + 2.5f.dp, (h + bh) / 2, 1.25f.dp, 1.25f.dp, paint)
            }
            if (moving) { removeCallbacks(tick); postDelayed(tick, 50) }
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    companion object {
        const val NOTCH = 0xF709090B.toInt()
        const val EDGE = 0x32FFFFFF
        private const val MONEY = 0xFF79EDB4.toInt()
        private const val BARS = 0xFFB9F6D6.toInt()
    }
}
