package com.nimbus.launcher.money

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.model.PayApps
import com.nimbus.launcher.nimbus
import com.nimbus.launcher.util.*

/** Every caller, including the Android Share menu, supplies suggestions only. */
class PaySheetActivity : MoneyScreen() {
    private var received = false
    private var formReady = false
    private var busy = false
    private var reportedBy: Pair<String, String>? = null
    private var pendingId = 0L
    private lateinit var amount: EditText
    private lateinit var purpose: EditText
    private lateinit var upi: EditText
    private lateinit var note: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingId = savedInstanceState?.getLong("pending") ?: 0L
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("pending", pendingId)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (isFinishing) Money.shaken = false // the lock was cancelled, so the tip waits for the next shake
        super.onDestroy()
    }

    override fun changed() {
        if (pendingId != 0L) {
            if (MoneyStore.state == MoneyStore.State.READY) review()
            else if (MoneyStore.state == MoneyStore.State.UNAVAILABLE) { toast("Check pending entries in Money"); finish() }
        } else if (!formReady) form()
    }

    private fun form() {
        formReady = true
        val share = intent.action == Intent.ACTION_SEND
        val data = runCatching {
            if (share) SharedText.parse(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
            else if (intent.action == Money.ACTION_ADD) {
                received = intent.getBooleanExtra(Money.EXTRA_RECEIVED, false)
                val value = intent.getLongExtra(Money.EXTRA_AMOUNT, 0L).takeIf(Rupees::valid)
                SharedText.Result(value, null, "", "")
            } else null
        }.getOrNull()

        column.caption("Pay & Log", 30, Palette.text, true)
        if (Money.shaken) {
            Money.shaken = false
            val sp = nimbus.prefs.sp
            if (!sp.getBoolean(SHAKE_TIP, false)) {
                sp.edit().putBoolean(SHAKE_TIP, true).apply()
                column.caption("Opened by shaking. Turn this off in Settings › Money.", 14, accent, true)
            }
        }
        if (share || received || data?.amountPaise != null) {
            column.caption("Review the suggested details. Check your bank app before logging them.", 14, accent, true)
        }
        // Only the internal receipt action can name a reporting app. Shared text has no trusted origin.
        val source = if (received && !share) runCatching { intent.getStringExtra(Money.EXTRA_FROM) }.getOrNull()?.takeIf(MoneyNotice::isSource) else null
        if (source != null) {
            val line = column.caption("", 14)
            Exec.io.execute {
                val name = SharedText.clean(PayApps.label(this, source), Limits.APP_NAME)
                Exec.ui { reportedBy = source to name; line.text = "Reported by $name. Alerts can be wrong or forged." }
            }
        }
        val modes = column.row()
        val out = modes.action("Spent") { received = false; updateMode() }
        val incoming = modes.action("Received") { received = true; updateMode() }

        column.caption("Amount in rupees", 15, Palette.text, true)
        amount = field("₹ 0.00", 12, data?.amountPaise?.let(Rupees::plain).orEmpty(), true)
        column.place(amount)
        column.caption("What was it for?", 15, Palette.text, true)
        purpose = field("e.g. Lunch", Purposes.MAX_LEN)
        column.place(purpose)
        column.purposeChips(purpose)
        note = field("Private note (optional)", Limits.NOTE, data?.note.orEmpty())
        column.place(note)
        upi = field("Recipient UPI ID (optional)", Limits.UPI_ID, data?.upiId.orEmpty())
        column.place(upi)
        val explain = column.caption("Without a UPI ID, enter the details in your payment app. Your purpose and note stay private.")
        val apps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.place(apps, 0)
        payApps(apps)
        val save = column.action("Log spent only") { submit(null) }
        column.action("Cancel", color = subtle) { finish() }
        modeChanged = {
            out.text = if (received) "Spent" else "✓ Spent"
            incoming.text = if (received) "✓ Received" else "Received"
            for (v in listOf(upi, explain, apps)) v.visibility = if (received) View.GONE else View.VISIBLE
            save.text = if (received) "Log received" else "Log spent only"
        }
        updateMode()
    }

    private var modeChanged: () -> Unit = {}
    private fun updateMode() = modeChanged()

    private class PayApp(val pkg: String, val label: String, val icon: Bitmap?)

    /** One tap on an app saves the entry as pending and opens that app. The preferred app comes first. */
    private fun payApps(box: LinearLayout) {
        box.caption("Pay with", 15, Palette.text, true)
        val status = box.caption("Looking for payment apps…")
        val prefs = nimbus.prefs
        val hidden = prefs.hiddenApps + if (secure) emptySet() else prefs.lockedApps
        val preferred = prefs.payApp
        Exec.io.execute {
            // Only visible, known payment packages, plus the one the user picked in Settings
            val found = (PayApps.KNOWN + preferred).distinct().filter { it.isNotEmpty() }.sortedBy { it != preferred }.mapNotNull { pkg ->
                if (hidden.any { it.startsWith("$pkg/") }) return@mapNotNull null
                runCatching {
                    if (packageManager.getLaunchIntentForPackage(pkg) == null) null
                    else PayApp(pkg, SharedText.clean(PayApps.label(this, pkg), Limits.APP_NAME), icon(pkg))
                }.getOrNull()
            }
            val scan = found.firstOrNull()?.let { PayApps.scanShortcut(this, it.pkg) }
            Exec.ui {
                if (isFinishing || isDestroyed) return@ui
                if (found.isEmpty()) { status.text = "No supported payment app found. You can still log the expense."; return@ui }
                box.removeView(status)
                val icons = box.strip()
                found.forEach { icons.addView(appButton(it)) }
                val first = found.first()
                box.action("Scan QR with ${first.label}") { submit(first, scan = true, shortcut = scan) }
                if (scan == null) box.caption("Opens the app. Going straight to its scanner needs Tubelight as your Home app and a scan shortcut in ${first.label}.")
                if (BuildConfig.GESTURES && SysActions.gestureServiceEnabled(this))
                    box.caption("Tubelight Gestures is on. Some payment apps restrict accessibility services.")
            }
        }
    }

    private fun icon(pkg: String): Bitmap? = runCatching {
        val size = 48.dp
        val d = packageManager.getApplicationIcon(pkg)
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, size, size); d.draw(Canvas(it)) }
    }.getOrNull()

    private fun appButton(app: PayApp) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(6.dp, 10.dp, 6.dp, 10.dp)
        background = RippleDrawable(android.content.res.ColorStateList.valueOf(accent.withAlpha(0.20f)), card(), null)
        addView(ImageView(context).apply { setImageBitmap(app.icon) }, LinearLayout.LayoutParams(48.dp, 48.dp))
        addView(TextView(context).apply {
            text = app.label
            textSize = 12.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Palette.text)
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = 6.dp })
        contentDescription = "Pay with ${app.label}"
        filterTouchesWhenObscured = true
        isFocusable = true
        setOnClickListener { if (active) submit(app) }
        layoutParams = LinearLayout.LayoutParams(88.dp, MATCH).apply { marginEnd = 8.dp }
    }

    /** Logs only ([app] null), or saves a pending entry and opens [app]: its scanner when [scan], otherwise the app. */
    private fun submit(app: PayApp?, scan: Boolean = false, shortcut: ShortcutInfo? = null) {
        if (busy) return
        val value = Rupees.parse(amount.text.toString())
        if (value == null) {
            amount.error = "Enter ₹0.01 to ₹10,00,000 with up to two decimal places"
            amount.requestFocus()
            return
        }
        val why = Purposes.clean(purpose.text.toString())
        if (why.isBlank()) { purpose.error = "Enter or choose a purpose"; purpose.requestFocus(); return }
        val id = if (received) "" else upi.text.toString().trim()
        if (id.isNotEmpty() && !UpiLink.validId(id)) {
            upi.error = "Check this UPI ID or leave it blank"
            upi.requestFocus()
            return
        }
        val entry = MoneyEntry(0, value, received, why, SharedText.clean(note.text.toString(), Limits.NOTE), id,
            app = app?.pkg ?: reportedBy?.first?.takeIf { received }.orEmpty(),
            appName = app?.label ?: reportedBy?.second?.takeIf { received }.orEmpty(),
            time = System.currentTimeMillis(), waiting = app != null)
        when {
            app == null -> save(entry)
            // Nothing leaves Tubelight here: the app just opens
            scan && shortcut != null -> save(entry) { startScan(shortcut) || openApp(app.pkg) }
            scan || id.isEmpty() -> save(entry) { openApp(app.pkg) }
            else -> confirmApp(entry, app)
        }
    }

    private fun openApp(pkg: String): Boolean = packageManager.getLaunchIntentForPackage(pkg)?.let { safeStart(it) } == true

    private fun startScan(si: ShortcutInfo): Boolean = try {
        getSystemService(LauncherApps::class.java).startShortcut(si, null, null)
        true
    } catch (_: Exception) { false }

    /** A UPI ID was typed or shared: shows exactly what goes to the app before anything is sent. */
    private fun confirmApp(entry: MoneyEntry, app: PayApp) {
        busy = true
        Exec.io.execute {
            // No implicit UPI broadcast. The package must handle the link itself before anything goes to it.
            val launch = runCatching {
                Intent(Intent.ACTION_VIEW, Uri.parse(UpiLink.build(entry.who, "", entry.amountPaise, ""))).setPackage(app.pkg)
                    .takeIf { it.resolveActivity(packageManager)?.packageName == app.pkg }
            }.getOrNull()
            Exec.ui {
                busy = false
                if (!active) return@ui
                if (launch == null) {
                    toast("${app.label} can't open UPI links. Clear the UPI ID to open it directly.")
                    return@ui
                }
                show(alert()
                    .setTitle("Open ${app.label}?")
                    .setMessage("${app.pkg}\n\n${Rupees.format(entry.amountPaise)} · ${entry.purpose}\n\nSend the amount and UPI ID to this app?\n\n${entry.who}\n\nVerify the recipient before paying.\n\nThe entry will stay pending until you confirm it.")
                    .setPositiveButton("Open app") { _, _ -> save(entry) { safeStart(launch) } }
                    .setNegativeButton("Cancel", null))
            }
        }
    }

    /** [open] runs only after the pending entry is safely saved. */
    private fun save(entry: MoneyEntry, open: (() -> Boolean)? = null) {
        if (busy || !active) return
        busy = true
        MoneyStore.put(this, entry) { id ->
            busy = false
            if (id == null) { toast("Couldn't save. Nothing was opened."); return@put }
            if (open == null) {
                toast("Saved in Money")
                finish()
            } else {
                pendingId = id
                if (active && !open()) toast("App unavailable. You can remove the pending entry.")
            }
        }
    }

    private fun review() {
        val entry = MoneyStore.data.waiting.firstOrNull { it.id == pendingId } ?: run { finish(); return }
        clearPage()
        column.caption("Did you pay?", 28, Palette.text, true)
        val box = column.panel()
        box.caption(Rupees.format(entry.amountPaise), 28, Palette.text, true)
        box.caption(listOf(entry.purpose, entry.who, entry.appName).filter(String::isNotBlank).joinToString(" · "), 17)
        box.caption("Check your payment app. Pending entries stay out of spending totals.")
        column.action("Yes, mark paid", true) { resolve(entry, true) }
        column.action("Keep pending") { finish() }
        column.action("Remove unpaid entry", color = danger) { resolve(entry, false) }
    }

    private fun resolve(entry: MoneyEntry, paid: Boolean) {
        if (busy) return
        busy = true
        MoneyStore.edit(this, { result ->
            busy = false
            if (result != null) finish() else toast("Couldn't update entry")
        }) { d ->
            if (entry !in d.waiting) d else if (paid) d.confirm(entry.id) else d.remove(entry.id)
        }
    }

    private companion object { const val SHAKE_TIP = "shake_tip_seen" }
}
