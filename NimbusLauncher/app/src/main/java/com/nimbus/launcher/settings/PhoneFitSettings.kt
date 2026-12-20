package com.nimbus.launcher.settings

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.nimbus.launcher.ui.Box
import com.nimbus.launcher.ui.DeviceProfile
import com.nimbus.launcher.ui.GridFit
import com.nimbus.launcher.ui.GridMath
import com.nimbus.launcher.ui.GridSpec
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import kotlin.math.roundToInt

/** New installs only. Existing homes and settings chosen before the first Home launch take precedence. */
object PhoneFit {
    fun onFirstRun(ctx: Context, prefs: Prefs) {
        if (prefs.firstRun != 0L || prefs.onboarded || prefs.lockLayout) return
        if (listOf(Prefs.K.GRID_COLS, Prefs.K.GRID_ROWS, Prefs.K.LABEL_SIZE, Prefs.K.ICON_SCALE,
                DeviceProfile.PREF_SIDE, DeviceProfile.PREF_DOCK_GAP).any(prefs.sp::contains)) return
        val spec = runCatching { DeviceProfile.homeSpec(ctx, prefs) }.getOrNull() ?: return
        recommend(prefs, GridFit.recommend(spec))
    }

    fun recommend(prefs: Prefs, choice: GridFit.Choice) {
        prefs.sp.edit()
            .putInt(Prefs.K.GRID_COLS, choice.cols).putInt(Prefs.K.GRID_ROWS, choice.rows)
            .putInt(Prefs.K.ICON_SCALE, choice.iconPercent).putString(Prefs.K.LABEL_SIZE, choice.labelMode)
            .remove(DeviceProfile.PREF_SIDE).remove(DeviceProfile.PREF_DOCK_GAP).apply()
    }
}

object PhoneFitSettings {
    private const val LARGE = "fit_large"

    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val prefs = a.prefs
        val spec = DeviceProfile.homeSpec(a, prefs)
        val choice = GridFit.recommend(spec)
        val m = GridMath(spec)
        val g = ui.group(col, "Home preview")
        val preview = GridPreview(a, m)
        val holder = LinearLayout(a)
        holder.addView(preview, LinearLayout.LayoutParams(MATCH, 195.dp))
        ui.custom(g, holder)
        val fewer = m.comfortableRows()
        val fit = when {
            m.tight && fewer == m.rows -> "Space is tight. Try a smaller dock gap or turn off the dock."
            spec.showLabels && !m.showLabels -> "Names are hidden to avoid overlap. Try fewer rows."
            m.tight -> "Space is tight. Try $fewer rows or a smaller dock gap."
            else -> "Grid and dock fit between the system bars."
        }
        ui.row(g, Glyph.PHONE, Palette.blue, "${m.cols} × ${m.rows} grid · ${(m.iconSize / spec.density).roundToInt()} dp icons",
            subtitle = "${spec.width} × ${spec.height} px · $fit", chevron = false)
        if (prefs.lockLayout) {
            ui.row(g, Glyph.LOCK, Palette.orange, "Layout locked", subtitle = "Unlock your layout in Home Screen settings to adjust the grid.") { a.push("home") }
        } else {
            val current = GridFit.Choice(m.cols, m.rows, spec.iconPercent, spec.labelMode)
            val recommended = GridFit.same(choice, current) && spec.sideMarginDp == GridSpec.AUTO && spec.dockGapDp == 0
            val size = "${choice.cols} × ${choice.rows}"
            ui.row(g, Glyph.SPARKLE, Palette.indigo, if (recommended) "Recommended fit active" else "Use recommended fit",
                subtitle = "$size grid · ${choice.iconPercent}% icons · Automatic spacing", chevron = !recommended) {
                if (!recommended) confirm(a, size) { PhoneFit.recommend(prefs, choice) }
            }
            val space = ui.group(col, "Spacing")
            fun slider(name: String, key: String, initial: Int, maxDp: Int, update: (GridSpec, Int) -> GridSpec) {
                val block = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
                val title = TextView(a).apply { textSize = 16f; setTextColor(Palette.text) }
                fun label(value: Int) {
                    title.text = "$name · $value dp"
                    preview.math = GridMath(update(preview.math.spec, value))
                }
                block.addView(title)
                val bar = SeekBar(a).apply {
                    max = maxDp
                    progress = initial.coerceIn(0, max)
                    contentDescription = name
                    title.text = "$name · $progress dp"
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(bar: SeekBar) {}
                        override fun onProgressChanged(bar: SeekBar, pos: Int, user: Boolean) {
                            if (user) {
                                label(pos)
                                prefs.sp.edit().putInt(key, pos).apply()
                            }
                        }
                        override fun onStopTrackingTouch(bar: SeekBar) { a.refresh() }
                    })
                }
                block.addView(bar, LinearLayout.LayoutParams(MATCH, 48.dp))
                ui.custom(space, block)
            }
            slider("Side margins", DeviceProfile.PREF_SIDE, (m.sidePad / spec.density).roundToInt(), GridMath.MAX_SIDE_DP) { s, v -> s.copy(sideMarginDp = v) }
            slider("Extra space above dock", DeviceProfile.PREF_DOCK_GAP, spec.dockGapDp, GridMath.MAX_GAP_DP) { s, v -> s.copy(dockGapDp = v) }
            ui.row(space, Glyph.REFRESH, Palette.blue, "Reset spacing", chevron = false) {
                prefs.sp.edit().remove(DeviceProfile.PREF_SIDE).remove(DeviceProfile.PREF_DOCK_GAP).apply()
                a.refresh()
            }
            val grids = ui.group(col, "Columns × rows")
            val large = prefs.sp.getBoolean(LARGE, false)
            val extra = GridFit.largeGrids(spec)
            if (extra.isNotEmpty()) ui.switchRow(grids, Glyph.GRID, Palette.indigo, "Show larger grids", large) {
                prefs.sp.edit().putBoolean(LARGE, it).apply()
                a.refresh()
            }
            for (pair in GridFit.offered(spec, large)) {
                val selected = pair == (spec.cols to spec.rows)
                val name = "${pair.first} × ${pair.second}"
                val note = if (!GridFit.fits(spec, pair)) "Icons or names may shrink" else null
                ui.checkRow(grids, name, selected, note) {
                    if (!selected) confirm(a, name) {
                        prefs.sp.edit().putInt(Prefs.K.GRID_COLS, pair.first).putInt(Prefs.K.GRID_ROWS, pair.second).apply()
                    }
                }
            }
        }

        val help = ui.group(col, "On ${Build.MANUFACTURER} ${Build.MODEL}")
        ui.row(help, Glyph.HOME, Palette.blue, "Default home app") { a.safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
        val hint = when (Build.MANUFACTURER.lowercase()) {
            "realme", "oppo", "oneplus" -> "Check battery usage, background activity and auto launch."
            "xiaomi", "redmi", "poco" -> "Check battery saver and background autostart."
            "samsung" -> "Check whether Tubelight is listed under sleeping apps."
            "vivo", "iqoo" -> "Check background power usage and autostart."
            "honor", "huawei" -> "Check App launch and background activity."
            else -> "Check app battery usage and background restrictions."
        }
        ui.row(help, Glyph.BATTERY, Palette.green, "App settings", subtitle = "If background updates stop, ${hint.replaceFirstChar { it.lowercase() }}") {
            a.safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
        }
        ui.footer(col, "Options vary by Android version. Leave battery settings unchanged if updates work normally.")
        return sv
    }

    private fun confirm(a: SettingsActivity, size: String, apply: () -> Unit) {
        IosAlert.show(a, "Apply $size?", "Apps and widgets may move to another row or page.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Apply") { if (!a.prefs.lockLayout) apply(); a.refresh() }
        ))
    }
}

private class GridPreview(ctx: Context, initial: GridMath) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var math = initial
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val m = math
        val zoom = minOf(width.toFloat() / m.width, height.toFloat() / m.height)
        canvas.save()
        canvas.translate((width - m.width * zoom) / 2, (height - m.height * zoom) / 2)
        canvas.scale(zoom, zoom)
        fun box(b: Box, color: Int, curve: Float = .24f) {
            p.color = color
            val r = minOf(b.width, b.height) * curve
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, p)
        }
        box(Box(0, 0, m.width, m.height), Palette.fill2, .09f)
        if (m.notchHeight > 0) {
            val x = (m.gridLeft + m.gridRight) / 2
            val h = m.notchHeight
            box(Box(x - h, m.notchTop + h / 3, x + h, m.notchTop + h * 2 / 3), Palette.text, .5f)
        }
        for (r in 0 until m.rows) for (c in 0 until m.cols) {
            box(m.icon(c, r), Palette.accent)
            m.label(c, r)?.let {
                val dx = it.width / 5
                box(Box(it.left + dx, it.top, it.right - dx, it.top + it.height / 2), Palette.text3)
            }
        }
        if (m.spec.dockEnabled) {
            box(m.dock, Palette.cell, .38f)
            for (i in 0 until m.dockMax) box(m.dockIcon(i, m.dockMax), Palette.indigo)
        }
        canvas.restore()
    }
}
