package com.nimbus.launcher.island

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.model.PayApps
import com.nimbus.launcher.money.MoneyNotice
import com.nimbus.launcher.money.MoneyRepeats
import java.security.MessageDigest

/** Per-install user consent, separate from imported launcher settings. No notification text on disk. */
internal class ReceiptSources(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("receipt_sources", Context.MODE_PRIVATE)
    private val repeats = MoneyRepeats()

    fun enabled(pkg: String) = MoneyNotice.isSource(pkg) && prefs.contains(pkg)

    var mask: Boolean
        get() = prefs.getBoolean("mask", false)
        set(value) { prefs.edit().putBoolean("mask", value).apply() }

    // Bind consent to the signing certificate so an app with a reused package name needs new consent.
    // This identifies a user-selected installation. It does not verify a bank payment.
    private fun certificate(pkg: String): String? = runCatching {
        val info = ctx.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.singleOrNull() ?: return null
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()), Base64.NO_WRAP)
    }.getOrNull()

    fun available(): List<String> = (PayApps.KNOWN + MoneyNotice.SMS_APPS).filter { pkg ->
        (!MoneyNotice.isSms(pkg) || defaultSms(pkg)) && certificate(pkg) != null
    }

    private fun defaultSms(pkg: String): Boolean = runCatching {
        android.provider.Telephony.Sms.getDefaultSmsPackage(ctx) == pkg
    }.getOrDefault(false)

    fun selected(pkg: String): Boolean {
        val stored = prefs.getString(pkg, null) ?: return false
        return certificate(pkg) == stored
    }

    fun select(pkg: String, enabled: Boolean) {
        prefs.edit().putString(pkg, if (enabled) certificate(pkg) else null).apply()
        if (!enabled) Receipts.pending.clear()
    }

    /** Saves money received in the Money log without asking. Kept here so imported settings can't turn it on. */
    var autoLog: Boolean
        get() = BuildConfig.NOTIFICATIONS && prefs.getBoolean("auto_log", false)
        set(value) { prefs.edit().putBoolean("auto_log", value).apply() }

    fun anySelected() = prefs.all.keys.any { MoneyNotice.isSource(it) }

    /**
     * Called once per new notification, also while Home is hidden or the phone is locked: only the notch waits
     * for an unlocked Home. Ignores background profiles, delegates, silent and stale alerts.
     * [now] is the wall clock when it arrived.
     */
    fun read(sbn: StatusBarNotification, ranks: NotificationListenerService.RankingMap?, now: Long): MoneyNotice? {
        val pkg = sbn.packageName
        if (!MoneyNotice.isSource(pkg) || sbn.opPkg != pkg || sbn.user != Process.myUserHandle()) return null
        if (!selected(pkg) || (MoneyNotice.isSms(pkg) && !defaultSms(pkg))) return null
        val rank = NotificationListenerService.Ranking()
        if (ranks?.getRanking(sbn.key, rank) != true || !rank.matchesInterruptionFilter() ||
            rank.importance < NotificationManager.IMPORTANCE_DEFAULT || rank.isSuspended) return null
        val n = sbn.notification ?: return null
        if (sbn.isOngoing || n.visibility == Notification.VISIBILITY_SECRET ||
            n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE) != 0) return null
        if (MoneyNotice.isChat(pkg, n.category, n.extras.getString(Notification.EXTRA_TEMPLATE), n.extras.containsKey(Notification.EXTRA_MESSAGES))) return null
        if (sbn.postTime !in now - 30_000L..now + 5_000L) return null
        if (n.`when` != 0L && n.`when` !in now - 120_000L..now + 5_000L) return null
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val alert = MoneyNotice.parse(pkg, PayApps.label(ctx, pkg), title, body) ?: return null
        return alert.takeIf { repeats.isNew(sbn.key, pkg, it.amountPaise, n.`when`, SystemClock.elapsedRealtime()) }
    }
}
