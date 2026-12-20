package com.nimbus.launcher.money

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.ui.widgets.WidgetView
import com.nimbus.launcher.util.*

@SuppressLint("ViewConstructor")
class MoneyWidget(L: Launcher) : WidgetView(L) {
    private val update: () -> Unit = { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        contentDescription = "Money history. Tap plus to pay or log."
        MoneyStore.addListener(update)
    }

    override fun onDetachedFromWindow() {
        MoneyStore.removeListener(update)
        super.onDetachedFromWindow()
    }

    override fun refresh() {
        MoneyStore.load(L)
        super.refresh()
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val summary = MoneyStore.summary?.takeIf { MoneyStore.data.showWidgetTotal }
        val size = minOf(40f.dp, w * 0.29f, h * 0.75f)
        val pad = minOf(16f.dp, w * 0.085f)
        val space = w - pad * 3 - size
        val hasRoom = h > 110f.dp && summary != null
        val y = if (hasRoom) h * 0.39f else h * 0.5f
        text(c, if (summary == null) "Money" else "Spent this month", pad, y - 2f.dp, 13f.dp, text2, Fonts.medium, maxW = space)
        text(c, if (summary == null) "History" else Rupees.format(summary.month.spent), pad, y + 18f.dp, 17f.dp, ink, Fonts.bold, maxW = space)
        if (hasRoom) text(c, "Today · ${Rupees.format(summary.today)}", pad, h * 0.8f, 14f.dp, ink, Fonts.medium, maxW = w - pad * 2)
        p.style = Paint.Style.FILL
        p.color = 0xFF006954.toInt()
        val cx = w - pad - size / 2
        c.drawCircle(cx, y, size / 2, p)
        glyph(c, Glyph.PLUS, cx, y, size * 0.58f, android.graphics.Color.WHITE)
    }

    override fun onTap(x: Float, y: Float) {
        L.safeStart(if (x > width - maxOf(48f.dp, width * 0.25f)) Money.addIntent(L) else Money.openIntent(L))
    }
}

