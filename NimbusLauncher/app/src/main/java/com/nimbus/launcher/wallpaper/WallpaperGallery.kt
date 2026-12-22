package com.nimbus.launcher.wallpaper

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.settings.Ui
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import kotlin.math.roundToInt

/** The original indices remain valid even though the gallery presents new collections first. */
object WallpaperGallery {
    private val previews = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun add(a: Activity, col: LinearLayout, ui: Ui, prefs: Prefs, solidsOnly: Boolean, onSelected: () -> Unit) {
        val window = a.windowManager.currentWindowMetrics.bounds
        val sw = minOf(window.width(), window.height()).coerceAtLeast(1)
        val sh = maxOf(window.width(), window.height()).coerceAtLeast(sw)
        val aspect = (sh.toFloat() / sw).coerceIn(1f, 2.6f)
        val columns = if (sw < 310.dp || a.resources.configuration.fontScale > 1.4f) 2 else 3
        val width = minOf(126.dp, ((window.width() - 40.dp) / columns - 8.dp).coerceAtLeast(1))
        val height = (width * aspect).roundToInt()
        val thumbW = minOf(width, 124)
        val thumbH = (thumbW * aspect).roundToInt()
        val indexed = Wallpapers.all.withIndex()
        val groups = indexed.groupBy {
            if (it.index >= Wallpapers.defaultIndex) "Solid colors"
            else LightStudies.catalog.getOrNull(it.value.studyIndex)?.form?.title ?: "Classics"
        }

        val sections = if (solidsOnly) listOf("Solid colors") else LightStudies.Form.entries.map { it.title } + "Classics"
        for (title in sections) {
            val list = groups[title] ?: continue
            ui.header(col, title)
            for (items in list.chunked(columns)) {
                val row = LinearLayout(a).apply { gravity = Gravity.CENTER_HORIZONTAL }
                col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
                for ((index, spec) in items) {
                    val solid = index >= Wallpapers.defaultIndex
                    val chosen = prefs.wallpaperMode == "builtin" && prefs.wallpaperIndex == index
                    val tile = LinearLayout(a).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        isSelected = chosen
                        isFocusable = true
                        contentDescription = "${spec.name} wallpaper"
                        setOnClickListener {
                            if (!chosen || (solid && prefs.sp.getString("wall_fx", "off") != "off")) {
                                prefs.sp.edit().putString(Prefs.K.WALLPAPER_MODE, "builtin")
                                    .putInt(Prefs.K.WALLPAPER_INDEX, index)
                                    .apply { if (solid) putString("wall_fx", "off") }.apply()
                                onSelected()
                            }
                        }
                    }
                    row.addView(tile, LinearLayout.LayoutParams(width, WRAP).apply { leftMargin = 4.dp; rightMargin = 4.dp })
                    val image = ImageView(a).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = GradientDrawable().apply { setColor(Palette.fill2); cornerRadius = 15f.dp }
                        clipToOutline = true
                        if (chosen) foreground = GradientDrawable().apply {
                            setColor(Color.TRANSPARENT)
                            setStroke(3.dp, Palette.accent)
                            cornerRadius = 15f.dp
                        }
                    }
                    tile.addView(image, LinearLayout.LayoutParams(MATCH, if (solid) 62.dp else height))
                    tile.addView(TextView(a).apply {
                        gravity = Gravity.CENTER
                        setTextColor(if (chosen) Palette.accent else Palette.text)
                        textSize = 13f
                        text = if (chosen) "✓ ${spec.name}" else spec.name
                        setPadding(0, 5.dp, 0, 12.dp)
                    }, LinearLayout.LayoutParams(MATCH, WRAP))
                    if (solid) {
                        image.setImageDrawable(android.graphics.drawable.ColorDrawable(spec.top))
                        continue
                    }
                    val key = "$index-$thumbW-$thumbH"
                    val cached = previews.get(key)
                    if (cached != null) image.setImageBitmap(cached) else image.post {
                        if (image.isAttachedToWindow) Exec.io.execute {
                            val bitmap = previews.get(key) ?: Wallpapers.render(spec, thumbW, thumbH).also { previews.put(key, it) }
                            Exec.ui { if (image.isAttachedToWindow) image.setImageBitmap(bitmap) }
                        }
                    }
                }
            }
        }
    }
}
