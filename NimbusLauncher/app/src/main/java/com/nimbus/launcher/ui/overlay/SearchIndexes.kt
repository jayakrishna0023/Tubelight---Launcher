package com.nimbus.launcher.ui.overlay

import android.content.pm.ShortcutInfo
import android.os.SystemClock
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette

/** Every app's own shortcuts ("New chat", "New incognito tab", "Scan QR"...) for Search; built in the background, cached 10 min. */
object ShortcutIndex {
    @Volatile private var items: List<Pair<ShortcutInfo, AppInfo>> = emptyList()
    @Volatile private var builtAt = 0L
    @Volatile private var building = false

    fun warm(L: Launcher) {
        if (building || SystemClock.elapsedRealtime() - builtAt < 10 * 60_000L && builtAt != 0L) return
        building = true
        Exec.bg.execute {
            val out = ArrayList<Pair<ShortcutInfo, AppInfo>>()
            for (a in L.model.visibleApps) {
                if (a.isWork) continue
                try { for (si in L.model.shortcutsFor(a)) out += si to a } catch (_: Exception) {}
            }
            items = out; builtAt = SystemClock.elapsedRealtime(); building = false
        }
    }

    fun search(L: Launcher, q: String): List<Pair<ShortcutInfo, AppInfo>> {
        warm(L)
        val s = q.trim().lowercase()
        return items.filter { (si, a) ->
            if (!L.model.isVisible(a.key) || a.key in L.prefs.lockedApps) return@filter false
            val l = ((si.shortLabel ?: "").toString() + " " + (si.longLabel ?: "")).lowercase()
            l.contains(s) || (a.searchLabel.startsWith(s.substringBefore(' ')) && s.contains(' ') && l.contains(s.substringAfter(' ')))
        }
    }
}

/** Tubelight's own Settings pages, so "island", "pie", "bedtime" or "payment" jump straight there. */
object SettingsIndex {
    class Page(val id: String, val title: String, val sub: String, val glyph: Glyph, val color: Int, val keys: List<String>)
    private val pages by lazy { listOf(
        Page("island", "Dynamic Island", "Home notch, music and received amounts", Glyph.SPARKLE, Palette.graphite, listOf("island", "dynamic", "camera", "pill", "popup", "pop-up", "receipts")),
        Page("extras", "Layouts & Shortcuts", "Home presets, shake for Pay & Log, quick actions", Glyph.STAR, Palette.orange, listOf("edit", "arrange", "undo", "pinned", "shake", "shortcut", "payments")),
        Page("money", "Money", "Shake sensitivity, Pay & Log and payment history", Glyph.QR, Palette.green, listOf("shake", "sensitivity", "monthly", "totals", "expense", "amount", "spent", "upi", "transactions", "budget", "spending")),
        Page("fit", "Fit This Phone", "Screen spacing and alignment", Glyph.PHONE, Palette.blue, listOf("size", "padding", "inset", "margin", "cutout")),
        Page("look", "Look & Feel", "Clocks, fonts and widget styles", Glyph.SPARKLE, Palette.pink, listOf("typeface", "theme", "style")),
        Page("shortcuts", "Shortcut Apps", "Select apps for your pinned list", Glyph.STAR, Palette.orange, listOf("favourite", "favorite", "pin")),
        Page("appearance", "Appearance", "Theme, colours and transparency", Glyph.PALETTE, Palette.purple, listOf("dark", "light", "accent", "color", "glass", "blur")),
        Page("today", "Today View", "Widgets to the left of Home", Glyph.WIDGET, Palette.blue, listOf("cards", "weather", "battery")),
        Page("search", "Search", "Search engine, calculator and results", Glyph.SEARCH, Palette.gray, listOf("spotlight", "web", "google")),
        Page("badges", "Notification Badges", "Notification access, numbers and dots", Glyph.BELL, Palette.red, listOf("badge", "red", "alert")),
        Page("backup", "Backup & Restore", "Save and restore Home settings", Glyph.DOWNLOAD, Palette.blue, listOf("export", "import", "transfer")),
        Page("setup", "Setup & Home Style", "Default launcher and optional permissions", Glyph.HOME, Palette.blue, listOf("start", "accessibility", "default", "pixel")),
        Page("effects", "Page Transition", "Swipe animation effects", Glyph.MIRROR, Palette.indigo, listOf("scroll", "slide")),
        Page("about", "About", "Tubelight version", Glyph.INFO, Palette.gray, listOf("release", "update")),
        Page("gestures", "Gestures", "Swipes, double tap, Pie Menu", Glyph.GESTURE, Palette.orange, listOf("gesture", "swipe", "double", "pie", "tap")),
        Page("modes", "Modes & Automation", "Sleep, Work, Driving, bedtime", Glyph.MOON, Palette.indigo, listOf("mode", "sleep", "bedtime", "work", "driving", "focus", "automation")),
        Page("mindful", "Mindful Pause", "Calm pause before distracting apps", Glyph.HOURGLASS, Palette.indigo, listOf("mindful", "pause", "wellbeing", "distract")),
        Page("keepalive", "Keep Tubelight Running", "Clear all, battery, animations", Glyph.SHIELD, Palette.green, listOf("keep", "clear", "battery", "running", "animation", "charging")),
        Page("musicapp", "Music App", "Default music app", Glyph.MUSIC, Palette.pink, listOf("music", "echo", "song")),
        Page("payapp", "Payment App", "Scan & Pay app", Glyph.QR, Palette.green, listOf("payment", "upi", "scan", "pay")),
        Page("home", "Home Screen", "Grid, layout, Nothing style", Glyph.GRID, Palette.blue, listOf("home", "grid", "layout", "nothing", "glance", "widget")),
        Page("library", "App Pages", "List, grid, smart groups and sorting", Glyph.APPS, Palette.indigo, listOf("library", "drawer", "groups", "category", "alphabet", "columns", "keyboard", "a-z")),
        Page("hidden", "Hidden Apps", "Apps you've hidden", Glyph.EYE_OFF, Palette.graphite, listOf("hidden", "hide")),
        Page("applock", "App Lock", "Fingerprint for apps", Glyph.FINGERPRINT, Palette.green, listOf("lock", "fingerprint", "app lock")),
        Page("icons", "App Icons", "Shapes and icon packs", Glyph.SHAPE, Palette.pink, listOf("icon", "shape", "icon pack")),
        Page("wallpaper", "Wallpaper", "Backgrounds", Glyph.WALLPAPER, Palette.cyan, listOf("wallpaper", "background")),
        Page("dock", "Dock", "Dock icons", Glyph.DOCK, Palette.indigo, listOf("dock")),
        Page("performance", "Performance", "Animation speed, refresh rate", Glyph.SPEED, Palette.green, listOf("performance", "speed", "fast", "lag", "refresh"))
    ) }

    fun search(q: String, minLength: Int = 3): List<Page> {
        val s = q.trim().lowercase()
        if (s.isBlank() || s.length < minLength) return emptyList()
        val terms = s.split(Regex("\\s+")).distinct()
        return pages.filter { p ->
            val fields = (p.title + " " + p.sub + " " + p.keys.joinToString(" ")).lowercase()
            terms.all { fields.contains(it) }
        }.sortedBy { p ->
            when {
                p.title.startsWith(s, ignoreCase = true) -> 0
                p.title.contains(s, ignoreCase = true) -> 1
                s in p.keys -> 2
                else -> 3
            }
        }
    }
}
