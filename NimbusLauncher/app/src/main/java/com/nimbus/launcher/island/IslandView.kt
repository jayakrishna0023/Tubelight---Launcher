package com.nimbus.launcher.island

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioManager
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import com.nimbus.launcher.island.DynamicIsland.Kind
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The island itself: one View, everything drawn on a Canvas (no layout passes). Shape changes are a
 * spring morph between rounded rectangles; content cross-fades. Animates only while something changes
 * or music is playing.
 */
@SuppressLint("ViewConstructor")
class IslandView(ctx: Context, private val island: DynamicIsland) : View(ctx) {
    companion object {
        const val HIT_NONE = 0
        const val HIT_PREV = 1
        const val HIT_PLAY = 2
        const val HIT_NEXT = 3
        const val HIT_SEEK = 4
        const val HIT_OPEN = 5
        private val GROW = PathInterpolator(0.28f, 1.32f, 0.42f, 1f)
        private val SHRINK = PathInterpolator(0.32f, 0f, 0.12f, 1f)
        private const val GREY = 0xFFA1A1A6.toInt()
        private const val GREEN = 0xFF30D158.toInt()
    }

    private fun dp(v: Float) = island.dp(v)

    private val cur = RectF()
    private val from = RectF()
    private val to = RectF()
    private var rad = 0f
    private var radFrom = 0f
    private var radTo = 0f
    private var alphaNow = 0f
    private var alphaFrom = 0f
    private var alphaTo = 0f
    private var oldKind = Kind.HIDDEN
    private var newKind = Kind.HIDDEN
    private var t = 1f
    private var anim: ValueAnimator? = null
    private var press = 1f
    private var pressAnim: ValueAnimator? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rf = RectF()
    private val clip = Path()
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    // ---------------------------------------------------------------- morph

    fun morph(prev: Kind, next: Kind, target: RectF, corner: Float) {
        anim?.cancel()
        if (cur.isEmpty) { cur.set(island.rectFor(Kind.HIDDEN)); rad = cur.height() / 2f }
        from.set(cur); to.set(target)
        radFrom = rad; radTo = corner
        alphaFrom = alphaNow; alphaTo = if (next == Kind.HIDDEN) 0f else 1f
        oldKind = if (t < 0.5f) oldKind else newKind
        newKind = next
        if (prev == next) oldKind = next
        val grow = target.width() * target.height() >= from.width() * from.height()
        val union = RectF(from).apply { union(to) }
        island.setWindowBounds(union, true)
        t = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (next == Kind.HIDDEN) 260 else if (grow) 560 else 400
            interpolator = if (grow && next != Kind.HIDDEN) GROW else SHRINK
            addUpdateListener {
                val v = it.animatedValue as Float
                t = it.animatedFraction
                cur.set(lerp(from.left, to.left, v), lerp(from.top, to.top, v), lerp(from.right, to.right, v), lerp(from.bottom, to.bottom, v))
                if (cur.bottom < cur.top + 2f) cur.bottom = cur.top + 2f
                rad = lerp(radFrom, radTo, v)
                alphaNow = lerp(alphaFrom, alphaTo, t).coerceIn(0f, 1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) {
                    if (anim !== a) return
                    t = 1f; oldKind = newKind
                    island.setWindowBounds(to, newKind != Kind.HIDDEN)
                    invalidate()
                }
            })
            start()
        }
    }

    fun pulse() {
        pressAnim?.cancel()
        pressAnim = ValueAnimator.ofFloat(1f, 1.14f, 1f).apply {
            duration = 360; interpolator = PathInterpolator(0.3f, 0f, 0.2f, 1f)
            addUpdateListener { press = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun pressTo(v: Float) {
        pressAnim?.cancel()
        pressAnim = ValueAnimator.ofFloat(press, v).apply {
            duration = if (v < 1f) 110 else 240
            addUpdateListener { press = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** Slides the island content out sideways, then lets the island close (swipe a notification away). */
    private fun flingSide(dir: Float) {
        val start = cur.left
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            addUpdateListener {
                val f = it.animatedValue as Float
                val w = cur.width()
                cur.offsetTo(start + dir * f * dp(60f), cur.top)
                if (cur.width() != w) cur.right = cur.left + w
                alphaNow = 1f - f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { island.onSwipeSide() }
            })
            start()
        }
    }

    fun stopAnimations() { anim?.cancel(); pressAnim?.cancel(); removeCallbacks(longPress) }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    // ---------------------------------------------------------------- draw

    override fun onDraw(c: Canvas) {
        if (alphaNow <= 0.01f || cur.isEmpty) return
        val a = (alphaNow * 255).toInt()
        c.save()
        if (press != 1f) c.scale(press, press, cur.centerX(), cur.centerY())
        fill.alpha = a
        val r = min(rad, cur.height() / 2f)
        c.drawRoundRect(cur, r, r, fill)
        clip.reset(); clip.addRoundRect(cur, r, r, Path.Direction.CW)
        c.clipPath(clip)
        val oldA = (1f - t / 0.3f).coerceIn(0f, 1f) * alphaNow
        val newA = ((t - 0.18f) / 0.5f).coerceIn(0f, 1f) * alphaNow
        if (oldKind != newKind && oldA > 0f) content(c, oldKind, oldA)
        content(c, newKind, if (oldKind == newKind) alphaNow else newA)
        c.restore()

        // Keep the waveform / progress moving only while music actually plays
        // Battery: the waveform runs at 8 fps (none in Battery Saver), timers tick once a second, and
        // nothing is scheduled at all while idle.
        val tr = NowPlaying.track
        if (tr != null && tr.playing && (newKind == Kind.MUSIC || newKind == Kind.MUSIC_EXPANDED) && !powerSave()) postInvalidateDelayed(125)
        else if (newKind == Kind.MUSIC_EXPANDED && tr?.playing == true) postInvalidateDelayed(1000)
        else if (newKind == Kind.LIVE && island.live?.chrono == true) postInvalidateDelayed(1000 - System.currentTimeMillis() % 1000 + 5)
    }

    // ---- Live Activities (call / timer / navigation / download), headphones, low battery, unlock
    private fun drawLive(c: Canvas, a: Float) {
        val lv = island.live ?: return
        val cy = cur.centerY()
        val color = when (lv.type) {
            DynamicIsland.Live.CALL -> GREEN
            DynamicIsland.Live.TIMER -> 0xFFFF9F0A.toInt()
            DynamicIsland.Live.NAV -> 0xFF0A84FF.toInt()
            else -> 0xFF64D2FF.toInt()
        }
        val s = island.pillH - dp(12f)
        val x = afterHole
        if (lv.type == DynamicIsland.Live.CALL) {
            p.color = color; p.alpha = (255 * a).toInt()
            c.drawCircle(x + s / 2, cy, s / 2, p)
            glyph(c, Glyph.PHONE, x + s / 2, cy, s * 0.62f, Color.WHITE, a, 2.4f)
        } else {
            rf.set(x, cy - s / 2, x + s, cy + s / 2)
            drawArt(c, lv.icon, rf, s * 0.28f, a)
        }
        val label = when {
            lv.max > 0 && lv.type == DynamicIsland.Live.PROGRESS -> "${(lv.progress * 100L / lv.max).coerceIn(0, 100)}%"
            lv.chrono -> {
                val ms = if (lv.countDown) lv.whenMs - System.currentTimeMillis() else System.currentTimeMillis() - lv.whenMs
                val sec = (ms / 1000).coerceAtLeast(0)
                if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, (sec / 60) % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
            }
            else -> lv.text.ifEmpty { lv.title }
        }
        if (lv.type == DynamicIsland.Live.PROGRESS && lv.max > 0) {
            val r = dp(8.5f); val cx = cur.right - dp(14f) - r
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(2.6f); p.strokeCap = Paint.Cap.ROUND
            p.color = 0x40FFFFFF; p.alpha = (0x40 * a).toInt(); c.drawCircle(cx, cy, r, p)
            p.color = color; p.alpha = (255 * a).toInt()
            rf.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(rf, -90f, 360f * lv.progress / lv.max, false, p)
            p.style = Paint.Style.FILL
            text(c, label, cx - r - dp(7f), cy, 13f, color, Fonts.semibold, a, Paint.Align.RIGHT)
        } else text(c, label, cur.right - dp(15f), cy, 13.5f, color, Fonts.semibold, a, Paint.Align.RIGHT,
            (cur.right - dp(15f) - (x + s + dp(8f))).coerceAtLeast(dp(20f)))
    }

    private fun drawAudio(c: Canvas, a: Float) {
        val cy = cur.centerY()
        glyph(c, Glyph.SPEAKER, afterHole + dp(10f), cy, dp(18f), Color.WHITE, a, 2.2f)
        text(c, island.audioName, afterHole + dp(26f), cy, 13f, Color.WHITE, Fonts.semibold, a, maxW = cur.right - afterHole - dp(100f))
        text(c, "Connected", cur.right - dp(15f), cy, 13f, GREEN, Fonts.semibold, a, Paint.Align.RIGHT)
    }

    private fun drawLowBattery(c: Canvas, a: Float) {
        val cy = cur.centerY()
        val red = 0xFFFF453A.toInt()
        text(c, "Low Battery", afterHole, cy, 13.5f, Color.WHITE, Fonts.semibold, a)
        val bw = dp(24f); val bh = dp(12f); val bx = cur.right - dp(16f) - bw
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.4f); p.color = red; p.alpha = (255 * a).toInt()
        rf.set(bx, cy - bh / 2, bx + bw, cy + bh / 2); c.drawRoundRect(rf, dp(3.5f), dp(3.5f), p)
        p.style = Paint.Style.FILL
        rf.set(bx + dp(2.2f), cy - bh / 2 + dp(2.2f), bx + dp(2.2f) + (bw - dp(4.4f)) * (island.chargeLevel / 100f).coerceAtLeast(0.08f), cy + bh / 2 - dp(2.2f))
        c.drawRoundRect(rf, dp(2f), dp(2f), p)
        text(c, "${island.chargeLevel}%", bx - dp(8f), cy, 13.5f, red, Fonts.semibold, a, Paint.Align.RIGHT)
    }

    private fun drawStatus(c: Canvas, a: Float) {
        val cy = cur.centerY()
        val gx = afterHole + dp(10f)
        p.color = island.statusColor; p.alpha = (60 * a).toInt()
        c.drawCircle(gx, cy, dp(12f), p)
        glyph(c, island.statusGlyph, gx, cy, dp(15f), island.statusColor, a, 2.4f)
        text(c, island.statusText, cur.right - dp(16f), cy, 13.5f, Color.WHITE, Fonts.semibold, a, Paint.Align.RIGHT, cur.right - gx - dp(30f))
    }

    private var unlockStart = 0L
    private fun drawUnlock(c: Canvas, a: Float) {
        // Padlock whose shackle swings open, like Face ID unlock on iPhone
        val now = System.currentTimeMillis()
        if (unlockStart == 0L || now - unlockStart > 1500) unlockStart = now
        val u = ((now - unlockStart - 120) / 380f).coerceIn(0f, 1f)
        val cx = cur.right - dp(24f); val cy = cur.centerY() + dp(2f)
        p.color = Color.WHITE; p.alpha = (255 * a).toInt()
        rf.set(cx - dp(7f), cy - dp(2f), cx + dp(7f), cy + dp(8f)); c.drawRoundRect(rf, dp(2.2f), dp(2.2f), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(2f); p.strokeCap = Paint.Cap.ROUND
        val lift = dp(3.5f) * u
        c.save(); c.rotate(-28f * u, cx + dp(4.5f), cy - dp(2f))
        rf.set(cx - dp(4.5f), cy - dp(10f) - lift, cx + dp(4.5f), cy - dp(1f) - lift); c.drawArc(rf, 180f, 180f, false, p)
        c.drawLine(cx - dp(4.5f), cy - dp(5.5f) - lift, cx - dp(4.5f), cy - dp(2f), p)
        c.drawLine(cx + dp(4.5f), cy - dp(5.5f) - lift, cx + dp(4.5f), cy - dp(2f), p)
        c.restore()
        p.style = Paint.Style.FILL
        if (u < 1f) postInvalidateOnAnimation()
    }

    private fun content(c: Canvas, k: Kind, a: Float) {
        if (a <= 0.01f) return
        when (k) {
            Kind.MUSIC -> drawMusicCompact(c, a)
            Kind.PREVIEW -> drawPreview(c, a)
            Kind.MUSIC_EXPANDED -> drawMusicExpanded(c, a)
            Kind.NOTIF -> drawNotif(c, a)
            Kind.CHARGING -> drawCharging(c, a)
            Kind.RINGER -> drawRinger(c, a)
            Kind.LIVE -> drawLive(c, a)
            Kind.AUDIO -> drawAudio(c, a)
            Kind.LOWBAT -> drawLowBattery(c, a)
            Kind.UNLOCK -> drawUnlock(c, a)
            Kind.STATUS -> drawStatus(c, a)
            else -> {}
        }
    }

    private val afterHole get() = island.holeCx + island.holeR + dp(9f)

    private fun drawMusicCompact(c: Canvas, a: Float) {
        val tr = NowPlaying.track
        val s = island.pillH - dp(10f)
        val cy = cur.centerY()
        rf.set(afterHole, cy - s / 2f, afterHole + s, cy + s / 2f)
        drawArt(c, tr?.art, rf, dp(6f), a)
        drawWave(c, cur.right - dp(13f) - dp(20f), cy, dp(20f), dp(13f), tr?.playing == true, a)
    }

    private fun drawPreview(c: Canvas, a: Float) {
        val cy = cur.centerY()
        glyph(c, Glyph.SPARKLE, afterHole + dp(9f), cy, dp(16f), 0xFF64D2FF.toInt(), a, 2.2f)
        text(c, "Tubelight", cur.right - dp(14f), cy, 13f, Color.WHITE, Fonts.semibold, a, Paint.Align.RIGHT, dp(60f))
    }

    private val pm = ctx.getSystemService(android.os.PowerManager::class.java)
    private fun powerSave() = try { pm.isPowerSaveMode } catch (e: Exception) { false }

    private fun drawWave(c: Canvas, x: Float, cy: Float, w: Float, h: Float, playingIn: Boolean, a: Float) {
        val playing = playingIn && !powerSave()
        p.color = 0xFFFF9F0A.toInt(); p.alpha = (255 * a).toInt()
        val bars = 4
        val bw = w / (bars * 2 - 1)
        val time = if (playing) System.currentTimeMillis() / 1000.0 else 0.0
        for (i in 0 until bars) {
            val f = if (playing) (0.35f + 0.65f * abs(sin(time * (5.5 + i * 1.7) + i * 1.3)).toFloat()) else 0.22f
            val bh = max(bw, h * f)
            rf.set(x + i * 2 * bw, cy - bh / 2, x + i * 2 * bw + bw, cy + bh / 2)
            c.drawRoundRect(rf, bw / 2, bw / 2, p)
        }
    }

    // ---- expanded music player
    private val art = RectF()
    private var progY = 0f
    private var barL = 0f
    private var barR = 0f
    private var ctrlY = 0f
    private var ctrlCx = 0f

    private fun musicLayout(base: RectF) {
        art.set(base.left + dp(18f), base.top + dp(46f), base.left + dp(86f), base.top + dp(114f))
        progY = base.top + dp(138f)
        barL = base.left + dp(60f); barR = base.right - dp(60f)
        ctrlY = base.top + dp(172f)
        ctrlCx = base.centerX()
    }

    private fun drawMusicExpanded(c: Canvas, a: Float) {
        val tr = NowPlaying.track
        musicLayout(RectF(cur.left, cur.top, cur.right, cur.top + to.height()))
        val app = tr?.pkg?.let { appLabel(it) } ?: ""
        text(c, app, afterHole, island.holeCy, 12.5f, GREY, Fonts.medium, a, maxW = cur.right - afterHole - dp(60f))
        drawWave(c, cur.right - dp(22f) - dp(22f), island.holeCy, dp(22f), dp(14f), tr?.playing == true, a)
        drawArt(c, tr?.art, art, dp(14f), a)
        val tx = art.right + dp(14f)
        val tw = cur.right - dp(18f) - tx
        text(c, tr?.title ?: "Not Playing", tx, art.top + dp(24f), 17f, Color.WHITE, Fonts.semibold, a, maxW = tw)
        text(c, tr?.artist ?: "", tx, art.top + dp(48f), 14.5f, GREY, Fonts.regular, a, maxW = tw)
        // progress
        val dur = tr?.duration ?: 0L
        val pos = tr?.positionNow() ?: 0L
        val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        p.color = 0x4DFFFFFF; p.alpha = (0x4D * a).toInt()
        rf.set(barL, progY - dp(2.5f), barR, progY + dp(2.5f)); c.drawRoundRect(rf, dp(3f), dp(3f), p)
        p.color = Color.WHITE; p.alpha = (255 * a).toInt()
        rf.set(barL, progY - dp(2.5f), barL + (barR - barL) * frac, progY + dp(2.5f)); c.drawRoundRect(rf, dp(3f), dp(3f), p)
        text(c, fmt(pos), barL - dp(10f), progY, 11.5f, GREY, Fonts.medium, a, Paint.Align.RIGHT)
        text(c, if (dur > 0) "-" + fmt(dur - pos) else "--:--", barR + dp(10f), progY, 11.5f, GREY, Fonts.medium, a)
        // controls
        val on = if (tr != null) Color.WHITE else 0x66FFFFFF
        glyph(c, Glyph.PREV, ctrlCx - dp(80f), ctrlY, dp(26f), on, a, 2.4f)
        glyph(c, if (tr?.playing == true) Glyph.PAUSE else Glyph.PLAY, ctrlCx, ctrlY, dp(34f), on, a, 2.6f)
        glyph(c, Glyph.NEXT, ctrlCx + dp(80f), ctrlY, dp(26f), on, a, 2.4f)
    }

    fun musicHit(x: Float, y: Float): Int {
        musicLayout(to)
        if (abs(y - ctrlY) < dp(26f)) {
            return when {
                abs(x - (ctrlCx - dp(80f))) < dp(36f) -> HIT_PREV
                abs(x - ctrlCx) < dp(36f) -> HIT_PLAY
                abs(x - (ctrlCx + dp(80f))) < dp(36f) -> HIT_NEXT
                else -> HIT_NONE
            }
        }
        if (abs(y - progY) < dp(14f) && x >= barL - dp(6f) && x <= barR + dp(6f)) return HIT_SEEK
        if (y >= art.top - dp(6f) && y <= art.bottom + dp(6f)) return HIT_OPEN
        return HIT_NONE
    }

    fun seekFraction(x: Float): Float { musicLayout(to); return ((x - barL) / (barR - barL)).coerceIn(0f, 1f) }

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    // ---- notification
    private fun drawNotif(c: Canvas, a: Float) {
        val n = island.notif ?: return
        text(c, n.app, afterHole, island.holeCy, 12.5f, GREY, Fonts.medium, a, maxW = cur.right - afterHole - dp(56f))
        text(c, "now", cur.right - dp(18f), island.holeCy, 12f, GREY, Fonts.regular, a, Paint.Align.RIGHT)
        val top = cur.top + dp(44f)
        rf.set(cur.left + dp(16f), top, cur.left + dp(58f), top + dp(42f))
        val av = n.avatar
        if (av != null && !n.hidden) {
            c.save()
            val path = Path().apply { addCircle(rf.centerX(), rf.centerY(), rf.width() / 2f, Path.Direction.CW) }
            c.clipPath(path)
            av.setBounds(rf.left.toInt(), rf.top.toInt(), rf.right.toInt(), rf.bottom.toInt())
            av.alpha = (255 * a).toInt(); av.draw(c)
            c.restore()
            n.icon?.let { ic ->
                val s = dp(17f)
                val br = RectF(rf.right - s + dp(3f), rf.bottom - s + dp(3f), rf.right + dp(3f), rf.bottom + dp(3f))
                bp.alpha = (255 * a).toInt(); c.drawBitmap(ic, null, br, bp)
            }
        } else drawArt(c, n.icon, rf, dp(10f), a)
        val tx = rf.right + dp(12f)
        val tw = cur.right - dp(18f) - tx
        val title = if (n.hidden) n.app else n.title.ifEmpty { n.app }
        val body = if (n.hidden) "New notification" else n.text
        text(c, title, tx, top + dp(12f), 15.5f, Color.WHITE, Fonts.semibold, a, maxW = tw)
        text(c, body, tx, top + dp(32f), 14f, 0xFFD1D1D6.toInt(), Fonts.regular, a, maxW = tw)
    }

    // ---- charging / ringer
    private fun drawCharging(c: Canvas, a: Float) {
        val cy = cur.centerY()
        text(c, "Charging", afterHole, cy, 13.5f, Color.WHITE, Fonts.semibold, a)
        val bw = dp(24f); val bh = dp(12f)
        val bx = cur.right - dp(16f) - bw
        p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.4f); p.color = GREEN; p.alpha = (255 * a).toInt()
        rf.set(bx, cy - bh / 2, bx + bw, cy + bh / 2); c.drawRoundRect(rf, dp(3.5f), dp(3.5f), p)
        p.style = Paint.Style.FILL
        rf.set(bx + dp(2.2f), cy - bh / 2 + dp(2.2f), bx + dp(2.2f) + (bw - dp(4.4f)) * (island.chargeLevel / 100f), cy + bh / 2 - dp(2.2f))
        c.drawRoundRect(rf, dp(2f), dp(2f), p)
        rf.set(bx + bw + dp(1.5f), cy - dp(2.5f), bx + bw + dp(3.2f), cy + dp(2.5f)); c.drawRoundRect(rf, dp(1f), dp(1f), p)
        text(c, "${island.chargeLevel}%", bx - dp(8f), cy, 13.5f, GREEN, Fonts.semibold, a, Paint.Align.RIGHT)
    }

    private fun drawRinger(c: Canvas, a: Float) {
        val cy = cur.centerY()
        val m = island.ringerMode
        val color = when (m) { AudioManager.RINGER_MODE_SILENT -> 0xFFFF453A.toInt(); AudioManager.RINGER_MODE_VIBRATE -> 0xFFFF9F0A.toInt(); else -> Color.WHITE }
        val gx = afterHole + dp(10f)
        glyph(c, Glyph.BELL, gx, cy, dp(18f), color, a, 2.2f)
        if (m != AudioManager.RINGER_MODE_NORMAL) {
            p.color = color; p.alpha = (255 * a).toInt(); p.strokeWidth = dp(2f); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            c.drawLine(gx - dp(9f), cy - dp(9f), gx + dp(9f), cy + dp(9f), p)
            p.style = Paint.Style.FILL
        }
        val label = when (m) { AudioManager.RINGER_MODE_SILENT -> "Silent"; AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"; else -> "Ring" }
        text(c, label, cur.right - dp(16f), cy, 13.5f, color, Fonts.semibold, a, Paint.Align.RIGHT)
    }

    // ---------------------------------------------------------------- helpers

    private fun drawArt(c: Canvas, b: android.graphics.Bitmap?, r: RectF, corner: Float, a: Float) {
        if (b != null) {
            c.save()
            val path = Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) }
            c.clipPath(path)
            bp.alpha = (255 * a).toInt()
            c.drawBitmap(b, null, r, bp)
            c.restore()
        } else {
            p.color = 0xFF2C2C2E.toInt(); p.alpha = (255 * a).toInt()
            c.drawRoundRect(r, corner, corner, p)
            glyph(c, Glyph.MUSIC, r.centerX(), r.centerY(), r.width() * 0.5f, GREY, a, 2f)
        }
    }

    private fun glyph(c: Canvas, g: Glyph, cx: Float, cy: Float, size: Float, color: Int, a: Float, stroke: Float) {
        c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(size / 24f, size / 24f)
        p.color = color; p.alpha = (Color.alpha(color) * a).toInt()
        Glyphs.draw(c, g, p, stroke)
        c.restore()
    }

    /** Text vertically centred on [cy]. */
    private fun text(c: Canvas, s: String, x: Float, cy: Float, sizeSp: Float, color: Int, tf: android.graphics.Typeface, a: Float,
                     align: Paint.Align = Paint.Align.LEFT, maxW: Float = 0f) {
        if (s.isEmpty()) return
        tp.textSize = sizeSp * resources.displayMetrics.scaledDensity
        tp.typeface = tf; tp.color = color; tp.alpha = (Color.alpha(color) * a).toInt(); tp.textAlign = align
        val str = if (maxW > 0f) TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END) else s
        c.drawText(str, 0, str.length, x, cy - (tp.ascent() + tp.descent()) / 2f, tp)
    }

    private val labels = HashMap<String, String>()
    private fun appLabel(pkg: String): String = labels.getOrPut(pkg) {
        try { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { "" }
    }

    // ---------------------------------------------------------------- touch

    private var downX = 0f
    private var downY = 0f
    private var handled = false
    private val longPress = Runnable { handled = true; pressTo(1f); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); island.onLongPress() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> { island.onOutsideTouch(); return false }
            MotionEvent.ACTION_DOWN -> {
                if (alphaNow < 0.5f || !cur.contains(e.x, e.y)) return false
                downX = e.x; downY = e.y; handled = false
                val compact = newKind != Kind.MUSIC_EXPANDED && newKind != Kind.NOTIF
                if (compact) pressTo(0.94f)
                postDelayed(longPress, 420)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!handled && downY - e.y > dp(26f)) { handled = true; removeCallbacks(longPress); pressTo(1f); island.onSwipeUp() }
                else if (!handled && e.y - downY > dp(18f)) { handled = true; removeCallbacks(longPress); pressTo(1f); island.onSwipeDown() }
                else if (!handled && abs(e.x - downX) > dp(28f) && abs(e.x - downX) > abs(e.y - downY)) {
                    handled = true; removeCallbacks(longPress); pressTo(1f)
                    flingSide(if (e.x > downX) 1f else -1f)
                }
                else if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) removeCallbacks(longPress)
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (press != 1f) pressTo(1f)
                if (!handled && abs(e.x - downX) < slop * 1.5f && abs(e.y - downY) < slop * 1.5f) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    island.onTap(e.x, e.y)
                }
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); if (press != 1f) pressTo(1f) }
        }
        return true
    }
}
