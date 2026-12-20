package com.nimbus.launcher.ui.pages

import android.graphics.RectF
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppGroups
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.ui.overlay.ContextMenuOverlay
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.toast

/** "Move to group" in the long-press menu of App Pages. */
object AppGroupMenu {
    fun entry(L: Launcher, app: AppInfo) = MenuEntry("Move to group", Glyph.FOLDER) { choose(L, app) }

    private fun choose(L: Launcher, app: AppInfo) {
        val mine = AppGroups.parse(L.prefs.sp.getString(AppGroups.PREF, null))
        val now = mine[app.key] ?: app.libraryCategory
        val entries = ArrayList<MenuEntry>()
        entries += MenuEntry("New group…", Glyph.PLUS) {
            IosAlert.show(L, "New group", "${app.label} moves there.", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Move") { t -> t?.let { AppGroups.cleanName(it) }?.let { move(L, app, it) } }
            ), input = "", inputHint = "Name")
        }
        if (app.key in mine) entries += MenuEntry("Automatic (${app.libraryCategory})", Glyph.REFRESH) { move(L, app, null) }
        entries.last().groupEnd = true
        for (name in AppGroups.names(mine)) entries += MenuEntry(name, if (name == now) Glyph.CHECK else null) { if (name != now) move(L, app, name) }
        val s = 56f.dp
        val x = (L.profile.width - s) / 2f
        val y = L.insetTop + 24f.dp
        L.overlays.show(ContextMenuOverlay(L, RectF(x, y, x + s, y + s), L.model.icon(app.key), entries))
    }

    private fun move(L: Launcher, app: AppInfo, group: String?) {
        val sp = L.prefs.sp
        val v = Prefs.K.LAYOUT_VERSION
        // The version number tells the Home Screen to refresh App Pages
        sp.edit().putString(AppGroups.PREF, AppGroups.changed(sp.getString(AppGroups.PREF, null), app.key, group)).putInt(v, sp.getInt(v, 0) + 1).apply()
        L.toast("${app.label} is now in ${group ?: app.libraryCategory}")
    }
}
