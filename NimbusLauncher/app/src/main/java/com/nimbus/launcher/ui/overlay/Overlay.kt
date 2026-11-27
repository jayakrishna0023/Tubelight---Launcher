package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.widget.FrameLayout
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.MATCH

/** Full-screen layer shown above the home screen (folder, menu, Spotlight, Control Center…). */
@SuppressLint("ViewConstructor")
abstract class Overlay(val L: Launcher) : FrameLayout(L) {
    open val blursBackground = true
    var closing = false
        internal set

    abstract fun animateIn()
    abstract fun animateOut(end: () -> Unit)
    /** Return true if the overlay handled back itself (e.g. leaving a sub-mode). */
    open fun onBack(): Boolean = false
    open fun onImeInset(px: Int) {}
    open fun onClosed() {}

    fun dismiss(animate: Boolean = true) = L.overlays.dismiss(this, animate)
}

class OverlayManager(private val L: Launcher, private val layer: FrameLayout) {
    private val stack = ArrayList<Overlay>()

    val isEmpty get() = stack.isEmpty()
    fun top(): Overlay? = stack.lastOrNull { !it.closing }
    inline fun <reified T : Overlay> find(): T? = all().filterIsInstance<T>().lastOrNull()
    fun all(): List<Overlay> = stack.filter { !it.closing }

    /** Adds without animating (used for interactive pull-down). */
    fun attach(o: Overlay) {
        layer.addView(o, FrameLayout.LayoutParams(MATCH, MATCH))
        stack += o
        o.onImeInset(L.imeInset)
    }

    fun show(o: Overlay) {
        attach(o)
        updateBlur()
        o.animateIn()
    }

    fun dismiss(o: Overlay, animate: Boolean = true) {
        if (o.closing || o !in stack) return
        o.closing = true
        updateBlur()
        val end = {
            stack.remove(o)
            layer.removeView(o)
            o.onClosed()
        }
        if (animate) o.animateOut(end) else end()
    }

    fun dismissAll(animate: Boolean = true) {
        for (o in stack.toList()) dismiss(o, animate)
    }

    fun onBack(): Boolean {
        val t = top() ?: return false
        if (!t.onBack()) dismiss(t)
        return true
    }

    fun onImeInset(px: Int) { stack.forEach { it.onImeInset(px) } }

    fun updateBlur() {
        val want = stack.any { !it.closing && it.blursBackground }
        L.blur.animateTo(if (want) 1f else 0f)
    }
}
