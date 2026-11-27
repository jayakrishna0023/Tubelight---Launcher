package com.nimbus.launcher.icons

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.DisplayMetrics
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.util.Exec
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Two-level icon cache: rendered bitmaps in memory plus PNGs on disk so a cold start
 * (after Realme UI kills the launcher) shows every icon in milliseconds.
 */
class IconCache(private val ctx: Context) {
    val factory = IconFactory()
    val packs = IconPacks(ctx)
    private val mem = ConcurrentHashMap<String, Bitmap>()
    private val dir = File(ctx.cacheDir, "icons").apply { mkdirs() }
    private val la = ctx.getSystemService(LauncherApps::class.java)

    @Volatile var size: Int = 0
        private set
    @Volatile var config = IconConfig("squircle", "default", 0, "")
        private set

    /** Returns true when the configuration changed (callers must reload). */
    @Synchronized
    fun configure(size: Int, cfg: IconConfig): Boolean {
        if (size == this.size && cfg == config) return false
        this.size = size
        this.config = cfg
        mem.clear()
        return true
    }

    fun get(key: String): Bitmap? = mem[key]

    fun peekOrLoad(app: AppInfo): Bitmap = mem[app.key] ?: load(app)

    fun load(app: AppInfo): Bitmap {
        val cfg = config
        val sz = size.coerceAtLeast(48)
        val file = File(dir, hash(app.key + "|" + app.lastUpdate + "|" + cfg.signature + "|" + sz) + ".png")
        if (file.exists()) {
            val b = try { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) } catch (e: Exception) { null }
            if (b != null) { mem[app.key] = b; return b }
        }
        var fromPack = false
        var d = if (cfg.pack.isNotEmpty()) {
            packs.load(cfg.pack)
            packs.drawableFor(app.component, DisplayMetrics.DENSITY_XXXHIGH)?.also { fromPack = true }
        } else null
        if (d == null) d = try { app.info.getIcon(DisplayMetrics.DENSITY_XXXHIGH) } catch (e: Exception) { null }
        val bmp = factory.render(d, sz, cfg, fromPack)
        mem[app.key] = bmp
        Exec.io.execute {
            try { FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Exception) {}
        }
        return bmp
    }

    fun loadAll(apps: Collection<AppInfo>) {
        for (a in apps) if (!mem.containsKey(a.key)) load(a)
    }

    fun shortcutIcon(key: String, info: ShortcutInfo): Bitmap? {
        mem[key]?.let { return it }
        val d = try { la.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_XXXHIGH) } catch (e: Exception) { null } ?: return null
        val b = factory.render(d, size.coerceAtLeast(48), config)
        mem[key] = b
        return b
    }

    fun forget(key: String) { mem.remove(key) }

    fun clearAll() {
        mem.clear()
        Exec.io.execute { dir.listFiles()?.forEach { it.delete() } }
    }

    /** Removes stale PNGs (old configurations) so the cache never grows unbounded. */
    fun trimDisk(maxFiles: Int = 900) {
        Exec.io.execute {
            val files = dir.listFiles() ?: return@execute
            if (files.size <= maxFiles) return@execute
            files.sortedBy { it.lastModified() }.take(files.size - maxFiles).forEach { it.delete() }
        }
    }

    private fun hash(s: String): String {
        val md = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        val sb = StringBuilder()
        for (i in 0 until 12) sb.append(String.format("%02x", md[i]))
        return sb.toString()
    }
}
