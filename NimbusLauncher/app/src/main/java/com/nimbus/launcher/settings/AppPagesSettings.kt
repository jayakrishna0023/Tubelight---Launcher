package com.nimbus.launcher.settings

import android.view.View

/** Settings › App Pages: how the list of every app looks. */
object AppPagesSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, _) = ui.page()
        return sv
    }
}
