package com.nimbus.launcher.island

import android.annotation.SuppressLint
import android.view.View
import com.nimbus.launcher.Launcher

/**
 * The minimal notch on Tubelight's own Home Screen. It is a normal view inside the launcher's window,
 * so it needs no accessibility service and no "Display over other apps" permission.
 */
@SuppressLint("ViewConstructor")
class HomeNotch(private val L: Launcher) : View(L) {
    /** Home is on screen. */
    fun start() {}
    /** Home went away. */
    fun stop() {}
}
