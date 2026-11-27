package com.nimbus.launcher.optimizer

import android.animation.ValueAnimator
import android.app.Activity
import android.app.usage.UsageStatsManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.NimbusApp
import com.nimbus.launcher.nimbus
import com.nimbus.launcher.settings.Ui
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast
import java.util.Calendar
import java.util.Locale

/**
 * Device Care: honest, permission-aware phone optimizer. It shows real numbers and only
 * performs actions Android allows; anything else opens the right system screen.
 */
class OptimizerActivity : Activity() {
    private lateinit var app: NimbusApp
    private lateinit var ui: Ui
    private lateinit var frame: FrameLayout
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = nimbus
        app.applyGlobals()
        ui = Ui(this)
        window.setDecorFitsSystemWindows(false)
        frame = FrameLayout(this).apply { setBackgroundColor(Palette.groupedBg) }
        setContentView(frame)
        frame.setOnApplyWindowInsetsListener { v, ins ->
            val t = ins.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
            val b = ins.getInsets(WindowInsets.Type.navigationBars()).bottom
            v.setPadding(0, t, 0, b)
            ins
        }
        window.insetsController?.setSystemBarsAppearance(
            if (Palette.dark) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val y = (frame.getChildAt(0) as? android.widget.ScrollView)?.scrollY ?: 0
        frame.removeAllViews()
        val (sv, col) = ui.page()
        frame.addView(sv, FrameLayout.LayoutParams(MATCH, MATCH))
        sv.post { sv.scrollTo(0, y) }
        ui.largeTitle(col, "Device Care")

        val mem = SystemInfo.memory(this)
        val st = SystemInfo.storage()
        val bat = SystemInfo.battery(this)
        val anim = SysActions.animationScale(this)
        val score = healthScore(mem, st, bat, anim)

        val head = ui.group(col, topGap = false)
        ui.custom(head, ScoreView(this, score, statusFor(score)), 16.dp, 16.dp)

        // RAM
        val g = ui.group(col, "Memory (RAM)")
        ui.custom(g, BarView(this, mem.usedFraction, Palette.blue,
            "${SystemInfo.formatBytes(mem.used)} of ${SystemInfo.formatBytes(mem.total)} used", "${SystemInfo.formatBytes(mem.avail)} free"))
        ui.row(g, Glyph.SPARKLE, Palette.green, if (busy) "Boosting…" else "Boost RAM", chevron = false,
            subtitle = "Closes cached background apps") { boost() }
        ui.row(g, Glyph.CHIP, Palette.indigo, "RAM Expansion (virtual RAM)", subtitle = "realme: Settings › About phone › RAM") {
            if (!safeStart(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))) safeStart(Intent(Settings.ACTION_SETTINGS))
        }

        // Storage
        val g2 = ui.group(col, "Storage")
        ui.custom(g2, BarView(this, st.usedFraction, Palette.purple,
            "${SystemInfo.formatBytes(st.used)} of ${SystemInfo.formatBytes(st.total)} used", "${SystemInfo.formatBytes(st.free)} free"))
        ui.row(g2, Glyph.STORAGE, Palette.gray, "Manage Storage", subtitle = "Clear caches, large files and unused apps") {
            if (!safeStart(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))) safeStart(Intent(Settings.ACTION_SETTINGS))
        }
        ui.row(g2, Glyph.TRASH, Palette.red, "Free Up Space", subtitle = "Android's built-in cleaner") {
            if (!safeStart(Intent(android.os.storage.StorageManager.ACTION_MANAGE_STORAGE))) safeStart(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        }
        if (st.usedFraction > 0.85f) ui.footer(col, "Storage above ~85% slows down flash writes and app installs. Try to keep at least 15% free.")

        // Battery
        val g3 = ui.group(col, "Battery")
        ui.row(g3, Glyph.BATTERY, if (bat.level <= 20) Palette.red else Palette.green, "${bat.level}%", if (bat.charging) "Charging · ${bat.plugged}" else bat.plugged, false)
        ui.row(g3, Glyph.THERMO, if (bat.tempC >= 40f) Palette.red else Palette.orange, "Temperature", String.format(Locale.US, "%.1f °C", bat.tempC), false)
        ui.row(g3, Glyph.HEART, Palette.pink, "Health", bat.health, false)
        ui.row(g3, Glyph.BOLT, Palette.yellow, "Voltage", String.format(Locale.US, "%.2f V", bat.voltageMv / 1000f), false)
        if (bat.cycles >= 0) ui.row(g3, Glyph.REFRESH, Palette.blue, "Charge Cycles", bat.cycles.toString(), false)
        ui.row(g3, Glyph.LEAF, Palette.green, "Battery Usage") { if (!safeStart(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))) safeStart(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        ui.row(g3, Glyph.SHIELD, Palette.indigo, "Battery Optimization", subtitle = "Choose which apps may run in background") {
            safeStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        // Speed tweaks
        val g4 = ui.group(col, "Speed tweaks")
        if (SysActions.canWriteSecure(this)) {
            ui.row(g4, Glyph.SPEED, Palette.green, "System Animation Speed", "${fmtScale(anim)}x") { chooseAnimScale() }
        } else {
            ui.row(g4, Glyph.SPEED, Palette.green, "System Animation Speed", "${fmtScale(anim)}x", subtitle = "Faster animations make the whole phone feel quicker") { adbHelp() }
        }
        ui.row(g4, Glyph.SUN, Palette.blue, "90 Hz Refresh Rate", subtitle = "Display › Screen refresh rate › High") {
            safeStart(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        }
        ui.row(g4, Glyph.APPS, Palette.orange, "Auto-launch Manager", subtitle = "Stop apps from starting by themselves") { openAutoStart() }
        ui.row(g4, Glyph.CHIP, Palette.gray, "Developer Options") {
            if (!safeStart(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) toast("Tap Build number 7 times in About phone first")
        }
        ui.row(g4, Glyph.HOME, Palette.blue, "Keep Tubelight in Memory", subtitle = "Recents › Tubelight › Lock (realme)") {
            IosAlert.show(this, "Keep Tubelight fast", "Realme UI may close background apps to save battery. Tubelight is protected automatically while it is your Home app. Also: Settings › Battery › App battery management › Tubelight Launcher › Allow background activity.",
                listOf(IosAlert.Button("OK", IosAlert.CANCEL), IosAlert.Button("Open App Info") { SysActions.appDetails(this, packageName) }))
        }

        // Heavy apps
        val g5 = ui.group(col, "Most used today")
        if (SysActions.usageAccessGranted(this)) {
            val top = topApps()
            if (top.isEmpty()) ui.row(g5, null, 0, "No usage recorded yet today", chevron = false)
            for ((pkg, ms) in top) {
                val a = app.model.apps.firstOrNull { it.pkg == pkg }
                val label = a?.label ?: pkg
                ui.row(g5, null, 0, label, fmtDuration(ms), bitmap = a?.let { app.model.icon(it.key) }, subtitle = "Tap to force stop or limit") {
                    SysActions.appDetails(this, pkg)
                }
            }
        } else {
            ui.row(g5, Glyph.CLOCK, Palette.indigo, "Allow Usage Access", subtitle = "See which apps use your phone the most") { SysActions.requestUsageAccess(this) }
        }

        // Device
        val g6 = ui.group(col, "This phone")
        ui.row(g6, null, 0, "Model", if (SystemInfo.isNarzo50Pro()) "realme narzo 50 Pro 5G" else "${Build.MANUFACTURER} ${Build.MODEL}", false)
        ui.row(g6, null, 0, "Android", "${Build.VERSION.RELEASE} · patch ${Build.VERSION.SECURITY_PATCH}", false)
        sysProp("ro.build.version.realmeui")?.let { ui.row(g6, null, 0, "realme UI", it, false) }
            ?: sysProp("ro.build.version.oplusrom")?.let { ui.row(g6, null, 0, "realme UI / ColorOS", it, false) }
        ui.row(g6, null, 0, "Chipset", SystemInfo.socName(), false)
        val maxF = SystemInfo.maxCpuFreqMhz()
        ui.row(g6, null, 0, "CPU", "${SystemInfo.cpuCores()} cores" + if (maxF > 0) " · up to ${String.format(Locale.US, "%.2f", maxF / 1000f)} GHz" else "", false)
        display?.let { d -> ui.row(g6, null, 0, "Display", "${d.mode.physicalWidth}×${d.mode.physicalHeight} · now ${d.refreshRate.toInt()} Hz · max ${d.supportedModes.maxOf { it.refreshRate }.toInt()} Hz", false) }
        ui.row(g6, null, 0, "Uptime", SystemInfo.uptime(), false)
        ui.footer(col, "Tip: restart your phone once a week, keep 15% storage free, and use 0.5x animations for the snappiest feel on the Dimensity 920.")
    }


    private fun healthScore(m: SystemInfo.Mem, s: SystemInfo.Storage, b: SystemInfo.Battery, anim: Float): Int {
        var score = 100
        if (m.usedFraction > 0.9f) score -= 18 else if (m.usedFraction > 0.8f) score -= 9
        if (s.usedFraction > 0.92f) score -= 22 else if (s.usedFraction > 0.85f) score -= 12 else if (s.usedFraction > 0.75f) score -= 5
        if (b.tempC >= 42f) score -= 18 else if (b.tempC >= 38f) score -= 8
        if (b.level < 15 && !b.charging) score -= 6
        if (anim > 0.75f) score -= 4
        return score.coerceIn(0, 100)
    }

    private fun statusFor(score: Int) = when {
        score >= 90 -> "Excellent — your phone is in great shape"
        score >= 75 -> "Good — a couple of things could be better"
        score >= 55 -> "Fair — try the suggestions below"
        else -> "Needs attention"
    }

    private fun fmtScale(f: Float) = if (f == f.toInt().toFloat()) f.toInt().toString() else String.format(Locale.US, "%.2f", f).trimEnd('0').trimEnd('.')

    private fun fmtDuration(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    private fun boost() {
        if (busy) return
        busy = true
        render()
        val pkgs = app.model.apps.map { it.pkg }.toSet().ifEmpty {
            packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        }
        Exec.bg.execute {
            val freed = SysActions.boost(this, pkgs)
            runOnUiThread {
                busy = false
                val mem = SystemInfo.memory(this)
                IosAlert.show(this, "Boost complete", "Freed ${SystemInfo.formatBytes(freed)}. ${SystemInfo.formatBytes(mem.avail)} of RAM is now available.\n\nAndroid only lets apps close cached background processes, so results vary.",
                    listOf(IosAlert.Button("OK", IosAlert.CANCEL)))
                render()
            }
        }
    }

    private fun chooseAnimScale() {
        IosAlert.show(this, "Animation Speed", "Lower is faster. 0.5x is the sweet spot.", listOf(
            IosAlert.Button("0.5x (fastest)") { setScale(0.5f) },
            IosAlert.Button("0.75x") { setScale(0.75f) },
            IosAlert.Button("1x (default)") { setScale(1f) },
            IosAlert.Button("Cancel", IosAlert.CANCEL)
        ))
    }

    private fun setScale(f: Float) {
        if (SysActions.setAnimationScale(this, f)) toast("Animation speed set to ${fmtScale(f)}x") else toast("Permission missing")
        render()
    }

    private fun adbHelp() {
        val cmd = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        IosAlert.show(this, "One-time setup (ADB)",
            "Android only lets apps change animation speed after a one-time grant from a computer:\n\n1. Enable Developer options › USB debugging\n2. Connect to your PC and run:\n$cmd\n\nOr set it manually: Developer options › Window/Transition/Animator scale › 0.5x.",
            listOf(
                IosAlert.Button("Copy Command") {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", cmd)); toast("Copied")
                },
                IosAlert.Button("Developer Options") { safeStart(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) },
                IosAlert.Button("Close", IosAlert.CANCEL)
            ))
    }

    private fun openAutoStart() {
        val candidates = listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity")
        )
        for (cn in candidates) if (safeStart(Intent().setComponent(cn))) return
        safeStart(Intent(Settings.ACTION_APPLICATION_SETTINGS))
    }

    private fun topApps(): List<Pair<String, Long>> = try {
        val usm = getSystemService(UsageStatsManager::class.java)
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        usm.queryAndAggregateUsageStats(cal.timeInMillis, System.currentTimeMillis())
            .values.filter { it.totalTimeInForeground > 60_000 && it.packageName != packageName }
            .sortedByDescending { it.totalTimeInForeground }.take(8).map { it.packageName to it.totalTimeInForeground }
    } catch (e: Exception) { emptyList() }

    private fun sysProp(key: String): String? = try {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) { null }

    /** Big health ring at the top. */
    private class ScoreView(ctx: Context, private val score: Int, private val status: String) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()
        private var shown = 0f
        init {
            ValueAnimator.ofFloat(0f, score.toFloat()).apply { duration = 900; addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start() }
        }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), 118.dp)
        override fun onDraw(canvas: Canvas) {
            val r = 44f.dp
            val cx = r + 8f.dp; val cy = height / 2f
            val color = when { score >= 85 -> Palette.green; score >= 65 -> Palette.orange; else -> Palette.red }
            p.style = Paint.Style.STROKE; p.strokeWidth = 9f.dp; p.strokeCap = Paint.Cap.ROUND
            p.color = Palette.fill
            canvas.drawCircle(cx, cy, r, p)
            p.color = color
            rf.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(rf, -90f, 360f * shown / 100f, false, p)
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER; p.color = Palette.text; p.typeface = Fonts.bold; p.textSize = 28f.sp
            canvas.drawText(shown.toInt().toString(), cx, cy + 10f.dp, p)
            p.textAlign = Paint.Align.LEFT
            val x = cx + r + 22f.dp
            p.textSize = 20f.sp; p.typeface = Fonts.bold
            canvas.drawText("Health score", x, cy - 6f.dp, p)
            p.textSize = 13.5f.sp; p.typeface = Fonts.regular; p.color = Palette.text2
            val tp = android.text.TextPaint(p)
            val t = android.text.TextUtils.ellipsize(status, tp, width - x - 4f.dp, android.text.TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, x, cy + 16f.dp, p)
        }
    }

    /** Horizontal usage bar with two captions. */
    private class BarView(ctx: Context, private val frac: Float, private val color: Int, private val left: String, private val right: String) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), 52.dp)
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            p.color = Palette.fill
            canvas.drawRoundRect(0f, 4f.dp, w, 16f.dp, 6f.dp, 6f.dp, p)
            p.color = if (frac > 0.9f) Palette.red else color
            canvas.drawRoundRect(0f, 4f.dp, (w * frac.coerceIn(0.02f, 1f)), 16f.dp, 6f.dp, 6f.dp, p)
            p.textSize = 14f.sp; p.typeface = Fonts.medium; p.color = Palette.text; p.textAlign = Paint.Align.LEFT
            canvas.drawText(left, 0f, 40f.dp, p)
            p.color = Palette.text2; p.textAlign = Paint.Align.RIGHT; p.typeface = Fonts.regular
            canvas.drawText(right, w, 40f.dp, p)
        }
    }
}
