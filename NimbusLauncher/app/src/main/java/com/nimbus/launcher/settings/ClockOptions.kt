package com.nimbus.launcher.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.ui.widgets.ClockPainter
import com.nimbus.launcher.ui.widgets.ClockText
import com.nimbus.launcher.ui.widgets.StyleClockWidget
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.*
import java.util.Calendar

/** Every choice of the Clock Styles widget. Shown in Look & Feel and in the sheet behind the widget's long-press menu. */
internal object ClockOptions {
    fun add(ctx: Context, ui: Ui, col: LinearLayout, prefs: Prefs) {
        val sp = prefs.sp
        val strip = LinearLayout(ctx)
        fun changed() {
            WidgetRegistry.refreshAll()
            for (i in 0 until strip.childCount) (strip.getChildAt(i) as LinearLayout).let { cell ->
                (cell.getChildAt(0) as Preview).load(prefs)
                val on = cell.tag == style(prefs)
                cell.isSelected = on
                (cell.getChildAt(1) as TextView).apply { setTextColor(if (on) Palette.accent else Palette.text); typeface = if (on) Fonts.semibold else Fonts.regular }
            }
        }

        val faces = ui.group(col, "Clock face")
        for ((id, name) in ClockPainter.STYLES) {
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                tag = id
                contentDescription = "$name clock face"
                isClickable = true
                setOnClickListener {
                    hapticTick()
                    sp.edit().putString(StyleClockWidget.PREF, id).apply()
                    changed()
                }
            }
            cell.addView(Preview(ctx, id), LinearLayout.LayoutParams(132.dp, 88.dp))
            cell.addView(TextView(ctx).apply {
                text = name; textSize = 13f; gravity = Gravity.CENTER; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 6.dp, 0, 2.dp)
            }, LinearLayout.LayoutParams(132.dp, WRAP))
            strip.addView(cell, LinearLayout.LayoutParams(WRAP, WRAP).apply { if (strip.childCount > 0) leftMargin = 10.dp })
        }
        val scroller = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(16.dp, 0, 16.dp, 0)
            addView(strip)
        }
        ui.custom(faces, scroller, padH = 0)
        changed()
        // Start at the chosen face
        val at = ClockPainter.STYLES.indexOfFirst { it.first == style(prefs) }.coerceAtLeast(0)
        scroller.post { scroller.scrollTo((at * 142.dp - 60.dp).coerceAtLeast(0), 0) }

        val g = ui.group(col, "Clock options")
        fun choice(title: String, key: String, options: List<Pair<String, String>>) {
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            box.addView(TextView(ctx).apply { text = title; textSize = 15f; setTextColor(Palette.text); setPadding(0, 0, 0, 8.dp) })
            box.addView(IosSegmented(ctx, options.map { it.second }).apply {
                selected = options.indexOfFirst { it.first == sp.getString(key, options[0].first) }.coerceAtLeast(0)
                onChange = { sp.edit().putString(key, options[it].first).apply(); changed() }
            }, LinearLayout.LayoutParams(MATCH, WRAP))
            ui.custom(g, box)
        }
        choice("When the time changes", StyleClockWidget.MOTION, ClockPainter.MOTIONS)
        choice("Position", StyleClockWidget.ALIGN, ClockPainter.ALIGNS)
        choice("Colour", StyleClockWidget.COLOUR, ClockPainter.COLOURS)
        ui.switchRow(g, Glyph.CALENDAR, Palette.red, "Show the date", sp.getBoolean(StyleClockWidget.DATE, true)) {
            sp.edit().putBoolean(StyleClockWidget.DATE, it).apply(); changed()
        }
        ui.footer(col, "Thin Stacked is drawn straight on the wallpaper. Position moves faces made of digits; Flip Cards always flip. Changing digits stay still while Reduce motion is on.")
    }

    private fun style(prefs: Prefs) = prefs.sp.getString(StyleClockWidget.PREF, "stacked") ?: "stacked"

    /** The real face, drawn small on an evening sky. */
    private class Preview(ctx: Context, private val id: String) : View(ctx) {
        private val painter = ClockPainter()
        private val sky = Paint(Paint.ANTI_ALIAS_FLAG)
        private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f.dp }

        fun load(prefs: Prefs) {
            val sp = prefs.sp
            painter.style = id
            painter.align = sp.getString(StyleClockWidget.ALIGN, "auto") ?: "auto"
            painter.colour = sp.getString(StyleClockWidget.COLOUR, "auto") ?: "auto"
            painter.showDate = sp.getBoolean(StyleClockWidget.DATE, true)
            painter.is24 = DateFormat.is24HourFormat(context)
            painter.ink = Contrast.WHITE
            painter.ink2 = 0xCCFFFFFF.toInt()
            painter.accent = Contrast.readable(Palette.accent, intArrayOf(0xFF1E3A52.toInt(), 0xFF35618C.toInt()), 3.0)
            painter.bare = id in ClockPainter.ON_WALLPAPER
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            sky.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF1E3A52.toInt(), 0xFF35618C.toInt(), Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = 16f.dp
            canvas.drawRoundRect(0f, 0f, w, h, r, r, sky)
            val now = Calendar.getInstance()
            painter.shown = ClockText.digits(now, painter.is24)
            // As if it were a 4x2 widget on the Home Screen
            val scale = 0.5f
            val m = 8f.dp
            canvas.save()
            canvas.translate(m, m); canvas.scale(scale, scale)
            val vw = (w - 2 * m) / scale; val vh = (h - 2 * m) / scale
            if (!painter.bare) canvas.drawRoundRect(0f, 0f, vw, vh, 22f.dp, 22f.dp, card)
            painter.draw(canvas, vw, vh, now)
            canvas.restore()
            if ((parent as? View)?.isSelected == true) {
                rim.color = Palette.accent
                val d = rim.strokeWidth / 2
                canvas.drawRoundRect(d, d, w - d, h - d, r - d, r - d, rim)
            }
        }
    }
}
