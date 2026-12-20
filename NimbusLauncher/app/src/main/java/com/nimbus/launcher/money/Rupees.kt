package com.nimbus.launcher.money

/** Rupee amounts as whole paise: typing, reading and showing them. No floating point anywhere. */
object Rupees {
    /** The most one entry can hold: ₹10,00,000. */
    const val MAX = 10_00_000_00L

    fun valid(paise: Long) = paise in 1..MAX

    /** 123456789 -> "12,34,56,789" (Indian grouping: the last three digits, then pairs). */
    fun group(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val sb = StringBuilder()
        head.forEachIndexed { i, ch ->
            if (i > 0 && (head.length - i) % 2 == 0) sb.append(',')
            sb.append(ch)
        }
        return sb.append(',').append(digits.takeLast(3)).toString()
    }

    /** "₹2,50,000" or "₹250.50"; paise show only when there are any. */
    fun format(paise: Long): String {
        val neg = paise < 0
        // Work on the digits so Long.MIN_VALUE can't overflow
        val s = paise.toString().removePrefix("-").padStart(3, '0')
        val p = s.takeLast(2)
        return (if (neg) "-" else "") + "₹" + group(s.dropLast(2)) + if (p == "00") "" else ".$p"
    }


    /** "250.00": plain digits, two decimals. For UPI links. */
    fun plain(paise: Long): String {
        require(paise >= 0)
        val s = paise.toString().padStart(3, '0')
        return s.dropLast(2) + "." + s.takeLast(2)
    }

    private val PLAIN = Regex("(\\d{1,9})(?:\\.(\\d{1,2}))?")
    private val GROUPED = Regex("\\d{1,3}(?:,\\d{2,3})*,\\d{3}")

    /** Reads "250", "1,250.5", "2,50,000.00". Null when it isn't clearly one amount from 1 paisa to [MAX]. */
    fun parse(text: String): Long? {
        if (text.length > 32) return null
        var t = text.trim()
        if (',' in t) {
            val whole = t.substringBefore('.')
            if (!GROUPED.matches(whole)) return null
            t = whole.replace(",", "") + t.substring(whole.length)
        }
        // On Android \d also matches digits of other scripts
        if (t.any { it !in '0'..'9' && it != '.' }) return null
        val m = PLAIN.matchEntire(t) ?: return null
        val paise = m.groupValues[1].toLong() * 100 + m.groupValues[2].padEnd(2, '0').toLong()
        return paise.takeIf { valid(it) }
    }
}
