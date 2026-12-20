package com.nimbus.launcher.ui.widgets

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.format.DateFormat
import android.view.animation.DecelerateInterpolator
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.haptic
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * v3.0 "Advanced" widgets, all drawn with Canvas like the rest of Tubelight (no view hierarchy):
 *  - Clock Styles: customizable clock faces with rolling digits
 *  - Stopwatch: start, pause, lap and reset right on the Home Screen
 *  - World Clock: your cities with day/night dials
 *  - Countdown: days until a date you pick
 *  - Noughts & Crosses: a quick game against Tubelight
 */

// ------------------------------------------------------------------------------------------ Clock Styles

/** One clock widget, many faces (drawn by [ClockPainter]). Style and options: hold the widget, or Look & Feel. */
@SuppressLint("ViewConstructor")
class StyleClockWidget(L: Launcher) : WidgetView(L) {
    companion object {
        const val PREF = "clock_style"
        const val MOTION = "clock_anim"
        const val ALIGN = "clock_align"
        const val DATE = "clock_date"
        const val COLOUR = "clock_color"
        val STYLES get() = ClockPainter.STYLES
        fun inWords(h24: Int, m: Int) = ClockText.inWords(h24, m)
    }

    private val painter = ClockPainter()
    private var anim: ValueAnimator? = null

    /** The thin face is drawn straight on the wallpaper, like a Lock Screen clock. */
    override val plainBackground get() = painter.style in ClockPainter.ON_WALLPAPER

    private fun readOptions() {
        val sp = L.prefs.sp
        painter.style = sp.getString(PREF, "stacked") ?: "stacked"
        painter.motion = sp.getString(MOTION, "roll") ?: "roll"
        painter.align = sp.getString(ALIGN, "auto") ?: "auto"
        painter.showDate = sp.getBoolean(DATE, true)
        painter.colour = sp.getString(COLOUR, "auto") ?: "auto"
    }

    override fun refresh() {
        readOptions()
        val t = ClockText.digits(Calendar.getInstance(), DateFormat.is24HourFormat(L))
        val old = painter.shown
        if (old.isNotEmpty() && t != old && painter.motion != "none" && !Anim.reduceMotion && isAttachedToWindow) {
            painter.previous = old
            painter.roll = 0f
            anim?.cancel()
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = Anim.d(520)
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { painter.roll = it.animatedValue as Float; invalidate() }
                start()
            }
        } else if (t != old) { anim?.cancel(); painter.roll = 1f }
        painter.shown = t
        invalidate()
    }

    override fun onDetachedFromWindow() { anim?.cancel(); painter.roll = 1f; super.onDetachedFromWindow() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val now = Calendar.getInstance()
        painter.is24 = DateFormat.is24HourFormat(L)
        if (painter.shown.isEmpty()) { readOptions(); painter.shown = ClockText.digits(now, painter.is24) }
        val bare = plainBackground
        painter.ink = if (bare) Glass.contentColor else ink
        painter.ink2 = if (bare) Glass.contentColor2 else text2
        painter.accent = if (bare) Palette.accent else accentInk
        painter.bare = bare || Glass.widgetLook == "none"
        painter.solid = Glass.solidWidgets
        painter.draw(c, w, h, now)
        contentDescription = DateFormat.getTimeFormat(L).format(now.time) + ", " + DateFormat.format("EEEE d MMMM", now)
    }

    override fun onTap(x: Float, y: Float) = L.openClockApp()

    override fun menu() = listOf(com.nimbus.launcher.ui.overlay.MenuEntry("Clock Style & Options", com.nimbus.launcher.util.Glyph.EDIT) { L.chooseClockStyle() })
}

// ------------------------------------------------------------------------------------------ Stopwatch

/** Stopwatch that keeps running while you're in other apps (it stores when it started, not a live counter). */
@SuppressLint("ViewConstructor")
class StopwatchWidget(L: Launcher) : WidgetView(L) {
    private val sp get() = L.prefs.sp
    private val running get() = sp.getBoolean("sw_running", false)
    private val ticker = object : Runnable {
        override fun run() { if (running && isAttachedToWindow) { invalidate(); postDelayed(this, 47) } }
    }

    private fun elapsed(): Long {
        val acc = sp.getLong("sw_acc", 0L)
        return if (running) acc + (System.currentTimeMillis() - sp.getLong("sw_start", System.currentTimeMillis())) else acc
    }

    private fun laps(): List<Long> = (sp.getString("sw_laps", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }

    fun toggle() {
        val e = sp.edit()
        if (running) e.putLong("sw_acc", elapsed()).putBoolean("sw_running", false)
        else e.putLong("sw_start", System.currentTimeMillis()).putBoolean("sw_running", true)
        e.apply()
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        removeCallbacks(ticker); post(ticker); invalidate()
    }

    fun lapOrReset() {
        if (running) {
            val l = (listOf(elapsed()) + laps()).take(20)
            sp.edit().putString("sw_laps", l.joinToString(",")).apply()
        } else reset()
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    fun reset() { reset(sp); invalidate() }

    companion object {
        fun reset(sp: android.content.SharedPreferences) =
            sp.edit().putLong("sw_acc", 0L).putBoolean("sw_running", false).putString("sw_laps", "").apply()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    private fun fmt(ms: Long, cs: Boolean = true): String {
        val m = ms / 60000; val s = (ms / 1000) % 60; val c = (ms / 10) % 100
        val base = if (m >= 60) String.format(Locale.US, "%d:%02d:%02d", m / 60, m % 60, s) else String.format(Locale.US, "%02d:%02d", m, s)
        return if (cs) String.format(Locale.US, "%s.%02d", base, c) else base
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 14f.dp
        val e = elapsed()
        val run = running
        val accent = Palette.orange
        if (isSlim) {
            text(c, fmt(e), pad, h / 2 + 10f.sp, h * 0.42f, ink, Fonts.medium)
            button(c, w - pad - h * 0.62f, h / 2, h * 0.32f, run, true)
            button(c, w - pad - h * 1.4f, h / 2, h * 0.32f, run, false)
            return
        }
        val left = if (isSmall) w else w * 0.55f
        val r = min(left, h) / 2f - pad
        val cx = left / 2f
        val cy = if (isSmall) h * 0.42f else h / 2f
        val rr = if (isSmall) r * 0.78f else r
        ring(c, cx, cy, rr, ((e % 60000) / 60000f), accent, rr * 0.1f)
        text(c, fmt(e, cs = false), cx, cy + rr * 0.08f, rr * 0.42f, ink, Fonts.semibold, Paint.Align.CENTER)
        text(c, String.format(Locale.US, ".%02d", (e / 10) % 100), cx, cy + rr * 0.42f, rr * 0.22f, text2, Fonts.medium, Paint.Align.CENTER)
        if (isSmall) {
            button(c, w * 0.3f, h - pad - 13f.dp, 13f.dp, run, false)
            button(c, w * 0.7f, h - pad - 13f.dp, 13f.dp, run, true)
        } else {
            val x = left + 4f.dp
            val bw = w - x - pad
            button(c, x + bw * 0.25f, h - pad - 16f.dp, 16f.dp, run, false)
            button(c, x + bw * 0.75f, h - pad - 16f.dp, 16f.dp, run, true)
            val l = laps()
            if (l.isEmpty()) text(c, if (run) "Running" else if (e > 0) "Paused" else "Stopwatch", x, pad + 14f.sp, 15f.sp, if (run) accent else text2, Fonts.semibold)
            for ((i, lap) in l.take(3).withIndex()) {
                val y = pad + 14f.sp + i * 20f.dp
                text(c, "Lap ${l.size - i}", x, y, 13f.sp, text2, Fonts.medium)
                text(c, fmt(lap), w - pad, y, 13f.sp, ink, Fonts.semibold, Paint.Align.RIGHT)
            }
        }
    }

    /** primary: start/pause (orange or green). Secondary: lap / reset (gray). */
    private fun button(c: Canvas, cx: Float, cy: Float, r: Float, run: Boolean, primary: Boolean) {
        p.style = Paint.Style.FILL
        p.color = if (primary) (if (run) Palette.orange else Palette.green) else (ink and 0x00FFFFFF) or 0x26000000
        c.drawCircle(cx, cy, r, p)
        val label = if (primary) (if (run) "Pause" else "Start") else (if (run) "Lap" else "Reset")
        text(c, label, cx, cy + r * 0.2f, r * 0.55f, if (primary) 0xFFFFFFFF.toInt() else ink, Fonts.semibold, Paint.Align.CENTER)
    }

    override fun onTap(x: Float, y: Float) {
        val w = width.toFloat(); val h = height.toFloat(); val pad = 14f.dp
        when {
            // Slim: [time .......... (Lap/Reset) (Start/Pause)]; tapping the time starts/pauses
            isSlim -> when {
                x > w - pad - h * 1.0f -> toggle()
                x > w - pad - h * 1.8f -> lapOrReset()
                else -> toggle()
            }
            // Small: the two buttons sit along the bottom; the dial starts/pauses
            isSmall -> if (y < h - pad - 30f.dp) toggle() else if (x > w / 2f) toggle() else lapOrReset()
            // Medium: dial on the left starts/pauses, buttons on the right
            else -> if (x < w * 0.55f || y < h * 0.55f) toggle() else if (x > w * 0.55f + w * 0.45f / 2f) toggle() else lapOrReset()
        }
    }
}

// ------------------------------------------------------------------------------------------ World Clock

/** Times in your cities with a little day/night dial for each. */
@SuppressLint("ViewConstructor")
class WorldClockWidget(L: Launcher) : WidgetView(L) {
    companion object {
        const val PREF = "world_zones"
        const val DEFAULT = "Europe/London,America/New_York,Asia/Dubai,Asia/Tokyo"

        /** Common city names → time zones, so you can type "london, tokyo". */
        val CITIES = linkedMapOf(
            "london" to "Europe/London", "paris" to "Europe/Paris", "berlin" to "Europe/Berlin", "madrid" to "Europe/Madrid",
            "rome" to "Europe/Rome", "amsterdam" to "Europe/Amsterdam", "moscow" to "Europe/Moscow", "istanbul" to "Europe/Istanbul",
            "dubai" to "Asia/Dubai", "riyadh" to "Asia/Riyadh", "doha" to "Asia/Qatar", "karachi" to "Asia/Karachi",
            "delhi" to "Asia/Kolkata", "mumbai" to "Asia/Kolkata", "chennai" to "Asia/Kolkata", "bangalore" to "Asia/Kolkata",
            "india" to "Asia/Kolkata", "kathmandu" to "Asia/Kathmandu", "dhaka" to "Asia/Dhaka", "colombo" to "Asia/Colombo",
            "bangkok" to "Asia/Bangkok", "singapore" to "Asia/Singapore", "kuala lumpur" to "Asia/Kuala_Lumpur", "jakarta" to "Asia/Jakarta",
            "hong kong" to "Asia/Hong_Kong", "beijing" to "Asia/Shanghai", "shanghai" to "Asia/Shanghai", "seoul" to "Asia/Seoul",
            "tokyo" to "Asia/Tokyo", "sydney" to "Australia/Sydney", "melbourne" to "Australia/Melbourne", "auckland" to "Pacific/Auckland",
            "new york" to "America/New_York", "toronto" to "America/Toronto", "chicago" to "America/Chicago", "denver" to "America/Denver",
            "los angeles" to "America/Los_Angeles", "san francisco" to "America/Los_Angeles", "seattle" to "America/Los_Angeles",
            "vancouver" to "America/Vancouver", "mexico city" to "America/Mexico_City", "sao paulo" to "America/Sao_Paulo",
            "buenos aires" to "America/Argentina/Buenos_Aires", "cairo" to "Africa/Cairo", "lagos" to "Africa/Lagos",
            "nairobi" to "Africa/Nairobi", "johannesburg" to "Africa/Johannesburg", "honolulu" to "Pacific/Honolulu"
        )

        /** Turns "london, tokyo, Asia/Dubai" into zone ids; unknown names are skipped. */
        fun parse(input: String): List<String> {
            val ids = TimeZone.getAvailableIDs().toSet()
            return input.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { name ->
                val k = name.lowercase(Locale.ROOT)
                CITIES[k] ?: ids.firstOrNull { it.equals(name, true) }
                ?: ids.firstOrNull { it.substringAfterLast('/').replace('_', ' ').equals(name, true) }
                ?: CITIES.entries.firstOrNull { it.key.startsWith(k) }?.value
            }.distinct().take(4)
        }

        fun cityName(id: String): String =
            CITIES.entries.firstOrNull { it.value == id }?.key?.split(' ')?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                ?: id.substringAfterLast('/').replace('_', ' ')
    }

    private fun zones(): List<String> = (L.prefs.sp.getString(PREF, DEFAULT) ?: DEFAULT).split(',').filter { it.isNotBlank() }

    private fun offsetText(tz: TimeZone): String {
        val now = System.currentTimeMillis()
        val diff = (tz.getOffset(now) - TimeZone.getDefault().getOffset(now)) / 60000
        if (diff == 0) return "Same time"
        val sign = if (diff > 0) "+" else "−"
        val a = kotlin.math.abs(diff)
        return if (a % 60 == 0) "$sign${a / 60}h" else "$sign${a / 60}h${a % 60}"
    }

    private fun dayLabel(cal: Calendar): String {
        val here = Calendar.getInstance()
        val d = cal.get(Calendar.DAY_OF_YEAR) - here.get(Calendar.DAY_OF_YEAR) + (cal.get(Calendar.YEAR) - here.get(Calendar.YEAR)) * 365
        return when { d > 0 -> "Tomorrow"; d < 0 -> "Yesterday"; else -> "Today" }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 14f.dp
        val list = zones()
        if (list.isEmpty()) { text(c, "Hold to choose cities", w / 2, h / 2, 14f.sp, text2, Fonts.medium, Paint.Align.CENTER); return }
        val fmt24 = DateFormat.is24HourFormat(L)
        if (isSlim || !isSmall) {
            // Columns of mini dials (Pixel-style)
            val n = list.size.coerceAtMost(4)
            val colW = (w - pad * 2) / n
            for ((i, id) in list.take(n).withIndex()) {
                val tz = TimeZone.getTimeZone(id)
                val cal = Calendar.getInstance(tz)
                val cx = pad + colW * i + colW / 2
                if (isSlim) {
                    text(c, cityName(id), cx, h * 0.38f, 12f.sp, text2, Fonts.semibold, Paint.Align.CENTER, colW - 6f.dp)
                    text(c, timeOf(cal, fmt24), cx, h * 0.38f + 22f.sp, 18f.sp, ink, Fonts.semibold, Paint.Align.CENTER)
                    continue
                }
                val r = min(colW * 0.4f, h * 0.24f)
                val cy = pad + r + 2f.dp
                dial(c, cx, cy, r, cal)
                text(c, cityName(id), cx, cy + r + 18f.sp, 13f.sp, ink, Fonts.semibold, Paint.Align.CENTER, colW - 6f.dp)
                text(c, timeOf(cal, fmt24), cx, cy + r + 34f.sp, 12f.sp, text2, Fonts.medium, Paint.Align.CENTER)
                text(c, offsetText(tz), cx, cy + r + 49f.sp, 11f.sp, text2, Fonts.regular, Paint.Align.CENTER)
            }
            return
        }
        // Small: a list
        val rows = list.take(3)
        val rowH = (h - pad * 2) / rows.size
        for ((i, id) in rows.withIndex()) {
            val tz = TimeZone.getTimeZone(id)
            val cal = Calendar.getInstance(tz)
            val y = pad + rowH * i + rowH / 2
            val night = cal.get(Calendar.HOUR_OF_DAY) !in 6..17
            val t = DateFormat.format(if (fmt24) "HH:mm" else "h:mm", cal).toString()
            tp.textSize = 15f.sp; tp.typeface = Fonts.medium
            val tw = tp.measureText(t)
            val textW = w - pad * 2 - 16f.dp - tw - 4f.dp
            sunMoon(c, pad + 5f.dp, y - 6f.dp, 5f.dp, night)
            text(c, cityName(id), pad + 16f.dp, y - 2f.dp, 13f.sp, ink, Fonts.semibold, maxW = textW)
            text(c, if (dayLabel(cal) == "Today") offsetText(tz) else dayLabel(cal), pad + 16f.dp, y + 13f.dp, 10.5f.sp, text2, Fonts.regular, maxW = textW)
            text(c, t, w - pad, y + 6f.dp, 15f.sp, ink, Fonts.medium, Paint.Align.RIGHT)
        }
    }

    private fun timeOf(cal: Calendar, h24: Boolean): String = DateFormat.format(if (h24) "HH:mm" else "h:mm a", cal).toString()

    private fun dial(c: Canvas, cx: Float, cy: Float, r: Float, cal: Calendar) {
        val night = cal.get(Calendar.HOUR_OF_DAY) !in 6..17
        p.style = Paint.Style.FILL
        p.color = if (night) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
        c.drawCircle(cx, cy, r, p)
        val handColor = if (night) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()
        val hr = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
        val mn = cal.get(Calendar.MINUTE).toFloat()
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.color = handColor; p.strokeWidth = r * 0.12f
        line(c, cx, cy, hr * 30f, r * 0.5f)
        p.strokeWidth = r * 0.07f
        line(c, cx, cy, mn * 6f, r * 0.76f)
        p.style = Paint.Style.FILL
        p.color = Palette.orange
        c.drawCircle(cx, cy, r * 0.09f, p)
    }

    private fun line(c: Canvas, cx: Float, cy: Float, deg: Float, len: Float) {
        val a = Math.toRadians(deg - 90.0)
        c.drawLine(cx, cy, cx + cos(a).toFloat() * len, cy + sin(a).toFloat() * len, p)
    }

    private fun sunMoon(c: Canvas, cx: Float, cy: Float, r: Float, night: Boolean) {
        if (!night) { p.color = Palette.yellow; c.drawCircle(cx, cy, r, p); return }
        // Crescent: the moon disc minus an offset disc (no blending, so it works on glass)
        val moon = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        val bite = Path().apply { addCircle(cx + r * 0.55f, cy - r * 0.35f, r * 0.85f, Path.Direction.CW) }
        moon.op(bite, Path.Op.DIFFERENCE)
        p.color = 0xFFC9C9DC.toInt()
        c.drawPath(moon, p)
    }

    override fun onTap(x: Float, y: Float) = L.openClockApp()
}

// ------------------------------------------------------------------------------------------ Countdown

/** Days until something you're looking forward to. Hold › Set Countdown to change it. */
@SuppressLint("ViewConstructor")
class CountdownWidget(L: Launcher) : WidgetView(L) {
    companion object {
        const val TITLE = "countdown_title"
        const val DATE = "countdown_date" // epoch millis at local midnight

        fun defaultTarget(): Long {
            val c = Calendar.getInstance()
            c.set(c.get(Calendar.YEAR) + 1, Calendar.JANUARY, 1, 0, 0, 0); c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 16f.dp
        val sp = L.prefs.sp
        val target = sp.getLong(DATE, 0L).takeIf { it > 0 } ?: defaultTarget()
        val title = sp.getString(TITLE, null)?.takeIf { it.isNotBlank() } ?: "New Year"
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val days = Math.round((target - today.timeInMillis) / 86_400_000.0).toInt()
        val big = when { days > 0 -> days.toString(); days == 0 -> "🎉"; else -> (-days).toString() }
        val caption = when {
            days == 1 -> "day until $title"
            days > 1 -> "days until $title"
            days == 0 -> "$title is today!"
            days == -1 -> "day since $title"
            else -> "days since $title"
        }
        val dateStr = DateFormat.format("EEE, d MMM yyyy", target).toString()
        val accent = accentInk
        if (isSlim) {
            text(c, big, pad, h / 2 + h * 0.2f, h * 0.55f, accent, Fonts.bold)
            tp.textSize = h * 0.55f; tp.typeface = Fonts.bold
            val x = pad + tp.measureText(big) + 12f.dp
            text(c, caption, x, h / 2 - 2f.dp, 14f.sp, ink, Fonts.semibold, maxW = w - x - pad)
            text(c, dateStr, x, h / 2 + 16f.dp, 12f.sp, text2, Fonts.regular, maxW = w - x - pad)
            return
        }
        val label = if (Glass.solidWidgets) accent else text2
        text(c, title.uppercase(Locale.getDefault()), pad, pad + 12f.sp, 12f.sp, label, Fonts.semibold, maxW = w - 2 * pad)
        val size = min(h * 0.42f, if (isSmall) w * 0.38f else 64f.sp)
        text(c, big, pad - 2f.dp, h * 0.36f + size * 0.7f, size, ink, Fonts.bold)
        val shortCaption = when { days == 1 -> "day to go"; days > 1 -> "days to go"; days == 0 -> "It's today!"; days == -1 -> "day ago"; else -> "days ago" }
        text(c, if (isSmall) shortCaption else caption, pad, h - pad - 16f.dp, 13f.sp, ink, Fonts.medium, maxW = w - 2 * pad)
        text(c, dateStr, pad, h - pad, 11.5f.sp, text2, Fonts.regular, maxW = w - 2 * pad)
        if (!isSmall && days in 1..366) {
            // Year-progress style dots: one per week left (up to 52)
            val weeks = ((days + 6) / 7).coerceAtMost(52)
            val cols = 13; val dot = 4.5f.dp; val gap = 5.5f.dp
            val x0 = w - pad - cols * (dot * 2 + gap) + gap
            val y0 = pad + 20f.dp
            for (i in 0 until 52) {
                p.color = if (i < weeks) (if (Glass.solidWidgets) accent else ink) else (ink and 0x00FFFFFF) or 0x1E000000
                c.drawCircle(x0 + (i % cols) * (dot * 2 + gap) + dot, y0 + (i / cols) * (dot * 2 + gap) + dot, dot, p)
            }
            text(c, "$weeks weeks", w - pad, y0 + 4 * (dot * 2 + gap) + 12f.sp, 11f.sp, text2, Fonts.medium, Paint.Align.RIGHT)
        }
    }

    override fun onTap(x: Float, y: Float) = L.editCountdown()
}

// ------------------------------------------------------------------------------------------ Noughts & Crosses

/** A quick game of noughts and crosses against Tubelight (which plays well, but not perfectly). */
@SuppressLint("ViewConstructor")
class GameWidget(L: Launcher) : WidgetView(L) {
    companion object {
        /** Kept across page rebinds so a game survives resizing or editing the Home Screen. */
        private val board = IntArray(9) // 0 empty, 1 you (X), 2 Tubelight (O)
        private var over = false
        private var line: IntArray? = null
        private val LINES = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6),
            intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
        )

        fun clear() { board.fill(0); over = false; line = null }

        fun winner(b: IntArray): Int {
            for (l in LINES) if (b[l[0]] != 0 && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]]) return b[l[0]]
            return if (b.all { it != 0 }) 3 else 0
        }

        private fun minimax(b: IntArray, me: Int, depth: Int): Int {
            when (winner(b)) { 2 -> return 10 - depth; 1 -> return depth - 10; 3 -> return 0 }
            var best = if (me == 2) Int.MIN_VALUE else Int.MAX_VALUE
            for (i in 0..8) if (b[i] == 0) {
                b[i] = me
                val s = minimax(b, 3 - me, depth + 1)
                b[i] = 0
                best = if (me == 2) max(best, s) else min(best, s)
            }
            return best
        }

        fun aiMove(b: IntArray): Int {
            val free = (0..8).filter { b[it] == 0 }
            if (free.isEmpty()) return -1
            // One move in five is casual, so you can actually win sometimes
            if (Math.random() < 0.2) return free.random()
            return free.maxBy { i -> b[i] = 2; val s = minimax(b, 1, 0); b[i] = 0; s }
        }
    }

    private var cell = 0f
    private var ox = 0f
    private var oy = 0f

    private fun score(k: String) = L.prefs.sp.getInt("ttt_$k", 0)
    private fun bump(k: String) = L.prefs.sp.edit().putInt("ttt_$k", score(k) + 1).apply()

    fun newGame() { clear(); invalidate() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 14f.dp
        val boardSize = if (isSmall) min(w, h) - pad * 2 - 14f.dp else h - pad * 2
        cell = boardSize / 3f
        ox = if (isSmall) (w - boardSize) / 2 else pad
        oy = if (isSmall) pad + 14f.dp else pad
        val grid = (ink and 0x00FFFFFF) or 0x33000000
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 2.5f.dp
        p.color = grid
        for (i in 1..2) {
            c.drawLine(ox + cell * i, oy + 6f.dp, ox + cell * i, oy + boardSize - 6f.dp, p)
            c.drawLine(ox + 6f.dp, oy + cell * i, ox + boardSize - 6f.dp, oy + cell * i, p)
        }
        p.strokeWidth = cell * 0.11f
        for (i in 0..8) {
            val cx = ox + (i % 3) * cell + cell / 2
            val cy = oy + (i / 3) * cell + cell / 2
            val r = cell * 0.27f
            when (board[i]) {
                1 -> { p.color = accentInk; c.drawLine(cx - r, cy - r, cx + r, cy + r, p); c.drawLine(cx + r, cy - r, cx - r, cy + r, p) }
                2 -> { p.color = Palette.orange; c.drawCircle(cx, cy, r, p) }
            }
        }
        line?.let { l ->
            p.color = ink; p.strokeWidth = 3.5f.dp
            fun centre(i: Int) = floatArrayOf(ox + (i % 3) * cell + cell / 2, oy + (i / 3) * cell + cell / 2)
            val a = centre(l[0]); val b = centre(l[2])
            c.drawLine(a[0], a[1], b[0], b[1], p)
        }
        p.style = Paint.Style.FILL
        val status = when (winner(board)) {
            1 -> "You win!"; 2 -> "Tubelight wins"; 3 -> "Draw"
            else -> if (board.all { it == 0 }) "Your move" else "Your move"
        }
        if (isSmall) {
            text(c, status + if (over) " · tap to replay" else "", w / 2, pad + 6f.dp, 11.5f.sp, text2, Fonts.semibold, Paint.Align.CENTER, w - 2 * pad)
            return
        }
        val x = ox + boardSize + 20f.dp
        text(c, "Noughts & Crosses", x, pad + 14f.sp, 15f.sp, ink, Fonts.bold, maxW = w - x - pad)
        text(c, status, x, pad + 36f.sp, 13f.sp, if (over) accentInk else text2, Fonts.semibold, maxW = w - x - pad)
        val rows = listOf("You" to score("you"), "Tubelight" to score("ai"), "Draws" to score("draw"))
        for ((i, r) in rows.withIndex()) {
            val y = pad + 62f.sp + i * 19f.dp
            text(c, r.first, x, y, 13f.sp, text2, Fonts.medium)
            text(c, r.second.toString(), w - pad, y, 13f.sp, ink, Fonts.semibold, Paint.Align.RIGHT)
        }
        if (over) text(c, "Tap to play again", x, h - pad, 12f.sp, accentInk, Fonts.semibold, maxW = w - x - pad)
    }

    override fun onTap(x: Float, y: Float) {
        if (over) { newGame(); return }
        val col = ((x - ox) / cell).toInt(); val row = ((y - oy) / cell).toInt()
        if (x < ox || y < oy || col !in 0..2 || row !in 0..2) return
        val i = row * 3 + col
        if (board[i] != 0) return
        board[i] = 1
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        if (!finish()) {
            val m = aiMove(board)
            if (m >= 0) board[m] = 2
            finish()
        }
        invalidate()
    }

    private fun finish(): Boolean {
        val w = winner(board)
        if (w == 0) return false
        over = true
        line = LINES.firstOrNull { l -> board[l[0]] != 0 && board[l[0]] == board[l[1]] && board[l[1]] == board[l[2]] }
        bump(when (w) { 1 -> "you"; 2 -> "ai"; else -> "draw" })
        return true
    }
}

// ------------------------------------------------------------------------------------------ Checklist

/** A to-do list you tick off right on the Home Screen (from Zpic's Note & Checklist widget). */
@SuppressLint("ViewConstructor")
class ChecklistWidget(L: Launcher) : WidgetView(L) {
    companion object {
        const val PREF = "checklist"
        const val DEFAULT = "Drink water\nStretch for 5 minutes\nCall home"

        /** Lines of the list; a done item starts with "[x] ". */
        fun items(sp: android.content.SharedPreferences): MutableList<String> =
            (sp.getString(PREF, DEFAULT) ?: DEFAULT).lines().map { it.trimEnd() }.filter { it.isNotBlank() }.toMutableList()
    }

    private var rowTop = 0f
    private var rowH = 1f

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 16f.dp
        val list = items(L.prefs.sp)
        val done = list.count { it.startsWith("[x] ") }
        text(c, "Checklist", pad, pad + 13f.sp, 15f.sp, ink, Fonts.bold)
        text(c, if (list.isEmpty()) "" else "$done/${list.size}", w - pad, pad + 13f.sp, 13f.sp, text2, Fonts.semibold, Paint.Align.RIGHT)
        rowTop = pad + 26f.dp
        rowH = 30f.dp
        if (list.isEmpty()) { text(c, "Tap to add items", pad, rowTop + 18f.dp, 14f.sp, text2, Fonts.medium); return }
        val fit = ((h - rowTop - pad / 2) / rowH).toInt().coerceAtLeast(1)
        // Open items first, so ticking one makes room for the next
        val ordered = list.filter { !it.startsWith("[x] ") } + list.filter { it.startsWith("[x] ") }
        for ((i, item) in ordered.take(fit).withIndex()) {
            val isDone = item.startsWith("[x] ")
            val label = item.removePrefix("[x] ")
            val cy = rowTop + i * rowH + rowH / 2
            val r = 9f.dp
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f.dp
            p.color = if (isDone) accentInk else text2
            c.drawCircle(pad + r, cy, r, p)
            if (isDone) {
                p.style = Paint.Style.FILL; c.drawCircle(pad + r, cy, r, p)
                p.style = Paint.Style.STROKE; p.color = 0xFFFFFFFF.toInt(); p.strokeCap = Paint.Cap.ROUND
                c.drawLine(pad + r * 0.55f, cy, pad + r * 0.9f, cy + r * 0.35f, p)
                c.drawLine(pad + r * 0.9f, cy + r * 0.35f, pad + r * 1.5f, cy - r * 0.35f, p)
            }
            p.style = Paint.Style.FILL
            tp.isStrikeThruText = isDone
            text(c, label, pad + r * 2 + 10f.dp, cy + 5f.sp, 14f.sp, if (isDone) text2 else ink, Fonts.medium, maxW = w - pad * 2 - r * 2 - 10f.dp)
            tp.isStrikeThruText = false
        }
    }

    override fun onTap(x: Float, y: Float) {
        val sp = L.prefs.sp
        val list = items(sp)
        val ordered = list.filter { !it.startsWith("[x] ") } + list.filter { it.startsWith("[x] ") }
        val i = ((y - rowTop) / rowH).toInt()
        if (y < rowTop || i !in ordered.indices) { L.editChecklist(); return }
        val item = ordered[i]
        val idx = list.indexOf(item)
        list[idx] = if (item.startsWith("[x] ")) item.removePrefix("[x] ") else "[x] $item"
        sp.edit().putString(PREF, list.joinToString("\n")).apply()
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }
}
