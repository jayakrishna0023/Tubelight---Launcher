package com.nimbus.launcher.ui.overlay

import android.graphics.Bitmap
import android.graphics.Color
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo

/**
 * Colour search (inspired by Cyclauncher): type "red", "blue apps" or "green" to find apps by the
 * colour of their icon, for when you remember the icon but not the name. Each icon is sampled once
 * at 16×16 and cached.
 */
object IconColors {
    private val NAMES = mapOf(
        "red" to "red", "orange" to "orange", "yellow" to "yellow", "green" to "green", "blue" to "blue",
        "purple" to "purple", "violet" to "purple", "pink" to "pink", "black" to "black", "white" to "white",
        "grey" to "grey", "gray" to "grey", "brown" to "brown", "teal" to "teal", "cyan" to "teal"
    )
    private val cache = HashMap<String, String>()

    fun queryColor(q: String): String? {
        val s = q.trim().lowercase().removeSuffix(" apps").removeSuffix(" app").removeSuffix(" icons").removeSuffix(" icon").trim()
        return NAMES[s]
    }

    private fun classify(b: Bitmap): String {
        val small = try { Bitmap.createScaledBitmap(b, 16, 16, true) } catch (e: Exception) { return "grey" }
        val hsv = FloatArray(3)
        val hue = FloatArray(9) // red, orange, yellow, green, teal, blue, purple, pink, brown
        var dark = 0f; var light = 0f; var grey = 0f; var chroma = 0f
        for (x in 0 until 16) for (y in 0 until 16) {
            val c = small.getPixel(x, y)
            if (Color.alpha(c) < 128) continue
            Color.colorToHSV(c, hsv)
            val s = hsv[1]; val v = hsv[2]; val h = hsv[0]
            when {
                v < 0.18f -> dark += 1f
                s < 0.18f -> if (v > 0.86f) light += 1f else grey += 1f
                else -> {
                    val w = s * v
                    val i = when {
                        h >= 15 && h < 45 && v < 0.55f -> 8
                        h < 15 || h >= 345 -> 0
                        h < 40 -> 1
                        h < 70 -> 2
                        h < 160 -> 3
                        h < 195 -> 4
                        h < 255 -> 5
                        h < 290 -> 6
                        else -> 7
                    }
                    hue[i] += w; chroma += w
                }
            }
        }
        if (small !== b) small.recycle()
        val names = arrayOf("red", "orange", "yellow", "green", "teal", "blue", "purple", "pink", "brown")
        val neutral = dark + light + grey
        if (chroma > neutral * 0.22f) return names[hue.indices.maxByOrNull { hue[it] } ?: 0]
        return when { light >= dark && light >= grey -> "white"; dark >= grey -> "black"; else -> "grey" }
    }

    fun matching(L: Launcher, color: String): List<AppInfo> = L.model.visibleApps.filter { a ->
        val c = cache[a.key] ?: L.model.icon(a.key)?.let { classify(it).also { v -> cache[a.key] = v } }
        c == color
    }
}
