package com.nimbus.launcher.island

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import com.nimbus.launcher.NimbusApp
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.util.Prefs

/**
 * Dynamic Island for the realme narzo 50 Pro's top-left punch-hole camera (works with any
 * punch-hole: it reads the display cutout). Drawn by the Tubelight Gestures accessibility service as
 * a tiny overlay window that is only as big as the island, so touches elsewhere pass through.
 *
 * Shows: music (compact + expanded player), incoming notifications, charging, ringer mode.
 * Costs nothing while idle: no timers, no animation, one small window.
 */
/** [overlay] = hosted by the notification listener in a "Display over other apps" window (no accessibility, so bank apps open). */
class DynamicIsland(private val svc: android.app.Service, val overlay: Boolean = false) {
    enum class Kind { HIDDEN, IDLE, MUSIC, MUSIC_EXPANDED, NOTIF, CHARGING, RINGER, PREVIEW, LIVE, AUDIO, LOWBAT, UNLOCK, STATUS }

    /** A short pill: money received or paid, a Mode turning on, the phone locking. */
    var statusGlyph = com.nimbus.launcher.util.Glyph.CHECK; private set
    var statusText = ""; private set
    var statusColor = 0xFF30D158.toInt(); private set
    private var statusIntent: PendingIntent? = null
    private val statusPaint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    fun showStatus(g: com.nimbus.launcher.util.Glyph, text: String, color: Int, ms: Long, intent: PendingIntent? = null) {
        statusGlyph = g; statusText = text; statusColor = color; statusIntent = intent
        if (kind == Kind.STATUS) { transientUntil = SystemClock.uptimeMillis() + ms; apply(force = true); view.invalidate() }
        else show(Kind.STATUS, ms)
    }

    private val modeListener: () -> Unit = {
        main.post {
            val M = com.nimbus.launcher.util.Modes
            val m = M.current(svc)
            if (prefs.islandLive) showStatus(M.glyph(m), if (m == M.NORMAL) "Personal" else "${M.title(m)} on", if (m == M.NORMAL) 0xFF0A84FF.toInt() else M.color(m), 2200)
        }
    }

    private val AMOUNT = Regex("(?:₹|rs\\.?|inr)\\s?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)
    private val RECEIVED = Regex("\\b(received|credited|paid you|sent you|added to your)\\b", RegexOption.IGNORE_CASE)
    private val PAID = Regex("\\b(paid|debited|sent|spent|payment of|successful)\\b", RegexOption.IGNORE_CASE)
    private val SMS = setOf("com.google.android.apps.messaging", "com.android.mms", "com.oplus.mms", "com.samsung.android.messaging")

    /** "₹500 received" / "₹120 paid" pill for UPI, bank and bank-SMS notifications. */
    private fun paymentPill(pkg: String, label: String, title: String, text: String, intent: PendingIntent?): Boolean {
        if (pkg !in SMS && !com.nimbus.launcher.model.PayApps.isPayment(pkg, label)) return false
        val all = "$title $text"
        val amt = AMOUNT.find(all)?.groupValues?.get(1) ?: return false
        return when {
            RECEIVED.containsMatchIn(all) -> { showStatus(com.nimbus.launcher.util.Glyph.CHECK, "₹$amt received", 0xFF30D158.toInt(), 4200, intent); true }
            PAID.containsMatchIn(all) -> { showStatus(com.nimbus.launcher.util.Glyph.SHARE, "₹$amt paid", 0xFFFF9F0A.toInt(), 3600, intent); true }
            else -> false
        }
    }

    /** An ongoing "Live Activity" taken from another app's ongoing notification. */
    class Live(
        val type: Int, val pkg: String, val icon: Bitmap?, val title: String, val text: String,
        val whenMs: Long, val chrono: Boolean, val countDown: Boolean, val progress: Int, val max: Int, val intent: PendingIntent?
    ) {
        companion object { const val CALL = 0; const val TIMER = 1; const val NAV = 2; const val PROGRESS = 3 }
    }

    class Notif(
        val key: String, val pkg: String, val app: String, val title: String, val text: String,
        val icon: Bitmap?, val avatar: Drawable?, val intent: PendingIntent?, val autoCancel: Boolean, val hidden: Boolean
    )

    private val app = svc.applicationContext as NimbusApp
    private val prefs: Prefs get() = app.prefs
    private val main = Handler(Looper.getMainLooper())
    private val wm = svc.getSystemService(WindowManager::class.java)
    private val km = svc.getSystemService(KeyguardManager::class.java)
    private val density = svc.resources.displayMetrics.density
    fun dp(v: Float) = v * density

    val view = IslandView(svc, this)
    private val lp = WindowManager.LayoutParams(
        1, 1,
        if (overlay) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        setFitInsetsTypes(0)
        title = "NimbusIsland"
    }
    private var attached = false

    // ---------------------------------------------------------------- geometry (px)
    var screenW = 1080f; private set
    var holeCx = 0f; private set
    var holeCy = 0f; private set
    var holeR = 0f; private set
    var pillH = 0f; private set

    // ---------------------------------------------------------------- state
    var kind = Kind.HIDDEN; private set
    var notif: Notif? = null; private set
    var chargeLevel = 0; private set
    var ringerMode = AudioManager.RINGER_MODE_NORMAL; private set
    var live: Live? = null; private set
    var audioName = ""; private set
    private var audioPrimed = false
    private val audioCb = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) {
            if (!audioPrimed) { audioPrimed = true; return } // the first call just lists what is already connected
            val d = added?.firstOrNull { it.isSink && it.type in HEADPHONES } ?: return
            if (!prefs.islandLive) return
            audioName = d.productName?.toString()?.takeIf { it.isNotBlank() && it != android.os.Build.MODEL } ?: "Headphones"
            show(Kind.AUDIO, 2600)
        }
    }
    private val liveRecompute = Runnable { computeLive() }
    private val liveListener: () -> Unit = { main.removeCallbacks(liveRecompute); main.postDelayed(liveRecompute, 150) }
    private var transient: Kind? = null
    private var transientUntil = 0L
    private var expanded = false
    private var expandedUntil = 0L
    private var fullscreen = false
    private var landscape = false
    private var started = false
    private val recentKeys = LinkedHashMap<String, Long>()
    private val labelCache = HashMap<String, Pair<String, Bitmap?>>()

    private val tick = Runnable { apply() }
    private val musicListener: () -> Unit = { main.post { apply(); view.invalidate() } }
    private val notifListener: (StatusBarNotification, NotificationListenerService.RankingMap?) -> Unit = { sbn, rank -> main.post { onNotification(sbn, rank) } }
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k != null && k.startsWith("island")) main.post { measure(); apply(force = true) }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> if (prefs.islandCharging) {
                    chargeLevel = batteryLevel()
                    show(Kind.CHARGING, 2800)
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val m = i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL)
                    if (m != ringerMode) { ringerMode = m; show(Kind.RINGER, 1900) }
                }
                Intent.ACTION_USER_PRESENT -> {
                    com.nimbus.launcher.service.HomeGuard.onUnlock(svc)
                    if (prefs.islandLive) show(Kind.UNLOCK, 1000) else apply()
                }
                Intent.ACTION_SCREEN_ON -> {
                    // Wake animation over the lock screen: the island drops a padlock (it swings open on unlock)
                    val locked = try { km.isKeyguardLocked } catch (e: Exception) { false }
                    if (locked && prefs.sp.getBoolean("wake_anim", true)) try { WakeDots(svc, holeCx, holeCy, overlay).play() } catch (_: Exception) {}
                    if (prefs.islandLive && locked) showStatus(com.nimbus.launcher.util.Glyph.LOCK, "${batteryLevel()}%", 0xFFFFFFFF.toInt(), 1500) else apply()
                }
                Intent.ACTION_BATTERY_LOW -> if (prefs.islandCharging) { chargeLevel = batteryLevel(); show(Kind.LOWBAT, 3200) }
            }
        }
    }

    // ---------------------------------------------------------------- lifecycle

    fun start() {
        if (started) return
        started = true
        ringerMode = svc.getSystemService(AudioManager::class.java)?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        landscape = svc.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        measure()
        view.setOnApplyWindowInsetsListener { _, insets ->
            // Hide in full-screen apps (videos, games, camera) where the status bar is hidden
            // Only trust this when the status bar source is actually reported to our window
            // (overlays above the status bar never receive it and would look "full-screen" forever).
            val provided = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top > 0
            val fs = provided && !insets.isVisible(WindowInsets.Type.statusBars())
            if (fs != fullscreen) { fullscreen = fs; apply() }
            insets
        }
        try { wm.addView(view, lp); attached = true } catch (e: Exception) { attached = false }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        try { svc.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED) } catch (_: Exception) {}
        NowPlaying.addListener(svc, musicListener)
        com.nimbus.launcher.util.Modes.addListener(modeListener)
        BadgeService.postListeners.addIfAbsent(notifListener)
        BadgeService.changeListeners.addIfAbsent(liveListener)
        try { svc.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(audioCb, main) } catch (_: Exception) {}
        prefs.sp.registerOnSharedPreferenceChangeListener(prefListener)
        computeLive()
        apply(force = true)
    }

    fun stop() {
        if (!started) return
        started = false
        main.removeCallbacks(tick)
        try { svc.unregisterReceiver(receiver) } catch (_: Exception) {}
        NowPlaying.removeListener(musicListener)
        com.nimbus.launcher.util.Modes.removeListener(modeListener)
        headsUpOff = null
        com.nimbus.launcher.util.HeadsUp.set(svc, true)
        BadgeService.postListeners.remove(notifListener)
        BadgeService.changeListeners.remove(liveListener)
        try { svc.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(audioCb) } catch (_: Exception) {}
        main.removeCallbacks(liveRecompute)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        view.stopAnimations()
        if (attached) try { wm.removeView(view) } catch (_: Exception) {}
        attached = false
    }

    fun onConfigurationChanged(c: Configuration) {
        val l = c.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (l != landscape) { landscape = l; measure(); apply(force = true) }
    }

    /** Finds the camera hole from the display cutout (realme: a 150×115 px box in the top-left corner). */
    private fun measure() {
        val disp = try { svc.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) } catch (e: Exception) { null }
        screenW = (disp?.mode?.physicalWidth ?: svc.resources.displayMetrics.widthPixels).toFloat()
        if (disp != null && (disp.rotation == 1 || disp.rotation == 3)) screenW = (disp.mode?.physicalHeight ?: screenW.toInt()).toFloat()
        val cut = disp?.cutout?.boundingRectTop
        val statusH = run {
            val id = svc.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (id != 0) svc.resources.getDimensionPixelSize(id).toFloat() else dp(32f)
        }
        val scale = prefs.islandSize.coerceIn(60, 160) / 100f
        // realme / OPPO / OnePlus publish the exact punch-hole: ro.oplus.display.screenhole.positon = "l,t:r,b"
        // (narzo 50 Pro 5G: "72,39:139,106" → a 67 px camera centred at 105.5 × 72.5).
        val exact = screenHole()
        var pad = dp(4f)
        if (exact != null && !landscape) {
            holeCx = exact.centerX()
            holeCy = exact.centerY()
            holeR = minOf(exact.width(), exact.height()) / 2f * scale
            pad = maxOf(dp(3.5f), sysProp("ro.oplus.screenhole.border")?.toFloatOrNull() ?: 0f)
        } else if (cut != null && !cut.isEmpty) {
            holeCx = cut.exactCenterX()
            holeCy = cut.height() / 2f
            holeR = minOf(cut.width(), cut.height()) * 0.24f * scale
        } else {
            holeCx = screenW / 2f
            holeCy = statusH / 2f
            holeR = dp(9f) * scale
        }
        holeCx += dp(prefs.islandDx.toFloat())
        holeCy += dp(prefs.islandDy.toFloat())
        pillH = holeR * 2f + pad * 2f
    }

    private fun screenHole(): RectF? {
        val v = sysProp("ro.oplus.display.screenhole.positon") ?: sysProp("ro.oppo.screenhole.positon") ?: return null
        val n = Regex("-?\\d+").findAll(v).map { it.value.toFloat() }.toList()
        if (n.size < 4 || n[2] <= n[0] || n[3] <= n[1]) return null
        return RectF(n[0], n[1], n[2], n[3])
    }

    private fun sysProp(key: String): String? = try {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
    } catch (e: Throwable) { null }

    // ---------------------------------------------------------------- state machine

    private fun show(k: Kind, ms: Long) {
        transient = k
        transientUntil = SystemClock.uptimeMillis() + ms
        apply()
    }

    private fun desired(): Kind {
        if (!prefs.islandEnabled || landscape || fullscreen) return Kind.HIDDEN
        val now = SystemClock.uptimeMillis()
        transient?.let { if (now < transientUntil) return it }
        transient = null
        val t = if (prefs.islandMusic) NowPlaying.track else null
        if (t != null && expanded && now < expandedUntil) return Kind.MUSIC_EXPANDED
        expanded = false
        val lv = if (prefs.islandLive) live else null
        if (lv != null && lv.type == Live.CALL) return Kind.LIVE
        if (t != null && t.playing) return Kind.MUSIC
        if (lv != null) return Kind.LIVE
        return if (prefs.islandIdle) Kind.IDLE else Kind.HIDDEN
    }

    private var headsUpOff: Boolean? = null
    /** realme's pop-up banner is off only while the island itself shows new notifications. */
    private fun syncHeadsUp() {
        val off = started && prefs.islandEnabled && prefs.islandNotifs && prefs.islandOnlyPopups && !fullscreen && !landscape &&
            com.nimbus.launcher.util.HeadsUp.canControl(svc)
        if (off != headsUpOff) { headsUpOff = off; com.nimbus.launcher.util.HeadsUp.set(svc, !off) }
    }

    fun apply(force: Boolean = false) {
        if (!started) return
        syncHeadsUp()
        main.removeCallbacks(tick)
        val k = desired()
        if (k != kind || force) {
            val prev = kind
            kind = k
            view.morph(prev, k, rectFor(k), cornerFor(k))
        }
        val now = SystemClock.uptimeMillis()
        val next = listOfNotNull(
            transientUntil.takeIf { transient != null && it > now },
            expandedUntil.takeIf { expanded && it > now }
        ).minOrNull()
        if (next != null) main.postAtTime(tick, next + 10)
    }

    /** Camera in the middle (most phones) rather than the corner (narzo 50 Pro): grow the pill evenly both ways. */
    val centered get() = holeCx > screenW * 0.3f

    fun rectFor(k: Kind): RectF {
        val r = baseRect(k)
        if (!centered || k == Kind.NOTIF || k == Kind.MUSIC_EXPANDED || k == Kind.HIDDEN) return r
        val half = (r.right - holeCx).coerceAtMost(minOf(holeCx, screenW - holeCx) - dp(8f))
        return RectF(holeCx - half, r.top, holeCx + half, r.bottom)
    }

    private fun baseRect(k: Kind): RectF {
        val l = holeCx - pillH / 2f
        val t = holeCy - pillH / 2f
        return when (k) {
            Kind.HIDDEN -> RectF(holeCx - holeR, holeCy - holeR, holeCx + holeR, holeCy + holeR)
            Kind.IDLE -> RectF(l, t, l + pillH, t + pillH)
            Kind.MUSIC, Kind.PREVIEW -> RectF(l, t, l + pillH + dp(86f), t + pillH)
            Kind.RINGER -> RectF(l, t, l + pillH + dp(104f), t + pillH)
            Kind.LIVE -> RectF(l, t, l + pillH + dp(118f), t + pillH)
            Kind.AUDIO, Kind.LOWBAT -> RectF(l, t, (l + pillH + dp(168f)).coerceAtMost(screenW - dp(8f)), t + pillH)
            Kind.UNLOCK -> RectF(l, t, l + pillH + dp(34f), t + pillH)
            Kind.STATUS -> {
                statusPaint.textSize = 13.5f * svc.resources.displayMetrics.scaledDensity
                statusPaint.typeface = com.nimbus.launcher.util.Fonts.semibold
                RectF(l, t, (l + pillH + dp(58f) + statusPaint.measureText(statusText)).coerceAtMost(screenW - dp(8f)), t + pillH)
            }
            Kind.CHARGING -> RectF(l, t, (l + pillH + dp(176f)).coerceAtMost(screenW - dp(8f)), t + pillH)
            Kind.NOTIF -> RectF(dp(7f), dp(5f), screenW - dp(7f), dp(5f) + dp(98f))
            Kind.MUSIC_EXPANDED -> RectF(dp(7f), dp(5f), screenW - dp(7f), dp(5f) + dp(196f))
        }
    }

    fun cornerFor(k: Kind): Float = when (k) {
        Kind.NOTIF, Kind.MUSIC_EXPANDED -> dp(34f)
        else -> pillH / 2f
    }

    /** The window only covers the island (plus room for the spring overshoot), so the rest of the screen stays touchable. */
    fun setWindowBounds(r: RectF, visible: Boolean) {
        if (!attached) return
        val w = (r.right + dp(10f)).toInt().coerceIn(1, screenW.toInt())
        val h = (r.bottom + dp(10f)).toInt().coerceAtLeast(1)
        // The idle ring lets every touch through, so pulling down realme's notification shade from the
        // top-left corner keeps working; only an active island (music, notification…) takes taps.
        val touchable = visible && kind != Kind.IDLE
        val flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (lp.width == w && lp.height == h && lp.flags == flags) return
        lp.width = w; lp.height = h; lp.flags = flags
        try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- input from the view

    fun onTap(x: Float, y: Float) {
        when (kind) {
            Kind.MUSIC, Kind.PREVIEW -> expand()
            Kind.MUSIC_EXPANDED -> {
                expandedUntil = SystemClock.uptimeMillis() + 7000
                when (view.musicHit(x, y)) {
                    IslandView.HIT_PREV -> NowPlaying.previous()
                    IslandView.HIT_PLAY -> NowPlaying.playPause()
                    IslandView.HIT_NEXT -> NowPlaying.next()
                    IslandView.HIT_SEEK -> NowPlaying.track?.let { t -> if (t.duration > 0) NowPlaying.seekTo((view.seekFraction(x) * t.duration).toLong()) }
                    IslandView.HIT_OPEN -> { collapse(); NowPlaying.open(svc) }
                    else -> collapse()
                }
                apply()
            }
            Kind.NOTIF -> {
                val n = notif
                transient = null; transientUntil = 0
                apply()
                if (n != null) openNotification(n)
            }
            Kind.CHARGING, Kind.RINGER, Kind.AUDIO, Kind.LOWBAT, Kind.UNLOCK -> { transient = null; transientUntil = 0; apply() }
            Kind.STATUS -> {
                val pi = statusIntent
                transient = null; transientUntil = 0; apply()
                openPending(pi)
            }
            Kind.LIVE -> live?.let { lv ->
                if (!openPending(lv.intent)) svc.packageManager.getLaunchIntentForPackage(lv.pkg)?.let {
                    try { svc.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                }
            }
            Kind.IDLE -> view.pulse()
            Kind.HIDDEN -> {}
        }
    }

    fun onLongPress() { if (kind == Kind.MUSIC) expand() }

    fun onSwipeUp() {
        when (kind) {
            Kind.MUSIC_EXPANDED -> collapse()
            Kind.NOTIF, Kind.CHARGING, Kind.RINGER, Kind.AUDIO, Kind.LOWBAT, Kind.UNLOCK, Kind.STATUS -> { transient = null; transientUntil = 0; apply() }
            else -> {}
        }
    }

    fun onOutsideTouch() { if (kind == Kind.MUSIC_EXPANDED) collapse() }

    /** Set by the service: opens Tubelight Notification Centre (swipe down on the island, like pulling an iOS banner). */
    var onPullDown: (() -> Unit)? = null

    fun onSwipeSide() {
        transient = null; transientUntil = 0
        if (kind == Kind.MUSIC_EXPANDED) expanded = false
        apply(force = true)
    }

    fun onSwipeDown() {
        if (kind == Kind.NOTIF || kind == Kind.CHARGING || kind == Kind.RINGER || kind == Kind.AUDIO || kind == Kind.LOWBAT || kind == Kind.STATUS) { transient = null; transientUntil = 0 }
        if (kind == Kind.MUSIC_EXPANDED) collapse() else apply()
        onPullDown?.invoke()
    }

    private fun expand() {
        if (NowPlaying.track == null) return
        expanded = true
        expandedUntil = SystemClock.uptimeMillis() + 7000
        apply()
    }

    private fun collapse() { expanded = false; expandedUntil = 0; apply() }

    /** Opens the app the notification came from. Accessibility services may start activities from the background. */
    private fun openNotification(n: Notif) {
        val pi = n.intent
        var ok = false
        if (pi != null) try {
            if (Build.VERSION.SDK_INT >= 34) {
                val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(svc, 0, null, null, null, null, o.toBundle())
            } else pi.send()
            ok = true
        } catch (_: Exception) {}
        if (!ok) svc.packageManager.getLaunchIntentForPackage(n.pkg)?.let {
            try { svc.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
        if (n.autoCancel) try { BadgeService.instance?.cancelNotification(n.key) } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- notifications

    private fun onNotification(sbn: StatusBarNotification, rank: NotificationListenerService.RankingMap?) {
        if (!prefs.islandNotifs || !started) return
        val n = sbn.notification ?: return
        if (sbn.packageName == svc.packageName) return
        if (sbn.isOngoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 || (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_PROGRESS || n.category == Notification.CATEGORY_SERVICE) return
        if (rank != null) {
            val r = NotificationListenerService.Ranking()
            if (rank.getRanking(sbn.key, r)) {
                if (r.importance < NotificationManager.IMPORTANCE_DEFAULT || !r.matchesInterruptionFilter() || r.isSuspended) return
            }
        }
        val now = SystemClock.uptimeMillis()
        val seen = recentKeys[sbn.key]
        if (seen != null && ((n.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0 || now - seen < 1500)) return
        recentKeys[sbn.key] = now
        if (recentKeys.size > 40) recentKeys.remove(recentKeys.keys.first())

        val ex = n.extras
        val title = (ex.getCharSequence(Notification.EXTRA_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE_BIG))?.toString()?.trim().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val (label, icon) = appInfo(sbn.packageName)
        if (paymentPill(sbn.packageName, label, title, text, n.contentIntent)) return
        val avatar = try { n.getLargeIcon()?.loadDrawable(svc) } catch (e: Exception) { null }
        val locked = try { km.isKeyguardLocked } catch (e: Exception) { false }
        notif = Notif(sbn.key, sbn.packageName, label, title, text, icon, avatar, n.contentIntent,
            (n.flags and Notification.FLAG_AUTO_CANCEL) != 0, locked)
        if (kind == Kind.NOTIF) { transientUntil = now + 4600; view.invalidate(); apply() }
        else show(Kind.NOTIF, 4600)
    }

    private fun openPending(pi: PendingIntent?): Boolean {
        if (pi == null) return false
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(svc, 0, null, null, null, null, o.toBundle())
            } else pi.send()
            true
        } catch (e: Exception) { false }
    }

    /**
     * Picks the most important ongoing activity: a call, then a timer/stopwatch, navigation, or a download with
     * progress. Reads only the notification's own fields (title, chronometer, progress); nothing is stored.
     */
    private fun computeLive() {
        val list = try { BadgeService.instance?.activeNotifications } catch (e: Exception) { null }
        var best: Live? = null
        if (list != null) for (sbn in list) {
            val n = sbn.notification ?: continue
            if (sbn.packageName == svc.packageName) continue
            // Clock apps (Google Clock, realme Clock) draw timers in custom views without the standard
            // chronometer fields and don't always flag them ongoing: recognise them by their channel.
            val clockApp = sbn.packageName.contains("clock", true)
            val channel = (n.channelId ?: "").lowercase()
            val timerChannel = clockApp && (channel.contains("timer") || channel.contains("stopwatch"))
            if (!sbn.isOngoing && !timerChannel) continue
            val ex = n.extras
            val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
            val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
            val type = when {
                n.category == Notification.CATEGORY_CALL -> Live.CALL
                timerChannel || n.category == Notification.CATEGORY_STOPWATCH || (chrono && (n.category == Notification.CATEGORY_ALARM || clockApp)) -> Live.TIMER
                n.category == Notification.CATEGORY_NAVIGATION -> Live.NAV
                max > 0 && !indeterminate && n.category != Notification.CATEGORY_TRANSPORT -> Live.PROGRESS
                else -> -1
            }
            if (type < 0) continue
            val cur = best
            if (cur != null && cur.type <= type) continue
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                .ifEmpty { if (type == Live.TIMER) (if (channel.contains("stopwatch")) "Stopwatch" else "Timer") else "" }
            val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val showChrono = chrono || timerChannel
            // Without chronometer fields, "when" is the end time for a running timer (future) or the start time for a stopwatch (past)
            val countDown = if (chrono) ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) else n.`when` > System.currentTimeMillis()
            best = Live(type, sbn.packageName, appInfo(sbn.packageName).second, title, text, n.`when`, showChrono,
                countDown, ex.getInt(Notification.EXTRA_PROGRESS, 0), max, n.contentIntent)
        }
        live = best
        apply()
        if (kind == Kind.LIVE) view.invalidate()
    }

    /** App name + Tubelight-styled icon (falls back to the system icon). */
    private fun appInfo(pkg: String): Pair<String, Bitmap?> {
        labelCache[pkg]?.let { return it }
        val pm = svc.packageManager
        val label = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
        val icon = try {
            app.model.apps.firstOrNull { it.pkg == pkg && !it.isWork }?.let { app.model.icon(it.key) }
        } catch (e: Exception) { null } ?: try {
            val d = pm.getApplicationIcon(pkg)
            val s = dp(40f).toInt()
            Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, s, s); d.draw(Canvas(b)) }
        } catch (e: Exception) { null }
        val r = label to icon
        if (labelCache.size > 30) labelCache.clear()
        labelCache[pkg] = r
        return r
    }

    private fun batteryLevel(): Int = try {
        svc.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    } catch (e: Exception) { 0 }

    /** Settings › Dynamic Island › Preview. */
    fun preview() {
        if (NowPlaying.track != null) { expand(); return }
        show(Kind.PREVIEW, 3000)
    }

    companion object {
        @Volatile var current: DynamicIsland? = null
        private val HEADPHONES = setOf(
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
        )
    }
}
