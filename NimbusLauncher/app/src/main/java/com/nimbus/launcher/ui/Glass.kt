package com.nimbus.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.View
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max

/**
 * "Liquid Glass" material. Panels sample a pre-blurred copy of the wallpaper aligned to their
 * on-screen position (cheap: one bitmap-shader draw, no per-frame blur), then add a tint and a
 * specular rim highlight.
 */
object Glass {
    enum class Kind { DOCK, FOLDER_ICON, WIDGET, TILE, PILL, PANEL, BUTTON }

    private var blurred: Bitmap? = null
    private var shader: BitmapShader? = null
    var winW = 0
    var winH = 0
    var reduceTransparency = false
    var systemWallpaper = false
    var solidWidgets = false
    /** Pixel / Material You widgets: solid tonal surfaces tinted with the accent (wallpaper) colour. */
    var materialWidgets = false
    /** Pixel style has no dock shelf, just icons on the wallpaper. */
    var dockShelf = true

    /** Material 3 "surface container" tinted 10% toward the accent. */
    val tonalSurface: Int get() {
        val base = if (Palette.dark) 0xFF211F26.toInt() else 0xFFF3EDF7.toInt()
        val a = Palette.accent
        fun mix(sh: Int) = (((base shr sh) and 0xFF) * 0.88f + ((a shr sh) and 0xFF) * 0.12f).toInt() shl sh
        return 0xFF000000.toInt() or mix(16) or mix(8) or mix(0)
    }
    /** True when the wallpaper is bright: glass content uses dark text. */
    var lightContent = false
        private set

    private val loc = IntArray(2)
    private val m = Matrix()
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rf = RectF()
    private val views: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

    fun setSource(b: Bitmap?, luminance: Float) {
        blurred = b
        shader = b?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        lightContent = luminance > 0.62f
        invalidateAll()
    }

    fun setLightContentHint(light: Boolean) { lightContent = light }

    fun register(v: View) { views.add(v) }
    fun unregister(v: View) { views.remove(v) }
    fun invalidateAll() { for (v in views.toList()) v.invalidate() }
    inline fun invalidateIf(pred: (View) -> Boolean) { for (v in snapshot()) if (pred(v)) v.invalidate() }
    fun snapshot(): List<View> = views.toList()

    /** The wallpaper moved behind the glass: widgets redraw their glass only, not their content. */
    inline fun invalidateBackdropIf(pred: (View) -> Boolean) {
        for (v in snapshot()) if (pred(v)) { if (v is com.nimbus.launcher.ui.widgets.WidgetView) v.invalidateBackdrop() else v.invalidate() }
    }
    fun invalidateBackdrop() = invalidateBackdropIf { true }

    // One unit-space rim gradient, scaled per panel via its local matrix (no per-draw allocation)
    private val rimShader = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(0x8CFFFFFF.toInt(), 0x14FFFFFF, 0x0AFFFFFF, 0x4DFFFFFF),
        floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP
    )
    private val rimMatrix = Matrix()

    val contentColor: Int get() = if (lightContent && !Palette.dark) 0xFF111111.toInt() else Color.WHITE
    val contentColor2: Int get() = if (lightContent && !Palette.dark) 0x99111111.toInt() else 0xB3FFFFFF.toInt()

    /** Text color for widget content (solid widgets follow the light/dark theme). */
    val widgetText: Int get() = if (solidWidgets || materialWidgets) Palette.text else contentColor
    val widgetText2: Int get() = if (solidWidgets || materialWidgets) Palette.text2 else contentColor2

    private fun tintFor(kind: Kind): Int {
        val light = lightContent && !Palette.dark
        return when (kind) {
            Kind.DOCK -> if (Palette.dark) 0x33000000 else if (light) 0x40FFFFFF else 0x2EFFFFFF
            Kind.FOLDER_ICON -> if (Palette.dark) 0x2EFFFFFF else 0x4DFFFFFF
            Kind.WIDGET -> if (Palette.dark) 0x47000000 else if (light) 0x59FFFFFF else 0x1F000000
            Kind.TILE -> if (Palette.dark) 0x38000000 else if (light) 0x4DFFFFFF else 0x1AFFFFFF
            Kind.PILL -> if (Palette.dark) 0x33FFFFFF else if (light) 0x40000000 else 0x33FFFFFF
            Kind.PANEL -> if (Palette.dark) 0x52000000 else 0x38FFFFFF
            Kind.BUTTON -> if (Palette.dark) 0x40FFFFFF else 0x4DFFFFFF
        }
    }

    private fun fallbackFor(kind: Kind): Int {
        if (systemWallpaper && !reduceTransparency) {
            return when (kind) {
                Kind.WIDGET, Kind.PANEL -> if (Palette.dark) 0x99000000.toInt() else 0x80FFFFFF.toInt()
                else -> if (Palette.dark) 0x66000000 else 0x59FFFFFF
            }
        }
        return if (Palette.dark) 0xF22C2C2E.toInt() else 0xF2E5E5EA.toInt()
    }

    fun draw(c: Canvas, v: View, l: Float, t: Float, r: Float, b: Float, radius: Float, kind: Kind, path: Path? = null) {
        if (kind == Kind.DOCK && !dockShelf) return
        if (kind == Kind.WIDGET && (solidWidgets || materialWidgets)) {
            tintPaint.color = if (materialWidgets) tonalSurface else Palette.cell
            rf.set(l, t, r, b)
            if (path != null) c.drawPath(path, tintPaint) else c.drawRoundRect(rf, radius, radius, tintPaint)
            return
        }
        val sh = shader
        val bmp = blurred
        rf.set(l, t, r, b)
        if (sh != null && bmp != null && !reduceTransparency && winW > 0) {
            v.getLocationInWindow(loc)
            m.setScale(winW.toFloat() / bmp.width, winH.toFloat() / bmp.height)
            m.postTranslate(-loc[0].toFloat(), -loc[1].toFloat())
            sh.setLocalMatrix(m)
            shaderPaint.shader = sh
            if (path != null) c.drawPath(path, shaderPaint) else c.drawRoundRect(rf, radius, radius, shaderPaint)
            tintPaint.color = tintFor(kind)
        } else {
            tintPaint.color = fallbackFor(kind)
        }
        if (path != null) c.drawPath(path, tintPaint) else c.drawRoundRect(rf, radius, radius, tintPaint)
        drawRim(c, l, t, r, b, radius, path)
    }

    fun drawRim(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, path: Path? = null) {
        if (reduceTransparency) return
        val sw = max(1f, 1.dp.toFloat())
        rimPaint.strokeWidth = sw
        rimMatrix.setScale(r - l, b - t)
        rimMatrix.postTranslate(l, t)
        rimShader.setLocalMatrix(rimMatrix)
        rimPaint.shader = rimShader
        if (path != null) c.drawPath(path, rimPaint) else {
            rf.set(l + sw / 2, t + sw / 2, r - sw / 2, b - sw / 2)
            c.drawRoundRect(rf, radius, radius, rimPaint)
        }
    }
}

/** Animated full-content blur behind overlays (GPU RenderEffect, Android 12+). */
class BlurController(private val target: View, private val wallBlur: View) {
    private var overlay = 0f
    private var page = 0f
    private var anim: ValueAnimator? = null
    var maxRadius = 34f.dp
    var reduce = false

    fun set(p: Float) {
        anim?.cancel()
        overlay = p
        apply()
    }

    fun animateTo(p: Float, duration: Long = 280) {
        anim?.cancel()
        if (overlay == p) return
        anim = ValueAnimator.ofFloat(overlay, p).apply {
            this.duration = Anim.d(duration)
            interpolator = Anim.ease
            addUpdateListener { overlay = it.animatedValue as Float; apply() }
            start()
        }
    }

    fun setPage(p: Float) {
        page = p
        wallBlur.alpha = max(page, overlay)
        wallBlur.visibility = if (wallBlur.alpha > 0.01f) View.VISIBLE else View.INVISIBLE
    }

    private fun apply() {
        val r = overlay * maxRadius
        if (reduce || r < 0.6f) target.setRenderEffect(null)
        else target.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
        // Subtle zoom-out of the home screen like iOS when overlays open
        val s = 1f - overlay * 0.035f
        target.scaleX = s
        target.scaleY = s
        wallBlur.alpha = max(page, overlay)
        wallBlur.visibility = if (wallBlur.alpha > 0.01f) View.VISIBLE else View.INVISIBLE
    }
}

/** Draws the Tubelight wallpaper (or nothing when the system wallpaper is used). */
class WallpaperView(context: Context) : View(context) {
    var bitmap: Bitmap? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val dst = Rect()
    private var px = 0f
    private var py = 0f

    /** iOS "Perspective Zoom": the wallpaper drifts slightly against the phone's tilt (-1..1 each axis). */
    fun setParallax(x: Float, y: Float) {
        if (kotlin.math.abs(x - px) < 0.004f && kotlin.math.abs(y - py) < 0.004f) return
        px = x; py = y
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        val zoom = if (px != 0f || py != 0f) 1.06f else 1f
        val scale = max(width.toFloat() / b.width, height.toFloat() / b.height) * zoom
        val w = (b.width * scale).toInt()
        val h = (b.height * scale).toInt()
        val l = (width - w) / 2 + (px * (w - width) / 2f).toInt()
        val t = (height - h) / 2 + (-py * (h - height) / 2f).toInt()
        dst.set(l, t, l + w, t + h)
        canvas.drawBitmap(b, null, dst, paint)
    }
}
