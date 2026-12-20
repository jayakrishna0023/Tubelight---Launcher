package com.nimbus.launcher.ui.widgets

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The words and digits of the clock. No Android types. */
object ClockText {
    private val ONES = arrayOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private val NUMS = arrayOf("o'clock", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "quarter", "sixteen", "seventeen", "eighteen", "nineteen", "twenty")

    /** "ten past four", "quarter to nine", "twenty-five past eleven"… */
    fun inWords(h24: Int, m: Int): String {
        fun num(n: Int) = when {
            n <= 20 -> NUMS[n]
            n == 30 -> "half"
            else -> "twenty-" + NUMS[n - 20]
        }
        val h = h24 % 12
        return when {
            m == 0 -> "${ONES[h]} o'clock"
            m <= 30 -> "${num(m)} past ${ONES[h]}"
            else -> "${num(60 - m)} to ${ONES[(h + 1) % 12]}"
        }
    }

    /** Four digits, HHMM. */
    fun digits(h24: Int, m: Int, is24: Boolean): String {
        val h = if (is24) h24 else if (h24 % 12 == 0) 12 else h24 % 12
        return "${h / 10}${h % 10}${m / 10}${m % 10}"
    }
    fun digits(c: Calendar, is24: Boolean) = digits(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), is24)

    /** The hour as people write it: "9" on a 12-hour phone, "09" on a 24-hour one. */
    fun hour(digits: String, is24: Boolean): String = digits.take(2).let { if (is24) it else it.trimStart('0').ifEmpty { it } }
}

/** Sizes of the big clock faces, in pixels. [cap] and [adv] are the height and width of one digit at text size 1. */
object ClockLayout {
    class Stack(val size: Float, val hourBase: Float, val minuteBase: Float, val below: Float)

    /** Hour above minutes, then [extra] pixels of date (0 = none) after [extraGap]. Everything is centred in [h]. */
    fun stack(w: Float, h: Float, padX: Float, padY: Float, cap: Float, adv: Float, rowGap: Float, extra: Float, extraGap: Float): Stack {
        val block = if (extra > 0f) extra + extraGap else 0f
        val digit = max(1f, min((h - 2 * padY - block) / (2f + rowGap), (w - 2 * padX) * cap / (2f * adv)))
        val top = (h - digit * (2f + rowGap) - block) / 2f
        val hour = top + digit
        val minute = hour + digit * (1f + rowGap)
        return Stack(digit / cap, hour, minute, minute + extraGap)
    }

    class Line(val size: Float, val base: Float, val below: Float)

    /** One line of [units] widths at text size 1, with [extra] pixels of date under it. [share] = how much of the height digits may use. */
    fun line(w: Float, h: Float, padX: Float, padY: Float, cap: Float, units: Float, share: Float, extra: Float, extraGap: Float): Line {
        val block = if (extra > 0f) extra + extraGap else 0f
        val digit = max(1f, min((h - 2 * padY - block) * share, (w - 2 * padX) * cap / units))
        val top = (h - digit - block) / 2f
        return Line(digit / cap, top + digit, top + digit + extraGap)
    }
}

/**
 * Draws every face of the Clock Styles widget. Used by the widget itself and, scaled down, by the previews in
 * Look & Feel, so a preview always shows the real thing.
 */
internal class ClockPainter {
    companion object {
        val STYLES = listOf(
            "matrix" to "Dot Matrix", "thin" to "Thin Stacked", "stacked" to "Stacked", "slim" to "Slim", "condensed" to "Condensed", "cards" to "Cards", "column" to "Column",
            "bold" to "Bold", "twotone" to "Two-tone", "editorial" to "Editorial",
            "words" to "In Words", "segment" to "Segment", "rings" to "Rings", "flip" to "Flip Cards", "minimal" to "Minimal Analog",
            "timeline" to "Day Progress", "tiles" to "Twin Tiles", "almanac" to "Almanac", "divider" to "Divider", "orbit" to "Orbit"
        )
        val MOTIONS = listOf("roll" to "Roll", "flip" to "Flip", "fade" to "Fade", "none" to "None")
        val ALIGNS = listOf("auto" to "Auto", "left" to "Left", "center" to "Middle", "right" to "Right")
        val COLOURS = listOf("auto" to "Automatic", "accent" to "Accent", "warm" to "Warm")

        /** Faces without a card. */
        val ON_WALLPAPER = setOf("thin")

        private const val WARM = 0xFFF2DCC6.toInt()
        private const val WARM_DARK = 0xFF4E3421.toInt()

        // Seven-segment bit masks: a b c d e f g
        private val SEG = intArrayOf(0b1111110, 0b0110000, 0b1101101, 0b1111001, 0b0110011, 0b1011011, 0b1011111, 0b1110000, 0b1111111, 0b1111011)
    }

    var style = "stacked"
    var motion = "roll"
    var align = "auto"
    var colour = "auto"
    var showDate = true
    var is24 = false
    var ink = Contrast.WHITE
    var ink2 = 0xB3FFFFFF.toInt()
    var accent = Palette.accent
    /** Straight on the wallpaper: digits get a soft shadow. */
    var bare = false
    /** Plain solid card: dates may use the accent colour. */
    var solid = false

    /** HHMM now, and before the change that is being animated ([roll] 0 to 1). */
    var shown = ""
    var previous = ""
    var roll = 1f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val bounds = Rect()
    private var isSmall = false
    private var isSlim = false
    private var digit = Contrast.WHITE
    private val moving get() = roll < 1f && previous.isNotEmpty() && motion != "none"

    private fun lightInk() = Contrast.luminance(ink) > 0.4
    private fun warm() = if (lightInk()) WARM else WARM_DARK

    fun draw(c: Canvas, w: Float, h: Float, cal: Calendar) {
        isSmall = w < h * 1.45f
        isSlim = h < 120f.dp
        digit = when (colour) { "accent" -> accent; "warm" -> warm(); else -> if (style in ON_WALLPAPER) warm() else ink }
        p.style = Paint.Style.FILL
        shadow(1f)
        when (style) {
            "matrix" -> drawMatrix(c, w, h, cal)
            "almanac" -> drawAlmanac(c, w, h, cal)
            "divider" -> drawDivider(c, w, h, cal)
            "orbit" -> drawOrbit(c, w, h, cal)
            "thin" -> drawThin(c, w, h, cal)
            "slim" -> drawLine(c, w, h, cal, Fonts.condensedLight, 0.9f, digit, digit)
            "condensed" -> if (isSmall && !isSlim) drawStack(c, w, h, cal, Fonts.condensedBold, 12f.dp, 0.16f, digit, digit, Paint.Align.CENTER)
                else drawLine(c, w, h, cal, Fonts.condensedBold, 1f, digit, digit)
            "cards" -> drawCards(c, w, h, cal)
            "column" -> drawColumn(c, w, h, cal)
            "words" -> drawWords(c, w, h, cal)
            "segment" -> drawSegment(c, w, h, cal)
            "rings" -> drawRings(c, w, h, cal)
            "flip" -> drawFlip(c, w, h, cal)
            "minimal" -> drawMinimal(c, w, h, cal)
            "timeline" -> drawDayProgress(c, w, h, cal)
            "tiles" -> drawTiles(c, w, h)
            else -> drawDigits(c, w, h, cal)
        }
        tp.letterSpacing = 0f
        tp.clearShadowLayer()
    }

    /** Five columns per digit, seven rows, and a single red separator. */
    private val pixels = arrayOf(
        intArrayOf(14, 17, 17, 17, 17, 17, 14),
        intArrayOf(4, 12, 4, 4, 4, 4, 14),
        intArrayOf(14, 17, 1, 2, 4, 8, 31),
        intArrayOf(30, 1, 1, 14, 1, 1, 30),
        intArrayOf(2, 6, 10, 18, 31, 2, 2),
        intArrayOf(31, 16, 16, 30, 1, 1, 30),
        intArrayOf(14, 16, 16, 30, 17, 17, 14),
        intArrayOf(31, 1, 2, 4, 8, 8, 8),
        intArrayOf(14, 17, 17, 14, 17, 17, 14),
        intArrayOf(14, 17, 17, 15, 1, 1, 14)
    )

    private fun drawMatrix(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val stacked = w < h * 1.32f
        val date = showDate && !stacked && w < h * 3.4f
        val cell = if (stacked) min(w / 14f, h / 18f) else min(w / 27f, h / if (date) 12f else 9.2f)
        val cx = start(side(Paint.Align.CENTER), w, w * .04f, cell * (if (stacked) 11 else 25)) + cell * (if (stacked) 5.5f else 12.5f)
        val cy = h * if (date) .416f else .50f
        for (i in 0..3) {
            val x0 = cx + cell * (if (stacked) (i % 2) * 6 - 5 else i * 6 - 12 + if (i > 1) 2 else 0)
            val y0 = cy + cell * (if (stacked) (i / 2) * 8 - 7 else -3)
            val numeral = shown.getOrNull(i)?.digitToIntOrNull() ?: 0
            val before = previous.getOrNull(i)?.digitToIntOrNull() ?: numeral
            for (row in 0..6) {
                val progress = if (!moving) 1f else if (motion == "fade") roll else (roll * 1.8f - row * .13f).coerceIn(0f, 1f)
                for (col in 0..4) {
                    val bit = 1 shl (4 - col)
                    val start = if (pixels[before][row] and bit != 0) 1f else 0f
                    val end = if (pixels[numeral][row] and bit != 0) 1f else 0f
                    val bright = start + (end - start) * progress
                    p.color = withAlpha(digit, .08f + .92f * bright)
                    c.drawCircle(x0 + col * cell, y0 + row * cell, cell * (.23f + .19f * bright), p)
                }
            }
        }
        p.color = 0xFFFF3939.toInt()
        c.drawCircle(cx, cy, cell * .53f, p)
        if (date) {
            tp.letterSpacing = .16f
            text(c, dateLine(cal), w / 2, h * .87f, min(13f.sp, h * .116f), ink2, Fonts.semibold, Paint.Align.CENTER, w * .84f)
        }
    }

    /** Narrow digits in a left-hand column with a tear-off calendar on the right. */
    private val almanacFont = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
    private fun drawAlmanac(c: Canvas, w: Float, h: Float, cal: Calendar) {
        if (!showDate) { drawStack(c, w, h, cal, Fonts.condensedBold, 10f.dp, .16f, digit, ink2, Paint.Align.CENTER); return }
        val width = min(w * .85f, h * 2.15f)
        val center = start(side(Paint.Align.CENTER), w, w * .075f, width) + width * .5f
        val size = min(h * .49f, width * .44f)
        val x = center - width * .26f
        tp.textAlign = Paint.Align.CENTER
        tp.typeface = almanacFont
        tp.textSize = size
        tp.color = digit
        c.drawText(shown.take(2), x, h * .48f, tp)
        tp.color = ink2
        c.drawText(shown.takeLast(2), x, h * .48f + size * .83f, tp)
        val dx = center + width * .248f
        val unit = min(width * .39f, h * .78f)
        val day = DateFormat.format("EEE", cal).toString().uppercase(Locale.getDefault())
        val month = DateFormat.format("MMM", cal).toString().uppercase(Locale.getDefault())
        p.color = withAlpha(accent, .16f)
        c.drawRoundRect(dx - unit * .5f, h * .5f - unit * .56f, dx + unit * .5f, h * .5f + unit * .56f, unit * .19f, unit * .19f, p)
        text(c, day, dx, h * .5f - unit * .275f, unit * .166f, ink, Fonts.bold, Paint.Align.CENTER, unit * .88f)
        text(c, cal.get(Calendar.DAY_OF_MONTH).toString(), dx, h * .5f + unit * .16f, unit * .46f, ink, Fonts.bold, Paint.Align.CENTER)
        text(c, month, dx, h * .5f + unit * .409f, unit * .166f, ink, Fonts.medium, Paint.Align.CENTER, unit * .88f)
    }

    private fun drawDivider(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val size = min(w * .296f, h * .56f)
        val x = start(side(Paint.Align.CENTER), w, w * .075f, size * 2.84f) + size * 1.42f
        val y = h / 2
        val line = min(size * .75f, h * .35f)
        val gap = size * .125f
        p.strokeWidth = max(1f, size * .018f)
        p.color = accent
        c.drawLine(x, y - line, x, y + line, p)
        text(c, shown.take(2), x - gap, y + size * .346f, size, digit, Fonts.light, Paint.Align.RIGHT)
        text(c, shown.takeLast(2), x + gap, y + size * .346f, size, digit, Fonts.light)
        if (showDate && line < h * .31f) {
            tp.letterSpacing = .13f
            val caption = minOf(h * .099f, w * .092f, 14f.sp)
            text(c, DateFormat.format("EEEE", cal).toString().uppercase(Locale.getDefault()),
                x, y - line - caption * .64f, caption, ink2, Fonts.medium, Paint.Align.CENTER, size * 2.84f)
            text(c, DateFormat.format("d MMMM", cal).toString().uppercase(Locale.getDefault()),
                x, y + line + caption * 1.43f, caption, ink2, Fonts.medium, Paint.Align.CENTER, size * 2.84f)
        }
    }

    /** A single-hand minute dial with a digital hour and orbiting minute marker. */
    private fun drawOrbit(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val wide = showDate && w > h * 1.54f
        val cx = if (wide) w * .29f else w / 2f
        val cy = h / 2
        val r = min(if (wide) w * .227f else w * .392f, h * .39f)
        val minute = cal.get(Calendar.MINUTE)
        for (i in 0 until 60) {
            val angle = Math.toRadians(i * 6.0 - 90.0)
            val x = cx + cos(angle).toFloat() * r
            val y = cy + sin(angle).toFloat() * r
            if (i == minute) {
                p.color = accent
                c.drawCircle(x, y, r * .118f, p)
            } else if (min(kotlin.math.abs(i - minute), 60 - kotlin.math.abs(i - minute)) > 1) {
                p.color = if (i % 5 == 0) ink else withAlpha(ink, .34f)
                c.drawCircle(x, y, r * if (i % 5 == 0) .042f else .019f, p)
            }
        }
        text(c, shown.take(2), cx, cy + r * .07f, r * .82f, digit, Fonts.heavy, Paint.Align.CENTER)
        text(c, shown.takeLast(2), cx, cy + r * .61f, r * .51f, ink2, Fonts.medium, Paint.Align.CENTER)
        if (wide) {
            val x = w * .578f
            val width = w * .366f
            text(c, DateFormat.format("EEEE", cal).toString(), x, cy, min(24f.sp, width * .205f), ink, Fonts.bold, maxW = width)
            text(c, DateFormat.format("d MMM yyyy", cal).toString(), x, cy + min(h * .23f, 24f.dp),
                min(14f.sp, width * .14f), ink2, Fonts.medium, maxW = width)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, tf: Typeface = Fonts.regular, align: Paint.Align = Paint.Align.LEFT, maxW: Float = 0f) {
        tp.textSize = size; tp.color = color; tp.typeface = Fonts.styled(tf); tp.textAlign = align
        val str = if (maxW > 0) TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END).toString() else s
        c.drawText(str, x, y, tp)
    }

    private fun ring(c: Canvas, cx: Float, cy: Float, r: Float, frac: Float, color: Int, stroke: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.strokeCap = Paint.Cap.ROUND
        p.color = (ink and 0x00FFFFFF) or 0x2E000000
        c.drawCircle(cx, cy, r, p)
        p.color = color
        rf.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rf, -90f, 360f * frac.coerceIn(0.005f, 1f), false, p)
        p.style = Paint.Style.FILL
    }

    private fun withAlpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((((color ushr 24) and 0xFF) * a.coerceIn(0f, 1f)).toInt() shl 24)

    private fun shadow(a: Float) {
        if (bare && lightInk()) tp.setShadowLayer(5f.dp, 0f, 1.5f.dp, withAlpha(0x66000000, a)) else tp.clearShadowLayer()
    }

    private fun dateLine(cal: Calendar) = DateFormat.format("EEE, d MMM", cal).toString().uppercase(Locale.getDefault())
    /** "Wed, Dec 9" */
    private fun softDate(cal: Calendar) = DateFormat.format("EEE, MMM d", cal).toString()

    private fun side(default: Paint.Align) = when (align) { "left" -> Paint.Align.LEFT; "center" -> Paint.Align.CENTER; "right" -> Paint.Align.RIGHT; else -> default }

    /** Where something [width] wide starts. */
    private fun start(a: Paint.Align, w: Float, pad: Float, width: Float) = when (a) { Paint.Align.LEFT -> pad; Paint.Align.RIGHT -> w - pad - width; else -> (w - width) / 2f }
    private fun anchor(a: Paint.Align, w: Float, pad: Float) = when (a) { Paint.Align.LEFT -> pad; Paint.Align.RIGHT -> w - pad; else -> w / 2f }

    // ---------------------------------------------------------------- moving digits

    /** One digit while the time changes: the old one leaves, the new one arrives. */
    private fun phase(c: Canvas, s: String, x: Float, base: Float, size: Float, color: Int, arriving: Boolean) {
        val a = if (arriving) roll else 1f - roll
        when (motion) {
            "flip" -> {
                val open = if (arriving) 2f * roll - 1f else 1f - 2f * roll
                if (open <= 0.02f) return
                c.save(); c.scale(1f, open, x, base - size * 0.36f)
                tp.color = color; shadow(1f); c.drawText(s, x, base, tp)
                c.restore()
            }
            "fade" -> { tp.color = withAlpha(color, a); shadow(a); c.drawText(s, x, base, tp) }
            else -> {
                val travel = size * 0.9f
                tp.color = withAlpha(color, a); shadow(a)
                c.drawText(s, x, if (arriving) base + travel * (1f - roll) else base - travel * roll, tp)
            }
        }
        shadow(1f)
    }

    /** Draws digit [i] of the time, moving when it changed this minute. */
    private fun rollChar(c: Canvas, i: Int, x: Float, baseline: Float, size: Float, color: Int, tf: Typeface) {
        val now = shown.getOrNull(i)?.toString() ?: return
        val old = previous.getOrNull(i)?.toString()
        tp.textSize = size; tp.typeface = Fonts.styled(tf); tp.textAlign = Paint.Align.CENTER
        if (!moving || old == null || old == now) { tp.color = color; c.drawText(now, x, baseline, tp); return }
        c.save()
        c.clipRect(x - size, baseline - size * 1.05f, x + size, baseline + size * 0.3f)
        phase(c, old, x, baseline, size, color, false)
        phase(c, now, x, baseline, size, color, true)
        c.restore()
    }

    /** Digit proportions of a font at text size 1. */
    private class Metrics(val cap: Float, val adv: Float, val bearing: Float, val colon: Float)
    private var metricsFont: Typeface? = null
    private var metricsNow = Metrics(0.71f, 0.56f, 0.05f, 0.24f)
    private fun metrics(tf: Typeface): Metrics {
        if (tf === metricsFont) return metricsNow
        tp.typeface = tf; tp.textSize = 400f
        tp.getTextBounds("0", 0, 1, bounds)
        metricsNow = Metrics((-bounds.top / 400f).coerceIn(0.4f, 1.1f), (tp.measureText("0") / 400f).coerceIn(0.2f, 1.2f), (bounds.left / 400f).coerceIn(0f, 0.2f), tp.measureText(":") / 400f)
        metricsFont = tf
        return metricsNow
    }

    /** A run of digits (and a colon) in its own font. Only the digits that changed move; a longer or shorter hour changes as a whole. */
    private fun run(c: Canvas, old: String, now: String, tf: Typeface, m: Metrics, a: Paint.Align, w: Float, pad: Float, base: Float, size: Float, room: Float, color: (String, Int) -> Int) {
        tp.typeface = tf; tp.textSize = size; tp.textAlign = Paint.Align.CENTER
        fun wide(ch: Char) = (if (ch == ':') m.colon else m.adv) * size
        fun each(s: String, f: (Int, Float) -> Unit) {
            val total = s.sumOf { wide(it).toDouble() }.toFloat()
            // The first digit's own margin is taken off, so it lines up with the date below
            var x = start(a, w, pad - if (a == Paint.Align.CENTER) 0f else m.bearing * size, total)
            for (i in s.indices) { val cw = wide(s[i]); f(i, x + cw / 2f); x += cw }
        }
        fun y(ch: Char) = if (ch == ':') base - size * 0.07f else base
        if (!moving || old.isEmpty() || old == now) { each(now) { i, x -> tp.color = color(now, i); c.drawText(now, i, i + 1, x, y(now[i]), tp) }; return }
        c.save()
        if (motion == "roll") c.clipRect(-size, base - m.cap * size - room, w + size, base + room)
        if (old.length == now.length) each(now) { i, x ->
            if (old[i] == now[i]) { tp.color = color(now, i); c.drawText(now, i, i + 1, x, y(now[i]), tp) }
            else { phase(c, old[i].toString(), x, base, size, color(now, i), false); phase(c, now[i].toString(), x, base, size, color(now, i), true) }
        } else {
            each(old) { i, x -> phase(c, old[i].toString(), x, y(old[i]), size, color(old, i), false) }
            each(now) { i, x -> phase(c, now[i].toString(), x, y(now[i]), size, color(now, i), true) }
        }
        c.restore()
    }

    private fun hour(s: String) = if (s.length < 4) "" else ClockText.hour(s, is24)
    private fun minute(s: String) = if (s.length < 4) "" else s.takeLast(2)
    private fun line(s: String) = if (s.length < 4) "" else hour(s) + ":" + minute(s)

    // ---------------------------------------------------------------- v3.1 faces

    /** Very large thin numerals on the wallpaper, hour above minutes, the date under them. */
    private fun drawThin(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val soft = withAlpha(digit, 0.78f)
        if (isSlim) { drawLine(c, w, h, cal, Fonts.thin, 0.8f, digit, soft, Paint.Align.LEFT, 6f.dp); return }
        drawStack(c, w, h, cal, Fonts.thin, 6f.dp, if (h > 190f.dp) 0.42f else 0.27f, digit, soft, Paint.Align.LEFT)
    }

    private fun drawStack(c: Canvas, w: Float, h: Float, cal: Calendar, tf: Typeface, pad: Float, rowGap: Float, top: Int, bottom: Int, default: Paint.Align) {
        val m = metrics(tf)
        val ds = min(15f.sp, h * 0.115f)
        val big = h > 190f.dp
        val s = ClockLayout.stack(w, h, pad, min(pad, 6f.dp), m.cap, m.adv, rowGap, if (showDate) ds else 0f, if (big) 16f.dp else 10f.dp)
        val a = side(default)
        val room = s.size * m.cap * rowGap / 2f
        run(c, hour(previous), hour(shown), tf, m, a, w, pad, s.hourBase, s.size, room) { _, _ -> top }
        run(c, minute(previous), minute(shown), tf, m, a, w, pad, s.minuteBase, s.size, room) { _, _ -> bottom }
        if (showDate) text(c, softDate(cal), anchor(a, w, pad), s.below + ds * 0.75f, ds, if (bare) ink else ink2, Fonts.medium, a, w - 2 * pad)
    }

    /** One line, H:MM. The date goes under it, or beside it in a one-row widget. */
    private fun drawLine(c: Canvas, w: Float, h: Float, cal: Calendar, tf: Typeface, share: Float, left: Int, right: Int, default: Paint.Align = Paint.Align.CENTER, pad: Float = 14f.dp) {
        val m = metrics(tf)
        val a = side(default)
        val units = m.adv * 4 + m.colon
        val colour = { s: String, i: Int -> if (i > s.indexOf(':')) right else left }
        if (!isSlim) {
            val ds = min(15f.sp, h * 0.115f)
            val l = ClockLayout.line(w, h, pad, 10f.dp, m.cap, units, share, if (showDate) ds else 0f, if (h > 190f.dp) 18f.dp else 13f.dp)
            run(c, line(previous), line(shown), tf, m, a, w, pad, l.base, l.size, l.size * 0.14f, colour)
            if (showDate) text(c, softDate(cal), anchor(a, w, pad), l.below + ds * 0.75f, ds, if (bare) ink else ink2, Fonts.medium, a, w - 2 * pad)
            return
        }
        val l = ClockLayout.line(w, h, pad, 4f.dp, m.cap, units, min(share, 0.82f), 0f, 0f)
        var size = l.size
        val date = softDate(cal)
        val ds = min(15f.sp, h * 0.3f)
        tp.typeface = Fonts.styled(Fonts.medium); tp.textSize = ds
        val dw = tp.measureText(date)
        val now = line(shown)
        fun time(sz: Float) = now.sumOf { (if (it == ':') m.colon else m.adv).toDouble() }.toFloat() * sz
        val gap = 14f.dp
        var beside = showDate
        if (beside && time(size) + gap + dw > w - 2 * pad) {
            // Give the time up to a fifth of its size, or leave the date out
            val fit = size * (w - 2 * pad - gap - dw) / time(size)
            if (fit >= size * 0.8f) size = fit else beside = false
        }
        val base = h / 2f + size * m.cap / 2f
        val total = time(size) + if (beside) gap + dw else 0f
        val x = start(a, w, pad, total)
        run(c, line(previous), now, tf, m, Paint.Align.LEFT, w, x, base, size, size * 0.14f, colour)
        if (beside) text(c, date, x + time(size) + gap, base, ds, if (bare) ink else ink2, Fonts.medium)
    }

    /** Hour and minutes on two cards, the hour in your accent colour. */
    private fun drawCards(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val pad = if (isSlim) 8f.dp else 12f.dp
        val gap = 7f.dp
        val ds = min(13.5f.sp, h * if (isSlim) 0.27f else 0.1f)
        val under = showDate && !isSlim
        val bottom = h - pad - if (under) ds * 1.15f + 6f.dp else 0f
        val upright = isSmall && !isSlim
        val ch = if (upright) (bottom - pad - gap) / 2f else bottom - pad
        val cw = if (upright) w - 2 * pad else min((w - 2 * pad - gap) / 2f, ch * 1.55f)
        val a = side(if (isSlim) Paint.Align.LEFT else Paint.Align.CENTER)
        var x = if (upright) pad else start(a, w, pad, cw * 2 + gap)
        val date = softDate(cal)
        if (isSlim && showDate) {
            tp.typeface = Fonts.styled(Fonts.medium); tp.textSize = ds
            val dw = tp.measureText(date)
            val total = cw * 2 + gap + 12f.dp + dw
            if (total <= w - 2 * pad) {
                x = start(a, w, pad, total)
                text(c, date, x + cw * 2 + gap + 12f.dp, h / 2f + ds * 0.36f, ds, ink2, Fonts.medium)
            }
        }
        val tf = Fonts.styled(Fonts.semibold)
        val m = metrics(tf)
        val size = min(ch * 0.52f / m.cap, cw * 0.74f / (m.adv * 2))
        val fill = if (colour == "warm") warm() else accent
        val on = Contrast.symbol(fill)
        val rad = min(cw, ch) * 0.28f
        for (i in 0..1) {
            val l = if (upright) x else x + i * (cw + gap)
            val t = if (upright) pad + i * (ch + gap) else pad
            p.color = if (i == 0) fill else (ink and 0x00FFFFFF) or 0x24000000
            rf.set(l, t, l + cw, t + ch)
            c.drawRoundRect(rf, rad, rad, p)
            c.save(); c.translate(l, 0f)
            run(c, if (i == 0) hour(previous) else minute(previous), if (i == 0) hour(shown) else minute(shown), tf, m, Paint.Align.CENTER, cw, 0f,
                t + ch / 2f + size * m.cap / 2f, size, (ch - size * m.cap) / 2f) { _, _ -> if (i == 0) on else ink }
            c.restore()
        }
        if (under) text(c, date, anchor(a, w, pad + 2f.dp), h - pad - ds * 0.15f, ds, ink2, Fonts.semibold, a, w - 2 * pad)
    }

    /** Hour, minutes, weekday and date in one column beside an accent line. */
    private fun drawColumn(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val tf = Fonts.styled(Fonts.medium)
        if (isSlim) { drawLine(c, w, h, cal, tf, 0.72f, digit, if (colour == "accent") ink else accent, Paint.Align.LEFT); return }
        val m = metrics(tf)
        val a = side(Paint.Align.LEFT)
        val edge = 14f.dp
        val pad = if (a == Paint.Align.CENTER) edge else edge + 15f.dp
        val s1 = min(15f.sp, h * 0.105f); val s2 = s1 * 0.88f
        val extra = if (showDate) s1 + s2 * 1.35f else 0f
        val s = ClockLayout.stack(w, h, pad, edge, m.cap, m.adv, 0.24f, extra, if (h > 190f.dp) 15f.dp else 9f.dp)
        val room = s.size * m.cap * 0.12f
        if (a != Paint.Align.CENTER) {
            val t = s.hourBase - s.size * m.cap
            val b = if (showDate) s.below + extra else s.minuteBase
            val x = if (a == Paint.Align.LEFT) edge else w - edge - 4f.dp
            p.color = accent
            c.drawRoundRect(x, t, x + 4f.dp, b, 2f.dp, 2f.dp, p)
        }
        run(c, hour(previous), hour(shown), tf, m, a, w, pad, s.hourBase, s.size, room) { _, _ -> digit }
        run(c, minute(previous), minute(shown), tf, m, a, w, pad, s.minuteBase, s.size, room) { _, _ -> withAlpha(digit, 0.72f) }
        if (!showDate) return
        val x = anchor(a, w, pad)
        text(c, DateFormat.format("EEEE", cal).toString(), x, s.below + s1 * 0.8f, s1, ink, Fonts.semibold, a, w - pad - edge)
        text(c, DateFormat.format("d MMMM", cal).toString(), x, s.below + s1 * 0.8f + s2 * 1.35f, s2, ink2, Fonts.medium, a, w - pad - edge)
    }

    // ---------------------------------------------------------------- v3.0 faces

    private fun drawDigits(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val s = style
        val pad = 14f.dp
        // The second colour of Two-tone stays different when the digits use the accent themselves
        val second = if (colour == "accent") ink else accent
        // Small (2x2) is square, so the digits stack; wider sizes show HH:MM on one line
        val stacked = isSmall && !isSlim && s != "editorial"
        if (stacked) {
            // HH over MM, big and tight
            val size = min(h * 0.43f, w * 0.42f)
            val tf = if (s == "bold") Fonts.heavy else Fonts.bold
            val cw = size * 0.6f
            val cx = when (side(Paint.Align.CENTER)) { Paint.Align.LEFT -> pad + cw; Paint.Align.RIGHT -> w - pad - cw; else -> w / 2f }
            val y1 = h / 2f - size * 0.06f
            val y2 = y1 + size * 0.86f
            rollChar(c, 0, cx - cw / 2, y1, size, digit, tf)
            rollChar(c, 1, cx + cw / 2, y1, size, digit, tf)
            val minuteColor = if (s == "twotone") second else digit
            rollChar(c, 2, cx - cw / 2, y2, size, minuteColor, tf)
            rollChar(c, 3, cx + cw / 2, y2, size, minuteColor, tf)
            return
        }
        // One line: HH:MM, then the date
        val dated = showDate && !isSlim
        val size = if (isSlim) min(h * 0.62f, (w - pad * 2) * .22f) else min(h * (if (dated) 0.5f else 0.6f), w * 0.24f)
        val tf = when (s) { "bold" -> Fonts.heavy; "editorial" -> android.graphics.Typeface.create(android.graphics.Typeface.SERIF, 400, false); else -> Fonts.semibold }
        val cw = size * 0.62f
        val colon = size * 0.34f
        val total = cw * 4 + colon
        val a = side(Paint.Align.CENTER)
        var x = (if (isSlim) pad else start(a, w, pad, total)) + cw / 2
        val base = if (isSlim || !dated) h / 2 + size * 0.36f else h * 0.56f
        for (i in 0..3) {
            val col = if (s == "twotone" && i >= 2) second else digit
            rollChar(c, i, x, base, size, col, tf)
            x += cw
            if (i == 1) {
                // Pulsing separator: dimmed on odd seconds isn't worth a redraw each second, so it stays solid
                p.color = if (s == "twotone") second else digit
                val dx = x - cw / 2 + colon / 2
                c.drawCircle(dx, base - size * 0.5f, size * 0.055f, p)
                c.drawCircle(dx, base - size * 0.18f, size * 0.055f, p)
                x += colon
            }
        }
        if (!showDate) return
        if (isSlim) {
            text(c, dateLine(cal), w - pad, h / 2 + 5f.sp, 13f.sp, ink2, Fonts.semibold, Paint.Align.RIGHT, max(1f, w - total - 2 * pad - 8f.dp))
        } else {
            tp.letterSpacing = if (s == "editorial") 0.25f else 0.08f
            text(c, if (s == "editorial") DateFormat.format("EEEE  ·  d MMMM", cal).toString().uppercase(Locale.getDefault()) else dateLine(cal),
                anchor(a, w, pad), h - pad, 12.5f.sp, if (s == "editorial" && solid) accent else ink2, Fonts.semibold, a, w - 2 * pad)
            tp.letterSpacing = 0f
        }
    }

    private fun drawWords(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val pad = 16f.dp
        val words = ClockText.inWords(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        tp.typeface = Fonts.styled(Fonts.bold); tp.color = digit; tp.textAlign = Paint.Align.LEFT; shadow(1f)
        tp.textSize = if (isSlim) h * 0.34f else if (isSmall) min(w, h) * 0.17f else h * 0.2f
        val avail = (w - 2 * pad).toInt().coerceAtLeast(1)
        val layout = android.text.StaticLayout.Builder.obtain(words.replaceFirstChar { it.uppercase() }, 0, words.length, tp, avail)
            .setMaxLines(if (isSlim) 1 else 4).setEllipsize(android.text.TextUtils.TruncateAt.END).setLineSpacing(0f, 0.95f).build()
        c.save()
        val top = if (isSlim || !showDate) (h - layout.height) / 2 else pad
        c.translate(pad, top)
        layout.draw(c)
        c.restore()
        if (!isSlim && showDate) text(c, dateLine(cal), pad, h - pad, 12f.sp, if (solid) accent else ink2, Fonts.semibold)
    }

    private fun drawSegment(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val digitH = if (isSlim) h * 0.6f else min(h * 0.5f, w * 0.34f)
        val digitW = digitH * 0.52f
        val th = digitH * 0.11f
        val gap = digitW * 0.32f
        val total = digitW * 4 + gap * 4
        var x = (w - total) / 2
        val y = if (isSlim || !showDate) (h - digitH) / 2 else h * 0.18f
        val on = if (colour == "warm") digit else accent
        val off = (ink and 0x00FFFFFF) or 0x12000000
        for (i in 0..3) {
            val d = shown.getOrNull(i)?.digitToIntOrNull() ?: 0
            seg(c, x, y, digitW, digitH, th, SEG[d], on, off)
            x += digitW + gap
            if (i == 1) {
                p.color = on
                c.drawCircle(x - gap / 2 + gap / 2, y + digitH * 0.32f, th * 0.6f, p)
                c.drawCircle(x - gap / 2 + gap / 2, y + digitH * 0.68f, th * 0.6f, p)
                x += gap
            }
        }
        if (!isSlim && showDate) {
            tp.letterSpacing = 0.15f
            text(c, dateLine(cal), w / 2, h - 14f.dp, 12f.sp, ink2, Fonts.semibold, Paint.Align.CENTER)
            tp.letterSpacing = 0f
        }
    }

    private fun seg(c: Canvas, x: Float, y: Float, dw: Float, dh: Float, t: Float, mask: Int, on: Int, off: Int) {
        val half = dh / 2
        // a, b, c, d, e, f, g as rounded bars
        val bars = arrayOf(
            floatArrayOf(x + t, y, x + dw - t, y + t),
            floatArrayOf(x + dw - t, y + t, x + dw, y + half - t / 2),
            floatArrayOf(x + dw - t, y + half + t / 2, x + dw, y + dh - t),
            floatArrayOf(x + t, y + dh - t, x + dw - t, y + dh),
            floatArrayOf(x, y + half + t / 2, x + t, y + dh - t),
            floatArrayOf(x, y + t, x + t, y + half - t / 2),
            floatArrayOf(x + t, y + half - t / 2, x + dw - t, y + half + t / 2)
        )
        for (k in 0..6) {
            p.color = if ((mask shr (6 - k)) and 1 == 1) on else off
            val b = bars[k]
            rf.set(b[0], b[1], b[2], b[3])
            c.drawRoundRect(rf, t / 2, t / 2, p)
        }
    }

    private fun drawRings(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val hr = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
        val mn = cal.get(Calendar.MINUTE).toFloat()
        val day = cal.get(Calendar.DAY_OF_MONTH) / cal.getActualMaximum(Calendar.DAY_OF_MONTH).toFloat()
        val cy = h / 2f
        val r = min(w, h) / 2f - 12f.dp
        val cx = if (isSmall) w / 2f else 12f.dp + r + 4f.dp
        val st = r * 0.14f
        ring(c, cx, cy, r, mn / 60f, accent, st)
        ring(c, cx, cy, r - st * 1.5f, hr / 12f, Palette.pink, st)
        ring(c, cx, cy, r - st * 3f, day, Palette.green, st)
        val t = DateFormat.format(if (is24) "HH:mm" else "h:mm", cal).toString()
        if (isSmall) {
            text(c, t, cx, cy + r * 0.12f, r * 0.34f, digit, Fonts.bold, Paint.Align.CENTER)
        } else if (isSlim) {
            val x = cx + r + 14f.dp
            val ts = min(h * 0.44f, 30f.sp)
            text(c, t, x, cy + ts * 0.36f, ts, digit, Fonts.bold)
            val used = x + tp.measureText(t) + 10f.dp
            if (showDate) text(c, dateLine(cal), w - 14f.dp, cy + 4.5f.sp, min(12.5f.sp, h * 0.28f), ink2, Fonts.semibold, Paint.Align.RIGHT, max(1f, w - 14f.dp - used))
        } else {
            val x = cx + r + 18f.dp
            val ts = minOf(h * 0.32f, 44f.sp, (w - x - 10f.dp) * 0.38f)
            text(c, t, x, if (showDate) cy + 4f.dp else cy + ts * 0.36f, ts, digit, Fonts.bold)
            if (showDate) text(c, dateLine(cal), x, cy + 26f.dp, 12.5f.sp, ink2, Fonts.semibold, maxW = w - x - 12f.dp)
        }
    }

    private fun drawFlip(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val pad = 12f.dp
        val small = isSmall && !isSlim
        val cardW: Float; val cardH: Float
        if (small) { cardW = (w - pad * 3) / 2; cardH = (h - pad * 3) / 2 } else { cardW = (w - pad * 5) / 4; cardH = h - pad * 2 }
        val bg = if (Palette.dark) 0xFF2C2C2E.toInt() else 0xFF1C1C1E.toInt()
        for (i in 0..3) {
            val col = if (small) i % 2 else i
            val row = if (small) i / 2 else 0
            val x = pad + col * (cardW + pad) + if (!small && i >= 2) 0f else 0f
            val y = pad + row * (cardH + pad)
            p.color = bg
            rf.set(x, y, x + cardW, y + cardH)
            c.drawRoundRect(rf, 10f.dp, 10f.dp, p)
            // Flip: the card squashes to its hinge and opens again with the new digit
            val sy = if (moving && previous.getOrNull(i) != shown.getOrNull(i)) kotlin.math.abs(1f - 2f * roll).coerceAtLeast(0.02f) else 1f
            val digit = (if (moving && roll < 0.5f && previous.getOrNull(i) != shown.getOrNull(i)) previous.getOrNull(i) else shown.getOrNull(i))?.toString() ?: ""
            c.save()
            c.scale(1f, sy, x + cardW / 2, y + cardH / 2)
            val ds = min(cardH * 0.68f, cardW * 1.15f)
            text(c, digit, x + cardW / 2, y + cardH / 2 + ds * 0.35f, ds, if (colour == "auto") 0xFFF2F2F7.toInt() else Contrast.readable(this.digit, intArrayOf(bg), 3.0), Fonts.bold, Paint.Align.CENTER)
            c.restore()
            p.color = 0x55000000
            c.drawRect(x, y + cardH / 2 - 0.75f.dp, x + cardW, y + cardH / 2 + 0.75f.dp, p)
        }
    }

    private fun drawMinimal(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val cx = if (isSmall || !showDate) w / 2f else min(w, h) / 2f + 6f.dp
        val cy = h / 2f
        val r = min(w, h) / 2f - 14f.dp
        p.style = Paint.Style.FILL
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90)
            val big = i % 5 == 0
            p.color = if (big) ink else (ink and 0x00FFFFFF) or 0x44000000
            val rr = if (big) r * 0.045f else r * 0.018f
            c.drawCircle(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r, rr, p)
        }
        val hr = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
        val mn = cal.get(Calendar.MINUTE).toFloat()
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.color = digit; p.strokeWidth = r * 0.09f
        hand(c, cx, cy, hr * 30f, r * 0.5f)
        p.color = accent; p.strokeWidth = r * 0.055f
        hand(c, cx, cy, mn * 6f, r * 0.8f)
        p.style = Paint.Style.FILL
        p.color = ink; c.drawCircle(cx, cy, r * 0.07f, p)
        if (!isSmall && showDate) {
            val x = cx + r + 22f.dp
            text(c, DateFormat.format("EEEE", cal).toString(), x, cy - 4f.dp, 20f.sp, ink, Fonts.bold, maxW = w - x - 10f.dp)
            text(c, DateFormat.format("d MMMM", cal).toString(), x, cy + 20f.dp, 14f.sp, ink2, Fonts.medium, maxW = w - x - 10f.dp)
        }
    }

    private fun hand(c: Canvas, cx: Float, cy: Float, deg: Float, len: Float) {
        val a = Math.toRadians(deg - 90.0)
        c.drawLine(cx, cy, cx + cos(a).toFloat() * len, cy + sin(a).toFloat() * len, p)
    }

    private fun drawDayProgress(c: Canvas, w: Float, h: Float, cal: Calendar) {
        val fraction = (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) / 1440f
        val pad = w * .09f
        if (isSlim) {
            // One row: time, date, and the day as a line under both
            val ts = min(h * .42f, 30f.sp)
            text(c, shown.take(2) + ":" + shown.takeLast(2), pad, h * .58f, ts, digit, Fonts.bold)
            val used = pad + tp.measureText("00:00") + 10f.dp
            if (showDate) text(c, dateLine(cal), w - pad, h * .56f, min(13f.sp, h * .27f), ink2, Fonts.semibold, Paint.Align.RIGHT, max(1f, w - pad - used))
        }
        val size = min(h * .36f, w * .27f)
        if (showDate && !isSlim) text(c, dateLine(cal), w / 2, h * .24f, min(14f.sp, h * .15f), ink2, Fonts.semibold, Paint.Align.CENTER, w - 2 * pad)
        if (!isSlim) text(c, shown.take(2) + ":" + shown.takeLast(2), w / 2, h * (if (showDate) .66f else .56f), size, digit, Fonts.bold, Paint.Align.CENTER, w - 2 * pad)
        val y = h * .81f
        val r = min(4f.dp, h * .037f)
        p.style = Paint.Style.FILL
        p.color = (ink and 0x00ffffff) or 0x25000000
        c.drawRoundRect(pad, y - r, w - pad, y + r, r, r, p)
        p.color = accent
        val end = pad + fraction * (w - pad * 2)
        c.drawRoundRect(pad, y - r, end, y + r, r, r, p)
        c.drawCircle(end, y, r * 1.6f, p)
    }

    private fun drawTiles(c: Canvas, w: Float, h: Float) {
        val size = min(w * .422f, h * .79f)
        val y = h * .5f
        val font = size * .59f
        for (i in 0..1) {
            val x = w * .5f + (if (i == 0) -.53f else .53f) * size
            p.style = Paint.Style.FILL
            p.color = if (i == 0) (ink and 0x00ffffff) or 0x19000000 else (accent and 0x00ffffff) or 0x46000000
            c.drawRoundRect(x - size / 2, y - size / 2, x + size / 2, y + size / 2, size * .25f, size * .25f, p)
            for (j in 0..1) rollChar(c, i * 2 + j, x + (j - .5f) * font * .61f, y + font * .36f, font, digit, Fonts.heavy)
        }
    }
}
