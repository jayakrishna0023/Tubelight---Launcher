package com.nimbus.launcher.money

import org.junit.Assert.*
import org.junit.Test

class MoneyNoticeTest {
    private val app = "com.phonepe.app"
    private val sms = "com.google.android.apps.messaging"
    private fun amount(body: String, title: String = "PhonePe", source: String = app) =
        MoneyNotice.parse(source, "PhonePe", title, body)?.amountPaise

    @Test fun creditsUseExactPaise() {
        assertEquals(50000L, amount("Asha paid you ₹500"))
        assertEquals(12500050L, amount("You received INR 1,25,000.50 from Kiran"))
        assertEquals(1230L, amount("Rs. 12.3 credited to your account"))
        assertEquals(100L, amount("Asha · ₹1", "Payment received"))
        assertEquals(50000L, amount("You received ₹500 from Ajay. Available balance ₹1,800"))
    }

    @Test fun chatsInPaymentAppsAreNotReceipts() {
        assertTrue(MoneyNotice.isChat(app, "msg", null, false))
        assertTrue(MoneyNotice.isChat(app, null, "android.app.Notification\$MessagingStyle", false))
        assertTrue(MoneyNotice.isChat(app, null, null, true))
        assertFalse(MoneyNotice.isChat(app, null, "android.app.Notification\$BigTextStyle", false))
        assertFalse(MoneyNotice.isChat(app, "status", null, false))
        assertFalse(MoneyNotice.isChat(sms, "msg", "android.app.Notification\$MessagingStyle", true))
    }

    @Test fun rejectUntrustedSources() {
        val body = "Your a/c XX1234 credited with Rs 500.00."
        assertEquals(50000L, amount(body, "AD-HDFCBK-S", sms))
        for (title in listOf("Bank", "AD-ANYAPP", "+919000000000", "HDFCBK", "AD-HDFCBK-P"))
            assertNull(title, amount(body, title, sms))
        assertNull(amount(body, "AD-HDFCBK-S", "fake.upi.bank"))
        assertNull(amount("You received ₹500", "PhonePe", "com.phonepe.app.fake"))
        assertNull(amount("Payment received ₹500", "AD-HDFCBK-S", sms))
    }

    @Test fun rejectFalsePositivesAndMalformedAmounts() {
        for (msg in listOf(
            "You paid ₹500", "Your payment of ₹500 was received", "Asha received ₹500",
            "You received a request for ₹500", "₹500 credited to Raj", "₹500 received by Raj",
            "You received ₹500 cashback", "Your balance is ₹500", "You received ₹500 OTP 123456",
            "You received ₹500. Claim it now", "You received ₹500. Payment pending",
            "You received ₹500. Transaction failed", "₹500 will be credited", "You have not received ₹500",
            "You received ₹500 and ₹100", "You received ₹5 lakh", "You received ₹5k",
            "You received ₹1,00", "You received ₹12.345", "You received ₹0", "You received ₹.50",
            "You received ₹1000001", "You received ₹500 " + "x".repeat(1000)
        )) assertNull(msg, amount(msg))
    }

    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val paytm = "net.one97.paytm"
    private fun notice(pkg: String, label: String, title: String, body: String) = MoneyNotice.parse(pkg, label, title, body)?.amountPaise
    private fun bank(sender: String, body: String) = notice(sms, "Messages", sender, body)

    @Test fun realisticPaymentAppAlerts() {
        assertEquals(50000L, notice(gpay, "Google Pay", "Rahul Kumar paid you ₹500.00", "Lunch"))
        assertEquals(125050L, notice(gpay, "Google Pay", "Google Pay", "RAHUL KUMAR paid you ₹1,250.50"))
        assertEquals(50000L, notice(gpay, "Google Pay", "You received ₹500", "From Rahul Kumar"))
        assertEquals(50000L, notice(app, "PhonePe", "Money received", "Rahul Kumar has sent ₹500 to your bank account"))
        assertEquals(50000L, notice(app, "PhonePe", "PhonePe", "Received ₹500 from Rahul Kumar"))
        assertEquals(200000L, notice(app, "PhonePe", "Payment received", "₹2,000 received from RAHUL KUMAR"))
        assertEquals(50000L, notice(paytm, "Paytm", "₹500 received from Rahul Kumar", "Credited in your HDFC Bank account"))
        assertEquals(100L, notice(paytm, "Paytm", "Paytm", "Received ₹1 from Rahul Kumar in your SBI account"))
    }

    @Test fun realisticBankMessages() {
        assertEquals(50000L, bank("VM-HDFCBK", "Credit Alert!\nRs.500.00 credited to HDFC Bank A/c XX1234 on 18-12-26 from VPA rahul@okaxis (UPI 635212345678)"))
        assertEquals(50000L, bank("AD-SBIUPI-S", "Dear UPI user A/C X1234 credited by Rs500.00 on date 18Dec26 trf from RAHUL KUMAR Refno 635212345678 -SBI"))
        assertEquals(50000L, bank("JD-ICICIT", "Dear Customer, Acct XX123 is credited with Rs 500.00 on 18-Dec-26 from RAHUL KUMAR. UPI:635212345678-ICICI Bank."))
        assertEquals(500000L, bank("AX-AXISBK-S", "INR 5,000.00 credited to A/c no. XX1234 on 18-12-26 at 10:15:22 IST. Info - UPI/P2A/635212345678/RAHUL. Avl Bal INR 12,340.50 - Axis Bank"))
    }

    @Test fun bankMessagesThatAreNotCredits() {
        for (msg in listOf(
            "Rs.500.00 debited from A/c XX1234 on 18-12-26 to VPA shop@ybl. Not you? Call 18002586161",
            "Sent Rs.500.00 From HDFC Bank A/C *1234 To RAHUL KUMAR On 18/12/26",
            "A/c XX1234 debited for Rs 500.00; RAHUL KUMAR credited. UPI:635212345678",
            "Rs 500.00 will be credited to your A/c XX1234 by 20-12-26",
            "Rs.500.00 credited to A/c XX1234 has been reversed",
            "RAHUL has requested Rs 500.00. A/c XX1234 will be credited on approval",
            "123456 is your OTP for Rs 500.00 to be credited to A/c XX1234",
            "Avl Bal in A/c XX1234 is Rs 500.00"
        )) assertNull(msg, bank("VM-HDFCBK", msg))
    }

    @Test fun scamLookAlikes() {
        val scams = listOf(
            "Rs 5000 credited to your a/c XX1234. Claim now http://bit.ly/x",
            "Congratulations! Rs 5000 credited to your a/c XX1234",
            "Rs 5000 credited to your a/c XX1234 by mistake. Please return it, whatsapp 9000000000",
            "Your a/c XX1234 is credited with Rs 5000 loan amount",
            "KYC pending. Rs 5000 credited to a/c XX1234 after verification",
            "Rs 5000 cashback credited to your a/c XX1234",
            "Enter UPI PIN to receive Rs 5000 in your a/c XX1234",
            "Rs 5000 credited to your a/c XX1234? Reply YES"
        )
        for (msg in scams) {
            assertNull(msg, bank("VM-HDFCBK", msg))
            for (pkg in listOf(gpay, app, paytm)) assertNull(msg, notice(pkg, "Pay", "Pay", msg))
        }
        val good = "Rs.500.00 credited to HDFC Bank A/c XX1234 on 18-12-26"
        assertEquals(50000L, bank("VM-HDFCBK", good))
        for (sender in listOf("+919812345678", "HDFC Bank", "VM-HDFCBKK", "VM-HDFCBK ", "VM-HDFC8K", "HDFCBK", "vm-hdfcbk", "VM-HDFCBK-P", "VМ-HDFCBK"))
            if (sender.trim() != "VM-HDFCBK") assertNull(sender, bank(sender, good))
        for (fake in listOf("com.phonepe.app2", "com.google.android.apps.nbu.paisa.user.pro", "in.phonepe", "com.whatsapp"))
            assertNull(fake, notice(fake, "PhonePe", "PhonePe", "Received ₹500 from Rahul Kumar"))
        assertNull("a collect request", notice(gpay, "Google Pay", "Rahul Kumar requested ₹500", "Pay or decline"))
        assertNull("someone else's account", notice(app, "PhonePe", "PhonePe", "₹500 credited to RAHUL KUMAR"))
        assertNull("your own payment", notice(paytm, "Paytm", "Paytm", "Paid ₹500 to Rahul Kumar"))
    }

    @Test fun suppressNotificationUpdatesAndMatchingSms() {
        val seen = MoneyRepeats()
        assertTrue(seen.isNew("1", app, 500, 1, 1))
        assertFalse(seen.isNew("1", app, 500, 1, 2))
        assertFalse(seen.isNew("2", sms, 500, 2, 3))
        assertTrue(seen.isNew("1", app, 501, 3, 4))
        assertTrue(seen.isNew("3", app, 500, 4, 5))
        assertTrue(seen.isNew("1", app, 500, 4, 200_000))
    }
}
