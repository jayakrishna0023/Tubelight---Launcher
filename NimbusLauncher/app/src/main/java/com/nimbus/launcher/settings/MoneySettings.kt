package com.nimbus.launcher.settings

import android.hardware.Sensor
import android.hardware.SensorManager
import android.view.View
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.island.Receipts
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.money.Money
import com.nimbus.launcher.ui.HomeShake
import com.nimbus.launcher.ui.ShakeLevel
import com.nimbus.launcher.ui.ShakeMotion
import com.nimbus.launcher.util.*

object MoneySettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Payments and spending")
        ui.row(g, Glyph.PLUS, Palette.green, "Pay & Log", subtitle = "Enter an amount and purpose, then open a payment app or log it here.") {
            a.startActivity(Money.addIntent(a))
        }
        ui.row(g, Glyph.LIST, Palette.teal, "Money history", subtitle = "Review pending payments, spending and budgets.") {
            a.startActivity(Money.openIntent(a))
        }
        ui.row(g, Glyph.QR, Palette.blue, "Payment app") { a.push("payapp") }
        ui.row(g, Glyph.WIDGET, Palette.indigo, "Add Money to Home", chevron = false) {
            if (a.prefs.lockLayout) { a.toast("Unlock your Home layout first"); return@row }
            if (!a.app.model.loaded) { a.toast("Open the Tubelight home screen first"); return@row }
            a.app.model.addWidgetToTop(Widgets.MONEY, 2, 1)
            a.bump()
            a.toast("Money added. Tap + to pay or log.")
        }
        ui.row(g, Glyph.GESTURE, Palette.indigo, "Home shortcuts", subtitle = "Pin actions or customize quick actions.") { a.push("extras") }
        ui.footer(col, "Share text or a UPI link to Pay & Log. Always check your payment app before confirming. Only confirmed entries count toward totals.")

        shakeControls(a, ui, col)

        if (BuildConfig.NOTIFICATIONS) {
            val sources = Receipts.sources(a)
            val auto = ui.group(col, "Money received")
            ui.switchRow(auto, Glyph.DOWNLOAD, Palette.green, "Log money received automatically", sources.autoLog,
                "Saved as Received, marked \"Added automatically\".") { sources.autoLog = it; a.refresh() }
            if (sources.autoLog) {
                val ready = SysActions.notificationAccessGranted(a) && sources.anySelected()
                ui.row(auto, Glyph.BELL, Palette.red, "Allowed sources", if (ready) null else "Not set up",
                    subtitle = "Choose the apps and allow notification access.") { a.push("island") }
            }
            ui.footer(col, "Reads the payment alerts of the apps you chose under Dynamic Island, and saves only the amount, the app and the time. Alerts can be wrong or forged, so check your bank app. Silent alerts are skipped.")
        }
        ui.footer(col, "Money uses your phone’s screen lock when available. Entries are encrypted on this device and excluded from backups. Manage widget totals, export or erase the log under Money history › Privacy.")
        return sv
    }

    fun shakePage(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        shakeControls(a, ui, col)
        val shortcuts = ui.group(col, "More shortcuts")
        ui.row(shortcuts, Glyph.GESTURE, Palette.blue, "Gestures") { a.push("gestures") }
        ui.row(shortcuts, Glyph.QR, Palette.green, "Money") { a.push("money") }
        return sv
    }

    private fun shakeControls(a: SettingsActivity, ui: Ui, col: android.widget.LinearLayout) {
        if (a.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) {
            val sp = a.prefs.sp
            val shake = ui.group(col, "Home gesture")
            ui.switchRow(shake, Glyph.VIBRATE, Palette.indigo, "Shake for Pay & Log", HomeShake.enabled(sp),
                "Shake side to side on Home to enter an amount and purpose.") { sp.edit().putBoolean(HomeShake.KEY, it).apply(); a.refresh() }
            if (HomeShake.enabled(sp)) ui.custom(shake, IosSegmented(a, ShakeLevel.entries.map { it.title }).apply {
                selected = HomeShake.level(sp).ordinal
                contentDescription = "How hard to shake: ${HomeShake.level(sp).title}"
                onChange = {
                    sp.edit().putString(HomeShake.LEVEL, ShakeLevel.entries[it].id).apply()
                    contentDescription = "How hard to shake: ${ShakeLevel.entries[it].title}"
                }
            })
            if (HomeShake.enabled(sp)) {
                ui.row(shake, Glyph.VIBRATE, Palette.teal, "Test sensitivity", chevron = false,
                    subtitle = "Try a shake without opening Pay & Log.") { testShake(a, HomeShake.level(sp)) }
            }
            ui.footer(col, "The shortcut works only on unlocked Home. Choose Firm if it opens by accident. Shaking never sends money or saves an entry.")
        } else ui.footer(col, "This phone has no motion sensor. Use the Pay shortcut on Home.")
    }

    private fun testShake(a: SettingsActivity, level: ShakeLevel) {
        val manager = a.getSystemService(SensorManager::class.java) ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val motion = ShakeMotion(level.threshold)
        val dialog = android.app.AlertDialog.Builder(a)
            .setTitle("Try a shake · ${level.title}")
            .setMessage("Hold your phone securely and shake it side to side within 10 seconds.")
            .setNegativeButton("Close", null).create()
        val view = a.window.decorView
        var active = true
        val listener = object : android.hardware.SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: android.hardware.SensorEvent) {
                if (!active || dialog.window?.decorView?.hasWindowFocus() != true) return
                val v = event.values
                if (motion.offer(event.timestamp / 1_000_000L, v[0], v[1], v[2])) {
                    active = false
                    manager.unregisterListener(this)
                    dialog.setTitle("Shake detected")
                    dialog.setMessage("This motion will open Pay & Log on Home.")
                }
            }
        }
        val timeout = Runnable {
            if (active) {
                active = false
                manager.unregisterListener(listener)
                dialog.setTitle("No shake detected")
                dialog.setMessage("Try a quicker side-to-side motion or choose Light.")
            }
        }
        dialog.setOnDismissListener {
            active = false
            manager.unregisterListener(listener)
            view.removeCallbacks(timeout)
        }
        dialog.setOnShowListener {
            if (manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)) {
                view.postDelayed(timeout, 10_000L)
            } else {
                dialog.setMessage("Motion sensor unavailable. Try again later.")
            }
        }
        dialog.show()
        dialog.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { focused ->
            if (!focused && dialog.isShowing) dialog.dismiss()
        }
    }
}
