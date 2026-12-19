package com.nimbus.launcher.settings

import android.view.View

/** Settings › Dynamic Island: the minimal notch. */
object IslandSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, _) = ui.page()
        return sv
    }
}
