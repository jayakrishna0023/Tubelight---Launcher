package com.nimbus.launcher.ui

import android.content.Context
import android.graphics.RectF
import android.view.WindowInsets
import android.view.WindowManager
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp

/** All grid / dock metrics, derived from screen size, system insets and settings. The arithmetic lives in [GridMath]. */
class DeviceProfile(val spec: GridSpec) {
    constructor(width: Int, height: Int, insetTop: Int, insetBottom: Int, prefs: Prefs, insetLeft: Int = 0, insetRight: Int = 0) :
        this(specOf(width, height, insetTop, insetBottom, insetLeft, insetRight, prefs))

    val math = GridMath(spec)

    val width = math.width
    val height = math.height
    val insetTop = math.insetTop
    val insetBottom = math.insetBottom
    val insetLeft = spec.insetLeft
    val insetRight = spec.insetRight

    val cols = math.cols
    val rows = math.rows
    /** Names are also hidden when the chosen grid leaves no readable room for them. */
    val showLabels = math.showLabels
    val dockEnabled = spec.dockEnabled
    val dockMax = math.dockMax
    val iconScale = spec.iconPercent / 100f

    val sidePad = math.sidePad
    val gridLeft = math.gridLeft
    val gridWidth = math.gridW
    val cellW = math.cellW

    val labelMode = spec.labelMode
    val labelTextSize = math.labelTextPx
    val labelHeight = math.labelHeight
    val labelGap = math.labelGap

    val dockPadV = math.dockPadV
    /** Distance of the dock panel from the left edge; see also [dockLeft] and [dockRight]. */
    val dockMarginH = math.dockLeft
    val dockLeft = math.dockLeft
    val dockRight = math.dockRight
    val dockHeight = math.dockHeight
    val dockBottomMargin = math.dockBottomMargin
    val dockTop = math.dockTop
    val dockRadius = minOf(34f.dp, math.dockHeight / 2f)

    val indicatorHeight = math.indicatorHeight
    val indicatorTop = math.indicatorTop

    /** Strip under the status bar kept free for the Home Screen notch (0 when the island is off). */
    val notchTop = math.notchTop
    val notchHeight = math.notchHeight
    val gridTop = math.gridTop
    val gridBottom = math.gridBottom
    val cellH = math.cellH

    val iconSize: Int = math.iconSize
    val dockIconSize = math.dockIconSize

    val contentHeight get() = math.contentHeight
    /** Top padding of an icon inside its cell. */
    val iconTopPad get() = math.iconTopPad

    val editBarTop = math.editBarTop

    /** Widget content rect inside its own container (container = span of cells). */
    fun widgetInsets(sx: Int, sy: Int, out: RectF): RectF {
        val b = math.widgetInset(sx, sy)
        out.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        return out
    }

    /** Same screen, insets, density, font size and settings: nothing needs laying out again. */
    fun same(o: DeviceProfile?): Boolean = o != null && o.spec == spec

    companion object {
        /** Extra settings from Fit This Phone (all optional). */
        const val PREF_SIDE = "fit_side"
        const val PREF_DOCK_GAP = "fit_dock_gap"

        fun specOf(width: Int, height: Int, insetTop: Int, insetBottom: Int, insetLeft: Int, insetRight: Int, prefs: Prefs) = GridSpec(
            width = width, height = height,
            density = 100f.dp / 100f,
            // Android 14+ enlarges small and big text differently: use what a label-sized text really gets
            fontScale = 12f.sp / 12f.dp,
            insetTop = insetTop, insetBottom = insetBottom, insetLeft = insetLeft, insetRight = insetRight,
            cols = prefs.gridCols, rows = prefs.gridRows,
            showLabels = prefs.showLabels, labelMode = prefs.labelSize, iconPercent = prefs.iconScale,
            dockEnabled = prefs.dockEnabled, dockMax = prefs.dockCount,
            notch = prefs.islandEnabled && (com.nimbus.launcher.BuildConfig.NOTIFICATIONS || prefs.islandIdle),
            sideMarginDp = prefs.sp.getInt(PREF_SIDE, GridSpec.AUTO),
            dockGapDp = prefs.sp.getInt(PREF_DOCK_GAP, 0)
        )

        /** The Home Screen's spec as seen from another screen of the app (Settings may be rotated or in a small window). */
        fun homeSpec(ctx: Context, prefs: Prefs): GridSpec {
            val wm = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics
            val bars = wm.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())
            val nav = wm.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            val w = wm.bounds.width(); val h = wm.bounds.height()
            return if (w <= h) specOf(w, h, bars.top, maxOf(bars.bottom, nav.bottom), maxOf(bars.left, nav.left), maxOf(bars.right, nav.right), prefs)
            // Held sideways: the camera side becomes the top again when the phone is upright
            else specOf(h, w, maxOf(bars.left, bars.right, bars.top), maxOf(nav.bottom, nav.left, nav.right), 0, 0, prefs)
        }
    }
}
