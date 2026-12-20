package com.nimbus.launcher.settings

import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import com.nimbus.launcher.model.HomePreset
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.util.*

/** Schematics use the same spans and grid dimensions as the selected Home preset. */
internal fun presetGallery(a: SettingsActivity, group: LinearLayout, choose: (HomePreset) -> Unit) {
    val strip = LinearLayout(a).apply { setPadding(12.dp, 12.dp, 4.dp, 12.dp) }
    val scroll = HorizontalScrollView(a).apply {
        isHorizontalScrollBarEnabled = false
        addView(strip)
    }
    val colors = listOf(0x5147AC, 0x354656, 0xA74737, 0x155C94, 0x36615B, 0x116951, 0x794677)
    val cols = a.prefs.gridCols
    val rows = a.prefs.gridRows
    HomePreset.entries.forEachIndexed { index, preset ->
        val tint = colors[index] or Color.BLACK
        val plan = preset.plan(cols, rows)
        val tile = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(tint, Color.rgb(Color.red(tint)/2, Color.green(tint)/2, Color.blue(tint)/2))).apply {
                cornerRadius = 18f.dp
            }
            clipToOutline = true
            foreground = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x45FFFFFF), null, null)
            contentDescription = preset.title + ". " + plan.filter { it.kind != Widgets.SPACER }.joinToString(", ") { Widgets.title(it.kind) }
            setOnClickListener { choose(preset) }
            addView(object : View(a) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c: Canvas) {
                    val dx = (width - 24f.dp) / cols
                    val dy = (height - 16f.dp) / rows
                    val taken = BooleanArray(cols * rows)
                    for (part in plan) {
                        val pos = taken.indices.firstOrNull { n ->
                            n % cols + part.sx <= cols && n / cols + part.sy <= rows &&
                                (0 until part.sy).all { y -> (0 until part.sx).all { x -> !taken[n + y * cols + x] } }
                        } ?: continue
                        repeat(part.sy) { y -> repeat(part.sx) { x -> taken[pos + y * cols + x] = true } }
                        if (part.kind == Widgets.SPACER) continue
                        val box = RectF(12f.dp + pos % cols * dx, 12f.dp + pos / cols * dy,
                            12f.dp + (pos % cols + part.sx) * dx, 12f.dp + (pos / cols + part.sy) * dy)
                        box.inset(2f.dp, 2f.dp)
                        paint.color = 0x42FFFFFF
                        c.drawRoundRect(box, 6f.dp, 6f.dp, paint)
                        val icon = when (part.kind) {
                            Widgets.STYLECLOCK, "minimal_clock" -> Glyph.CLOCK
                            Widgets.SEARCH, "minimal_search" -> Glyph.SEARCH
                            Widgets.VINYL, Widgets.MUSIC -> Glyph.MUSIC
                            Widgets.MONEY, Widgets.PAY -> Glyph.QR
                            Widgets.CALENDAR, Widgets.AGENDA -> Glyph.CALENDAR
                            Widgets.PINNED -> Glyph.STAR
                            else -> Glyph.GRID
                        }
                        val scale = minOf(21f.dp, box.height() * .74f, box.width() * .8f) / 24f
                        c.save()
                        c.translate(box.centerX() - 12 * scale, box.centerY() - 12 * scale)
                        c.scale(scale, scale)
                        paint.color = Color.WHITE
                        Glyphs.draw(c, icon, paint, 2f)
                        paint.style = Paint.Style.FILL
                        c.restore()
                    }
                }
            }, LinearLayout.LayoutParams(MATCH, 138.dp))
            addView(TextView(a).apply {
                text = preset.title
                typeface = Fonts.semibold
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(6.dp, 4.dp, 6.dp, 12.dp)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        strip.addView(tile, LinearLayout.LayoutParams(132.dp, MATCH).apply { marginEnd = 8.dp })
    }
    group.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP))
}