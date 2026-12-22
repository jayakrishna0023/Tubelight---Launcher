package com.nimbus.launcher.media

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import com.nimbus.launcher.Launcher

/**
 * The default music app: what the Music widget (and the Smart Stack's music card) opens when nothing
 * is playing, and whose paused session is preferred when several apps have one.
 * Automatic = Echo Music when it is installed, otherwise the phone's own music app.
 */
object MusicApp {
    const val ECHO = "echo.music.iad1tya"
    const val PREF = "music_app"
    private val KNOWN = listOf(
        ECHO, "com.spotify.music", "com.google.android.apps.youtube.music", "com.jio.media.jiobeats",
        "com.gaana", "com.bsbportal.music", "com.heytap.music", "com.coloros.music", "com.amazon.mp3",
        "com.apple.android.music", "com.soundcloud.android"
    )

    @Volatile private var cachedPkg: String? = null
    @Volatile private var cachedLabel: String = "Music"
    @Volatile private var cachedAt = 0L

    fun invalidate() { cachedAt = 0L }

    private fun installed(pm: PackageManager, p: String) = try { pm.getLaunchIntentForPackage(p) != null } catch (e: Exception) { false }

    private fun resolve(ctx: Context) {
        val now = SystemClock.elapsedRealtime()
        if (cachedAt != 0L && now - cachedAt < 60_000L) return
        val pm = ctx.packageManager
        val chosen = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE).getString(PREF, "") ?: ""
        val p = when {
            chosen.isNotEmpty() && installed(pm, chosen) -> chosen
            installed(pm, ECHO) -> ECHO
            else -> try {
                pm.resolveActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC), PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName?.takeIf { it != "android" && installed(pm, it) }
            } catch (e: Exception) { null }
        }
        cachedPkg = p
        cachedLabel = p?.let { try { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() } catch (e: Exception) { null } } ?: "Music"
        cachedAt = now
    }

    /** Package of the default music app, or null when none is installed. */
    fun pkg(ctx: Context): String? { resolve(ctx); return cachedPkg }

    fun label(ctx: Context): String { resolve(ctx); return cachedLabel }

    /** Opens the default music app; falls back to Android's music app chooser. */
    fun open(ctx: Context): Boolean {
        val p = pkg(ctx)
        val i = p?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
        if (p != null && ctx is Launcher && ctx.lockedApp(p) != null) {
            ctx.withAppLock(p) { try { ctx.startActivity(i) } catch (_: Exception) {} }
            return true
        }
        return try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }
    }

    /** Installed apps that play music: Android's music category, media browser services and well-known players. */
    fun candidates(ctx: Context): List<String> {
        val pm = ctx.packageManager
        val out = LinkedHashSet<String>()
        try {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), 0).forEach { out += it.activityInfo.packageName }
        } catch (_: Exception) {}
        try {
            pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0).forEach { out += it.serviceInfo.packageName }
        } catch (_: Exception) {}
        out += KNOWN
        out.remove(ctx.packageName)
        return out.filter { installed(pm, it) }.sortedBy { if (it == ECHO) 0 else 1 }
    }
}
