package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.text.format.DateUtils
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import kotlin.math.max

/**
 * Notifications on your Home Screen: the latest messages from your apps (newest first), so you can
 * glance without pulling down. Tap one to open it. Small 2x2, Medium 4x2, Tall 4x3.
 */
@SuppressLint("ViewConstructor")
open class NotificationsWidget(L: Launcher) : WidgetView(L) {
    /** Only these apps (null = all); the Mail widget narrows it to email apps. */
    protected open val only: Set<String>? = null
    protected open val heading = "Notifications"
    protected open val emptyText = "All caught up"
    protected open fun onHeaderTap() { com.nimbus.launcher.util.SysActions.expandNotifications(L) }

    private class Item(val pkg: String, val title: String, val text: String, val time: Long, val intent: PendingIntent?)
    private var items: List<Item> = emptyList()
    private val rows = ArrayList<Pair<RectF, Item>>()
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val listener: () -> Unit = { Exec.main.post { refresh() } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); BadgeService.changeListeners.addIfAbsent(listener) }
    override fun onDetachedFromWindow() { BadgeService.changeListeners.remove(listener); super.onDetachedFromWindow() }

    private fun access() = com.nimbus.launcher.BuildConfig.NOTIFICATIONS && SysActions.notificationAccessGranted(L)

    override fun refresh() {
        val svc = BadgeService.instance
        items = if (svc == null) emptyList() else try {
            svc.activeNotifications.filter { sbn ->
                val n = sbn.notification
                n != null && !sbn.isOngoing && sbn.packageName != L.packageName && !L.isHiddenApp(sbn.packageName) && (only == null || sbn.packageName in only!!) &&
                    (n.flags and Notification.FLAG_GROUP_SUMMARY) == 0 && (n.flags and Notification.FLAG_FOREGROUND_SERVICE) == 0
            }.sortedByDescending { it.postTime }.mapNotNull { sbn ->
                val ex = sbn.notification.extras
                val title = (ex.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString().trim()
                val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: "").toString().trim()
                if (title.isEmpty() && text.isEmpty()) null
                else if (L.lockedApp(sbn.packageName) != null) Item(sbn.packageName, "", "Locked. Tap to open.", sbn.postTime, sbn.notification.contentIntent)
                else Item(sbn.packageName, title, text, sbn.postTime, sbn.notification.contentIntent)
            }.take(6)
        } catch (e: Exception) { emptyList() }
        invalidate()
    }

    private fun appIcon(pkg: String) = L.model.apps.firstOrNull { it.pkg == pkg && !it.isWork }?.let { L.model.icon(it.key) }
    private fun appName(pkg: String) = L.model.apps.firstOrNull { it.pkg == pkg }?.label ?: pkg

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        rows.clear()
        val pad = 14f.dp
        glyph(c, Glyph.BELL, pad + 8f.dp, pad + 9f.dp, 16f.dp, Palette.red)
        text(c, heading, pad + 22f.dp, pad + 14f.dp, 13f.sp, text2, Fonts.semibold)
        if (items.isNotEmpty()) text(c, items.size.toString(), w - pad, pad + 14f.dp, 13f.sp, Palette.red, Fonts.bold, Paint.Align.RIGHT)
        val top = pad + 28f.dp
        if (!access()) {
            text(c, "Tap to allow notification access", pad, top + 26f.dp, 14f.sp, ink, Fonts.semibold, maxW = w - 2 * pad)
            return
        }
        if (items.isEmpty()) {
            glyph(c, Glyph.CHECK, w / 2, (top + h) / 2 - 10f.dp, 26f.dp, Palette.green, 2.4f)
            text(c, emptyText, w / 2, (top + h) / 2 + 18f.dp, 14f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            return
        }
        val rowH = if (isSmall) 52f.dp else 50f.dp
        val n = max(1, ((h - top - pad / 2) / rowH).toInt())
        var y = top
        val now = System.currentTimeMillis()
        for (it in items.take(n)) {
            val s = 30f.dp
            appIcon(it.pkg)?.let { b -> dst.set(pad, y + (rowH - s) / 2, pad + s, y + (rowH + s) / 2); c.drawBitmap(b, null, dst, bp) }
            val tx = pad + s + 10f.dp
            val ago = if (now - it.time < 60_000L) "now" else DateUtils.getRelativeTimeSpanString(it.time, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
            val tw = w - tx - pad - (if (isSmall) 0f else 46f.dp)
            text(c, it.title.ifEmpty { appName(it.pkg) }, tx, y + rowH * 0.42f, 13.5f.sp, ink, Fonts.semibold, maxW = tw)
            text(c, it.text, tx, y + rowH * 0.42f + 17f.dp, 12.5f.sp, text2, maxW = w - tx - pad)
            if (!isSmall) text(c, ago, w - pad, y + rowH * 0.42f, 11f.sp, text2, Fonts.medium, Paint.Align.RIGHT)
            rows += RectF(0f, y, w, y + rowH) to it
            y += rowH
            if (y + rowH > h) break
        }
    }

    override fun onTap(x: Float, y: Float) {
        if (!access()) {
            if (!com.nimbus.launcher.BuildConfig.NOTIFICATIONS) L.openSettings("badges") else SysActions.openNotificationAccess(L)
            return
        }
        val it = rows.firstOrNull { r -> r.first.contains(x, y) }?.second
        if (it == null) { onHeaderTap(); return }
        L.withAppLock(it.pkg) { open(it) }
    }

    private fun open(it: Item) {
        val pi = it.intent
        var ok = false
        if (pi != null) try {
            if (Build.VERSION.SDK_INT >= 34) {
                val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(L, 0, null, null, null, null, o.toBundle())
            } else pi.send()
            ok = true
        } catch (_: Exception) {}
        if (!ok) L.packageManager.getLaunchIntentForPackage(it.pkg)?.let { i -> L.startActivity(i) }
        Exec.main.postDelayed({ refresh() }, 800)
    }
}

/**
 * Mail: your latest unread emails (sender and subject) from Gmail, Outlook and other mail apps,
 * right on the Home Screen. Tap one to read it; tap the header to open your mail app.
 */
@SuppressLint("ViewConstructor")
class MailWidget(L: Launcher) : NotificationsWidget(L) {
    override val only = setOf("com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
        "ch.protonmail.android", "com.samsung.android.email.provider", "com.android.email", "com.oplus.email", "com.zoho.mail", "me.proton.android.mail")
    override val heading = "Mail"
    override val emptyText = "No new mail"
    override fun onHeaderTap() {
        val pkg = only.firstOrNull { L.packageManager.getLaunchIntentForPackage(it) != null }
        val i = pkg?.let { L.packageManager.getLaunchIntentForPackage(it) }
            ?: android.content.Intent.makeMainSelectorActivity(android.content.Intent.ACTION_MAIN, android.content.Intent.CATEGORY_APP_EMAIL)
        L.withAppLock(pkg.orEmpty()) { try { L.startActivity(i) } catch (_: Exception) {} }
    }
}
