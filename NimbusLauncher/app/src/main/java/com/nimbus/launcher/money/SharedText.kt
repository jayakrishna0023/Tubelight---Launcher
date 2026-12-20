package com.nimbus.launcher.money

/**
 * Reads text another app shared. It's untrusted: it only ever prefills the sheet, and anything that
 * isn't clearly one amount or one UPI ID is left out rather than guessed.
 */
object SharedText {
    internal const val MAX_INPUT = 4000

    class Result(val amountPaise: Long?, val upiId: String?, val payee: String, val note: String) {
        val isEmpty get() = amountPaise == null && upiId == null && note.isEmpty()
    }

    /** One line of plain text: no control, direction-changing or invisible characters, at most [max] long. */
    fun clean(s: String, max: Int): String {
        val sb = StringBuilder()
        var space = false
        var i = 0
        val src = if (s.length > MAX_INPUT) s.substring(0, MAX_INPUT) else s
        while (i < src.length) {
            val cp = src.codePointAt(i)
            i += Character.charCount(cp)
            val type = Character.getType(cp)
            if (cp == 0x200C || cp == 0x200D) { // joiners: Indian scripts and emoji need them
                if (sb.isNotEmpty() && !space && sb.length < max) sb.appendCodePoint(cp)
                continue
            }
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) { space = sb.isNotEmpty(); continue }
            if (type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() || type == Character.SURROGATE.toInt() ||
                type == Character.PRIVATE_USE.toInt() || type == Character.UNASSIGNED.toInt()) continue
            if (sb.length + (if (space) 1 else 0) + Character.charCount(cp) > max) break
            if (space) { sb.append(' '); space = false }
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    fun parse(raw: String?): Result {
        val empty = Result(null, null, "", "")
        val text = raw?.takeIf { it.length <= MAX_INPUT } ?: return empty
        if ("upi://" in text.lowercase()) return link(text.trim()) ?: empty
        // Do not silently join digits or alter a recipient when stripping controls.
        if (text.any { Character.getType(it) == Character.FORMAT.toInt() ||
                Character.isISOControl(it) && !Character.isWhitespace(it) }) return empty
        val line = clean(text, MAX_INPUT)
        val id = upiId(line)
        val amount = amount(line)
        return Result(amount, id, "", "")
    }

    private val LINK = Regex("upi://pay/?\\?([^\\s\"'<>]+)", RegexOption.IGNORE_CASE)

    private fun link(text: String): Result? {
        val query = LINK.matchEntire(text)?.groupValues?.get(1) ?: return null
        if ('#' in query || query.contains("upi://", true)) return null
        val q = HashMap<String, String>()
        for (part in query.split('&')) {
            val k = part.substringBefore('=').lowercase()
            if (k !in KEYS) continue
            val v = UpiLink.decode(part.substringAfter('=', "")) ?: return null
            // The same thing said twice is a trick: apps disagree on which one counts
            if (q.put(k, v) != null) return null
        }
        val id = q["pa"]?.trim()?.takeIf { UpiLink.validId(it) } ?: return null
        val rupees = q["cu"].isNullOrBlank() || q["cu"].equals("INR", true)
        if (!rupees) return null
        return Result(q["am"]?.let { Rupees.parse(it) }, id, clean(q["pn"] ?: "", Limits.WHO), clean(q["tn"] ?: "", Limits.NOTE))
    }

    private val KEYS = setOf("pa", "pn", "am", "cu", "tn")

    // Not inside a longer word, and not followed by ".com": that would be an e-mail address
    private val ID_IN_TEXT = Regex("(?<![A-Za-z0-9._%+@-])[A-Za-z0-9][A-Za-z0-9._-]{1,79}@[A-Za-z][A-Za-z0-9]{1,19}(?![A-Za-z0-9@_-]|\\.[A-Za-z0-9])")

    private fun upiId(line: String): String? = ID_IN_TEXT.findAll(line).map { it.value }.distinctBy { it.lowercase() }.take(2).toList().singleOrNull()

    private const val NUM = "([0-9][0-9,]*(?:\\.[0-9]+)?)"
    private const val NOT_MORE = "(?![0-9]|[.,][0-9]|\\s?(?:k|l|m|cr|lakhs?|lacs?|crores?|thousand|hundred|million|%)\\b|\\s?%)"
    private val BEFORE = Regex("(?:₹|(?<![A-Za-z])(?:rs|inr)(?![A-Za-z]))\\.?\\s{0,2}$NUM$NOT_MORE", RegexOption.IGNORE_CASE)
    private val AFTER = Regex("(?<![0-9.,A-Za-z₹])$NUM\\s?(?:/-|₹|(?:rupees|rs|inr)(?![A-Za-z]))", RegexOption.IGNORE_CASE)

    private fun amount(line: String): Long? {
        // Just a number: an amount, unless it's long enough to be a code or a phone number
        Rupees.parse(line)?.let { return if (it < 1_00_000_00L) it else null }
        val found = (BEFORE.findAll(line) + AFTER.findAll(line)).map { it.groupValues[1] }.distinct().take(20).toList()
        if (found.isEmpty()) return null
        // Two different amounts, or one we can't read: don't pick one for the user
        val values = found.map { Rupees.parse(it.trimEnd(',')) ?: return null }.distinct()
        return values.singleOrNull()
    }
}
