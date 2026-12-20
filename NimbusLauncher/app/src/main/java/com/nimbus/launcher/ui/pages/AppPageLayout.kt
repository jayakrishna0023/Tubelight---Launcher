package com.nimbus.launcher.ui.pages

internal object AppPageLayout {
    fun columns(widthDp: Float, preferred: Int): Int {
        val limit = (widthDp / 58f).toInt().coerceIn(1, 10)
        val desired = if (preferred in 3..6) preferred else (widthDp / 76f).toInt()
        return desired.coerceIn(1, limit)
    }
}
