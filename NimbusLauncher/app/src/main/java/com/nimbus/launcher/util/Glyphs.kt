package com.nimbus.launcher.util

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class Glyph {
    SEARCH, GRID, DOCK, WALLPAPER, PALETTE, GESTURE, EYE, EYE_OFF, BOLT, INFO, GEAR, BELL, BATTERY,
    CHIP, STORAGE, SHAPE, TEXT, LOCK, WIFI, BLUETOOTH, PLANE, CELL, FLASHLIGHT, MOON, ROTATE, SUN,
    SPEAKER, CAMERA, CALC, TIMER, PLAY, PAUSE, NEXT, PREV, PLUS, MINUS, CHECK, CHEVRON_R, CHEVRON_L,
    CLOSE, HOME, DOWNLOAD, UPLOAD, SPARKLE, STAR, APPS, NOTE, CLOCK, CALENDAR, REFRESH, TRASH, PHONE,
    SHIELD, LIST, MIRROR, LOCATION, SCREENSHOT, PERSON, SHARE, EDIT, WIDGET, FOLDER, SPEED, GLOBE,
    LEAF, PACKAGE, THERMO, HEART, CLOUD, CLOUD_SUN, RAIN, SNOW, STORM, FOG, FINGERPRINT, MUSIC, HOTSPOT, RECORD, CONTRAST, HOURGLASS,
    BRIEFCASE, CAR, VIBRATE, QR, MIC, FORK
}

/** Resolution-independent glyph drawn in a 24x24 design space. */
class GlyphDrawable(val glyph: Glyph, var color: Int, private val stroke: Float = 2f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = min(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        paint.color = color
        Glyphs.draw(canvas, glyph, paint, stroke)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

object Glyphs {
    private val path = Path()
    private val path2 = Path()
    private val rf = RectF()

    /** Draws [g] in 24x24 space at the canvas origin. */
    fun draw(c: Canvas, g: Glyph, p: Paint, sw: Float = 2f) {
        fun stroke(w: Float = sw) { p.style = Paint.Style.STROKE; p.strokeWidth = w }
        fun fill() { p.style = Paint.Style.FILL }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x1, y1, x2, y2, p)
        fun rr(l: Float, t: Float, r: Float, b: Float, rad: Float) { rf.set(l, t, r, b); c.drawRoundRect(rf, rad, rad, p) }
        fun poly(vararg pts: Float, close: Boolean = true) {
            path.reset(); path.moveTo(pts[0], pts[1])
            var i = 2
            while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
            if (close) path.close()
            c.drawPath(path, p)
        }
        fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) {
            rf.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(rf, start, sweep, false, p)
        }

        when (g) {
            Glyph.SEARCH -> { stroke(2.4f); c.drawCircle(10.5f, 10.5f, 6.5f, p); line(15.5f, 15.5f, 20.5f, 20.5f) }
            Glyph.GRID -> { fill(); rr(3f, 3f, 10.5f, 10.5f, 2.2f); rr(13.5f, 3f, 21f, 10.5f, 2.2f); rr(3f, 13.5f, 10.5f, 21f, 2.2f); rr(13.5f, 13.5f, 21f, 21f, 2.2f) }
            Glyph.APPS -> { fill(); for (r in 0..2) for (col in 0..2) c.drawCircle(5f + col * 7f, 5f + r * 7f, 2.3f, p) }
            Glyph.DOCK -> { stroke(); rr(2.5f, 13f, 21.5f, 20.5f, 3f); fill(); rr(5f, 15.5f, 8f, 18f, 1f); rr(10.5f, 15.5f, 13.5f, 18f, 1f); rr(16f, 15.5f, 19f, 18f, 1f); rr(5f, 4f, 9f, 8f, 1.4f); rr(10f, 4f, 14f, 8f, 1.4f); rr(15f, 4f, 19f, 8f, 1.4f) }
            Glyph.WALLPAPER -> { stroke(); rr(3f, 4f, 21f, 20f, 3f); fill(); c.drawCircle(15.5f, 9f, 2f, p); poly(4f, 19f, 10f, 11f, 14f, 16f, 16f, 14f, 20f, 19f) }
            Glyph.PALETTE -> { stroke(); c.drawCircle(12f, 12f, 9f, p); fill(); c.drawCircle(8f, 9.5f, 1.6f, p); c.drawCircle(12f, 7f, 1.6f, p); c.drawCircle(16f, 9.5f, 1.6f, p); c.drawCircle(15.5f, 15f, 2.2f, p) }
            Glyph.GESTURE -> { stroke(); c.drawCircle(12f, 6f, 3f, p); line(12f, 10.5f, 12f, 20.5f); line(8.5f, 17f, 12f, 20.5f); line(15.5f, 17f, 12f, 20.5f) }
            Glyph.EYE -> { stroke(); path.reset(); path.moveTo(2f, 12f); path.quadTo(12f, 2f, 22f, 12f); path.quadTo(12f, 22f, 2f, 12f); c.drawPath(path, p); c.drawCircle(12f, 12f, 3.2f, p) }
            Glyph.EYE_OFF -> { stroke(); path.reset(); path.moveTo(2f, 12f); path.quadTo(12f, 2f, 22f, 12f); path.quadTo(12f, 22f, 2f, 12f); c.drawPath(path, p); c.drawCircle(12f, 12f, 3.2f, p); line(4f, 4f, 20f, 20f) }
            Glyph.BOLT -> { fill(); poly(13.5f, 2f, 4.5f, 13.5f, 11f, 13.5f, 10f, 22f, 19.5f, 9.5f, 13f, 9.5f) }
            Glyph.INFO -> { stroke(); c.drawCircle(12f, 12f, 9.5f, p); line(12f, 11f, 12f, 17f); fill(); c.drawCircle(12f, 7.5f, 1.4f, p) }
            Glyph.GEAR -> {
                stroke(2.2f); c.drawCircle(12f, 12f, 6f, p); c.drawCircle(12f, 12f, 2.2f, p)
                stroke(3f)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    line(12f + 7.2f * cos(a).toFloat(), 12f + 7.2f * sin(a).toFloat(), 12f + 9.6f * cos(a).toFloat(), 12f + 9.6f * sin(a).toFloat())
                }
            }
            Glyph.BELL -> {
                fill(); path.reset(); path.moveTo(5f, 17f); path.lineTo(5.8f, 15.5f); path.lineTo(6f, 10.5f)
                path.cubicTo(6f, 6.5f, 8.7f, 4f, 12f, 4f); path.cubicTo(15.3f, 4f, 18f, 6.5f, 18f, 10.5f)
                path.lineTo(18.2f, 15.5f); path.lineTo(19f, 17f); path.close(); c.drawPath(path, p)
                c.drawCircle(12f, 19.5f, 2f, p); c.drawCircle(12f, 3.5f, 1.2f, p)
            }
            Glyph.BATTERY -> { stroke(1.8f); rr(2f, 7f, 19.5f, 17f, 3f); fill(); rr(20.5f, 10f, 22.5f, 14f, 1f); rr(4f, 9f, 14f, 15f, 1.5f) }
            Glyph.CHIP -> { stroke(); rr(6f, 6f, 18f, 18f, 2.5f); fill(); rr(9.5f, 9.5f, 14.5f, 14.5f, 1f); stroke(1.6f); for (i in 0..2) { val v = 9f + i * 3f; line(v, 2.5f, v, 5f); line(v, 19f, v, 21.5f); line(2.5f, v, 5f, v); line(19f, v, 21.5f, v) } }
            Glyph.STORAGE -> { stroke(); rr(3f, 4f, 21f, 10.5f, 2.5f); rr(3f, 13.5f, 21f, 20f, 2.5f); fill(); c.drawCircle(17.5f, 7.25f, 1.2f, p); c.drawCircle(17.5f, 16.75f, 1.2f, p) }
            Glyph.SHAPE -> { stroke(); rr(4f, 4f, 20f, 20f, 6f) }
            Glyph.TEXT -> { fill(); p.textSize = 14f; p.typeface = Fonts.bold; p.textAlign = Paint.Align.CENTER; c.drawText("Aa", 12f, 17f, p) }
            Glyph.LOCK -> { stroke(); arc(12f, 9.5f, 4.5f, 180f, 180f); line(7.5f, 9.5f, 7.5f, 11f); line(16.5f, 9.5f, 16.5f, 11f); fill(); rr(5f, 11f, 19f, 21f, 2.5f) }
            Glyph.WIFI -> { stroke(2.3f); arc(12f, 19f, 15f, 225f, 90f); arc(12f, 19f, 10f, 225f, 90f); arc(12f, 19f, 5f, 225f, 90f); fill(); c.drawCircle(12f, 19f, 1.6f, p) }
            Glyph.BLUETOOTH -> { stroke(2f); poly(7f, 7.5f, 16.5f, 16f, 12f, 20.5f, 12f, 3.5f, 16.5f, 8f, 7f, 16.5f, close = false) }
            Glyph.PLANE -> { fill(); poly(21f, 16f, 21f, 14f, 13.5f, 9f, 13.5f, 3.8f, 12f, 2f, 10.5f, 3.8f, 10.5f, 9f, 3f, 14f, 3f, 16f, 10.5f, 13.5f, 10.5f, 19f, 8.5f, 20.5f, 8.5f, 22f, 12f, 21f, 15.5f, 22f, 15.5f, 20.5f, 13.5f, 19f, 13.5f, 13.5f) }
            Glyph.CELL -> { fill(); rr(3f, 15f, 6.5f, 20f, 1f); rr(8f, 11.5f, 11.5f, 20f, 1f); rr(13f, 8f, 16.5f, 20f, 1f); rr(18f, 4f, 21.5f, 20f, 1f) }
            Glyph.FLASHLIGHT -> { fill(); poly(7f, 2.5f, 17f, 2.5f, 17f, 6f, 14.5f, 10f, 14.5f, 21.5f, 9.5f, 21.5f, 9.5f, 10f, 7f, 6f); }
            Glyph.MOON -> {
                fill(); path.reset(); path.addCircle(12f, 12f, 8.5f, Path.Direction.CW)
                path2.reset(); path2.addCircle(16.5f, 8f, 7f, Path.Direction.CW)
                path.op(path2, Path.Op.DIFFERENCE); c.drawPath(path, p)
            }
            Glyph.ROTATE -> { stroke(); arc(12f, 12f, 8.5f, -60f, 300f); fill(); poly(16.5f, 2f, 18.5f, 6.8f, 13.3f, 6.5f); rr(9f, 11f, 15f, 16f, 1.2f); stroke(1.6f); arc(12f, 10.8f, 2f, 180f, 180f) }
            Glyph.SUN -> { fill(); c.drawCircle(12f, 12f, 4.5f, p); stroke(2.2f); for (i in 0 until 8) { val a = Math.toRadians(i * 45.0); line(12f + 7.5f * cos(a).toFloat(), 12f + 7.5f * sin(a).toFloat(), 12f + 9.8f * cos(a).toFloat(), 12f + 9.8f * sin(a).toFloat()) } }
            Glyph.SPEAKER -> { fill(); poly(3f, 9f, 7.5f, 9f, 12.5f, 4.5f, 12.5f, 19.5f, 7.5f, 15f, 3f, 15f); stroke(2f); arc(13f, 12f, 4f, -50f, 100f); arc(13f, 12f, 7.5f, -50f, 100f) }
            Glyph.CAMERA -> { fill(); path.reset(); rf.set(2f, 7f, 22f, 20f); path.addRoundRect(rf, 3f, 3f, Path.Direction.CW); path2.reset(); path2.addCircle(12f, 13.5f, 4.2f, Path.Direction.CW); path.op(path2, Path.Op.DIFFERENCE); c.drawPath(path, p); poly(8f, 7.5f, 9.5f, 4.5f, 14.5f, 4.5f, 16f, 7.5f); c.drawCircle(12f, 13.5f, 2.4f, p) }
            Glyph.CALC -> { stroke(1.8f); rr(4.5f, 2.5f, 19.5f, 21.5f, 3f); fill(); rr(7f, 5f, 17f, 9f, 1f); for (r in 0..2) for (col in 0..2) c.drawCircle(8.5f + col * 3.5f, 12.5f + r * 3.2f, 1.1f, p) }
            Glyph.TIMER -> { stroke(); c.drawCircle(12f, 13.5f, 8f, p); line(12f, 13.5f, 12f, 9f); line(9.5f, 2.5f, 14.5f, 2.5f); line(18.5f, 6f, 20f, 4.5f) }
            Glyph.CLOCK -> { stroke(); c.drawCircle(12f, 12f, 9f, p); line(12f, 12f, 12f, 7f); line(12f, 12f, 15.5f, 14f) }
            Glyph.PLAY -> { fill(); poly(7f, 4f, 20f, 12f, 7f, 20f) }
            Glyph.PAUSE -> { fill(); rr(6f, 4f, 10f, 20f, 1.2f); rr(14f, 4f, 18f, 20f, 1.2f) }
            Glyph.NEXT -> { fill(); poly(3f, 6f, 11f, 12f, 3f, 18f); poly(11f, 6f, 19f, 12f, 11f, 18f); rr(19f, 6f, 21.5f, 18f, 1f) }
            Glyph.PREV -> { fill(); poly(21f, 6f, 13f, 12f, 21f, 18f); poly(13f, 6f, 5f, 12f, 13f, 18f); rr(2.5f, 6f, 5f, 18f, 1f) }
            Glyph.PLUS -> { stroke(2.6f); line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            Glyph.MINUS -> { stroke(2.6f); line(5f, 12f, 19f, 12f) }
            Glyph.CHECK -> { stroke(2.6f); poly(5f, 12.5f, 10f, 17.5f, 19f, 7f, close = false) }
            Glyph.CHEVRON_R -> { stroke(2.4f); poly(9f, 5f, 16f, 12f, 9f, 19f, close = false) }
            Glyph.CHEVRON_L -> { stroke(2.6f); poly(15f, 4.5f, 7.5f, 12f, 15f, 19.5f, close = false) }
            Glyph.CLOSE -> { stroke(2.4f); line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            Glyph.HOME -> { fill(); poly(12f, 3f, 21.5f, 11.5f, 19f, 11.5f, 19f, 20.5f, 14.5f, 20.5f, 14.5f, 15f, 9.5f, 15f, 9.5f, 20.5f, 5f, 20.5f, 5f, 11.5f, 2.5f, 11.5f) }
            Glyph.DOWNLOAD -> { stroke(); line(12f, 3f, 12f, 15f); poly(7f, 10.5f, 12f, 15.5f, 17f, 10.5f, close = false); poly(4f, 15f, 4f, 20.5f, 20f, 20.5f, 20f, 15f, close = false) }
            Glyph.UPLOAD -> { stroke(); line(12f, 15f, 12f, 3.5f); poly(7f, 8f, 12f, 3f, 17f, 8f, close = false); poly(4f, 15f, 4f, 20.5f, 20f, 20.5f, 20f, 15f, close = false) }
            Glyph.SPARKLE -> { fill(); poly(10f, 3f, 12f, 9.5f, 18f, 11.5f, 12f, 13.5f, 10f, 20f, 8f, 13.5f, 2f, 11.5f, 8f, 9.5f); poly(18f, 2f, 19f, 5f, 22f, 6f, 19f, 7f, 18f, 10f, 17f, 7f, 14f, 6f, 17f, 5f) }
            Glyph.STAR -> { fill(); poly(12f, 2.5f, 14.8f, 8.6f, 21.5f, 9.3f, 16.5f, 13.8f, 17.9f, 20.5f, 12f, 17.1f, 6.1f, 20.5f, 7.5f, 13.8f, 2.5f, 9.3f, 9.2f, 8.6f) }
            Glyph.NOTE -> { stroke(); rr(4f, 3f, 20f, 21f, 3f); line(8f, 8f, 16f, 8f); line(8f, 12f, 16f, 12f); line(8f, 16f, 13f, 16f) }
            Glyph.CALENDAR -> { stroke(); rr(3f, 5f, 21f, 21f, 3f); line(3f, 10f, 21f, 10f); line(8f, 2.5f, 8f, 6.5f); line(16f, 2.5f, 16f, 6.5f); fill(); rr(7f, 13f, 10f, 16f, 0.8f) }
            Glyph.REFRESH -> { stroke(); arc(12f, 12f, 8f, -30f, 300f); fill(); poly(20.5f, 3.5f, 21f, 9.5f, 15.2f, 8.2f) }
            Glyph.TRASH -> { stroke(); line(3.5f, 6f, 20.5f, 6f); poly(9f, 6f, 9.5f, 3f, 14.5f, 3f, 15f, 6f, close = false); poly(5.5f, 6f, 6.8f, 21f, 17.2f, 21f, 18.5f, 6f, close = false); line(10f, 10f, 10f, 17f); line(14f, 10f, 14f, 17f) }
            Glyph.PHONE -> { stroke(); rr(6f, 2f, 18f, 22f, 3f); fill(); rr(10f, 3.8f, 14f, 5.2f, 0.7f) }
            Glyph.SHIELD -> { fill(); path.reset(); path.moveTo(12f, 2f); path.lineTo(20f, 5f); path.lineTo(20f, 11f); path.cubicTo(20f, 16f, 16.5f, 20f, 12f, 22f); path.cubicTo(7.5f, 20f, 4f, 16f, 4f, 11f); path.lineTo(4f, 5f); path.close(); c.drawPath(path, p) }
            Glyph.LIST -> { fill(); for (i in 0..2) { c.drawCircle(4.5f, 6f + i * 6f, 1.6f, p); rr(8f, 5f + i * 6f, 21f, 7f + i * 6f, 1f) } }
            Glyph.MIRROR -> { stroke(); rr(2.5f, 4f, 16.5f, 14f, 2f); rr(7.5f, 9.5f, 21.5f, 19.5f, 2f) }
            Glyph.LOCATION -> { fill(); poly(21f, 3f, 3f, 10.5f, 11f, 13f, 13.5f, 21f) }
            Glyph.SCREENSHOT -> { stroke(); poly(3f, 8f, 3f, 3f, 8f, 3f, close = false); poly(16f, 3f, 21f, 3f, 21f, 8f, close = false); poly(21f, 16f, 21f, 21f, 16f, 21f, close = false); poly(8f, 21f, 3f, 21f, 3f, 16f, close = false); fill(); c.drawCircle(12f, 12f, 3.5f, p) }
            Glyph.PERSON -> { fill(); c.drawCircle(12f, 8f, 4.2f, p); path.reset(); path.moveTo(3.5f, 21f); path.cubicTo(4f, 15.5f, 8f, 13.5f, 12f, 13.5f); path.cubicTo(16f, 13.5f, 20f, 15.5f, 20.5f, 21f); path.close(); c.drawPath(path, p) }
            Glyph.SHARE -> { stroke(); line(12f, 3f, 12f, 14.5f); poly(8f, 7f, 12f, 3f, 16f, 7f, close = false); poly(8.5f, 10f, 5f, 10f, 5f, 21f, 19f, 21f, 19f, 10f, 15.5f, 10f, close = false) }
            Glyph.EDIT -> { fill(); poly(4f, 20f, 5f, 15.5f, 15.5f, 5f, 19f, 8.5f, 8.5f, 19f); rr(16.6f, 2.6f, 21.4f, 7.4f, 1.2f) }
            Glyph.WIDGET -> { fill(); rr(3f, 3f, 11f, 11f, 2.5f); rr(13f, 3f, 21f, 11f, 2.5f); rr(3f, 13f, 21f, 21f, 2.5f) }
            Glyph.FOLDER -> { fill(); poly(2.5f, 6f, 2.5f, 4.5f, 9.5f, 4.5f, 11.5f, 7f, 21.5f, 7f, 21.5f, 19.5f, 2.5f, 19.5f) }
            Glyph.SPEED -> { stroke(2.2f); arc(12f, 15f, 9f, 180f, 180f); line(12f, 15f, 16.5f, 9f); fill(); c.drawCircle(12f, 15f, 1.8f, p) }
            Glyph.GLOBE -> { stroke(1.8f); c.drawCircle(12f, 12f, 9.5f, p); rf.set(7.5f, 2.5f, 16.5f, 21.5f); c.drawOval(rf, p); line(2.5f, 12f, 21.5f, 12f); line(4f, 7f, 20f, 7f); line(4f, 17f, 20f, 17f) }
            Glyph.LEAF -> { fill(); path.reset(); path.moveTo(4f, 20f); path.cubicTo(4f, 9f, 10f, 4f, 21f, 3f); path.cubicTo(20f, 14f, 15f, 20f, 4f, 20f); path.close(); c.drawPath(path, p) }
            Glyph.PACKAGE -> { stroke(1.8f); poly(12f, 2.5f, 21f, 7f, 21f, 17f, 12f, 21.5f, 3f, 17f, 3f, 7f); poly(3f, 7f, 12f, 11.5f, 21f, 7f, close = false); line(12f, 11.5f, 12f, 21.5f) }
            Glyph.THERMO -> { stroke(2f); rr(9.5f, 2.5f, 14.5f, 15f, 2.5f); fill(); c.drawCircle(12f, 17.5f, 4f, p); rr(11f, 8f, 13f, 16f, 1f) }
            Glyph.CLOUD -> { fill(); cloud(c, p, 0f, 0f) }
            Glyph.CLOUD_SUN -> { fill(); c.drawCircle(8.5f, 8f, 4f, p); stroke(1.8f); for (i in 0 until 6) { val a = Math.toRadians(150.0 + i * 36.0); line(8.5f + 5.6f * cos(a).toFloat(), 8f + 5.6f * sin(a).toFloat(), 8.5f + 7.2f * cos(a).toFloat(), 8f + 7.2f * sin(a).toFloat()) }; fill(); cloud(c, p, 1.5f, 2.5f) }
            Glyph.RAIN -> { fill(); cloud(c, p, 0f, -3f); stroke(2f); line(8f, 17.5f, 7f, 21f); line(12.5f, 17.5f, 11.5f, 21f); line(17f, 17.5f, 16f, 21f) }
            Glyph.SNOW -> { fill(); cloud(c, p, 0f, -3f); c.drawCircle(8f, 19f, 1.3f, p); c.drawCircle(12.5f, 21f, 1.3f, p); c.drawCircle(17f, 19f, 1.3f, p) }
            Glyph.STORM -> { fill(); cloud(c, p, 0f, -3.5f); poly(13f, 15f, 9.5f, 19.5f, 12f, 19.5f, 11f, 23f, 15.5f, 17.5f, 13f, 17.5f) }
            Glyph.FOG -> { stroke(2f); line(4f, 9f, 20f, 9f); line(3f, 13f, 18f, 13f); line(6f, 17f, 21f, 17f) }
            Glyph.FINGERPRINT -> { stroke(1.6f); arc(12f, 13f, 9f, 200f, 140f); arc(12f, 13f, 6.5f, 190f, 160f); arc(12f, 13f, 4f, 180f, 220f); line(12f, 13f, 12f, 21f); arc(12f, 13f, 6.5f, 20f, 70f) }
            Glyph.HOTSPOT -> { fill(); c.drawCircle(12f, 13f, 2.2f, p); stroke(2f); arc(12f, 13f, 5.5f, 215f, 110f); arc(12f, 13f, 9f, 215f, 110f); line(12f, 15f, 12f, 21f) }
            Glyph.RECORD -> { stroke(2f); c.drawCircle(12f, 12f, 9f, p); fill(); c.drawCircle(12f, 12f, 5f, p) }
            Glyph.CONTRAST -> { stroke(2f); c.drawCircle(12f, 12f, 9f, p); fill(); rf.set(3f, 3f, 21f, 21f); c.drawArc(rf, 90f, 180f, true, p) }
            Glyph.HOURGLASS -> { stroke(2f); line(6f, 3f, 18f, 3f); line(6f, 21f, 18f, 21f); poly(7f, 3f, 17f, 3f, 12f, 12f, close = true); poly(7f, 21f, 17f, 21f, 12f, 12f, close = true) }
            // Beamed eighth notes
            Glyph.MUSIC -> {
                fill()
                c.save(); c.rotate(-20f, 7f, 18f); c.drawOval(3.2f, 15.6f, 10.4f, 20.6f, p); c.restore()
                c.save(); c.rotate(-20f, 17f, 16f); c.drawOval(13.2f, 13.6f, 20.4f, 18.6f, p); c.restore()
                rr(8.6f, 4.5f, 10.6f, 18.5f, 0.6f)
                rr(18.6f, 2.5f, 20.6f, 16.5f, 0.6f)
                poly(8.6f, 4.5f, 20.6f, 2.5f, 20.6f, 6.3f, 8.6f, 8.3f)
            }
            Glyph.QR -> {
                stroke(1.8f); rr(3f, 3f, 10f, 10f, 1.6f); rr(14f, 3f, 21f, 10f, 1.6f); rr(3f, 14f, 10f, 21f, 1.6f)
                fill(); rr(5.4f, 5.4f, 7.6f, 7.6f, 0.4f); rr(16.4f, 5.4f, 18.6f, 7.6f, 0.4f); rr(5.4f, 16.4f, 7.6f, 18.6f, 0.4f)
                rr(14f, 14f, 16.6f, 16.6f, 0.4f); rr(18.4f, 14f, 21f, 16.6f, 0.4f); rr(14f, 18.4f, 16.6f, 21f, 0.4f); rr(18.4f, 18.4f, 21f, 21f, 0.4f)
            }
            Glyph.FORK -> {
                stroke(2f); line(7f, 3f, 7f, 21f); line(4.5f, 3f, 4.5f, 8f); line(9.5f, 3f, 9.5f, 8f); arc(7f, 8f, 2.5f, 0f, 180f)
                fill(); path.reset(); path.moveTo(16f, 21f); path.lineTo(16f, 3f); path.cubicTo(19.5f, 5f, 20.5f, 9.5f, 19.8f, 13.5f); path.lineTo(17.6f, 13.5f); path.lineTo(17.6f, 21f); path.close(); c.drawPath(path, p)
            }
            Glyph.MIC -> { stroke(); rr(9f, 3f, 15f, 14f, 3f); arc(12f, 11f, 6f, 0f, 180f); line(12f, 17f, 12f, 21f); line(9f, 21f, 15f, 21f) }
            Glyph.BRIEFCASE -> { stroke(); rr(3f, 7.5f, 21f, 19.5f, 2.5f); rr(9f, 4f, 15f, 7.5f, 1.4f); line(3f, 12.5f, 21f, 12.5f) }
            Glyph.CAR -> {
                stroke(); poly(3f, 16.5f, 3f, 12.2f, 5.5f, 11f, 7.6f, 6.5f, 16.4f, 6.5f, 18.5f, 11f, 21f, 12.2f, 21f, 16.5f)
                line(5.8f, 11f, 18.2f, 11f)
                fill(); c.drawCircle(7.5f, 17.5f, 2.3f, p); c.drawCircle(16.5f, 17.5f, 2.3f, p)
            }
            Glyph.VIBRATE -> {
                stroke(); rr(8f, 4f, 16f, 20f, 2f)
                poly(4.6f, 8f, 3f, 10f, 4.6f, 12f, 3f, 14f, 4.6f, 16f, close = false)
                poly(19.4f, 8f, 21f, 10f, 19.4f, 12f, 21f, 14f, 19.4f, 16f, close = false)
            }
            Glyph.HEART -> { fill(); path.reset(); path.moveTo(12f, 20.5f); path.cubicTo(3f, 14.5f, 2f, 9f, 4.5f, 6f); path.cubicTo(7f, 3f, 11f, 4f, 12f, 7f); path.cubicTo(13f, 4f, 17f, 3f, 19.5f, 6f); path.cubicTo(22f, 9f, 21f, 14.5f, 12f, 20.5f); path.close(); c.drawPath(path, p) }
        }
        p.style = Paint.Style.FILL
    }

    private fun cloud(c: Canvas, p: Paint, dx: Float, dy: Float) {
        c.drawCircle(7.5f + dx, 14f + dy, 4.2f, p)
        c.drawCircle(12.5f + dx, 11f + dy, 5.5f, p)
        c.drawCircle(17f + dx, 14.5f + dy, 3.8f, p)
        rf.set(7.5f + dx, 13.5f + dy, 17f + dx, 18.3f + dy)
        c.drawRoundRect(rf, 2f, 2f, p)
    }
}
