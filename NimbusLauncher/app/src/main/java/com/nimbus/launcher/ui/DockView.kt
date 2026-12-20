package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.Item
import com.nimbus.launcher.util.Anim
import kotlin.math.sin

/** Frosted-glass dock. Its icons sit on the grid's own columns when the counts match, otherwise evenly centred. */
@SuppressLint("ViewConstructor")
class DockView(private val L: Launcher) : ViewGroup(L) {
    var items: MutableList<Item> = mutableListOf()
        private set
    private val views = LinkedHashMap<Long, View>()
    private var animateNext = false
    private val oldX = HashMap<Long, Float>()

    init {
        setWillNotDraw(false)
        clipChildren = false
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }

    fun bind(list: MutableList<Item>, animate: Boolean = false) {
        if (animate) { oldX.clear(); for ((id, v) in views) oldX[id] = v.left + v.translationX }
        items = list
        val keep = HashSet<Long>()
        for (it in list) {
            keep += it.id
            val v = views[it.id]
            if (v == null) {
                val nv = L.createItemView(it, IconView.Container.DOCK)
                views[it.id] = nv
                addView(nv)
            } else L.updateItemView(v, it)
        }
        val iter = views.entries.iterator()
        while (iter.hasNext()) { val e = iter.next(); if (e.key !in keep) { removeView(e.value); iter.remove() } }
        animateNext = animate
        requestLayout()
    }

    fun viewFor(id: Long): View? = views[id]
    fun allViews(): Collection<View> = views.values

    private fun slotWidth(count: Int = items.size): Int = L.profile.math.dockSlot(count)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val slot = slotWidth()
        for (v in views.values) v.measure(MeasureSpec.makeMeasureSpec(slot, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val slot = slotWidth()
        val start = L.profile.math.dockStart(items.size)
        var i = 0
        for (it in items) {
            val v = views[it.id] ?: continue
            val x = start + i * slot
            v.layout(x, 0, x + slot, height)
            v.visibility = if (it.id == L.ghostId) View.INVISIBLE else View.VISIBLE
            if (animateNext) {
                val ox = oldX[it.id]
                if (ox != null && ox != x.toFloat()) {
                    v.animate().cancel()
                    v.translationX = ox - x
                    v.animate().translationX(0f).setDuration(Anim.d(260)).setInterpolator(Anim.ease).start()
                }
            }
            i++
        }
        animateNext = false
    }

    override fun onDraw(canvas: Canvas) {
        val p = L.profile
        Glass.draw(canvas, this, p.dockLeft.toFloat(), 0f, p.dockRight.toFloat(), height.toFloat(), p.dockRadius, Glass.Kind.DOCK)
    }

    /** Insertion index for an x position (dock-local) when the dock would hold [count] items. */
    fun indexForX(x: Float, count: Int): Int {
        val slot = slotWidth(count)
        val start = L.profile.math.dockStart(count)
        return ((x - start) / slot).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    fun itemAt(x: Float): Item? {
        val slot = slotWidth()
        val start = L.profile.math.dockStart(items.size)
        val idx = ((x - start) / slot).toInt()
        return items.getOrNull(if (x < start) -1 else idx)
    }

    fun iconCenter(item: Item): PointF? {
        val v = views[item.id] ?: return null
        return PointF(v.left + v.width / 2f, height / 2f)
    }

    fun setWiggle(time: Float, on: Boolean) {
        var i = 0
        for (v in views.values) {
            v.rotation = if (on) sin(time * 13.0 + i * 2.3).toFloat() * 1.7f else 0f
            i++
        }
    }
}
