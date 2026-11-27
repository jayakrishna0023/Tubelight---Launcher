package com.nimbus.launcher.ui.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.Categorizer
import com.nimbus.launcher.ui.widgets.ShortcutApps
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Pie Menu (inspired by PieLauncher): your app groups on a ring — Favourites, Social, Payments,
 * Food & Groceries and so on, each shown as a little box of its icons. Slide to a group (or tap it)
 * and it opens as a big box with all its apps; tap one to open it. Tap outside or press Back to close.
 */
@SuppressLint("ViewConstructor")
class PieMenuOverlay(L: Launcher, private val cx0: Float = -1f, private val cy0: Float = -1f) : Overlay(L) {
    private class Group(val title: String, val apps: List<AppInfo>)

    private val allGroups: List<Group> = run {
        val out = ArrayList<Group>()
        val fav = ShortcutApps.resolve(L, 12)
        if (fav.isNotEmpty()) out += Group("Favourites", fav)
        val by = L.model.visibleApps.filter { !it.isWork }.groupBy { it.libraryCategory }
        for (c in Categorizer.order) {
            val list = by[c] ?: continue
            if (list.isNotEmpty()) out += Group(c, L.model.stats.top(list, list.size).let { t -> t + list.filter { it !in t } })
        }
        out
    }
    private val groups: List<Group> = allGroups.take(8)

    // "All Apps": every group as an iPhone App Library box, scrollable
    private var library = false
    private var libT = 0f
    private var scrollY = 0f
    private var downY = 0f
    private var downScroll = 0f
    private var moved = false
    private val libRects = ArrayList<Pair<RectF, Group>>()
    private var openGroup: Group? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.semibold; textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private val dst = RectF()
    private val rf = RectF()
    private var t = 0f
    private var hover = -1
    private var open = -1
    private var openT = 0f
    private var cx = 0f
    private var cy = 0f
    private val ring = 122f.dp
    private val tile = 62f.dp
    private val box = RectF()
    private val appRects = ArrayList<Pair<RectF, AppInfo>>()

    init { setWillNotDraw(false); isClickable = true }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val m = ring + tile
        cx = (if (cx0 >= 0) cx0 else w / 2f).coerceIn(m, (w - m).coerceAtLeast(m))
        cy = (if (cy0 >= 0) cy0 else h * 0.52f).coerceIn(m + L.insetTop, (h - m).coerceAtLeast(m + L.insetTop))
    }

    override fun animateIn() = animT(0f, 1f, 300) { t = it }

    override fun animateOut(end: () -> Unit) {
        ValueAnimator.ofFloat(t, 0f).apply {
            duration = Anim.d(170); interpolator = Anim.ease
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { end() }
            })
            start()
        }
    }

    private fun animT(from: Float, to: Float, ms: Long, set: (Float) -> Unit) {
        ValueAnimator.ofFloat(from, to).apply {
            duration = Anim.d(ms); interpolator = Anim.spring
            addUpdateListener { set(it.animatedValue as Float); invalidate() }
            start()
        }
    }

    override fun onBack(): Boolean {
        if (open >= 0) { closeBox(); return true }
        if (library) { library = false; invalidate(); return true }
        return false
    }

    private fun openBox(i: Int) = openGroup(groups[i])

    private fun openGroup(g: Group) {
        openGroup = g; open = 0; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        animT(0f, 1f, 280) { openT = it }
    }

    private fun closeBox() { open = -1; openGroup = null; openT = 0f; hover = -1; invalidate() }

    private fun angleOf(i: Int) = -Math.PI / 2 + 2 * Math.PI * i / groups.size.coerceAtLeast(1)

    override fun onDraw(c: Canvas) {
        p.color = 0x66000000; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        if (groups.isEmpty()) return
        openGroup?.let { if (open >= 0) { drawBox(c, it); return } }
        if (library) { drawLibrary(c); return }
        val e = t.coerceIn(0f, 1.2f)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f.dp; p.color = 0x40FFFFFF
        c.drawCircle(cx, cy, ring * e, p); p.style = Paint.Style.FILL
        p.color = 0x4DFFFFFF; c.drawCircle(cx, cy, 30f.dp * e, p)
        tp.textSize = 11f.sp; tp.alpha = (255 * min(e, 1f)).toInt(); tp.typeface = Fonts.bold
        c.drawText("All", cx, cy - 1f.dp, tp); c.drawText("Apps", cx, cy + 12f.dp, tp)
        tp.typeface = Fonts.semibold
        groups.forEachIndexed { i, g ->
            val ang = angleOf(i) + (1f - e) * 0.6
            val x = cx + (cos(ang) * ring * e).toFloat()
            val y = cy + (sin(ang) * ring * e).toFloat()
            val s = tile * (if (i == hover) 1.18f else 1f) * min(e, 1f)
            rf.set(x - s / 2, y - s / 2, x + s / 2, y + s / 2)
            p.color = if (i == hover) 0x66FFFFFF else 0x38FFFFFF
            c.drawRoundRect(rf, s * 0.26f, s * 0.26f, p)
            // 2x2 mini icons, like an App Library box
            val pad = s * 0.12f; val cell = (s - pad * 3) / 2
            g.apps.take(4).forEachIndexed { k, a ->
                val l = rf.left + pad + (k % 2) * (cell + pad); val tt = rf.top + pad + (k / 2) * (cell + pad)
                L.model.icon(a.key)?.let { b -> dst.set(l, tt, l + cell, tt + cell); c.drawBitmap(b, null, dst, bp) }
            }
            tp.textSize = 11f.sp; tp.alpha = (255 * min(e, 1f)).toInt()
            c.drawText(TextUtils.ellipsize(g.title, tp, 90f.dp, TextUtils.TruncateAt.END).toString(), x, rf.bottom + 14f.dp, tp)
        }
        if (hover >= 0) {
            tp.textSize = 15f.sp; tp.alpha = 255
            c.drawText("${groups[hover].title} · ${groups[hover].apps.size} apps", cx, cy + ring + tile + 22f.dp, tp)
        }
    }

    private fun drawLibrary(c: Canvas) {
        libRects.clear()
        val pad = 18f.dp
        val cols = 2
        val bw = (width - pad * (cols + 1)) / cols
        val bh = bw + 26f.dp
        val top = L.insetTop + 64f.dp
        tp.textSize = 28f.sp; tp.alpha = 255; tp.typeface = Fonts.bold; tp.textAlign = Paint.Align.LEFT
        c.drawText("App Library", pad, L.insetTop + 44f.dp - scrollY, tp)
        tp.textAlign = Paint.Align.CENTER; tp.typeface = Fonts.semibold
        allGroups.forEachIndexed { i, g ->
            val l = pad + (i % cols) * (bw + pad)
            val t = top + (i / cols) * (bh + pad) - scrollY
            if (t > height || t + bh < 0) return@forEachIndexed
            rf.set(l, t, l + bw, t + bw)
            p.color = 0x40FFFFFF; c.drawRoundRect(rf, 24f.dp, 24f.dp, p)
            val ip = bw * 0.08f; val big = (bw - ip * 3) / 2
            g.apps.take(3).forEachIndexed { k, a ->
                val x = l + ip + (k % 2) * (big + ip); val y = t + ip + (k / 2) * (big + ip)
                L.model.icon(a.key)?.let { b -> dst.set(x, y, x + big, y + big); c.drawBitmap(b, null, dst, bp) }
            }
            // iPhone-style mini cluster in the last corner
            val sx = l + ip * 2 + big; val sy = t + ip * 2 + big
            val sm = (big - ip * 0.5f) / 2
            if (g.apps.size <= 4) g.apps.getOrNull(3)?.let { a -> L.model.icon(a.key)?.let { b -> dst.set(sx, sy, sx + big, sy + big); c.drawBitmap(b, null, dst, bp) } }
            else g.apps.drop(3).take(4).forEachIndexed { k, a ->
                val x = sx + (k % 2) * (sm + ip * 0.5f); val y = sy + (k / 2) * (sm + ip * 0.5f)
                L.model.icon(a.key)?.let { b -> dst.set(x, y, x + sm, y + sm); c.drawBitmap(b, null, dst, bp) }
            }
            tp.textSize = 12.5f.sp
            c.drawText(TextUtils.ellipsize(g.title, tp, bw, TextUtils.TruncateAt.END).toString(), l + bw / 2, t + bw + 18f.dp, tp)
            libRects += RectF(l, t, l + bw, t + bh) to g
        }
    }

    private fun maxScroll(): Float {
        val pad = 18f.dp; val bw = (width - pad * 3) / 2; val bh = bw + 26f.dp
        val rows = (allGroups.size + 1) / 2
        return (L.insetTop + 64f.dp + rows * (bh + pad) + 40f.dp - height).coerceAtLeast(0f)
    }

    private fun drawBox(c: Canvas, g: Group) {
        appRects.clear()
        val e = openT.coerceIn(0f, 1.1f)
        val cols = 4
        val list = g.apps.take(20)
        val rows = (list.size + cols - 1) / cols
        val cellW = min((width - 48f.dp) / cols, 84f.dp)
        val cellH = cellW + 18f.dp
        val bw = cellW * cols + 24f.dp
        val bh = cellH * rows + 64f.dp
        val bx = width / 2f; val by = (height / 2f).coerceAtLeast(bh / 2 + L.insetTop + 16f.dp)
        box.set(bx - bw / 2 * e, by - bh / 2 * e, bx + bw / 2 * e, by + bh / 2 * e)
        p.color = 0xE61C1C1E.toInt(); c.drawRoundRect(box, 30f.dp, 30f.dp, p)
        if (e < 0.6f) return
        tp.textSize = 19f.sp; tp.alpha = 255; tp.typeface = Fonts.bold
        c.drawText(g.title, bx, box.top + 36f.dp, tp)
        tp.typeface = Fonts.semibold
        val x0 = box.left + 12f.dp; val y0 = box.top + 52f.dp
        list.forEachIndexed { i, a ->
            val l = x0 + (i % cols) * cellW; val tt = y0 + (i / cols) * cellH
            val s = cellW * 0.62f
            val ix = l + (cellW - s) / 2
            L.model.icon(a.key)?.let { b -> dst.set(ix, tt, ix + s, tt + s); c.drawBitmap(b, null, dst, bp) }
            tp.textSize = 11f.sp
            c.drawText(TextUtils.ellipsize(a.label, tp, cellW - 6f.dp, TextUtils.TruncateAt.END).toString(), l + cellW / 2, tt + s + 14f.dp, tp)
            appRects += RectF(l, tt, l + cellW, tt + cellH) to a
        }
    }

    private fun pick(x: Float, y: Float): Int {
        if (groups.isEmpty()) return -1
        val d = hypot(x - cx, y - cy)
        if (d < 34f.dp || d > ring + tile * 1.3f) return -1
        var a = atan2((y - cy).toDouble(), (x - cx).toDouble()) + Math.PI / 2
        if (a < 0) a += 2 * Math.PI
        return ((a / (2 * Math.PI) * groups.size + 0.5).toInt()) % groups.size
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (open >= 0) {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                val a = appRects.firstOrNull { it.first.contains(e.x, e.y) }?.second
                when {
                    a != null -> { dismiss(true); L.launchApp(a, null) }
                    !box.contains(e.x, e.y) -> closeBox()
                }
            }
            return true
        }
        if (library) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.y; downScroll = scrollY; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(e.y - downY) > 10f.dp) moved = true
                    if (moved) { scrollY = (downScroll - (e.y - downY)).coerceIn(0f, maxScroll()); invalidate() }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    val g = libRects.firstOrNull { it.first.contains(e.x, e.y) }?.second
                    if (g != null) openGroup(g)
                }
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val s = pick(e.x, e.y)
                if (s != hover) { hover = s; if (s >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                val s = pick(e.x, e.y)
                when {
                    s >= 0 -> openBox(s)
                    hypot(e.x - cx, e.y - cy) < 40f.dp -> { library = true; scrollY = 0f; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate() }
                    else -> dismiss(true)
                }
            }
            MotionEvent.ACTION_CANCEL -> { hover = -1; invalidate() }
        }
        return true
    }
}
