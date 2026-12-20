package com.nimbus.launcher.money

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nimbus.launcher.util.Exec
import java.io.File
import java.security.KeyStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The log's key in the Android Keystore: made on this phone, can't be read out or copied to another one. */
private class PhoneKeys : KeySource {
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    override fun find(): SecretKey? = store().getKey(ALIAS, null) as? SecretKey
    override fun create(): SecretKey = make(ALIAS)
    override fun delete() { store().deleteEntry(ALIAS) }

    override fun works(): Boolean = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, make(PROBE)); c.doFinal(ByteArray(8))
        val found = store().getKey(PROBE, null) != null
        store().deleteEntry(PROBE)
        found
    } catch (e: Exception) { false }

    private fun make(alias: String): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        generateKey()
    }

    private companion object { const val ALIAS = "tubelight_money_1"; const val PROBE = "tubelight_money_probe" }
}

/**
 * The private money log. One copy in memory, one encrypted file on disk, and one thread that does all
 * reading and writing. A change is shown only after it's saved. Call from the main thread; callbacks
 * come back on it.
 */
object MoneyStore {
    enum class State { IDLE, LOADING, READY, UNAVAILABLE }

    /** This month at a glance for the widget: kept in memory only, worked out when the log changes. */
    class Summary(val day: LocalDate, val zone: ZoneId, val month: MoneyMath.Month, val today: Long, val week: Long, val budget: Long, val waiting: Int)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "tubelight-money").apply { isDaemon = true } }
    private var file: MoneyFile? = null // worker thread only

    @Volatile var data = MoneyData(); private set
    @Volatile var state = State.IDLE; private set
    @Volatile var summary: Summary? = null; private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.addIfAbsent(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun file(ctx: Context) = file ?: MoneyFile(File(ctx.applicationContext.noBackupFilesDir, "money"), PhoneKeys()).also { file = it }

    /** Opens the log if it isn't open yet (or couldn't be opened last time), then tells the listeners. */
    fun load(ctx: Context) {
        if (state == State.READY) { refreshDay(); return }
        if (state == State.LOADING) return
        state = State.LOADING
        val app = ctx.applicationContext
        worker.execute { open(app); publish() }
    }

    /** Worker thread. */
    private fun open(app: Context) {
        if (state == State.READY) return
        val r = try { file(app).load() } catch (e: Exception) { MoneyFile.Loaded.Unavailable }
        if (r is MoneyFile.Loaded.Ready) {
            if (r.movedAside) MoneyPrefs(app).movedAside = true
            data = r.data
            summary = summarise(r.data)
            state = State.READY
        } else state = State.UNAVAILABLE
    }

    private fun publish() = Exec.main.post { listeners.forEach { it() } }

    /**
     * Changes the log. [done] gets the saved log, or null when it couldn't be saved (then nothing changed).
     * [change] runs on the store's thread and must be a pure function.
     */
    fun edit(ctx: Context, done: ((MoneyData?) -> Unit)? = null, change: (MoneyData) -> MoneyData) {
        val app = ctx.applicationContext
        worker.execute {
            open(app)
            var out: MoneyData? = null
            if (state == State.READY) {
                val next = try { change(data) } catch (e: Exception) { null }
                if (next != null && (next === data || file(app).save(next))) {
                    out = next
                    if (next !== data) { data = next; summary = summarise(next) }
                }
            }
            Exec.main.post { done?.invoke(out); listeners.forEach { it() } }
        }
    }

    /** Saves an entry; [done] gets its id, or null when it couldn't be saved. */
    fun put(ctx: Context, e: MoneyEntry, done: (Long?) -> Unit) {
        var id = e.id
        edit(ctx, { d -> done(if (d == null) null else id) }) { d -> if (e.id <= 0) id = d.nextId; d.put(e) }
    }

    /** Deletes every entry, the budget, own purposes, files set aside and the key. */
    fun deleteAll(ctx: Context, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        worker.execute {
            val ok = file(app).deleteAll()
            if (ok) { data = MoneyData(); summary = summarise(data); state = State.READY; MoneyPrefs(app).movedAside = false }
            else { state = State.IDLE; open(app) }
            Exec.main.post { done(ok); listeners.forEach { it() } }
        }
    }

    /** Makes a new day's summary after midnight or a time-zone change. */
    private fun refreshDay() {
        val s = summary ?: return
        if (s.day == LocalDate.now() && s.zone == ZoneId.systemDefault()) return
        worker.execute { summary = summarise(data); publish() }
    }

    fun firstDayOfWeek(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    private fun summarise(d: MoneyData): Summary {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        return Summary(today, zone, MoneyMath.month(d.entries, YearMonth.from(today), zone), MoneyMath.spentOn(d.entries, today, zone),
            MoneyMath.spentInWeek(d.entries, today, firstDayOfWeek(), zone), d.budgetPaise, d.entries.count { it.waiting })
    }
}
