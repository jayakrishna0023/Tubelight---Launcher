package com.nimbus.launcher.money

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.util.*
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Money history and usage. A payment app result is never proof that money moved. */
class MoneyActivity : MoneyScreen() {
    private var month = YearMonth.now()
    private var query = ""
    private var received: Boolean? = null
    private var purpose: String? = null
    private var pickedDay = -1
    private var openEntry = 0L
    /** Where the user asked the CSV file to go. Written once Money is unlocked again. */
    private var exportTo: Uri? = null
    private val adapter by lazy { Rows() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openEntry = runCatching { intent.getLongExtra(Money.EXTRA_ENTRY, 0L) }.getOrDefault(0L)
        else exportTo = savedInstanceState.getString("export")?.let(Uri::parse)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        exportTo?.let { outState.putString("export", it.toString()) } // the file's address, nothing from the log
        super.onSaveInstanceState(outState)
    }

    /** The page is the list's header, so a log of any length only ever makes the rows on screen. */
    override fun container(): ViewGroup = ListView(this).also {
        it.divider = null
        it.selector = ColorDrawable(Color.TRANSPARENT)
        it.itemsCanFocus = true
        column.layoutParams = AbsListView.LayoutParams(MATCH, WRAP)
        it.addHeaderView(column, null, false)
        it.adapter = adapter
    }

    override fun changed() {
        clearPage()
        column.caption("Money", 32, Palette.text, true)
        if (!secure) column.caption("Set a screen lock on this phone to protect access to Money.", color = danger)
        when (MoneyStore.state) {
            MoneyStore.State.READY -> {
                val data = MoneyStore.data
                exportTo?.let { exportTo = null; writeCsv(it, data) }
                val wanted = data.entries.firstOrNull { it.id == openEntry }
                openEntry = 0L
                if (wanted != null) month = YearMonth.from(MoneyMath.day(wanted.time, ZoneId.systemDefault()))
                render(data)
                if (wanted != null) details(wanted)
            }
            MoneyStore.State.UNAVAILABLE -> {
                adapter.set(emptyList())
                column.caption("Couldn't unlock your log. Your entries are unchanged.")
                column.action("Retry") { MoneyStore.load(this) }
            }
            else -> { adapter.set(emptyList()); column.caption("Opening encrypted history…") }
        }
    }

    private fun render(data: MoneyData) {
        if (MoneyPrefs(this).movedAside) {
            column.caption("An older log couldn't be read. Its encrypted file has been kept separately.", color = danger)
            column.action("OK, hide this message", color = subtle) { MoneyPrefs(this).movedAside = false; changed() }
        }
        column.action("＋  Pay or log an entry", true) { startActivity(Money.addIntent(this)) }
        val zone = ZoneId.systemDefault()
        val totals = MoneyMath.month(data.entries, month, zone)
        val hero = column.panel()
        hero.caption(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), 17, accent, true)
        hero.caption(Rupees.format(totals.spent), 31, Palette.text, true)
        hero.caption("Spent   ·   ${Rupees.format(totals.received)} received", 15)
        if (data.budgetPaise > 0) {
            val left = data.budgetPaise - totals.spent
            hero.caption(if (left >= 0) "${Rupees.format(left)} left of ${Rupees.format(data.budgetPaise)}"
                else "${Rupees.format(-left)} over budget", 15, if (left >= 0) accent else danger, true)
        }
        val navigation = column.row()
        navigation.action("‹ Previous") { go(month.minusMonths(1)) }
        if (month < YearMonth.now()) navigation.action("Next ›") { go(month.plusMonths(1)) }
        else navigation.action("Budget") { budget(data.budgetPaise) }

        val pending = data.waiting
        if (pending.isNotEmpty()) {
            column.caption("Pending · all months", 19, Palette.text, true)
            column.caption("Excluded from totals. Tap to confirm or remove.")
            pendingList(pending)
        }
        if (totals.spent > 0) dayChart(totals, zone)
        if (totals.purposes.isNotEmpty()) {
            val breakdown = column.panel()
            breakdown.caption("Spending by purpose", 18, Palette.text, true)
            for (share in totals.purposes.take(6)) {
                breakdown.caption("${share.purpose}  ·  ${Rupees.format(share.paise)}  ·  ${MoneyMath.percent(share.paise, totals.spent)}", 15)
                val track = LinearLayout(this).apply { background = card(Palette.fill) }
                track.addView(View(this).apply { background = card(accent) },
                    LinearLayout.LayoutParams(0, 6.dp, share.fraction))
                track.weightSum = 1f
                breakdown.place(track, 5)
            }
        }
        column.caption(if (query.isEmpty()) "History" else "Search results · all months", 21, Palette.text, true)
        val actions = column.row()
        actions.action("Find entries") { search() }
        actions.action("Privacy") { privacy(data) }
        if (query.isNotEmpty()) column.action("Clear search · $query") { query = ""; changed() }
        val scope = (if (query.isNotEmpty()) MoneyMath.filter(data.entries, MoneyMath.Filter(query))
            else MoneyMath.inMonth(data.entries, month, zone)).filterNot { it.waiting }
        filters(scope)
        val filter = MoneyMath.Filter(received = received, purpose = purpose)
        val rows = MoneyMath.filter(scope, filter)
        if (rows.isEmpty()) column.caption(if (query.isNotEmpty() || filter.active) "No matching entries" else "No confirmed entries this month")
        else if (filter.active || query.isNotEmpty()) {
            val parts = listOf(MoneyMath.spent(rows) to "spent", MoneyMath.received(rows) to "received").filter { it.first > 0 }
            column.caption("${rows.size} ${if (rows.size == 1) "entry" else "entries"} · " + parts.joinToString(" · ") { "${Rupees.format(it.first)} ${it.second}" })
        }
        adapter.set(rows)
    }

    private fun go(m: YearMonth) {
        month = m
        pickedDay = -1
        query = ""
        received = null
        purpose = null
        changed()
    }

    private fun filters(scope: List<MoneyEntry>) {
        if (scope.isEmpty() && received == null && purpose == null) return
        val chips = column.strip()
        chips.chip("Spent", received == false) { received = if (received == false) null else false; changed() }
        chips.chip("Received", received == true) { received = if (received == true) null else true; changed() }
        val names = MoneyMath.purposes(scope)
        val on = purpose
        for (name in if (on == null || on in names) names else listOf(on) + names)
            chips.chip(name, on == name) { purpose = if (on == name) null else name; changed() }
    }

    private fun dayChart(totals: MoneyMath.Month, zone: ZoneId) {
        val short = DateTimeFormatter.ofPattern("d MMM")
        val long = DateTimeFormatter.ofPattern("d MMMM")
        val today = LocalDate.now(zone)
        val todayAt = if (YearMonth.from(today) == month) today.dayOfMonth - 1 else -1
        val top = totals.days.indices.maxByOrNull { totals.days[it] } ?: return
        if (pickedDay !in totals.days.indices) pickedDay = -1
        fun line(day: Int) = if (day < 0) "Most on ${month.atDay(top + 1).format(short)}: ${Rupees.format(totals.days[top])}. Tap a bar for its amount."
            else "${month.atDay(day + 1).format(short)}${if (day == todayAt) " (today)" else ""}: ${Rupees.format(totals.days[day])}"
        val panel = column.panel()
        panel.caption("Spent per day", 18, Palette.text, true)
        val status = panel.caption(line(pickedDay), 15)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val chart = DayBarsView(this, totals.days, todayAt, accent, subtle, pickedDay) { pickedDay = it; status.text = line(it) }
        chart.contentDescription = "Bar chart of spending per day in ${month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))}. " +
            "${totals.days.count { it > 0 }} days with spending. Most on ${month.atDay(top + 1).format(long)}, ${Rupees.format(totals.days[top])}. " +
            (if (todayAt >= 0) "Today, ${Rupees.format(totals.days[todayAt])}. " else "") + "Tap to go through the days."
        panel.place(chart, 10)
    }

    // ---------------------------------------------------------------- entries

    private val stamp = DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm")
    private fun date(e: MoneyEntry) = Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).format(stamp)
    private fun label(e: MoneyEntry) = "${if (e.waiting) "Pending" else if (e.received) "Received" else "Spent"} ${Rupees.format(e.amountPaise)}"

    /** One entry's card. Reused while scrolling. */
    private inner class Row(context: Context) : LinearLayout(context) {
        private val title: TextView
        private val info: TextView
        private var entry: MoneyEntry? = null
        init {
            orientation = VERTICAL
            val box = panel()
            title = box.caption("", 17, Palette.text, true)
            info = box.caption("")
            box.filterTouchesWhenObscured = true
            box.isFocusable = true
            box.setOnClickListener { entry?.let { if (active) details(it) } }
        }
        fun bind(e: MoneyEntry) {
            entry = e
            title.text = label(e)
            title.setTextColor(if (e.received) accent else Palette.text)
            info.text = listOf(e.purpose, e.who, e.appName, date(e), if (e.auto) "Added automatically" else "").filter { it.isNotBlank() }.joinToString(" · ")
        }
    }

    private inner class Rows : BaseAdapter() {
        private var items: List<MoneyEntry> = emptyList()
        fun set(next: List<MoneyEntry>) { items = next; notifyDataSetChanged() }
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id
        override fun hasStableIds() = true
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = false // the card inside takes the tap
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (convertView as? Row ?: Row(this@MoneyActivity)).also { it.bind(items[position]) }
    }

    private fun pendingList(rows: List<MoneyEntry>) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.place(box, 0)
        fun more(start: Int) {
            val end = minOf(rows.size, start + 10)
            rows.subList(start, end).forEach { e -> box.addView(Row(this).apply { bind(e) }, LinearLayout.LayoutParams(MATCH, WRAP)) }
            if (end < rows.size) box.action("Show older pending entries") { box.removeViewAt(box.childCount - 1); more(end) }
        }
        more(0)
    }

    /** A dialog's own column, with the same buttons as the page. */
    private fun sheet() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(20.dp, 4.dp, 20.dp, 8.dp)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    private fun scrolling(v: View) = ScrollView(this).apply { addView(v, MATCH, WRAP) }

    private fun details(e: MoneyEntry) {
        val box = sheet()
        box.caption(listOf(e.purpose, e.who, e.note, e.appName, date(e)).filter { it.isNotBlank() }.joinToString("\n"), 16, Palette.text)
        if (e.auto) box.caption("Added automatically from an alert, which can be wrong or forged. Check your bank app.", 14, danger)
        if (e.waiting) {
            box.caption("Check your payment app before marking this paid.")
            box.action("Mark paid", true) { closeDialogs(); change { it.confirm(e.id) } }
        }
        box.action("Edit") { edit(e) }
        box.action("Delete", color = danger) { closeDialogs(); delete(e) }
        show(alert().setTitle(label(e)).setView(scrolling(box)).setNegativeButton("Close", null))
    }

    private fun delete(e: MoneyEntry) {
        if (!active) return
        MoneyStore.edit(this, {
            if (it == null) toast("Couldn't save changes")
            else offerUndo("Deleted ${Rupees.format(e.amountPaise)} · ${e.purpose}") { change { d -> d.restore(e) } }
        }) { it.remove(e.id) }
    }

    private fun edit(e: MoneyEntry) {
        val zone = ZoneId.systemDefault()
        var incoming = e.received
        var time = e.time
        val box = sheet()
        if (!e.waiting) {
            val modes = box.row()
            var paint: () -> Unit = {}
            val out = modes.action("Spent") { incoming = false; paint() }
            val into = modes.action("Received") { incoming = true; paint() }
            paint = {
                out.choose(!incoming)
                into.choose(incoming)
            }
            paint()
        }
        val amount = field("₹ 0.00", 12, Rupees.plain(e.amountPaise), true)
        box.place(amount)
        val why = field("What was it for?", Purposes.MAX_LEN, e.purpose)
        box.place(why)
        box.purposeChips(why)
        val who = field("Paid to or from (optional)", Limits.UPI_ID, e.who)
        box.place(who)
        val note = field("Private note (optional)", Limits.NOTE, e.note)
        box.place(note)
        val day = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
        fun dateLabel() = "Date: ${MoneyMath.day(time, zone).format(day)}"
        var pick: TextView? = null
        pick = box.action(dateLabel()) {
            val d = MoneyMath.day(time, zone)
            showOver(DatePickerDialog(this, dialogTheme, { _, y, m, dom ->
                time = MoneyMath.withDate(e.time, LocalDate.of(y, m + 1, dom), zone, System.currentTimeMillis())
                pick?.text = dateLabel()
            }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
                datePicker.minDate = LocalDate.of(2000, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
                datePicker.maxDate = maxOf(System.currentTimeMillis(), time)
            })
        }
        val dialog = show(alert().setTitle("Edit entry").setView(scrolling(box)).setPositiveButton("Save", null).setNegativeButton("Cancel", null))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val paise = Rupees.parse(amount.text.toString())
            val purpose = Purposes.clean(why.text.toString())
            if (paise == null) { amount.error = "Enter ₹0.01 to ₹10,00,000 with up to two decimal places"; amount.requestFocus() }
            else if (purpose.isBlank()) { why.error = "Enter or choose a purpose"; why.requestFocus() }
            else {
                val to = SharedText.clean(who.text.toString(), Limits.UPI_ID)
                val words = SharedText.clean(note.text.toString(), Limits.NOTE)
                closeDialogs()
                change { d -> d.update(e.id) { it.copy(amountPaise = paise, received = incoming, purpose = purpose, who = to, note = words, time = time) } }
            }
        }
    }

    private fun change(update: (MoneyData) -> MoneyData) {
        if (active) MoneyStore.edit(this, { if (it == null) toast("Couldn't save changes") }, update)
    }

    private fun budget(current: Long) {
        val box = field("₹ 0.00", 12, if (current > 0) Rupees.plain(current) else "", true)
        val dialog = show(alert().setTitle("Monthly spending budget").setView(box)
            .setPositiveButton("Save", null).setNeutralButton("Clear") { _, _ -> change { it.copy(budgetPaise = 0) } }
            .setNegativeButton("Cancel", null))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = Rupees.parse(box.text.toString())
            if (value == null) box.error = "Enter ₹0.01 to ₹10,00,000"
            else { dialog.dismiss(); change { it.copy(budgetPaise = value) } }
        }
    }

    private fun search() {
        val box = field("Purpose, amount, note, app or UPI ID", 100, query)
        show(alert().setTitle("Find across all months").setView(box)
            .setPositiveButton("Find") { _, _ -> query = box.text.toString().trim(); changed() }
            .setNegativeButton("Cancel", null))
    }

    // ---------------------------------------------------------------- privacy and export

    private fun privacy(data: MoneyData) {
        val box = sheet()
        box.caption("History is encrypted on this phone and excluded from backups. Uninstalling removes it. Anyone who can see Home can see totals if you enable them.", 15)
        box.action(if (data.showWidgetTotal) "Hide widget totals" else "Show widget totals") {
            closeDialogs()
            change { it.copy(showWidgetTotal = !data.showWidgetTotal) }
        }
        box.action("Export CSV") { if (data.entries.isEmpty()) toast("Nothing to export yet") else export() }
        box.action("Erase log", color = danger) {
            show(alert().setTitle("Permanently erase Money?")
                .setMessage("All entries, pending payments, budgets and saved log files will be deleted.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Erase everything") { _, _ ->
                    hideUndo()
                    if (active) MoneyStore.deleteAll(this) { if (!it) toast("Couldn't erase the entire log") }
                })
        }
        show(alert().setTitle("Money privacy").setView(scrolling(box)).setNegativeButton("Close", null))
    }

    private fun export() {
        show(alert().setTitle("This file isn't encrypted")
            .setMessage("The CSV file will hold every entry, with names, notes and amounts. Anyone or any app that can open it can read it, and a synced folder uploads it. Delete it when you're done.\n\nYou may be asked to unlock Money again before it is saved.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Choose where to save") { _, _ ->
                if (!active) return@setPositiveButton
                val pick = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv")
                    .putExtra(Intent.EXTRA_TITLE, "tubelight-money-${LocalDate.now()}.csv")
                try { startActivityForResult(pick, PICK_FILE) } catch (_: Exception) { toast("No file picker found") }
            })
    }

    /** Comes before onResume: Money is locked again by now, so the file is written after the screen lock. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FILE || resultCode != RESULT_OK) return
        exportTo = data?.data?.takeIf { it.scheme == "content" }
        if (active && exportTo != null) changed()
    }

    private fun writeCsv(to: Uri, data: MoneyData) {
        val app = applicationContext
        Exec.io.execute {
            val ok = runCatching {
                val bytes = MoneyCsv.write(data.entries, ZoneId.systemDefault()).toByteArray(Charsets.UTF_8)
                val out = app.contentResolver.openOutputStream(to, "wt") ?: error("no stream")
                out.use { it.write(bytes) }
            }.isSuccess
            Exec.ui { app.toast(if (ok) "Saved. The file isn't encrypted." else "Couldn't save the file") }
        }
    }

    override fun finish() {
        // The screen lock wasn't passed, so nothing was exported: don't leave the empty file behind.
        // An older file picked to be replaced still has its contents, and stays.
        exportTo?.let { uri ->
            exportTo = null
            val resolver = applicationContext.contentResolver
            Exec.io.execute { runCatching {
                if (resolver.openFileDescriptor(uri, "r")?.use { it.statSize } == 0L) DocumentsContract.deleteDocument(resolver, uri)
            } }
        }
        super.finish()
    }

    private companion object { const val PICK_FILE = 1 }
}
