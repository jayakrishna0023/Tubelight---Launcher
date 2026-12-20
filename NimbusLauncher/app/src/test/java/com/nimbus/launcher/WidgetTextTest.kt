package com.nimbus.launcher

import android.view.HapticFeedbackConstants
import com.nimbus.launcher.ui.widgets.AgendaText
import com.nimbus.launcher.ui.widgets.ClockLayout
import com.nimbus.launcher.ui.widgets.ClockText
import com.nimbus.launcher.util.Haptics
import com.nimbus.launcher.util.TypeChoice
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class WidgetTextTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun t(d: Int, h: Int, m: Int, s: Int = 0) = LocalDateTime.of(2026, 12, d, h, m, s).atZone(zone).toInstant().toEpochMilli()
    private fun write(pattern: String) = { x: Long -> Instant.ofEpochMilli(x).atZone(zone).format(DateTimeFormatter.ofPattern(pattern, Locale.US)) }
    private fun say(now: Long, start: Long, end: Long = start + 3_600_000L) = AgendaText.at(now, start, end, zone, write("h:mm a"), write("EEE")).full

    @Test fun countdown() {
        assertEquals("In 19 h 35 min · 9:44 PM", say(t(9, 2, 9), t(9, 21, 44)))
        assertEquals("In 35 min · 9:44 PM", say(t(9, 21, 9), t(9, 21, 44)))
        assertEquals("In 2 h · 9:44 PM", say(t(9, 19, 44), t(9, 21, 44)))
        assertEquals("In 1 min · 9:44 PM", say(t(9, 21, 43, 50), t(9, 21, 44)))
        assertEquals("In 1 h · 9:44 PM", say(t(9, 20, 44, 20), t(9, 21, 44)))
        assertEquals("In 23 h 59 min · 9:44 PM", say(t(8, 21, 45), t(9, 21, 44)))
        assertEquals("In 1 day · Wed 9:44 PM", say(t(8, 21, 44), t(9, 21, 44)))
        assertEquals("In 2 days · Fri 9:44 AM", say(t(9, 2, 9), t(11, 9, 44)))
    }

    @Test fun runningEvents() {
        assertEquals("Now · until 10:30 PM", say(t(9, 21, 44), t(9, 21, 44), t(9, 22, 30)))
        assertEquals("Now · until 1:00 AM", say(t(9, 23, 0), t(9, 22, 0), t(10, 1, 0)))
        assertEquals("Now · until Sat 1:00 AM", say(t(9, 23, 0), t(9, 22, 0), t(12, 1, 0)))
    }

    @Test fun titlesFromOtherAppsAreCleaned() {
        assertEquals("Dinner with Asha", AgendaText.title(" Dinner\nwith\u202E  Asha\u0000 "))
        assertEquals("Event", AgendaText.title(null))
        assertEquals("Event", AgendaText.title("\n\t"))
        assertEquals(120, AgendaText.title("x".repeat(5000)).length)
    }

    @Test fun clockDigits() {
        assertEquals("0944", ClockText.digits(9, 44, false))
        assertEquals("0944", ClockText.digits(21, 44, false))
        assertEquals("2144", ClockText.digits(21, 44, true))
        assertEquals("1205", ClockText.digits(0, 5, false))
        assertEquals("0005", ClockText.digits(0, 5, true))
        assertEquals("9", ClockText.hour("0944", false))
        assertEquals("09", ClockText.hour("0944", true))
        assertEquals("12", ClockText.hour("1205", false))
        assertEquals("00", ClockText.hour("0005", true))
    }

    @Test fun clockInWords() {
        assertEquals("twelve o'clock", ClockText.inWords(0, 0))
        assertEquals("ten past four", ClockText.inWords(16, 10))
        assertEquals("quarter to nine", ClockText.inWords(8, 45))
        assertEquals("half past eleven", ClockText.inWords(23, 30))
        assertEquals("twenty-five to twelve", ClockText.inWords(23, 35))
    }

    @Test fun bigDigitsStayInside() {
        // Widget sizes in dp at two densities, with and without a date line
        for (px in listOf(1f, 3f)) for ((w, h) in listOf(303f to 57f, 140f to 154f, 303f to 154f, 140f to 251f, 303f to 251f)) for (date in listOf(0f, 15f, 34f)) {
            val cap = 0.71f; val adv = 0.56f; val pad = 8f * px
            val s = ClockLayout.stack(w * px, h * px, pad, pad, cap, adv, 0.12f, date * px, 6f * px)
            val digit = s.size * cap
            assertTrue(s.hourBase - digit >= pad - 0.5f || digit <= 1f)
            assertTrue(s.minuteBase - digit > s.hourBase)
            assertTrue(digit <= 1f || (if (date > 0) s.below + date * px else s.minuteBase) <= h * px - pad + 0.5f)
            assertTrue(2 * adv * s.size <= w * px - 2 * pad + 0.5f)
            val l = ClockLayout.line(w * px, h * px, pad, pad, cap, 2.6f, 1f, date * px, 4f * px)
            assertTrue(2.6f * l.size <= w * px - 2 * pad + 0.5f)
            assertTrue(l.base - l.size * cap >= pad - 0.5f || l.size * cap <= 1f)
        }
    }

    @Test fun typefaceFallback() {
        val phone = setOf("serif", "monospace", "cursive", "coming-soon")
        assertEquals("serif", TypeChoice.pick("serif") { it in phone })
        assertEquals("coming-soon", TypeChoice.pick("casual") { it in phone })
        assertEquals("cursive", TypeChoice.pick("handwritten") { it in phone })
        assertNull(TypeChoice.pick("smallcaps") { it in phone })
        assertNull(TypeChoice.pick("light") { true })
        assertTrue(TypeChoice.weight("light", 400) < 400)
        assertEquals(500, TypeChoice.weight("medium", 400))
        assertEquals(700, TypeChoice.weight("medium", 700))
        assertEquals(600, TypeChoice.weight("serif", 600))
        assertEquals(TypeChoice.ALL.size, TypeChoice.ALL.map { it.first }.toSet().size)
    }

    @Test fun thinFontFallback() {
        // Real thin weights: the first one
        assertEquals(0, TypeChoice.pickThin(listOf(50f, 40f, 70f, 70f), 100f))
        // Weight 200 looks like the regular font, but the named family is thin
        assertEquals(1, TypeChoice.pickThin(listOf(100f, 45f, 70f, 70f), 100f))
        // Only slightly lighter fonts: the lightest
        assertEquals(2, TypeChoice.pickThin(listOf(100f, 100f, 88f, 92f), 100f))
        // Nothing could be measured
        assertEquals(0, TypeChoice.pickThin(listOf(0f, 0f), 0f))
    }

    @Test fun hapticStrength() {
        val tick = HapticFeedbackConstants.CLOCK_TICK
        val long = HapticFeedbackConstants.LONG_PRESS
        assertNull(Haptics.kind(tick, "off"))
        assertNull(Haptics.kind(long, "off"))
        assertEquals(tick, Haptics.kind(tick, "normal"))
        assertEquals(long, Haptics.kind(long, "normal"))
        assertNotEquals(long, Haptics.kind(long, "light"))
        assertNotEquals(tick, Haptics.kind(tick, "strong"))
        assertEquals(tick, Haptics.kind(tick, "something else"))
    }
}
