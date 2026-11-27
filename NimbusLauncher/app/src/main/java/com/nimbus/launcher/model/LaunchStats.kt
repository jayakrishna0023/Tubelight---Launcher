package com.nimbus.launcher.model

import android.content.Context

/** Local, on-device launch history used for Suggestions (nothing leaves the phone). */
class LaunchStats(ctx: Context) {
    private val sp = ctx.getSharedPreferences("nimbus_launch_stats", Context.MODE_PRIVATE)
    private val appCtx = ctx.applicationContext
    @Volatile private var usageCache: Map<String, Long> = emptyMap()
    @Volatile private var usageAt = 0L
    private val cache = HashMap<String, Pair<Int, Long>>()
    private var loaded = false

    @Synchronized
    private fun ensure() {
        if (loaded) return
        for ((k, v) in sp.all) {
            val s = v as? String ?: continue
            val parts = s.split('|')
            if (parts.size == 2) cache[k] = (parts[0].toIntOrNull() ?: 0) to (parts[1].toLongOrNull() ?: 0L)
        }
        loaded = true
    }

    @Synchronized
    fun record(key: String) {
        ensure()
        val (n, _) = cache[key] ?: (0 to 0L)
        val now = System.currentTimeMillis()
        cache[key] = (n + 1) to now
        sp.edit().putString(key, "${n + 1}|$now").apply()
    }

    @Synchronized
    fun score(key: String): Double {
        ensure()
        val (n, last) = cache[key] ?: return 0.0
        val days = (System.currentTimeMillis() - last) / 86_400_000.0
        return n / (1.0 + days / 5.0) + if (days < 0.05) 3.0 else 0.0
    }

    @Synchronized
    fun lastLaunch(key: String): Long { ensure(); return cache[key]?.second ?: 0L }

    fun top(apps: List<AppInfo>, n: Int): List<AppInfo> {
        val own = appCtx.packageName
        val pool = apps.filter { it.pkg != own }
        val scored = pool.map { it to score(it.key) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
        if (scored.size >= n) return scored.take(n)
        // Short history (e.g. right after installing Tubelight): fill with the apps the phone actually uses.
        // System screen time when Usage access is allowed, otherwise recently *updated* apps (actively used apps
        // update often), so Suggestions doesn't just repeat "Recently Added".
        val usage = systemUsage()
        val taken = scored.toHashSet()
        val rest = pool.filter { it !in taken }
            .sortedWith(compareByDescending<AppInfo> { usage[it.pkg] ?: 0L }.thenByDescending { it.lastUpdate })
        return (scored + rest).take(n)
    }

    /** Foreground time per package over the last 7 days. Empty without Usage access. Cached for 10 minutes. */
    private fun systemUsage(): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (now - usageAt < 600_000L) return usageCache
        usageAt = now
        usageCache = try {
            val usm = appCtx.getSystemService(android.app.usage.UsageStatsManager::class.java)
            usm.queryAndAggregateUsageStats(now - 7 * 86_400_000L, now)
                .mapValues { it.value.totalTimeInForeground }.filterValues { it > 0L }
        } catch (e: Exception) { emptyMap() }
        return usageCache
    }

    @Synchronized
    fun clear() { cache.clear(); sp.edit().clear().apply() }
}
