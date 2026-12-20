package com.nimbus.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.nimbus.launcher.icons.Shapes
import com.nimbus.launcher.model.FolderItem
import com.nimbus.launcher.model.Item
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.haptic
import kotlin.math.hypot
import kotlin.math.max

interface IconHost {
    val editMode: Boolean
    fun onIconClick(v: IconView)
    fun onIconLongPress(v: IconView)
    fun canDrag(v: IconView): Boolean
    fun onIconDragStart(v: IconView, rawX: Float, rawY: Float)
    fun onRemoveClick(v: IconView)
}

class IconView(context: Context, private val host: IconHost) : View(context) {
    enum class Kind { APP, FOLDER, SHORTCUT }
    enum class Container { PAGE, DOCK, FOLDER, LIBRARY, SEARCH, WIDGET }

    var kind = Kind.APP
    var container = Container.PAGE
    var item: Item? = null
    var appKey: String? = null
    var folderRef: FolderItem? = null

    var label: String = ""
        set(v) { field = v.replace('\n', ' '); ellipsized = null; contentDescription = v; invalidate() }
    var icon: Bitmap? = null
        set(v) { field = v; invalidate() }
    var folderIcons: List<Bitmap?> = emptyList()
        set(v) { field = v; invalidate() }
    var showLabel = true
        set(v) { field = v; invalidate() }
    var iconSize = 60.dp
        set(v) { field = v; requestLayout(); invalidate() }
    var labelColor = Color.WHITE
        set(v) { field = v; labelPaint.color = v; invalidate() }
    var labelShadow = true
        set(v) {
            field = v
            if (v) labelPaint.setShadowLayer(3f.dp, 0f, 0.6f.dp, 0x80000000.toInt()) else labelPaint.clearShadowLayer()
            invalidate()
        }
    var badge = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var badgeStyle = "count"
    /** iOS blue dot before the name of a newly installed app (until it is opened). */
    var newDot = false
        set(v) { if (field != v) { field = v; ellipsized = null; invalidate() } }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A84FF.toInt() }
    var editing = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var allowRemove = true

    /** realme-style Large Folder (2x2): apps inside open with one tap. */
    var large = false
    var largeRect: RectF? = null
    var folderKeys: List<String> = emptyList()
    /** Key of the mini-app tapped inside a Large Folder (null = open the folder). */
    var tappedKey: String? = null
        private set

    /** 0 = normal, 1 = live Calendar icon (today's date), 2 = live Clock icon (moving hands). */
    var dynamic = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var dynamicDark = false
    var shapeName = "squircle"
    private val dynPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val slotRect = RectF()

    private var pressAmount = 0f
    private var pressAnim: ValueAnimator? = null
    private var hoverAmount = 0f
    private var hoverAnim: ValueAnimator? = null

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Fonts.medium
        setShadowLayer(3f.dp, 0f, 0.6f.dp, 0x80000000.toInt())
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Stays inside its pill with the largest system fonts too
        color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Fonts.semibold; textSize = minOf(12f.sp, 15f.dp)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimFilter = LightingColorFilter(0xFF9A9A9A.toInt(), 0)
    private var ellipsized: CharSequence? = null
    private var ellipsizedWidth = 0
    private val rect = RectF()
    private val tmpPath = Path()

    var labelSize: Float
        get() = labelPaint.textSize
        set(v) { labelPaint.textSize = v; labelPaint.typeface = Fonts.styled(Fonts.medium); ellipsized = null; invalidate() }

    init {
        labelPaint.textSize = 12f.sp
        isHapticFeedbackEnabled = true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (kind == Kind.FOLDER) Glass.register(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this); removeCallbacks(longPressRunnable) }

    /** Same arithmetic as [GridMath], so icons and widgets line up to the pixel. */
    private val labelBlock: Int get() = if (showLabel) 5.dp + GridMath.labelHeight(labelPaint.textSize) else 0

    fun iconLeft(): Float = ((width - iconSize) / 2).toFloat()
    fun iconTop(): Float = max(0, (height - (iconSize + labelBlock)) / 2).toFloat()

    /** Icon rect in this view's coordinates. */
    fun iconRect(out: RectF = RectF()): RectF {
        val lr = largeRect
        if (large && kind == Kind.FOLDER && lr != null) { out.set(lr); return out }
        val l = iconLeft(); val t = iconTop()
        out.set(l, t, l + iconSize, t + iconSize)
        return out
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) iconSize + 16.dp else MeasureSpec.getSize(widthMeasureSpec)
        val wantH = iconSize + labelBlock + 8.dp
        val h = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            MeasureSpec.AT_MOST -> minOf(wantH, MeasureSpec.getSize(heightMeasureSpec))
            else -> wantH
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        if (large && kind == Kind.FOLDER && largeRect != null) { drawLarge(canvas); return }
        val l = iconLeft()
        val t = iconTop()
        val s = iconSize.toFloat()
        val cx = l + s / 2f
        val cy = t + s / 2f

        // Folder-creation hover: an expanding glass square behind the target icon
        if (hoverAmount > 0f) {
            val g = s * (0.5f + 0.18f * hoverAmount)
            fillPaint.color = 0x59FFFFFF
            fillPaint.alpha = (0x59 * hoverAmount).toInt()
            val p = Shapes.path("squircle", g * 2f)
            canvas.save(); canvas.translate(cx - g, cy - g); canvas.drawPath(p, fillPaint); canvas.restore()
        }

        val pressScale = 1f - 0.04f * pressAmount
        canvas.save()
        canvas.scale(pressScale, pressScale, cx, cy)
        bmpPaint.colorFilter = if (pressAmount > 0.05f) dimFilter else null
        when (kind) {
            Kind.FOLDER -> drawFolder(canvas, l, t, s)
            else -> {
                val b = icon
                if (dynamic != 0) {
                    drawDynamic(canvas, l, t, s)
                } else if (b != null) {
                    rect.set(l, t, l + s, t + s)
                    canvas.drawBitmap(b, null, rect, bmpPaint)
                } else {
                    fillPaint.color = 0x55FFFFFF
                    canvas.save(); canvas.translate(l, t); canvas.drawPath(Shapes.path("squircle", s), fillPaint); canvas.restore()
                }
            }
        }
        canvas.restore()

        if (badge > 0 && badgeStyle != "off" && !editing) drawBadge(canvas, l, t, s)
        if (editing && allowRemove && host.editMode) drawRemove(canvas, l, t)

        if (showLabel && label.isNotEmpty()) {
            val dotR = labelPaint.textSize * 0.27f
            val dotGap = dotR * 1.4f
            val dotW = if (newDot) (dotR * 2 + dotGap) else 0f
            val avail = width - 4.dp - dotW.toInt()
            if (ellipsized == null || ellipsizedWidth != avail) {
                ellipsized = TextUtils.ellipsize(label, labelPaint, avail.toFloat(), TextUtils.TruncateAt.END)
                ellipsizedWidth = avail
            }
            val text = ellipsized ?: label
            val y = t + s + 5.dp - labelPaint.ascent()
            val cxText = width / 2f + dotW / 2f
            if (newDot) {
                val tw = labelPaint.measureText(text, 0, text.length)
                canvas.drawCircle(cxText - tw / 2f - dotGap - dotR, y + (labelPaint.ascent() + labelPaint.descent()) / 2f, dotR, dotPaint)
            }
            canvas.drawText(text, 0, text.length, cxText, y, labelPaint)
        }
    }

    private fun drawFolder(canvas: Canvas, l: Float, t: Float, s: Float) {
        tmpPath.reset()
        tmpPath.addPath(Shapes.path("squircle", s), l, t)
        if (container == Container.LIBRARY) {
            fillPaint.color = 0x40FFFFFF
            canvas.drawPath(tmpPath, fillPaint)
        } else {
            Glass.draw(canvas, this, l, t, l + s, t + s, s * 0.23f, Glass.Kind.FOLDER_ICON, tmpPath)
        }
        val pad = s * 0.13f
        val gap = s * 0.055f
        val mini = (s - 2 * pad - 2 * gap) / 3f
        for (i in 0 until minOf(9, folderIcons.size)) {
            val b = folderIcons[i] ?: continue
            val col = i % 3
            val row = i / 3
            val x = l + pad + col * (mini + gap)
            val y = t + pad + row * (mini + gap)
            rect.set(x, y, x + mini, y + mini)
            canvas.drawBitmap(b, null, rect, bmpPaint)
        }
    }

    // ---------------------------------------------------------------- Large Folder

    private fun slot(r: RectF, i: Int, out: RectF) {
        val pad = r.width() * 0.07f
        val cw = (r.width() - 2 * pad) / 3f
        val ch = (r.height() - 2 * pad) / 3f
        val s = minOf(cw, ch) * 0.82f
        val cx = r.left + pad + cw * (i % 3) + cw / 2f
        val cy = r.top + pad + ch * (i / 3) + ch / 2f
        out.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
    }

    private fun drawLargeContent(canvas: Canvas, r: RectF) {
        val n = folderIcons.size
        val clustered = folderKeys.size > 9
        for (i in 0 until minOf(9, n)) {
            slot(r, i, slotRect)
            if (clustered && i == 8) {
                val g = slotRect.width() * 0.1f
                val m = (slotRect.width() - g) / 2f
                for (k in 0 until 4) {
                    val b = folderIcons.getOrNull(8 + k) ?: break
                    val x = slotRect.left + (k % 2) * (m + g)
                    val y = slotRect.top + (k / 2) * (m + g)
                    rect.set(x, y, x + m, y + m)
                    canvas.drawBitmap(b, null, rect, bmpPaint)
                }
            } else {
                folderIcons[i]?.let { canvas.drawBitmap(it, null, slotRect, bmpPaint) }
            }
        }
    }

    private fun drawLarge(canvas: Canvas) {
        val r = largeRect ?: return
        if (hoverAmount > 0f) {
            fillPaint.color = 0x59FFFFFF
            fillPaint.alpha = (0x59 * hoverAmount).toInt()
            val g = 8f.dp * hoverAmount
            canvas.drawRoundRect(r.left - g, r.top - g, r.right + g, r.bottom + g, 26f.dp, 26f.dp, fillPaint)
        }
        val ps = 1f - 0.03f * pressAmount
        canvas.save()
        canvas.scale(ps, ps, r.centerX(), r.centerY())
        Glass.draw(canvas, this, r.left, r.top, r.right, r.bottom, 22f.dp, Glass.Kind.FOLDER_ICON)
        drawLargeContent(canvas, r)
        canvas.restore()
        if (badge > 0 && badgeStyle != "off" && !editing) drawBadge(canvas, r.right - r.height(), r.top, r.height())
        if (editing && allowRemove && host.editMode) drawRemove(canvas, r.left, r.top)
        if (showLabel && label.isNotEmpty()) {
            val avail = width - 4.dp
            if (ellipsized == null || ellipsizedWidth != avail) {
                ellipsized = TextUtils.ellipsize(label, labelPaint, avail.toFloat(), TextUtils.TruncateAt.END)
                ellipsizedWidth = avail
            }
            val text = ellipsized ?: label
            canvas.drawText(text, 0, text.length, r.centerX(), r.bottom + 5.dp - labelPaint.ascent(), labelPaint)
        }
    }

    fun largeKeyAt(x: Float, y: Float): String? {
        val r = largeRect ?: return null
        val clustered = folderKeys.size > 9
        for (i in 0 until 9) {
            slot(r, i, slotRect)
            slotRect.inset(-6f.dp, -6f.dp)
            if (slotRect.contains(x, y)) return if (clustered && i == 8) null else folderKeys.getOrNull(i)
        }
        return null
    }

    // ---------------------------------------------------------------- live icons

    private fun drawDynamic(c: Canvas, l: Float, t: Float, s: Float) {
        c.save()
        c.translate(l, t)
        val path = Shapes.path(shapeName, s)
        fillPaint.color = if (dynamicDark) 0xFF1C1C1E.toInt() else Color.WHITE
        c.drawPath(path, fillPaint)
        val ink = if (dynamicDark) Color.WHITE else Color.BLACK
        val now = java.util.Calendar.getInstance()
        if (dynamic == 1) {
            dynPaint.color = Palette.red
            dynPaint.typeface = Fonts.semibold
            dynPaint.textSize = s * 0.165f
            val day = android.text.format.DateFormat.format("EEE", now).toString().uppercase(java.util.Locale.getDefault())
            c.drawText(day, s / 2f, s * 0.3f, dynPaint)
            dynPaint.color = ink
            dynPaint.typeface = Fonts.light
            dynPaint.textSize = s * 0.52f
            c.drawText(now.get(java.util.Calendar.DAY_OF_MONTH).toString(), s / 2f, s * 0.8f, dynPaint)
        } else {
            val cx = s / 2f; val cy = s / 2f
            fillPaint.color = ink
            fillPaint.strokeCap = Paint.Cap.ROUND
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val r1 = s * (if (i % 3 == 0) 0.33f else 0.36f)
                val r2 = s * 0.4f
                fillPaint.strokeWidth = s * (if (i % 3 == 0) 0.03f else 0.018f)
                c.drawLine(cx + r1 * Math.sin(a).toFloat(), cy - r1 * Math.cos(a).toFloat(), cx + r2 * Math.sin(a).toFloat(), cy - r2 * Math.cos(a).toFloat(), fillPaint)
            }
            val hr = now.get(java.util.Calendar.HOUR) + now.get(java.util.Calendar.MINUTE) / 60f
            val mn = now.get(java.util.Calendar.MINUTE) + now.get(java.util.Calendar.SECOND) / 60f
            val sec = now.get(java.util.Calendar.SECOND) + now.get(java.util.Calendar.MILLISECOND) / 1000f
            fun hand(deg: Float, len: Float, w: Float, color: Int) {
                fillPaint.color = color; fillPaint.strokeWidth = w
                val a = Math.toRadians(deg.toDouble())
                c.drawLine(cx, cy, cx + len * Math.sin(a).toFloat(), cy - len * Math.cos(a).toFloat(), fillPaint)
            }
            hand(hr * 30f, s * 0.2f, s * 0.05f, ink)
            hand(mn * 6f, s * 0.3f, s * 0.035f, ink)
            hand(sec * 6f, s * 0.34f, s * 0.015f, Palette.orange)
            fillPaint.color = Palette.orange
            c.drawCircle(cx, cy, s * 0.03f, fillPaint)
            fillPaint.strokeWidth = 0f
            if (isShown) postInvalidateDelayed(1000L - System.currentTimeMillis() % 1000L)
        }
        c.restore()
    }

    private fun drawBadge(canvas: Canvas, l: Float, t: Float, s: Float) {
        val cx = l + s - s * 0.06f
        val cy = t + s * 0.06f
        badgePaint.color = Palette.red
        if (badgeStyle == "dot") {
            canvas.drawCircle(cx, cy, 6f.dp, badgePaint)
            return
        }
        val text = if (badge > 99) "99+" else badge.toString()
        val r = max(10.5f.dp, badgeText.textSize * 0.78f)
        val w = max(r * 2, badgeText.measureText(text) + 12f.dp)
        rect.set(cx - w / 2, cy - r, cx + w / 2, cy + r)
        canvas.drawRoundRect(rect, r, r, badgePaint)
        canvas.drawText(text, cx, cy - (badgeText.ascent() + badgeText.descent()) / 2, badgeText)
    }

    private fun removeCenterX(l: Float) = l + 5f.dp
    private fun removeCenterY(t: Float) = t + 5f.dp

    private fun drawRemove(canvas: Canvas, l: Float, t: Float) {
        val cx = removeCenterX(l)
        val cy = removeCenterY(t)
        val r = 11.5f.dp
        fillPaint.color = if (Palette.dark) 0xF0505052.toInt() else 0xF0E8E8ED.toInt()
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.color = if (Palette.dark) Color.WHITE else 0xFF1C1C1E.toInt()
        val hw = 5.5f.dp
        val hh = 1.2f.dp
        rect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        canvas.drawRoundRect(rect, hh, hh, fillPaint)
    }

    private fun hitRemove(x: Float, y: Float): Boolean {
        if (!(editing && allowRemove && host.editMode)) return false
        val r = iconRect()
        val cx = removeCenterX(r.left)
        val cy = removeCenterY(r.top)
        return hypot(x - cx, y - cy) < 20.dp
    }

    fun setPressedVisual(p: Boolean) {
        pressAnim?.cancel()
        val target = if (p) 1f else 0f
        if (pressAmount == target) return
        pressAnim = ValueAnimator.ofFloat(pressAmount, target).apply {
            duration = if (p) 70 else 160
            addUpdateListener { pressAmount = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun setFolderHover(on: Boolean) {
        val target = if (on) 1f else 0f
        if (hoverAmount == target && hoverAnim?.isRunning != true) return
        hoverAnim?.cancel()
        hoverAnim = ValueAnimator.ofFloat(hoverAmount, target).apply {
            duration = Anim.d(180)
            interpolator = Anim.ease
            addUpdateListener { hoverAmount = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** Bitmap of just the icon (no label), for the drag shadow and open animations. */
    fun iconBitmap(): Bitmap {
        val lr = largeRect
        if (large && kind == Kind.FOLDER && lr != null) {
            val b = Bitmap.createBitmap(lr.width().toInt().coerceAtLeast(1), lr.height().toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            fillPaint.color = if (Palette.dark) 0xB0505055.toInt() else 0xC0E8E8EE.toInt()
            c.drawRoundRect(0f, 0f, lr.width(), lr.height(), 22f.dp, 22f.dp, fillPaint)
            drawLargeContent(c, RectF(0f, 0f, lr.width(), lr.height()))
            return b
        }
        if (dynamic != 0) {
            val b = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888)
            drawDynamic(Canvas(b), 0f, 0f, iconSize.toFloat())
            return b
        }
        val s = iconSize
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (kind == Kind.FOLDER) {
            fillPaint.color = if (Palette.dark) 0xB0505055.toInt() else 0xC0E8E8EE.toInt()
            c.drawPath(Shapes.path("squircle", s.toFloat()), fillPaint)
            val pad = s * 0.13f; val gap = s * 0.055f; val mini = (s - 2 * pad - 2 * gap) / 3f
            for (i in 0 until minOf(9, folderIcons.size)) {
                val ib = folderIcons[i] ?: continue
                val x = pad + (i % 3) * (mini + gap); val y = pad + (i / 3) * (mini + gap)
                rect.set(x, y, x + mini, y + mini)
                c.drawBitmap(ib, null, rect, bmpPaint)
            }
        } else {
            icon?.let { rect.set(0f, 0f, s.toFloat(), s.toFloat()); bmpPaint.colorFilter = null; c.drawBitmap(it, null, rect, bmpPaint) }
        }
        return b
    }

    // ------------------------------------------------------------------ touch

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var longPressed = false
    private var dragging = false
    private var removeDown = false

    private val longPressRunnable = Runnable {
        if (tracking && !dragging) {
            longPressed = true
            setPressedVisual(false)
            parent?.requestDisallowInterceptTouchEvent(true)
            hapticFeedbackSafe()
            host.onIconLongPress(this)
        }
    }

    private fun hapticFeedbackSafe() { haptic(android.view.HapticFeedbackConstants.LONG_PRESS) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                tracking = true; longPressed = false; dragging = false
                removeDown = hitRemove(e.x, e.y)
                if (removeDown) { parent?.requestDisallowInterceptTouchEvent(true); return true }
                if (!host.editMode) setPressedVisual(true)
                if (host.editMode && host.canDrag(this)) parent?.requestDisallowInterceptTouchEvent(true)
                postDelayed(longPressRunnable, LONG_PRESS_MS)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking || dragging) return true
                val dist = hypot(e.x - downX, e.y - downY)
                if (removeDown) return true
                if (dist > slop) {
                    if (host.editMode && host.canDrag(this)) {
                        removeCallbacks(longPressRunnable)
                        startDrag(e)
                    } else if (longPressed) {
                        if (dist > slop * 1.6f && host.canDrag(this)) startDrag(e)
                    } else {
                        removeCallbacks(longPressRunnable)
                        setPressedVisual(false)
                        tracking = false
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                setPressedVisual(false)
                if (removeDown) {
                    if (hitRemove(e.x, e.y)) host.onRemoveClick(this)
                } else if (tracking && !longPressed && !dragging && !host.editMode) {
                    tappedKey = if (large && kind == Kind.FOLDER) largeKeyAt(e.x, e.y) else null
                    playSoundEffect(android.view.SoundEffectConstants.CLICK)
                    host.onIconClick(this)
                }
                reset()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                setPressedVisual(false)
                reset()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun startDrag(e: MotionEvent) {
        dragging = true
        setPressedVisual(false)
        host.onIconDragStart(this, e.rawX, e.rawY)
    }

    private fun reset() {
        tracking = false; longPressed = false; dragging = false; removeDown = false
    }

    companion object {
        const val LONG_PRESS_MS = 420L
    }
}
