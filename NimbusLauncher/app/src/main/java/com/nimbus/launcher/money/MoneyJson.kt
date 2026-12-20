package com.nimbus.launcher.money

import org.json.JSONArray
import org.json.JSONObject

/** The log as JSON text. This is what gets encrypted; it is never written anywhere as it is. */
object MoneyJson {
    const val VERSION = 1

    fun write(d: MoneyData): String {
        val list = JSONArray()
        for (e in d.entries) {
            val o = JSONObject().put("i", e.id).put("a", e.amountPaise).put("d", if (e.received) "in" else "out").put("p", e.purpose).put("t", e.time)
            if (e.note.isNotEmpty()) o.put("n", e.note)
            if (e.who.isNotEmpty()) o.put("w", e.who)
            if (e.app.isNotEmpty()) o.put("k", e.app)
            if (e.appName.isNotEmpty()) o.put("l", e.appName)
            if (e.waiting) o.put("s", "wait")
            if (e.auto) o.put("x", true)
            list.put(o)
        }
        return JSONObject().put("v", VERSION).put("next", d.nextId).put("budget", d.budgetPaise)
            .put("showWidgetTotal", d.showWidgetTotal).put("entries", list).toString()
    }

    /** Throws when the text isn't a log this version understands: a half-read log must never replace the real one. */
    fun read(text: String): MoneyData {
        val o = JSONObject(text)
        val v = o.getInt("v")
        require(v in 1..VERSION) { "unknown log version" }
        val arr = o.getJSONArray("entries")
        val entries = ArrayList<MoneyEntry>(arr.length())
        val ids = HashSet<Long>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val dir = e.getString("d")
            require(dir == "in" || dir == "out")
            val amount = e.getLong("a"); val id = e.getLong("i")
            require(Rupees.valid(amount) && id > 0 && ids.add(id))
            entries += MoneyEntry(id, amount, dir == "in", e.getString("p"), e.optString("n", ""), e.optString("w", ""),
                e.optString("k", ""), e.optString("l", ""), e.getLong("t"), e.optString("s", "") == "wait", e.optBoolean("x", false))
        }
        return MoneyData(
            entries.sortedWith(MoneyData.ORDER),
            maxOf(o.getLong("next"), (ids.maxOrNull() ?: 0L) + 1),
            o.getLong("budget").coerceIn(0, MAX_BUDGET),
            o.optBoolean("showWidgetTotal", false)
        )
    }

    /** Same input range as a single payment. */
    const val MAX_BUDGET = Rupees.MAX
}
