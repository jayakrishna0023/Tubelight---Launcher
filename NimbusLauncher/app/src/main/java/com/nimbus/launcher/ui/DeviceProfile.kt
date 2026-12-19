package com.nimbus.launcher.ui

import android.graphics.RectF
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import kotlin.math.min
import kotlin.math.roundToInt

/** All grid / dock metrics, derived from screen size, system insets and settings. */
class DeviceProfile(
    val width: Int,
    val height: Int,
    val insetTop: Int,
    val insetBottom: Int,
    prefs: Prefs
) {
    val cols = prefs.gridCols
    val rows = prefs.gridRows
    val showLabels = prefs.showLabels
    val dockEnabled = prefs.dockEnabled
    val dockMax = prefs.dockCount
    val iconScale = prefs.iconScale / 100f

    val sidePad = if (cols >= 5) 10.dp else 16.dp
    val gridLeft = sidePad
    val cellW = (width - 2 * sidePad) / cols

    val labelMode = prefs.labelSize
    val labelTextSize = (when (labelMode) {
        "small" -> if (cols >= 5) 9.5f else 10.5f
        "large" -> if (cols >= 5) 12.5f else 13.5f
        else -> if (cols >= 5) 11f else 12f
    }).sp
    val labelHeight = (labelTextSize * 1.4f).roundToInt()
    val labelGap = 5.dp
    private val labelBlock get() = if (showLabels) labelGap + labelHeight else 0

    private val baseIcon = (min(cellW * 0.70f, 68f.dp) * iconScale).roundToInt()

    val dockPadV = 13.dp
    val dockMarginH = 10.dp
    val dockHeight = baseIcon + 2 * dockPadV
    val dockBottomMargin = (if (insetBottom > 0) insetBottom else 0) + 9.dp
    val dockTop = if (dockEnabled) height - dockBottomMargin - dockHeight else height - dockBottomMargin
    val dockRadius = 34f.dp

    val indicatorHeight = 22.dp
    val indicatorTop = dockTop - indicatorHeight - 4.dp

    /** Strip under the status bar kept free for the Home Screen notch (0 when the island is off). */
    val notchTop = insetTop
    val notchHeight = if (prefs.islandEnabled) 28.dp else 0
    val gridTop = if (notchHeight > 0) notchTop + notchHeight + 4.dp else insetTop + 10.dp
    val gridBottom = indicatorTop - 2.dp
    val cellH = (gridBottom - gridTop) / rows

    val iconSize: Int = run {
        var s = baseIcon
        val maxFit = cellH - labelBlock - 6.dp
        if (s > maxFit) s = maxFit
        s.coerceAtLeast(32.dp)
    }
    val dockIconSize = min(iconSize, baseIcon)

    val contentHeight get() = iconSize + labelBlock
    /** Top padding of an icon inside its cell. */
    val iconTopPad get() = (cellH - contentHeight) / 2

    val editBarTop = maxOf(3.dp, insetTop - 30.dp)

    /** Widget content rect inside its own container (container = span of cells). */
    fun widgetInsets(sx: Int, sy: Int, out: RectF): RectF {
        val hx = (cellW - iconSize) / 2f
        out.set(hx, iconTopPad.toFloat(), sx * cellW - hx, (sy - 1) * cellH + iconTopPad + iconSize.toFloat())
        return out
    }

    fun same(o: DeviceProfile?): Boolean = o != null && o.width == width && o.height == height &&
        o.insetTop == insetTop && o.insetBottom == insetBottom && o.cols == cols && o.rows == rows &&
        o.iconSize == iconSize && o.showLabels == showLabels && o.labelTextSize == labelTextSize && o.dockEnabled == dockEnabled && o.dockMax == dockMax
}
