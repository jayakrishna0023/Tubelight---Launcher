package com.nimbus.launcher.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Optional accessibility service: draws the Dynamic Island and performs global actions on request
 * (lock screen, open notifications, recents, screenshot). It is scoped to our own package and never
 * reads other apps' content.
 */
class GestureService : AccessibilityService() {
    private var island: com.nimbus.launcher.island.DynamicIsland? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        com.nimbus.launcher.island.OverlayIsland.stop() // the accessibility island takes over
        try {
            island = com.nimbus.launcher.island.DynamicIsland(this).also {
                com.nimbus.launcher.island.DynamicIsland.current = it
                // Swipe down on the island opens realme's own notification shade
                it.onPullDown = { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
                it.start()
            }
        } catch (_: Exception) {}
        // Tubelight may have just been restarted after realme's Clear all: come back if realme's Home took over
        android.os.Handler(mainLooper).postDelayed({ HomeGuard.checkAfterRestart(this) }, 900)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        island?.onConfigurationChanged(newConfig)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopIsland()
        return super.onUnbind(intent)
    }

    private fun stopIsland() {
        island?.stop()
        if (com.nimbus.launcher.island.DynamicIsland.current === island) com.nimbus.launcher.island.DynamicIsland.current = null
        island = null
        if (instance === this) instance = null
        com.nimbus.launcher.island.OverlayIsland.sync() // bank-safe island carries on without accessibility
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) HomeGuard.onWindow(this, e.packageName?.toString(), e.className?.toString())
    }
    override fun onInterrupt() {}

    override fun onDestroy() {
        stopIsland()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: GestureService? = null
        fun perform(action: Int): Boolean = instance?.performGlobalAction(action) ?: false
        /** Switches Tubelight Gestures off (banking apps refuse to run while an outside accessibility service is on). */
        fun turnOff(): Boolean = instance?.let { it.disableSelf(); true } ?: false
    }
}
