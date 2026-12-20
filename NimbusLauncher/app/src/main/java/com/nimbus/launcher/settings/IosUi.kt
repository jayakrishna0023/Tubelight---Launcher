package com.nimbus.launcher.settings

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.haptic

/** UISwitch. */
class IosSwitch(context: Context) : View(context) {
    var checked = false
        private set
    var onChange: ((Boolean) -> Unit)? = null
    private var pos = 0f
    private var anim: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setOn(v: Boolean, animate: Boolean = false) {
        checked = v
        anim?.cancel()
        if (!animate) { pos = if (v) 1f else 0f; invalidate(); return }
        anim = ValueAnimator.ofFloat(pos, if (v) 1f else 0f).apply {
            duration = 220
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(51.dp, 31.dp)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val off = Palette.fill2
        p.color = blend(off, Palette.green, pos)
        canvas.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        val r = h / 2 - 2f.dp
        val cx = 2f.dp + r + (w - 4f.dp - 2 * r) * pos
        p.color = 0x22000000
        canvas.drawCircle(cx, h / 2 + 1f.dp, r, p)
        p.color = Color.WHITE
        canvas.drawCircle(cx, h / 2, r, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) toggle()
        return true
    }

    fun toggle() {
        setOn(!checked, true)
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        onChange?.invoke(checked)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val ar = Color.red(a); val ag = Color.green(a); val ab = Color.blue(a)
        return Color.rgb((ar + (Color.red(b) - ar) * t).toInt(), (ag + (Color.green(b) - ag) * t).toInt(), (ab + (Color.blue(b) - ab) * t).toInt())
    }
}

/** UISlider. */
class IosSlider(context: Context) : View(context) {
    var value = 0.5f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var onChange: ((Float) -> Unit)? = null
    var onRelease: ((Float) -> Unit)? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 34.dp)

    override fun onDraw(canvas: Canvas) {
        val r = 14f.dp
        val l = r; val rr = width - r; val cy = height / 2f
        val x = l + (rr - l) * value
        p.color = Palette.fill2
        canvas.drawRoundRect(l, cy - 2f.dp, rr, cy + 2f.dp, 2f.dp, 2f.dp, p)
        p.color = Palette.accent
        canvas.drawRoundRect(l, cy - 2f.dp, x, cy + 2f.dp, 2f.dp, 2f.dp, p)
        p.color = 0x24000000
        canvas.drawCircle(x, cy + 1.5f.dp, r + 0.5f.dp, p)
        p.color = Color.WHITE
        canvas.drawCircle(x, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.8f.dp; p.color = 0x1F000000
        canvas.drawCircle(x, cy, r, p)
        p.style = Paint.Style.FILL
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        val r = 14f.dp
        value = (e.x - r) / (width - 2 * r)
        onChange?.invoke(value)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) onRelease?.invoke(value)
        return true
    }
}

/** UISegmentedControl. */
class IosSegmented(context: Context, private val items: List<String>) : View(context) {
    var selected = 0
        set(v) { field = v; invalidate() }
    var onChange: ((Int) -> Unit)? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 13.5f.sp }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 34.dp)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.color = if (Palette.dark) 0xFF2C2C2E.toInt() else 0xFFEEEEEF.toInt()
        canvas.drawRoundRect(0f, 0f, w, h, 9f.dp, 9f.dp, p)
        val seg = w / items.size
        p.color = if (Palette.dark) 0xFF636366.toInt() else Color.WHITE
        canvas.drawRoundRect(seg * selected + 2f.dp, 2f.dp, seg * (selected + 1) - 2f.dp, h - 2f.dp, 7f.dp, 7f.dp, p)
        items.forEachIndexed { i, s ->
            tp.color = Palette.text
            tp.typeface = if (i == selected) Fonts.semibold else Fonts.medium
            canvas.drawText(s, seg * i + seg / 2, h / 2 - (tp.ascent() + tp.descent()) / 2, tp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val i = (e.x / (width / items.size.toFloat())).toInt().coerceIn(0, items.size - 1)
            if (i != selected) { selected = i; haptic(android.view.HapticFeedbackConstants.CLOCK_TICK); onChange?.invoke(i) }
        }
        return true
    }
}

/** Colored rounded-square icon used in settings rows. */
class IconTile(context: Context, private val glyph: Glyph?, private val color: Int, private val bitmap: Bitmap? = null) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rf = RectF()
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        rf.set(0f, 0f, w, w)
        if (bitmap != null) { canvas.drawBitmap(bitmap, null, rf, p); return }
        p.color = color
        canvas.drawRoundRect(rf, w * 0.24f, w * 0.24f, p)
        val g = glyph ?: return
        canvas.save()
        val s = w * 0.62f
        canvas.translate((w - s) / 2, (w - s) / 2)
        canvas.scale(s / 24f, s / 24f)
        p.color = Color.WHITE
        Glyphs.draw(canvas, g, p, 2.3f)
        canvas.restore()
    }
}

/** Builds iOS "inset grouped" table pages programmatically. */
class Ui(private val ctx: Context) {
    fun page(): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(16.dp, 4.dp, 16.dp, 48.dp) }
        val sv = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(Palette.groupedBg)
            addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        return sv to col
    }

    fun largeTitle(col: LinearLayout, text: String) {
        col.addView(TextView(ctx).apply {
            this.text = text; textSize = 34f; typeface = Fonts.bold; setTextColor(Palette.text)
            setPadding(4.dp, 6.dp, 0, 10.dp)
        })
    }

    fun header(col: LinearLayout, text: String) {
        col.addView(TextView(ctx).apply {
            this.text = text.uppercase(); textSize = 13f; setTextColor(Palette.text2)
            setPadding(16.dp, 22.dp, 16.dp, 7.dp)
        })
    }

    fun footer(col: LinearLayout, text: String) {
        col.addView(TextView(ctx).apply {
            this.text = text; textSize = 13f; setTextColor(Palette.text2)
            setPadding(16.dp, 7.dp, 16.dp, 0); setLineSpacing(0f, 1.15f)
        })
    }

    fun group(col: LinearLayout, header: String? = null, topGap: Boolean = true): LinearLayout {
        if (header != null) header(col, header) else if (topGap) col.addView(View(ctx), LinearLayout.LayoutParams(1, 26.dp))
        val g = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { cornerRadius = 11f.dp; setColor(Palette.cell) }
            clipToOutline = true
        }
        col.addView(g, LinearLayout.LayoutParams(MATCH, WRAP))
        return g
    }

    private fun sep(g: LinearLayout, inset: Int) {
        if (g.childCount == 0) return
        g.addView(View(ctx).apply { setBackgroundColor(Palette.separator) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = inset })
    }

    private fun pressable(v: View) {
        v.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(Palette.cellPressed))
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }
    }

    fun row(
        g: LinearLayout, glyph: Glyph?, color: Int, title: String, value: String? = null,
        chevron: Boolean = true, titleColor: Int = Palette.text, bitmap: Bitmap? = null, subtitle: String? = null,
        accessory: View? = null, onClick: (() -> Unit)? = null
    ): View {
        val hasIcon = glyph != null || bitmap != null
        sep(g, if (hasIcon) 58.dp else 16.dp)
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16.dp, 0, 14.dp, 0)
            minimumHeight = if (subtitle != null) 60.dp else 48.dp
        }
        if (hasIcon) r.addView(IconTile(ctx, glyph, color, bitmap), LinearLayout.LayoutParams(29.dp, 29.dp).apply { rightMargin = 13.dp })
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 9.dp, 0, 9.dp) }
        texts.addView(TextView(ctx).apply { text = title; textSize = 16.5f; setTextColor(titleColor) })
        if (subtitle != null) texts.addView(TextView(ctx).apply { text = subtitle; textSize = 13f; setTextColor(Palette.text2) })
        r.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (value != null) r.addView(TextView(ctx).apply {
            text = value; textSize = 16f; setTextColor(Palette.text2); isSingleLine = true
            maxWidth = 230.dp; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (accessory != null) r.addView(accessory)
        if (chevron && onClick != null) r.addView(object : View(ctx) {
            val pp = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                canvas.save(); canvas.scale(width / 24f, height / 24f); pp.color = Palette.text3; Glyphs.draw(canvas, Glyph.CHEVRON_R, pp, 2.6f); canvas.restore()
            }
        }, LinearLayout.LayoutParams(14.dp, 14.dp).apply { leftMargin = 8.dp })
        if (onClick != null) { pressable(r); r.setOnClickListener { onClick() } }
        g.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
        return r
    }

    fun switchRow(g: LinearLayout, glyph: Glyph?, color: Int, title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit): IosSwitch {
        val sw = IosSwitch(ctx).apply { setOn(checked); this.onChange = onChange }
        val r = row(g, glyph, color, title, null, false, subtitle = subtitle, accessory = sw, onClick = null)
        r.setOnClickListener { sw.toggle() }
        return sw
    }

    fun checkRow(g: LinearLayout, title: String, checked: Boolean, subtitle: String? = null, bitmap: Bitmap? = null, onClick: () -> Unit) {
        val check = object : View(ctx) {
            val pp = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                if (!checked) return
                canvas.save(); canvas.scale(width / 24f, height / 24f); pp.color = Palette.accent; Glyphs.draw(canvas, Glyph.CHECK, pp, 2.8f); canvas.restore()
            }
        }
        check.layoutParams = LinearLayout.LayoutParams(20.dp, 20.dp)
        row(g, null, 0, title, null, false, bitmap = bitmap, subtitle = subtitle, accessory = check, onClick = onClick)
    }

    fun custom(g: LinearLayout, v: View, padH: Int = 16.dp, padV: Int = 12.dp) {
        sep(g, 16.dp)
        val f = FrameLayout(ctx).apply { setPadding(padH, padV, padH, padV) }
        f.addView(v, FrameLayout.LayoutParams(MATCH, WRAP))
        g.addView(f, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    fun button(col: LinearLayout, text: String, color: Int = Palette.accent, onClick: () -> Unit) {
        col.addView(TextView(ctx).apply {
            this.text = text; textSize = 16.5f; typeface = Fonts.semibold; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = 12f.dp; setColor(color) }
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(MATCH, 50.dp).apply { topMargin = 14.dp })
    }
}
