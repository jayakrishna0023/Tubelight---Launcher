package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.settings.ClockOptions
import com.nimbus.launcher.settings.Ui
import com.nimbus.launcher.ui.overlay.Overlay
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp

/** Clock options over the Home Screen, so the clock changes in front of you. */
@SuppressLint("ViewConstructor")
class ClockSheet(L: Launcher) : Overlay(L) {
    override val blursBackground get() = false
    private val sheet = FrameLayout(L)
    private val sheetH = (L.profile.height * 0.56f).toInt()

    init {
        setBackgroundColor(0x1F000000)
        contentDescription = "Close clock options"
        setOnClickListener { dismiss() }
        sheet.isClickable = true
        sheet.background = GradientDrawable().apply {
            val r = 24f.dp
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(Palette.groupedBg)
        }
        sheet.clipToOutline = true
        val ui = Ui(L)
        val (scroll, col) = ui.page()
        (col as LinearLayout).setPadding(16.dp, 0, 16.dp, L.insetBottom + 28.dp)
        ClockOptions.add(L, ui, col, L.prefs)
        sheet.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(sheet, LayoutParams(minOf(L.profile.width, 560.dp), sheetH, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    override fun animateIn() {
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(160)).start()
        sheet.translationY = sheetH.toFloat()
        sheet.animate().translationY(0f).setDuration(Anim.d(320)).setInterpolator(Anim.ease).start()
    }

    override fun animateOut(end: () -> Unit) {
        sheet.animate().translationY(sheetH.toFloat()).setDuration(Anim.d(220)).setInterpolator(Anim.accel).start()
        animate().alpha(0f).setDuration(Anim.d(230)).withEndAction(end).start()
    }
}
