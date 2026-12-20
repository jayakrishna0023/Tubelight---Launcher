package com.nimbus.launcher.ui

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class HomeShakeTest {
    /** Feeds 50 readings a second and says whether anything opened. */
    private fun opens(level: ShakeLevel, seconds: Int = 20, reading: (Double) -> Triple<Double, Double, Double>): Boolean {
        val m = ShakeMotion(level.threshold)
        return (0 until seconds * 50).any { i ->
            val (x, y, z) = reading(i / 50.0)
            m.offer(i * 20L, x.toFloat(), y.toFloat(), z.toFloat())
        }
    }
    private fun wave(t: Double, hz: Double, size: Double) = size * sin(2 * PI * hz * t)

    @Test fun deliberateShakesOpenAtTheirLevel() {
        fun shake(size: Double) = { t: Double -> Triple(if (t < 1) 0.0 else wave(t, 3.0, size), 9.6, 2.0) }
        assertTrue(opens(ShakeLevel.LIGHT, 4, shake(12.0)))
        assertFalse(opens(ShakeLevel.NORMAL, 4, shake(11.0)))
        assertTrue(opens(ShakeLevel.NORMAL, 4, shake(16.0)))
        assertFalse(opens(ShakeLevel.FIRM, 4, shake(16.0)))
        assertTrue(opens(ShakeLevel.FIRM, 4, shake(22.0)))
    }

    @Test fun sameAtAnyAngle() {
        // Lying on its side: gravity is all on x
        assertTrue(opens(ShakeLevel.NORMAL, 4) { t -> Triple(9.8 + if (t < 1) 0.0 else wave(t, 3.0, 17.0), 0.0, 0.0) })
        assertFalse(opens(ShakeLevel.LIGHT, 4) { t -> Triple(9.8 + if (t < 1) 0.0 else wave(t, 3.0, 6.0), 0.0, 0.0) })
    }

    @Test fun walkingRunningTurningAndDropsDoNothing() {
        for (level in ShakeLevel.entries) {
            assertFalse("walking", opens(level) { t -> Triple(wave(t, 1.0, 3.5), 9.8 + wave(t, 2.0, 5.0), wave(t, 2.0, 3.0)) })
            assertFalse("running", opens(level) { t -> Triple(wave(t, 1.4, 10.0), 9.8 + 18 * abs(sin(2 * PI * 1.4 * t)), wave(t, 2.8, 14.0)) })
            assertFalse("turning it over", opens(level) { t -> Triple(wave(t, 0.5, 9.8), 4.0, 0.0) })
            assertFalse("one knock", opens(level) { t -> Triple(if (t in 2.0..2.06) 40.0 else 0.0, 9.8, 0.0) })
            assertFalse("lying still", opens(level) { Triple(0.0, 0.0, 9.8) })
        }
    }

    @Test fun unknownLevelIsNormal() {
        assertEquals(ShakeLevel.NORMAL, ShakeLevel.of(null))
        assertEquals(ShakeLevel.NORMAL, ShakeLevel.of("x"))
        assertEquals(ShakeLevel.FIRM, ShakeLevel.of("firm"))
        assertTrue(ShakeLevel.entries.zipWithNext().all { (a, b) -> a.threshold < b.threshold })
    }
}
