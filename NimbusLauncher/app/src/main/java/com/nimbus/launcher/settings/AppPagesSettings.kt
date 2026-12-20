package com.nimbus.launcher.settings

import android.view.View
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp

enum class AppPage(val id: String, val title: String, val hint: String) {
    GROUPS("groups", "Groups", "Cards for payments, social, food and more"),
    NAMES("text", "Names", "Only names, large and calm, with an A–Z rail"),
    // Saved as "names" since v3.1's first builds
    LIST("names", "List", "Icons and full names with an A–Z rail"),
    ICONS("grid", "Grid", "Icons and names sized to fit this screen");

    companion object {
        const val KEY = "app_page"
        const val COLUMNS = "app_page_columns"
        const val SUGGEST = "app_page_suggestions"
        const val RECENT = "app_page_recent"
        /** Where the search bar sits: top or bottom. */
        const val SEARCH_PLACE = "app_page_search"
        const val OPEN_ONLY = "app_page_open_only"
        fun current(prefs: Prefs): AppPage {
            val saved = prefs.sp.getString(KEY, null)
            return entries.firstOrNull { it.id == saved } ?: GROUPS
        }
    }
}

object AppPagesSettings {
    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val prefs = a.prefs
        val sp = prefs.sp
        val g = ui.group(col)
        ui.switchRow(g, Glyph.APPS, Palette.indigo, "App Pages", prefs.libraryEnabled,
            "Browse installed apps and their shortcuts.") { prefs.libraryEnabled = it; a.refresh() }
        if (prefs.libraryEnabled && prefs.gSwipeUp != "library" && prefs.gSwipeLeft != "page") {
            ui.row(g, Glyph.GESTURE, Palette.blue, "Choose a gesture", subtitle = "Set Swipe Up to App Library or restore Swipe Left to Change Page.") {
                a.push("gestures")
            }
        }
        val mode = AppPage.current(prefs)
        val formats = ui.group(col, "View")
        for (page in AppPage.entries) ui.checkRow(formats, page.title, page == mode, page.hint) {
            sp.edit().putString(AppPage.KEY, page.id).apply()
            a.bump()
            a.refresh()
        }
        ui.footer(col, "Switch views directly in App Pages. Tubelight remembers your last choice.")
        when (mode) {
            AppPage.ICONS -> {
                val density = ui.group(col, "Columns")
                val values = listOf(0, 3, 4, 5, 6)
                val seg = IosSegmented(a, listOf("Auto", "3", "4", "5", "6"))
                seg.selected = values.indexOf(sp.getInt(AppPage.COLUMNS, 0)).coerceAtLeast(0)
                seg.onChange = { sp.edit().putInt(AppPage.COLUMNS, values[it]).apply(); a.bump() }
                ui.custom(density, seg)
                ui.footer(col, "Fewer columns appear when space is tight.")
            }
            AppPage.GROUPS -> {
                val smart = ui.group(col, "Smart groups")
                ui.switchRow(smart, Glyph.STAR, Palette.orange, "Suggestions", sp.getBoolean(AppPage.SUGGEST, true)) {
                    sp.edit().putBoolean(AppPage.SUGGEST, it).apply(); a.bump()
                }
                ui.switchRow(smart, Glyph.DOWNLOAD, Palette.indigo, "Recently installed", sp.getBoolean(AppPage.RECENT, true)) {
                    sp.edit().putBoolean(AppPage.RECENT, it).apply(); a.bump()
                }
            }
            AppPage.NAMES, AppPage.LIST -> Unit
        }
        ui.footer(col, "To put an app in another group, hold it in App Pages and choose Move to group.")
        val search = ui.group(col, "Search")
        val place = IosSegmented(a, listOf("Top", "Bottom"))
        place.selected = if (sp.getString(AppPage.SEARCH_PLACE, "top") == "bottom") 1 else 0
        place.onChange = { sp.edit().putString(AppPage.SEARCH_PLACE, if (it == 1) "bottom" else "top").apply(); a.bump() }
        ui.custom(search, android.widget.LinearLayout(a).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(android.widget.TextView(a).apply { text = "Search bar"; textSize = 15f; setTextColor(Palette.text); setPadding(0, 0, 0, 8.dp) })
            addView(place, android.widget.LinearLayout.LayoutParams(MATCH, WRAP))
        })
        ui.switchRow(search, Glyph.TEXT, Palette.gray, "Show keyboard", prefs.libraryKeyboard,
            "Start typing as soon as you tap Search apps.") { prefs.libraryKeyboard = it }
        ui.switchRow(search, Glyph.BOLT, Palette.green, "Open the only match", sp.getBoolean(AppPage.OPEN_ONLY, false),
            "When just one app is left, it opens by itself.") { sp.edit().putBoolean(AppPage.OPEN_ONLY, it).apply() }
        ui.footer(col, "Search finds apps by the start of any word and forgives small typos. Bottom keeps the bar within thumb reach.")
        val order = ui.group(col, "List and grid order")
        for ((key, title) in listOf("name" to "Name (A–Z)", "recent" to "Recently installed", "usage" to "Most used")) {
            ui.checkRow(order, title, prefs.librarySort == key) { prefs.librarySort = key; a.bump(); a.refresh() }
        }
        ui.footer(col, "Names is always A to Z.")
        return sv
    }
}
