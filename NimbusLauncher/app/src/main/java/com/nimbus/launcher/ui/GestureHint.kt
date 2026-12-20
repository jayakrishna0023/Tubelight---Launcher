package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.HomeActions
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.hapticTick
import kotlin.math.abs

/**
 * When a gesture has gone far enough to run. It runs only if the fingers are still past the point when
 * they lift: going back cancels it. A quick flick runs it too, unless the gesture was already taken back.
 */
class GestureArm(private val threshold: Float) {
    var progress = 0f
        private set
    var armed = false
        private set
    private var ticked = false

    /** Feeds the distance so far. True once, the first time it arms: the moment for the haptic tick. */
    fun update(distance: Float): Boolean {
        progress = (distance / threshold.coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
        armed = distance >= threshold
        if (!armed || ticked) return false
        ticked = true
        return true
    }

    fun fires(flick: Boolean): Boolean = armed || (flick && !ticked)
}

/** Tells pinches and two-finger swipes apart from the fingers' spread and the movement of their middle. */
object TwoFinger {
    enum class Kind { NONE, PINCH_IN, PINCH_OUT, LEFT, RIGHT, UP, DOWN }
    /** [progress] 1 or more: far enough to run. */
    class Read(val kind: Kind, val progress: Float)

    fun read(scale: Float, dxDp: Float, dyDp: Float): Read {
        val pinch = if (scale < 1f) Read(Kind.PINCH_IN, (1f - scale) / 0.2f) else Read(Kind.PINCH_OUT, (scale - 1f) / 0.3f)
        val swipe = when {
            abs(dxDp) > abs(dyDp) * 1.4f -> Read(if (dxDp < 0f) Kind.LEFT else Kind.RIGHT, abs(dxDp) / 72f)
            abs(dyDp) > abs(dxDp) * 1.4f -> Read(if (dyDp < 0f) Kind.UP else Kind.DOWN, abs(dyDp) / 80f)
            else -> Read(Kind.NONE, 0f)
        }
        // Fingers that moved together without spreading make a swipe
        return if (scale in 0.85f..1.18f && swipe.progress >= pinch.progress) swipe else pinch
    }
}

/**
 * The live hint: a small tab at the edge a swipe uncovers (or a disc in the middle for a pinch) showing
 * what the gesture will do, filling up as it arms. Also decides whether the gesture runs.
 */
@SuppressLint("ViewConstructor")
class GestureHintView(private val L: Launcher) : View(L) {
    enum class Edge { TOP, BOTTOM, LEFT, RIGHT, MIDDLE }

    private var arm: GestureArm? = null
    private var edge = Edge.TOP
    private var action = "none"
    private var along = 0.5f
    private var shown = false
    private var glyph = Glyph.APPS
    private var iconKey: String? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rf = RectF()
    private val path = Path()

    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** [along]: where on the edge, 0 to 1. [visible] false when the gesture already shows itself (Spotlight being pulled down). */
    fun begin(edge: Edge, action: String, threshold: Float, along: Float = 0.5f, visible: Boolean = true) {
        this.edge = edge; this.action = action; this.along = along
        arm = GestureArm(threshold)
        lastProgress = 0f
        animate().cancel()
        shown = visible && action != "none" && action != "page" && L.prefs.sp.getBoolean(PREF, true)
        if (!shown) { visibility = GONE; return }
        iconKey = if (action.startsWith("app:")) action.removePrefix("app:") else null
        glyph = glyphFor(action)
        alpha = 1f
        visibility = VISIBLE
        invalidate()
    }

    val active get() = arm != null
    val currentAction get() = action
    val currentEdge get() = edge
    /** The tick when it armed was felt, so running it needs no second one. */
    val ticks get() = shown

    fun move(distance: Float) {
        val a = arm ?: return
        val before = a.progress
        val tick = a.update(distance.coerceAtLeast(0f))
        if (!shown) return
        if (tick) hapticTick()
        if (tick || a.progress != before) invalidate()
    }

    /** Fingers are up: hides the hint and says whether the gesture runs. */
    fun end(flick: Boolean = false): Boolean {
        val run = arm?.fires(flick) ?: false
        arm = null
        hide()
        return run
    }

    fun cancel() { arm = null; hide() }

    private fun hide() {
        if (visibility != VISIBLE) return
        shown = false
        animate().cancel()
        animate().alpha(0f).setDuration(140).withEndAction { if (arm == null) visibility = GONE; alpha = 1f }.start()
    }

    override fun onDraw(c: Canvas) {
        val pr = arm?.progress ?: lastProgress
        lastProgress = pr
        if (pr <= 0.02f) return
        val armed = pr >= 1f
        // Slides in over the first half of the way, then fills
        val inn = (pr * 2f).coerceAtMost(1f)
        val w = width.toFloat(); val h = height.toFloat()
        val long = 64f.dp; val deep = 54f.dp; val r = 20f.dp
        val iconSize = 26f.dp
        val cx: Float; val cy: Float
        path.reset()
        when (edge) {
            Edge.TOP -> {
                val d = L.insetTop + deep
                val x = (w * along).coerceIn(long / 2 + 8f.dp, w - long / 2 - 8f.dp)
                val y = -d + d * inn
                rf.set(x - long / 2, y - r, x + long / 2, y + d); cx = x; cy = y + d - deep / 2
            }
            Edge.BOTTOM -> {
                val d = L.insetBottom + deep
                val y = h - d * inn
                rf.set(w / 2 - long / 2, y, w / 2 + long / 2, y + d + r); cx = w / 2; cy = y + deep / 2
            }
            Edge.LEFT -> {
                val d = L.insetLeft + deep
                val x = -d + d * inn
                rf.set(x - r, h / 2 - long / 2, x + d, h / 2 + long / 2); cx = x + d - deep / 2; cy = h / 2
            }
            Edge.RIGHT -> {
                val d = L.insetRight + deep
                val x = w - d * inn
                rf.set(x, h / 2 - long / 2, x + d + r, h / 2 + long / 2); cx = x + deep / 2; cy = h / 2
            }
            Edge.MIDDLE -> {
                val s = 36f.dp * (0.6f + 0.4f * inn)
                rf.set(w / 2 - s, h / 2 - s, w / 2 + s, h / 2 + s); cx = w / 2; cy = h / 2
            }
        }
        val rad = if (edge == Edge.MIDDLE) rf.width() / 2 else r
        path.addRoundRect(rf, rad, rad, Path.Direction.CW)
        c.save()
        c.clipPath(path)
        c.drawColor(Palette.menuBg)
        p.color = if (armed) Palette.accent else (Palette.accent and 0x00FFFFFF) or 0x73000000
        val f = ((pr - 0.25f) / 0.75f).coerceIn(0f, 1f)
        if (f > 0f) when (edge) {
            Edge.TOP -> c.drawRect(rf.left, rf.top, rf.right, rf.top + rf.height() * f, p)
            Edge.BOTTOM -> c.drawRect(rf.left, rf.bottom - rf.height() * f, rf.right, rf.bottom, p)
            Edge.LEFT -> c.drawRect(rf.left, rf.top, rf.left + rf.width() * f, rf.bottom, p)
            Edge.RIGHT -> c.drawRect(rf.right - rf.width() * f, rf.top, rf.right, rf.bottom, p)
            Edge.MIDDLE -> c.drawCircle(cx, cy, rf.width() / 2 * f, p)
        }
        c.restore()
        val s = iconSize * (if (armed) 1.12f else 1f)
        val bmp = iconKey?.let { L.app.icons.get(it) }
        if (bmp != null) {
            rf.set(cx - s * 0.62f, cy - s * 0.62f, cx + s * 0.62f, cy + s * 0.62f)
            c.drawBitmap(bmp, null, rf, bmpPaint)
        } else {
            c.save()
            c.translate(cx - s / 2, cy - s / 2); c.scale(s / 24f, s / 24f)
            p.color = if (armed) onAccent() else Palette.text
            Glyphs.draw(c, glyph, p, 2f)
            c.restore()
        }
    }

    private var lastProgress = 0f

    private fun onAccent(): Int = if (Color.luminance(Palette.accent) > 0.5f) 0xFF1C1C1E.toInt() else Color.WHITE

    companion object {
        const val PREF = "gesture_hint"

        fun glyphFor(action: String): Glyph = HomeActions.get(action)?.glyph ?: when (action) {
            "notifcenter" -> Glyph.BELL
            "quicksettings" -> Glyph.GRID
            "today" -> Glyph.SUN
            "recents" -> Glyph.LIST
            "edit" -> Glyph.EDIT
            "widgets" -> Glyph.WIDGET
            "assistant" -> Glyph.SPARKLE
            else -> Glyph.APPS
        }
    }
}
