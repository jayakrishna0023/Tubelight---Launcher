package com.nimbus.launcher.settings

import android.view.View
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.island.HomeNotch
import com.nimbus.launcher.island.Receipts
import com.nimbus.launcher.model.PayApps
import com.nimbus.launcher.money.MoneyNotice
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions

object IslandSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val prefs = a.prefs
        val g = ui.group(col, "Home screen only")
        ui.switchRow(g, Glyph.SPARKLE, Palette.graphite, "Dynamic Island", prefs.islandEnabled) {
            prefs.islandEnabled = it
            a.refresh()
        }
        ui.footer(col, "Follows the front camera below the status bar. It never draws over other apps or uses Tubelight Gestures.")
        if (!prefs.islandEnabled) return sv
        ui.switchRow(g, Glyph.EYE, Palette.gray, "Small notch when idle", prefs.islandIdle) {
            prefs.islandIdle = it
        }
        if (!BuildConfig.NOTIFICATIONS) {
            ui.footer(col, "Standard can show the small idle notch. Music and incoming payment alerts require Notch or Full with optional notification access.")
            return sv
        }
        val g2 = ui.group(col, "Music and payments")
        val allowed = SysActions.notificationAccessGranted(a)
        ui.row(g2, Glyph.BELL, Palette.red, "Notification access", if (allowed) "Allowed" else "Off") {
            SysActions.openNotificationAccess(a)
        }
        ui.switchRow(g2, Glyph.MUSIC, Palette.pink, "Now playing", prefs.islandMusic,
            "Tap for previous, pause and next. Hold to open the music app.") { prefs.islandMusic = it }
        ui.footer(col, "Android grants access to notifications across apps. Turn this on only if you trust Tubelight. You can revoke access here anytime.")
        val g4 = ui.group(col, "Preview")
        ui.row(g4, Glyph.MUSIC, Palette.pink, "Preview music") { HomeNotch.preview(a, HomeNotch.Sample.MUSIC) }
        ui.row(g4, Glyph.DOWNLOAD, Palette.green, "Preview ₹500 received") { HomeNotch.preview(a, HomeNotch.Sample.MONEY) }
        ui.footer(col, "Goes Home and shows a sample for a few seconds. Nothing is played or logged.")
        val sources = Receipts.sources(a)
        val g3 = ui.group(col, "Money received")
        ui.switchRow(g3, Glyph.EYE_OFF, Palette.indigo, "Hide amounts", sources.mask,
            "Show dots instead of the amount on Home.") { sources.mask = it }
        ui.footer(col, "Choose trusted apps below. A payment that arrives while you use another app is shown once when you come back Home within 10 minutes. Tubelight keeps only the amount, the app and the time, in memory. Tap it to review it in Money." +
            if (sources.autoLog) " These payments are also added to Money automatically (Settings › Money)." else " Nothing is logged unless you save it.")
        val providers = ui.group(col, "Allowed sources")
        val loading = ui.row(providers, null, 0, "Checking installed apps…", chevron = false)
        Exec.io.execute {
            val apps = sources.available().map { Triple(it, PayApps.label(a, it), sources.selected(it)) }
            Exec.ui {
                if (!a.isDestroyed && !a.isFinishing) {
                    providers.removeView(loading)
                    if (apps.isEmpty()) ui.row(providers, null, 0, "No supported apps found", chevron = false)
                    for ((pkg, name, selected) in apps) {
                        val sms = MoneyNotice.isSms(pkg)
                        ui.switchRow(providers, if (sms) Glyph.BELL else Glyph.QR, Palette.green,
                            if (sms) "Bank SMS · $name" else name, selected, pkg) {
                            sources.select(pkg, it)
                        }
                    }
                }
            }
        }
        ui.footer(col, "Alerts can be wrong or forged, especially SMS. Only some English credit formats and bank sender IDs are recognized. Always verify the deposit in your bank app.")
        return sv
    }
}
