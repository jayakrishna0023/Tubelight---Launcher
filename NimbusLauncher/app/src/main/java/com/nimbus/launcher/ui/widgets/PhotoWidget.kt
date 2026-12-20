package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.util.AtomicFile
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.*
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** One shared, downsampled picture. No media-library permission, persisted URI or EXIF metadata. */
@SuppressLint("ViewConstructor")
class PhotoWidget(L: Launcher) : WidgetView(L) {
    companion object {
        const val REQUEST = 331
        private var photo: Bitmap? = null
        private var loaded = false
        private fun file(ctx: Context) = AtomicFile(File(ctx.noBackupFilesDir, "home-photo.jpg"))

        fun receive(ctx: Context, uri: Uri?) {
            if (uri?.scheme != "content") { ctx.toast("Choose a photo from Files"); return }
            val app = ctx.applicationContext
            // Serialize reads, imports and removals so an older read can never restore a cleared photo.
            Exec.bg.execute {
                val bitmap = try {
                    val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, info, _ ->
                        val width = info.size.width
                        val height = info.size.height
                        val scale = min(1f, 1024f / max(width, height))
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSize(max(1, (width * scale).toInt()), max(1, (height * scale).toInt()))
                    }
                    val dest = file(app)
                    val out = dest.startWrite()
                    try {
                        check(image.compress(Bitmap.CompressFormat.JPEG, 92, out))
                        dest.finishWrite(out)
                    } catch (e: Exception) {
                        dest.failWrite(out)
                        throw e
                    }
                    image
                } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
                Exec.ui {
                    if (bitmap == null) app.toast("Couldn't import this photo. Try a smaller image.")
                    else {
                        photo = bitmap
                        loaded = true
                        WidgetRegistry.refreshAll()
                    }
                }
            }
        }
    }

    private val shape = Path()

    override fun refresh() {
        super.refresh()
        if (loaded) return
        loaded = true
        val app = L.applicationContext
        Exec.bg.execute {
            val saved = runCatching { file(app).openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
            Exec.ui {
                photo = saved
                if (saved != null) WidgetRegistry.refreshAll()
            }
        }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val image = photo
        if (image == null) {
            glyph(c, Glyph.WALLPAPER, w / 2, h * .40f, min(w, h) * .26f, ink)
            text(c, "Choose photo", w / 2, h * .72f, min(16f.sp, w * .113f), ink, Fonts.semibold, Paint.Align.CENTER, w * .88f)
            contentDescription = "Choose a photo for all Photo widgets"
            return
        }
        val scale = max(w / image.width, h / image.height)
        val dx = (w - image.width * scale) / 2f
        val dy = (h - image.height * scale) / 2f
        c.save()
        shape.reset()
        shape.addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW)
        c.clipPath(shape)
        rf.set(dx, dy, w - dx, h - dy)
        p.isFilterBitmap = true
        c.drawBitmap(image, null, rf, p)
        c.restore()
        contentDescription = "Change photo for all Photo widgets"
    }

    private fun pick() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try { L.startActivityForResult(intent, REQUEST) }
        catch (_: Exception) { L.toast("No photo picker available") }
    }

    override fun onTap(x: Float, y: Float) = pick()

    override fun menu() = buildList {
        add(MenuEntry("Choose photo", Glyph.WALLPAPER) { pick() })
        if (photo != null) add(MenuEntry("Clear shared photo", Glyph.TRASH, destructive = true) {
            val app = L.applicationContext
            Exec.bg.execute {
                val dest = file(app)
                dest.delete()
                Exec.ui {
                    photo = null
                    WidgetRegistry.refreshAll()
                    if (dest.baseFile.exists()) app.toast("Couldn’t remove the saved photo")
                }
            }
        })
    }
}
