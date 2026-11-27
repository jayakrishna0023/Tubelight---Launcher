package com.nimbus.launcher.util

import android.graphics.Bitmap

/**
 * Fast triple box blur (a close approximation of a Gaussian) for small, pre-downscaled bitmaps.
 * The wallpaper is downscaled ~8x before blurring, so this runs in a few milliseconds.
 */
object Blur {
    fun blur(src: Bitmap, radius: Int, passes: Int = 3): Bitmap {
        val bmp = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
        val w = bmp.width
        val h = bmp.height
        val a = IntArray(w * h)
        bmp.getPixels(a, 0, w, 0, 0, w, h)
        val b = IntArray(w * h)
        val r = radius.coerceIn(1, maxOf(1, minOf(w, h) / 2))
        repeat(passes) {
            pass(a, b, w, h, r, true)
            pass(b, a, w, h, r, false)
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val div = 2 * r + 1
        val last = len - 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * w else line
            val step = if (horizontal) 1 else w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[base + i.coerceIn(0, last) * step]
                sa += p ushr 24; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (i in 0 until len) {
                dst[base + i * step] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val pOut = src[base + (i - r).coerceIn(0, last) * step]
                val pIn = src[base + (i + r + 1).coerceIn(0, last) * step]
                sa += (pIn ushr 24) - (pOut ushr 24)
                sr += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                sg += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                sb += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    /** Average luminance (0..1) of a bitmap region, used to pick light or dark glass content. */
    fun luminance(bmp: Bitmap, top: Float = 0f, bottom: Float = 1f): Float {
        val w = bmp.width
        val y0 = (bmp.height * top).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (bmp.height * bottom).toInt().coerceIn(y0 + 1, bmp.height)
        var sum = 0.0
        var n = 0
        val stepX = maxOf(1, w / 24)
        val stepY = maxOf(1, (y1 - y0) / 24)
        var y = y0
        while (y < y1) {
            var x = 0
            while (x < w) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                n++
                x += stepX
            }
            y += stepY
        }
        return if (n == 0) 0.5f else (sum / n).toFloat()
    }
}
