package com.nimbus.launcher.service

import android.app.Notification
import java.util.concurrent.CopyOnWriteArrayList
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.nimbus.launcher.model.BadgeStore
import com.nimbus.launcher.util.Exec

/**
 * Counts notifications per app for iOS-style red badges. Also gives the launcher permission to
 * read active media sessions for the Control Center "Now Playing" module.
 */
class BadgeService : NotificationListenerService() {
    private val recount = Runnable { publish() }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        BadgeStore.connected = true
        com.nimbus.launcher.media.NowPlaying.retry()
        publish()
        com.nimbus.launcher.island.OverlayIsland.sync()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.nimbus.launcher.island.OverlayIsland.onConfigurationChanged(newConfig)
    }

    override fun onListenerDisconnected() {
        BadgeStore.connected = false
        if (instance === this) instance = null
        com.nimbus.launcher.island.OverlayIsland.stop()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        schedule()
        if (sbn != null) for (l in postListeners) l(sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = schedule()

    private fun schedule() {
        Exec.main.removeCallbacks(recount)
        Exec.main.postDelayed(recount, 120)
    }

    private fun publish() {
        val list = try { activeNotifications } catch (e: Exception) { null } ?: return
        val counts = HashMap<String, Int>()
        for (sbn in list) {
            val n = sbn.notification ?: continue
            if (sbn.isOngoing) continue
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            if ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) continue
            val add = if (n.number > 0) n.number else 1
            counts[sbn.packageName] = (counts[sbn.packageName] ?: 0) + add
        }
        BadgeStore.update(counts)
        for (l in changeListeners) l()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        com.nimbus.launcher.island.OverlayIsland.stop()
        BadgeStore.connected = false
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: BadgeService? = null
        /** Dynamic Island: every newly posted notification (with ranking, to respect importance and Do Not Disturb). */
        val postListeners = CopyOnWriteArrayList<(StatusBarNotification, RankingMap?) -> Unit>()
        /** Notification Center: the set of active notifications changed. */
        val changeListeners = CopyOnWriteArrayList<() -> Unit>()
    }
}
