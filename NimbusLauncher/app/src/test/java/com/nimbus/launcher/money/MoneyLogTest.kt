package com.nimbus.launcher.money

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Editing, undo, CSV, the day chart and the automatic log. */
class MoneyLogTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 30) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val lunch = MoneyEntry(0, 12000, false, "Food", "with Asha", "asha@upi", "com.phonepe.app", "PhonePe", at(2026, 12, 10))
    private val bus = MoneyEntry(0, 4000, false, "Travel", time = at(2026, 12, 11))

    @Test fun editKeepsTheIdAndReorders() {
        val d = MoneyData().put(lunch).put(bus)
        val id = d.entries.last().id
        val e = d.update(id) { it.copy(id = 99, amountPaise = 15000, received = true, time = at(2026, 12, 12)) }
        assertEquals(2, e.entries.size)
        assertEquals(id, e.entries.first().id)
        assertEquals(15000L, e.entries.first().amountPaise)
        assertEquals("com.phonepe.app", e.entries.first().app)
        assertEquals(d.nextId, e.nextId)
        val gone = e.remove(id)
        assertSame("deleted meanwhile", gone, gone.update(id) { it.copy(amountPaise = 1) })
    }

    @Test fun undoPutsBackExactlyTheSameEntry() {
        val d = MoneyData(budgetPaise = 500).put(lunch.copy(waiting = true)).put(bus)
        val e = d.entries.last()
        val undone = d.remove(e.id).restore(e)
        assertEquals(d, undone)
        assertSame("twice", undone, undone.restore(e))
        val later = d.remove(e.id).put(bus)
        assertEquals("a new entry never takes the old id", 3, later.restore(e).entries.map { it.id }.distinct().size)
    }

    @Test fun newDateKeepsTheTimeOfDayAndNeverGoesAhead() {
        val now = at(2026, 12, 19, 9, 0)
        assertEquals(at(2026, 11, 30), MoneyMath.withDate(lunch.time, LocalDate.of(2026, 11, 30), zone, now))
        assertEquals(now, MoneyMath.withDate(lunch.time, LocalDate.of(2026, 12, 19), zone, now))
    }

    @Test fun autoMarkerSurvivesTheFile() {
        val d = MoneyData().put(AutoLog.entry(MoneyNotice(50000, "com.phonepe.app"), "Phone\u202EPe\n", at(2026, 12, 10)))
        val e = MoneyJson.read(MoneyJson.write(d)).entries.single()
        assertEquals(d.entries.single(), e)
        assertTrue(e.auto && e.received && !e.waiting)
        assertEquals("Other", e.purpose)
        assertEquals("PhonePe", e.appName)
        assertFalse(MoneyJson.read(MoneyJson.write(MoneyData().put(lunch))).entries.single().auto)
    }

    @Test fun autoLogAddsEachPaymentOnce() {
        val seen = MoneyRepeats()
        var d = MoneyData()
        fun alert(key: String, pkg: String, paise: Long, whenMs: Long, now: Long) {
            if (seen.isNew(key, pkg, paise, whenMs, now)) d = d.put(AutoLog.entry(MoneyNotice(paise, pkg), "App", now))
        }
        alert("a", "com.phonepe.app", 50000, 1, 1000)
        alert("a", "com.phonepe.app", 50000, 1, 2000) // the app updates its notification
        alert("b", "com.google.android.apps.messaging", 50000, 3, 9000) // the bank's SMS about it
        assertEquals(1, d.entries.size)
        alert("c", "com.phonepe.app", 50000, 4, 20_000) // a second payment of the same amount
        alert("d", "com.phonepe.app", 60000, 5, 21_000)
        assertEquals(listOf(60000L, 50000L, 50000L), d.entries.map { it.amountPaise })
    }

    @Test fun autoLogDoesNotRepeatAfterARestart() {
        val start = at(2026, 12, 19, 9, 0)
        val old = MoneyData().put(AutoLog.entry(MoneyNotice(50000, "com.phonepe.app"), "PhonePe", start - 20_000)).entries
        assertTrue(AutoLog.savedBeforeRestart(old, 50000, start + 5_000, start))
        assertFalse("another amount", AutoLog.savedBeforeRestart(old, 50001, start + 5_000, start))
        assertFalse("long after the restart", AutoLog.savedBeforeRestart(old, 50000, start + 200_000, start))
        assertFalse("typed by the user", AutoLog.savedBeforeRestart(old.map { it.copy(auto = false) }, 50000, start + 5_000, start))
        val both = MoneyData().put(AutoLog.entry(MoneyNotice(50000, "com.phonepe.app"), "PhonePe", start + 1_000)).entries
        assertFalse("saved after the restart: MoneyRepeats decides", AutoLog.savedBeforeRestart(both, 50000, start + 5_000, start))
    }

    @Test fun csvEscapesCommasQuotesAndLines() {
        assertEquals("\"a,b\"", MoneyCsv.cell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", MoneyCsv.cell("say \"hi\""))
        assertEquals("\"two  lines\"", MoneyCsv.cell("two\r\nlines"))
        assertEquals("\"\"", MoneyCsv.cell(""))
        assertEquals("\"चाय ₹10 - कल\"", MoneyCsv.cell("चाय ₹10 - कल"))
    }

    @Test fun csvNeutralisesFormulas() {
        for (bad in listOf("=1+1", "+91 98", "-5", "@SUM(A1)", "|calc", "  =1", "\t=1", "\r=1", "\u200B=1", "\uFEFF=1", "\u00A0=1", "＝1", "＋1", "－1", "＠x",
            "=HYPERLINK(\"http://x\",\"y\")", "=cmd|' /C calc'!A0")) {
            val c = MoneyCsv.cell(bad)
            assertTrue(bad, c.startsWith("\"'"))
            assertTrue(bad, c.endsWith("\""))
            assertFalse("no unpaired quote in $bad", c.drop(1).dropLast(1).replace("\"\"", "").contains('"'))
        }
        assertEquals("\"asha@upi\"", MoneyCsv.cell("asha@upi"))
        assertEquals("\"a=b\"", MoneyCsv.cell("a=b"))
    }

    @Test fun csvHasOneLinePerEntry() {
        val d = MoneyData().put(lunch.copy(note = "=1,\n2")).put(bus.copy(received = true, auto = true, amountPaise = 12345650)).put(bus.copy(waiting = true))
        val text = MoneyCsv.write(d.entries, zone)
        assertTrue(text.startsWith("\uFEFF\"Date\",\"Time\","))
        val lines = text.removeSuffix("\r\n").split("\r\n")
        assertEquals(4, lines.size)
        assertEquals("2026-12-11,12:30,Spent,40.00,\"Travel\",\"\",\"\",\"\",Pending,By you", lines[1])
        assertEquals("2026-12-11,12:30,Received,123456.50,\"Travel\",\"\",\"\",\"\",Confirmed,Automatically", lines[2])
        assertEquals("2026-12-10,12:30,Spent,120.00,\"Food\",\"asha@upi\",\"'=1, 2\",\"PhonePe\",Confirmed,By you", lines[3])
    }

    @Test fun dayBars() {
        assertEquals(0, DayBars.at(0f, 310f, 31))
        assertEquals(30, DayBars.at(310f, 310f, 31))
        assertEquals(14, DayBars.at(145f, 310f, 31))
        assertEquals(0, DayBars.at(-20f, 310f, 31))
        assertEquals(-1, DayBars.at(5f, 0f, 31))
        assertEquals(0f, DayBars.height(0, 100, 80f, 3f), 0f)
        assertEquals(3f, DayBars.height(1, 1_000_000, 80f, 3f), 0f)
        assertEquals(80f, DayBars.height(500, 500, 80f, 3f), 0f)
        val days = longArrayOf(0, 5, 0, 7)
        assertEquals(1, DayBars.next(days, -1))
        assertEquals(3, DayBars.next(days, 1))
        assertEquals(1, DayBars.next(days, 3))
        assertEquals(-1, DayBars.next(LongArray(4), -1))
    }

    @Test fun filtersByDirectionAndPurpose() {
        val d = MoneyData().put(lunch).put(bus).put(bus).put(lunch.copy(received = true)).entries
        assertEquals(1, MoneyMath.filter(d, MoneyMath.Filter(received = true)).size)
        assertEquals(1, MoneyMath.filter(d, MoneyMath.Filter(received = false, purpose = "Food")).size)
        assertEquals(listOf("Food", "Travel"), MoneyMath.purposes(d))
        assertEquals(listOf("Food"), MoneyMath.purposes(d, 1))
        assertEquals(LocalDate.of(2026, 12, 10), Instant.ofEpochMilli(lunch.time).atZone(zone).toLocalDate())
    }
}
