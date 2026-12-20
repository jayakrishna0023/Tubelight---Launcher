@file:Suppress("ViewConstructor")

package com.nimbus.launcher.ui.widgets

import android.graphics.Canvas
import android.graphics.Paint
import android.text.format.DateFormat
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

/** A light clock on the wallpaper. The time and date have separate tap targets. */
class MinimalClockWidget(l: Launcher) : WidgetView(l) {
    override val plainBackground = true
    private var dateTop = 0f

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val now = Calendar.getInstance()
        val hour24 = DateFormat.is24HourFormat(L)
        val hour = DateFormat.format(if (hour24) "HH" else "h", now).toString()
        val minutes = DateFormat.format("mm", now).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEE MMM d"), now).toString()
        val meridiem = if (hour24) "" else DateFormat.format("a", now).toString()
        val color = Glass.contentColor
        val left = min(14f.dp, w * .045f)
        val width = (w - 2 * left).coerceAtLeast(1f)
        val compact = h < 120f.dp
        val datesize = min(16f.sp, h * if (compact) .22f else .105f)
        dateTop = h - datesize * 1.65f
        val digits = hour + ":" + minutes
        tp.setShadowLayer(6f.dp, 0f, 1.5f.dp, 0x50000000)
        tp.typeface = Fonts.light
        tp.textSize = 100f
        val lines = if (compact) 1 else 2
        val preferred = if (compact) digits else "00"
        val maxByWidth = width * (if (compact) .78f else .60f) * 100f / tp.measureText(preferred).coerceAtLeast(1f)
        val fs = minOf(dateTop / (lines * .98f), maxByWidth, 142f.dp)
        val y = (dateTop - lines * fs * .94f) / 2 + fs * .79f
        val first = if (compact) digits else hour
        text(c, first, left, y, fs, color, Fonts.light)
        val x = left + tp.measureText(first) + fs * .1f
        if (meridiem.isNotEmpty() && x < w - left) {
            text(c, meridiem, x, y - .04f * fs, min(fs * .3f, 15f.sp), color, Fonts.semibold, maxW = w-left-x)
        }
        if (!compact) text(c, minutes, left, y + fs * .94f, fs, color, Fonts.light)
        text(c, date, left + fs * .035f, h - datesize * .36f, datesize, color, Fonts.semibold, maxW = width)
        tp.clearShadowLayer()
        contentDescription = "$digits $meridiem, $date"
    }

    override fun onTap(x: Float, y: Float) {
        if (y >= dateTop && height >= 96.dp) L.openCalendarApp() else L.openClockApp()
    }

    override fun menu() = listOf(
        MenuEntry("Open calendar", Glyph.CALENDAR) { L.openCalendarApp() },
        MenuEntry("Change layout", Glyph.GRID) { L.openSettings("extras") }
    )
}

/** One search field and two independent actions, scaled to the available grid width. */
class MinimalSearchWidget(l: Launcher) : WidgetView(l) {
    private fun cell(w: Float, h: Float) = minOf(w * .29f, 76f.dp, h.coerceAtLeast(56f.dp))

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val slot = cell(w, h)
        val start = w - 2 * slot
        val icon = minOf(h * .44f, slot * .42f, 24f.dp)
        val cy = h / 2
        val sx = min(start * .5f, 26f.dp)
        glyph(c, Glyph.SEARCH, sx, cy, icon, ink)
        if (start > 100f.dp) {
            val fs = minOf(16f.sp, h * .32f)
            val tx = sx + icon * .5f + 10f.dp
            text(c, "Search", tx, cy + fs * .34f, fs, ink, Fonts.medium, maxW = start - tx - 6f.dp)
        }
        p.style = Paint.Style.FILL
        p.color = (ink and 0x00ffffff) or 0x33000000
        c.drawRect(start, h * .22f, start + 1f.dp, h * .78f, p)
        val labels = h >= 56f.dp && slot >= 47f.dp
        val fs = minOf(12f.sp, h * .20f, slot * .23f)
        val gy = if (labels) cy - fs * .62f else cy
        val payX = start + slot / 2
        val appsX = payX + slot
        text(c, "₹", payX, gy + icon * .35f, icon * 1.1f, ink, Fonts.semibold, Paint.Align.CENTER)
        glyph(c, Glyph.GRID, appsX, gy, icon * .86f, ink)
        if (labels) {
            val baseline = gy + icon * .55f + fs
            text(c, "Pay", payX, baseline, fs, ink, Fonts.medium, Paint.Align.CENTER, slot)
            text(c, "Apps", appsX, baseline, fs, ink, Fonts.medium, Paint.Align.CENTER, slot)
        }
        contentDescription = "Search, Pay & Log, App Pages"
    }

    override fun onTap(x: Float, y: Float) {
        val slot = cell(width.toFloat(), height.toFloat())
        L.performAction(when {
            x >= width - slot -> "library"
            x >= width - 2 * slot -> "paylog"
            else -> "spotlight"
        })
    }

    override fun menu() = listOf(
        MenuEntry("Money history", Glyph.LIST) { L.performAction("money") },
        MenuEntry("Scan & Pay", Glyph.QR) { L.performAction("scanpay") },
        MenuEntry("App Pages settings", Glyph.APPS) { L.openSettings("library") }
    )
}
