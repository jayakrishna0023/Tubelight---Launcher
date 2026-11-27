package com.nimbus.launcher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.nimbus.launcher.util.blendColors

data class IconConfig(val shape: String, val style: String, val tint: Int, val pack: String) {
    val signature get() = "$shape|$style|$tint|$pack|v4"
}

/** Renders any app icon into a shaped bitmap at the exact on-screen size (no runtime scaling). */
class IconFactory {
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun render(src: Drawable?, size: Int, cfg: IconConfig, fromPack: Boolean = false): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        synchronized(this) {
            if (src == null) {
                drawPlaceholder(c, s, cfg)
                return bmp
            }
            if (fromPack) {
                src.setBounds(0, 0, size, size)
                if (cfg.style == "tinted") src.colorFilter = tintFilter(cfg.tint)
                src.draw(c)
                src.colorFilter = null
                return bmp
            }
            if (cfg.shape == "system" && cfg.style == "default") {
                src.setBounds(0, 0, size, size)
                src.draw(c)
                return bmp
            }
            val shape = if (cfg.shape == "system") "squircle" else cfg.shape
            val path = Shapes.path(shape, s)
            // Anti-aliased mask: draw the shape, then composite the icon layer with SRC_IN on top of it
            fillPaint.shader = null
            fillPaint.color = Color.BLACK
            c.drawPath(path, fillPaint)
            c.saveLayer(0f, 0f, s, s, maskPaint)
            if (src is AdaptiveIconDrawable) drawAdaptive(c, src, size, cfg) else drawLegacy(c, src, size, cfg)
            c.restore()
            // Subtle specular rim (Liquid Glass style highlight along the top edge)
            rimPaint.strokeWidth = s * 0.018f
            rimPaint.shader = LinearGradient(0f, 0f, 0f, s * 0.6f, 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawPath(path, rimPaint)
        }
        return bmp
    }

    private fun drawAdaptive(c: Canvas, d: AdaptiveIconDrawable, size: Int, cfg: IconConfig) {
        val ext = size / 4
        val l = -ext; val t = -ext; val r = size + ext; val b = size + ext
        val bg = d.background
        val fg = d.foreground
        val mono = if (Build.VERSION.SDK_INT >= 33) d.monochrome else null
        when (cfg.style) {
            "dark" -> {
                drawDarkBase(c, size, 0)
                if (mono != null) {
                    val col = brighten(averageColor(bg))
                    mono.setBounds(l, t, r, b)
                    mono.colorFilter = PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN)
                    mono.draw(c)
                    mono.colorFilter = null
                } else {
                    fg?.setBounds(l, t, r, b)
                    fg?.draw(c)
                }
            }
            "tinted" -> {
                drawDarkBase(c, size, cfg.tint)
                val glyph = mono ?: fg
                glyph?.setBounds(l, t, r, b)
                glyph?.colorFilter = if (mono != null) PorterDuffColorFilter(cfg.tint, PorterDuff.Mode.SRC_IN) else tintFilter(cfg.tint)
                glyph?.draw(c)
                glyph?.colorFilter = null
            }
            else -> {
                if (bg != null) {
                    bg.setBounds(l, t, r, b); bg.draw(c)
                } else c.drawColor(Color.WHITE)
                fg?.setBounds(l, t, r, b)
                fg?.draw(c)
            }
        }
    }

    private fun drawLegacy(c: Canvas, d: Drawable, size: Int, cfg: IconConfig) {
        val fullBleed = isFullBleed(d, size)
        when (cfg.style) {
            "dark" -> drawDarkBase(c, size, 0)
            "tinted" -> drawDarkBase(c, size, cfg.tint)
            else -> if (!fullBleed) c.drawColor(Color.WHITE)
        }
        val inset = if (fullBleed) -(size * 0.02f).toInt() else (size * 0.14f).toInt()
        d.setBounds(inset, inset, size - inset, size - inset)
        if (cfg.style == "tinted") d.colorFilter = tintFilter(cfg.tint)
        d.draw(c)
        d.colorFilter = null
    }

    private fun drawDarkBase(c: Canvas, size: Int, tint: Int) {
        val top = if (tint != 0) blendColors(0xFF2C2C30.toInt(), tint or 0xFF000000.toInt(), 0.18f) else 0xFF2C2C2E.toInt()
        val bottom = if (tint != 0) blendColors(0xFF111113.toInt(), tint or 0xFF000000.toInt(), 0.08f) else 0xFF121214.toInt()
        fillPaint.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), fillPaint)
        fillPaint.shader = null
    }

    private fun drawPlaceholder(c: Canvas, s: Float, cfg: IconConfig) {
        fillPaint.color = if (cfg.style == "default") 0xFFD1D1D6.toInt() else 0xFF3A3A3C.toInt()
        c.drawPath(Shapes.path(if (cfg.shape == "system") "squircle" else cfg.shape, s), fillPaint)
    }

    private fun isFullBleed(d: Drawable, size: Int): Boolean {
        val n = 48
        val probe = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val pc = Canvas(probe)
        d.setBounds(0, 0, n, n)
        d.draw(pc)
        val k = (n * 0.1f).toInt()
        val opaque = listOf(
            probe.getPixel(k, k), probe.getPixel(n - 1 - k, k),
            probe.getPixel(k, n - 1 - k), probe.getPixel(n - 1 - k, n - 1 - k),
            probe.getPixel(n / 2, 1), probe.getPixel(1, n / 2)
        ).count { Color.alpha(it) > 220 }
        probe.recycle()
        d.setBounds(0, 0, size, size)
        return opaque >= 6
    }

    private fun averageColor(d: Drawable?): Int {
        if (d == null) return 0xFF0A84FF.toInt()
        val b = Bitmap.createBitmap(6, 6, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        d.setBounds(0, 0, 6, 6)
        d.draw(c)
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (x in 0 until 6) for (y in 0 until 6) {
            val p = b.getPixel(x, y)
            if (Color.alpha(p) < 40) continue
            r += Color.red(p); g += Color.green(p); bl += Color.blue(p); n++
        }
        b.recycle()
        if (n == 0) return 0xFF0A84FF.toInt()
        return Color.rgb(r / n, g / n, bl / n)
    }

    private fun brighten(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[1] < 0.12f) return 0xFFF2F2F7.toInt()
        hsv[2] = maxOf(hsv[2], 0.92f)
        hsv[1] = minOf(1f, hsv[1] * 1.1f)
        return Color.HSVToColor(hsv)
    }

    companion object {
        fun tintFilter(tint: Int): ColorMatrixColorFilter {
            val k = 1.45f
            val r = Color.red(tint) / 255f * k
            val g = Color.green(tint) / 255f * k
            val b = Color.blue(tint) / 255f * k
            return ColorMatrixColorFilter(
                floatArrayOf(
                    0.299f * r, 0.587f * r, 0.114f * r, 0f, 0f,
                    0.299f * g, 0.587f * g, 0.114f * g, 0f, 0f,
                    0.299f * b, 0.587f * b, 0.114f * b, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }
    }
}
