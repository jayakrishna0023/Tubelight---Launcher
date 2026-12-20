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
import android.graphics.RadialGradient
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
    /** Background of every widget (one of [WidgetLook.ALL]). */
    var widgetLook = "glass"
        set(v) { field = v; solidWidgets = v == "solid" || v == "tonal"; lookKey = 0L }
    private var lookKey = 0L
    private var lookNow: WidgetLook? = null
    private val readable = HashMap<Int, Int>()

    /** Card and text colours of the chosen look; null when the wallpaper decides. */
    val look: WidgetLook? get() {
        val key = (Palette.accent.toLong() shl 2) or (if (Palette.dark) 3L else 1L)
        if (key != lookKey) {
            lookKey = key
            lookNow = WidgetLook.of(widgetLook, Palette.dark, Palette.accent)
            readable.clear()
        }
        return lookNow
    }
    /** True for the looks whose cards can be any colour: coloured text on them is checked and adjusted. */
    private val tinted get() = widgetLook == "tonal" || widgetLook == "frosted" || widgetLook == "accent" || widgetLook == "vivid" || widgetLook == "glow"

    /** A colour for text on the widget card: unchanged unless it would be hard to read there. */
    fun onCard(color: Int): Int {
        if (!tinted || (color ushr 24) < 0xFF || !Contrast.colourful(color)) return color
        val l = look ?: return color
        return readable.getOrPut(color) { Contrast.readable(color, l.cards) }
    }
    /** The accent where it has to stand out on a widget card (hands, progress, selected things). */
    val accentOnCard: Int get() = look?.takeIf { tinted }?.let { Contrast.readable(Palette.accent, it.cards, 3.0) } ?: Palette.accent

    /** Filled round button on a widget card, and the symbol on it. */
    val buttonFill: Int get() = if (look != null) accentOnCard else 0x33FFFFFF
    val buttonInk: Int get() = if (look != null) Contrast.symbol(buttonFill) else contentColor

    /** Text on the bare wallpaper gets a soft shadow (None look). */
    fun shade(p: Paint) {
        if (widgetLook == "none" && contentColor == Color.WHITE) p.setShadowLayer(4f.dp, 0f, 1f.dp, 0x73000000) else p.clearShadowLayer()
    }

    /** Pixel style has no dock shelf, just icons on the wallpaper. */
    var dockShelf = true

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
    val widgetText: Int get() = look?.ink ?: contentColor
    val widgetText2: Int get() = look?.ink2 ?: contentColor2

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
        if (kind == Kind.WIDGET) {
            if (widgetLook == "none") return
            look?.let { drawLook(c, v, it, l, t, r, b, radius, path); return }
        }
        rf.set(l, t, r, b)
        if (backdrop(v)) {
            if (path != null) c.drawPath(path, shaderPaint) else c.drawRoundRect(rf, radius, radius, shaderPaint)
            tintPaint.color = tintFor(kind)
        } else {
            tintPaint.color = fallbackFor(kind)
        }
        if (path != null) c.drawPath(path, tintPaint) else c.drawRoundRect(rf, radius, radius, tintPaint)
        drawRim(c, l, t, r, b, radius, path)
    }

    private val gradientMatrix = Matrix()
    private var vividShader: LinearGradient? = null
    private var glowShader: RadialGradient? = null
    private var shaderOf: WidgetLook? = null
    private val lookPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private fun drawLook(c: Canvas, v: View, k: WidgetLook, l: Float, t: Float, r: Float, b: Float, radius: Float, path: Path?) {
        fun shape(p: Paint) { rf.set(l, t, r, b); if (path != null) c.drawPath(path, p) else c.drawRoundRect(rf, radius, radius, p) }
        if (shaderOf !== k) {
            // Drawn in a 1x1 box and stretched, so nothing is allocated per frame
            shaderOf = k
            vividShader = if (k.fill2 != k.fill) LinearGradient(0f, 0f, 1f, 1f, k.fill, k.fill2, Shader.TileMode.CLAMP) else null
            glowShader = if (k.glow != 0) RadialGradient(0f, 0f, 1f, intArrayOf(k.glow, (k.glow and 0xFFFFFF) or ((k.glow ushr 26) shl 24), k.glow and 0xFFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) else null
        }
        if ((k.fill ushr 24) < 0xFF) {
            // Frosted: the blurred wallpaper under a milky layer, or a plain card when there is nothing to blur
            val backdrop = backdrop(v)
            if (backdrop) shape(shaderPaint)
            tintPaint.color = if (backdrop) k.fill else Contrast.over(k.fill, if (Palette.dark) Contrast.BLACK else Contrast.WHITE)
            shape(tintPaint)
            drawRim(c, l, t, r, b, radius, path)
            return
        }
        vividShader?.let { sh ->
            gradientMatrix.setScale(r - l, b - t); gradientMatrix.postTranslate(l, t)
            sh.setLocalMatrix(gradientMatrix)
            lookPaint.shader = sh
            shape(lookPaint)
            return
        }
        tintPaint.color = k.fill
        shape(tintPaint)
        glowShader?.let { sh ->
            gradientMatrix.setScale((r - l) * 0.8f, (b - t) * 1.3f); gradientMatrix.postTranslate(l + (r - l) * 0.14f, t)
            sh.setLocalMatrix(gradientMatrix)
            lookPaint.shader = sh
            shape(lookPaint)
            lookRim.color = (Palette.accent and 0xFFFFFF) or 0x8C000000.toInt()
            lookRim.strokeWidth = 1.2f.dp
            val d = lookRim.strokeWidth / 2
            if (path != null) c.drawPath(path, lookRim)
            else { rf.set(l + d, t + d, r - d, b - d); c.drawRoundRect(rf, radius - d, radius - d, lookRim) }
        }
    }
    private val lookRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Lines the blurred wallpaper up with [v] in [shaderPaint]; false when there is none to show. */
    private fun backdrop(v: View): Boolean {
        val sh = shader ?: return false
        val bmp = blurred ?: return false
        if (reduceTransparency || winW <= 0) return false
        v.getLocationInWindow(loc)
        m.setScale(winW.toFloat() / bmp.width, winH.toFloat() / bmp.height)
        m.postTranslate(-loc[0].toFloat(), -loc[1].toFloat())
        sh.setLocalMatrix(m)
        shaderPaint.shader = sh
        return true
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
