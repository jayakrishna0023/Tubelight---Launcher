package com.nimbus.launcher.island

import com.nimbus.launcher.money.MoneyNotice
import org.junit.Assert.*
import org.junit.Test

class PendingReceiptsTest {
    private val minute = 60_000L
    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"
    private fun receipt(paise: Long, at: Long, pkg: String = gpay) = Receipt(MoneyNotice(paise, pkg), at)

    @Test fun onePaymentIsShownOnce() {
        val p = PendingReceipts()
        p.add(receipt(50000, 1000), 1000)
        val shown = p.take(2000, true) { true }!!
        assertEquals("₹500 received", shown.label(false))
        assertEquals("₹•••• received", shown.label(true))
        assertNull(p.take(2001, true) { true })
        assertFalse(p.waiting(2001))
    }

    @Test fun severalAreAddedUpAndTheLatestIsReviewed() {
        val p = PendingReceipts()
        p.add(receipt(50000, 1000), 1000)
        p.add(receipt(70000, 3000, phonepe), 3000)
        p.add(receipt(5000, 2000), 3000) // read out of order
        val shown = p.take(4000, true) { true }!!
        assertEquals("3 payments · ₹1,250 received", shown.label(false))
        assertEquals("3 payments · ₹•••• received", shown.label(true))
        assertEquals(70000L, shown.latest.notice.amountPaise)
        val more = shown + ReceiptSummary(receipt(100, 5000), 1, 100)
        assertEquals("4 payments · ₹1,251 received", more.label(false))
        assertEquals(100L, more.latest.notice.amountPaise)
    }

    @Test fun tenMinutesOldIsForgotten() {
        val p = PendingReceipts()
        p.add(receipt(50000, 0), 0)
        p.add(receipt(20000, 5 * minute), 5 * minute)
        assertTrue(p.waiting(10 * minute - 1))
        assertEquals("₹200 received", p.take(10 * minute, true) { true }!!.label(false))
        p.add(receipt(50000, 0), 0)
        assertFalse(p.waiting(10 * minute))
        assertNull(p.take(10 * minute, true) { true })
    }

    @Test fun lockedKeepsThemUntilUnlocked() {
        val p = PendingReceipts()
        p.add(receipt(50000, 0), 0)
        assertNull(p.take(minute, false) { true })
        assertNotNull(p.take(2 * minute, true) { true })
        p.add(receipt(50000, 0), 0)
        assertNull(p.take(minute, false) { true })
        assertNull("too old by the time it is unlocked", p.take(11 * minute, true) { true })
    }

    @Test fun withdrawnConsentAndRevokedAccessHideThem() {
        val p = PendingReceipts()
        p.add(receipt(50000, 0), 0)
        p.add(receipt(20000, 1, phonepe), 1)
        val shown = p.take(10, true) { it == gpay }!!
        assertEquals("₹500 received", shown.label(false))
        assertFalse("the other app's payment isn't kept for later", p.waiting(10))
        p.add(receipt(50000, 0), 0)
        p.clear()
        assertNull(p.take(10, true) { true })
    }

    @Test fun barsStayInsideThePill() {
        for (bar in 0 until NotchBars.COUNT) {
            for (t in 0L..20_000L step 37) assertTrue(NotchBars.level(bar, t) in 0.2f..1f)
            assertTrue(NotchBars.still(bar) in 0.2f..1f)
        }
        assertNotEquals(NotchBars.level(0, 0), NotchBars.level(0, 250), 0.01f)
    }
}
