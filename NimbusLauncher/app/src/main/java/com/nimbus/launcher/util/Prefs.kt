package com.nimbus.launcher.util

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Typed access to every launcher setting. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)

    // Home screen
    var gridCols by int(K.GRID_COLS, 4)
    var gridRows by int(K.GRID_ROWS, 6)
    var showLabels by bool(K.SHOW_LABELS, true)
    var newAppsToHome by bool(K.NEW_APPS_HOME, true)
    var lockLayout by bool(K.LOCK_LAYOUT, false)
    var pageEffect by str(K.PAGE_EFFECT, "slide")
    var dynamicIcons by bool(K.DYNAMIC_ICONS, true)
    var perspective by bool(K.PERSPECTIVE, false)
    /** App name size under icons: small / default / large (Show labels off = hidden). */
    var labelSize by str(K.LABEL_SIZE, "default")
    /** One-handed Reachability: swipe down on the lower part of the Home Screen pulls icons down. */
    var reach by bool(K.REACH, true)
    /** iOS blue dot next to the name of newly installed apps until first opened. */
    var newDot by bool(K.NEW_DOT, true)
    /** App open animation: zoom (from icon) / reveal / system. */
    var openAnim by str(K.OPEN_ANIM, "zoom")
    /** When Tubelight first ran (apps installed before this never get the "new" dot). */
    var firstRun: Long
        get() = sp.getLong(K.FIRST_RUN, 0L)
        set(v) { sp.edit().putLong(K.FIRST_RUN, v).apply() }

    // Weather (Open-Meteo, no account or key needed)
    var weatherCity by str(K.WEATHER_CITY, "")
    var weatherLat by str(K.WEATHER_LAT, "")
    var weatherLon by str(K.WEATHER_LON, "")
    var weatherCache by str(K.WEATHER_CACHE, "")

    // Dock
    var dockEnabled by bool(K.DOCK_ENABLED, true)
    var dockCount by int(K.DOCK_COUNT, 4)

    // Icons
    var iconScale by int(K.ICON_SCALE, 100)
    var iconShape by str(K.ICON_SHAPE, "squircle")
    var iconStyle by str(K.ICON_STYLE, "default")
    var iconTint by int(K.ICON_TINT, 0xFF9AD0FF.toInt())
    var iconPack by str(K.ICON_PACK, "")
    var badgeStyle by str(K.BADGE_STYLE, "count")

    // Dynamic Island (Full edition: drawn by the Tubelight Gestures accessibility overlay)
    var islandEnabled by bool(K.ISLAND, true)
    var islandIdle by bool(K.ISLAND_IDLE, true)
    var islandMusic by bool(K.ISLAND_MUSIC, true)
    var islandNotifs by bool(K.ISLAND_NOTIFS, true)
    var islandCharging by bool(K.ISLAND_CHARGING, true)
    /** Fine position of the island around the camera, in dp (calibration). */
    var islandDx by int(K.ISLAND_DX, 0)
    var islandDy by int(K.ISLAND_DY, 0)
    /** Camera ring size in percent. */
    var islandSize by int(K.ISLAND_SIZE, 100)
    /** Live Activities in the island: calls, timers, navigation, downloads, headphones, low battery. */
    var islandLive by bool(K.ISLAND_LIVE, true)
    /** Hide realme's pop-up banner while the island shows new notifications (needs WRITE_SECURE_SETTINGS). */
    var islandOnlyPopups by bool("island_only_popups", true)

    /** Your own names for apps (key -> name). */
    fun appRename(key: String): String? = try {
        org.json.JSONObject(sp.getString("app_renames", "{}") ?: "{}").optString(key, "").ifEmpty { null }
    } catch (e: Exception) { null }

    fun setAppRename(key: String, name: String?) {
        val o = try { org.json.JSONObject(sp.getString("app_renames", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() }
        if (name.isNullOrBlank()) o.remove(key) else o.put(key, name)
        sp.edit().putString("app_renames", o.toString()).apply()
    }

    // Wallpaper & look
    var wallpaperMode by str(K.WALLPAPER_MODE, "builtin")
    var wallpaperIndex by int(K.WALLPAPER_INDEX, 0)
    var wallpaperDimDark by bool(K.WALLPAPER_DIM, true)
    var glassBlur by int(K.GLASS_BLUR, 60)
    var widgetStyle by str(K.WIDGET_STYLE, "glass")
    var theme by str(K.THEME, "auto")
    var reduceTransparency by bool(K.REDUCE_TRANSPARENCY, false)
    var accent by int(K.ACCENT, 0xFF007AFF.toInt())

    // Gestures
    // Pulling down on the Home Screen opens realme's own shade (notifications; Quick Settings from the right)
    var gSwipeDown by str(K.G_SWIPE_DOWN, "notifications")
    var gSwipeDownRight by str(K.G_SWIPE_DOWN_RIGHT, "quicksettings")
    /** Swipe left on the last Home Screen page / right on the first one: "page" (App Library / Today), an action, or "app:<key>". */
    var gSwipeLeft by str(K.G_SWIPE_LEFT, "pkg:com.whatsapp")
    var gSwipeRight by str(K.G_SWIPE_RIGHT, "pkg:com.android.chrome")
    /** Apps in the Shortcuts widget (comma separated app keys; empty = automatic). */
    var shortcutApps by str(K.SHORTCUT_APPS, "")
    /** Default music app ("" = automatic: Echo Music when installed). */
    var musicApp by str(com.nimbus.launcher.media.MusicApp.PREF, "")
    /** App used by Scan & Pay ("" = first installed UPI app). */
    var payApp by str(com.nimbus.launcher.model.PayApps.PREF, "")
    /** Come back automatically when realme shows its own Home Screen after Clear all. */
    var homeGuard by bool(com.nimbus.launcher.service.HomeGuard.PREF, true)
    /** Old-TV screen-off animation when Tubelight locks the phone. */
    var screenOffAnim by bool("screen_off_anim", true)
    /** Charging ring on the Home Screen when you plug in. */
    var chargeAnim by bool("charge_anim", true)
    var gSwipeDownLeft by str(K.G_SWIPE_DOWN_LEFT, "notifications")
    var gSwipeUp by str(K.G_SWIPE_UP, "library")
    var gDoubleTap by str(K.G_DOUBLE_TAP, if (com.nimbus.launcher.BuildConfig.GESTURES) "lock" else "none")
    /** v3.0 gestures (from Zpic): pinch in / out and two-finger swipes. */
    var gPinchIn by str(K.G_PINCH_IN, "edit")
    var gPinchOut by str(K.G_PINCH_OUT, "widgets")
    var gTwoUp by str(K.G_TWO_UP, "control")
    var gTwoDown by str(K.G_TWO_DOWN, "notifcenter")
    var gTwoLeft by str(K.G_TWO_LEFT, "paylog")
    var gTwoRight by str(K.G_TWO_RIGHT, "money")

    // Focus (v3.0)
    /** Focus Mode: apps with a Mindful Pause or daily limit need an extra confirmation. */
    var focusMode by bool("focus_mode", false)
    /** Follow the wallpaper's Material You colour instead of a fixed accent. */
    var materialYou by bool("material_you", false)

    /** Daily open limits (app key -> opens per day). */
    fun openLimit(key: String): Int = try { JSONObject(sp.getString("open_limits", "{}") ?: "{}").optInt(key, 0) } catch (e: Exception) { 0 }
    fun setOpenLimit(key: String, n: Int) {
        val o = try { JSONObject(sp.getString("open_limits", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
        if (n <= 0) o.remove(key) else o.put(key, n)
        sp.edit().putString("open_limits", o.toString()).apply()
    }
    fun limitedApps(): Set<String> = try { JSONObject(sp.getString("open_limits", "{}") ?: "{}").keys().asSequence().toSet() } catch (e: Exception) { emptySet() }

    /** Opens through Tubelight today (resets at midnight). */
    fun opensToday(key: String): Int {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        if (sp.getString("opens_day", "") != day) return 0
        return try { JSONObject(sp.getString("opens_today", "{}") ?: "{}").optInt(key, 0) } catch (e: Exception) { 0 }
    }
    fun countOpen(key: String) {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        val o = if (sp.getString("opens_day", "") == day) try { JSONObject(sp.getString("opens_today", "{}") ?: "{}") } catch (e: Exception) { JSONObject() } else JSONObject()
        o.put(key, o.optInt(key, 0) + 1)
        sp.edit().putString("opens_day", day).putString("opens_today", o.toString()).apply()
    }

    // Pages
    var todayEnabled by bool(K.TODAY_ENABLED, true)
    var todayCards by str(K.TODAY_CARDS, "time,weather,battery,clock,suggestions,system,calendar,notes")
    var libraryEnabled by bool(K.LIBRARY_ENABLED, true)
    /** App Library list order: name / recent (install time) / usage. */
    var librarySort by str(K.LIBRARY_SORT, "name")
    var libraryKeyboard by bool(K.LIBRARY_KEYBOARD, true)

    // Search
    var searchEngine by str(K.SEARCH_ENGINE, "google")
    var searchCalc by bool(K.SEARCH_CALC, true)
    var searchSettings by bool(K.SEARCH_SETTINGS, true)

    // Performance
    var animSpeed by str(K.ANIM_SPEED, "fast")
    var highRefresh by bool(K.HIGH_REFRESH, true)
    var reduceMotion by bool(K.REDUCE_MOTION, false)

    var notesText by str(K.NOTES, "")
    var onboarded by bool(K.ONBOARDED, false)

    /** Apps that open after a short Mindful Pause. */
    var mindfulApps: Set<String>
        get() = sp.getStringSet("mindful_apps", emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet("mindful_apps", HashSet(v)).apply() }

    var lockedApps: Set<String>
        get() = sp.getStringSet(K.LOCKED_APPS, emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet(K.LOCKED_APPS, HashSet(v)).apply() }

    var hiddenApps: Set<String>
        get() = sp.getStringSet(K.HIDDEN_APPS, emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet(K.HIDDEN_APPS, HashSet(v)).apply() }

    val animMultiplier: Float
        get() = when (animSpeed) { "instant" -> 0.45f; "fast" -> 0.75f; "relaxed" -> 1.25f; else -> 1f }

    fun exportJson(): JSONObject {
        val o = JSONObject()
        for ((k, v) in sp.all) {
            when (v) {
                is Set<*> -> o.put(k, org.json.JSONArray(v.toList()))
                else -> o.put(k, v)
            }
        }
        return o
    }

    fun importJson(o: JSONObject) {
        val e = sp.edit().clear()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (val v = o.get(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) e.putInt(k, v.toInt()) else e.putLong(k, v)
                is Double -> e.putFloat(k, v.toFloat())
                is String -> e.putString(k, v)
                is org.json.JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
            }
        }
        e.apply()
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) { sp.edit().putInt(key, value).apply() }
    }

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) { sp.edit().putBoolean(key, value).apply() }
    }

    private fun str(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) { sp.edit().putString(key, value).apply() }
    }

    object K {
        const val GRID_COLS = "grid_cols"
        const val GRID_ROWS = "grid_rows"
        const val SHOW_LABELS = "show_labels"
        const val NEW_APPS_HOME = "new_apps_home"
        const val LOCK_LAYOUT = "lock_layout"
        const val PAGE_EFFECT = "page_effect"
        const val DYNAMIC_ICONS = "dynamic_icons"
        const val PERSPECTIVE = "perspective"
        const val LOCKED_APPS = "locked_apps"
        const val WEATHER_CITY = "weather_city"
        const val WEATHER_LAT = "weather_lat"
        const val WEATHER_LON = "weather_lon"
        const val WEATHER_CACHE = "weather_cache"
        const val DOCK_ENABLED = "dock_enabled"
        const val DOCK_COUNT = "dock_count"
        const val ICON_SCALE = "icon_scale"
        const val ICON_SHAPE = "icon_shape"
        const val ICON_STYLE = "icon_style"
        const val ICON_TINT = "icon_tint"
        const val ICON_PACK = "icon_pack"
        const val BADGE_STYLE = "badge_style"
        const val WALLPAPER_MODE = "wallpaper_mode"
        const val WALLPAPER_INDEX = "wallpaper_index"
        const val WALLPAPER_DIM = "wallpaper_dim_dark"
        const val WALLPAPER_VERSION = "wallpaper_version"
        const val GLASS_BLUR = "glass_blur"
        const val WIDGET_STYLE = "widget_style"
        const val THEME = "theme"
        const val REDUCE_TRANSPARENCY = "reduce_transparency"
        const val ACCENT = "accent"
        const val G_SWIPE_DOWN = "g_swipe_down"
        const val G_SWIPE_DOWN_RIGHT = "g_swipe_down_right"
        const val G_SWIPE_UP = "g_swipe_up"
        const val G_DOUBLE_TAP = "g_double_tap"
        const val G_PINCH_IN = "g_pinch_in"
        const val G_PINCH_OUT = "g_pinch_out"
        const val G_TWO_UP = "g_two_up"
        const val G_TWO_DOWN = "g_two_down"
        const val G_TWO_LEFT = "g_two_left"
        const val G_TWO_RIGHT = "g_two_right"
        const val TODAY_ENABLED = "today_enabled"
        const val TODAY_CARDS = "today_cards"
        const val LIBRARY_ENABLED = "library_enabled"
        const val SEARCH_ENGINE = "search_engine"
        const val SEARCH_CALC = "search_calc"
        const val SEARCH_SETTINGS = "search_settings"
        const val ANIM_SPEED = "anim_speed"
        const val HIGH_REFRESH = "high_refresh"
        const val REDUCE_MOTION = "reduce_motion"
        const val NOTES = "notes_text"
        const val ONBOARDED = "onboarded"
        const val HIDDEN_APPS = "hidden_apps"
        const val LAYOUT_VERSION = "layout_version"
        const val LABEL_SIZE = "label_size"
        const val ISLAND = "island"
        const val ISLAND_IDLE = "island_idle"
        const val ISLAND_MUSIC = "island_music"
        const val ISLAND_NOTIFS = "island_notifs"
        const val ISLAND_CHARGING = "island_charging"
        const val ISLAND_DX = "island_dx2"
        const val ISLAND_DY = "island_dy2"
        const val ISLAND_SIZE = "island_size2"
        const val ISLAND_LIVE = "island_live"
        const val G_SWIPE_DOWN_LEFT = "g_swipe_down_left"
        const val G_SWIPE_LEFT = "g_swipe_left"
        const val G_SWIPE_RIGHT = "g_swipe_right"
        const val SHORTCUT_APPS = "shortcut_apps"
        const val REACH = "reach"
        const val NEW_DOT = "new_dot"
        const val OPEN_ANIM = "open_anim"
        const val FIRST_RUN = "first_run"
        const val LIBRARY_SORT = "library_sort"
        const val LIBRARY_KEYBOARD = "library_keyboard"
    }
}
