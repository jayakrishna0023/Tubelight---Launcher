package com.nimbus.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppItem
import com.nimbus.launcher.model.Categorizer
import com.nimbus.launcher.model.FolderItem
import com.nimbus.launcher.model.Ids
import com.nimbus.launcher.model.Item
import com.nimbus.launcher.model.WidgetItem
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.hapticTick
import kotlin.math.abs

/** Root view: routes the whole touch stream to the drag controller while a drag is active. */
@SuppressLint("ViewConstructor")
class DragLayer(private val L: Launcher) : FrameLayout(L) {
    private var handedOff = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (L.drag.dragging) {
            if (!handedOff) {
                handedOff = true
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
            L.drag.onTouch(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) handedOff = false
            return true
        }
        handedOff = false
        return super.dispatchTouchEvent(ev)
    }
}

/** Floating copy of the dragged icon. */
class DragView(context: Context, private val bmp: Bitmap) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    init { elevation = 14f.dp; outlineProvider = null }
    override fun onDraw(canvas: Canvas) {
        rf.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(bmp, null, rf, paint)
    }
}

class DragController(private val L: Launcher) {
    var dragging = false
        private set
    private var item: Item? = null
    private var dv: DragView? = null
    private var offX = 0f
    private var offY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var pendingKey: String? = null
    private var pending: Runnable? = null
    private var folderPending: Item? = null
    private var folderTarget: Item? = null
    private var folderView: IconView? = null
    private var folderRunnable: Runnable? = null
    private var edgeDir = 0
    private val h = Exec.main
    private val loc = IntArray(2)

    fun start(it: Item, source: View, rawX: Float, rawY: Float) {
        if (dragging) return
        L.root.getLocationOnScreen(loc)
        val x = rawX - loc[0]
        val y = rawY - loc[1]
        val rect = RectF()
        val bmp: Bitmap = when (source) {
            is IconView -> {
                source.getLocationInWindow(loc)
                val r = source.iconRect()
                rect.set(loc[0] + r.left, loc[1] + r.top, loc[0] + r.right, loc[1] + r.bottom)
                source.iconBitmap()
            }
            is WidgetContainer -> {
                val r = source.contentRectInWindow()
                rect.set(r)
                source.snapshot()
            }
            else -> return
        }
        item = it
        dragging = true
        L.ghostId = it.id
        source.visibility = View.INVISIBLE
        val v = DragView(L, bmp)
        L.root.addView(v, FrameLayout.LayoutParams(rect.width().toInt(), rect.height().toInt()))
        v.translationX = rect.left
        v.translationY = rect.top
        v.animate().scaleX(1.1f).scaleY(1.1f).alpha(0.94f).setDuration(Anim.d(150)).start()
        dv = v
        offX = x - rect.left
        offY = y - rect.top
        lastX = x; lastY = y
        edgeDir = 0
    }

    fun onTouch(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(ev.x, ev.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> drop()
        }
    }

    private fun move(x: Float, y: Float) {
        lastX = x; lastY = y
        dv?.translationX = x - offX
        dv?.translationY = y - offY
        val it = item ?: return
        val p = L.profile
        if (p.dockEnabled && y >= p.dockTop - 6.dp && it !is WidgetItem) {
            setEdge(0)
            handleDock(x)
            return
        }
        handleEdge(x)
        val page = L.currentHomeIndex()
        val cl = L.pageViews.getOrNull(page) ?: return
        val off = cl.left - L.workspace.scrollX
        val lx = x - off
        val target = cl.itemAt(lx, y)
        if (target != null && target !== it && canMerge(it, target) && cl.isNearIconCenter(target, lx, y)) {
            scheduleFolder(target, cl.viewFor(target.id) as? IconView)
            return
        }
        cancelFolder()
        if (target === it) { cancelPending(); return }
        val key = "p$page:" + (target?.id ?: "end")
        schedule(key, 190) { reorderOnPage(page, target) }
    }

    private fun canMerge(drag: Item, target: Item) = drag is AppItem && (target is AppItem || target is FolderItem)

    private fun handleDock(x: Float) {
        val it = item ?: return
        val lay = L.model.layout
        val dock = lay.dock
        val inDock = dock.any { d -> d === it }
        val dx = x - L.dock.left
        val target = L.dock.itemAt(dx)
        if (target != null && target !== it && canMerge(it, target)) {
            val c = L.dock.iconCenter(target)
            if (c != null && abs(dx - c.x) < L.profile.dockIconSize * 0.36f) {
                scheduleFolder(target, L.dock.viewFor(target.id) as? IconView)
                return
            }
        }
        cancelFolder()
        if (!inDock && dock.size >= L.profile.dockMax) { cancelPending(); return }
        val count = if (inDock) dock.size else dock.size + 1
        val idx = L.dock.indexForX(dx, count)
        if (inDock && dock.indexOfFirst { d -> d === it } == idx) { cancelPending(); return }
        schedule("d$idx", 150) { moveToDock(idx) }
    }

    private fun schedule(key: String, delay: Long, action: () -> Unit) {
        if (key == pendingKey) return
        cancelPending()
        pendingKey = key
        val r = Runnable { pending = null; pendingKey = null; action() }
        pending = r
        h.postDelayed(r, delay)
    }

    private fun cancelPending() {
        pending?.let { h.removeCallbacks(it) }
        pending = null
        pendingKey = null
    }

    private fun scheduleFolder(target: Item, v: IconView?) {
        if (folderPending === target) return
        cancelFolder()
        cancelPending()
        folderPending = target
        val r = Runnable {
            folderTarget = target
            folderView = v
            v?.setFolderHover(true)
            v?.hapticTick()
        }
        folderRunnable = r
        h.postDelayed(r, 360)
    }

    private fun cancelFolder() {
        folderRunnable?.let { h.removeCallbacks(it) }
        folderRunnable = null
        folderPending = null
        folderView?.setFolderHover(false)
        folderView = null
        folderTarget = null
    }

    private fun reorderOnPage(page: Int, target: Item?) {
        val it = item ?: return
        val lay = L.model.layout
        val dest = lay.pages.getOrNull(page) ?: return
        val src = lay.containerOf(it) ?: return
        val same = src === dest
        val oldIdx = dest.indexOfFirst { x -> x === it }
        val tIdx0 = if (target == null) -1 else dest.indexOfFirst { x -> x === target }
        src.removeAll { x -> x === it }
        var idx = if (target == null) dest.size else dest.indexOfFirst { x -> x === target }
        if (idx < 0) idx = dest.size
        if (same && target != null && oldIdx in 0 until tIdx0) idx += 1
        dest.add(idx.coerceIn(0, dest.size), it)
        L.onLayoutEdited()
    }

    private fun moveToDock(idx: Int) {
        val it = item ?: return
        val lay = L.model.layout
        val src = lay.containerOf(it) ?: return
        src.removeAll { x -> x === it }
        if (it is FolderItem) it.large = false
        lay.dock.add(idx.coerceIn(0, lay.dock.size), it)
        L.onLayoutEdited()
    }

    private fun setEdge(dir: Int) {
        if (dir == edgeDir) return
        edgeDir = dir
        h.removeCallbacks(edgeRunnable)
        if (dir != 0) h.postDelayed(edgeRunnable, 520)
    }

    private fun handleEdge(x: Float) {
        val edge = 24.dp
        setEdge(when { x < edge -> -1; x > L.root.width - edge -> 1; else -> 0 })
    }

    private val edgeRunnable = object : Runnable {
        override fun run() {
            if (!dragging || edgeDir == 0) return
            val it = item ?: return
            val pages = L.model.layout.pages
            val cur = L.currentHomeIndex()
            val next = cur + edgeDir
            if (next < 0) return
            if (next >= pages.size) {
                val curList = pages.getOrNull(cur) ?: return
                if (curList.all { x -> x === it }) return
                pages.add(mutableListOf())
                L.rebindPages(false)
            }
            cancelPending()
            cancelFolder()
            L.workspace.snapToPage(L.workspace.homeStart + next)
            h.postDelayed({ if (dragging) move(lastX, lastY) }, Anim.d(430))
            h.postDelayed(this, 1000)
        }
    }

    private fun drop() {
        if (!dragging) return
        h.removeCallbacks(edgeRunnable)
        edgeDir = 0
        val it = item ?: return
        val view = dv
        val ft = folderTarget
        folderRunnable?.let { h.removeCallbacks(it) }
        dragging = false

        if (ft != null && it is AppItem) {
            val targetView = folderView
            cancelPending()
            mergeIntoFolder(it, ft)
            folderView = null; folderTarget = null; folderPending = null
            targetView?.setFolderHover(false)
            val dest = RectF()
            if (targetView != null) {
                targetView.getLocationInWindow(loc)
                val r = targetView.iconRect()
                dest.set(loc[0] + r.left, loc[1] + r.top, loc[0] + r.right, loc[1] + r.bottom)
            }
            L.ghostId = -1
            L.model.normalize()
            L.onLayoutEdited()
            L.model.saveLayout()
            if (view != null) {
                view.animate().translationX(dest.centerX() - view.width / 2f).translationY(dest.centerY() - view.height / 2f)
                    .scaleX(0.3f).scaleY(0.3f).alpha(0f).setDuration(Anim.d(220)).setInterpolator(Anim.ease)
                    .withEndAction { L.root.removeView(view) }.start()
            }
        } else {
            pending?.run()
            cancelPending()
            cancelFolder()
            L.model.normalize()
            L.onLayoutEdited()
            L.model.saveLayout()
            L.root.post {
                val target = L.viewForItem(it)
                val finish = {
                    L.ghostId = -1
                    target?.visibility = View.VISIBLE
                    view?.let { v -> L.root.removeView(v) }
                }
                if (view == null) { finish(); return@post }
                if (target != null && target.isShown) {
                    target.getLocationInWindow(loc)
                    val r = if (target is IconView) target.iconRect() else if (target is WidgetContainer) target.contentRect() else RectF(0f, 0f, target.width.toFloat(), target.height.toFloat())
                    view.animate().translationX(loc[0] + r.left).translationY(loc[1] + r.top).scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(Anim.d(230)).setInterpolator(Anim.ease).withEndAction { finish() }.start()
                } else {
                    view.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(Anim.d(180)).withEndAction { finish() }.start()
                }
            }
        }
        item = null
        dv = null
    }

    private fun mergeIntoFolder(app: AppItem, target: Item) {
        val lay = L.model.layout
        val tList = lay.containerOf(target) ?: return
        lay.containerOf(app)?.removeAll { x -> x === app }
        when (target) {
            is FolderItem -> if (app.key !in target.apps) target.apps.add(app.key)
            is AppItem -> {
                val idx = tList.indexOfFirst { x -> x === target }
                if (idx < 0) return
                val name = Categorizer.folderNameFor(L.model.app(target.key), L.model.app(app.key))
                tList[idx] = FolderItem(Ids.next(), name, mutableListOf(target.key, app.key))
            }
            else -> {}
        }
    }

    /** Starts dragging an app that was inside a folder: it becomes a home screen item. */
    fun startFromFolder(folder: FolderItem, key: String, source: IconView, rawX: Float, rawY: Float) {
        val lay = L.model.layout
        folder.apps.remove(key)
        val page = lay.pageIndexOf(folder).let { if (it < 0) L.currentHomeIndex().coerceAtLeast(0) else it }
        val newItem = AppItem(Ids.next(), key)
        lay.pages[page].add(newItem)
        start(newItem, source, rawX, rawY)
        L.onLayoutEdited()
    }
}
