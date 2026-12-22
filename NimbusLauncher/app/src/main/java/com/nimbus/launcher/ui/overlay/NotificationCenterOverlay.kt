package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.service.notification.StatusBarNotification
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassButton
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.haptic
import java.util.Calendar
import kotlin.math.abs

/**
 * iOS-style Notification Centre (pull down from the top-left of the Home Screen): big clock, then
 * notifications grouped by app. Tap to open, swipe sideways to clear, ✕ to clear all.
 */
@SuppressLint("ViewConstructor")
class NotificationCenterOverlay(L: Launcher) : Overlay(L) {
    private val scroll = ScrollView(L)
    private val col = LinearLayout(L)
    private val clock = TextView(L)
    private val date = TextView(L)
    private val expandedGroups = HashSet<String>()
    private var clearArmed = false
    private val onChange: () -> Unit = { Exec.main.post { if (!closing) render() } }

    init {
        setBackgroundColor(0x33000000)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(14.dp, L.insetTop + 18.dp, 14.dp, L.insetBottom + 40.dp)
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(col, LayoutParams(MATCH, WRAP))
        addView(scroll, LayoutParams(MATCH, MATCH))
        clock.apply { setTextColor(Color.WHITE); textSize = 76f; typeface = Fonts.bold; gravity = Gravity.CENTER; includeFontPadding = false; letterSpacing = -0.02f }
        date.apply { setTextColor(0xE6FFFFFF.toInt()); textSize = 18f; typeface = Fonts.semibold; gravity = Gravity.CENTER }
    }

    private fun notifications(): List<StatusBarNotification> {
        val all = try { BadgeService.instance?.activeNotifications?.toList() } catch (e: Exception) { null } ?: return emptyList()
        return all.filter { sbn ->
            val n = sbn.notification
            n != null && (n.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) == 0 || n.category == Notification.CATEGORY_TRANSPORT) &&
                sbn.packageName != L.packageName && !L.isHiddenApp(sbn.packageName) &&
                (n.extras.getCharSequence(Notification.EXTRA_TITLE) != null || n.extras.getCharSequence(Notification.EXTRA_TEXT) != null)
        }.sortedByDescending { it.postTime }
    }

    private fun render() {
        col.removeAllViews()
        val cal = Calendar.getInstance()
        clock.text = DateFormat.format(if (DateFormat.is24HourFormat(L)) "HH:mm" else "h:mm", cal)
        date.text = DateFormat.format("EEEE, d MMMM", cal)
        (clock.parent as? android.view.ViewGroup)?.removeView(clock)
        (date.parent as? android.view.ViewGroup)?.removeView(date)
        col.addView(date, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(clock, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 22.dp })

        val connected = BadgeService.instance != null
        if (!connected) {
            col.addView(message(if (BuildConfig.NOTIFICATIONS) "Allow notification access to see your notifications here." else "Notification Centre needs the Notch or Full edition."))
            col.addView(GlassButton(L, if (BuildConfig.NOTIFICATIONS) "Allow Access" else "Learn More", null, Glass.Kind.BUTTON).apply {
                setOnClickListener { if (BuildConfig.NOTIFICATIONS) SysActions.openNotificationAccess(L) else { dismiss(false); L.openSettings("badges") } }
            }, LinearLayout.LayoutParams(170.dp, 42.dp).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = 12.dp })
            return
        }

        val list = notifications()
        val head = FrameLayout(L)
        head.addView(TextView(L).apply {
            text = "Notification Centre"; setTextColor(Color.WHITE); textSize = 20f; typeface = Fonts.bold
        }, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = 6.dp })
        if (list.isNotEmpty()) head.addView(ClearButton().apply { setOnClickListener { onClearTapped(this) } },
            FrameLayout.LayoutParams(WRAP, 32.dp, Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(head, LinearLayout.LayoutParams(MATCH, 40.dp).apply { bottomMargin = 10.dp })

        if (list.isEmpty()) { col.addView(message("No Notifications")); return }

        val groups = list.groupBy { it.packageName }
        for ((pkg, items) in groups) {
            val expanded = pkg in expandedGroups || items.size == 1
            val shown = if (expanded) items else items.take(1)
            shown.forEachIndexed { i, sbn ->
                val more = if (!expanded && i == 0) items.size - 1 else 0
                col.addView(Card(sbn, more, pkg), LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = if (more > 0) 16.dp else 8.dp })
            }
            if (expanded && items.size > 1) col.addView(TextView(L).apply {
                text = "Show less"; setTextColor(0xCCFFFFFF.toInt()); textSize = 13f; typeface = Fonts.semibold; gravity = Gravity.END
                setPadding(0, 0, 8.dp, 0)
                setOnClickListener { expandedGroups.remove(pkg); render() }
            }, LinearLayout.LayoutParams(MATCH, 28.dp).apply { bottomMargin = 6.dp })
        }
    }

    private fun message(t: String) = TextView(L).apply {
        text = t; setTextColor(0xCCFFFFFF.toInt()); textSize = 16f; typeface = Fonts.medium; gravity = Gravity.CENTER
        setPadding(24.dp, 30.dp, 24.dp, 10.dp)
    }

    private fun onClearTapped(b: ClearButton) {
        if (!clearArmed) { clearArmed = true; b.armed = true; b.requestLayout(); b.invalidate(); return }
        clearArmed = false
        try { BadgeService.instance?.cancelNotifications(notifications().filter { it.isClearable }.map { it.key }.toTypedArray()) } catch (_: Exception) {}
        haptic(android.view.HapticFeedbackConstants.CONFIRM)
        for (i in 0 until col.childCount) {
            val v = col.getChildAt(i)
            if (v is Card) v.animate().translationX(width.toFloat()).alpha(0f).setStartDelay((i * 25).toLong()).setDuration(Anim.d(240)).start()
        }
        Exec.main.postDelayed({ if (!closing) render() }, 420)
    }

    private fun open(sbn: StatusBarNotification) = L.withAppLock(sbn.packageName) { openNow(sbn) }

    private fun openNow(sbn: StatusBarNotification) {
        val n = sbn.notification
        val pi: PendingIntent? = n.contentIntent
        var ok = false
        if (pi != null) try {
            if (Build.VERSION.SDK_INT >= 34) {
                val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(L, 0, null, null, null, null, o.toBundle())
            } else pi.send()
            ok = true
        } catch (_: Exception) {}
        if (!ok) L.packageManager.getLaunchIntentForPackage(sbn.packageName)?.let { try { L.startActivity(it) } catch (_: Exception) {} }
        if ((n.flags and Notification.FLAG_AUTO_CANCEL) != 0) try { BadgeService.instance?.cancelNotification(sbn.key) } catch (_: Exception) {}
        dismiss(false)
    }

    // ---------------------------------------------------------------- views

    /** "✕" that turns into a "Clear" pill on first tap, like iOS. */
    private inner class ClearButton : View(L) {
        var armed = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f.sp; typeface = Fonts.semibold; color = Color.WHITE; textAlign = Paint.Align.CENTER }
        init { Glass.register(this) }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(if (armed) 74.dp else 32.dp, 32.dp)
        override fun onDraw(c: Canvas) {
            Glass.draw(c, this, 0f, 0f, width.toFloat(), height.toFloat(), height / 2f, Glass.Kind.BUTTON)
            if (armed) c.drawText("Clear", width / 2f, height / 2f - (tp.ascent() + tp.descent()) / 2, tp)
            else {
                p.color = Color.WHITE; p.strokeWidth = 2.2f.dp; p.strokeCap = Paint.Cap.ROUND; p.style = Paint.Style.STROKE
                val s = 5.5f.dp; val cx = width / 2f; val cy = height / 2f
                c.drawLine(cx - s, cy - s, cx + s, cy + s, p); c.drawLine(cx + s, cy - s, cx - s, cy + s, p)
            }
        }
    }

    private inner class Card(private val sbn: StatusBarNotification, private val more: Int, private val pkg: String) : View(L) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()
        private val n = sbn.notification
        private val locked = L.lockedApp(pkg) != null
        private val title = if (locked) "" else n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        private val body = if (locked) "Locked. Tap to open." else (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        private val app = label(pkg)
        private val icon: Bitmap? = iconFor(pkg)
        private val slop = ViewConfiguration.get(L).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var swiping = false

        init { Glass.register(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }

        override fun onMeasure(w: Int, h: Int) {
            val width = MeasureSpec.getSize(w)
            setMeasuredDimension(width, (if (body.length > 46) 104 else 86).dp + if (more > 0) 8.dp else 0)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat() - if (more > 0) 8f.dp else 0f
            if (more > 0) {
                // Stacked-card look for groups
                p.color = 0x33FFFFFF
                rf.set(12f.dp, h - 12f.dp, w - 12f.dp, h + 8f.dp)
                c.drawRoundRect(rf, 18f.dp, 18f.dp, p)
            }
            Glass.draw(c, this, 0f, 0f, w, h, 22f.dp, Glass.Kind.PANEL)
            val pad = 14f.dp
            val s = 38f.dp
            rf.set(pad, pad + 2f.dp, pad + s, pad + 2f.dp + s)
            icon?.let { c.drawBitmap(it, null, rf, p) }
            val tx = pad + s + 12f.dp
            val tw = w - tx - pad
            tp.typeface = Fonts.medium; tp.textSize = 12.5f.sp; tp.color = 0xB3FFFFFF.toInt(); tp.textAlign = Paint.Align.LEFT
            c.drawText(TextUtils.ellipsize(app.uppercase(), tp, tw - 70f.dp, TextUtils.TruncateAt.END).toString(), tx, pad + 12f.dp, tp)
            tp.textAlign = Paint.Align.RIGHT
            c.drawText(ago(sbn.postTime) + if (more > 0) "  +$more" else "", w - pad, pad + 12f.dp, tp)
            tp.textAlign = Paint.Align.LEFT
            tp.typeface = Fonts.semibold; tp.textSize = 15.5f.sp; tp.color = Color.WHITE
            c.drawText(TextUtils.ellipsize(title.ifEmpty { app }, tp, tw, TextUtils.TruncateAt.END).toString(), tx, pad + 34f.dp, tp)
            tp.typeface = Fonts.regular; tp.textSize = 14.5f.sp; tp.color = 0xE6FFFFFF.toInt()
            val lines = if (body.length > 46) 2 else 1
            var rest = body.replace('\n', ' ')
            for (i in 0 until lines) {
                if (rest.isEmpty()) break
                val cnt = tp.breakText(rest, true, tw, null)
                val line = if (i == lines - 1 && cnt < rest.length) TextUtils.ellipsize(rest, tp, tw, TextUtils.TruncateAt.END).toString() else rest.substring(0, cnt)
                c.drawText(line, tx, pad + 55f.dp + i * 19f.dp, tp)
                rest = rest.substring(minOf(cnt, rest.length)).trimStart()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; swiping = false; animate().scaleX(0.98f).scaleY(0.98f).setDuration(90).start() }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    if (!swiping && abs(dx) > slop && abs(dx) > abs(e.rawY - downY)) { swiping = true; parent?.requestDisallowInterceptTouchEvent(true) }
                    if (swiping) { translationX = dx; alpha = 1f - (abs(dx) / width).coerceIn(0f, 0.8f) }
                }
                MotionEvent.ACTION_UP -> {
                    animate().scaleX(1f).scaleY(1f).setDuration(150).start()
                    val dx = e.rawX - downX
                    if (swiping) {
                        if (abs(dx) > width * 0.33f) clear(if (dx > 0) 1 else -1) else animate().translationX(0f).alpha(1f).setDuration(Anim.d(200)).start()
                    } else if (abs(dx) < slop && abs(e.rawY - downY) < slop) {
                        if (more > 0) { expandedGroups += pkg; render() } else open(sbn)
                    }
                }
                MotionEvent.ACTION_CANCEL -> animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f).setDuration(Anim.d(200)).start()
            }
            return true
        }

        private fun clear(dir: Int) {
            haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
            animate().translationX(dir * width.toFloat()).alpha(0f).setDuration(Anim.d(180)).withEndAction {
                try {
                    if (more > 0) BadgeService.instance?.let { s -> notifications().filter { it.packageName == pkg }.forEach { s.cancelNotification(it.key) } }
                    else BadgeService.instance?.cancelNotification(sbn.key)
                } catch (_: Exception) {}
            }.start()
        }
    }

    private val labels = HashMap<String, String>()
    private fun label(pkg: String) = labels.getOrPut(pkg) {
        try { L.packageManager.getApplicationLabel(L.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
    }

    private val iconCache = HashMap<String, Bitmap?>()
    private fun iconFor(pkg: String): Bitmap? = iconCache.getOrPut(pkg) {
        L.model.apps.firstOrNull { it.pkg == pkg && !it.isWork }?.let { L.model.icon(it.key) } ?: try {
            val d = L.packageManager.getApplicationIcon(pkg)
            val s = 38.dp
            Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, s, s); d.draw(Canvas(b)) }
        } catch (e: Exception) { null }
    }

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60_000
        return when {
            m < 1 -> "now"
            m < 60 -> "${m}m ago"
            m < 24 * 60 -> "${m / 60}h ago"
            else -> DateFormat.format("d MMM", t).toString()
        }
    }

    // ---------------------------------------------------------------- animation & lifecycle

    override fun animateIn() {
        BadgeService.changeListeners.addIfAbsent(onChange)
        render()
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(200)).start()
        for (i in 0 until col.childCount) {
            val v = col.getChildAt(i)
            v.translationY = -36f.dp; v.alpha = 0f
            v.animate().translationY(0f).alpha(1f).setStartDelay(Anim.d(18L * i.coerceAtMost(10))).setDuration(Anim.d(380)).setInterpolator(Anim.spring).start()
        }
    }

    override fun animateOut(end: () -> Unit) {
        scroll.animate().translationY(-60f.dp).setDuration(Anim.d(220)).start()
        animate().alpha(0f).setDuration(Anim.d(230)).withEndAction(end).start()
    }

    override fun onClosed() { BadgeService.changeListeners.remove(onChange) }

    // Swipe up closes (when the list is scrolled to the top)
    private var downY = 0f
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> downY = ev.y
            MotionEvent.ACTION_MOVE -> if (downY - ev.y > 60.dp && !scroll.canScrollVertically(1)) { dismiss(); return true }
        }
        return false
    }
}
