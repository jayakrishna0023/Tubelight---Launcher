package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.Item
import com.nimbus.launcher.model.PackResult
import com.nimbus.launcher.model.Packer
import com.nimbus.launcher.model.WidgetItem
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.dp
import kotlin.math.sin

/** One home screen page: a 4x6 (configurable) grid laid out with the iOS flow packer. */
@SuppressLint("ViewConstructor")
class CellLayout(private val L: Launcher) : ViewGroup(L) {
    var items: MutableList<Item> = mutableListOf()
        private set
    private val views = LinkedHashMap<Long, View>()
    var pack = PackResult(emptyMap(), emptyList())
        private set
    private var animateNext = false
    private val oldPos = HashMap<Long, PointF>()
    private val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    var showEmptyHint = false
        set(v) { field = v; invalidate() }

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
    }

    fun bind(list: MutableList<Item>, animate: Boolean = false) {
        if (animate) capturePositions()
        items = list
        val keep = HashSet<Long>()
        for (it in list) {
            keep += it.id
            val existing = views[it.id]
            if (existing == null) {
                val v = L.createItemView(it, IconView.Container.PAGE)
                views[it.id] = v
                addView(v)
            } else {
                L.updateItemView(existing, it)
            }
        }
        val iter = views.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key !in keep) { removeView(e.value); iter.remove() }
        }
        animateNext = animate
        requestLayout()
        invalidate()
    }

    fun viewFor(id: Long): View? = views[id]
    fun allViews(): Collection<View> = views.values

    private fun capturePositions() {
        oldPos.clear()
        for ((id, v) in views) oldPos[id] = PointF(v.left + v.translationX, v.top + v.translationY)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val p = L.profile
        pack = Packer.pack(items, p.cols, p.rows)
        for ((id, v) in views) {
            val pl = pack.placements[id]
            val sx = pl?.sx ?: 1
            val sy = pl?.sy ?: 1
            v.measure(
                MeasureSpec.makeMeasureSpec(sx * p.cellW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(sy * p.cellH, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val p = L.profile
        for ((id, v) in views) {
            val pl = pack.placements[id]
            if (pl == null) {
                v.layout(0, 0, v.measuredWidth, v.measuredHeight)
                v.visibility = View.INVISIBLE
                continue
            }
            val left = p.gridLeft + pl.c * p.cellW
            val top = p.gridTop + pl.r * p.cellH
            v.layout(left, top, left + v.measuredWidth, top + v.measuredHeight)
            v.visibility = if (id == L.ghostId) View.INVISIBLE else View.VISIBLE
            if (animateNext) {
                val old = oldPos[id]
                if (old != null && (old.x != left.toFloat() || old.y != top.toFloat())) {
                    v.animate().cancel()
                    v.translationX = old.x - left
                    v.translationY = old.y - top
                    v.animate().translationX(0f).translationY(0f).setDuration(Anim.d(280)).setInterpolator(Anim.ease).start()
                }
            }
        }
        animateNext = false
        oldPos.clear()
    }

    override fun onDraw(canvas: Canvas) {
        if (showEmptyHint && items.isEmpty()) {
            val p = L.profile
            dropPaint.color = 0x22FFFFFF
            rf.set(p.gridLeft + 8f.dp, p.gridTop + 8f.dp, p.gridLeft + p.gridWidth - 8f.dp, p.gridBottom - 8f.dp)
            canvas.drawRoundRect(rf, 28f.dp, 28f.dp, dropPaint)
        }
    }

    fun cellAt(x: Float, y: Float): Point {
        val p = L.profile
        val c = ((x - p.gridLeft) / p.cellW).toInt().coerceIn(0, p.cols - 1)
        val r = ((y - p.gridTop) / p.cellH).toInt().coerceIn(0, p.rows - 1)
        return Point(c, r)
    }

    fun itemAt(x: Float, y: Float): Item? {
        val pt = cellAt(x, y)
        return pack.itemAt(pt.x, pt.y)
    }

    /** Center of the icon of [item] in this layout's coordinates. */
    fun iconCenter(item: Item): PointF? {
        val pl = pack.placements[item.id] ?: return null
        val p = L.profile
        val cx = p.gridLeft + pl.c * p.cellW + p.cellW / 2f
        val cy = p.gridTop + pl.r * p.cellH + p.iconTopPad + p.iconSize / 2f
        return PointF(cx, cy)
    }

    fun isNearIconCenter(item: Item, x: Float, y: Float): Boolean {
        if (item is WidgetItem) return false
        if (item is com.nimbus.launcher.model.FolderItem && item.large) return true
        val c = iconCenter(item) ?: return false
        val r = L.profile.iconSize * 0.42f
        return (x - c.x) * (x - c.x) + (y - c.y) * (y - c.y) < r * r
    }

    fun setWiggle(time: Float, on: Boolean) {
        var i = 0
        for (v in views.values) {
            if (!on) { v.rotation = 0f; i++; continue }
            val amp = if (v is WidgetContainer) 0.7f else 1.7f
            v.rotation = (sin(time * 13.0 + i * 1.7).toFloat()) * amp
            i++
        }
    }
}
