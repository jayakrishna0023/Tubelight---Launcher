package com.nimbus.launcher.money

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Totals over the log. Days are calendar days in [ZoneId] (the phone's own); only confirmed entries count. */
object MoneyMath {
    class Share(val purpose: String, val paise: Long, /** Of everything spent, 0..1. */ val fraction: Float)

    class Month(
        val month: YearMonth,
        val spent: Long,
        val received: Long,
        /** Spent per day, index 0 = the 1st. */
        val days: LongArray,
        /** Biggest first. */
        val purposes: List<Share>
    )

    fun day(time: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

    private fun start(d: LocalDate, zone: ZoneId) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Entries from the start of [from] up to, not including, the start of [until]. */
    fun between(entries: List<MoneyEntry>, from: LocalDate, until: LocalDate, zone: ZoneId): List<MoneyEntry> {
        val a = start(from, zone); val b = start(until, zone)
        return entries.filter { it.time in a until b }
    }

    fun inMonth(entries: List<MoneyEntry>, m: YearMonth, zone: ZoneId) = between(entries, m.atDay(1), m.plusMonths(1).atDay(1), zone)

    fun spent(entries: List<MoneyEntry>) = entries.sumOf { if (it.waiting || it.received) 0L else it.amountPaise }
    fun received(entries: List<MoneyEntry>) = entries.sumOf { if (it.waiting || !it.received) 0L else it.amountPaise }

    fun spentOn(entries: List<MoneyEntry>, d: LocalDate, zone: ZoneId) = spent(between(entries, d, d.plusDays(1), zone))

    fun weekStart(d: LocalDate, first: DayOfWeek): LocalDate = d.with(TemporalAdjusters.previousOrSame(first))

    fun spentInWeek(entries: List<MoneyEntry>, d: LocalDate, first: DayOfWeek, zone: ZoneId): Long {
        val a = weekStart(d, first)
        return spent(between(entries, a, a.plusDays(7), zone))
    }

    fun month(entries: List<MoneyEntry>, m: YearMonth, zone: ZoneId): Month {
        val list = inMonth(entries, m, zone)
        val days = LongArray(m.lengthOfMonth())
        val by = HashMap<String, Long>()
        for (e in list) if (!e.waiting && !e.received) {
            days[day(e.time, zone).dayOfMonth - 1] += e.amountPaise
            by[e.purpose] = (by[e.purpose] ?: 0L) + e.amountPaise
        }
        val spent = spent(list)
        val shares = by.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .map { Share(it.key, it.value, it.value.toFloat() / spent) }
        return Month(m, spent, received(list), days, shares)
    }

    /** Moves [time] to [date] at the same time of day, never into the future. */
    fun withDate(time: Long, date: LocalDate, zone: ZoneId, now: Long): Long =
        minOf(Instant.ofEpochMilli(time).atZone(zone).toLocalTime().atDate(date).atZone(zone).toInstant().toEpochMilli(), now)

    /** The purposes used in [entries], most used first. */
    fun purposes(entries: List<MoneyEntry>, max: Int = 12): List<String> =
        entries.groupingBy { it.purpose }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(max).map { it.key }

    /** Whole percents that never claim 0% for something or 100% for less than everything. */
    fun percent(part: Long, whole: Long): String {
        if (whole <= 0 || part <= 0) return "0%"
        if (part >= whole) return "100%"
        val p = (part.toDouble() * 100 / whole + 0.5).toInt()
        return if (p < 1) "<1%" else if (p > 99) ">99%" else "$p%"
    }

    class Filter(val query: String = "", val received: Boolean? = null, val purpose: String? = null, val app: String? = null) {
        val active get() = query.isNotBlank() || received != null || purpose != null || app != null
    }

    fun filter(entries: List<MoneyEntry>, f: Filter): List<MoneyEntry> {
        if (!f.active) return entries
        val words = f.query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        return entries.filter { e ->
            (f.received == null || e.received == f.received) && (f.purpose == null || e.purpose == f.purpose) && (f.app == null || e.app == f.app) &&
                (words.isEmpty() || matches(e, words))
        }
    }

    private fun matches(e: MoneyEntry, words: List<String>): Boolean {
        val text = "${e.purpose} ${e.note} ${e.who} ${e.appName} ${Rupees.plain(e.amountPaise)} ${Rupees.format(e.amountPaise)}".lowercase()
        return words.all { it in text }
    }

}
