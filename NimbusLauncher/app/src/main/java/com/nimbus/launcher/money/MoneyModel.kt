package com.nimbus.launcher.money

/** One line of the log. [amountPaise] is always positive; [received] says which way the money went. */
data class MoneyEntry(
    val id: Long,
    val amountPaise: Long,
    val received: Boolean,
    val purpose: String = Purposes.OTHER,
    val note: String = "",
    val who: String = "",
    /** Package of the payment app ("" when unknown or cash). */
    val app: String = "",
    /** The app's name when it was saved, so it still reads well after the app is uninstalled. */
    val appName: String = "",
    val time: Long,
    /** We opened a payment app and the user hasn't said yet whether the payment went through. */
    val waiting: Boolean = false,
    /** Saved by the automatic log of money received, not by the user. */
    val auto: Boolean = false
)

/** Everything in the log. Immutable: changes make a new one, which is saved before anybody sees it. */
data class MoneyData(
    /** Newest first. */
    val entries: List<MoneyEntry> = emptyList(),
    val nextId: Long = 1,
    /** Monthly budget in paise, 0 = none. */
    val budgetPaise: Long = 0,
    val showWidgetTotal: Boolean = false
) {
    val waiting get() = entries.filter { it.waiting }

    /** Adds [e] with a fresh id, or replaces the entry with the same id. */
    fun put(e: MoneyEntry): MoneyData {
        val entry = if (e.id > 0) e else e.copy(id = nextId)
        val rest = entries.filter { it.id != entry.id }
        return copy(entries = (rest + entry).sortedWith(ORDER), nextId = maxOf(nextId, entry.id + 1))
    }

    fun remove(id: Long) = copy(entries = entries.filter { it.id != id })

    /** Puts back an entry [remove] took out, exactly as it was. Does nothing when it's there. */
    fun restore(e: MoneyEntry) = if (e.id <= 0 || entries.any { it.id == e.id }) this else put(e)

    /** Changes one entry. Does nothing when it was deleted meanwhile. */
    fun update(id: Long, change: (MoneyEntry) -> MoneyEntry): MoneyData {
        val old = entries.firstOrNull { it.id == id } ?: return this
        return put(change(old).copy(id = id))
    }

    fun confirm(id: Long) = copy(entries = entries.map { if (it.id == id) it.copy(waiting = false) else it })

    companion object {
        val ORDER = compareByDescending<MoneyEntry> { it.time }.thenByDescending { it.id }
    }
}

/** What the money was for. */
object Purposes {
    const val OTHER = "Other"
    const val MAX_LEN = 48
    val BUILT_IN = listOf("Food", "Travel", "Shopping", "Bills", "Recharge", "Rent", "Family", "Health", "Fun", OTHER)

    fun clean(s: String) = SharedText.clean(s, MAX_LEN)
}

/** Length limits for what can be typed or shared into an entry. */
object Limits {
    const val NOTE = 120
    const val WHO = 60
    const val APP_NAME = 40
    const val UPI_ID = 100
}
