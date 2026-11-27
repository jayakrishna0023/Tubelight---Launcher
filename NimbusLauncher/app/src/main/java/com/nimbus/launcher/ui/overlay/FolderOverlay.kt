package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ScrollView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.FolderItem
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.ui.IconGrid
import com.nimbus.launcher.ui.IconView
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import kotlin.math.ceil
import kotlin.math.min

/** Expanded folder (or App Library category) on a blurred background. */
@SuppressLint("ViewConstructor")
class FolderOverlay(
    L: Launcher,
    val folder: FolderItem?,
    title: String,
    keys: List<String>,
    private val from: RectF?
) : Overlay(L) {
    private val panel: GlassFrame
    private val titleView: EditText
    private val panelW: Int
    private val panelH: Int
    private val cols = 3

    init {
        setBackgroundColor(0x1F000000)
        setOnClickListener { dismiss() }
        val w = L.profile.width
        panelW = min(w - 2 * 34.dp, 340.dp)
        val pad = 18.dp
        val cellW = (panelW - 2 * pad) / cols
        val icon = (cellW * 0.66f).toInt().coerceAtMost(L.profile.iconSize)
        val cellH = icon + 40.dp
        val rows = ceil(keys.size / cols.toFloat()).toInt().coerceAtLeast(1)
        val visibleRows = min(rows, if (keys.size > 9) 4 else 3).coerceAtLeast(if (keys.size > 3) 2 else 1)
        panelH = visibleRows * cellH + 2 * pad

        panel = GlassFrame(L, Glass.Kind.PANEL, 38f.dp)
        panel.isClickable = true
        val grid = IconGrid(L, cols, cellW, cellH)
        for (k in keys) {
            val a = L.model.app(k) ?: continue
            val v = IconView(L, L)
            v.container = if (folder != null) IconView.Container.FOLDER else IconView.Container.LIBRARY
            v.folderRef = folder
            v.appKey = k
            v.iconSize = icon
            v.label = a.label
            v.icon = L.model.icon(k)
            v.labelSize = L.profile.labelTextSize
            v.badgeStyle = L.prefs.badgeStyle
            v.badge = com.nimbus.launcher.model.BadgeStore.count(a.pkg)
            v.labelColor = Glass.contentColor
            v.labelShadow = !Glass.lightContent
            L.applyDynamic(v, k)
            grid.addView(v)
        }
        val scroll = ScrollView(L).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(grid, FrameLayout.LayoutParams(WRAP, WRAP))
            setPadding(pad, pad, pad, pad)
            clipToPadding = false
        }
        panel.addView(scroll, FrameLayout.LayoutParams(panelW, panelH))
        addView(panel, LayoutParams(panelW, panelH, Gravity.CENTER))

        titleView = EditText(L).apply {
            setText(title)
            setTextColor(Color.WHITE)
            textSize = 30f
            typeface = Fonts.bold
            gravity = Gravity.CENTER
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setShadowLayer(8f.dp, 0f, 1f.dp, 0x66000000)
            isEnabled = folder != null
            isFocusable = folder != null
            isFocusableInTouchMode = folder != null
            setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_DONE || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    hideIme(); v.clearFocus(); commitName(); true
                } else false
            }
        }
        addView(titleView, LayoutParams(panelW, WRAP, Gravity.CENTER_HORIZONTAL))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val th = titleView.measuredHeight
        val pt = panel.top
        titleView.layout(titleView.left, pt - th - 16.dp, titleView.right, pt - 16.dp)
    }

    private fun hideIme() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
    }

    private fun commitName() {
        val f = folder ?: return
        val n = titleView.text.toString().trim()
        if (n.isNotEmpty() && n != f.name) {
            f.name = n
            L.model.saveLayout()
            L.onLayoutEdited()
        }
    }

    override fun animateIn() {
        val f = from
        titleView.alpha = 0f
        titleView.animate().alpha(1f).setDuration(Anim.d(260)).setStartDelay(Anim.d(60)).start()
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(160)).start()
        if (f != null) {
            panel.post {
                val sx = f.width() / panel.width
                val sy = f.height() / panel.height
                panel.pivotX = panel.width / 2f
                panel.pivotY = panel.height / 2f
                panel.scaleX = sx; panel.scaleY = sy
                panel.translationX = f.centerX() - (panel.left + panel.width / 2f)
                panel.translationY = f.centerY() - (panel.top + panel.height / 2f)
                panel.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                    .setDuration(Anim.d(380)).setInterpolator(Anim.spring).start()
            }
        } else {
            panel.scaleX = 0.85f; panel.scaleY = 0.85f
            panel.animate().scaleX(1f).scaleY(1f).setDuration(Anim.d(300)).setInterpolator(Anim.spring).start()
        }
    }

    override fun animateOut(end: () -> Unit) {
        hideIme()
        commitName()
        val f = from
        titleView.animate().alpha(0f).setDuration(Anim.d(120)).start()
        if (f != null && panel.width > 0) {
            panel.animate().scaleX(f.width() / panel.width).scaleY(f.height() / panel.height)
                .translationX(f.centerX() - (panel.left + panel.width / 2f))
                .translationY(f.centerY() - (panel.top + panel.height / 2f))
                .alpha(0.2f).setDuration(Anim.d(260)).setInterpolator(Anim.ease).start()
        } else {
            panel.animate().scaleX(0.85f).scaleY(0.85f).alpha(0f).setDuration(Anim.d(200)).start()
        }
        animate().alpha(0f).setDuration(Anim.d(270)).withEndAction(end).start()
    }

    override fun onBack(): Boolean {
        if (titleView.hasFocus()) { hideIme(); titleView.clearFocus(); commitName(); return true }
        return false
    }

    override fun onClosed() {
        L.onLayoutEdited()
    }
}
