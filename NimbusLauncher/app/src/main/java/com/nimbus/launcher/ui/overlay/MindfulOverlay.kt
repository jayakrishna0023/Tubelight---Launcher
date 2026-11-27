package com.nimbus.launcher.ui.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.usage.UsageStatsManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import java.util.Calendar

/**
 * Mindful Pause (inspired by Siempo and one sec): before a distracting app opens, a few calm seconds
 * with a breathing circle and how much you've used it today. "Not now" closes it; after the pause
 * you can still open the app. Opening it again within 10 minutes skips the pause.
 */
@SuppressLint("ViewConstructor")
class MindfulOverlay(L: Launcher, private val app: AppInfo, private val open: () -> Unit) : Overlay(L) {
    companion object {
        private const val PAUSE_MS = 5000L
        private val grace = HashMap<String, Long>()
        fun inGrace(key: String) = (grace[key] ?: 0L) > System.currentTimeMillis()
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dst = RectF()
    private val openRect = RectF()
    private val laterRect = RectF()
    private var start = 0L
    private var alpha01 = 0f
    private var usage: String? = null
    private val opens: Int
    private var ticker: ValueAnimator? = null

    init {
        setWillNotDraw(false); isClickable = true
        // How many times today you reached for it through Tubelight
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val k = "mindful_count_" + app.pkg
        val raw = L.prefs.sp.getString(k, "") ?: ""
        val n = if (raw.substringBefore(':') == day.toString()) (raw.substringAfter(':').toIntOrNull() ?: 0) + 1 else 1
        L.prefs.sp.edit().putString(k, "$day:$n").apply()
        opens = n
        if (SysActions.usageAccessGranted(L)) Exec.bg.execute {
            val ms = try {
                val usm = L.getSystemService(UsageStatsManager::class.java)
                val from = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
                usm.queryAndAggregateUsageStats(from, System.currentTimeMillis())[app.pkg]?.totalTimeInForeground ?: 0L
            } catch (e: Exception) { 0L }
            val m = ms / 60_000
            val txt = if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
            Exec.main.post { usage = txt; invalidate() }
        }
    }

    override val blursBackground = true

    override fun animateIn() {
        start = System.currentTimeMillis()
        ticker = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { invalidate() }
            start()
        }
        ValueAnimator.ofFloat(0f, 1f).apply { duration = Anim.d(260); addUpdateListener { alpha01 = it.animatedValue as Float; invalidate() }; start() }
    }

    override fun animateOut(end: () -> Unit) {
        ticker?.cancel()
        ValueAnimator.ofFloat(alpha01, 0f).apply {
            duration = Anim.d(180)
            addUpdateListener { alpha01 = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { end() }
            })
            start()
        }
    }

    override fun onClosed() { ticker?.cancel() }

    private fun a(c: Int, f: Float = 1f) = (c and 0x00FFFFFF) or ((((c ushr 24) * alpha01 * f).toInt().coerceIn(0, 255)) shl 24)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val el = System.currentTimeMillis() - start
        p.color = a(0xE6101216.toInt()); c.drawRect(0f, 0f, w, h, p)
        // breathing circle: 4 s in, 4 s out
        val breath = (0.5 - 0.5 * kotlin.math.cos(el / 4000.0 * Math.PI)).toFloat()
        val cx = w / 2; val cy = h * 0.36f
        p.color = a(0x335E5CE6); c.drawCircle(cx, cy, 70f.dp + 46f.dp * breath, p)
        p.color = a(0x555E5CE6); c.drawCircle(cx, cy, 58f.dp + 30f.dp * breath, p)
        L.model.icon(app.key)?.let { b -> val s = 64f.dp; dst.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2); bp.alpha = (255 * alpha01).toInt(); c.drawBitmap(b, null, dst, bp) }
        tp.typeface = Fonts.bold; tp.textSize = 24f.sp; tp.color = a(Color.WHITE)
        c.drawText(if (breath > 0.5f) "Breathe out" else "Breathe in", cx, h * 0.58f, tp)
        tp.typeface = Fonts.regular; tp.textSize = 15f.sp; tp.color = a(0xB3FFFFFF.toInt())
        val times = when (opens) { 1 -> "first time"; 2 -> "2nd time"; 3 -> "3rd time"; else -> "${opens}th time" }
        c.drawText("Opening ${app.label} for the $times today", cx, h * 0.58f + 30f.dp, tp)
        usage?.let { c.drawText("You've spent $it in it today", cx, h * 0.58f + 52f.dp, tp) }
        // buttons
        val left = (PAUSE_MS - el).coerceAtLeast(0L)
        val bw = (w - 64f.dp).coerceAtMost(340f.dp)
        laterRect.set(cx - bw / 2, h * 0.74f, cx + bw / 2, h * 0.74f + 52f.dp)
        openRect.set(cx - bw / 2, laterRect.bottom + 12f.dp, cx + bw / 2, laterRect.bottom + 64f.dp)
        p.color = a(0xFF5E5CE6.toInt()); c.drawRoundRect(laterRect, 26f.dp, 26f.dp, p)
        tp.typeface = Fonts.semibold; tp.textSize = 17f.sp; tp.color = a(Color.WHITE)
        c.drawText("Not now", cx, laterRect.centerY() + 6f.sp, tp)
        p.color = a(0x26FFFFFF); c.drawRoundRect(openRect, 26f.dp, 26f.dp, p)
        tp.color = a(if (left > 0) 0x80FFFFFF.toInt() else Color.WHITE)
        c.drawText(if (left > 0) "Open ${app.label} in ${(left + 999) / 1000}s" else "Open ${app.label}", cx, openRect.centerY() + 6f.sp, tp)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val left = PAUSE_MS - (System.currentTimeMillis() - start)
            when {
                laterRect.contains(e.x, e.y) -> dismiss(true)
                openRect.contains(e.x, e.y) && left <= 0 -> {
                    grace[app.key] = System.currentTimeMillis() + 10 * 60_000L
                    dismiss(false)
                    open()
                }
            }
        }
        return true
    }

    override fun onBack(): Boolean { dismiss(true); return true }
}
