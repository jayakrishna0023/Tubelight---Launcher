package com.nimbus.launcher.settings

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.format.DateFormat
import android.view.View
import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.ui.WidgetLook
import com.nimbus.launcher.ui.widgets.ClockPainter
import com.nimbus.launcher.ui.widgets.ClockText
import com.nimbus.launcher.ui.widgets.StyleClockWidget
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import java.util.Calendar
import kotlin.math.min

/** The selected clock at two Home sizes, with the actual widget background and typeface. */
internal class ClockGallery(a: SettingsActivity) : View(a), SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs = a.prefs
    private val painter = ClockPainter()
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)
    private val card = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Runnable { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onDetachedFromWindow() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?) = invalidate()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        paper.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF26384D.toInt(), 0xFF507394.toInt(), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val now = Calendar.getInstance()
        val sp = prefs.sp
        painter.style = sp.getString(StyleClockWidget.PREF, "stacked") ?: "stacked"
        painter.align = sp.getString(StyleClockWidget.ALIGN, "auto") ?: "auto"
        painter.colour = sp.getString(StyleClockWidget.COLOUR, "auto") ?: "auto"
        painter.showDate = sp.getBoolean(StyleClockWidget.DATE, true)
        painter.is24 = DateFormat.is24HourFormat(context)
        painter.shown = ClockText.digits(now, painter.is24)
        painter.bare = painter.style in ClockPainter.ON_WALLPAPER || prefs.widgetStyle == "none"
        painter.solid = prefs.widgetStyle == "solid"
        val look = if (painter.bare) null else WidgetLook.of(prefs.widgetStyle, Palette.dark, Palette.accent)
        painter.ink = look?.ink ?: Contrast.WHITE
        painter.ink2 = look?.ink2 ?: 0xCCFFFFFF.toInt()
        val fills = intArrayOf(look?.fill ?: 0xFF26384D.toInt(), look?.fill2 ?: 0xFF507394.toInt())
        painter.accent = Contrast.readable(Palette.accent, fills, 3.0)
        val round = sp.getInt("widget_corner", 22).coerceIn(6, 32).toFloat().dp
        val side = 150f.dp
        val gap = 14f.dp
        val scale = min(width / (side * 3 + 3 * gap), height / (side + 2 * gap))
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 16f.dp, 16f.dp, paper)
        canvas.save()
        canvas.translate((width - scale * (side * 3 + gap)) / 2, (height - scale * side) / 2)
        canvas.scale(scale, scale)
        for (w in listOf(side, side * 2)) {
            if (!painter.bare) {
                card.color = look?.fill ?: 0x33000000
                card.shader = if (look == null || look.fill == look.fill2) null else
                    LinearGradient(0f, 0f, w, side, look.fill, look.fill2, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(0f, 0f, w, side, round, round, card)
            }
            canvas.save()
            canvas.clipRect(0f, 0f, w, side)
            painter.draw(canvas, w, side, now)
            canvas.restore()
            canvas.translate(w + gap, 0f)
        }
        canvas.restore()
        val name = ClockPainter.STYLES.firstOrNull { it.first == painter.style }?.second ?: "Clock"
        contentDescription = "$name preview, " + DateFormat.getTimeFormat(context).format(now.time)
        removeCallbacks(tick)
        if (isShown) postDelayed(tick, 60_020L - now.timeInMillis % 60_000L)
    }
}
