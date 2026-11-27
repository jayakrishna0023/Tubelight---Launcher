package com.nimbus.launcher.util

import android.content.Context
import android.provider.Settings

/**
 * While the Dynamic Island shows new notifications, realme's own pop-up (heads-up) banner is turned
 * off so a message doesn't appear twice. It comes back in full-screen apps (where the island hides),
 * when the island is turned off, and whenever Tubelight stops. Tubelight only turns pop-ups back on if it
 * was Tubelight that turned them off. Needs WRITE_SECURE_SETTINGS (granted once over USB).
 */
object HeadsUp {
    private const val KEY = "heads_up_notifications_enabled"
    private const val OWNED = "hun_owned"

    fun canControl(ctx: Context) = SysActions.canWriteSecure(ctx)

    fun set(ctx: Context, enabled: Boolean) {
        if (!canControl(ctx)) return
        val sp = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)
        val cr = ctx.contentResolver
        try {
            val cur = Settings.Global.getInt(cr, KEY, 1)
            if (!enabled) {
                if (cur != 0) { Settings.Global.putInt(cr, KEY, 0); sp.edit().putBoolean(OWNED, true).apply() }
            } else if (sp.getBoolean(OWNED, false)) {
                if (cur != 1) Settings.Global.putInt(cr, KEY, 1)
                sp.edit().putBoolean(OWNED, false).apply()
            }
        } catch (_: Exception) {}
    }
}
