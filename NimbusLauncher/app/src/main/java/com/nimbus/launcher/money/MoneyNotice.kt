package com.nimbus.launcher.money

import com.nimbus.launcher.model.PayApps
import java.util.Locale

/**
 * Money that a payment app or a bank SMS says has already arrived. Nothing else: requests, offers,
 * debits, pending or failed payments, balances and one-time codes all give null.
 *
 * Fake "money received" messages are a common scam, so this is strict on purpose: when a message is not
 * clearly a finished credit to the user, [parse] returns null. Missing a real one costs a glance at the
 * payment app; showing a fake one could cost money.
 *
 * Only the amount and the app's package name ever leave this file. The text is never kept.
 */
data class MoneyNotice(val amountPaise: Long, val pkg: String) {
    companion object {
        /** Text apps that come with Indian phones. Only bank-style senders in them are read. */
        val SMS_APPS = setOf(
            "com.google.android.apps.messaging", "com.android.mms", "com.android.messaging", "com.oplus.mms",
            "com.coloros.mms", "com.oneplus.mms", "com.samsung.android.messaging", "com.vivo.mms"
        )

        fun isSms(pkg: String) = pkg in SMS_APPS

        /** Exact package names only. A label with "Pay" or "Bank" in it proves nothing. */
        fun isSource(pkg: String) = pkg in PayApps.KNOWN || isSms(pkg)

        /**
         * Payment apps have chats too, and a contact can write "You received ₹5000". A conversation is never a receipt.
         * Text messages are conversations by nature: those go by their sender instead.
         */
        fun isChat(pkg: String, category: String?, style: String?, hasMessages: Boolean) =
            !isSms(pkg) && (hasMessages || category == "msg" || style?.contains("MessagingStyle") == true)

        private const val MAX_LENGTH = 1000
        // A notification title is never an authenticated sender, even for these bank headers.
        private val SENDER = Regex("^[A-Z]{2}-(?:HDFCBK|SBIUPI|SBIINB|SBIPSG|ICICIB|ICICIT|AXISBK|KOTAKB|BOBSMS|CANBNK|PNBSMS|INDBNK|IDFCFB|FEDBNK)(?:-[ST])?$")
        fun isBusinessSender(title: String) = SENDER.matches(title.trim())

        // ---- amounts
        private const val CUR = "(?:₹|(?<![a-z])(?:rs\\.?|inr|rupees))\\s?:?\\s*"
        private const val GROUPED = "(?:[0-9]{1,3}(?:,[0-9]{2,3})*,[0-9]{3}|[0-9]+)"
        private val AMOUNT = Regex("$CUR($GROUPED(?:\\.[0-9]{1,2})?)(?![0-9a-z]|[.,][0-9])")
        private val ANY_AMOUNT = Regex("$CUR[0-9]")
        /** "₹5 lakh", "₹10k": how adverts write money, not how alerts do. */
        private val ROUGH = Regex("^\\s?(?:lakhs?|lacs?|crores?|millions?|k|l|m|cr)\\b")

        private val BALANCE_BEFORE = Regex("\\b(?:avl|avbl|aval|avail)|\\b(?:avl?|total|cur|net|clr)?bal\\b|balance|\\blimit\\b|\\blmt\\b")
        private val BALANCE_AFTER = Regex("^\\s*(?:is|are|was)?\\s*(?:your|the|as)?\\s*(?:avl|available|current|total|closing|updated|new)?\\.?\\s*(?:a/c\\s+)?(?:bal\\b|balance)")

        // ---- anything here means "no"
        private val REQUEST = Regex(
            "\\brequest|\\bcollect\\b|\\bcollection\\b|\\bapprov|\\bauthori[sz]e\\b|\\bmandate\\b|\\bauto\\s?pay\\b|\\bremind|\\bdue\\b|" +
                "\\boverdue\\b|\\bask(?:ed|ing|s)?\\b|\\bpay now\\b|\\bplease pay\\b|\\bowes?\\b|\\binvoice\\b"
        )
        private val NOT_YET = Regex(
            "\\bwill\\b|\\bwould\\b|\\bshall\\b|\\bcan\\b|\\bcould\\b|\\bmay (?:be|get|receive)\\b|\\bonce\\b|" +
                "\\bto (?:be|get|receive|claim|earn|win|avail|accept|withdraw|redeem)\\b|\\bget\\b|\\bearn|" +
                "\\bfail|\\bunsuccess|\\bdecline|\\breject|\\bpending\\b|\\bprocessing\\b|\\bin (?:process|progress)\\b|\\binitiat|\\bscheduled\\b|" +
                "\\brevers|\\bcancel|\\bon hold\\b|\\bheld\\b|\\bbounced?\\b|\\breturned\\b|\\bdelay|\\bawait|\\bexpected\\b|\\bdispute|" +
                "\\bchargeback\\b|\\bblocked\\b|\\bsuspend|\\bfreez|\\bfrozen\\b|\\bunable\\b|" +
                "\\b(?:not|never|yet to|hasn't|haven't|isn't|wasn't|didn't)\\s+(?:yet\\s+)?(?:been\\s+)?(?:receive|credit|deposit|paid|process)"
        )
        private val OFFER = Regex(
            "\\bwin\\b|\\bwinner|\\bwinning|\\bwon\\b|\\bup\\s?to\\b|\\boffer|\\bcash\\s?back|\\breward|\\bbonus|\\bprize|\\blotter|\\bjackpot|" +
                "\\bcoupon|\\bvoucher|\\bscratch|\\bclaim|\\bredeem|\\beligib|\\bpre-?approved|\\bloan|\\bcredit (?:line|limit|score)\\b|\\boverdraft\\b|" +
                "\\bcongrat|\\bexpir|\\bvalid (?:till|until|for)\\b|\\bhurry\\b|\\bclick\\b|\\breferral|\\brefer (?:a|your)\\b|" +
                "\\b(?:points|coins|supercoins|gold|units|talktime)\\b|\\brummy\\b|\\bcasino\\b|\\bbet(?:s|ting)?\\b|\\bpoker\\b|\\bteen\\s?patti\\b|" +
                "\\bgam(?:e|es|ing)\\b|\\bwhatsapp\\b|bit\\.ly|tinyurl|wa\\.me|\\bt\\.me\\b"
        )
        private val SECRET = Regex("\\botp\\b|\\bone[- ]time\\b|\\bpasscode\\b|\\bpassword\\b|\\bpin\\b|\\bcvv\\b|\\bkyc\\b|\\bverif|\\b(?:do not|don't) share\\b")
        /** Money going out, or money that reached somebody else (a shop, a biller, the person you paid). */
        private val OUTGOING = Regex(
            "\\bdebit|\\bspent\\b|\\bwithdraw|\\bpurchase|\\bdeduct|\\bcharged\\b|\\bpaid (?:for|at|towards|via|using|successfully)\\b|" +
                "\\b(?:paid|sent|transferred|trf) to(?! you\\b)|\\bpayment to\\b|" +
                "\\b(?:you|you've|you have|u)\\s+(?:just\\s+|successfully\\s+)?(?:paid|sent|transferred|spent|added)\\b|" +
                "\\bfrom (?:you|your|ur)\\b|\\bby you\\b|\\byour payment\\b|\\bbills?\\b|\\bcard\\b|\\bemi\\b|\\bpremium\\b|\\brecharge|\\bpolicy\\b|\\bfastag\\b|" +
                "\\breceived by\\b|\\breceived towards\\b|\\bwe(?:'ve| have)? received\\b|\\bbeneficiary\\b|\\bpayee\\b|\\brecipient\\b|\\bmerchant\\b|" +
                "'s (?:[a-z]+ ){0,3}(?:a/?c|acct?|account|bank|wallet)\\b"
        )
        private val UNCLEAR = Regex("\\b(?:if|whether|unsure|might|should|wasn't|isn't|not yet|refund pending|fake|test|demo|fraud|unverified)\\b|\\?|https?://")
        private val REJECT = listOf(REQUEST, NOT_YET, OFFER, SECRET, OUTGOING, UNCLEAR)

        // ---- extra rules for SMS
        private val ACCOUNT = Regex("\\ba/c|\\bac\\b|\\bacct?\\b|\\baccount\\b|[x*]{2,}\\s?[0-9]{2,}")
        /** "Payment of Rs 299 received. Thank you": a shop or phone company confirming what *you* paid. */
        private val RECEIPT = Regex("\\bpayment\\b[^.]{0,60}\\breceived\\b|\\breceived (?:a |the )?payment\\b|\\breceipt\\b|\\bthank(?:s| you) for (?:your |the )?(?:pay|order|shop)")

        // ---- the words that make it money received, next to the amount
        private const val GAP = "[\\s:;,.!()|-]*"
        private val CREDITED_BEFORE = Regex("\\b(?:credited|deposited)(?: successfully)?(?:[^\\n]{0,70}?\\b(?:with|by|for|of))?(?: an)?(?: amount(?: of)?)?$GAP$")
        private val RECEIVED_BEFORE = Regex("^(.*)\\breceived(?: successfully)?(?: an amount of| a payment of| payment of| amount)?$GAP$", RegexOption.DOT_MATCHES_ALL)
        private val TO_YOU_BEFORE = Regex("\\b(?:paid|sent|transferred) you(?: an amount of| a payment of)?$GAP$")
        private val SENT_BEFORE = Regex("\\b(?:sent|transferred)\\s*$")
        private val DONE_AFTER = Regex("^(?:/-)?(?:\\s+from\\s+[^\\n.]{1,60}?)?[\\s,-]*(?:has been |have been |is |was |been )?(?:successfully )?(?:credited|received|deposited)\\b")
        private val TO_YOU_AFTER = Regex("^(?:/-)?\\s*(?:has been |was |is )?(?:paid|sent|transferred) to you\\b")
        private val YOUR_ACCOUNT_AFTER = Regex("^(?:/-)?\\s+to (?:you\\b|your (?:[a-z0-9]+ ){0,3}(?:a/?c|acct?|account)\\b)")

        /** Who "received" the money: you, your account, or nobody named. "Rahul received ₹500" is not yours. */
        private val YOU_RECEIVED = Regex(
            "(?:^|[\\n.,;:!()|-]\\s*|\\b(?:you|you've|u|have|money|payment|amount|funds|just|successfully|been|is|was|upi|customer|user|alert|update)\\s+|" +
                "(?:\\ba/?c|\\bacct?|\\baccount)\\b[^.\\n]{0,24}\\s(?:has|have)\\s+)$"
        )
        private val CREDITED_TO = Regex("\\b(?:credited|deposited) (?:successfully )?(?:in|into|to)\\s+([^.\\n]{0,60})")
        private val MINE = Regex("\\byou(?:r)?\\b|\\bur\\b|\\ba/c|\\bac\\b|\\bacct?\\b|\\baccount\\b|[x*]{2,}\\s?[0-9]{2,}")
        private val PLAIN_TITLE = Regex("^(?:you(?:'ve| have)? received (?:money|a payment)|(?:upi )?(?:money|payment|amount) (?:has been )?(?:received|credited))[!.]?$")

        /**
         * The money received that this notification reports, or null.
         * [label] is the app's own name; it is only used to skip a title that repeats it, never to trust an app.
         */
        fun parse(pkg: String, label: String, title: String, text: String): MoneyNotice? {
            if (!isSource(pkg) || title.length + text.length > MAX_LENGTH) return null
            val sms = isSms(pkg)
            if (sms && !isBusinessSender(title)) return null
            // The sender's name is not part of the message, and neither is the app's own name
            val head = if (sms || title.trim().equals(label.trim(), ignoreCase = true)) "" else clean(title)
            val body = clean(text)
            val all = if (head.isEmpty()) body else if (body.isEmpty()) head else "$head\n$body"
            if (all.isEmpty() || REJECT.any { it.containsMatchIn(all) }) return null
            if (sms && ("credited" !in all || !ACCOUNT.containsMatchIn(all) || RECEIPT.containsMatchIn(all))) return null
            // "credited to RAHUL SHARMA" tells you about somebody else's account
            if (CREDITED_TO.findAll(all).any { !MINE.containsMatchIn(it.groupValues[1]) }) return null

            val found = AMOUNT.findAll(all).toList()
            // An amount this can't read exactly ("Rs 1,00", "₹500.123") makes the whole message unclear
            if (found.isEmpty() || found.size != ANY_AMOUNT.findAll(all).count()) return null

            val received = LinkedHashSet<Long>()
            val other = LinkedHashSet<Long>()
            for ((i, m) in found.withIndex()) {
                val before = all.substring(if (i == 0) 0 else found[i - 1].range.last + 1, m.range.first)
                val after = all.substring(m.range.last + 1, if (i == found.size - 1) all.length else found[i + 1].range.first)
                if (BALANCE_BEFORE.containsMatchIn(before) || BALANCE_AFTER.containsMatchIn(after)) continue
                if (ROUGH.containsMatchIn(after)) return null
                val paise = Rupees.parse(m.groupValues[1]) ?: return null
                if (isReceived(before, after)) {
                    received += paise
                } else other += paise
            }
            if ((received + other).size != 1) return null
            val amount = when {
                received.size == 1 -> received.first()
                // Title "Payment received", body "Rahul ₹500": the only amount there is
                received.isEmpty() && !sms && other.size == 1 && PLAIN_TITLE.matches(head) -> other.first()
                else -> return null
            }
            return if (amount > 0L) MoneyNotice(amount, pkg) else null
        }

        private fun isReceived(before: String, after: String): Boolean {
            if (CREDITED_BEFORE.containsMatchIn(before) || TO_YOU_BEFORE.containsMatchIn(before)) return true
            if (DONE_AFTER.containsMatchIn(after) || TO_YOU_AFTER.containsMatchIn(after)) return true
            if (SENT_BEFORE.containsMatchIn(before) && YOUR_ACCOUNT_AFTER.containsMatchIn(after)) return true
            val r = RECEIVED_BEFORE.find(before) ?: return false
            return YOU_RECEIVED.containsMatchIn(r.groupValues[1])
        }

        /** Lower case, plain spaces and apostrophes, no invisible or control characters. */
        private fun clean(s: String): String {
            val sb = StringBuilder(s.length)
            for (ch in s) when {
                ch.isWhitespace() || ch.isISOControl() -> if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                Character.getType(ch) == Character.FORMAT.toInt() -> {}
                ch == '\u2019' || ch == '\u2018' -> sb.append('\'')
                else -> sb.append(ch)
            }
            return sb.toString().trim().lowercase(Locale.ROOT)
        }
    }
}

/**
 * Tells a new payment from the same one announced again. One payment often arrives as several
 * notifications: the app updates its own, and the bank's SMS follows the UPI app's alert.
 * Remembers amounts, package names and notification keys in memory only.
 */
class MoneyRepeats {
    private class Seen(val key: String, val pkg: String, val paise: Long, val whenMs: Long, var at: Long, val counted: Boolean) {
        /** Other apps whose alert was already matched to this payment. */
        val matched = HashSet<String>()
    }

    private val seen = ArrayDeque<Seen>()

    /** [now] must come from a clock that never goes back. [whenMs] is the notification's own time. */
    fun isNew(key: String, pkg: String, paise: Long, whenMs: Long, now: Long): Boolean {
        seen.removeAll { now - it.at >= OTHER_APP_MS }
        for (s in seen) {
            if (s.paise != paise) continue
            val age = now - s.at
            // The same notification again. A bank's SMS thread keeps one key for every message, so a new
            // message time after a while is a new payment.
            if (s.key == key && s.pkg == pkg && (s.whenMs == whenMs || age < SAME_KEY_MS)) { s.at = now; return false }
        }
        // The bank's SMS about a payment the UPI app already announced (or the other way round): once per payment
        val twin = seen.firstOrNull { it.counted && it.paise == paise && it.pkg != pkg && now - it.at < OTHER_APP_MS && pkg !in it.matched }
        twin?.matched?.add(pkg)
        if (seen.size >= KEEP) seen.removeFirst()
        seen.addLast(Seen(key, pkg, paise, whenMs, now, counted = twin == null))
        return twin == null
    }

    private companion object {
        const val KEEP = 60
        const val SAME_KEY_MS = 2 * 60_000L
        const val OTHER_APP_MS = 3 * 60_000L
    }
}
