package com.nimbus.launcher.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Window sizes in px, with representative densities, cutouts and navigation styles. */
class GridMathTest {
    private fun screen(w: Int, h: Int, d: Float, t: Int, b: Int, l: Int = 0, r: Int = 0) =
        GridSpec(w, h, d, 1f, t, b, l, r)

    private val windows = listOf(
        screen(480, 800, 1.5f, 36, 72),
        screen(540, 960, 1.5f, 45, 72),
        screen(720, 1280, 2f, 48, 96),
        screen(720, 1440, 2f, 64, 0),
        screen(720, 1520, 2f, 89, 48),
        screen(720, 1600, 2f, 64, 96),
        screen(828, 1792, 2.25f, 84, 72),
        screen(904, 2316, 2.75f, 95, 54, 22),
        screen(1080, 1920, 3f, 72, 144),
        screen(1080, 2160, 2.75f, 80, 132),
        screen(1080, 2340, 2.625f, 92, 63),
        screen(1080, 2400, 3f, 106, 72),
        screen(1080, 2412, 2.75f, 115, 72, 0, 48),
        screen(1080, 2520, 2.625f, 110, 0),
        screen(1220, 2712, 3.25f, 116, 80),
        screen(1344, 2992, 3.5f, 128, 80, 56),
        screen(1440, 3040, 4f, 164, 120),
        screen(1440, 3200, 3.5f, 120, 168),
        screen(1768, 2208, 2.625f, 84, 84),
        screen(1812, 2176, 2.625f, 100, 80, 48, 26),
        screen(1600, 2560, 2f, 60, 120),
        screen(2400, 1080, 3f, 72, 72, 112)
    )

    private fun verify(spec: GridSpec) {
        val m = GridMath(spec)
        val safe = Box(spec.insetLeft, spec.insetTop, spec.width - spec.insetRight, spec.height - spec.insetBottom)
        fun check(ok: Boolean, reason: String) {
            if (!ok) fail("$reason for $spec")
        }
        val grid = Box(m.gridLeft, m.gridTop, m.gridRight, m.gridTop + m.cellH * m.rows)
        check(safe.contains(grid), "Grid exceeds safe area")
        check(abs(grid.left - safe.left - (safe.right - grid.right)) <= 1, "Unbalanced margins")
        check(m.notchTop + m.notchHeight <= grid.top, "Notch covers icons")
        check(grid.bottom <= m.indicator.top && safe.contains(m.indicator), "Indicator overlaps")
        for (r in 0 until m.rows) for (c in 0 until m.cols) {
            val cell = m.cell(c, r)
            val icon = m.icon(c, r)
            check(grid.contains(cell) && cell.contains(icon) && icon.width > 0, "Icon exceeds cell")
            m.label(c, r)?.let { check(cell.contains(it) && !icon.overlaps(it) && it.width > 0, "Label overlaps") }
            if (c + 2 <= m.cols && r + 2 <= m.rows) {
                val widget = m.widget(c, r, 2, 2)
                val last = m.icon(c + 1, r + 1)
                check(widget == Box(icon.left, icon.top, last.right, last.bottom), "Widget misaligned")
            }
        }
        if (!spec.dockEnabled) return
        check(safe.contains(m.dock) && m.indicator.bottom <= m.dock.top, "Dock overlaps")
        for (n in 1..m.dockMax) for (i in 0 until n) {
            val dockIcon = m.dockIcon(i, n)
            check(m.dock.contains(dockIcon) && m.dockCell(i, n).contains(dockIcon), "Dock icon exceeds slot")
            if (n == m.cols) check(m.dockCell(i, n).left == m.cell(i, 0).left, "Dock column mismatch")
        }
    }

    @Test fun layoutStaysInsideInsets() {
        for (window in windows) for ((cols, rows) in GridFit.STANDARD + GridFit.LARGE) {
            for (font in listOf(.85f, 1f, 1.5f, 2f)) {
                val s = window.copy(cols = cols, rows = rows, fontScale = font)
                verify(s)
                verify(s.copy(showLabels = false, iconPercent = 80, notch = false))
                verify(s.copy(dockEnabled = false, sideMarginDp = 0, notch = false, labelMode = "large"))
                verify(s.copy(dockMax = 5, labelMode = "large", iconPercent = 120, sideMarginDp = 40, dockGapDp = 40))
            }
        }
    }

    @Test fun recommendedGridsRespectReadableLabelsAndTargets() {
        for (window in windows.filter { it.height > it.width }) for (font in listOf(1f, 1.5f, 2f)) {
            val s = window.copy(fontScale = font)
            val choice = GridFit.recommend(s)
            val selected = s.copy(rows = choice.rows, cols = choice.cols, labelMode = choice.labelMode, iconPercent = choice.iconPercent)
            verify(selected)
            val m = GridMath(selected)
            assertTrue("$selected", m.showLabels && m.cellW >= 48 * s.density && m.cellH >= 48 * s.density)
            assertTrue(selected.cols to selected.rows in GridFit.offered(selected, false))
            for (g in GridFit.largeGrids(s)) assertTrue(GridFit.fits(s, g))
        }
    }

    @Test fun malformedInsetsAndSettingsDoNotCrashLayout() {
        val m = GridMath(screen(0, 0, 0f, 800, 700, 600, 500).copy(rows = 0, cols = -1, dockMax = 0, iconPercent = -100))
        assertTrue(m.cellW > 0 && m.cellH > 0 && m.iconSize > 0)
    }
}
