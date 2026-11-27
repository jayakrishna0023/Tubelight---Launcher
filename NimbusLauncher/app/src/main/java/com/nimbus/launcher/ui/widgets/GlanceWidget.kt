package com.nimbus.launcher.ui.widgets

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.provider.CalendarContract
import android.text.format.DateFormat
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Modes
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import java.util.Calendar
import java.util.Locale

/**
 * At a Glance (like Pixel / Lawnchair): the date and weather drawn straight on the wallpaper, with
 * what matters next underneath: the song playing, charging, your next calendar event or alarm, a
 * Mode or bedtime. Slim 4x1 shows the most important one; Medium 4x2 shows up to three.
 */
@SuppressLint("ViewConstructor")
class GlanceWidget(L: Launcher) : WidgetView(L) {
    override val plainBackground get() = true

    private class Chip(val glyph: Glyph, val text: String, val color: Int, val action: () -> Unit)
    private var chips: List<Chip> = emptyList()
    private val chipRects = ArrayList<Pair<RectF, Chip>>()
    private val dateRect = RectF()
    private val weatherRect = RectF()
    private val listener: () -> Unit = { Exec.main.post { refresh() } }

    @Volatile private var event: Triple<String, Long, Long>? = null
    @Volatile private var eventAt = 0L

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NowPlaying.addListener(L, listener)
        Modes.addListener(listener)
    }

    override fun onDetachedFromWindow() {
        NowPlaying.removeListener(listener)
        Modes.removeListener(listener)
        super.onDetachedFromWindow()
    }

    private fun calendarAllowed() = L.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun refresh() {
        WeatherStore.refreshIfStale(L.prefs) { invalidate() }
        if (calendarAllowed() && System.currentTimeMillis() - eventAt > 10 * 60_000L) {
            eventAt = System.currentTimeMillis()
            Exec.bg.execute { event = nextEvent(); Exec.main.post { chips = build(); invalidate() } }
        }
        chips = build()
        invalidate()
    }

    /** Next timed calendar event in the coming 12 hours: title, start, event id. */
    private fun nextEvent(): Triple<String, Long, Long>? = try {
        val now = System.currentTimeMillis()
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, now); ContentUris.appendId(b, now + 12 * 3600_000L)
        L.contentResolver.query(b.build(), arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_ID), null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            var out: Triple<String, Long, Long>? = null
            while (c.moveToNext()) {
                if (c.getInt(3) == 1 || c.getLong(2) < now) continue
                out = Triple(c.getString(0) ?: "Event", c.getLong(1), c.getLong(4)); break
            }
            out
        }
    } catch (e: Exception) { null }

    private fun time(ms: Long) = DateFormat.getTimeFormat(L).format(java.util.Date(ms))

    private fun build(): List<Chip> {
        val out = ArrayList<Chip>()
        val now = System.currentTimeMillis()
        NowPlaying.track?.takeIf { it.playing }?.let { t ->
            out += Chip(Glyph.MUSIC, if (t.artist.isNotEmpty()) "${t.title} · ${t.artist}" else t.title, Palette.pink) { NowPlaying.open(L) }
        }
        SystemInfo.lastBattery?.let { b ->
            if (b.charging && b.level < 100) out += Chip(Glyph.BOLT, "Charging · ${b.level}%", Palette.green) { L.openDeviceCare() }
            else if (!b.charging && b.level <= 15) out += Chip(Glyph.BATTERY, "Battery low · ${b.level}%", Palette.red) { L.openDeviceCare() }
        }
        event?.let { (title, begin, id) ->
            if (begin + 15 * 60_000L > now) {
                val mins = (begin - now) / 60_000L
                val whenTxt = when { mins <= 0 -> "now"; mins < 60 -> "in $mins min"; else -> time(begin) }
                out += Chip(Glyph.CALENDAR, "$title · $whenTxt", Palette.red) {
                    L.safeStart(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)))
                }
            }
        }
        L.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.let { a ->
            if (a.triggerTime - now in 0..12 * 3600_000L) out += Chip(Glyph.CLOCK, "Alarm ${time(a.triggerTime)}", Palette.orange) { L.openClockApp() }
        }
        val mode = Modes.current(L)
        if (mode != Modes.NORMAL) out += Chip(Modes.glyph(mode), "${Modes.title(mode)} on", Modes.color(mode)) { L.openSettings("modes") }
        else if (Modes.autoBedtime(L)) {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val start = Modes.bedStart(L)
            if ((start - h + 24) % 24 == 1) out += Chip(Glyph.MOON, "Bedtime at ${Modes.hourLabel(start)}", Palette.indigo) { L.openSettings("modes") }
        }
        if (out.isEmpty()) {
            val d = WeatherStore.data
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val greet = when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Good night" }
            out += if (d != null) Chip(WeatherStore.glyph(d.code, d.isDay), "${WeatherStore.describe(d.code)} · H:${d.hi}° L:${d.lo}°", 0) { L.openWeather() }
            else Chip(Glyph.SPARKLE, greet, 0) { L.openSettings() }
        }
        return out
    }

    private val shadowColor = 0x73000000

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        chipRects.clear()
        val fg = Glass.contentColor
        val fg2 = Glass.contentColor2
        val shadow = fg == android.graphics.Color.WHITE
        if (shadow) tp.setShadowLayer(4f.dp, 0f, 1f.dp, shadowColor) else tp.clearShadowLayer()
        val pad = 6f.dp
        val big = !isSlim
        val dateSize = if (big) 28f.sp else 21f.sp
        val y1 = if (big) pad + 30f.dp else h * 0.46f
        val date = DateFormat.format("EEE, d MMM", Calendar.getInstance()).toString()
        tp.textSize = dateSize; tp.typeface = Fonts.medium
        val dw = tp.measureText(date)
        text(c, date, pad, y1, dateSize, fg, Fonts.medium)
        dateRect.set(0f, 0f, pad + dw, y1 + 6f.dp)
        // weather right after the date
        WeatherStore.data?.let { d ->
            val g = WeatherStore.glyph(d.code, d.isDay)
            val gx = pad + dw + 16f.dp
            glyph(c, g, gx, y1 - dateSize * 0.33f, dateSize * 0.9f, if (g == Glyph.SUN || g == Glyph.CLOUD_SUN) WeatherStore.glyphColor(g) else fg, 2f)
            val t = "${d.temp}°"
            text(c, t, gx + dateSize * 0.6f, y1, dateSize, fg, Fonts.medium)
            tp.textSize = dateSize
            weatherRect.set(gx - dateSize * 0.5f, 0f, gx + dateSize * 0.6f + tp.measureText(t) + 6f.dp, y1 + 6f.dp)
        } ?: weatherRect.setEmpty()
        // what's next
        val rows = if (big) chips.take(3) else chips.take(1)
        var y = if (big) y1 + 30f.dp else h * 0.86f
        for (ch in rows) {
            val col = if (ch.color != 0) ch.color else fg2
            glyph(c, ch.glyph, pad + 8f.dp, y - 5f.sp, 15f.dp, col, 2.2f)
            text(c, ch.text, pad + 22f.dp, y, 13.5f.sp, fg, Fonts.medium, maxW = w - pad * 2 - 22f.dp)
            chipRects += RectF(0f, y - 20f.dp, w, y + 8f.dp) to ch
            y += 24f.dp
        }
        tp.clearShadowLayer()
    }

    override fun onTap(x: Float, y: Float) {
        when {
            dateRect.contains(x, y) -> L.openCalendarApp()
            weatherRect.contains(x, y) -> L.openWeather()
            else -> chipRects.firstOrNull { it.first.contains(x, y) }?.second?.action?.invoke() ?: L.openCalendarApp()
        }
    }
}
