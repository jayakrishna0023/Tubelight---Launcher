package com.nimbus.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/** Optional global actions and Home Guard only. No overlays or notification handling. */
class GestureService : AccessibilityService() {
    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) HomeGuard.onUnlock(context)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unlock, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(unlock, filter)
        // Tubelight may have just been restarted after realme's Clear all: come back if realme's Home took over
        android.os.Handler(mainLooper).postDelayed({ HomeGuard.checkAfterRestart(this) }, 900)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    private fun disconnect() {
        if (instance === this) {
            instance = null
            runCatching { unregisterReceiver(unlock) }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) HomeGuard.onWindow(this, e.packageName?.toString(), e.className?.toString())
    }
    override fun onInterrupt() {}

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: GestureService? = null
        fun perform(action: Int): Boolean = instance?.performGlobalAction(action) ?: false
        /** Switches Tubelight Gestures off (banking apps refuse to run while an outside accessibility service is on). */
        fun turnOff(): Boolean = instance?.let { it.disableSelf(); true } ?: false
    }
}
