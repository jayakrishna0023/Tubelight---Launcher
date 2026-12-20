package com.nimbus.launcher.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything the Home Screen's size depends on: the window, its insets, font size and the user's choices. */
data class GridSpec(
    val width: Int,
    val height: Int,
    val density: Float,
    /** Real size of 1sp in dp (1.0 = normal; phones go up to 2.0). */
    val fontScale: Float,
    val insetTop: Int,
    val insetBottom: Int,
    val insetLeft: Int = 0,
    val insetRight: Int = 0,
    val cols: Int = 4,
    val rows: Int = 6,
    val showLabels: Boolean = true,
    /** small / default / large */
    val labelMode: String = "default",
    /** Icon size in percent (the setting offers 80 to 120). */
    val iconPercent: Int = 100,
    val dockEnabled: Boolean = true,
    val dockMax: Int = 4,
    /** Keeps the 28dp strip for the Home Screen notch. */
    val notch: Boolean = true,
    /** Side margin in dp, or [AUTO]. */
    val sideMarginDp: Int = AUTO,
    /** Extra space above the dock in dp. */
    val dockGapDp: Int = 0
) {
    companion object { const val AUTO = -1 }
}

/** A rectangle in whole pixels (no Android types, so it works in unit tests). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun contains(o: Box) = o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom
    fun overlaps(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
}

/**
 * All Home Screen geometry, in pixels. Pure arithmetic: the same numbers are used to lay the Home
 * Screen out, to draw the small preview in Settings and to check real phones in unit tests.
 *
 * Order of giving way when a screen is too short for the chosen grid: icons get smaller (to 32dp),
 * then app names (to 9dp), then names are hidden. Nothing ever overlaps.
 */
class GridMath(val spec: GridSpec) {
    private val d = if (spec.density > 0f) spec.density else 1f
    private fun dp(v: Float): Int = (v * d + 0.5f).toInt()
    private fun dp(v: Int): Int = dp(v.toFloat())

    val width = spec.width.coerceAtLeast(1)
    val height = spec.height.coerceAtLeast(1)
    val cols = spec.cols.coerceIn(1, 12)
    val rows = spec.rows.coerceIn(1, 16)
    val dockMax = spec.dockMax.coerceIn(1, 10)

    // Odd windows (folding, freeform) can report insets larger than themselves
    val insetTop = spec.insetTop.coerceIn(0, height)
    val insetBottom = spec.insetBottom.coerceIn(0, height)
    private val safeLeft = if (spec.insetLeft + spec.insetRight < width) spec.insetLeft.coerceAtLeast(0) else 0
    private val safeRight = if (spec.insetLeft + spec.insetRight < width) width - spec.insetRight.coerceAtLeast(0) else width
    val safeWidth = (safeRight - safeLeft).coerceAtLeast(1)

    // ---------------------------------------------------------------- columns

    /** Space beside the grid, in proportion to the width (16dp on a 360dp wide phone with 4 columns). */
    val sidePad: Int = run {
        val share = when { cols >= 6 -> 0.02f; cols == 5 -> 0.028f; else -> 0.0445f }
        val want = if (spec.sideMarginDp >= 0) dp(spec.sideMarginDp.coerceAtMost(MAX_SIDE_DP)) else (safeWidth * share).roundToInt().coerceIn(dp(4), dp(28))
        want.coerceAtMost(safeWidth / 6)
    }

    /** Tablets and unfolded phones: the grid stays comfortably narrow and centred. */
    private val maxGridW = min(cols * dp(120), dp(720))

    val cellW: Int = (min(safeWidth - 2 * sidePad, maxGridW) / cols).coerceAtLeast(1)
    val gridW: Int = cellW * cols
    /** What doesn't divide evenly goes to both sides, so the margins match to the pixel. */
    val gridLeft: Int = safeLeft + (safeWidth - gridW) / 2
    val gridRight: Int get() = gridLeft + gridW

    // ---------------------------------------------------------------- sizes we would like

    private val wantedIcon: Int = run {
        val scale = spec.iconPercent.coerceIn(50, 150) / 100f
        min((min(cellW * 0.70f, 68f * d) * scale).roundToInt(), cellW - dp(8)).coerceAtLeast(min(dp(MIN_ICON_DP), cellW)).coerceAtLeast(1)
    }
    private val minIcon = min(wantedIcon, dp(MIN_ICON_DP))

    private val wantedLabelPx: Float = run {
        val sp = when (spec.labelMode) {
            "small" -> if (cols >= 6) 9f else if (cols == 5) 9.5f else 10.5f
            "large" -> if (cols >= 6) 12f else if (cols == 5) 12.5f else 13.5f
            else -> if (cols >= 6) 10.5f else if (cols == 5) 11f else 12f
        }
        sp * spec.fontScale.coerceIn(0.5f, 4f) * d
    }
    val labelGap = dp(5)

    // ---------------------------------------------------------------- fixed strips

    /** Strip under the status bar kept free for the Home Screen notch (0 when it's off). */
    val notchTop = insetTop
    val notchHeight = if (spec.notch) dp(28) else 0
    private val areaTop = if (notchHeight > 0) notchTop + notchHeight + dp(4) else insetTop + dp(10)

    /** Phones with a hidden gesture bar report no bottom inset: stay clear of the swipe-up edge and round corners anyway. */
    val dockBottomMargin = if (insetBottom > 0) insetBottom + dp(9) else dp(16)
    val dockPadV = (height * 0.01625f).roundToInt().coerceIn(dp(8), dp(13))
    val indicatorHeight = dp(24)
    private val indicatorGap = dp(3) + dp(spec.dockGapDp.coerceIn(0, MAX_GAP_DP)) / 2
    private val indicatorBlock = indicatorHeight + 2 * indicatorGap

    // ---------------------------------------------------------------- fit

    val labelTextPx: Float
    val showLabels: Boolean
    val iconSize: Int
    val dockIconSize: Int
    /** The grid is denser than this screen likes: icons or names had to shrink a lot. */
    val tight: Boolean

    /** Width of one dock slot when the dock shows [count] icons: exactly the grid's columns when the counts match. */
    fun dockSlot(count: Int): Int {
        val slots = max(count.coerceAtLeast(1), min(cols, dockMax))
        return if (slots == cols) cellW else (gridW / slots).coerceAtLeast(1)
    }

    init {
        val dockOn = if (spec.dockEnabled) 1 else 0
        // Height shared by the grid and the dock's icons
        val room = (height - areaTop - dockBottomMargin - indicatorBlock - dockOn * 2 * dockPadV).coerceAtLeast(rows + dockOn)
        fun biggestIcon(label: Int, air: Int) = (room - rows * (label + air)) / (rows + dockOn)

        val air = dp(MIN_AIR_DP)
        var labelPx = wantedLabelPx
        var labels = spec.showLabels
        var icon = min(wantedIcon, biggestIcon(if (labels) labelGap + labelHeight(labelPx) else 0, air))
        if (icon < minIcon && labels) {
            // Icons are as small as they may get: make the names smaller next
            val left = (room - dockOn * minIcon) / rows - minIcon - air - labelGap
            labelPx = min(wantedLabelPx, ((left - 0.5f) / LABEL_LINE).coerceAtLeast(0f))
            if (labelPx >= MIN_LABEL_DP * d) icon = minIcon else labels = false
        }
        if (!labels) {
            labelPx = wantedLabelPx
            icon = min(wantedIcon, biggestIcon(0, air))
            if (icon < minIcon) icon = min(minIcon, biggestIcon(0, dp(2)))
        }
        icon = icon.coerceIn(1, cellW)
        // Same parity as the cell: icons land on whole pixels and stay sharp
        if ((cellW - icon) % 2 != 0 && icon > 1) icon -= 1

        iconSize = icon
        showLabels = labels
        labelTextPx = labelPx
        dockIconSize = min(icon, dockSlot(dockMax) - dp(6)).coerceAtLeast(1)
        tight = icon < min(wantedIcon * 0.78f, 44f * d) || labels != spec.showLabels || labelPx < wantedLabelPx * 0.9f
    }

    val labelHeight: Int get() = labelHeight(labelTextPx)
    /** Gap plus name, or 0 when names are off. */
    val labelBlock: Int = if (showLabels) labelGap + labelHeight(labelTextPx) else 0
    val contentHeight: Int get() = iconSize + labelBlock

    // ---------------------------------------------------------------- rows, page dots, dock

    val dockHeight = dockIconSize + 2 * dockPadV
    val dockTop = (if (spec.dockEnabled) height - dockBottomMargin - dockHeight else height - dockBottomMargin).coerceAtLeast(0)
    /** The page dots sit exactly between the grid and the dock. */
    val indicatorTop = (dockTop - indicatorGap - indicatorHeight).coerceAtLeast(0)
    val gridBottom = (indicatorTop - indicatorGap).coerceAtLeast(areaTop + rows)
    val cellH: Int = ((gridBottom - areaTop) / rows).coerceAtLeast(1)
    val gridTop: Int = areaTop + (gridBottom - areaTop - cellH * rows).coerceAtLeast(0) / 2

    val iconLeftPad: Int get() = (cellW - iconSize) / 2
    /** Top padding of an icon inside its cell. */
    val iconTopPad: Int get() = ((cellH - contentHeight) / 2).coerceAtLeast(0)

    /** Dock panel: in line with the grid, never past the screen's edge and always around its icons. */
    val dockLeft: Int = run {
        val firstIcon = gridLeft + (gridW - dockMax * dockSlot(dockMax)) / 2 + (dockSlot(dockMax) - dockIconSize) / 2
        max(min(max(safeLeft + dp(10), gridLeft - dp(6)), min(firstIcon, gridLeft + iconLeftPad) - dp(6)), safeLeft + min(dp(2), safeWidth / 20))
    }
    val dockRight: Int = safeLeft + safeRight - dockLeft

    fun dockStart(count: Int): Int = gridLeft + (gridW - count * dockSlot(count)) / 2

    /** The edit bar (Widget, Done) ends where the icons begin. */
    val editBarTop = max(dp(3), gridTop - dp(36))

    // ---------------------------------------------------------------- rectangles

    fun cell(c: Int, r: Int): Box = Box(gridLeft + c * cellW, gridTop + r * cellH, gridLeft + (c + 1) * cellW, gridTop + (r + 1) * cellH)

    fun icon(c: Int, r: Int): Box {
        val b = cell(c, r)
        return Box(b.left + iconLeftPad, b.top + iconTopPad, b.left + iconLeftPad + iconSize, b.top + iconTopPad + iconSize)
    }

    fun label(c: Int, r: Int): Box? {
        if (!showLabels) return null
        val b = cell(c, r); val i = icon(c, r)
        return Box(b.left + dp(2), i.bottom + labelGap, b.right - dp(2), i.bottom + labelGap + labelHeight)
    }

    /** A widget's own rectangle inside its block of cells: it lines up with the icons around it. */
    fun widgetInset(sx: Int, sy: Int): Box =
        Box(iconLeftPad, iconTopPad, sx * cellW - iconLeftPad, max(iconTopPad + 1, (sy - 1) * cellH + iconTopPad + iconSize))

    fun widget(c: Int, r: Int, sx: Int, sy: Int): Box {
        val b = cell(c, r); val i = widgetInset(sx, sy)
        return Box(b.left + i.left, b.top + i.top, b.left + i.right, b.top + i.bottom)
    }

    val dock: Box get() = Box(dockLeft, dockTop, dockRight, dockTop + if (spec.dockEnabled) dockHeight else 0)

    fun dockCell(i: Int, count: Int): Box {
        val s = dockSlot(count); val x = dockStart(count) + i * s
        return Box(x, dockTop, x + s, dockTop + dockHeight)
    }

    fun dockIcon(i: Int, count: Int): Box {
        val b = dockCell(i, count)
        val x = b.left + (b.width - dockIconSize) / 2
        return Box(x, b.top + dockPadV, x + dockIconSize, b.top + dockPadV + dockIconSize)
    }

    val indicator: Box get() = Box(safeLeft, indicatorTop, safeRight, indicatorTop + indicatorHeight)

    /** Rows that would sit comfortably here (the chosen number when it already does). */
    fun comfortableRows(): Int {
        if (!tight) return rows
        for (r in rows - 1 downTo 4) if (!GridMath(spec.copy(rows = r)).tight) return r
        return min(rows, 4)
    }

    companion object {
        const val MIN_ICON_DP = 32
        const val MIN_LABEL_DP = 9
        private const val MIN_AIR_DP = 6
        const val MAX_SIDE_DP = 40
        const val MAX_GAP_DP = 40
        /** Height of one line of text, as a share of its size (covers fonts taller than Roboto). */
        const val LABEL_LINE = 1.4f
        fun labelHeight(textPx: Float): Int = (textPx * LABEL_LINE).roundToInt()
    }
}

/** Picks and checks grids for a screen. */
object GridFit {
    data class Choice(val cols: Int, val rows: Int, val iconPercent: Int, val labelMode: String)

    val STANDARD = listOf(4 to 4, 4 to 5, 4 to 6, 4 to 7, 5 to 6, 5 to 7)
    /** Behind the "Larger Grids" switch, and only where they fit. */
    val LARGE = listOf(5 to 8, 6 to 7, 6 to 8)

    private fun with(s: GridSpec, g: Pair<Int, Int>) = s.copy(cols = g.first, rows = g.second)

    /** True when icons, names and touch areas are all a comfortable size. */
    fun fits(s: GridSpec, g: Pair<Int, Int>): Boolean {
        val m = GridMath(with(s, g))
        return !m.tight && m.cellW >= 48 * s.density && m.cellH >= 48 * s.density && m.iconSize >= 34 * s.density
    }

    fun largeGrids(s: GridSpec): List<Pair<Int, Int>> = LARGE.filter { fits(s, it) }

    /** Grids offered in Settings; the one in use is always among them. */
    fun offered(s: GridSpec, large: Boolean): List<Pair<Int, Int>> {
        val out = (STANDARD + if (large) largeGrids(s) else emptyList()).toMutableList()
        val cur = s.cols to s.rows
        if (cur !in out) out += cur
        return out.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /** The grid, icon size and name size that suit this screen best. */
    fun recommend(s: GridSpec): Choice {
        val wide = (s.width - s.insetLeft - s.insetRight) / s.density
        val cols = when { wide >= 580f -> 6; wide >= 440f -> 5; else -> 4 }
        // Big screens have room for bigger icons
        val icon = when { wide >= 580f -> 115; wide >= 440f -> 105; else -> 100 }
        var base = s.copy(cols = cols, iconPercent = icon, sideMarginDp = GridSpec.AUTO, dockGapDp = 0)
        val label = run {
            val probe = GridMath(base.copy(rows = 4, labelMode = "default"))
            // A ten-letter name should still fit under its icon
            fun ok(mode: String) = GridMath(probe.spec.copy(labelMode = mode)).labelTextPx * 5.2f <= probe.cellW
            // Do not undo a choice of larger system text. Long names can ellipsize in the cell.
            when { wide >= 580f && ok("large") -> "large"; s.fontScale > 1f || ok("default") -> "default"; else -> "small" }
        }
        base = base.copy(labelMode = label)
        val most = if (cols >= 5) 8 else 7
        // As many rows as leave good space between them; at least five where they still fit
        val rows = (most downTo 4).firstOrNull { r ->
            val m = GridMath(base.copy(rows = r))
            val breathing = m.cellH - m.contentHeight
            !m.tight && breathing >= 16 * s.density && m.cellH >= m.cellW * 1.08f
        } ?: 4
        val min5 = if (rows < 5 && !GridMath(base.copy(rows = 5)).tight) 5 else rows
        return Choice(cols, min5, icon, label)
    }

    /** How far apart two choices are (for tests and for "already using it"). */
    fun same(a: Choice, b: Choice) = a.cols == b.cols && a.rows == b.rows && abs(a.iconPercent - b.iconPercent) < 1 && a.labelMode == b.labelMode
}
