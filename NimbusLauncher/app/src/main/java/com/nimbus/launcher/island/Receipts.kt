package com.nimbus.launcher.island

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.nimbus.launcher.model.PayApps
import com.nimbus.launcher.money.AutoLog
import com.nimbus.launcher.money.MoneyStore
import com.nimbus.launcher.nimbus
import com.nimbus.launcher.util.Exec

/**
 * Where payment alerts from the apps the user chose end up, whether Home is on screen or not.
 * The notification is read once; after that only the amount, the app's package and the time exist.
 */
@SuppressLint("StaticFieldLeak") // holds the application context only
internal object Receipts {
    val pending = PendingReceipts()
    /** Set by the notch while Home is in front, so a new payment shows right away. Main thread. */
    var onArrived: (() -> Unit)? = null

    private val startedAt = System.currentTimeMillis()
    private var shared: ReceiptSources? = null

    /** One instance for the whole app: it remembers which payments were already announced. */
    @Synchronized fun sources(ctx: Context): ReceiptSources = shared ?: ReceiptSources(ctx.applicationContext).also { shared = it }

    /** Main thread, from the notification listener. */
    fun posted(ctx: Context, sbn: StatusBarNotification, ranks: NotificationListenerService.RankingMap?) {
        val app = ctx.applicationContext
        val sources = sources(app)
        if (!sources.enabled(sbn.packageName)) return
        val log = sources.autoLog
        val notch = app.nimbus.prefs.islandEnabled
        if (!log && !notch) return
        val wall = System.currentTimeMillis()
        val at = SystemClock.elapsedRealtime()
        Exec.bg.execute {
            val notice = runCatching { sources.read(sbn, ranks, wall) }.getOrNull() ?: return@execute
            if (!sources.enabled(notice.pkg)) return@execute
            if (!log || !sources.autoLog) {
                if (notch && app.nimbus.prefs.islandEnabled) deliver(Receipt(notice, at))
                return@execute
            }
            val entry = AutoLog.entry(notice, PayApps.label(app, notice.pkg), wall)
            Exec.ui {
                var id: Long? = null
                var known = false
                MoneyStore.edit(app, { saved ->
                    if (!known && notch) deliver(Receipt(notice, at, id.takeIf { saved != null }))
                }) { d ->
                    if (!sources.autoLog || !sources.enabled(notice.pkg)) { known = true; d }
                    else if (AutoLog.savedBeforeRestart(d.entries, entry.amountPaise, wall, startedAt)) { known = true; d }
                    else { id = d.nextId; d.put(entry) }
                }
            }
        }
    }

    private fun deliver(r: Receipt) = Exec.ui {
        pending.add(r, SystemClock.elapsedRealtime())
        onArrived?.invoke()
    }
}
