package com.nimbus.launcher.icons

import android.graphics.Path
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon masks. "squircle" is a superellipse (n=5), visually matching iOS continuous corners. */
object Shapes {
    val all = listOf("squircle", "circle", "rounded", "square", "teardrop", "system")
    fun label(s: String) = when (s) {
        "squircle" -> "Squircle (iOS)"
        "circle" -> "Circle"
        "rounded" -> "Rounded square"
        "square" -> "Square"
        "teardrop" -> "Teardrop"
        "system" -> "System default"
        else -> s
    }

    private val cache = HashMap<String, Path>()

    /** Returns a cached path for [shape] at [size] (do not mutate). */
    fun path(shape: String, size: Float): Path {
        val key = "$shape@$size"
        synchronized(cache) {
            return cache.getOrPut(key) { build(shape, size, 0f, 0f) }
        }
    }

    fun build(shape: String, size: Float, left: Float, top: Float): Path {
        val p = Path()
        when (shape) {
            "circle" -> p.addCircle(left + size / 2f, top + size / 2f, size / 2f, Path.Direction.CW)
            "rounded" -> p.addRoundRect(left, top, left + size, top + size, size * 0.24f, size * 0.24f, Path.Direction.CW)
            "square" -> p.addRoundRect(left, top, left + size, top + size, size * 0.09f, size * 0.09f, Path.Direction.CW)
            "teardrop" -> {
                val r = size / 2f
                p.addRoundRect(
                    left, top, left + size, top + size,
                    floatArrayOf(r, r, r, r, size * 0.12f, size * 0.12f, r, r), Path.Direction.CW
                )
            }
            else -> superellipse(p, size, left, top, 5.0)
        }
        return p
    }

    private fun superellipse(p: Path, size: Float, left: Float, top: Float, n: Double) {
        val r = size / 2.0
        val steps = 144
        val e = 2.0 / n
        for (i in 0 until steps) {
            val t = 2.0 * Math.PI * i / steps
            val c = cos(t)
            val s = sin(t)
            val x = left + r + r * sign(c) * abs(c).pow(e)
            val y = top + r + r * sign(s) * abs(s).pow(e)
            if (i == 0) p.moveTo(x.toFloat(), y.toFloat()) else p.lineTo(x.toFloat(), y.toFloat())
        }
        p.close()
    }
}
