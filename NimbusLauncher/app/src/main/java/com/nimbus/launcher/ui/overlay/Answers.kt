package com.nimbus.launcher.ui.overlay

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.random.Random

/**
 * Instant answers worked out on the phone (no internet), for questions like:
 * "15% of 2400", "200 + 18%", "what is 25% off 1999", "days until 25 dec", "age 2001",
 * "time in london", "today", "roll a dice", "flip a coin", "random 1-100", "tip 18% of 850".
 */
object Answers {
    class Answer(val value: String, val detail: String)

    private val CITIES = mapOf(
        "london" to "Europe/London", "uk" to "Europe/London", "new york" to "America/New_York", "nyc" to "America/New_York", "usa" to "America/New_York",
        "los angeles" to "America/Los_Angeles", "california" to "America/Los_Angeles", "san francisco" to "America/Los_Angeles", "chicago" to "America/Chicago",
        "dubai" to "Asia/Dubai", "uae" to "Asia/Dubai", "singapore" to "Asia/Singapore", "tokyo" to "Asia/Tokyo", "japan" to "Asia/Tokyo",
        "sydney" to "Australia/Sydney", "australia" to "Australia/Sydney", "paris" to "Europe/Paris", "germany" to "Europe/Berlin", "berlin" to "Europe/Berlin",
        "india" to "Asia/Kolkata", "chennai" to "Asia/Kolkata", "delhi" to "Asia/Kolkata", "mumbai" to "Asia/Kolkata", "bangalore" to "Asia/Kolkata",
        "hyderabad" to "Asia/Kolkata", "china" to "Asia/Shanghai", "beijing" to "Asia/Shanghai", "hong kong" to "Asia/Hong_Kong", "toronto" to "America/Toronto",
        "canada" to "America/Toronto", "moscow" to "Europe/Moscow", "riyadh" to "Asia/Riyadh", "saudi" to "Asia/Riyadh", "qatar" to "Asia/Qatar",
        "doha" to "Asia/Qatar", "kuwait" to "Asia/Kuwait", "malaysia" to "Asia/Kuala_Lumpur", "kuala lumpur" to "Asia/Kuala_Lumpur", "nepal" to "Asia/Kathmandu",
        "sri lanka" to "Asia/Colombo", "bangladesh" to "Asia/Dhaka", "pakistan" to "Asia/Karachi", "utc" to "UTC", "gmt" to "GMT"
    )
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun num(s: String) = s.replace(",", "").toDoubleOrNull()
    private fun fmt(v: Double): String {
        val r = Math.round(v * 100) / 100.0
        return if (r == Math.floor(r) && abs(r) < 1e15) String.format(Locale.US, "%,d", r.toLong()) else String.format(Locale.US, "%,.2f", r)
    }

    fun answer(query: String): Answer? {
        val q = query.trim().lowercase(Locale.ROOT).removePrefix("what is ").removePrefix("what's ").removePrefix("calculate ").removeSuffix("?").trim()

        // Percentages
        Regex("^([0-9.,]+)\\s*%\\s*(?:of)\\s*([0-9.,]+)$").find(q)?.let { m ->
            val p = num(m.groupValues[1]) ?: return null; val v = num(m.groupValues[2]) ?: return null
            return Answer(fmt(v * p / 100), "${m.groupValues[1]}% of ${m.groupValues[2]}")
        }
        Regex("^(?:tip\\s+)?([0-9.,]+)\\s*%\\s*tip\\s*(?:on|of)?\\s*([0-9.,]+)$|^tip\\s+([0-9.,]+)\\s*%\\s*(?:on|of)\\s*([0-9.,]+)$").find(q)?.let { m ->
            val p = num(m.groupValues[1].ifEmpty { m.groupValues[3] }) ?: return null
            val v = num(m.groupValues[2].ifEmpty { m.groupValues[4] }) ?: return null
            return Answer("Tip ${fmt(v * p / 100)} · Total ${fmt(v * (1 + p / 100))}", "$p% tip on ${fmt(v)}")
        }
        Regex("^([0-9.,]+)\\s*%\\s*off\\s*(?:on|of)?\\s*([0-9.,]+)$").find(q)?.let { m ->
            val p = num(m.groupValues[1]) ?: return null; val v = num(m.groupValues[2]) ?: return null
            return Answer(fmt(v * (1 - p / 100)), "${fmt(v)} with ${m.groupValues[1]}% off (you save ${fmt(v * p / 100)})")
        }
        Regex("^([0-9.,]+)\\s*([+-])\\s*([0-9.,]+)\\s*%$").find(q)?.let { m ->
            val v = num(m.groupValues[1]) ?: return null; val p = num(m.groupValues[3]) ?: return null
            val r = if (m.groupValues[2] == "+") v * (1 + p / 100) else v * (1 - p / 100)
            return Answer(fmt(r), "${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}%")
        }
        Regex("^(?:gst|tax)\\s*([0-9.,]+)\\s*%?\\s*(?:on|of)\\s*([0-9.,]+)$").find(q)?.let { m ->
            val p = num(m.groupValues[1]) ?: return null; val v = num(m.groupValues[2]) ?: return null
            return Answer("${fmt(v * (1 + p / 100))} with tax", "${m.groupValues[1]}% on ${fmt(v)} = ${fmt(v * p / 100)} tax")
        }

        // Dates
        if (q in setOf("today", "date", "today's date", "todays date", "day", "what day is it")) {
            val c = Calendar.getInstance()
            return Answer(SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(c.time), "Week ${c.get(Calendar.WEEK_OF_YEAR)} · day ${c.get(Calendar.DAY_OF_YEAR)} of the year")
        }
        Regex("^(?:days?|how many days)\\s*(?:until|till|to|left for)\\s*(\\d{1,2})\\s*([a-z]{3})[a-z]*\\s*(\\d{4})?$").find(q)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = MONTHS.indexOf(m.groupValues[2]); if (mo < 0) return null
            val now = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            val t = (now.clone() as Calendar).apply { set(Calendar.MONTH, mo); set(Calendar.DAY_OF_MONTH, d) }
            m.groupValues[3].toIntOrNull()?.let { t.set(Calendar.YEAR, it) } ?: run { if (t.before(now)) t.add(Calendar.YEAR, 1) }
            val days = Math.round((t.timeInMillis - now.timeInMillis) / 86_400_000.0)
            return Answer("$days days", "Until " + SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(t.time))
        }
        Regex("^(?:age|how old (?:am i|is someone))\\s*(?:born\\s*(?:in)?)?\\s*(\\d{4})$").find(q)?.let { m ->
            val y = m.groupValues[1].toInt(); val now = Calendar.getInstance().get(Calendar.YEAR)
            if (y in 1900..now) return Answer("${now - y} years", "Born in $y (${now - y - 1} if the birthday hasn't come yet)")
        }

        // World time
        Regex("^(?:time|current time)\\s*(?:in|at)\\s*(.+)$").find(q)?.let { m ->
            val zone = CITIES[m.groupValues[1].trim()] ?: return null
            val tz = TimeZone.getTimeZone(zone)
            val f = SimpleDateFormat("h:mm a, EEE", Locale.getDefault()).apply { timeZone = tz }
            val diff = (tz.getOffset(System.currentTimeMillis()) - TimeZone.getDefault().getOffset(System.currentTimeMillis())) / 60_000
            val d = if (diff == 0) "same as you" else (if (diff > 0) "+" else "-") + "${abs(diff) / 60}h" + (if (abs(diff) % 60 != 0) " ${abs(diff) % 60}m" else "") + " from you"
            return Answer(f.format(java.util.Date()), "${m.groupValues[1].trim().replaceFirstChar { it.uppercase() }} · $d")
        }

        // Chance
        if (q in setOf("flip a coin", "coin", "toss", "toss a coin", "coin flip", "heads or tails")) return Answer(if (Random.nextBoolean()) "Heads" else "Tails", "Coin flip · search again to flip again")
        if (q in setOf("roll a dice", "roll a die", "dice", "roll dice", "roll")) return Answer("🎲 ${Random.nextInt(1, 7)}", "Dice roll")
        Regex("^random(?: number)?\\s*(?:between|from)?\\s*(-?\\d+)\\s*(?:-|to|and)\\s*(-?\\d+)$").find(q)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            if (a < b) return Answer(Random.nextInt(a, b + 1).toString(), "Random number from $a to $b")
        }
        return null
    }
}
