package com.nimbus.launcher.util

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * Today's screen time per app, counted the way Digital Wellbeing does: from each time an app comes
 * to the front until it leaves, since midnight. (Android's daily totals can include time from before
 * midnight, which made the Screen Time widget disagree with Digital Wellbeing.) Cached for 60 s.
 */
object UsageToday {
    @Volatile private var cache: Map<String, Long> = emptyMap()
    @Volatile private var at = 0L
    @Volatile private var homes: Set<String>? = null

    private fun homePackages(ctx: Context): Set<String> = homes ?: try {
        ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
    } catch (e: Exception) { emptySet() }.also { homes = it }

    fun midnight(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Milliseconds in the foreground today, per package (launchers and the system UI left out, like Digital Wellbeing). */
    fun today(ctx: Context): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (now - at < 60_000L) return cache
        val start = midnight()
        val out = HashMap<String, Long>()
        try {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            val ev = usm.queryEvents(start, now)
            val e = UsageEvents.Event()
            val open = HashMap<String, Long>() // "pkg/class" -> resumed at
            val seen = HashSet<String>()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                val key = e.packageName + "/" + e.className
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> { open[key] = e.timeStamp; seen += key }
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                        // Paused without a resume today: it was already open at midnight
                        val from = open.remove(key) ?: if (key !in seen) start else null
                        seen += key
                        if (from != null) out[e.packageName] = (out[e.packageName] ?: 0L) + (e.timeStamp - from)
                    }
                }
            }
            for ((key, from) in open) { val pkg = key.substringBefore('/'); out[pkg] = (out[pkg] ?: 0L) + (now - from) }
        } catch (_: Exception) {}
        val skip = homePackages(ctx) + setOf("com.android.systemui", ctx.packageName)
        cache = out.filterKeys { it !in skip }
        at = now
        return cache
    }
}
