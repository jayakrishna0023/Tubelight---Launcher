package com.nimbus.launcher.ui

import com.nimbus.launcher.ui.TwoFinger.Kind
import com.nimbus.launcher.ui.widgets.PinnedLayout
import org.junit.Assert.*
import org.junit.Test

class GestureHintTest {
    @Test fun armsOnceAndOnlyRunsWhileArmed() {
        val g = GestureArm(60f)
        assertFalse(g.update(30f))
        assertEquals(.5f, g.progress, .001f)
        assertFalse(g.fires(flick = false))
        assertTrue("one tick when it arms", g.update(61f))
        assertTrue(g.fires(false))
        assertFalse("no second tick", g.update(90f))
        assertEquals(1f, g.progress, 0f)
        // Fingers go back: nothing runs, not even with a quick release
        g.update(20f)
        assertFalse(g.armed)
        assertFalse(g.fires(false))
        assertFalse(g.fires(flick = true))
        // Out again: runs, still without a second tick
        assertFalse(g.update(70f))
        assertTrue(g.fires(false))
    }

    @Test fun aQuickFlickRunsWithoutReachingTheThreshold() {
        val g = GestureArm(60f)
        g.update(25f)
        assertTrue(g.fires(flick = true))
        assertFalse(GestureArm(60f).apply { update(0f) }.fires(false))
    }

    /** The rules for running a two-finger gesture, as they were before the hint. */
    private fun before(s: Float, dx: Float, dy: Float): Kind = when {
        s < .8f -> Kind.PINCH_IN
        s > 1.3f -> Kind.PINCH_OUT
        s !in .85f..1.18f -> Kind.NONE
        Math.abs(dx) > 72 && Math.abs(dx) > Math.abs(dy) * 1.4f -> if (dx < 0) Kind.LEFT else Kind.RIGHT
        Math.abs(dy) > 80 && Math.abs(dy) > Math.abs(dx) * 1.4f -> if (dy < 0) Kind.UP else Kind.DOWN
        else -> Kind.NONE
    }

    @Test fun twoFingersRunExactlyWhatTheyDidBefore() {
        var s = .5f
        while (s < 1.7f) {
            for (dx in -200..200 step 23) for (dy in -200..200 step 23) {
                val r = TwoFinger.read(s, dx.toFloat(), dy.toFloat())
                val runs = if (r.progress >= 1f) r.kind else Kind.NONE
                assertEquals("scale $s dx $dx dy $dy", before(s, dx.toFloat(), dy.toFloat()), runs)
            }
            s += .0313f
        }
    }

    @Test fun everyActionOfAGestureHasAGlyph() {
        for (a in listOf("notifications", "notifcenter", "edit", "paylog", "unknown")) assertNotNull(GestureHintView.glyphFor(a))
    }

    @Test fun pinnedIconsStayInsideAndFollowTheAlignment() {
        for (n in 1..8) for ((w, h) in listOf(150f to 150f, 320f to 150f, 320f to 60f, 320f to 330f)) for (align in listOf("left", "center", "right")) {
            val s = PinnedLayout.icons(w, h, n, 48f, align)
            assertTrue(s.isNotEmpty() && s.size <= n)
            for ((i, a) in s.withIndex()) {
                assertTrue("$n in $w x $h $align", a.left >= -.01f && a.top >= -.01f && a.right <= w + .01f && a.bottom <= h + .01f)
                assertTrue(a.right - a.left >= 47.9f)
                for (b in s.drop(i + 1)) assertFalse(a.left < b.right - .01f && b.left < a.right - .01f && a.top < b.bottom - .01f && b.top < a.bottom - .01f)
            }
            if (align == "right") assertEquals(w, s.last().right, .01f)
            if (align == "left") assertEquals(0f, s.first().left, .01f)
        }
        assertEquals(1, PinnedLayout.lines(20f, 8, 44f))
        assertEquals(3, PinnedLayout.lines(400f, 3, 44f))
    }
}
