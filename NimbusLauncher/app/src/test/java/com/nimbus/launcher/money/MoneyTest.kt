package com.nimbus.launcher.money

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MoneyTest {
    @get:Rule val folder = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val december = YearMonth.of(2026, 12)
    private val start = LocalDate.of(2026, 12, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val expense = MoneyEntry(0, 12345, false, "Food", time = start)

    @Test fun exactAmountsAndIndianGrouping() {
        assertEquals(1L, Rupees.parse("0.01"))
        assertEquals(Rupees.MAX, Rupees.parse("10,00,000.00"))
        assertEquals("₹1,23,456.50", Rupees.format(12345650))
        assertEquals("90.01", Rupees.plain(9001))
        for (bad in listOf("0", "1.005", "10,00,000.01", "2,30", "-5", "1e6", ".5", "9".repeat(60))) {
            assertNull(bad, Rupees.parse(bad))
        }
    }

    @Test fun sharedDetailsAreUnambiguousAndBounded() {
        assertEquals(230050L, SharedText.parse("Pay ₹2,300.50 to sam@upi").amountPaise)
        assertEquals("sam@upi", SharedText.parse("Pay ₹2,300.50 to sam@upi").upiId)
        assertNull(SharedText.parse("sam@upi or other@upi").upiId)
        assertNull(SharedText.parse("sam@example.com").upiId)
        assertTrue(SharedText.parse("₹10\u202E22 at sam@upi").isEmpty)
        assertNull(SharedText.parse("Spent ₹40 and ₹50").amountPaise)
        assertNull(SharedText.parse("₹1.234").amountPaise)
        assertTrue(SharedText.parse("upi://pay?pa=sam@upi&pa=other@upi&am=20").isEmpty)
        assertTrue(SharedText.parse("upi://pay?pa=sam@upi&am=20&cu=USD").isEmpty)
        assertTrue(SharedText.parse("₹40 " + "x".repeat(4000)).isEmpty)
    }

    @Test fun upiParametersRoundTripWithoutAppendingQueryFields() {
        val link = UpiLink.build("sam@upi", "A & B", 1099, "Tea &am=99")
        assertEquals("upi://pay?pa=sam@upi&pn=A%20%26%20B&am=10.99&cu=INR&tn=Tea%20%26am%3D99", link)
        val result = SharedText.parse(link)
        assertEquals("sam@upi", result.upiId)
        assertEquals(1099L, result.amountPaise)
        assertFalse(UpiLink.validId("sam@upi&am=99"))
    }

    @Test fun onlyConfirmedPaymentsCountAndDatesUseLocalTime() {
        val d = MoneyData().put(expense.copy(time = start - 1)).put(expense)
            .put(expense.copy(waiting = true, purpose = "Bus"))
            .put(expense.copy(received = true, amountPaise = 90000))
        val pending = d.waiting.single()
        val before = MoneyMath.month(d.entries, december, zone)
        assertEquals(12345L, before.spent)
        assertEquals(90000L, before.received)
        assertEquals("Food", before.purposes.single().purpose)
        assertEquals(12345L, before.days[0])
        val updated = d.confirm(pending.id).confirm(pending.id)
        assertEquals(24690L, MoneyMath.month(updated.entries, december, zone).spent)
        assertEquals(1, MoneyMath.filter(updated.entries, MoneyMath.Filter("bus")).size)
        assertEquals(12345L, MoneyMath.month(updated.remove(pending.id).entries, december, zone).spent)
    }

    private class Keys : KeySource {
        var key: SecretKey? = null
        var offline = false
        override fun find() = if (offline) null else key
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
        override fun works() = !offline
        override fun delete() { key = null }
    }

    @Test fun encryptedStorageSurvivesReloadAndRejectsCorruption() {
        val dir = folder.newFolder()
        val keys = Keys()
        val store = MoneyFile(dir, keys) {}
        val data = MoneyData(budgetPaise = 300000, showWidgetTotal = true)
            .put(expense.copy(note = "private test", waiting = true))
        assertTrue(store.save(data))
        val file = File(dir, "log.bin")
        val first = file.readBytes()
        assertFalse(String(first).contains("private test"))
        assertTrue(store.save(data))
        assertFalse(first.contentEquals(file.readBytes()))
        assertEquals(data, (store.load() as MoneyFile.Loaded.Ready).data)
        val edited = file.readBytes()
        edited[edited.lastIndex] = (edited.last().toInt() xor 1).toByte()
        file.writeBytes(edited)
        assertTrue((store.load() as MoneyFile.Loaded.Ready).movedAside)
        assertArrayEquals(edited, File(dir, "set-aside-1.bin").readBytes())
        assertTrue(store.deleteAll())
        assertNull(keys.key)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun temporaryKeyFailureDoesNotReplaceTheLog() {
        val dir = folder.newFolder()
        val keys = Keys()
        val store = MoneyFile(dir, keys) {}
        val data = MoneyData().put(expense)
        assertTrue(store.save(data))
        keys.offline = true
        assertSame(MoneyFile.Loaded.Unavailable, store.load())
        assertFalse(store.save(MoneyData()))
        keys.offline = false
        assertEquals(data, (store.load() as MoneyFile.Loaded.Ready).data)
    }
}
