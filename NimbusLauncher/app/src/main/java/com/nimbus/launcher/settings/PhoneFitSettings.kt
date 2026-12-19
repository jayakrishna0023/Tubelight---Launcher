package com.nimbus.launcher.settings

import android.view.View

/** Settings › Fit This Phone: grid, margins and background rules for this phone. */
object PhoneFitSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, _) = ui.page()
        return sv
    }
}
