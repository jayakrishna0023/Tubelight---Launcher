package com.nimbus.launcher.service

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import com.nimbus.launcher.util.SysActions

/**
 * realme's recents screen lives inside realme's own launcher. After "Clear all" it often shows
 * realme's Home Screen instead of the default launcher. When that happens while Tubelight is the
 * default Home app, Tubelight brings itself straight back.
 *
 * Only realme's Home activity triggers this (its recents screen is a different activity), and only
 * window-change events from realme's launcher are received, so it costs nothing the rest of the time.
 */
object HomeGuard {
    const val PREF = "home_guard"
    private const val SYS_LAUNCHER = "com.android.launcher"
    private const val SYS_HOME = "com.android.launcher.Launcher"
    private const val SYS_RECENTS = "com.android.quickstep.RecentsActivity"
    private var last = 0L

    /** True while Tubelight's Home activity exists (set by the Launcher). */
    @Volatile var homeAlive = false
    @Volatile private var lastUnlock = 0L
    @Volatile private var lastRecents = 0L

    private fun sinceStart() = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()

    /** Called on unlock: realme sometimes shows its recents screen instead of Home right after unlocking. */
    fun onUnlock(ctx: Context) {
        val now = android.os.SystemClock.elapsedRealtime()
        lastUnlock = now
        if (!homeAlive && now - lastRecents < 3000) bringBack(ctx)
    }

    fun enabled(ctx: Context) = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE).getBoolean(PREF, true)

    private fun isDefaultHome(ctx: Context): Boolean = try {
        ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    } catch (e: Exception) { false }

    fun onWindow(ctx: Context, pkg: String?, cls: String?) {
        if (pkg != SYS_LAUNCHER) return
        when (cls) {
            SYS_HOME -> bringBack(ctx)
            // After realme closes Tubelight (Clear all, an update, low memory) it can leave you on its
            // recents screen with nothing behind it. If Tubelight's Home isn't running at all and Tubelight
            // has just restarted, go Home instead.
            // Only right after Tubelight restarted or right at unlock, so opening recents yourself always works.
            SYS_RECENTS -> {
                val now = android.os.SystemClock.elapsedRealtime()
                lastRecents = now
                if (!homeAlive && (sinceStart() < 15_000L || now - lastUnlock < 4000L)) bringBack(ctx)
            }
        }
    }

    private fun bringBack(ctx: Context) {
        if (!enabled(ctx) || !isDefaultHome(ctx)) return
        val now = SystemClock.uptimeMillis()
        if (now - last < 1200) return
        last = now
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClassName(ctx.packageName, "com.nimbus.launcher.Launcher")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { ctx.startActivity(i) } catch (_: Exception) {}
    }

    /**
     * After Tubelight restarts (Clear all closed it), realme's Home may already be on screen. With Usage
     * access, Tubelight checks the last app shown and comes back if it was realme's Home.
     */
    fun checkAfterRestart(ctx: Context) {
        if (!enabled(ctx) || !SysActions.usageAccessGranted(ctx)) return
        try {
            if (!ctx.getSystemService(PowerManager::class.java).isInteractive) return
            if (ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            val end = System.currentTimeMillis()
            val events = usm.queryEvents(end - 60_000L, end)
            val e = UsageEvents.Event()
            var pkg: String? = null
            var cls: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) { pkg = e.packageName; cls = e.className }
            }
            if (pkg == SYS_LAUNCHER && (cls == SYS_HOME || (cls == SYS_RECENTS && !homeAlive))) bringBack(ctx)
        } catch (_: Exception) {}
    }
}
