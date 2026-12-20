package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp

/** "Removed · Undo" for five seconds. Exactly one of the two outcomes runs: undo, or the time is up. */
@SuppressLint("ViewConstructor")
class UndoPill(L: Launcher) : LinearLayout(L) {
    private var undo: (() -> Unit)? = null
    private var expire: (() -> Unit)? = null
    private val timeout = Runnable { finish() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply { cornerRadius = 24f.dp; setColor(Palette.menuBg or 0xFF000000.toInt()) }
        elevation = 8f.dp
        visibility = GONE
        isClickable = true
        fun label(s: String, color: Int) = TextView(L).apply {
            text = s; textSize = 15f; setTextColor(color); typeface = Fonts.semibold; isSingleLine = true; gravity = Gravity.CENTER
        }
        addView(label("Removed", Palette.text).apply { setPadding(20.dp, 0, 4.dp, 0) }, LayoutParams(WRAP, MATCH))
        addView(label("·", Palette.text2), LayoutParams(WRAP, MATCH))
        addView(label("Undo", Palette.accent).apply {
            setPadding(12.dp, 0, 20.dp, 0)
            minWidth = 64.dp
            setOnClickListener { takeBack() }
        }, LayoutParams(WRAP, MATCH))
    }

    /** A removal that is still waiting is settled first. */
    fun show(onUndo: () -> Unit, onExpire: () -> Unit) {
        settle()
        undo = onUndo
        expire = onExpire
        animate().cancel()
        visibility = VISIBLE
        alpha = 0f
        translationY = 10f.dp
        animate().alpha(1f).translationY(0f).setDuration(Anim.d(180)).start()
        announceForAccessibility("Removed. Undo available")
        Exec.main.postDelayed(timeout, SHOW_MS)
    }

    private fun takeBack() {
        val u = undo ?: return
        clear()
        hide()
        u()
    }

    private fun finish() { settle(); hide() }

    /** Runs the "time is up" part now (also when Home is being closed). */
    fun settle() {
        val e = expire
        clear()
        e?.invoke()
    }

    private fun clear() { undo = null; expire = null; Exec.main.removeCallbacks(timeout) }

    private fun hide() {
        animate().cancel()
        animate().alpha(0f).translationY(10f.dp).setDuration(Anim.d(160)).withEndAction { if (undo == null) visibility = GONE }.start()
    }

    companion object { const val SHOW_MS = 5_000L }
}
