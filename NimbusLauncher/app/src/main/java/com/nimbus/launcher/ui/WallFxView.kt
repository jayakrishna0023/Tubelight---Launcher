package com.nimbus.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.PowerManager
import android.view.Choreographer
import android.view.View
import com.nimbus.launcher.ui.widgets.WeatherStore
import com.nimbus.launcher.util.dp
import java.util.Calendar
import kotlin.math.sin
import kotlin.random.Random

/**
 * Live wallpaper effects drawn over your wallpaper: rain when it's raining, snow when it snows,
 * twinkling stars on clear nights and soft drifting light otherwise (from the Weather widget's data).
 * Runs at ~30 fps only while the Home Screen is on screen; stops in Battery Saver.
 */
class WallFxView(context: Context) : View(context), Choreographer.FrameCallback {
    enum class Fx { NONE, RAIN, SNOW, STARS, GLOW }

    private class P(var x: Float, var y: Float, var v: Float, var s: Float, var a: Float, var ph: Float)
    private val parts = ArrayList<P>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fx = Fx.NONE
    private var running = false
    private var lastFrame = 0L
    private val power = context.getSystemService(PowerManager::class.java)
    var mode = "weather" // "off", "weather", "rain", "snow", "stars", "glow"

    init { isClickable = false; isFocusable = false }

    private fun pick(): Fx {
        if (mode == "off") return Fx.NONE
        when (mode) { "rain" -> return Fx.RAIN; "snow" -> return Fx.SNOW; "stars" -> return Fx.STARS; "glow" -> return Fx.GLOW }
        val d = WeatherStore.data
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = d?.isDay == false || h >= 19 || h < 6
        return when (d?.code ?: -1) {
            in 51..67, in 80..82, in 95..99 -> Fx.RAIN
            in 71..77, 85, 86 -> Fx.SNOW
            else -> if (night) Fx.STARS else Fx.GLOW
        }
    }

    private fun seed(w: Int, h: Int) {
        parts.clear()
        val r = Random(System.nanoTime())
        val n = when (fx) { Fx.RAIN -> 70; Fx.SNOW -> 55; Fx.STARS -> 60; Fx.GLOW -> 14; Fx.NONE -> 0 }
        repeat(n) {
            parts += when (fx) {
                Fx.RAIN -> P(r.nextFloat() * w, r.nextFloat() * h, 18f.dp + r.nextFloat() * 14f.dp, 10f.dp + r.nextFloat() * 12f.dp, 0.25f + r.nextFloat() * 0.35f, 0f)
                Fx.SNOW -> P(r.nextFloat() * w, r.nextFloat() * h, 0.8f.dp + r.nextFloat() * 1.6f.dp, 1.5f.dp + r.nextFloat() * 2.5f.dp, 0.5f + r.nextFloat() * 0.5f, r.nextFloat() * 6f)
                Fx.STARS -> P(r.nextFloat() * w, r.nextFloat() * h * 0.6f, 0f, 0.8f.dp + r.nextFloat() * 1.4f.dp, 0.3f + r.nextFloat() * 0.7f, r.nextFloat() * 6f)
                else -> P(r.nextFloat() * w, r.nextFloat() * h, 0.15f.dp + r.nextFloat() * 0.3f.dp, 30f.dp + r.nextFloat() * 70f.dp, 0.05f + r.nextFloat() * 0.07f, r.nextFloat() * 6f)
            }
        }
    }

    fun start() {
        fx = if (power?.isPowerSaveMode == true) Fx.NONE else pick()
        visibility = if (fx == Fx.NONE) GONE else VISIBLE
        if (fx == Fx.NONE || width == 0) { stop(); return }
        seed(width, height)
        if (!running) { running = true; Choreographer.getInstance().postFrameCallback(this) }
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); if (running) seed(w, h) }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        Choreographer.getInstance().postFrameCallback(this)
        if (frameTimeNanos - lastFrame < 32_000_000L) return // ~30 fps is plenty for ambience
        lastFrame = frameTimeNanos
        val w = width.toFloat(); val h = height.toFloat()
        for (q in parts) {
            when (fx) {
                Fx.RAIN -> { q.y += q.v; q.x -= q.v * 0.12f; if (q.y > h) { q.y = -q.s; q.x = Random.nextFloat() * w * 1.1f } }
                Fx.SNOW -> { q.y += q.v; q.ph += 0.05f; q.x += sin(q.ph) * 0.6f.dp; if (q.y > h) { q.y = -q.s; q.x = Random.nextFloat() * w } }
                Fx.STARS -> q.ph += 0.06f
                Fx.GLOW -> { q.y -= q.v; q.ph += 0.01f; q.x += sin(q.ph) * 0.3f.dp; if (q.y < -q.s) { q.y = h + q.s; q.x = Random.nextFloat() * w } }
                Fx.NONE -> {}
            }
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        when (fx) {
            Fx.RAIN -> {
                p.strokeWidth = 1.4f.dp; p.strokeCap = Paint.Cap.ROUND
                for (q in parts) { p.color = ((q.a * 255).toInt() shl 24) or 0xDDEEFF; c.drawLine(q.x, q.y, q.x - q.s * 0.12f, q.y + q.s, p) }
            }
            Fx.SNOW -> for (q in parts) { p.color = ((q.a * 255).toInt() shl 24) or 0xFFFFFF; c.drawCircle(q.x, q.y, q.s, p) }
            Fx.STARS -> for (q in parts) {
                val a = (q.a * (0.55f + 0.45f * sin(q.ph))).coerceIn(0f, 1f)
                p.color = ((a * 255).toInt() shl 24) or 0xFFFFFF; c.drawCircle(q.x, q.y, q.s, p)
            }
            Fx.GLOW -> for (q in parts) { p.color = ((q.a * 255).toInt() shl 24) or 0xFFF4D6; c.drawCircle(q.x, q.y, q.s, p) }
            Fx.NONE -> {}
        }
    }
}
