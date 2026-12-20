package com.nimbus.launcher.model

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.SystemClock
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.Glyph

/**
 * UPI, wallet and bank apps: the App Library's Payments group, the Pay widget and the Payments
 * results in search. Quick actions (Scan QR, Pay phone number, Bank transfer...) are the apps' own
 * launcher shortcuts, so they open exactly where the app intends.
 */
object PayApps {
    const val PREF = "pay_app"

    /** Known payment apps, most common first. */
    val KNOWN = listOf(
        "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp",
        "indwin.c3.shareapp", "com.dreamplug.androidapp", "money.super.payments", "com.naviapp", "com.mobikwik_new",
        "com.freecharge.android", "com.myairtelapp", "com.jupiter.money", "com.epifi.paisa", "com.google.android.apps.walletnfcrel",
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.csam.icici.bank.imobile", "com.snapwork.hdfc", "com.hdfcbank.payzapp",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge",
        "com.bankofbaroda.mconnect", "com.canarabank.mobility", "com.idfcfirstbank.optimus", "com.unionbank.ecommerce.mobile.android",
        "com.infrasofttech.indianBank", "com.fedbank.fedmobile", "com.paypal.android.p2pmobile"
    )
    private val WORDS = Regex("\\b(upi|bank|banking|wallet|pay|payments?)\\b")
    private val SYSTEM = listOf("com.oplus.", "com.coloros.", "com.heytap.", "com.oppo.", "com.realme.", "com.android.", "com.google.android.gms")

    fun isPayment(pkg: String, label: String): Boolean {
        if (pkg in KNOWN) return true
        if (SYSTEM.any { pkg.startsWith(it) }) return false
        return WORDS.containsMatchIn(label.lowercase())
    }

    /** Words that make search show the Payments group. */
    private val QUERY = listOf("pay", "upi", "scan", "qr", "money", "bank", "send", "balance", "recharge", "transfer", "wallet", "bill", "gpay", "phonepe", "paytm", "rupee", "₹")
    fun matchesQuery(q: String): Boolean {
        val s = q.trim().lowercase()
        return s.length >= 2 && QUERY.any { it.startsWith(s) || s.startsWith(it) || s.contains(it) }
    }

    fun apps(L: Launcher): List<AppInfo> = L.model.visibleApps
        .filter { !it.isWork && isPayment(it.pkg, it.label) }
        .sortedBy { KNOWN.indexOf(it.pkg).let { i -> if (i < 0) 999 else i } }

    /** The app Scan & Pay uses: chosen in Settings, otherwise the first installed one (Google Pay, PhonePe, Paytm...). */
    fun preferred(L: Launcher): AppInfo? {
        val all = apps(L)
        val chosen = L.prefs.sp.getString(PREF, "") ?: ""
        return all.firstOrNull { it.pkg == chosen } ?: all.firstOrNull()
    }

    class Action(val label: String, val glyph: Glyph, val app: AppInfo, val shortcut: ShortcutInfo?, val rank: Int)

    private fun classify(si: ShortcutInfo): Pair<Glyph, Int>? {
        val s = ((si.shortLabel ?: si.longLabel ?: "").toString() + " " + si.id).lowercase()
        return when {
            "scan" in s || "qr" in s -> Glyph.QR to 0
            "phone" in s || "contact" in s || "to_" in s || "pay " in s && "bill" !in s -> Glyph.PERSON to 1
            "bank" in s || "transfer" in s || "self" in s -> Glyph.SHARE to 2
            "balance" in s -> Glyph.INFO to 3
            "recharge" in s || "bill" in s -> Glyph.PHONE to 4
            "add money" in s || "add_money" in s || "wallet" in s -> Glyph.PLUS to 5
            "history" in s || "passbook" in s || "transaction" in s -> Glyph.LIST to 6
            else -> null
        }
    }

    /**
     * The Scan QR shortcut [pkg] publishes itself, or null when it has none or Tubelight isn't the
     * default Home app (Android only shows shortcuts to that one). Binder calls: not for the UI thread.
     */
    fun scanShortcut(ctx: Context, pkg: String): ShortcutInfo? = try {
        val la = ctx.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) null else {
            val q = LauncherApps.ShortcutQuery().setPackage(pkg)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            la.getShortcuts(q, Process.myUserHandle())?.firstOrNull { it.isEnabled && it.`package` == pkg && classify(it)?.second == 0 }
        }
    } catch (e: Exception) { null }

    @Volatile private var cache: List<Action> = emptyList()
    @Volatile private var cacheKey = ""
    @Volatile private var cachedAt = 0L

    /**
     * Quick actions from the payment apps' own shortcuts, best first: the preferred app's actions,
     * then other apps' Scan QR. Binder calls, so results are cached for 10 minutes.
     */
    fun actions(L: Launcher): List<Action> {
        val pref = preferred(L) ?: return emptyList()
        val all = apps(L)
        val key = pref.key + "|" + all.joinToString(",") { it.key }
        val now = SystemClock.elapsedRealtime()
        if (key == cacheKey && now - cachedAt < 10 * 60_000L) return cache
        val out = ArrayList<Action>()
        fun add(app: AppInfo, onlyScan: Boolean) {
            val list = try { L.model.shortcutsFor(app) } catch (e: Exception) { emptyList() }
            for (si in list) {
                val (g, r) = classify(si) ?: continue
                if (onlyScan && r != 0) continue
                if (out.any { it.rank == r && it.app.pkg == app.pkg }) continue
                out += Action((si.shortLabel ?: si.longLabel ?: "").toString(), g, app, si, r + if (app.pkg == pref.pkg) 0 else 10)
            }
        }
        add(pref, false)
        for (a in all) if (a.pkg != pref.pkg) add(a, true)
        val sorted = out.sortedBy { it.rank }
        cache = sorted; cacheKey = key; cachedAt = now
        return sorted
    }

    fun invalidate() { cachedAt = 0L }

    /** The best Scan & Pay action, or null when no payment app offers one. */
    fun scan(L: Launcher): Action? = actions(L).firstOrNull { it.glyph == Glyph.QR }

    /** Runs an action: the app's shortcut, or the app itself. */
    fun run(L: Launcher, a: Action) {
        if (a.shortcut != null) com.nimbus.launcher.ui.HomeShortcuts.run(L, a.app, a.shortcut)
        else L.launchApp(a.app, null)
    }

    /** Opens the preferred payment app's scanner, or the app, or tells the user none is installed. */
    fun scanAndPay(L: Launcher) {
        val s = scan(L)
        if (s != null) { run(L, s); return }
        val p = preferred(L)
        if (p != null) L.launchApp(p, null)
        else android.widget.Toast.makeText(L, "No UPI app found. Install Google Pay, PhonePe or Paytm.", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun label(ctx: Context, pkg: String): String = try {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }
}
