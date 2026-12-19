package com.nimbus.launcher.settings

import android.view.View

/** Settings › Money: the log's lock, automatic logging, payment app and export. */
object MoneySettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, _) = ui.page()
        return sv
    }
}
