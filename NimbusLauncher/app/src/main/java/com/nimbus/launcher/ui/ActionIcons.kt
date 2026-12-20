package com.nimbus.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import com.nimbus.launcher.NimbusApp
import com.nimbus.launcher.model.HomeActions
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.blendColors

/** Icons for Tubelight actions: a line glyph on a coloured tile, in the same shape and style as app icons. */
object ActionIcons {
    private val cache = HashMap<String, Bitmap>()
    private var made = ""

    fun get(app: NimbusApp, id: String): Bitmap? {
        val def = HomeActions.get(id) ?: return null
        val cfg = app.icons.config
        val size = app.icons.size.coerceAtLeast(48)
        val look = "${cfg.signature}|$size"
        if (look != made) { cache.clear(); made = look }
        return cache.getOrPut(id) {
            // "System" means each app's own shape; ours is the default one
            app.icons.factory.render(Tile(def, cfg.style), size, if (cfg.shape == "system") cfg.copy(shape = "squircle") else cfg)
        }
    }

    private class Tile(val def: HomeActions.Def, val style: String) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private var filter: ColorFilter? = null

        override fun draw(c: Canvas) {
            val b = bounds
            val dark = style != "default"
            val top = if (dark) 0xFF2C2C2E.toInt() else blendColors(def.color, 0xFFFFFFFF.toInt(), 0.16f)
            val bottom = if (dark) 0xFF121214.toInt() else def.color
            p.colorFilter = filter
            p.style = Paint.Style.FILL
            p.color = 0xFF000000.toInt()
            p.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(), top, bottom, Shader.TileMode.CLAMP)
            c.drawRect(b, p)
            p.shader = null
            val s = b.width() * 0.5f
            c.save()
            c.translate(b.exactCenterX() - s / 2, b.exactCenterY() - s / 2); c.scale(s / 24f, s / 24f)
            p.color = if (style == "dark") blendColors(def.color, 0xFFFFFFFF.toInt(), 0.25f) else 0xFFFFFFFF.toInt()
            Glyphs.draw(c, def.glyph, p, 1.9f)
            c.restore()
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) { filter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
