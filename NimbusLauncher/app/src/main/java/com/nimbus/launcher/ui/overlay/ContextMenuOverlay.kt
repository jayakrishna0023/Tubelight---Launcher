package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp

class MenuEntry(
    val title: String,
    val glyph: Glyph? = null,
    val destructive: Boolean = false,
    val icon: Drawable? = null,
    var groupEnd: Boolean = false,
    val action: () -> Unit
)

/** iOS haptic-touch menu: lifted preview + blurred background + rounded action list. */
@SuppressLint("ViewConstructor")
class ContextMenuOverlay(
    L: Launcher,
    private val anchor: RectF,
    private val preview: Bitmap?,
    entries: List<MenuEntry>
) : Overlay(L) {
    private val previewView = PreviewView(L, preview)
    private val menu = ScrollView(L)
    private val rows = LinearLayout(L)
    private var below = true

    init {
        setBackgroundColor(0x14000000)
        setOnClickListener { dismiss() }
        addView(previewView, LayoutParams(anchor.width().toInt(), anchor.height().toInt()))
        rows.orientation = LinearLayout.VERTICAL
        menu.addView(rows, LayoutParams(MATCH, WRAP))
        menu.background = GradientDrawable().apply { cornerRadius = 14f.dp; setColor(Palette.menuBg) }
        menu.clipToOutline = true
        menu.elevation = 18f.dp
        entries.forEachIndexed { i, e ->
            rows.addView(row(L, e), LinearLayout.LayoutParams(MATCH, 48.dp))
            if (i < entries.size - 1) {
                val thick = e.groupEnd
                rows.addView(View(L).apply { setBackgroundColor(if (thick) (if (Palette.dark) 0x66000000 else 0x14000000) else Palette.menuSeparator) },
                    LinearLayout.LayoutParams(MATCH, if (thick) 7.dp else 1))
            }
        }
        addView(menu, LayoutParams(WRAP, WRAP))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val available = measuredHeight - L.insetBottom - L.insetTop - 16.dp
        val above = anchor.top.toInt() - L.insetTop - 20.dp
        val under = measuredHeight - L.insetBottom - anchor.bottom.toInt() - 20.dp
        val maxHeight = maxOf(above, under, minOf(available, 144.dp)).coerceIn(1, available.coerceAtLeast(1))
        val maxWidth = minOf(272.dp, measuredWidth - 28.dp).coerceAtLeast(1)
        menu.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
    }

    private fun row(ctx: Context, e: MenuEntry): View {
        val f = FrameLayout(ctx)
        f.background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(if (Palette.dark) 0x26FFFFFF else 0x14000000))
        }
        val color = if (e.destructive) Palette.red else Palette.text
        f.addView(TextView(ctx).apply {
            text = e.title
            textSize = 16.5f
            setTextColor(color)
            typeface = Fonts.regular
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }, FrameLayout.LayoutParams(MATCH, MATCH).apply { leftMargin = 16.dp; rightMargin = 48.dp })
        val d = e.icon ?: e.glyph?.let { GlyphDrawable(it, color, 2f) }
        if (d != null) f.addView(ImageView(ctx).apply { setImageDrawable(d) }, FrameLayout.LayoutParams(21.dp, 21.dp, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = 15.dp })
        f.setOnClickListener {
            dismiss()
            post { e.action() }
        }
        return f
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        previewView.layout(anchor.left.toInt(), anchor.top.toInt(), anchor.right.toInt(), anchor.bottom.toInt())
        val mw = menu.measuredWidth
        val mh = menu.measuredHeight
        val gap = 12.dp
        val topInset = L.insetTop + 8.dp
        val bottomLimit = height - L.insetBottom - 8.dp
        below = anchor.bottom.toInt() + gap + mh <= bottomLimit
        val y = if (below) anchor.bottom.toInt() + gap else (anchor.top.toInt() - gap - mh).coerceAtLeast(topInset)
        val margin = minOf(14.dp, ((width - mw) / 2).coerceAtLeast(0))
        val x = if (anchor.centerX() < width / 2f) anchor.left.toInt().coerceIn(margin, width - mw - margin)
        else (anchor.right.toInt() - mw).coerceIn(margin, width - mw - margin)
        menu.layout(x, y, x + mw, y + mh)
        menu.pivotX = (anchor.centerX() - x).coerceIn(0f, mw.toFloat())
        menu.pivotY = if (below) 0f else mh.toFloat()
    }

    override fun animateIn() {
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(160)).start()
        menu.scaleX = 0.35f; menu.scaleY = 0.35f; menu.alpha = 0f
        menu.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Anim.d(300)).setInterpolator(Anim.spring).start()
        previewView.animate().scaleX(1.07f).scaleY(1.07f).setDuration(Anim.d(260)).setInterpolator(Anim.spring).start()
    }

    override fun animateOut(end: () -> Unit) {
        menu.animate().scaleX(0.6f).scaleY(0.6f).alpha(0f).setDuration(Anim.d(160)).start()
        previewView.animate().scaleX(1f).scaleY(1f).setDuration(Anim.d(160)).start()
        animate().alpha(0f).setDuration(Anim.d(190)).withEndAction(end).start()
    }

    private class PreviewView(ctx: Context, private val bmp: Bitmap?) : View(ctx) {
        private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()
        init { elevation = 10f.dp }
        override fun onDraw(canvas: Canvas) {
            val b = bmp ?: return
            rf.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(b, null, rf, p)
        }
    }
}
