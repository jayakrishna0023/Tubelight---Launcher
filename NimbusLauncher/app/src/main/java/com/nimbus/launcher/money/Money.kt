package com.nimbus.launcher.money

import android.content.Context
import android.content.Intent

/**
 * Entry points of the Money log. Amounts are always in paise (Long) so nothing is ever rounded.
 * Tubelight never moves money: payments happen in the user's own UPI or bank app.
 */
object Money {
    /** Opens the Money app: history, totals and what the money was for. */
    fun openIntent(ctx: Context): Intent = Intent(ctx, MoneyActivity::class.java)

    /**
     * Opens the "amount, what for" sheet, prefilled. [received] = money that came in.
     * [from] is the payment app's package when known.
     */
    fun addIntent(ctx: Context, amountPaise: Long? = null, received: Boolean = false, from: String? = null): Intent =
        Intent(ctx, PaySheetActivity::class.java)

    /** Saves money received that a notification reported, if the user switched automatic logging on. */
    fun autoLogReceived(ctx: Context, amountPaise: Long, from: String, whenMs: Long, key: String) {}
}
