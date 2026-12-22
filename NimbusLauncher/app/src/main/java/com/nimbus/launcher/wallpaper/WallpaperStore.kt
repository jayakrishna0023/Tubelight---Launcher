package com.nimbus.launcher.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.net.Uri
import android.view.WindowManager
import com.nimbus.launcher.util.Blur
import com.nimbus.launcher.util.Prefs
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Procedurally generated wallpapers in the style of iOS gradient wallpapers (no image assets). */
object Wallpapers {
    class Blob(val x: Float, val y: Float, val r: Float, val color: Int)
    class Spec(val name: String, val top: Int, val bottom: Int, val blobs: List<Blob>, internal val studyIndex: Int = -1)

    private fun c(hex: Long) = hex.toInt()

    // Append colors so existing wallpaper choices keep their persisted indices.
    private fun solid(name: String, rgb: Int) = Spec(name, rgb, rgb, emptyList())
    private val solids = listOf(
        solid("Charcoal", 0xFF1B1D20.toInt()), solid("Ink", 0xFF112135.toInt()),
        solid("Black", 0xFF000000.toInt()), solid("Pine", 0xFF203A34.toInt()),
        solid("Stone", 0xFF46433F.toInt()), solid("Plum", 0xFF382C3B.toInt())
    )
    val all = listOf(
        Spec("Aurora", c(0xFF0B1026), c(0xFF1B1F4B), listOf(
            Blob(0.15f, 0.18f, 0.62f, c(0xFF7B5CFF)), Blob(0.92f, 0.38f, 0.58f, c(0xFF00C2FF)),
            Blob(0.35f, 0.88f, 0.7f, c(0xFFFF4FA3)), Blob(0.8f, 0.95f, 0.45f, c(0xFF5E5CE6)))),
        Spec("Sunset", c(0xFFFF7E5F), c(0xFF2B1055), listOf(
            Blob(0.2f, 0.1f, 0.6f, c(0xFFFFB347)), Blob(0.95f, 0.45f, 0.55f, c(0xFFFF2D55)),
            Blob(0.1f, 0.75f, 0.6f, c(0xFF7A1FA2)), Blob(0.7f, 1.0f, 0.5f, c(0xFF3B0F70)))),
        Spec("Ocean", c(0xFF0F2027), c(0xFF2C5364), listOf(
            Blob(0.85f, 0.12f, 0.6f, c(0xFF00B4DB)), Blob(0.1f, 0.5f, 0.55f, c(0xFF0083B0)),
            Blob(0.6f, 0.9f, 0.7f, c(0xFF2AF598)))),
        Spec("Bloom", c(0xFFFFDEE9), c(0xFFB5FFFC), listOf(
            Blob(0.1f, 0.2f, 0.55f, c(0xFFFF9A9E)), Blob(0.9f, 0.5f, 0.6f, c(0xFFC471F5)),
            Blob(0.3f, 0.95f, 0.6f, c(0xFF96E6A1)))),
        Spec("Midnight", c(0xFF000000), c(0xFF141E30), listOf(
            Blob(0.8f, 0.15f, 0.55f, c(0xFF243B55)), Blob(0.2f, 0.7f, 0.6f, c(0xFF1F1C5C)),
            Blob(0.75f, 0.95f, 0.45f, c(0xFF0A84FF)))),
        Spec("Forest", c(0xFF0B3D2E), c(0xFF11998E), listOf(
            Blob(0.15f, 0.15f, 0.55f, c(0xFF38EF7D)), Blob(0.9f, 0.6f, 0.6f, c(0xFF0B6E4F)),
            Blob(0.4f, 1.0f, 0.55f, c(0xFFB6F09C)))),
        Spec("Citrus", c(0xFFF7971E), c(0xFFFFD200), listOf(
            Blob(0.85f, 0.1f, 0.6f, c(0xFFFF512F)), Blob(0.1f, 0.6f, 0.55f, c(0xFFF09819)),
            Blob(0.7f, 0.95f, 0.6f, c(0xFFFF2D55)))),
        Spec("Lavender", c(0xFFE0C3FC), c(0xFF8EC5FC), listOf(
            Blob(0.15f, 0.25f, 0.55f, c(0xFFB721FF)), Blob(0.9f, 0.7f, 0.55f, c(0xFF21D4FD)),
            Blob(0.5f, 1.0f, 0.5f, c(0xFFFBC2EB)))),
        Spec("Graphite", c(0xFF232526), c(0xFF414345), listOf(
            Blob(0.85f, 0.2f, 0.55f, c(0xFF6A6A6E)), Blob(0.2f, 0.8f, 0.6f, c(0xFF1C1C1E)))),
        Spec("Rose", c(0xFF2C1A1D), c(0xFFB76E79), listOf(
            Blob(0.2f, 0.15f, 0.55f, c(0xFFF4A9A8)), Blob(0.9f, 0.55f, 0.6f, c(0xFF8E2DE2)),
            Blob(0.3f, 0.95f, 0.55f, c(0xFFFFC3A0))))
    ) + LightStudies.catalog.mapIndexed { index, s -> Spec(s.name, s.sky, s.low, emptyList(), index) } + solids
    val defaultIndex = all.size - solids.size

    fun render(spec: Spec, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (spec.top == spec.bottom && spec.blobs.isEmpty() && spec.studyIndex < 0) {
            bmp.eraseColor(spec.top)
            return bmp
        }
        if (spec.studyIndex >= 0) {
            val renderer = LightStudies.Renderer(LightStudies.catalog[spec.studyIndex], w, h)
            val row = IntArray(w)
            for (i in 0 until h) {
                renderer.row(i, row)
                bmp.setPixels(row, 0, w, 0, i, w, 1)
            }
            return bmp
        }
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader = LinearGradient(0f, 0f, w * 0.35f, h.toFloat(), spec.top, spec.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val m = max(w, h).toFloat()
        for (b in spec.blobs) {
            val r = b.r * m
            p.shader = RadialGradient(
                b.x * w, b.y * h, r,
                intArrayOf(b.color and 0xE6FFFFFF.toInt(), b.color and 0x66FFFFFF, b.color and 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(b.x * w, b.y * h, r, p)
        }
        return bmp
    }
}

class WallpaperStore(private val ctx: Context, private val prefs: Prefs) {
    @Volatile var wallpaper: Bitmap? = null
        private set
    @Volatile var blurred: Bitmap? = null
        private set
    /** Average luminance of the whole wallpaper (0 dark … 1 light). */
    @Volatile var luminance = 0.35f
        private set
    @Volatile var topLuminance = 0.35f
        private set
    @Volatile var version = 0
        private set

    val photoFile = File(ctx.filesDir, "wallpaper.jpg")
    val isSystem get() = prefs.wallpaperMode == "system"

    fun screenSize(): Pair<Int, Int> {
        val b = ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return b.width() to b.height()
    }

    /** Builds wallpaper + blurred copy. Call off the main thread. */
    @Synchronized
    fun load(dark: Boolean) {
        val (w, h) = screenSize()
        val base: Bitmap? = when (prefs.wallpaperMode) {
            "system" -> null
            "photo" -> decodePhoto(w, h) ?: Wallpapers.render(Wallpapers.all[Wallpapers.defaultIndex], w / 2, h / 2)
            else -> Wallpapers.render(Wallpapers.all[prefs.wallpaperIndex.coerceIn(0, Wallpapers.all.size - 1)], w / 2, h / 2)
        }
        val wp = if (base != null && dark && prefs.wallpaperDimDark) dim(base, 0.24f) else base
        wallpaper = wp
        if (wp != null) {
            val sw = max(24, w / 10)
            val sh = max(48, h / 10)
            val small = Bitmap.createScaledBitmap(wp, sw, sh, true)
            val radius = (2 + prefs.glassBlur / 100f * 9f).roundToInt()
            blurred = Blur.blur(small, radius)
            luminance = Blur.luminance(small)
            topLuminance = Blur.luminance(small, 0f, 0.08f)
        } else {
            blurred = null
            luminance = 0.35f
            topLuminance = 0.35f
        }
        version++
    }

    private fun dim(src: Bitmap, amount: Float): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(out).drawColor(((amount * 255).toInt() shl 24))
        return out
    }

    private fun decodePhoto(w: Int, h: Int): Bitmap? {
        if (!photoFile.exists()) return null
        return try { BitmapFactory.decodeFile(photoFile.path) } catch (e: Exception) { null }
    }

    /** Decodes a picked image, center-crops it to the screen aspect ratio and stores it. */
    fun importPhoto(uri: Uri): Boolean {
        val (w, h) = screenSize()
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0) return false
            var sample = 1
            while (opts.outWidth / (sample * 2) >= w && opts.outHeight / (sample * 2) >= h) sample *= 2
            val src = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return false
            val scale = max(w.toFloat() / src.width, h.toFloat() / src.height)
            val cw = (w / scale).toInt().coerceAtMost(src.width)
            val ch = (h / scale).toInt().coerceAtMost(src.height)
            val left = (src.width - cw) / 2
            val top = (src.height - ch) / 2
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(src, Rect(left, top, left + cw, top + ch), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            FileOutputStream(photoFile).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Applies the current Tubelight wallpaper to the system home and/or lock screen. */
    fun applyToSystem(which: Int): Boolean {
        val (w, h) = screenSize()
        val bmp = when (prefs.wallpaperMode) {
            "photo" -> decodePhoto(w, h)
            "system" -> null
            else -> Wallpapers.render(Wallpapers.all[prefs.wallpaperIndex.coerceIn(0, Wallpapers.all.size - 1)], w, h)
        } ?: return false
        return try {
            WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, which)
            true
        } catch (e: Exception) {
            false
        }
    }
}
