package com.nimbus.launcher.island

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.money.Money
import com.nimbus.launcher.money.SharedText
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.HeadsUp
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast

/** Only the little pill and the player card are interactive. The rest of Home stays available to the workspace. */
@SuppressLint("ViewConstructor")
class HomeNotch(private val home: Launcher) : ViewGroup(home) {
    enum class Sample { MUSIC, MONEY }

    companion object {
        private const val NOTICE_MS = 7_000
        private const val SAMPLE_MS = 6_000L
        private var wanted: Sample? = null
        private var wantedAt = 0L

        /** Settings › Dynamic Island › Preview: goes Home and shows a marked sample there for a few seconds. */
        fun preview(from: Activity, sample: Sample) {
            wanted = sample
            wantedAt = SystemClock.elapsedRealtime()
            from.safeStart(Intent(from, Launcher::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private val sources = Receipts.sources(home)
    private val keyguard = home.getSystemService(KeyguardManager::class.java)
    private var active = false
    private var notice: ReceiptSummary? = null
    private var sample: Sample? = null
    private var pausedPkg: String? = null
    private var music = false
    private var cardOpen = false
    // Titles come from other apps: cleaned once per track, not on every update
    private var titled: NowPlaying.Track? = null
    private var title = ""
    private var artist = ""

    private val pill = NotchPill(home) { moving() }.apply {
        filterTouchesWhenObscured = true
        setOnClickListener { tapped() }
        setOnLongClickListener { music && openPlayer(this) }
    }
    private val card = PlayerCard(home, ::closeCard, { closeCard(); openPlayer(it) }, {
        runCatching { NowPlaying.playPause() }
    }).apply { visibility = GONE }

    init { addView(pill); addView(card) }

    private val expirePause = Runnable { pausedPkg = null; update() }
    private val expireNotice = Runnable { clearNotice(); check() }
    private val checkAgain = Runnable { check() }
    private val onTrack: () -> Unit = { update() }
    private val onAccess: () -> Unit = { clearNotice() }
    private val clock = object : Runnable {
        override fun run() {
            removeCallbacks(this)
            val t = NowPlaying.track
            if (!cardOpen || t == null) return
            card.time(t)
            if (t.playing) postDelayed(this, 1000)
        }
    }

    private fun tapped() {
        val alert = notice
        when {
            sample != null -> { clearNotice(); home.toast("This was only a sample") }
            alert != null -> {
                clearNotice()
                val latest = alert.latest
                home.safeStart(if (latest.savedId != null) Money.entryIntent(home, latest.savedId)
                    else Money.addIntent(home, latest.notice.amountPaise, received = true, from = latest.notice.pkg))
            }
            music -> openCard()
        }
    }

    private fun openPlayer(from: View): Boolean {
        val pkg = NowPlaying.track?.pkg
        val app = home.model.visibleApps.firstOrNull { !it.isWork && it.pkg == pkg } ?: return false
        home.launchApp(app, from)
        return true
    }

    /** Today and App Pages own the whole width of their search headers. */
    fun setOnHome(onHome: Boolean) {
        if (onHome == (visibility == VISIBLE)) return
        visibility = if (onHome) VISIBLE else INVISIBLE
        if (onHome) { update(); check() } else { closeCard(); clearNotice() }
    }

    /** True when Back closed the player card. */
    fun onBack(): Boolean {
        if (!cardOpen) return false
        closeCard()
        return true
    }

    private fun inFront() = active && isShown && hasWindowFocus() && !home.editMode && home.overlays.isEmpty
    private fun moving() = !Anim.reduceMotion && !cardOpen && inFront()

    private fun canShow() = inFront() && !cardOpen && sample == null && home.prefs.islandEnabled &&
        !IosAlert.isShowing(home) && keyguard?.isKeyguardLocked == false

    /** Shows what is waiting as soon as Home is really in front. Looks again each second only while something waits. */
    private fun check() {
        removeCallbacks(checkAgain)
        if (!active || visibility != VISIBLE) return
        val now = SystemClock.elapsedRealtime()
        if (wanted != null && now - wantedAt > 20_000L) wanted = null
        val want = wanted
        if (want == null && !Receipts.pending.waiting(now)) return
        if (!canShow()) { postDelayed(checkAgain, 1000); return }
        if (want != null) {
            wanted = null
            notice = null
            sample = want
            restart(SAMPLE_MS)
        } else {
            val fresh = Receipts.pending.take(now, true) { BadgeService.instance != null && sources.enabled(it) } ?: return
            notice = notice?.plus(fresh) ?: fresh
            val ms = home.getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(NOTICE_MS,
                AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS) ?: NOTICE_MS
            restart(ms + (6_000L - (now - fresh.latest.at)).coerceIn(0L, 6_000L))
        }
        update()
    }

    private fun restart(ms: Long) { removeCallbacks(expireNotice); postDelayed(expireNotice, ms) }

    fun start() {
        stop()
        // Undo an older version's suppression of system banners, only if it recorded ownership.
        if (home.prefs.sp.getBoolean("hun_owned", false)) HeadsUp.restore(home)
        active = true
        if (BuildConfig.NOTIFICATIONS && home.prefs.islandEnabled) {
            Receipts.onArrived = checkAgain::run
            BadgeService.accessListeners.addIfAbsent(onAccess)
            if (home.prefs.islandMusic) NowPlaying.addListener(home, onTrack)
        }
        if (wanted != null && home.workspace.childCount > 0 && !home.workspace.isHomePage(home.workspace.currentPage))
            home.workspace.snapToPage(home.workspace.homeStart)
        update()
        check()
    }

    fun stop() {
        active = false
        Receipts.onArrived = null
        BadgeService.accessListeners.remove(onAccess)
        NowPlaying.removeListener(onTrack)
        removeCallbacks(checkAgain)
        closeCard(animate = false)
        removeCallbacks(expirePause)
        pausedPkg = null
        clearNotice()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) check() else clearNotice()
    }

    private fun clearNotice() {
        removeCallbacks(expireNotice)
        notice = null
        sample = null
        update()
    }

    private fun openCard() {
        val t = NowPlaying.track ?: return
        if (cardOpen) return
        cardOpen = true
        removeCallbacks(expirePause)
        read(t)
        card.bind(t, title, artist)
        card.animate().cancel()
        card.visibility = VISIBLE
        update()
        if (Anim.reduceMotion) { card.alpha = 1f; card.scaleX = 1f; card.scaleY = 1f }
        else {
            card.alpha = 0f; card.scaleX = 0.8f; card.scaleY = 0.6f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Anim.d(240)).setInterpolator(Anim.ease).start()
        }
        clock.run()
    }

    private fun closeCard() = closeCard(true)

    private fun closeCard(animate: Boolean) {
        if (!cardOpen) {
            if (!animate) { card.animate().cancel(); card.visibility = GONE }
            return
        }
        cardOpen = false
        removeCallbacks(clock)
        // Paused from the card: the pill stays a moment so it can be started again
        pausedPkg = NowPlaying.track?.takeIf { !it.playing }?.pkg
        removeCallbacks(expirePause)
        if (pausedPkg != null) postDelayed(expirePause, 8_000)
        card.animate().cancel()
        if (!animate || Anim.reduceMotion) card.visibility = GONE
        else card.animate().alpha(0f).scaleX(0.8f).scaleY(0.6f).setDuration(Anim.d(160)).setInterpolator(Anim.ease)
            .withEndAction { if (!cardOpen) card.visibility = GONE }.start()
        update()
        check()
    }

    private fun read(t: NowPlaying.Track) {
        if (titled === t) return
        titled = t
        title = SharedText.clean(t.title, 120)
        artist = SharedText.clean(t.artist, 120)
    }

    private fun update() {
        val track = NowPlaying.track?.takeIf {
            active && home.prefs.islandMusic && BadgeService.instance != null &&
                (it.playing || cardOpen || pausedPkg == it.pkg)
        }
        if (cardOpen && track == null) { closeCard(); return }
        if (track != null) read(track)
        if (cardOpen && track != null) { card.bind(track, title, artist); clock.run() }
        val alert = notice
        val demo = sample
        music = alert == null && demo == null && track != null
        val idle = alert == null && demo == null && !music
        val masked = sources.mask
        when {
            demo == Sample.MONEY -> pill.money("Sample · ₹500 received")
            demo == Sample.MUSIC -> pill.music("Sample · Song title", null, true)
            alert != null -> pill.money("Verify \u00b7 " + alert.label(masked))
            track != null -> pill.music(title, track.art, track.playing)
            else -> pill.idle()
        }
        pill.apply {
            visibility = if (active && !cardOpen && home.prefs.islandEnabled && (!idle || home.prefs.islandIdle)) VISIBLE else GONE
            isClickable = !idle
            isLongClickable = music
            isFocusable = !idle
            importantForAccessibility = if (idle) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = if (alert != null) ACCESSIBILITY_LIVE_REGION_POLITE else ACCESSIBILITY_LIVE_REGION_NONE
            contentDescription = when {
                demo != null -> "Sample of the notch. Nothing was received or played."
                alert != null -> {
                    val what = alert.label(masked)
                    if (alert.latest.savedId != null) "$what. Added to Money automatically. Check your bank app. Tap to review."
                    else "$what. Check your bank app before logging. Tap to review."
                }
                track != null -> "${if (track.playing) "Playing" else "Paused"}: $title. Tap for controls. Hold to open the app."
                else -> null
            }
        }
        requestLayout()
    }

    private var appliedCutout: android.view.DisplayCutout? = null

    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        if (appliedCutout != insets.displayCutout) {
            appliedCutout = insets.displayCutout
            requestLayout()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        val h = home.profile.notchHeight.coerceAtLeast(0)
        val maxW = (measuredWidth - home.profile.insetLeft - home.profile.insetRight - 32.dp).coerceAtLeast(0)
        val idle = !music && notice == null && sample == null
        pill.textPx(minOf(13.sp, h * .57f))
        val width = if (idle) minOf(maxW, 32.dp) else minOf(maxW, if (music) 210.dp else 276.dp)
        pill.measure(MeasureSpec.makeMeasureSpec(width, if (idle) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(if (idle) minOf(h, 9.dp) else h, MeasureSpec.EXACTLY))
        if (card.visibility != GONE) card.measure(MeasureSpec.makeMeasureSpec(minOf(maxW, 360.dp), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((measuredHeight - home.profile.notchTop).coerceAtLeast(0), MeasureSpec.AT_MOST))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = home.profile.insetLeft
        val right = width - home.profile.insetRight
        // Some devices consume the cutout insets before dispatch to the workspace.
        val cutout = appliedCutout ?: rootWindowInsets?.displayCutout
            ?: home.windowManager.currentWindowMetrics.windowInsets.displayCutout
        val topCamera = cutout?.boundingRects?.singleOrNull {
            it.top == 0 && it.bottom <= home.profile.notchTop && it.centerX() in left until right
        }
        val anchor = topCamera?.let {
            cameraCenter(android.os.Build.MODEL, width, it.left, it.right, it.bottom)
        } ?: (left + right) / 2
        fun start(v: View) = notchStart(left, right, anchor, v.measuredWidth, 8.dp)
        val x = start(pill)
        val y = home.profile.notchTop + (home.profile.notchHeight - pill.measuredHeight) / 2
        pill.layout(x, y, x + pill.measuredWidth, y + pill.measuredHeight)
        if (card.visibility != GONE) {
            val cx = start(card)
            card.layout(cx, home.profile.notchTop, cx + card.measuredWidth, home.profile.notchTop + card.measuredHeight)
            card.pivotX = (anchor - cx).coerceIn(0, card.measuredWidth).toFloat()
            card.pivotY = 0f
        }
    }

    override fun dispatchDraw(canvas: Canvas) { if (!home.editMode) super.dispatchDraw(canvas) }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (home.editMode) return false
        if (cardOpen && event.actionMasked == MotionEvent.ACTION_DOWN &&
            (event.x < card.left || event.x > card.right || event.y < card.top || event.y > card.bottom)) {
            closeCard() // and the touch goes on to Home, like every touch outside the pill
            return false
        }
        return super.dispatchTouchEvent(event)
    }
}
