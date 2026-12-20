package com.nimbus.launcher.ui.pages

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.IconView
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.hapticTick
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.windowRect
import com.nimbus.launcher.util.withAlpha

/** One line of an app page. Only the lines on screen exist as views; they are reused while scrolling. */
internal sealed class Row(val type: Int, val height: Int) {
    /** Large name without an icon. [letter] is set on the first app of each letter. */
    class Name(val app: AppInfo, val letter: Char?, h: Int) : Row(0, h)
    /** Icon and name. */
    class Item(val app: AppInfo, h: Int) : Row(1, h)
    class Header(val letter: Char, h: Int) : Row(2, h)
    /** A row of icons with names under them; [card] when it belongs to a group card, [last] when it closes it. */
    class Cells(val apps: List<AppInfo>, val columns: Int, val cellH: Int, val card: Boolean, val last: Boolean, h: Int) : Row(3, h)
    /** Top of a group card. */
    class Group(val title: String, val count: Int, val expandable: Boolean, val open: Boolean, h: Int) : Row(4, h)
    class Gap(h: Int) : Row(5, h)
    /** A ready-made view (answers in search). */
    class Custom(val view: View) : Row(-1 /* AdapterView.ITEM_VIEW_TYPE_IGNORE: never reused */, ViewGroup.LayoutParams.WRAP_CONTENT)

    companion object {
        fun itemHeight() = maxOf(56.dp, (16.5f.sp * 1.6f).toInt() + 12.dp)
        fun nameHeight() = maxOf(50.dp, (AppView.NAME_SP.sp * 1.35f).toInt() + 14.dp)
        fun headerHeight() = maxOf(34.dp, (14f.sp * 1.4f).toInt() + 14.dp)
        fun cellHeight() = (64.dp + 1.6f * 12f.sp).toInt()
        fun groupHeight() = maxOf(50.dp, (16f.sp * 1.5f).toInt() + 18.dp)
    }
}

internal class RowAdapter(private val L: Launcher, private val onToggle: (String) -> Unit = {}) : BaseAdapter() {
    var rows: List<Row> = emptyList()
        set(v) { field = v; notifyDataSetChanged() }

    override fun getCount() = rows.size
    override fun getItem(position: Int): Any = rows[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 6
    override fun getItemViewType(position: Int) = rows[position].type
    // Rows handle their own taps
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = false

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = rows[position]
        val v: View = when (row) {
            is Row.Name -> (convertView as? AppView ?: AppView(L)).apply { bind(row.app, AppView.NAME, row.letter) }
            is Row.Item -> (convertView as? AppView ?: AppView(L)).apply { bind(row.app, AppView.ITEM, null) }
            is Row.Header -> (convertView as? LetterView ?: LetterView(L)).apply { letter = row.letter }
            is Row.Cells -> (convertView as? CellsView ?: CellsView(L)).apply { bind(row) }
            is Row.Group -> (convertView as? GroupView ?: GroupView(L, onToggle)).apply { bind(row) }
            is Row.Gap -> convertView ?: View(L)
            is Row.Custom -> row.view
        }
        val lp = v.layoutParams as? AbsListView.LayoutParams
        if (lp == null) v.layoutParams = AbsListView.LayoutParams(MATCH, row.height)
        else if (lp.height != row.height) { lp.height = row.height; v.layoutParams = lp }
        return v
    }
}

/** The scrolling part of an app page: fades out at the top and bottom, reuses its rows. */
@SuppressLint("ViewConstructor")
internal class PageList(ctx: Context) : ListView(ctx) {
    init {
        divider = null
        dividerHeight = 0
        selector = ColorDrawable(0)
        cacheColorHint = 0
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(30.dp)
    }

    /** Shows row [position] just below the fade. */
    fun jump(position: Int) = setSelectionFromTop(position, if (position == 0) 0 else 22.dp)
}

private fun lightText() = Glass.contentColor == Color.WHITE

/** Cards and rows on the page are a flat tint: one blurred surface per group would be slow to scroll. */
internal fun cardColor() = if (lightText()) 0x24FFFFFF else 0x66FFFFFF

/** The accent, light or dark enough for small letters on the page. */
internal fun pageAccent() = Contrast.readable(Palette.accent, intArrayOf(if (lightText()) 0xFF33343C.toInt() else 0xFFD9DADF.toInt()))

private fun pressed(): Drawable = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { setColor(0x22FFFFFF); cornerRadius = 14f.dp })
}

/** One app: a large name, an icon with its name beside it, or an icon with its name under it. */
@SuppressLint("ViewConstructor")
internal class AppView(private val L: Launcher) : View(L) {
    companion object {
        const val NAME = 0
        const val ITEM = 1
        const val CELL = 2
        const val NAME_SP = 24f
        /** Room for the letters in the left margin of Names. */
        private val MARGIN get() = maxOf(34f.dp, 13f.sp * 1.3f + 16f.dp)
    }

    private var app: AppInfo? = null
    private var style = ITEM
    private var letter: String? = null
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rf = RectF()
    private var shown: CharSequence = ""
    private var shownFor = -1

    init {
        setOnClickListener { app?.let { if (L.model.isVisible(it.key)) L.launchApp(it, this) } }
        setOnLongClickListener {
            val a = app ?: return@setOnLongClickListener false
            place()
            val win = windowRect()
            L.showAppMenu(a, RectF(rf).apply { offset(win.left, win.top) }, IconView.Container.LIBRARY)
            true
        }
        background = pressed()
    }

    fun bind(a: AppInfo, s: Int, first: Char?) {
        app = a
        style = s
        letter = first?.toString()
        contentDescription = if (a.isWork) a.label + ", work" else a.label
        tp.textSize = when (s) { NAME -> NAME_SP.sp; ITEM -> 16.5f.sp; else -> 12f.sp }
        tp.typeface = Fonts.styled(if (s == CELL) Fonts.medium else Fonts.regular)
        tp.textAlign = if (s == CELL) Paint.Align.CENTER else Paint.Align.LEFT
        shownFor = -1
        invalidate()
    }

    /** Where the icon is (or where the menu's picture starts in Names). */
    private fun place() {
        val s = when (style) { CELL -> minOf(48f.dp, width * .76f); ITEM -> 42f.dp; else -> 40f.dp }
        val l = when (style) { CELL -> (width - s) / 2f; ITEM -> 4f.dp; else -> MARGIN }
        val t = if (style == CELL) (56f.dp - s) / 2f else (height - s) / 2f
        rf.set(l, t, l + s, t + s)
    }

    override fun onDraw(canvas: Canvas) {
        val a = app ?: return
        place()
        val x = when (style) { CELL -> width / 2f; ITEM -> rf.right + 14f.dp; else -> MARGIN }
        val mark = if (style == NAME && a.isWork) 26f.dp else 0f
        val room = (if (style == CELL) width - 6f.dp else width - x - 8f.dp - mark).coerceAtLeast(1f)
        if (shownFor != width) { shownFor = width; shown = TextUtils.ellipsize(a.label, tp, room, TextUtils.TruncateAt.END) }
        tp.color = Glass.contentColor
        val mid = height / 2f - (tp.ascent() + tp.descent()) / 2f
        when (style) {
            CELL -> {
                L.model.icon(a.key)?.let { canvas.drawBitmap(it, null, rf, bp) }
                canvas.drawText(shown, 0, shown.length, x, 58f.dp - tp.ascent(), tp)
            }
            ITEM -> {
                L.model.icon(a.key)?.let { canvas.drawBitmap(it, null, rf, bp) }
                canvas.drawText(shown, 0, shown.length, x, mid, tp)
                lp.color = if (lightText()) 0x1FFFFFFF else 0x1A000000
                canvas.drawRect(x, height - 1f, width.toFloat(), height.toFloat(), lp)
            }
            else -> {
                letter?.let {
                    lp.color = pageAccent(); lp.textSize = 13f.sp; lp.typeface = Fonts.bold
                    canvas.drawText(it, MARGIN * 0.42f, height / 2f - (lp.ascent() + lp.descent()) / 2f, lp)
                }
                canvas.drawText(shown, 0, shown.length, x, mid, tp)
                if (mark > 0f) {
                    // Without an icon, work apps need another sign
                    canvas.save()
                    canvas.translate(x + tp.measureText(shown, 0, shown.length) + 9f.dp, height / 2f - 8f.dp)
                    canvas.scale(16f.dp / 24f, 16f.dp / 24f)
                    lp.color = Glass.contentColor2
                    Glyphs.draw(canvas, Glyph.BRIEFCASE, lp, 2.2f)
                    lp.style = Paint.Style.FILL
                    canvas.restore()
                }
            }
        }
    }
}

private class LetterView(ctx: Context) : View(ctx) {
    var letter = 'A'
        set(v) { field = v; contentDescription = v.toString(); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.bold }
    override fun onDraw(canvas: Canvas) {
        p.textSize = 14f.sp; p.color = Glass.contentColor2
        canvas.drawText(letter.toString(), 4f.dp, height - 6f.dp - p.descent(), p)
    }
}

internal const val CARD_RADIUS = 26f

@SuppressLint("ViewConstructor")
private class CellsView(private val L: Launcher) : LinearLayout(L) {
    private val bottom = GradientDrawable()

    fun bind(r: Row.Cells) {
        while (childCount < r.columns) addView(AppView(L), LayoutParams(0, r.cellH, 1f))
        while (childCount > r.columns) removeViewAt(childCount - 1)
        for (i in 0 until childCount) {
            val v = getChildAt(i) as AppView
            val a = r.apps.getOrNull(i)
            v.visibility = if (a == null) INVISIBLE else VISIBLE
            if (a != null) v.bind(a, AppView.CELL, null)
            if (v.layoutParams.height != r.cellH) { v.layoutParams.height = r.cellH; v.requestLayout() }
        }
        if (r.card) {
            val c = if (r.last) CARD_RADIUS.dp else 0f
            bottom.setColor(cardColor())
            bottom.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, c, c, c, c)
            background = bottom
            setPadding(6.dp, 0, 6.dp, 0)
        } else { background = null; setPadding(0, 0, 0, 0) }
    }
}

/** Title, number of apps and arrow at the top of a group card. */
@SuppressLint("ViewConstructor")
private class GroupView(ctx: Context, private val onToggle: (String) -> Unit) : View(ctx) {
    private var row: Row.Group? = null
    private val card = GradientDrawable()
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
    private var turn = 0f
    private var anim: ValueAnimator? = null

    init { setOnClickListener { row?.takeIf { it.expandable }?.let { hapticTick(); onToggle(it.title) } } }

    fun bind(r: Row.Group) {
        val was = row?.takeIf { it.title == r.title }?.open
        row = r
        val c = CARD_RADIUS.dp
        card.setColor(cardColor())
        card.cornerRadii = floatArrayOf(c, c, c, c, 0f, 0f, 0f, 0f)
        background = card
        contentDescription = "${r.title}, ${r.count} ${if (r.count == 1) "app" else "apps"}" + if (!r.expandable) "" else if (r.open) ", open" else ", folded"
        isClickable = r.expandable
        val to = if (r.open) 1f else 0f
        anim?.cancel()
        if (was != null && was != r.open && !Anim.reduceMotion) anim = ValueAnimator.ofFloat(turn, to).apply {
            duration = Anim.d(220)
            interpolator = Anim.ease
            addUpdateListener { turn = it.animatedValue as Float; invalidate() }
            start()
        } else turn = to
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val r = row ?: return
        val pad = 19f.dp
        val y = height / 2f + 3f.dp
        var right = width - pad
        if (r.expandable) {
            val s = 18f.dp
            canvas.save()
            canvas.rotate(90f + 180f * turn, right - s / 2, y)
            canvas.translate(right - s, y - s / 2)
            canvas.scale(s / 24f, s / 24f)
            gp.color = Glass.contentColor
            Glyphs.draw(canvas, Glyph.CHEVRON_R, gp, 2.6f)
            canvas.restore()
            right -= s + 8f.dp
        }
        tp.textAlign = Paint.Align.RIGHT; tp.typeface = Fonts.medium; tp.textSize = 14f.sp; tp.color = Glass.contentColor2
        val count = r.count.toString()
        canvas.drawText(count, right, y - (tp.ascent() + tp.descent()) / 2f, tp)
        right -= tp.measureText(count) + 10f.dp
        tp.textAlign = Paint.Align.LEFT; tp.typeface = Fonts.styled(Fonts.semibold); tp.textSize = 16f.sp; tp.color = Glass.contentColor
        val t = TextUtils.ellipsize(r.title, tp, (right - pad).coerceAtLeast(1f), TextUtils.TruncateAt.END)
        canvas.drawText(t, 0, t.length, pad, y - (tp.ascent() + tp.descent()) / 2f, tp)
    }
}

/**
 * A to Z on the right edge. Slide a finger along it: the list follows, each letter ticks, and a large letter shows
 * beside the finger. The view is wide enough for that letter but only the strip of letters takes touches.
 */
@SuppressLint("ViewConstructor")
internal class LetterRail(ctx: Context, private val onPick: (Char) -> Unit) : View(ctx) {
    companion object {
        const val STRIP = 34
        const val WIDTH = 150
    }

    var letters: List<Char> = emptyList()
        set(v) { field = v; invalidate() }
    /** Letter of the first app on screen. */
    var current = ' '
        set(v) { if (field != v) { field = v; invalidate() } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var picked = ' '
    private var fingerY = 0f
    private var bubble = 0f
    private var anim: ValueAnimator? = null
    private val forget = Runnable { picked = ' '; invalidate() }

    init { contentDescription = "A to Z" }

    private val step get() = minOf(maxOf(21f.dp, 11f.sp * 1.7f), height / letters.size.coerceAtLeast(1).toFloat())
    private val top0 get() = (height - step * letters.size) / 2f

    private fun show(on: Boolean) {
        anim?.cancel()
        val to = if (on) 1f else 0f
        if (Anim.reduceMotion) { bubble = to; invalidate(); return }
        anim = ValueAnimator.ofFloat(bubble, to).apply {
            duration = Anim.d(if (on) 130 else 190)
            interpolator = Anim.ease
            addUpdateListener { bubble = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        removeCallbacks(forget)
        bubble = 0f; picked = ' '
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (letters.isEmpty() || height <= 0) return
        val cx = width - STRIP.dp / 2f
        val accent = pageAccent()
        val mark = if (picked != ' ') picked else current
        p.textSize = minOf(11f.sp, step * .84f)
        val mid = (p.ascent() + p.descent()) / 2f
        letters.forEachIndexed { i, c ->
            p.color = if (c == mark) accent else Glass.contentColor2
            p.typeface = if (c == mark) Fonts.bold else Fonts.semibold
            canvas.drawText(c.toString(), cx, top0 + step * (i + .5f) - mid, p)
        }
        if (bubble <= 0.01f || picked == ' ') return
        val r = 31f.dp * (0.6f + 0.4f * bubble)
        val bx = width - STRIP.dp - 20f.dp - 31f.dp
        val by = fingerY.coerceIn(34f.dp, maxOf(34f.dp, height - 34f.dp))
        val fill = Palette.accent
        p.color = fill.withAlpha(bubble)
        canvas.drawCircle(bx, by, r, p)
        p.color = Contrast.symbol(fill).withAlpha(bubble)
        p.textSize = minOf(30f.sp, 38f.dp); p.typeface = Fonts.semibold
        canvas.drawText(picked.toString(), bx, by - (p.ascent() + p.descent()) / 2f, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (letters.isEmpty() || height <= 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (e.x < width - STRIP.dp || e.y < top0 - 24.dp || e.y > top0 + step * letters.size + 24.dp) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                removeCallbacks(forget)
                pick(e.y)
                show(true)
            }
            MotionEvent.ACTION_MOVE -> pick(e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { show(false); postDelayed(forget, Anim.d(190)) }
        }
        return true
    }

    private fun pick(y: Float) {
        fingerY = y
        val c = letters[((y - top0) / step).toInt().coerceIn(0, letters.size - 1)]
        if (c != picked) { picked = c; hapticTick(); onPick(c) }
        invalidate()
    }
}
