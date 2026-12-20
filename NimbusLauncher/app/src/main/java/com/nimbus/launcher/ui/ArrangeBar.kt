package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp

/**
 * Where the two bars of Arrange mode go. The grid and the dock are laid out again between them with the same
 * [GridMath] as always, so icons, the dock and the page dots never end up under a bar and dragging needs no
 * special cases. Pure arithmetic, for tests.
 */
object ArrangeMath {
    private fun dp(s: GridSpec, v: Float) = (v * (if (s.density > 0f) s.density else 1f) + 0.5f).toInt()

    /** Shorter buttons on short phones; the round part stays at least 44dp. */
    fun barDp(s: GridSpec) = if (s.height / s.density < 620f) 66f else 78f

    fun top(s: GridSpec): Box {
        val t = s.insetTop.coerceAtLeast(dp(s, 4f))
        return Box(s.insetLeft, t, s.width - s.insetRight, t + dp(s, 44f))
    }

    fun bottom(s: GridSpec): Box {
        val b = s.height - if (s.insetBottom > 0) s.insetBottom + dp(s, 2f) else dp(s, 10f)
        return Box(s.insetLeft, b - dp(s, barDp(s)), s.width - s.insetRight, b)
    }

    /** The Home Screen between the bars: same window, taller "insets", no strip for the notch. */
    fun spec(s: GridSpec): GridSpec = s.copy(notch = false, insetTop = top(s).bottom - dp(s, 4f), insetBottom = s.height - bottom(s).top)
}

/** Top row of Arrange mode: Add Page, Grid, Done. */
@SuppressLint("ViewConstructor")
class ArrangeTopBar(context: Context, onAddPage: () -> Unit, onGrid: () -> Unit, onDone: () -> Unit) : FrameLayout(context) {
    private val size = minOf(14.5f.sp, 16f.dp)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.semibold }
    private val addPage = GlassButton(context, "Add Page", Glyph.PLUS).apply { textSizePx = size; contentDescription = "Add Page"; setOnClickListener { onAddPage() } }
    private val grid = GlassButton(context, "Grid", Glyph.GRID).apply { textSizePx = size; setOnClickListener { onGrid() } }
    private val done = GlassButton(context, "Done").apply { textSizePx = size; contentDescription = "Done"; setOnClickListener { onDone() } }

    init {
        accessibilityPaneTitle = "Edit Home screen"
        addView(addPage); addView(grid); addView(done)
    }

    fun setGrid(cols: Int, rows: Int) {
        grid.text = "Grid $cols×$rows"
        grid.contentDescription = "Grid, $cols by $rows"
        grid.invalidate()
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val room = (w - 2 * 12.dp - 2 * 8.dp).coerceAtLeast(3)
        fun m(v: GlassButton, share: Float, max: Int) {
            val bw = (room * share).toInt().coerceAtMost(max)
            // The whole name always shows: smaller text on narrow phones
            tp.textSize = size
            val free = bw - 22f.dp - if (v.glyph != null) h * 0.46f + 7f.dp else 0f
            v.textSizePx = minOf(size, size * free / tp.measureText(v.text).coerceAtLeast(1f)).coerceAtLeast(9f.dp)
            v.measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        }
        m(addPage, 0.38f, 136.dp); m(grid, 0.38f, 136.dp); m(done, 0.24f, 96.dp)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val h = b - t
        var x = 12.dp
        addPage.layout(x, 0, x + addPage.measuredWidth, h)
        x += addPage.measuredWidth + 8.dp
        grid.layout(x, 0, x + grid.measuredWidth, h)
        done.layout(r - l - 12.dp - done.measuredWidth, 0, r - l - 12.dp, h)
    }
}

/** Keep all five edit actions on one surface so labels stay legible over busy wallpapers. */
@SuppressLint("ViewConstructor")
class ArrangeBottomBar(context: Context, items: List<Triple<String, Glyph, () -> Unit>>) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_HORIZONTAL
        setWillNotDraw(false)
        setPadding(10.dp, 0, 10.dp, 0)
        for ((name, glyph, action) in items) addView(RoundButton(context, name, glyph).apply { setOnClickListener { action() } }, LayoutParams(0, MATCH, 1f))
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }
    override fun onDraw(canvas: Canvas) {
        Glass.draw(canvas, this, 6f.dp, 0f, width - 6f.dp, height.toFloat(), 24f.dp, Glass.Kind.PANEL)
    }

    private class RoundButton(context: Context, private val name: String, private val glyph: Glyph) : View(context) {
        private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.medium }
        private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
        private var held = false

        init {
            isClickable = true
            isFocusable = true
            contentDescription = name
            tooltipText = when (glyph) {
                Glyph.PLUS -> "Add to Home screen"
                Glyph.DOCK -> "Customize the bottom row"
                else -> name
            }
        }
        override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val cx = w / 2
            // The name takes one line at the bottom, whatever the system font size; the circle gets the rest
            tp.textSize = minOf(12f.sp, 14f.dp)
            val fit = (w - 4f.dp) / tp.measureText(name).coerceAtLeast(1f)
            if (fit < 1f) tp.textSize = maxOf(tp.textSize * fit, 8f.dp)
            val line = tp.descent() - tp.ascent()
            val cy = (h - line - 4f.dp) / 2
            val r = minOf(cy - 3f.dp, w / 2 - 4f.dp, 20f.dp).coerceAtLeast(1f)
            val color = Glass.contentColor
            val primary = glyph == Glyph.PLUS
            gp.style = Paint.Style.FILL
            if (primary || held || isFocused) {
                gp.color = color
                gp.alpha = if (held) 150 else if (primary) 255 else 66
                canvas.drawCircle(cx, cy, r, gp)
            }
            val s = r * 1.24f
            canvas.save()
            canvas.translate(cx - s / 2, cy - s / 2); canvas.scale(s / 24f, s / 24f)
            gp.color = if (!primary) color else if (color == Color.WHITE) Color.BLACK else Color.WHITE
            Glyphs.draw(canvas, glyph, gp, 2f)
            canvas.restore()
            tp.color = color
            if (color == Color.WHITE) tp.setShadowLayer(3f.dp, 0f, 0.6f.dp, 0x80000000.toInt()) else tp.clearShadowLayer()
            val t = TextUtils.ellipsize(name, tp, w, TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, cx, h - 7f.dp - tp.descent(), tp)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = true; invalidate() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { held = false; invalidate() }
            }
            return super.onTouchEvent(e)
        }
    }
}
