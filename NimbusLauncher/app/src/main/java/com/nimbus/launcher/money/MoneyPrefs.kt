package com.nimbus.launcher.money

import android.content.Context

/** No amounts, payees or payment details are stored in preferences. */
class MoneyPrefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("money", Context.MODE_PRIVATE)

    private fun set(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    /** An older log couldn't be opened and the user hasn't been told yet. */
    var movedAside get() = sp.getBoolean("moved_aside", false); set(v) = set("moved_aside", v)
}
