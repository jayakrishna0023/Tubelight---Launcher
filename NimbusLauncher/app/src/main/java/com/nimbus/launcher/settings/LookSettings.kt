package com.nimbus.launcher.settings

import android.view.View

/** Settings › Look & Feel: widget look, corners, typeface, motion, touch. */
object LookSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, _) = ui.page()
        return sv
    }
}
