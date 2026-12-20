package com.nimbus.launcher.model

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** One step back for layout changes made in Settings, with the settings that a layout changed too. */
object HomeUndo {
    private const val FILE = "home_undo"
    private fun store(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** What these settings are now, before they change (missing ones are remembered as missing). */
    fun remember(sp: SharedPreferences, keys: Collection<String>): JSONObject {
        val all = sp.all
        return JSONObject().apply { for (k in keys) put(k, all[k] ?: JSONObject.NULL) }
    }

    fun record(ctx: Context, before: String, after: String, prefsBefore: JSONObject, prefsAfter: JSONObject) {
        store(ctx).edit().clear().putString("before", before).putString("after", after)
            .putString("prefs_before", prefsBefore.toString()).putString("prefs_after", prefsAfter.toString()).apply()
    }

    fun available(ctx: Context, current: HomeLayout): Boolean =
        store(ctx).getString("after", null)?.let { it == current.toJson().toString() } ?: false

    /** Android widgets in the remembered layout: their ids must stay valid while undo is possible. */
    fun widgetIds(ctx: Context): Set<Int> = try {
        store(ctx).getString("before", null)?.let { HomeLayout.fromJson(JSONObject(it)).widgetIds().toSet() } ?: emptySet()
    } catch (e: Exception) { emptySet() }

    fun undo(ctx: Context, model: LauncherModel, sp: SharedPreferences): Boolean {
        val s = store(ctx)
        val before = s.getString("before", null) ?: return false
        if (!available(ctx, model.layout)) return false
        val was = JSONObject(s.getString("prefs_before", "{}") ?: "{}")
        val set = JSONObject(s.getString("prefs_after", "{}") ?: "{}")
        val e = sp.edit()
        for (k in was.keys()) {
            // A setting changed again since then is the user's newer choice: leave it
            if ((sp.all[k]?.toString() ?: "null") != set.opt(k)?.toString().orEmpty().ifEmpty { "null" }) continue
            when (val v = was.get(k)) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                JSONObject.NULL -> e.remove(k)
            }
        }
        e.apply()
        model.replaceLayout(HomeLayout.fromJson(JSONObject(before)))
        s.edit().clear().apply()
        return true
    }
}
