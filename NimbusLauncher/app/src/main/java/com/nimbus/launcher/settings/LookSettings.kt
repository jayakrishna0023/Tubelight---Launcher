package com.nimbus.launcher.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.ui.WidgetLook
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.*

object LookSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val prefs = a.prefs
        val sp = prefs.sp
        fun refresh() { WidgetRegistry.refreshAll(); a.refresh() }

        ui.header(col, "Clock preview")
        col.addView(ClockGallery(a), LinearLayout.LayoutParams(MATCH, 134.dp))
        ClockOptions.add(a, ui, col, prefs)
        ui.footer(col, "Add Clock Styles from the widget picker. Dot Matrix uses one red separator. Orbit shows hours above minutes, with a marker that moves around the dial.")

        val cards = ui.group(col, "Widget background")
        val strip = LinearLayout(a)
        val scroller = HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(16.dp, 0, 16.dp, 0)
            addView(strip)
        }
        val hint = TextView(a).apply { textSize = 13f; setTextColor(Palette.text2); setPadding(16.dp, 10.dp, 16.dp, 0) }
        fun select() {
            for (i in 0 until strip.childCount) (strip.getChildAt(i) as LinearLayout).let { cell ->
                cell.isSelected = cell.tag == prefs.widgetStyle
                cell.getChildAt(0).invalidate()
                (cell.getChildAt(1) as TextView).apply {
                    setTextColor(if (cell.isSelected) Palette.accent else Palette.text)
                    typeface = if (cell.isSelected) Fonts.semibold else Fonts.regular
                }
            }
            hint.text = WidgetLook.ALL.firstOrNull { it.first == prefs.widgetStyle }?.third ?: ""
        }
        for ((id, name, about) in WidgetLook.ALL) {
            val cell = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                tag = id
                contentDescription = "$name. $about"
                setOnClickListener { hapticTick(); prefs.widgetStyle = id; select(); WidgetRegistry.refreshAll() }
            }
            cell.addView(LookPreview(a, id), LinearLayout.LayoutParams(96.dp, 72.dp))
            cell.addView(TextView(a).apply {
                text = name; textSize = 13f; gravity = Gravity.CENTER; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, 6.dp, 0, 0)
            }, LinearLayout.LayoutParams(96.dp, WRAP))
            strip.addView(cell, LinearLayout.LayoutParams(WRAP, WRAP).apply { if (strip.childCount > 0) leftMargin = 10.dp })
        }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(scroller); addView(hint) }
        ui.custom(cards, box, padH = 0)
        select()
        val at = WidgetLook.ALL.indexOfFirst { it.first == prefs.widgetStyle }.coerceAtLeast(0)
        scroller.post { scroller.scrollTo((at * 106.dp - 60.dp).coerceAtLeast(0), 0) }
        ui.switchRow(cards, Glyph.SHAPE, Palette.indigo, "Accent outline", sp.getBoolean("widget_outline", false)) {
            sp.edit().putBoolean("widget_outline", it).apply()
            WidgetRegistry.refreshAll()
        }
        ui.footer(col, "Text colours are worked out from the card, so they stay readable on every look.")

        val corners = ui.group(col, "Widget corners")
        for ((size, label) in listOf(8 to "Subtle", 16 to "Soft", 22 to "Rounded", 32 to "Extra round")) {
            ui.checkRow(corners, label, sp.getInt("widget_corner", 22) == size) {
                sp.edit().putInt("widget_corner", size).apply(); refresh()
            }
        }

        val type = ui.group(col, "Typeface")
        val chosen = sp.getString("widget_font", "default") ?: "default"
        for ((key, label) in TypeChoice.ALL) {
            val missing = if (Fonts.has(key)) null else "This phone doesn't have it, so the system font is used."
            ui.checkRow(type, label, chosen == key, missing) {
                sp.edit().putString("widget_font", key).apply()
                a.app.applyGlobals()
                // App names on the Home Screen and in App Pages use it too
                a.bump()
                refresh()
            }
        }
        ui.footer(col, "Used for Tubelight widgets, app names on the Home Screen and App Pages. Some clock faces have their own lettering.")

        val response = ui.group(col, "Touch and motion")
        val touch = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        touch.addView(TextView(a).apply { text = "Vibration strength"; textSize = 15f; setTextColor(Palette.text); setPadding(0, 0, 0, 8.dp) })
        touch.addView(IosSegmented(a, Haptics.ALL.map { it.second }).apply {
            selected = Haptics.ALL.indexOfFirst { it.first == sp.getString("haptic_strength", "normal") }.let { if (it < 0) 2 else it }
            onChange = {
                sp.edit().putString("haptic_strength", Haptics.ALL[it].first).apply()
                a.app.applyGlobals()
                hapticLong()
            }
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        ui.custom(response, touch)
        ui.switchRow(response, Glyph.VIBRATE, Palette.blue, "Widget tap feedback", sp.getBoolean("widget_haptic", false)) {
            sp.edit().putBoolean("widget_haptic", it).apply()
            WidgetRegistry.refreshAll()
        }
        ui.switchRow(response, Glyph.SPEED, Palette.orange, "Reduce motion", prefs.reduceMotion) {
            prefs.reduceMotion = it
            a.app.applyGlobals()
            WidgetRegistry.refreshAll()
        }
        ui.footer(col, "How strong each step feels depends on the phone. Its own touch vibration setting has to be on.")

        ui.footer(col, "Photo widgets share a private copy of the image you select. Hold a Photo widget and choose Clear shared photo to remove it.")
        return sv
    }

    /** A small widget card in one look, on a piece of wallpaper. */
    private class LookPreview(ctx: Context, private val id: String) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sky = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            sky.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF3A5F8F.toInt(), 0xFFB98563.toInt(), Shader.TileMode.CLAMP)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = 14f.dp
            c.drawRoundRect(0f, 0f, w, h, r, r, sky)
            val look = WidgetLook.of(id, Palette.dark, Palette.accent)
            val l = 9f.dp; val t = 10f.dp; val rr = 10f.dp
            p.shader = null; p.style = Paint.Style.FILL
            if (look != null) {
                p.color = look.fill
                if (look.fill2 != look.fill) { p.color = -1; p.shader = LinearGradient(l, t, w - l, h - t, look.fill, look.fill2, Shader.TileMode.CLAMP) }
                c.drawRoundRect(l, t, w - l, h - t, rr, rr, p)
                p.shader = null
                if (look.glow != 0) {
                    p.color = -1
                    p.shader = RadialGradient(l + 12f.dp, t, w * 0.7f, look.glow, look.glow and 0xFFFFFF, Shader.TileMode.CLAMP)
                    c.drawRoundRect(l, t, w - l, h - t, rr, rr, p)
                    p.shader = null
                }
            } else if (id == "glass") { p.color = 0x47FFFFFF; c.drawRoundRect(l, t, w - l, h - t, rr, rr, p) }
            val ink = look?.ink ?: -1
            p.typeface = Fonts.semibold; p.textSize = 17f.dp; p.color = ink; p.textAlign = Paint.Align.LEFT
            c.drawText("Aa", l + 9f.dp, h / 2f + 1f.dp, p)
            p.color = look?.ink2 ?: 0xCCFFFFFF.toInt()
            c.drawRoundRect(l + 9f.dp, h / 2f + 8f.dp, l + 45f.dp, h / 2f + 12f.dp, 2f.dp, 2f.dp, p)
            if ((parent as? View)?.isSelected == true) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f.dp; p.color = Palette.accent
                val d = p.strokeWidth / 2
                c.drawRoundRect(d, d, w - d, h - d, r - d, r - d, p)
            }
        }
    }
}
