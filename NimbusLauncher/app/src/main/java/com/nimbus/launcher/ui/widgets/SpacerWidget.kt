package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp

/**
 * Empty Space: an invisible block you put above or beside other widgets to place them anywhere,
 * even in the middle of the screen. Shows a dashed outline only while you edit the Home Screen.
 */
@SuppressLint("ViewConstructor")
class SpacerWidget(L: Launcher) : WidgetView(L) {
    override val plainBackground get() = true
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f.dp; pathEffect = DashPathEffect(floatArrayOf(8f.dp, 6f.dp), 0f)
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        if (!L.editMode) return
        dash.color = (ink and 0x00FFFFFF) or 0x99000000.toInt()
        rf.set(3f.dp, 3f.dp, w - 3f.dp, h - 3f.dp)
        c.drawRoundRect(rf, 18f.dp, 18f.dp, dash)
        text(c, "Empty space", w / 2, h / 2 + 5f.sp, 13f.sp, text2, Fonts.medium, Paint.Align.CENTER)
    }
}
