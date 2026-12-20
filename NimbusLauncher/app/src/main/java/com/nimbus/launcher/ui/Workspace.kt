package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.haptic
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Horizontal pager: [Today View] + home pages + [App Library]. Handles page swipes,
 * pull-down (Spotlight / Control Center / notifications), swipe-up, double-tap and long-press on empty space.
 */
@SuppressLint("ViewConstructor")
class Workspace(private val L: Launcher) : ViewGroup(L) {
    private val scroller = OverScroller(L, Anim.page)
    private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(L).scaledTouchSlop
    private val minFling = 360.dp
    private var downX = 0f
    private var downY = 0f
    private var downRawY = 0f
    private var lastX = 0f
    private var scrollF = 0f
    private var downTime = -1L
    private var downInTopRight = false
    private var downInTopLeft = false
    private var mode = NONE

    var hasToday = false
        private set
    var hasLibrary = false
        private set
    var currentPage = 0
        private set

    val homeStart get() = if (hasToday) 1 else 0
    val homeEnd get() = (childCount - 1 - (if (hasLibrary) 1 else 0)).coerceAtLeast(homeStart)
    // When Swipe Left / Swipe Right are set to an app or action, the Home Screen edges rubber-band instead of
    // revealing Today View / App Library, and a long enough pull runs the action.
    private val sideRight get() = !L.editMode && currentPage >= homeStart && L.sideAction(left = false) != "page"
    private val sideLeft get() = !L.editMode && currentPage <= homeEnd && L.sideAction(left = true) != "page"
    private val minPage get() = if (L.editMode || sideRight) homeStart else 0
    private val maxPage get() = if (L.editMode || sideLeft) homeEnd else (childCount - 1).coerceAtLeast(0)
    private var edgeOver = 0f

    fun isHomePage(page: Int) = page in homeStart..homeEnd

    fun setPages(today: View?, pages: List<View>, library: View?) {
        val keepHome = currentPage - homeStart
        removeAllViews()
        hasToday = today != null
        hasLibrary = library != null
        today?.let { addView(it) }
        pages.forEach { addView(it) }
        library?.let { addView(it) }
        currentPage = (homeStart + keepHome).coerceIn(0, (childCount - 1).coerceAtLeast(0))
        if (width > 0) scrollTo(currentPage * width, 0)
        requestLayout()
    }

    fun pageView(i: Int): View? = getChildAt(i)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val ws = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val hs = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(ws, hs)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for (i in 0 until childCount) getChildAt(i).layout(i * w, 0, (i + 1) * w, b - t)
        if (scroller.isFinished && mode != PAGING) {
            val target = currentPage * w
            if (scrollX != target) scrollTo(target, 0)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scroller.abortAnimation()
        scrollTo(currentPage * w, 0)
    }

    fun snapToPage(page: Int, durationMs: Int = -1) {
        val p = page.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        val target = p * width
        val dx = target - scrollX
        val changed = p != currentPage
        currentPage = p
        if (!scroller.isFinished) scroller.abortAnimation()
        val base = if (durationMs > 0) durationMs else (300 + abs(dx) * 120 / width.coerceAtLeast(1)).coerceAtMost(520)
        scroller.startScroll(scrollX, 0, dx, 0, Anim.d(base).toInt())
        postInvalidateOnAnimation()
        if (changed) L.onPageSelected(p)
    }

    fun setPageImmediate(page: Int) {
        scroller.abortAnimation()
        currentPage = page.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        scrollTo(currentPage * width, 0)
        L.onPageSelected(currentPage)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            postInvalidateOnAnimation()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) {
            applyEffect()
            L.onWorkspaceScroll(l.toFloat() / width)
        }
    }

    // ---------------------------------------------------------------- page transition effects (realme / ColorOS style)

    private var effectDirty = false

    fun resetEffects() {
        for (i in 0 until childCount) resetPage(getChildAt(i))
        effectDirty = false
    }

    private fun resetPage(c: View) {
        c.rotationY = 0f; c.rotation = 0f; c.scaleX = 1f; c.scaleY = 1f; c.alpha = 1f; c.translationX = 0f; c.translationY = 0f
        c.pivotX = c.width / 2f; c.pivotY = c.height / 2f
    }

    private fun applyEffect() {
        val effect = L.prefs.pageEffect
        if (effect == "slide" || Anim.reduceMotion) { if (effectDirty) resetEffects(); return }
        effectDirty = true
        val w = width.toFloat()
        val h = height.toFloat()
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val off = (c.left - scrollX) / w
            if (off <= -1f || off >= 1f || off == 0f) { resetPage(c); continue }
            val a = kotlin.math.abs(off)
            when (effect) {
                "cube" -> {
                    c.cameraDistance = w * 12f
                    c.pivotX = if (off < 0) w else 0f
                    c.pivotY = h / 2f
                    c.rotationY = 90f * off
                }
                "depth" -> {
                    if (off < 0) {
                        c.translationX = -off * w
                        val s = 1f - 0.22f * a
                        c.scaleX = s; c.scaleY = s
                        c.alpha = 1f - a
                    } else resetPage(c)
                }
                "rotate" -> {
                    c.pivotX = w / 2f
                    c.pivotY = h * 1.4f
                    c.rotation = 18f * off
                }
                "fade" -> {
                    c.translationX = -off * w * 0.7f
                    c.alpha = 1f - a
                }
                "zoom" -> {
                    val s = 1f - 0.18f * a
                    c.scaleX = s; c.scaleY = s
                    c.alpha = 1f - 0.6f * a
                }
                // realme "Roll": pages ride around the inside of a cylinder
                "roll" -> {
                    c.cameraDistance = w * 8f
                    c.pivotX = w / 2f; c.pivotY = h / 2f
                    c.rotationY = -42f * off
                    val s = 1f - 0.12f * a
                    c.scaleX = s; c.scaleY = s
                }
                // realme "Flip": the page turns over like a card
                "flip" -> {
                    c.cameraDistance = w * 14f
                    c.pivotX = w / 2f; c.pivotY = h / 2f
                    c.translationX = -off * w
                    c.rotationY = 180f * off
                    c.alpha = if (a < 0.5f) 1f else 0f
                }
                // realme "Tilt": pages swing on their outer edge
                "tilt" -> {
                    c.cameraDistance = w * 10f
                    c.pivotX = if (off < 0) 0f else w
                    c.pivotY = h / 2f
                    c.rotationY = -32f * off
                }
                // "Stack": the new page slides over the old one, which sinks back and dims
                "stack" -> {
                    if (off < 0) { c.translationX = -off * w; val s = 1f - 0.1f * a; c.scaleX = s; c.scaleY = s; c.alpha = 1f - 0.5f * a } else resetPage(c)
                }
                // "Accordion": pages squeeze toward their edge like a folding fan
                "accordion" -> {
                    c.pivotX = if (off < 0) w else 0f; c.pivotY = h / 2f
                    c.scaleX = 1f - a
                }
                // "Wave": pages dip and lift as they pass
                "wave" -> {
                    c.translationY = kotlin.math.sin(a * Math.PI).toFloat() * 36f.dp
                    c.rotation = 6f * off
                }
                // "Carousel" (Zpic): pages ride a 3D carousel, the side ones turned and set back
                "carousel" -> {
                    c.cameraDistance = w * 10f
                    c.pivotX = w / 2f; c.pivotY = h / 2f
                    c.rotationY = -55f * off
                    c.translationX = -off * w * 0.25f
                    val s = 1f - 0.25f * a
                    c.scaleX = s; c.scaleY = s
                    c.alpha = 1f - 0.35f * a
                }
                // "Parallax": the incoming page moves at half speed beneath the outgoing one
                "parallax" -> {
                    if (off > 0) { c.translationX = -off * w * 0.5f; c.alpha = 1f - 0.4f * a } else resetPage(c)
                }
                // "Swing": pages hang from their top edge and swing in
                "swing" -> {
                    c.cameraDistance = w * 10f
                    c.pivotX = w / 2f; c.pivotY = 0f
                    c.rotationX = 0f
                    c.rotation = 12f * off
                    c.translationY = 24f.dp * a
                }
                // realme "Card": pages shrink into cards and slide together
                "card" -> {
                    val k = (a * 3f).coerceAtMost(1f)
                    val s = 1f - 0.14f * k
                    c.scaleX = s; c.scaleY = s
                    c.translationX = -off * w * 0.1f
                    c.translationY = 18f.dp * k
                }
            }
        }
    }

    // ---------------------------------------------------------------- pinch-in to edit (realme gesture)

    private var pinchScale = 1f
    /** Unclamped pinch scale and the two-finger centre, to tell pinch in / out from two-finger swipes. */
    private var rawScale = 1f
    private var twoStartY = Float.NaN
    private var twoLastY = 0f
    private var twoStartX = 0f
    private var twoLastX = 0f
    private var twoCancelled = false

    private fun twoFingerY(ev: MotionEvent): Float =
        if (ev.pointerCount >= 2) (ev.getY(0) + ev.getY(1)) / 2f else ev.getY(0)

    private fun startTwoFinger(ev: MotionEvent) {
        pinchScale = 1f; rawScale = 1f
        twoStartY = twoFingerY(ev); twoLastY = twoStartY
        twoStartX = (ev.getX(0) + ev.getX(1)) / 2f; twoLastX = twoStartX
        twoCancelled = ev.pointerCount != 2
    }

    private val scaleDetector = android.view.ScaleGestureDetector(L, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
            rawScale *= d.scaleFactor
            pinchScale = (pinchScale * d.scaleFactor).coerceIn(0.5f, 1.2f)
            val s = (0.86f + 0.14f * ((pinchScale - 0.5f) / 0.5f)).coerceIn(0.86f, 1f)
            getChildAt(currentPage)?.let { it.scaleX = s; it.scaleY = s }
            return true
        }
    })

    private fun endPinch(cancelled: Boolean) {
        getChildAt(currentPage)?.animate()?.scaleX(1f)?.scaleY(1f)?.translationY(0f)?.setDuration(Anim.d(220))?.start()
        L.onTwoFingerEnd(cancelled || twoCancelled)
        pinchScale = 1f; rawScale = 1f; twoStartY = Float.NaN
    }

    private fun trackTwoFinger(ev: MotionEvent) {
        if (ev.pointerCount > 2 && !twoCancelled) { twoCancelled = true; L.hint.cancel() }
        if (ev.pointerCount >= 2 && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            if (twoStartY.isNaN()) twoStartY = twoFingerY(ev)
            twoLastY = twoFingerY(ev)
            twoLastX = (ev.getX(0) + ev.getX(1)) / 2f
            // The page follows the fingers a little, so you can feel the swipe
            if (rawScale in 0.85f..1.18f) getChildAt(currentPage)?.translationY = ((twoLastY - twoStartY) * 0.25f).coerceIn(-40f.dp, 40f.dp)
            if (!twoCancelled) {
                val dp = 1f.dp
                L.onTwoFingerMove(TwoFinger.read(rawScale, (twoLastX - twoStartX) / dp, (twoLastY - twoStartY) / dp))
            }
        }
    }

    // ------------------------------------------------------------------ touch

    private fun begin(ev: MotionEvent) {
        if (ev.downTime == downTime) return
        downTime = ev.downTime
        downX = ev.x; downY = ev.y; lastX = ev.x; downRawY = ev.rawY
        scrollF = scrollX.toFloat()
        mode = NONE
        downInTopRight = ev.y < height * 0.16f && ev.x > width * 0.55f
        downInTopLeft = ev.y < height * 0.16f && ev.x < width * 0.45f
        vt?.recycle()
        vt = VelocityTracker.obtain()
        vt?.addMovement(ev)
    }

    private fun decide(ev: MotionEvent) {
        val dx = ev.x - downX
        val dy = ev.y - downY
        val onHome = isHomePage(currentPage) && scroller.isFinished
        if (abs(dx) > slop && abs(dx) > abs(dy) * 1.1f) {
            mode = PAGING
            lastX = ev.x
            scrollF = scrollX.toFloat()
            parent?.requestDisallowInterceptTouchEvent(true)
        } else if (L.reachOn && abs(dy) > slop && abs(dy) > abs(dx)) {
            // While Reachability is active a swipe up returns the screen; a swipe down does nothing
            mode = IGNORE
            if (dy < 0) L.exitReach()
        } else if (dy > slop && dy > abs(dx) && onHome && !L.editMode) {
            if (L.prefs.reach && downY > height * 0.6f) {
                mode = REACH
            } else {
                mode = PULL_DOWN
                L.onPullDownStart(if (downInTopRight) 1 else if (downInTopLeft) 2 else 0)
            }
        } else if (dy < -slop && -dy > abs(dx) && onHome && !L.editMode) {
            mode = PULL_UP
            L.onPullUpStart()
        } else if (abs(dy) > slop && !onHome) {
            mode = IGNORE
        }
        if (mode != NONE) removeCallbacks(longPressRunnable)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN && isHomePage(currentPage) && !L.editMode && mode != PAGING) {
            mode = PINCH
            startTwoFinger(ev)
            removeCallbacks(longPressRunnable)
            scaleDetector.onTouchEvent(ev)
            return true
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                begin(ev)
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                    mode = PAGING
                    scrollF = scrollX.toFloat()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                if (mode == NONE) decide(ev)
                return mode == PAGING || mode == PULL_DOWN || mode == PULL_UP || mode == REACH
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (mode == NONE || mode == IGNORE) mode = NONE
        }
        return false
    }

    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private val longPressRunnable = Runnable {
        if (mode == NONE && isHomePage(currentPage)) {
            mode = IGNORE
            haptic(android.view.HapticFeedbackConstants.LONG_PRESS)
            L.onEmptyLongPress()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN && mode == NONE && isHomePage(currentPage) && !L.editMode) {
            mode = PINCH
            startTwoFinger(ev)
            removeCallbacks(longPressRunnable)
        }
        if (mode == PINCH) {
            scaleDetector.onTouchEvent(ev)
            trackTwoFinger(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                endPinch(ev.actionMasked == MotionEvent.ACTION_CANCEL)
                mode = NONE
                vt?.recycle(); vt = null
            }
            return true
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                begin(ev)
                postDelayed(longPressRunnable, 480)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                if (mode == NONE) decide(ev)
                when (mode) {
                    PAGING -> dragPages(ev)
                    PULL_DOWN -> L.onPullDownMove(ev.y - downY)
                    PULL_UP -> L.onPullUpMove(downY - ev.y)
                    REACH -> L.onReachMove(ev.rawY - downRawY)
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                vt?.addMovement(ev)
                vt?.computeCurrentVelocity(1000)
                val vx = vt?.xVelocity ?: 0f
                val vy = vt?.yVelocity ?: 0f
                when (mode) {
                    PAGING -> finishPaging(vx)
                    PULL_DOWN -> { L.onPullDownMove(ev.y - downY); L.onPullDownEnd(vy) }
                    REACH -> L.onReachEnd(ev.rawY - downRawY, vy)
                    PULL_UP -> { L.onPullUpMove(downY - ev.y); L.onPullUpEnd(vy) }
                    NONE -> handleTap(ev)
                }
                mode = NONE
                vt?.recycle(); vt = null
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                when (mode) {
                    PAGING -> { L.hint.cancel(); finishPaging(0f) }
                    PULL_DOWN -> { L.onPullDownMove(0f); L.onPullDownEnd(0f) }
                    PULL_UP -> L.hint.cancel()
                    REACH -> L.onReachEnd(0f, 0f)
                }
                mode = NONE
                vt?.recycle(); vt = null
            }
        }
        return true
    }

    private fun handleTap(ev: MotionEvent) {
        if (ev.eventTime - ev.downTime > 350) return
        val now = ev.eventTime
        val dbl = now - lastTapTime < 320 && abs(ev.x - lastTapX) < 60.dp && abs(ev.y - lastTapY) < 60.dp
        lastTapTime = now; lastTapX = ev.x; lastTapY = ev.y
        if (dbl) { lastTapTime = 0; L.onDoubleTap() } else L.onEmptyTap()
    }

    private fun dragPages(ev: MotionEvent) {
        val dx = lastX - ev.x
        lastX = ev.x
        val minX = minPage * width.toFloat()
        val maxX = maxPage * width.toFloat()
        var nx = scrollF + dx
        if (nx < minX || nx > maxX) nx = scrollF + dx * 0.32f
        scrollF = nx
        edgeOver = when { nx < minX -> nx - minX; nx > maxX -> nx - maxX; else -> 0f }
        scrollTo(nx.roundToInt(), 0)
        // A short pull past the edge (about a tenth of the screen) is enough
        when {
            edgeOver < 0f && sideRight -> L.onSideMove(left = false, -edgeOver, width * 0.035f)
            edgeOver > 0f && sideLeft -> L.onSideMove(left = true, edgeOver, width * 0.035f)
            else -> L.hint.move(0f)
        }
    }

    private fun finishPaging(vx: Float) {
        val over = edgeOver
        edgeOver = 0f
        // Past the edge far enough, or a quick flick toward it
        if (over != 0f && L.hint.active) {
            val left = over > 0f
            if (L.onSideEnd(left, flick = if (left) vx < -minFling * 1.5f else vx > minFling * 1.5f)) { snapToPage(currentPage); return }
        } else L.hint.cancel()
        val pos = scrollX.toFloat() / width.coerceAtLeast(1)
        val target = when {
            vx < -minFling -> floor(pos).toInt() + 1
            vx > minFling -> ceil(pos).toInt() - 1
            else -> pos.roundToInt()
        }.coerceIn(minPage, maxPage)
        snapToPage(target)
    }

    companion object {
        private const val NONE = 0
        private const val PAGING = 1
        private const val PULL_DOWN = 2
        private const val PULL_UP = 3
        private const val IGNORE = 4
        private const val PINCH = 5
        private const val REACH = 6
    }
}
