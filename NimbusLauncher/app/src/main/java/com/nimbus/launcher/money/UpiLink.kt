package com.nimbus.launcher.money

/** upi:// payment links: building them for the user's own payment app, and parsing shared fields. */
object UpiLink {
    // Strict on purpose: no dots after the @, so e-mail addresses never pass
    private val ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]{1,79}@[A-Za-z][A-Za-z0-9]{1,19}")

    fun validId(s: String) = ID.matches(s)

    const val NOTE_MAX = 50

    /** The name apps ask for. Falls back to the part before @, because some apps refuse a link without one. */
    fun build(id: String, name: String, amountPaise: Long, note: String): String {
        require(validId(id) && Rupees.valid(amountPaise))
        val pn = SharedText.clean(name, Limits.WHO).ifEmpty { id.substringBefore('@') }
        val tn = SharedText.clean(note, NOTE_MAX)
        // '@' may stay as it is in a query, and some apps don't decode %40. validId leaves nothing else to escape.
        return "upi://pay?pa=$id&pn=${encode(pn)}&am=${Rupees.plain(amountPaise)}&cu=INR" + if (tn.isEmpty()) "" else "&tn=${encode(tn)}"
    }

    /** Percent-encodes everything except letters, digits and - . _ ~ (UTF-8, spaces as %20). */
    fun encode(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val v = b.toInt() and 0xFF
            val ch = v.toChar()
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '.' || ch == '_' || ch == '~') sb.append(ch)
            else sb.append('%').append("0123456789ABCDEF"[v shr 4]).append("0123456789ABCDEF"[v and 15])
        }
        return sb.toString()
    }

    /** Null when the escapes are broken. */
    fun decode(s: String): String? {
        val out = java.io.ByteArrayOutputStream()
        val b = s.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i < b.size) {
            val ch = b[i].toInt().toChar()
            when (ch) {
                '%' -> {
                    if (i + 2 >= b.size) return null
                    val h = Character.digit(b[i + 1].toInt(), 16); val l = Character.digit(b[i + 2].toInt(), 16)
                    if (h < 0 || l < 0) return null
                    out.write(h * 16 + l); i += 3
                }
                '+' -> { out.write(' '.code); i++ }
                else -> { out.write(b[i].toInt()); i++ }
            }
        }
        return out.toString("UTF-8")
    }

}
