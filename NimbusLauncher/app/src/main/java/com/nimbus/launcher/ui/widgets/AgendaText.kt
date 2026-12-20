package com.nimbus.launcher.ui.widgets

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Words for the Agenda widget. No Android types. */
object AgendaText {
    /** [lead] is how long until it starts ("In 19 h 35 min"), [at] the time ("9:44 PM"). */
    data class When(val lead: String, val at: String) { val full get() = "$lead · $at" }

    /** [clock] writes a time, [weekday] a short day name. */
    fun at(now: Long, start: Long, end: Long, zone: ZoneId, clock: (Long) -> String, weekday: (Long) -> String): When {
        fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        if (now >= start) return When("Now", "until " + (if (end - now >= DAY) weekday(end) + " " else "") + clock(end))
        // Rounded up, so it never says "0 min"
        val minutes = (start - now + 59_999L) / 60_000L
        if (minutes < 60) return When("In $minutes min", clock(start))
        if (minutes < 24 * 60) {
            val h = minutes / 60
            val m = minutes % 60
            return When("In $h h" + if (m > 0) " $m min" else "", clock(start))
        }
        val d = ChronoUnit.DAYS.between(day(now), day(start)).coerceAtLeast(1)
        return When(if (d == 1L) "In 1 day" else "In $d days", weekday(start) + " " + clock(start))
    }

    /** Titles come from other apps: one line, no control or direction characters, a sensible length. */
    fun title(s: String?, ifEmpty: String = "Event"): String {
        val clean = s.orEmpty().take(400)
            .map { if (it.isISOControl() || it in '\u2028'..'\u202E' || it in '\u2066'..'\u2069') ' ' else it }
            .joinToString("").replace(Regex("\\s+"), " ").trim()
        return clean.take(120).ifEmpty { ifEmpty }
    }

    private const val DAY = 86_400_000L
}
