package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.BadgeStore
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import kotlin.math.min

/** Where each pinned app goes. Pure arithmetic, for tests. */
object PinnedLayout {
    class Spot(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** One app per line: as many lines as stay a comfortable height. */
    fun lines(h: Float, count: Int, minLine: Float): Int = (h / minLine).toInt().coerceIn(1, count.coerceAtLeast(1))

    /** Icons in rows; the last row follows [align] (left, center, right). [count] icons or as many as fit at [minCell]. */
    fun icons(w: Float, h: Float, count: Int, minCell: Float, align: String): List<Spot> {
        if (count <= 0 || w <= 0f || h <= 0f) return emptyList()
        val most = (w / minCell).toInt().coerceAtLeast(1)
        val maxRows = (h / minCell).toInt().coerceAtLeast(1)
        val shown = minOf(count, most * maxRows)
        // The number of columns that gives the biggest icons
        val cols = (1..minOf(most, shown)).maxByOrNull { c -> minOf(w / c, h / ((shown + c - 1) / c)) } ?: 1
        val rows = (shown + cols - 1) / cols
        val cell = minOf(w / cols, h / rows)
        val top = (h - cell * rows) / 2
        return List(shown) { i ->
            val inRow = if (i / cols == rows - 1) shown - cols * (rows - 1) else cols
            val used = cell * inRow
            val start = when (align) { "center" -> (w - used) / 2; "right" -> w - used; else -> 0f }
            val x = start + cell * (i % cols); val y = top + cell * (i / cols)
            Spot(x, y, x + cell, y + cell)
        }
    }
}

@SuppressLint("ViewConstructor")
class PinnedAppsWidget(L: Launcher) : WidgetView(L) {
    private var apps = emptyList<AppInfo>()
    private var show = "both"
    private var align = "left"
    private val spots = ArrayList<Pair<android.graphics.RectF, AppInfo>>()

    /** Big names stand on the wallpaper by themselves, like a clock does. */
    override val plainBackground get() = show == "names"

    override fun refresh() {
        show = L.prefs.sp.getString(SHOW, "both") ?: "both"
        align = L.prefs.sp.getString(ALIGN, "left") ?: "left"
        val keys = L.prefs.shortcutApps.split(',').filter { it.isNotBlank() }
        apps = if (keys.isEmpty()) L.model.stats.top(L.model.visibleApps, 8)
        else keys.distinct().filter(L.model::isVisible).mapNotNull(L.model::app).take(8)
        invalidate()
    }

    override fun menu() = listOf(
        MenuEntry("Choose apps", Glyph.STAR) { L.openSettings("shortcuts") },
        MenuEntry("Names or Icons", Glyph.TEXT) {
            choose("Pinned Apps", SHOW, show, listOf("names" to "Names only", "both" to "Icons and names", "icons" to "Icons only"))
        },
        MenuEntry("Alignment", Glyph.LIST) {
            choose("Alignment", ALIGN, align, listOf("left" to "Left", "center" to "Centre", "right" to "Right"))
        }
    )

    private fun choose(title: String, key: String, now: String, options: List<Pair<String, String>>) {
        IosAlert.show(L, title, null, options.map { (id, name) ->
            IosAlert.Button((if (id == now) "✓  " else "") + name) {
                L.prefs.sp.edit().putString(key, id).apply()
                WidgetRegistry.refreshAll()
            }
        } + IosAlert.Button("Cancel", IosAlert.CANCEL))
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        spots.clear()
        if (apps.isEmpty()) {
            text(c, "Choose apps", w/2, h/2 + 4f.dp, 14f.sp, if (plainBackground) Glass.contentColor else ink, Fonts.medium, Paint.Align.CENTER, w - 16f.dp)
            return
        }
        when (show) {
            "icons" -> drawIcons(c, w, h)
            "names" -> drawNames(c, w, h)
            else -> drawBoth(c, w, h)
        }
    }

    private fun drawIcons(c: Canvas, w: Float, h: Float) {
        val pad = 8f.dp
        PinnedLayout.icons(w - 2 * pad, h - 2 * pad, apps.size, 48f.dp, align).forEachIndexed { i, s ->
            val r = android.graphics.RectF(pad + s.left, pad + s.top, pad + s.right, pad + s.bottom)
            spots += r to apps[i]
            val half = min(r.width() * .40f, 32f.dp)
            rf.set(r.centerX() - half, r.centerY() - half, r.centerX() + half, r.centerY() + half)
            L.model.icon(apps[i].key)?.let { c.drawBitmap(it, null, rf, null) }
        }
    }

    private fun drawNames(c: Canvas, w: Float, h: Float) {
        val lines = PinnedLayout.lines(h, apps.size, 44f.dp)
        val row = min(h / lines, 58f.dp)
        val top = (h - row * lines) / 2
        // Big, but never taller than its line whatever the system font size
        val size = min(27f.sp, row * .62f)
        val pad = 6f.dp
        val (x, a) = when (align) {
            "center" -> w / 2 to Paint.Align.CENTER
            "right" -> w - pad to Paint.Align.RIGHT
            else -> pad to Paint.Align.LEFT
        }
        val color = Glass.contentColor
        if (color == -1) tp.setShadowLayer(4f.dp, 0f, 1f.dp, 0x66000000)
        apps.take(lines).forEachIndexed { i, app ->
            val cy = top + row * (i + .5f)
            spots += android.graphics.RectF(0f, cy - row / 2, w, cy + row / 2) to app
            text(c, app.label, x, cy + size * .35f, size, color, Fonts.light, a, w - 2 * pad)
        }
        tp.clearShadowLayer()
    }

    private fun drawBoth(c: Canvas, w: Float, h: Float) {
        val lines = PinnedLayout.lines(h - 12f.dp, apps.size, 40f.dp)
        val row = (h - 12f.dp) / lines
        val size = min(30f.dp, row * .68f)
        val font = min(15f.sp, row * .48f)
        val pad = 12f.dp
        val gap = 9f.dp
        apps.take(lines).forEachIndexed { i, app ->
            val cy = 6f.dp + row * (i + .5f)
            spots += android.graphics.RectF(0f, cy - row / 2, w, cy + row / 2) to app
            val room = (w - 2 * pad - size - gap).coerceAtLeast(1f)
            tp.textSize = font; tp.typeface = face(Fonts.medium)
            val name = min(tp.measureText(app.label), room)
            // The icon stays next to its name: before it, or after it when everything is on the right
            val iconX = when (align) { "center" -> (w - size - gap - name) / 2; "right" -> w - pad - size; else -> pad }
            rf.set(iconX, cy - size/2, iconX + size, cy + size/2)
            L.model.icon(app.key)?.let { c.drawBitmap(it, null, rf, null) }
            if (align == "right") text(c, app.label, iconX - gap, cy + font*.34f, font, ink, Fonts.medium, Paint.Align.RIGHT, room)
            else text(c, app.label, iconX + size + gap, cy + font*.34f, font, ink, Fonts.medium, maxW = room)
        }
    }

    override fun onTap(x: Float, y: Float) {
        val app = spots.firstOrNull { it.first.contains(x, y) }?.second
        when {
            apps.isEmpty() -> L.openSettings("shortcuts")
            app != null && L.model.isVisible(app.key) -> L.launchApp(app, null)
        }
    }

    companion object {
        const val SHOW = "pinned_show"
        const val ALIGN = "pinned_align"
    }
}

@SuppressLint("ViewConstructor")
class IntentionWidget(L: Launcher) : WidgetView(L) {
    private val intention get() = L.prefs.sp.getString("home_intention", "").orEmpty()
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cy = h / 2
        val fs = min(16f.sp, h * .35f)
        glyph(c, Glyph.LEAF, 27f.dp, cy, min(22f.dp, h * .5f), ink)
        text(c, intention.ifBlank { "Set an intention" }, 48f.dp, cy + fs * .34f, fs, ink, Fonts.medium, maxW = (w - 63f.dp).coerceAtLeast(1f))
    }

    override fun onTap(x: Float, y: Float) {
        IosAlert.show(L, "Your intention", "Keep a short reminder on Home.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") {
                L.prefs.sp.edit().putString("home_intention", it.orEmpty().trim().take(120)).apply()
                WidgetRegistry.refreshAll()
            }
        ), input = intention, inputHint = "What matters today?")
    }
}

/** No message content. Only active counts from visible personal apps. */
@SuppressLint("ViewConstructor")
class ShelfWidget(L: Launcher) : WidgetView(L) {
    private val listener = { refresh() }
    private var apps = emptyList<AppInfo>()
    private var count = 0
    override fun onAttachedToWindow() { super.onAttachedToWindow(); BadgeStore.addListener(listener) }
    override fun onDetachedFromWindow() { BadgeStore.removeListener(listener); super.onDetachedFromWindow() }
    override fun refresh() {
        val locked = L.prefs.lockedApps
        apps = if (!BadgeStore.connected) emptyList() else L.model.visibleApps
            .filter { !it.isWork && it.key !in locked && BadgeStore.count(it.pkg) > 0 }
            .distinctBy { it.pkg }.sortedByDescending { BadgeStore.count(it.pkg) }
        invalidate()
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        count = minOf(apps.size, (w / 52f.dp).toInt().coerceIn(1, 6))
        if (count == 0) {
            val msg = if (BadgeStore.connected) "All caught up" else "Notification settings"
            glyph(c, Glyph.BELL, 26f.dp, h/2, min(20f.dp, h*.48f), ink)
            text(c, msg, 46f.dp, h/2 + 5f.dp, min(15f.sp, h*.35f), ink, Fonts.medium, maxW = w - 56f.dp)
            return
        }
        val cell = w/count
        val size = minOf(38f.dp, cell * .63f, h * .60f)
        apps.take(count).forEachIndexed { i, app ->
            val cx = cell * (i + .5f)
            rf.set(cx-size/2, h/2-size/2, cx+size/2, h/2+size/2)
            L.model.icon(app.key)?.let { c.drawBitmap(it, null, rf, null) }
            val r = min(10f.dp, h*.19f)
            val bx = cx + size*.35f
            val by = h/2 - size*.35f
            p.style = Paint.Style.FILL
            p.color = Palette.red
            c.drawCircle(bx, by, r, p)
            text(c, BadgeStore.count(app.pkg).coerceAtMost(99).toString(), bx, by + r*.36f, r, -1, Fonts.bold, Paint.Align.CENTER)
        }
    }

    override fun onTap(x: Float, y: Float) {
        if (!BadgeStore.connected) L.openSettings("badges")
        else if (count == 0) L.openNotificationCenter()
        else apps.getOrNull((x * count / width).toInt())?.takeIf { L.model.isVisible(it.key) }?.let { L.launchApp(it, null) }
    }
}

data class HomeAction(val id: String, val title: String, val glyph: Glyph) {
    companion object {
        val options = listOf(
            HomeAction("paylog", "Pay & Log", Glyph.QR), HomeAction("money", "Money", Glyph.LIST),
            HomeAction("spotlight", "Search", Glyph.SEARCH), HomeAction("camera", "Camera", Glyph.CAMERA),
            HomeAction("scanpay", "Scan & Pay", Glyph.QR), HomeAction("torch", "Torch", Glyph.FLASHLIGHT),
            HomeAction("focus", "Focus", Glyph.LEAF), HomeAction("voice", "Voice", Glyph.MIC),
            HomeAction("library", "Apps", Glyph.APPS), HomeAction("control", "Controls", Glyph.GRID),
            HomeAction("pie", "Favourites", Glyph.STAR), HomeAction("settings", "Settings", Glyph.GEAR)
        )
        fun get(sp: android.content.SharedPreferences, i: Int): HomeAction {
            val id = sp.getString("quick_action_$i", null)
            return options.firstOrNull { it.id == id } ?: options[i]
        }
    }
}

@SuppressLint("ViewConstructor")
class QuickActionsWidget(L: Launcher) : WidgetView(L) {
    private val columns get() = if (width >= 224.dp || width > 2*height) 4 else 2
    override fun menu() = listOf(MenuEntry("Choose actions", Glyph.EDIT) { L.openSettings("extras") })
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cw = w / columns
        val ch = h / (4 / columns)
        val label = ch > 55f.dp && cw > 48f.dp
        for (i in 0..3) {
            val action = HomeAction.get(L.prefs.sp, i)
            val cx = cw * (i % columns + .5f)
            val cy = ch * (i / columns + .5f)
            val fs = min(11.5f.sp, ch*.19f)
            val size = minOf(38f.dp, cw*.68f, ch*(if (label) .50f else .68f))
            val gy = if (label) cy - fs*.7f else cy
            p.style = Paint.Style.FILL
            p.color = (ink and 0x00FFFFFF) or 0x18000000
            c.drawCircle(cx, gy, size/2, p)
            glyph(c, action.glyph, cx, gy, size*.57f, ink)
            if (label) text(c, action.title, cx, gy + size/2 + fs*1.12f, fs, ink, Fonts.medium, Paint.Align.CENTER, cw - 4f.dp)
        }
    }
    override fun onTap(x: Float, y: Float) {
        val i = (x * columns / width).toInt().coerceIn(0, columns - 1) +
            (y * (4/columns) / height).toInt().coerceIn(0, 4/columns - 1) * columns
        L.performAction(HomeAction.get(L.prefs.sp, i).id)
    }
}

