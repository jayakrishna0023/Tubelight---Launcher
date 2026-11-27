package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import kotlin.math.ceil

/** FrameLayout with a Liquid Glass background. */
open class GlassFrame(context: Context, var kind: Glass.Kind, var radius: Float) : FrameLayout(context) {
    init { setWillNotDraw(false) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }
    override fun onDraw(canvas: Canvas) {
        Glass.draw(canvas, this, 0f, 0f, width.toFloat(), height.toFloat(), radius, kind)
    }
}

/** Pill-shaped glass button with optional glyph and text (edit bar "+", "Done", search pill…). */
@SuppressLint("ViewConstructor")
class GlassButton(context: Context, var text: String, var glyph: Glyph? = null, var kind: Glass.Kind = Glass.Kind.BUTTON) : View(context) {
    var textColorOverride: Int? = null
    var textSizePx = 15f.sp
    var bold = true
    var alignStart = false
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressedA = false

    init { isClickable = true }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        Glass.draw(canvas, this, 0f, 0f, width.toFloat(), h, h / 2f, kind)
        if (pressedA) { gp.color = 0x22000000; canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, gp) }
        val color = textColorOverride ?: Glass.contentColor
        tp.color = color
        tp.textSize = textSizePx
        tp.typeface = if (bold) Fonts.semibold else Fonts.regular
        val g = glyph
        val gs = h * 0.46f
        val textW = if (text.isEmpty()) 0f else tp.measureText(text)
        val gap = if (g != null && text.isNotEmpty()) 7f.dp else 0f
        val total = (if (g != null) gs else 0f) + gap + textW
        var x = if (alignStart) h * 0.45f else (width - total) / 2f
        if (g != null) {
            canvas.save()
            canvas.translate(x, (h - gs) / 2f)
            canvas.scale(gs / 24f, gs / 24f)
            gp.color = color
            Glyphs.draw(canvas, g, gp, 2.6f)
            canvas.restore()
            x += gs + gap
        }
        if (text.isNotEmpty()) {
            tp.textAlign = Paint.Align.LEFT
            canvas.drawText(text, x, h / 2f - (tp.ascent() + tp.descent()) / 2f, tp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressedA = true; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pressedA = false; invalidate() }
        }
        return super.onTouchEvent(event)
    }
}

/** Simple fixed-cell grid used by folders, App Library categories and Spotlight. */
class IconGrid(context: Context, private val cols: Int, private val cellW: Int, private val cellH: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val rows = ceil(childCount / cols.toFloat()).toInt()
        setMeasuredDimension(cols * cellW, rows * cellH)
        val ws = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY)
        val hs = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(ws, hs)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = i % cols
            val row = i / cols
            getChildAt(i).layout(c * cellW, row * cellH, (c + 1) * cellW, (row + 1) * cellH)
        }
    }
}

/** Small helper to draw a [Drawable] as a View without ImageView scaling quirks. */
class DrawableView(context: Context, var drawable: Drawable?) : View(context) {
    override fun onDraw(canvas: Canvas) {
        val d = drawable ?: return
        d.setBounds(0, 0, width, height)
        d.draw(canvas)
    }
}

internal val Int.dpx get() = this.dp
