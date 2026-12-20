package com.nimbus.launcher.money

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.nimbus.launcher.util.*

/** Where the bars go. Days are 0-based. */
internal object DayBars {
    fun at(x: Float, width: Float, days: Int): Int = if (width <= 0f || days <= 0) -1 else (x / width * days).toInt().coerceIn(0, days - 1)

    /** Zero stays zero; anything spent is at least [min] tall, so small days can still be seen. */
    fun height(paise: Long, max: Long, space: Float, min: Float): Float =
        if (paise <= 0 || max <= 0) 0f else (space * (paise.toDouble() / max).toFloat()).coerceIn(min, space)

    /** The next day after [from] with spending, going round. -1 when there is none. */
    fun next(days: LongArray, from: Int): Int {
        for (i in 1..days.size) { val d = (from + i).mod(days.size); if (days[d] > 0) return d }
        return -1
    }
}

/** Spending per day of one month: one colour, a dot under today, tap a bar for its amount. */
@SuppressLint("ViewConstructor")
internal class DayBarsView(
    context: Context, private val days: LongArray, private val today: Int, private val color: Int, private val ink: Int,
    selected: Int, private val onPick: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.sp; typeface = Fonts.regular; textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val radii = FloatArray(8)
    private val max = days.maxOrNull() ?: 0L
    private var picked = selected
    private var touchX = -1f

    init {
        isClickable = true
        isFocusable = true
        filterTouchesWhenObscured = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 104.dp + (label.textSize * 1.4f).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val slot = w / days.size
        val base = height - label.textSize * 1.4f - 9f.dp
        val bar = (slot - 2f.dp).coerceIn(2f.dp, 18f.dp)
        val r = minOf(4f.dp, bar / 2)
        radii.fill(r, 0, 4) // rounded at the top, flat on the baseline
        for (i in days.indices) {
            val x = slot * i + (slot - bar) / 2
            val h = DayBars.height(days[i], max, base - 2f.dp, 3f.dp)
            if (h > 0f) {
                paint.color = if (picked < 0 || picked == i) color else color.withAlpha(0.45f)
                path.reset()
                path.addRoundRect(x, base - h, x + bar, base, radii, Path.Direction.CW)
                c.drawPath(path, paint)
            } else {
                paint.color = Palette.fill2
                c.drawRect(x, base - 1f.dp, x + bar, base, paint)
            }
            if (i == today) { paint.color = ink; c.drawCircle(slot * i + slot / 2, base + 5f.dp, 2f.dp, paint) }
        }
        label.color = ink
        val y = height - label.descent()
        for (d in TICKS) tick(c, d, slot, w, y)
        tick(c, days.size, slot, w, y)
    }

    private fun tick(c: Canvas, day: Int, slot: Float, w: Float, y: Float) {
        val half = label.measureText("$day") / 2
        c.drawText("$day", (slot * (day - 1) + slot / 2).coerceIn(half, maxOf(half, w - half)), y, label)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        val used = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) touchX = -1f
        return used
    }

    /** A touch picks the bar under it. A keyboard or TalkBack tap moves to the next day with spending. */
    override fun performClick(): Boolean {
        super.performClick()
        val day = if (touchX >= 0f) DayBars.at(touchX, width.toFloat(), days.size) else DayBars.next(days, picked)
        touchX = -1f
        if (day >= 0) { picked = day; invalidate(); onPick(day) }
        return true
    }

    private companion object { val TICKS = intArrayOf(1, 10, 20) }
}
