package com.nimbus.launcher.ui

import android.app.AlertDialog
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.Ids
import com.nimbus.launcher.model.ShortcutItem
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.toast

/** The app supplies the shortcut. Never execute an intent taken from a saved layout. */
object HomeShortcuts {
    /** Names come from other apps: one line, no control characters, not endless. */
    fun label(si: ShortcutInfo) = cleanLabel((si.shortLabel?.takeIf { it.isNotBlank() } ?: si.longLabel ?: "").toString())

    fun cleanLabel(s: String): String = s.take(200).replace(CONTROL, " ").trim().take(80).ifEmpty { "Shortcut" }
    private val CONTROL = Regex("[\\p{Cc}\\p{Cf}]+")

    fun append(l: Launcher, app: AppInfo, entries: MutableList<MenuEntry>) {
        if (!l.model.isVisible(app.key) || app.key in l.prefs.lockedApps) return
        val choices = l.model.shortcutsFor(app)
        if (choices.isEmpty()) return
        val service = l.getSystemService(LauncherApps::class.java)
        for (si in choices) {
            val icon = runCatching { service.getShortcutIconDrawable(si, l.resources.displayMetrics.densityDpi) }.getOrNull()
            entries += MenuEntry(label(si), Glyph.STAR, icon = icon) { run(l, app, si) }
        }
        if (!l.prefs.lockLayout) {
            entries += MenuEntry("Pin a shortcut", Glyph.PLUS) {
                AlertDialog.Builder(l).setTitle("Pin from ${app.label}")
                    .setItems(choices.map(::label).toTypedArray()) { _, index -> pin(l, app, choices[index]) }
                    .setNegativeButton("Cancel", null).show()
            }
        }
        entries.last().groupEnd = true
    }

    fun isPinned(l: Launcher, app: AppInfo, si: ShortcutInfo) = l.model.layout.allItems()
        .any { it is ShortcutItem && it.pkg == app.pkg && it.userSerial == app.userSerial && it.shortcutId == si.id }

    /** [atEnd]: in the first free place of the page instead of at its top. */
    fun pin(l: Launcher, app: AppInfo, si: ShortcutInfo, atEnd: Boolean = false) {
        if (!l.model.loaded || l.prefs.lockLayout || app.key in l.prefs.lockedApps ||
            !l.model.isVisible(app.key) || si.`package` != app.pkg || si.userHandle != app.user) return
        val existing = l.model.layout.allItems().filterIsInstance<ShortcutItem>()
            .filter { it.pkg == app.pkg && it.userSerial == app.userSerial }.map { it.shortcutId }.toSet()
        if (si.id in existing) {
            l.toast("Already pinned to Home")
            return
        }
        try {
            // pinShortcuts replaces the package's entire set, including shortcuts pinned outside our menu.
            val service = l.getSystemService(LauncherApps::class.java)
            val query = LauncherApps.ShortcutQuery().setPackage(app.pkg)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            val current = service.getShortcuts(query, app.user) ?: error("Shortcut host unavailable")
            val ids = current.map { it.id }.toSet() + si.id
            service.pinShortcuts(app.pkg, ids.toList(), app.user)
            val item = ShortcutItem(Ids.next(), app.pkg, si.id, app.userSerial, label(si))
            if (l.model.pinnedShortcut(item)?.isEnabled != true) error("No longer available")
            if (atEnd) l.placeOnPage(item)
            else {
                l.model.layout.pages[l.currentHomeIndex()].add(0, item)
                l.model.normalize()
                l.model.saveLayout()
                l.rebindPages(true)
            }
            l.toast("Pinned to Home")
        } catch (_: Exception) {
            l.toast("Couldn’t pin this shortcut. Check your default Home app.")
        }
    }

    fun launch(l: Launcher, item: ShortcutItem) {
        val si = l.model.pinnedShortcut(item)
        val apps = l.model.visibleApps.filter { it.userSerial == item.userSerial && it.pkg == item.pkg }
        val app = apps.firstOrNull { it.component == si?.activity }
            ?: apps.singleOrNull()?.takeIf { si?.activity == null }
        if (app == null || si == null) l.toast("Shortcut unavailable") else run(l, app, si)
    }

    fun run(l: Launcher, app: AppInfo, si: ShortcutInfo) {
        if (!si.isEnabled || si.`package` != app.pkg || si.userHandle != app.user ||
            !l.model.isVisible(app.key) || si.activity?.let { it != app.component } == true) {
            l.toast("Shortcut unavailable")
            return
        }
        l.launchApp(app, null, si)
    }
}
