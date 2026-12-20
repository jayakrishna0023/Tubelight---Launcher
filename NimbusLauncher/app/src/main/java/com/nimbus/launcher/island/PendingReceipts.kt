package com.nimbus.launcher.island

import com.nimbus.launcher.money.MoneyNotice
import com.nimbus.launcher.money.Rupees

/** One payment a chosen app reported. Never the text: only what the parser returned, and when. */
internal class Receipt(
    val notice: MoneyNotice,
    /** From a clock that never goes back (elapsedRealtime). */
    val at: Long,
    /** Its line in the Money log, when it was added automatically. */
    val savedId: Long? = null
)

/** What the notch shows: one payment, or several added up. */
internal class ReceiptSummary(val latest: Receipt, val count: Int, val total: Long) {
    operator fun plus(later: ReceiptSummary) = ReceiptSummary(later.latest, count + later.count, total + later.total)

    fun label(mask: Boolean): String {
        val amount = if (mask) "₹••••" else Rupees.format(total)
        return if (count == 1) "$amount received" else "$count payments · $amount received"
    }
}

/**
 * Payments that arrived while Home wasn't on screen, kept in memory until Home can show them once.
 * Nothing here is ever written to disk. Payments can come from another thread than Home's.
 */
internal class PendingReceipts(private val maxAgeMs: Long = 10 * 60_000L) {
    private val list = ArrayDeque<Receipt>()

    private fun prune(now: Long) { list.removeAll { now - it.at >= maxAgeMs } }

    @Synchronized fun add(r: Receipt, now: Long) {
        prune(now)
        if (list.size >= KEEP) list.removeFirst()
        list.addLast(r)
    }

    @Synchronized fun waiting(now: Long): Boolean {
        prune(now)
        return list.isNotEmpty()
    }

    /** Everything still fresh from apps that are still [allowed], forgotten once returned. Stays put while the phone is locked. */
    @Synchronized fun take(now: Long, unlocked: Boolean, allowed: (String) -> Boolean): ReceiptSummary? {
        prune(now)
        if (!unlocked || list.isEmpty()) return null
        val ready = list.filter { allowed(it.notice.pkg) }
        list.clear()
        val latest = ready.maxByOrNull { it.at } ?: return null
        return ReceiptSummary(latest, ready.size, ready.sumOf { it.notice.amountPaise })
    }

    @Synchronized fun clear() = list.clear()

    private companion object { const val KEEP = 200 }
}
