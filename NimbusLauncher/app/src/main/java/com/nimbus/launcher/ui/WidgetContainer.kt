package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.WidgetItem
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.haptic
import kotlin.math.hypot

/**
 * Home-screen cell container for a widget (Tubelight or Android AppWidget). Owns long-press,
 * edit-mode drag and the remove badge so widgets behave exactly like icons.
 */
@SuppressLint("ViewConstructor")
class WidgetContainer(private val L: Launcher, var item: WidgetItem) : ViewGroup(L) {
    private var content: View
    private var label = ""
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Fonts.medium
        setShadowLayer(3f.dp, 0f, 0.6f.dp, 0x80000000.toInt())
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val insets = RectF()
    private var lastW = 0
    private var lastH = 0
    private val slop = ViewConfiguration.get(L).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private var owning = false
    private var removeDown = false
    private var dragStarted = false

    /** The Tubelight widget inside (null for Android widgets). */
    val widget get() = content as? com.nimbus.launcher.ui.widgets.WidgetView

    var editing = false
        set(v) { field = v; invalidate() }

    init {
        setWillNotDraw(false)
        clipChildren = false
        content = buildContent()
        addView(content)
        editing = L.editMode
    }

    private fun buildContent(): View {
        if (item.kind == Widgets.ANDROID) {
            val info = L.widgetInfo(item.appWidgetId)
            if (info != null) {
                label = info.loadLabel(L.packageManager)
                val hv: AppWidgetHostView = L.widgetHost.createView(L, item.appWidgetId, info)
                hv.setPadding(0, 0, 0, 0)
                hv.clipToOutline = true
                hv.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, 22f.dp)
                    }
                }
                return hv
            }
            label = "Widget"
            return TextView(L).apply {
                text = "Widget unavailable"
                setTextColor(Color.WHITE); gravity = android.view.Gravity.CENTER
                setBackgroundColor(0x33000000)
            }
        }
        // Pixel style (and see-through widgets) have no name under them, like Pixel Launcher
        label = if (item.kind.startsWith("minimal_") || Glass.materialWidgets || item.kind == Widgets.GLANCE || item.kind == Widgets.SPACER || item.kind == Widgets.SEARCH || item.kind == Widgets.AGENDA || item.kind == Widgets.VINYL) "" else Widgets.title(item.kind)
        return WidgetRegistry.create(L, item.kind) ?: View(L)
    }

    fun update(newItem: WidgetItem) {
        if (newItem !== item) {
            item = newItem
            removeView(content)
            content = buildContent()
            addView(content)
        }
        editing = L.editMode
        (content as? com.nimbus.launcher.ui.widgets.WidgetView)?.refresh()
        // Icon size can change while the cell stays the same size: line up with the icons again
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        L.profile.widgetInsets(item.spanX.coerceAtMost(L.profile.cols), item.spanY.coerceAtMost(L.profile.rows), insets)
        insets.right = insets.right.coerceAtMost(w.toFloat())
        insets.bottom = insets.bottom.coerceAtMost(h.toFloat())
        content.measure(
            MeasureSpec.makeMeasureSpec((insets.width()).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((insets.height()).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        content.layout(insets.left.toInt(), insets.top.toInt(), insets.left.toInt() + content.measuredWidth, insets.top.toInt() + content.measuredHeight)
        val c = content
        // Arranging squeezes the grid for a moment; the app behind the widget only hears about real sizes
        if (c is AppWidgetHostView && !L.editMode && (changed || c.measuredWidth != lastW || c.measuredHeight != lastH)) {
            lastW = c.measuredWidth; lastH = c.measuredHeight
            val d = resources.displayMetrics.density
            try { c.updateAppWidgetSize(android.os.Bundle(), listOf(SizeF(c.measuredWidth / d, c.measuredHeight / d))) } catch (_: Exception) {}
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        // A clock drawn straight on the wallpaper looks best without a name under it
        if (L.profile.showLabels && label.isNotEmpty() && widget?.plainBackground != true) {
            labelPaint.textSize = L.profile.labelTextSize
            labelPaint.typeface = Fonts.styled(Fonts.medium)
            val t = TextUtils.ellipsize(label, labelPaint, insets.width(), TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, insets.centerX(), insets.bottom + 5.dp - labelPaint.ascent(), labelPaint)
        }
        if (editing && L.editMode) {
            val cx = insets.left + 4f.dp
            val cy = insets.top + 4f.dp
            badgePaint.color = if (Palette.dark) 0xF0505052.toInt() else 0xF0E8E8ED.toInt()
            canvas.drawCircle(cx, cy, 11.5f.dp, badgePaint)
            badgePaint.color = if (Palette.dark) Color.WHITE else 0xFF1C1C1E.toInt()
            canvas.drawRoundRect(cx - 5.5f.dp, cy - 1.2f.dp, cx + 5.5f.dp, cy + 1.2f.dp, 1.2f.dp, 1.2f.dp, badgePaint)
        }
    }

    fun contentRect(): RectF = RectF(insets)

    fun contentRectInWindow(): RectF {
        val loc = IntArray(2)
        getLocationInWindow(loc)
        return RectF(loc[0] + insets.left, loc[1] + insets.top, loc[0] + insets.right, loc[1] + insets.bottom)
    }

    fun snapshot(): Bitmap {
        val w = content.width.coerceAtLeast(1)
        val h = content.height.coerceAtLeast(1)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(b)
            badgePaint.color = if (Palette.dark) 0x99303033.toInt() else 0x99FFFFFF.toInt()
            c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 22f.dp, 22f.dp, badgePaint)
            content.draw(c)
        } catch (_: Exception) {}
        return b
    }

    private val longPress = Runnable {
        longPressed = true
        owning = true
        haptic(android.view.HapticFeedbackConstants.LONG_PRESS)
        parent?.requestDisallowInterceptTouchEvent(true)
        cancelChildren()
        L.onWidgetLongPress(this)
    }

    private fun cancelChildren() {
        val now = android.os.SystemClock.uptimeMillis()
        val c = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(c)
        c.recycle()
    }

    private fun hitRemove(x: Float, y: Float) = editing && L.editMode && hypot(x - (insets.left + 4f.dp), y - (insets.top + 4f.dp)) < 22.dp

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y
                longPressed = false; dragStarted = false
                removeDown = hitRemove(ev.x, ev.y)
                owning = L.editMode
                if (owning) { parent?.requestDisallowInterceptTouchEvent(true); return true }
                postDelayed(longPress, 450)
            }
            MotionEvent.ACTION_MOVE -> {
                val d = hypot(ev.x - downX, ev.y - downY)
                if (!owning && !longPressed && d > slop) removeCallbacks(longPress)
                if (owning) {
                    if (!dragStarted && !removeDown && d > slop * (if (longPressed) 1.6f else 1f) && L.canDragWidget()) {
                        dragStarted = true
                        L.onWidgetDragStart(this, ev.rawX, ev.rawY)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                if (owning) {
                    if (ev.actionMasked == MotionEvent.ACTION_UP && removeDown && hitRemove(ev.x, ev.y)) L.confirmRemove(item)
                    owning = false
                    return true
                }
            }
        }
        if (owning) return true
        val handled = super.dispatchTouchEvent(ev)
        if (longPressed && !owning) return true
        return handled || ev.actionMasked == MotionEvent.ACTION_DOWN
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(longPress)
    }
}
