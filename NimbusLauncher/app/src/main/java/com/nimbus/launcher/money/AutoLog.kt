package com.nimbus.launcher.money

/** The optional automatic log of money received. Off unless the user turns it on in Settings › Money. */
internal object AutoLog {
    private const val WINDOW_MS = 3 * 60_000L

    fun entry(notice: MoneyNotice, appName: String, now: Long) = MoneyEntry(0, notice.amountPaise, true, Purposes.OTHER,
        app = notice.pkg, appName = SharedText.clean(appName, Limits.APP_NAME), time = now, auto = true)

    /**
     * [MoneyRepeats] forgets everything when Tubelight restarts. Right after a restart ([startedAt]), the same
     * amount saved automatically just before it is taken as the same payment announced again.
     */
    fun savedBeforeRestart(entries: List<MoneyEntry>, paise: Long, now: Long, startedAt: Long): Boolean =
        now - startedAt in 0 until WINDOW_MS &&
            entries.any { it.auto && it.received && it.amountPaise == paise && it.time in startedAt - WINDOW_MS until startedAt }
}
