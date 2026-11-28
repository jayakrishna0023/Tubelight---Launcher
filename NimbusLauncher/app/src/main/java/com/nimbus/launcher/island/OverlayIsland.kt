package com.nimbus.launcher.island

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.service.GestureService
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.SysActions

/**
 * Bank-safe Dynamic Island: when Tubelight Gestures (an accessibility service) is off, the island is
 * drawn by the notification listener in a "Display over other apps" window instead. Bank and UPI apps
 * don't object to that, so they open normally. Limits: not on the lock screen, and the status bar
 * draws above it. When Gestures is on, it takes over and this one steps aside.
 */
object OverlayIsland {
    private const val PREF = "island_overlay"
    private var island: DynamicIsland? = null

    fun enabled(ctx: Context) = (ctx.applicationContext as com.nimbus.launcher.NimbusApp).prefs.sp.getBoolean(PREF, true)
    fun setEnabled(ctx: Context, on: Boolean) {
        (ctx.applicationContext as com.nimbus.launcher.NimbusApp).prefs.sp.edit().putBoolean(PREF, on).apply()
        sync()
    }
    fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)
    val running get() = island != null

    /** Opens Android's "Display over other apps" page for Tubelight. */
    fun requestPermission(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (_: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
    }

    /** Starts or stops the overlay island to match the current state. Safe to call often. */
    fun sync() {
        if (!BuildConfig.GESTURES) return
        Exec.main.post {
            val svc = BadgeService.instance
            val want = svc != null && GestureService.instance == null && enabled(svc) && canDraw(svc)
            if (want && island == null) start(svc!!) else if (!want && island != null) stop()
        }
    }

    private fun start(svc: BadgeService) {
        try {
            island = DynamicIsland(svc, overlay = true).also {
                DynamicIsland.current = it
                it.onPullDown = { SysActions.expandNotifications(svc) }
                it.start()
            }
        } catch (_: Exception) { island = null }
    }

    fun stop() {
        val i = island ?: return
        island = null
        try { i.stop() } catch (_: Exception) {}
        if (DynamicIsland.current === i) DynamicIsland.current = null
    }

    fun onConfigurationChanged(c: android.content.res.Configuration) { island?.onConfigurationChanged(c) }
}
