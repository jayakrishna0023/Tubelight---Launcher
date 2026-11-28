package com.nimbus.launcher.util

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.service.GestureService

/** System integrations: shade, lock, permissions, default-home role, RAM boost. */
object SysActions {

    fun expandNotifications(ctx: Context): Boolean {
        try {
            @Suppress("WrongConstant")
            val sbm = ctx.getSystemService("statusbar")
            if (sbm != null) {
                val m = Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel")
                m.invoke(sbm)
                return true
            }
        } catch (_: Throwable) {
        }
        return GestureService.perform(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
    }

    fun expandQuickSettings(ctx: Context): Boolean {
        try {
            @Suppress("WrongConstant")
            val sbm = ctx.getSystemService("statusbar")
            if (sbm != null) {
                val m = Class.forName("android.app.StatusBarManager").getMethod("expandSettingsPanel")
                m.invoke(sbm)
                return true
            }
        } catch (_: Throwable) {
        }
        return GestureService.perform(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
    }

    fun lockScreen(): Boolean = GestureService.perform(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
    fun recents(): Boolean = GestureService.perform(AccessibilityService.GLOBAL_ACTION_RECENTS)
    fun screenshot(): Boolean = GestureService.perform(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)

    fun gestureServiceEnabled(ctx: Context): Boolean {
        if (GestureService.instance != null) return true
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(ctx, GestureService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun openAccessibilitySettings(ctx: Context) {
        val i = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(ctx, GestureService::class.java).flattenToString())
        if (!ctx.safeStart(i)) ctx.safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun notificationAccessGranted(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(ctx, BadgeService::class.java).flattenToString()
        return flat.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun openNotificationAccess(ctx: Context) {
        val cn = ComponentName(ctx, BadgeService::class.java).flattenToString()
        val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn)
        if (!ctx.safeStart(i)) ctx.safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun canWriteSettings(ctx: Context) = Settings.System.canWrite(ctx)

    fun requestWriteSettings(ctx: Context) {
        ctx.safeStart(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    fun dndAccess(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun requestDndAccess(ctx: Context) {
        ctx.safeStart(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    fun usageAccessGranted(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun requestUsageAccess(ctx: Context) {
        val i = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        if (!ctx.safeStart(i)) ctx.safeStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun canWriteSecure(ctx: Context): Boolean =
        ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    fun isDefaultHome(ctx: Context): Boolean {
        val rm = ctx.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        return r?.activityInfo?.packageName == ctx.packageName
    }

    fun requestDefaultHome(activity: Activity, requestCode: Int) {
        val rm = activity.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            try {
                activity.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), requestCode)
                return
            } catch (_: Exception) {
            }
        }
        if (!activity.safeStart(Intent(Settings.ACTION_HOME_SETTINGS))) activity.safeStart(Intent(Settings.ACTION_SETTINGS))
    }

    /**
     * Asks Android to drop cached background processes of user apps. Honest result: Android only kills
     * processes that are already cached, so the freed amount depends on what was running.
     */
    fun boost(ctx: Context, packages: Collection<String>): Long {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val before = SystemInfo.memory(ctx).avail
        val keep = setOf(ctx.packageName, "android", "com.android.systemui", "com.android.phone")
        val ime = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
        for (p in packages) {
            if (p in keep || p == ime) continue
            try { am.killBackgroundProcesses(p) } catch (_: Exception) {}
        }
        System.gc()
        Thread.sleep(700)
        val after = SystemInfo.memory(ctx).avail
        return (after - before).coerceAtLeast(0)
    }

    fun setAnimationScale(ctx: Context, scale: Float): Boolean = try {
        val cr = ctx.contentResolver
        Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, scale)
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        true
    } catch (e: Exception) {
        false
    }

    fun animationScale(ctx: Context): Float =
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    fun appDetails(ctx: Context, pkg: String) {
        ctx.safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    /** Opens the app's App info page (it has Uninstall). Tubelight doesn't hold the uninstall-other-apps
     *  permission, because phone security scanners and bank apps treat it as a malware sign. */
    fun uninstall(ctx: Context, pkg: String) = appDetails(ctx, pkg)

    fun restartLauncher(activity: Activity) {
        activity.finishAffinity()
        Process.killProcess(Process.myPid())
    }
}
