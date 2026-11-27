package com.nimbus.launcher.model

import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.SystemClock
import com.nimbus.launcher.Launcher
import java.util.Calendar

/**
 * Food delivery and quick-grocery apps: the App Library's Food & Groceries group, the Food widget
 * (also the Smart Stack's lunch and dinner card) and the Food results in search.
 */
object FoodApps {
    val KNOWN = listOf(
        "in.swiggy.android", "com.application.zomato", "com.zeptoconsumerapp", "com.grofers.customerapp", "com.ownly.customer",
        "in.swiggy.android.toing", "com.bigbasket.mobileapp", "com.jpl.jiomart", "com.dunzo.user", "com.done.faasos",
        "com.dominos", "com.yum.pizzahut", "com.magicpin.local", "com.licious", "com.freshtohome", "com.swiggy.dineout",
        "com.mcdonalds.mobileapp", "com.burgerking.india", "in.eatsure.app", "com.kfc.india"
    )
    private val WORDS = Regex("\\b(food|foods|grocery|groceries|swiggy|zomato|zepto|blinkit|instamart|bigbasket|dunzo|pizza|domino'?s|kfc|mcdonald'?s|burger|eatsure|faasos|licious|ownly|magicpin|restaurants?|kitchen|biryani|meals?)\\b")
    private val SYSTEM = listOf("com.oplus.", "com.coloros.", "com.heytap.", "com.oppo.", "com.realme.", "com.android.", "com.google.android.gms")

    fun isFood(pkg: String, label: String): Boolean {
        if (pkg in KNOWN) return true
        if (SYSTEM.any { pkg.startsWith(it) }) return false
        return WORDS.containsMatchIn(label.lowercase())
    }

    private val QUERY = listOf("food", "order", "hungry", "eat", "grocer", "lunch", "dinner", "breakfast", "snack", "pizza", "biryani",
        "burger", "swiggy", "zomato", "zepto", "blinkit", "instamart", "restaurant", "meal", "milk", "vegetable", "fruit", "dine")
    fun matchesQuery(q: String): Boolean {
        val s = q.trim().lowercase()
        return s.length >= 2 && QUERY.any { it.startsWith(s) || s.startsWith(it) || s.contains(it) }
    }

    /** Food apps, the ones you open most first. */
    fun apps(L: Launcher): List<AppInfo> {
        val list = L.model.visibleApps.filter { !it.isWork && isFood(it.pkg, it.label) }
        return if (list.isEmpty()) list else L.model.stats.top(list, list.size).let { top -> top + list.filter { it !in top } }
    }

    fun meal(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) = when (hour) {
        in 5..10 -> "Breakfast"
        in 11..15 -> "Lunch"
        in 16..18 -> "Snack time"
        in 19..22 -> "Dinner"
        else -> "Late-night cravings"
    }

    /** When the Smart Stack shows food on its own. */
    fun isMealTime(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) = hour in 12..13 || hour in 19..21

    class Action(val label: String, val app: AppInfo, val shortcut: ShortcutInfo)

    @Volatile private var cache: List<Action> = emptyList()
    @Volatile private var cacheKey = ""
    @Volatile private var cachedAt = 0L

    /** The food apps' own shortcuts (Instamart, Dineout, Search...), two per app, cached for 10 minutes. */
    fun actions(L: Launcher): List<Action> {
        val list = apps(L).take(4)
        val key = list.joinToString(",") { it.key }
        val now = SystemClock.elapsedRealtime()
        if (key == cacheKey && now - cachedAt < 10 * 60_000L) return cache
        val out = ArrayList<Action>()
        for (a in list) {
            val sc = try { L.model.shortcutsFor(a) } catch (e: Exception) { emptyList() }
            sc.filter { !(it.shortLabel ?: "").toString().contains("remove", true) }.take(2).forEach { si ->
                out += Action((si.shortLabel ?: si.longLabel ?: a.label).toString(), a, si)
            }
        }
        cache = out; cacheKey = key; cachedAt = now
        return out
    }

    fun run(L: Launcher, a: Action) {
        try { L.getSystemService(LauncherApps::class.java).startShortcut(a.shortcut, null, null); return } catch (_: Exception) {}
        L.launchApp(a.app, null)
    }
}
