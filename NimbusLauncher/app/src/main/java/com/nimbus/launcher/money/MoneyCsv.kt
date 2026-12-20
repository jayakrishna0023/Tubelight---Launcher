package com.nimbus.launcher.money

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The log as a spreadsheet file (RFC 4180: commas, CRLF, quotes doubled). Names and notes can come from other
 * apps, so a cell that a spreadsheet could run as a formula is turned into plain text.
 */
object MoneyCsv {
    private val DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val HEADER = listOf("Date", "Time", "Type", "Amount (INR)", "Purpose", "Paid to or from", "Note", "App", "Status", "Added")

    /** What spreadsheets read as the start of a formula, with the full-width forms some of them also accept. */
    private const val FORMULA = "=+-@|%\uFF1D\uFF0B\uFF0D\uFF20\u2212"

    fun write(entries: List<MoneyEntry>, zone: ZoneId): String {
        // The mark at the start tells Excel the file is UTF-8
        val sb = StringBuilder("\uFEFF")
        HEADER.joinTo(sb, ",", postfix = "\r\n") { cell(it) }
        for (e in entries) {
            val at = Instant.ofEpochMilli(e.time).atZone(zone)
            listOf(
                DAY.format(at), CLOCK.format(at), if (e.received) "Received" else "Spent", Rupees.plain(e.amountPaise),
                cell(e.purpose), cell(e.who), cell(e.note), cell(e.appName),
                if (e.waiting) "Pending" else "Confirmed", if (e.auto) "Automatically" else "By you"
            ).joinTo(sb, ",", postfix = "\r\n")
        }
        return sb.toString()
    }

    /** One quoted cell of text. */
    fun cell(s: String): String {
        val flat = s.map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }.joinToString("")
        // Spreadsheets skip spaces and invisible characters before looking at the first one
        val first = flat.firstOrNull { !it.isWhitespace() && !Character.isSpaceChar(it) && Character.getType(it) != Character.FORMAT.toInt() }
        val safe = if (first != null && first in FORMULA) "'$flat" else flat
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
