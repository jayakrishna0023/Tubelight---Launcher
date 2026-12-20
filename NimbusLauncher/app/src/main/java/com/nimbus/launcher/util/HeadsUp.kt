package com.nimbus.launcher.util

import android.content.Context
import android.provider.Settings

/** Restore system banners only if an older version recorded turning them off. */
object HeadsUp {
    private const val KEY = "heads_up_notifications_enabled"
    private const val OWNED = "hun_owned"

    fun restore(ctx: Context) {
        val sp = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)
        if (!sp.getBoolean(OWNED, false) || !SysActions.canWriteSecure(ctx)) return
        val cr = ctx.contentResolver
        runCatching {
            if (Settings.Global.getInt(cr, KEY, 1) == 1 || Settings.Global.putInt(cr, KEY, 1)) {
                sp.edit().remove(OWNED).apply()
            }
        }
    }
}
