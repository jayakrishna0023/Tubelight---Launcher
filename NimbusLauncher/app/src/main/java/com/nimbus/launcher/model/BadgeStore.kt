package com.nimbus.launcher.model

import com.nimbus.launcher.util.Exec
import java.util.concurrent.CopyOnWriteArrayList

/** Notification counts per package, published by BadgeService. */
object BadgeStore {
    @Volatile var connected = false
    private var counts: Map<String, Int> = emptyMap()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun count(pkg: String): Int = counts[pkg] ?: 0

    fun update(map: Map<String, Int>) {
        Exec.ui {
            if (map == counts) return@ui
            counts = map
            listeners.forEach { it() }
        }
    }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
}
