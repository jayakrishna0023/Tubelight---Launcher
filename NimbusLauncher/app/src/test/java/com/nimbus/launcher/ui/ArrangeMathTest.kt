package com.nimbus.launcher.ui

import org.junit.Assert.*
import org.junit.Test

/** Arrange mode on real screen sizes: bars, grid, page dots and dock never overlap, and icons can still be picked up. */
class ArrangeMathTest {
    private fun screen(name: String, w: Int, h: Int, d: Float, t: Int, b: Int, l: Int = 0, r: Int = 0) = name to GridSpec(w, h, d, 1f, t, b, l, r)

    private val phones = listOf(
        screen("480x800 hdpi", 480, 800, 1.5f, 36, 72),
        screen("720x1280 with buttons", 720, 1280, 2f, 48, 96),
        screen("720x1600", 720, 1600, 2f, 64, 96),
        screen("1080x1920", 1080, 1920, 3f, 72, 144),
        screen("narzo 50 Pro, gestures", 1080, 2400, 3f, 106, 72),
        screen("narzo 50 Pro, buttons", 1080, 2400, 3f, 106, 144),
        screen("Pixel", 1080, 2340, 2.625f, 92, 63),
        screen("no bottom inset", 1080, 2520, 2.625f, 110, 0),
        screen("1440x3200", 1440, 3200, 3.5f, 120, 168),
        screen("unfolded", 1812, 2176, 2.625f, 100, 80, 48, 26)
    )

    @Test fun barsAndHomeNeverOverlap() {
        for ((name, base) in phones) for ((c, r) in GridFit.STANDARD) for (dock in listOf(true, false)) for (font in listOf(1f, 2f)) {
            val rest = base.copy(cols = c, rows = r, dockEnabled = dock, fontScale = font)
            val m = GridMath(ArrangeMath.spec(rest))
            val top = ArrangeMath.top(rest); val bottom = ArrangeMath.bottom(rest)
            val what = "$name $c x $r dock=$dock font=$font"
            assertTrue(what, top.top >= rest.insetTop && bottom.bottom <= rest.height - rest.insetBottom)
            assertTrue(what, top.left >= rest.insetLeft && bottom.right <= rest.width - rest.insetRight)
            assertTrue(what, top.height >= 44 * rest.density - 1 && bottom.height >= 66 * rest.density - 1)
            assertTrue("$what top bar over icons", top.bottom <= m.gridTop)
            assertTrue("$what grid over dots", m.gridTop + m.cellH * m.rows <= m.indicatorTop)
            assertTrue("$what dots over dock", m.indicatorTop + m.indicatorHeight <= m.dockTop)
            assertTrue("$what dock over the buttons", m.dock.bottom <= bottom.top)
            assertEquals("$what same columns", GridMath(rest).cellW, m.cellW)
        }
    }

    @Test fun iconsStayBigEnoughToDrag() {
        for ((name, base) in phones) {
            val rest = GridFit.recommend(base).let { base.copy(cols = it.cols, rows = it.rows, iconPercent = it.iconPercent, labelMode = it.labelMode) }
            val m = GridMath(ArrangeMath.spec(rest))
            val d = rest.density
            println("$name ${rest.cols}x${rest.rows}: icon ${(GridMath(rest).iconSize / d).toInt()} -> ${(m.iconSize / d).toInt()}dp, cell ${(m.cellH / d).toInt()}dp, dock top ${(m.dockTop / d).toInt()}dp of ${(rest.height / d).toInt()}")
            assertTrue("$name icon ${m.iconSize / d}dp", m.iconSize >= 32 * d - 1)
            assertTrue("$name cell ${m.cellH / d}dp", m.cellH >= 44 * d)
        }
    }
}
