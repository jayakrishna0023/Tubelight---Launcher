package com.nimbus.launcher.money

import android.content.Context
import android.content.Intent
import java.util.UUID

/**
 * Entry points of the Money log. Amounts are always in paise (Long) so nothing is ever rounded.
 * Tubelight never moves money: payments happen in the user's own UPI or bank app.
 */
object Money {
    internal const val ACTION_ADD = "com.nimbus.launcher.money.ADD"
    internal const val EXTRA_AMOUNT = "amount_paise"
    internal const val EXTRA_RECEIVED = "received"
    internal const val EXTRA_FROM = "from"
    internal const val EXTRA_ENTRY = "entry"

    /** Set when a shake opened the sheet, so it can say so the first time. */
    internal var shaken = false

    /** Opens the Money app: history, totals and what the money was for. */
    fun openIntent(ctx: Context): Intent = Intent(ctx, MoneyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** Opens Money at one saved line. */
    internal fun entryIntent(ctx: Context, id: Long): Intent = openIntent(ctx).putExtra(EXTRA_ENTRY, id)

    /**
     * Opens the "amount, what for" sheet, prefilled. [received] = money that came in.
     * [from] is the payment app's package when known.
     */
    fun addIntent(ctx: Context, amountPaise: Long? = null, received: Boolean = false, from: String? = null): Intent =
        // A task of its own, so pressing Home can't close a payment screen opened from the sheet.
        // The identifier makes each request a new one: otherwise Android may just bring an old sheet forward.
        Intent(ctx, PaySheetActivity::class.java).setAction(ACTION_ADD).setIdentifier(UUID.randomUUID().toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            if (amountPaise != null && Rupees.valid(amountPaise)) putExtra(EXTRA_AMOUNT, amountPaise)
            if (received) putExtra(EXTRA_RECEIVED, true)
            if (!from.isNullOrEmpty()) putExtra(EXTRA_FROM, from)
        }

}
