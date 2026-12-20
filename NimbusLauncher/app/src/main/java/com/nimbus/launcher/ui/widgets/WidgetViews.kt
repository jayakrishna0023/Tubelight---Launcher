package com.nimbus.launcher.ui.widgets

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.haptic
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object WidgetRegistry {
    private val views: MutableSet<WidgetView> = Collections.newSetFromMap(WeakHashMap())
    fun add(v: WidgetView) { views.add(v) }
    fun remove(v: WidgetView) { views.remove(v) }
    fun refreshAll() { for (v in views.toList()) { v.applyLook(); v.refresh() } }
    fun trimAll() { for (v in views.toList()) v.trim() }

    fun create(L: Launcher, kind: String): WidgetView? = when (kind) {
        Widgets.CLOCK -> ClockWidget(L)
        Widgets.TIME -> TimeWidget(L)
        Widgets.CALENDAR -> CalendarWidget(L)
        Widgets.BATTERY -> BatteryWidget(L)
        Widgets.SYSTEM -> SystemWidget(L)
        Widgets.SUGGESTIONS -> SuggestionsWidget(L)
        Widgets.NOTES -> NotesWidget(L)
        Widgets.WEATHER -> WeatherWidget(L)
        Widgets.MUSIC -> MusicWidget(L)
        Widgets.DOTCLOCK -> DotClockWidget(L)
        Widgets.SCREENTIME -> ScreenTimeWidget(L)
        Widgets.SHORTCUTS -> ShortcutsWidget(L)
        Widgets.SMARTSTACK -> SmartStackWidget(L)
        Widgets.TOGGLES -> QuickTogglesWidget(L)
        Widgets.MODES -> ModesWidget(L)
        Widgets.PAY -> PayWidget(L)
        Widgets.SEARCH -> SearchWidget(L)
        Widgets.FOOD -> FoodWidget(L)
        Widgets.GLANCE -> GlanceWidget(L)
        Widgets.NOTIFS -> NotificationsWidget(L)
        Widgets.MAIL -> MailWidget(L)
        Widgets.SPACER -> SpacerWidget(L)
        Widgets.STYLECLOCK -> StyleClockWidget(L)
        Widgets.STOPWATCH -> StopwatchWidget(L)
        Widgets.WORLDCLOCK -> WorldClockWidget(L)
        Widgets.COUNTDOWN -> CountdownWidget(L)
        Widgets.GAME -> GameWidget(L)
        Widgets.CHECKLIST -> ChecklistWidget(L)
        Widgets.MONEY -> com.nimbus.launcher.money.MoneyWidget(L)
        "minimal_clock" -> MinimalClockWidget(L)
        "minimal_search" -> MinimalSearchWidget(L)
        Widgets.PINNED -> PinnedAppsWidget(L)
        Widgets.INTENTION -> IntentionWidget(L)
        Widgets.SHELF -> ShelfWidget(L)
        Widgets.ACTIONS -> QuickActionsWidget(L)
        Widgets.AGENDA -> AgendaWidget(L)
        Widgets.VINYL -> VinylWidget(L)
        Widgets.TIMER -> TimerWidget(L)
        Widgets.PHOTO -> PhotoWidget(L)
        Widgets.STORAGE -> StorageWidget(L)
        Widgets.DATECARD -> DateCardWidget(L)
        Widgets.DICE -> DiceWidget(L)
        Widgets.PAIRS -> PairsWidget(L)
        else -> null
    }
}

/** Base for Tubelight widgets: glass (or solid) rounded card drawn with Canvas — no view hierarchy. */
@SuppressLint("ViewConstructor")
abstract class WidgetView(protected val L: Launcher) : View(L) {
    var radius = 22f.dp
    private var outline = false
    private var tactile = false
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f.dp }

    internal fun applyLook() {
        val prefs = L.prefs.sp
        if (this !is SearchWidget) radius = prefs.getInt("widget_corner", 22).coerceIn(6, 32).toFloat().dp
        Fonts.choice = prefs.getString("widget_font", "default") ?: "default"
        outline = prefs.getBoolean("widget_outline", false)
        tactile = prefs.getBoolean("widget_haptic", false)
        invalidate()
    }

    protected fun face(base: android.graphics.Typeface) = Fonts.styled(base)
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    protected val rf = RectF()
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(L).scaledTouchSlop
    val isSmall get() = width < height * 1.45f
    /** One row high: Mini (2x1) or Slim (4x1). */
    val isSlim get() = height in 1 until 120.dp
    /** True for widgets drawn straight on the wallpaper (At a Glance). */
    open val plainBackground: Boolean get() = false

    /** Set when this widget is drawn as a card inside another widget (Smart Stack). */
    var host: View? = null

    /**
     * The widget's content is recorded into its own display list and only re-recorded when the widget
     * changes. Scrolling pages only moves the wallpaper behind the glass, so then just the glass is
     * redrawn and the content is replayed (the dot clock, Smart Stack etc. no longer redraw every frame).
     */
    private val contentNode = android.graphics.RenderNode("widget-content")
    private var contentDirty = true

    override fun invalidate() { contentDirty = true; super.invalidate(); host?.invalidate() }

    /** Redraws only the glass behind the content (the wallpaper moved under it). */
    fun invalidateBackdrop() { super.invalidate() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); contentDirty = true }

    /** Frees cached drawing when Android is short on memory. */
    open fun trim() { contentNode.discardDisplayList(); contentDirty = true }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); WidgetRegistry.add(this); Glass.register(this); applyLook(); refresh() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); WidgetRegistry.remove(this); Glass.unregister(this) }

    open fun refresh() = invalidate()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (!plainBackground) Glass.draw(canvas, this, 0f, 0f, w, h, radius, Glass.Kind.WIDGET)
        if (width <= 0 || height <= 0) return
        if (!plainBackground) Glass.shade(tp)
        if (!canvas.isHardwareAccelerated) drawContent(canvas, w, h)
        else {
            if (contentDirty || !contentNode.hasDisplayList() || contentNode.width != width || contentNode.height != height) {
                contentNode.setPosition(0, 0, width, height)
                val rc = contentNode.beginRecording(width, height)
                try { drawContent(rc, w, h) } finally { contentNode.endRecording() }
                contentDirty = false
            }
            canvas.drawRenderNode(contentNode)
        }
        if (outline && !plainBackground) {
            border.color = (Palette.accent and 0x00FFFFFF) or 0x99000000.toInt()
            val d = border.strokeWidth / 2
            canvas.drawRoundRect(d, d, w - d, h - d, radius - d, radius - d, border)
        }
    }

    abstract fun drawContent(c: Canvas, w: Float, h: Float)
    open fun onTap(x: Float, y: Float) {}

    /** Extra rows for this widget's long-press menu (shown above Resize and Remove). */
    open fun menu(): List<com.nimbus.launcher.ui.overlay.MenuEntry> = emptyList()

    protected val ink get() = Glass.widgetText
    protected val text2 get() = Glass.widgetText2
    /** The accent colour where it must stand out on the card. */
    protected val accentInk get() = Glass.accentOnCard

    protected fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, tf: android.graphics.Typeface = Fonts.regular, align: Paint.Align = Paint.Align.LEFT, maxW: Float = 0f) {
        tp.textSize = size; tp.color = Glass.onCard(color); tp.typeface = face(tf); tp.textAlign = align
        val str = if (maxW > 0) TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END).toString() else s
        c.drawText(str, x, y, tp)
    }

    protected fun glyph(c: Canvas, g: Glyph, cx: Float, cy: Float, size: Float, color: Int, stroke: Float = 2f) {
        c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(size / 24f, size / 24f)
        p.color = color; Glyphs.draw(c, g, p, stroke); c.restore()
    }

    protected fun ring(c: Canvas, cx: Float, cy: Float, r: Float, frac: Float, color: Int, stroke: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.strokeCap = Paint.Cap.ROUND
        p.color = (ink and 0x00FFFFFF) or 0x2E000000
        c.drawCircle(cx, cy, r, p)
        p.color = color
        rf.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rf, -90f, 360f * frac.coerceIn(0.005f, 1f), false, p)
        p.style = Paint.Style.FILL
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                if (!com.nimbus.launcher.util.Anim.reduceMotion) animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
            }
            MotionEvent.ACTION_UP -> {
                animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                if (abs(e.x - downX) < slop && abs(e.y - downY) < slop && !L.editMode) {
                    if (tactile) haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    onTap(e.x, e.y)
                }
            }
            MotionEvent.ACTION_CANCEL -> animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        return true
    }
}

class ClockWidget(L: Launcher) : WidgetView(L) {
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cal = Calendar.getInstance()
        val cx = w / 2f; val cy = h / 2f
        val r = min(w, h) / 2f - 9f.dp
        p.color = if (Palette.dark) 0xFF1C1C1E.toInt() else 0xF2FFFFFF.toInt()
        c.drawCircle(cx, cy, r, p)
        val ink = if (Palette.dark) Color.WHITE else Color.BLACK
        tp.textAlign = Paint.Align.CENTER; tp.typeface = Fonts.medium; tp.textSize = r * 0.2f; tp.color = ink
        for (i in 1..12) {
            val a = Math.toRadians(i * 30.0 - 90)
            val x = cx + cos(a).toFloat() * r * 0.76f
            val y = cy + sin(a).toFloat() * r * 0.76f - (tp.ascent() + tp.descent()) / 2
            c.drawText(i.toString(), x, y, tp)
        }
        val hr = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
        val mn = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
        p.strokeCap = Paint.Cap.ROUND
        p.style = Paint.Style.STROKE
        p.color = ink
        p.strokeWidth = r * 0.075f
        hand(c, cx, cy, hr * 30f, r * 0.48f)
        p.strokeWidth = r * 0.05f
        hand(c, cx, cy, mn * 6f, r * 0.72f)
        p.style = Paint.Style.FILL
        p.color = Palette.orange
        c.drawCircle(cx, cy, r * 0.055f, p)
    }

    private fun hand(c: Canvas, cx: Float, cy: Float, deg: Float, len: Float) {
        val a = Math.toRadians(deg - 90.0)
        c.drawLine(cx, cy, cx + cos(a).toFloat() * len, cy + sin(a).toFloat() * len, p)
    }

    override fun onTap(x: Float, y: Float) = L.openClockApp()
}

class TimeWidget(L: Launcher) : WidgetView(L) {
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 16f.dp
        val now = Calendar.getInstance()
        val day = DateFormat.format("EEEE, d MMMM", now).toString()
        val time = DateFormat.getTimeFormat(context).format(now.time)
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val greet = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Good night" }
        text(c, day.uppercase(Locale.getDefault()), pad, pad + 12f.dp, 12f.sp, Palette.red.takeIf { Glass.solidWidgets } ?: text2, Fonts.semibold, maxW = w - 2 * pad)
        text(c, time, pad - 2f.dp, h * 0.62f, min(h * 0.4f, 54f.sp), ink, Fonts.light)
        text(c, greet, pad, h - pad, 14f.sp, text2, Fonts.medium)
        // right column: battery + next alarm
        val b = SystemInfo.lastBattery
        val rx = w - pad
        if (b != null) text(c, "${b.level}%" + if (b.charging) " charging" else "", rx, h * 0.42f, 14f.sp, ink, Fonts.semibold, Paint.Align.RIGHT)
        val am = context.getSystemService(AlarmManager::class.java)
        val next = am.nextAlarmClock
        val alarm = if (next != null) "⏰ " + DateFormat.getTimeFormat(context).format(next.triggerTime) else "No alarms"
        text(c, alarm, rx, h * 0.42f + 20f.dp, 13f.sp, text2, Fonts.regular, Paint.Align.RIGHT)
    }

    override fun onTap(x: Float, y: Float) = L.openClockApp()
}

/**
 * Calendar: today's date, and on the Medium size your next events (like Kvaesitso's calendar
 * widget) once Calendar access is allowed, otherwise the month. Tap an event to open it.
 */
class CalendarWidget(L: Launcher) : WidgetView(L) {
    private class Ev(val title: String, val begin: Long, val allDay: Boolean, val color: Int, val id: Long)
    private var events: List<Ev> = emptyList()
    private var loadedAt = 0L
    private val eventRects = ArrayList<Pair<RectF, Long>>()

    private fun allowed() = L.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun refresh() {
        val now = System.currentTimeMillis()
        if (allowed() && now - loadedAt > 10 * 60_000L) {
            loadedAt = now
            Exec.bg.execute {
                val e = query()
                Exec.main.post { events = e; invalidate() }
            }
        }
        invalidate()
    }

    private fun query(): List<Ev> = try {
        val now = System.currentTimeMillis()
        val b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
        android.content.ContentUris.appendId(b, now - 3600_000L); android.content.ContentUris.appendId(b, now + 48 * 3600_000L)
        L.contentResolver.query(b.build(), arrayOf(android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
            android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY,
            android.provider.CalendarContract.Instances.DISPLAY_COLOR, android.provider.CalendarContract.Instances.EVENT_ID),
            null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            val out = ArrayList<Ev>()
            while (c.moveToNext() && out.size < 3) {
                if (c.getLong(2) < now) continue
                out += Ev(c.getString(0) ?: "Event", c.getLong(1), c.getInt(3) == 1, c.getInt(4), c.getLong(5))
            }
            out
        } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 15f.dp
        val now = Calendar.getInstance()
        val small = isSmall
        val leftW = if (small) w else w * 0.42f
        text(c, DateFormat.format("EEEE", now).toString().uppercase(Locale.getDefault()), pad, pad + 12f.dp, 12f.sp, Palette.red, Fonts.bold, maxW = leftW - 2 * pad)
        text(c, now.get(Calendar.DAY_OF_MONTH).toString(), pad - 2f.dp, pad + 12f.dp + min(h * 0.42f, 52f.sp), min(h * 0.42f, 52f.sp), ink, Fonts.light)
        eventRects.clear()
        if (small) {
            val next = events.firstOrNull()
            if (next != null) {
                p.color = if (next.color != 0) next.color or 0xFF000000.toInt() else Palette.red
                rf.set(pad, h - pad - 30f.dp, pad + 3f.dp, h - pad); c.drawRoundRect(rf, 2f.dp, 2f.dp, p)
                text(c, next.title, pad + 9f.dp, h - pad - 17f.dp, 12.5f.sp, ink, Fonts.semibold, maxW = w - 2 * pad - 9f.dp)
                text(c, whenText(next), pad + 9f.dp, h - pad - 1f.dp, 11.5f.sp, text2, maxW = w - 2 * pad - 9f.dp)
                eventRects += RectF(0f, h - pad - 40f.dp, w, h) to next.id
            } else text(c, DateFormat.format("MMMM yyyy", now).toString(), pad, h - pad, 13f.sp, text2, Fonts.medium, maxW = leftW - 2 * pad)
            return
        }
        text(c, DateFormat.format("MMMM yyyy", now).toString(), pad, h - pad, 13f.sp, text2, Fonts.medium, maxW = leftW - 2 * pad)
        if (events.isEmpty()) { drawMonth(c, leftW, pad, w - pad, h - pad, now); return }
        // Up next
        val x0 = leftW
        text(c, "UP NEXT", x0, pad + 12f.dp, 11f.sp, Palette.red, Fonts.bold)
        var y = pad + 24f.dp
        val rowH = (h - pad - y) / 3f
        for (e in events) {
            p.color = if (e.color != 0) e.color or 0xFF000000.toInt() else Palette.red
            rf.set(x0, y + 4f.dp, x0 + 3f.dp, y + rowH - 6f.dp); c.drawRoundRect(rf, 2f.dp, 2f.dp, p)
            text(c, e.title, x0 + 9f.dp, y + rowH * 0.42f, 13f.sp, ink, Fonts.semibold, maxW = w - pad - x0 - 9f.dp)
            text(c, whenText(e), x0 + 9f.dp, y + rowH * 0.42f + 15f.dp, 11.5f.sp, text2, maxW = w - pad - x0 - 9f.dp)
            eventRects += RectF(x0 - 6f.dp, y, w, y + rowH) to e.id
            y += rowH
        }
    }

    private fun whenText(e: Ev): String {
        val day = Calendar.getInstance().apply { timeInMillis = e.begin }
        val today = Calendar.getInstance()
        val d = when {
            day.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Today"
            day.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) + 1 -> "Tomorrow"
            else -> DateFormat.format("EEE", day).toString()
        }
        return if (e.allDay) "$d · All day" else "$d · " + DateFormat.getTimeFormat(L).format(java.util.Date(e.begin))
    }

    private fun drawMonth(c: Canvas, l: Float, t: Float, r: Float, b: Float, now: Calendar) {
        val cal = now.clone() as Calendar
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val firstDow = (cal.get(Calendar.DAY_OF_WEEK) - cal.firstDayOfWeek + 7) % 7
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val cw = (r - l) / 7f
        val rows = (firstDow + days + 6) / 7
        val ch = (b - t) / (rows + 1)
        val names = arrayOf("S", "M", "T", "W", "T", "F", "S")
        for (i in 0 until 7) {
            val dow = (cal.firstDayOfWeek - 1 + i) % 7
            text(c, names[dow], l + cw * i + cw / 2, t + ch * 0.7f, 10f.sp, text2, Fonts.semibold, Paint.Align.CENTER)
        }
        val today = now.get(Calendar.DAY_OF_MONTH)
        for (d in 1..days) {
            val idx = firstDow + d - 1
            val x = l + cw * (idx % 7) + cw / 2
            val y = t + ch * (idx / 7 + 1) + ch * 0.7f
            if (d == today) { p.color = Palette.red; c.drawCircle(x, y - 4f.sp, min(cw, ch) * 0.46f, p) }
            text(c, d.toString(), x, y, 10.5f.sp, if (d == today) Color.WHITE else ink, if (d == today) Fonts.bold else Fonts.regular, Paint.Align.CENTER)
        }
    }

    override fun onTap(x: Float, y: Float) {
        val id = eventRects.firstOrNull { it.first.contains(x, y) }?.second
        if (id != null && L.safeStart(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id)))) return
        L.openCalendarApp()
    }
}

class BatteryWidget(L: Launcher) : WidgetView(L) {
    override fun refresh() { if (SystemInfo.lastBattery == null) SystemInfo.battery(context); invalidate() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val b = SystemInfo.lastBattery ?: return
        val color = when { b.level <= 20 && !b.charging -> Palette.red; b.charging -> Palette.green; else -> Palette.green }
        if (isSmall) {
            val r = min(w, h) * 0.28f
            val cx = w / 2; val cy = h * 0.43f
            ring(c, cx, cy, r, b.level / 100f, color, 6.5f.dp)
            glyph(c, if (b.charging) Glyph.BOLT else Glyph.PHONE, cx, cy, r * 0.9f, ink, 2.2f)
            text(c, "${b.level}%", cx, h - 15f.dp, 20f.sp, ink, Fonts.semibold, Paint.Align.CENTER)
        } else {
            val r = h * 0.3f
            val cx = 16f.dp + r + 6f.dp; val cy = h / 2
            ring(c, cx, cy, r, b.level / 100f, color, 7f.dp)
            glyph(c, if (b.charging) Glyph.BOLT else Glyph.PHONE, cx, cy, r * 0.85f, ink, 2.2f)
            val x = cx + r + 22f.dp
            text(c, "${b.level}%", x, h * 0.36f, 26f.sp, ink, Fonts.semibold)
            text(c, if (b.charging) "Charging · ${b.plugged}" else "On battery", x, h * 0.36f + 22f.dp, 13f.sp, text2, Fonts.medium, maxW = w - x - 12f.dp)
            text(c, String.format(Locale.US, "%.1f°C · Health %s", b.tempC, b.health), x, h * 0.36f + 40f.dp, 13f.sp, text2, maxW = w - x - 12f.dp)
        }
    }

    override fun onTap(x: Float, y: Float) = L.openDeviceCare()
}

class SystemWidget(L: Launcher) : WidgetView(L) {
    private var mem: SystemInfo.Mem? = null
    private var storage: SystemInfo.Storage? = null
    private var boostRect = RectF()
    private var busy = false

    override fun refresh() {
        Exec.bg.execute {
            val m = SystemInfo.memory(L)
            val s = SystemInfo.storage()
            Exec.main.post { mem = m; storage = s; invalidate() }
        }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val m = mem ?: return
        val s = storage ?: return
        val pad = 14f.dp
        if (isSmall) {
            val r = min(w, h) * 0.2f
            ring(c, w * 0.3f, h * 0.36f, r, m.usedFraction, Palette.blue, 5.5f.dp)
            ring(c, w * 0.7f, h * 0.36f, r, s.usedFraction, Palette.purple, 5.5f.dp)
            text(c, "${(m.usedFraction * 100).toInt()}%", w * 0.3f, h * 0.36f + 5f.sp, 13f.sp, ink, Fonts.semibold, Paint.Align.CENTER)
            text(c, "${(s.usedFraction * 100).toInt()}%", w * 0.7f, h * 0.36f + 5f.sp, 13f.sp, ink, Fonts.semibold, Paint.Align.CENTER)
            text(c, "RAM", w * 0.3f, h * 0.36f + r + 18f.dp, 11f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            text(c, "Storage", w * 0.7f, h * 0.36f + r + 18f.dp, 11f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            text(c, "Device Care", w / 2, h - pad, 12f.sp, Palette.green, Fonts.semibold, Paint.Align.CENTER)
            boostRect.set(0f, 0f, w, h)
        } else {
            val r = h * 0.22f
            val cy = h * 0.42f
            ring(c, pad + r + 4f.dp, cy, r, m.usedFraction, Palette.blue, 6f.dp)
            ring(c, pad + 3 * r + 22f.dp, cy, r, s.usedFraction, Palette.purple, 6f.dp)
            glyph(c, Glyph.CHIP, pad + r + 4f.dp, cy, r * 0.8f, ink)
            glyph(c, Glyph.STORAGE, pad + 3 * r + 22f.dp, cy, r * 0.8f, ink)
            text(c, "RAM ${(m.usedFraction * 100).toInt()}%", pad + r + 4f.dp, h - pad - 4f.dp, 12f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            text(c, "Storage ${(s.usedFraction * 100).toInt()}%", pad + 3 * r + 22f.dp, h - pad - 4f.dp, 12f.sp, text2, Fonts.medium, Paint.Align.CENTER)
            val x = pad + 4 * r + 40f.dp
            text(c, SystemInfo.formatBytes(m.avail) + " free", x, h * 0.3f, 16f.sp, ink, Fonts.semibold, maxW = w - x - pad)
            text(c, SystemInfo.formatBytes(s.free) + " storage left", x, h * 0.3f + 19f.dp, 12f.sp, text2, maxW = w - x - pad)
            boostRect.set(x, h - pad - 32f.dp, w - pad, h - pad)
            p.color = Palette.green
            c.drawRoundRect(boostRect, 16f.dp, 16f.dp, p)
            text(c, "Details", boostRect.centerX(), boostRect.centerY() + 5f.sp, 14f.sp, Color.WHITE, Fonts.semibold, Paint.Align.CENTER)
        }
    }

    // Tapping never closes other apps any more (closing them made apps restart from the beginning);
    // RAM cleaning is only in Device Care, behind a clear button.
    override fun onTap(x: Float, y: Float) { L.openDeviceCare() }
}

class SuggestionsWidget(L: Launcher) : WidgetView(L) {
    private var apps: List<AppInfo> = emptyList()
    private val dst = RectF()
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun refresh() {
        apps = L.model.stats.top(L.model.visibleApps, 8)
        invalidate()
    }

    private fun cols() = 4
    private fun rows() = if (isSlim) 1 else if (height > width * 0.75f) 4 else 2

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cols = cols(); val rows = rows()
        val cw = w / cols; val ch = h / rows
        val icon = min(cw * 0.62f, ch * 0.62f)
        for (i in 0 until min(apps.size, cols * rows)) {
            val a = apps[i]
            val cx = cw * (i % cols) + cw / 2
            val top = ch * (i / cols) + (ch - icon - 16f.dp) / 2
            L.model.icon(a.key)?.let { b -> dst.set(cx - icon / 2, top, cx + icon / 2, top + icon); c.drawBitmap(b, null, dst, bp) }
            text(c, a.label, cx, top + icon + 13f.dp, 10.5f.sp, ink, Fonts.medium, Paint.Align.CENTER, cw - 6f.dp)
        }
    }

    override fun onTap(x: Float, y: Float) {
        val cols = cols(); val rows = rows()
        val i = (y / (height / rows.toFloat())).toInt() * cols + (x / (width / cols.toFloat())).toInt()
        apps.getOrNull(i)?.let { L.launchApp(it, null) }
    }
}

class NotesWidget(L: Launcher) : WidgetView(L) {
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 15f.dp
        glyph(c, Glyph.NOTE, pad + 9f.dp, pad + 8f.dp, 18f.dp, Palette.yellow)
        text(c, "Notes", pad + 24f.dp, pad + 14f.dp, 15f.sp, Palette.yellow, Fonts.bold)
        val note = L.prefs.notesText.ifBlank { "Tap to write a note…" }
        tp.textSize = 14f.sp; tp.color = if (L.prefs.notesText.isBlank()) text2 else ink; tp.typeface = Fonts.regular; tp.textAlign = Paint.Align.LEFT
        val width = (w - 2 * pad).toInt().coerceAtLeast(10)
        val layout = StaticLayout.Builder.obtain(note, 0, note.length, tp, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(((h - pad * 2 - 24f.dp) / (tp.textSize * 1.25f)).toInt().coerceAtLeast(1))
            .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.1f).build()
        c.save(); c.translate(pad, pad + 30f.dp); layout.draw(c); c.restore()
    }

    override fun onTap(x: Float, y: Float) = L.editNote()
}

/** Weather from Open-Meteo (free, no account). Only the city you type and its coordinates are sent. */
object WeatherStore {
    class Day(val name: String, val code: Int, val hi: Int, val lo: Int)
    class Data(val city: String, val temp: Int, val code: Int, val isDay: Boolean, val hi: Int, val lo: Int, val days: List<Day>, val time: Long)

    @Volatile var data: Data? = null
        private set
    @Volatile private var fetching = false

    fun restore(prefs: com.nimbus.launcher.util.Prefs) {
        if (data != null || prefs.weatherCache.isEmpty()) return
        data = try { parse(prefs.weatherCity, org.json.JSONObject(prefs.weatherCache)) } catch (e: Exception) { null }
    }

    fun refreshIfStale(prefs: com.nimbus.launcher.util.Prefs, force: Boolean = false, done: () -> Unit) {
        restore(prefs)
        if (prefs.weatherLat.isEmpty() || fetching) return
        val d = data
        if (!force && d != null && System.currentTimeMillis() - d.time < 30 * 60_000L) return
        fetching = true
        val lat = prefs.weatherLat; val lon = prefs.weatherLon; val city = prefs.weatherCity
        Exec.io.execute {
            try {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=5"
                val json = org.json.JSONObject(get(url))
                json.put("fetched", System.currentTimeMillis())
                val parsed = parse(city, json)
                prefs.weatherCache = json.toString()
                data = parsed
            } catch (_: Exception) {
            } finally {
                fetching = false
                Exec.main.post(done)
            }
        }
    }

    /** Weather for where you are: the city name comes from Android's geocoder, the forecast from Open-Meteo. */
    fun setLocation(ctx: android.content.Context, prefs: com.nimbus.launcher.util.Prefs, lat: Double, lon: Double, done: (Boolean) -> Unit) {
        Exec.io.execute {
            val name = try {
                @Suppress("DEPRECATION")
                android.location.Geocoder(ctx).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
            } catch (e: Exception) { null } ?: "My Location"
            prefs.weatherCity = name
            prefs.weatherLat = String.format(java.util.Locale.US, "%.4f", lat)
            prefs.weatherLon = String.format(java.util.Locale.US, "%.4f", lon)
            data = null
            Exec.main.post {
                done(true)
                refreshIfStale(prefs, true) { WidgetRegistry.refreshAll() }
            }
        }
    }

    fun setCity(prefs: com.nimbus.launcher.util.Prefs, name: String, done: (Boolean) -> Unit) {
        Exec.io.execute {
            val ok = try {
                val r = org.json.JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=" + android.net.Uri.encode(name)))
                val first = r.optJSONArray("results")?.optJSONObject(0)
                if (first == null) false else {
                    prefs.weatherCity = first.optString("name", name)
                    prefs.weatherLat = first.getDouble("latitude").toString()
                    prefs.weatherLon = first.getDouble("longitude").toString()
                    data = null
                    true
                }
            } catch (e: Exception) { false }
            Exec.main.post {
                done(ok)
                if (ok) refreshIfStale(prefs, true) { WidgetRegistry.refreshAll() }
            }
        }
    }

    private fun get(url: String): String {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "NimbusLauncher")
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    private fun parse(city: String, j: org.json.JSONObject): Data {
        val cur = j.getJSONObject("current")
        val daily = j.getJSONObject("daily")
        val times = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val maxs = daily.getJSONArray("temperature_2m_max")
        val mins = daily.getJSONArray("temperature_2m_min")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFmt = java.text.SimpleDateFormat("EEE", Locale.getDefault())
        val days = (0 until times.length()).map { i ->
            val name = if (i == 0) "Today" else try { dayFmt.format(fmt.parse(times.getString(i))!!) } catch (e: Exception) { "" }
            WeatherStore.Day(name, codes.optInt(i), Math.round(maxs.optDouble(i)).toInt(), Math.round(mins.optDouble(i)).toInt())
        }
        return Data(
            city, Math.round(cur.optDouble("temperature_2m")).toInt(), cur.optInt("weather_code"), cur.optInt("is_day", 1) == 1,
            days.firstOrNull()?.hi ?: 0, days.firstOrNull()?.lo ?: 0, days, j.optLong("fetched", 0L)
        )
    }

    fun describe(code: Int) = when (code) {
        0 -> "Clear"; 1 -> "Mostly Clear"; 2 -> "Partly Cloudy"; 3 -> "Cloudy"
        45, 48 -> "Fog"; 51, 53, 55 -> "Drizzle"; 56, 57 -> "Freezing Drizzle"
        61 -> "Light Rain"; 63 -> "Rain"; 65 -> "Heavy Rain"; 66, 67 -> "Freezing Rain"
        71, 73, 75, 77 -> "Snow"; 80, 81 -> "Showers"; 82 -> "Heavy Showers"; 85, 86 -> "Snow Showers"
        95 -> "Thunderstorm"; 96, 99 -> "Storm & Hail"; else -> "—"
    }

    fun glyph(code: Int, day: Boolean): Glyph = when (code) {
        0, 1 -> if (day) Glyph.SUN else Glyph.MOON
        2 -> if (day) Glyph.CLOUD_SUN else Glyph.CLOUD
        3 -> Glyph.CLOUD
        45, 48 -> Glyph.FOG
        in 51..67, in 80..82 -> Glyph.RAIN
        in 71..77, 85, 86 -> Glyph.SNOW
        in 95..99 -> Glyph.STORM
        else -> Glyph.CLOUD
    }

    fun glyphColor(g: Glyph): Int = when (g) {
        Glyph.SUN -> 0xFFFFD60A.toInt()
        Glyph.CLOUD_SUN -> 0xFFFFE27A.toInt()
        Glyph.STORM -> 0xFFFFD60A.toInt()
        else -> Color.WHITE
    }
}

class WeatherWidget(L: Launcher) : WidgetView(L) {
    private val sky = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun refresh() {
        WeatherStore.refreshIfStale(L.prefs) { invalidate() }
        invalidate()
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val d = WeatherStore.data
        val pad = 15f.dp
        // Sky tint like iOS Weather: blue by day, navy at night
        if (Glass.widgetLook == "glass") {
            val day = d?.isDay ?: true
            sky.shader = android.graphics.LinearGradient(0f, 0f, 0f, h,
                if (day) 0x664A90E2 else 0x66142850, if (day) 0x332E6FD8 else 0x330B1530, android.graphics.Shader.TileMode.CLAMP)
            rf.set(0f, 0f, w, h)
            c.drawRoundRect(rf, radius, radius, sky)
        }
        val white = if (Glass.widgetLook != "glass") ink else Color.WHITE
        val white2 = if (Glass.widgetLook != "glass") text2 else 0xCCFFFFFF.toInt()
        if (d == null) {
            glyph(c, Glyph.CLOUD_SUN, pad + 14f.dp, pad + 14f.dp, 28f.dp, 0xFFFFE27A.toInt())
            text(c, "Weather", pad, h * 0.62f, 18f.sp, white, Fonts.semibold)
            text(c, if (L.prefs.weatherCity.isEmpty()) "Hold to set your city" else "Loading ${L.prefs.weatherCity}…", pad, h * 0.62f + 20f.dp, 12.5f.sp, white2, maxW = w - 2 * pad)
            return
        }
        val leftW = if (isSmall) w else w * 0.42f
        text(c, d.city, pad, pad + 13f.dp, 14f.sp, white, Fonts.semibold, maxW = leftW - 2 * pad)
        text(c, "${d.temp}°", pad - 2f.dp, pad + 13f.dp + minOf(h * 0.34f, 46f.sp), minOf(h * 0.34f, 46f.sp), white, Fonts.light)
        val g = WeatherStore.glyph(d.code, d.isDay)
        glyph(c, g, pad + 9f.dp, h - pad - 22f.dp, 18f.dp, WeatherStore.glyphColor(g))
        text(c, WeatherStore.describe(d.code), pad + 22f.dp, h - pad - 18f.dp, 12.5f.sp, white, Fonts.semibold, maxW = leftW - 2 * pad - 22f.dp)
        text(c, "H:${d.hi}°  L:${d.lo}°", pad, h - pad, 12.5f.sp, white2, Fonts.medium, maxW = leftW - 2 * pad)
        if (!isSmall) {
            val days = d.days.drop(1).take(4)
            val x0 = leftW
            val cw = (w - x0 - pad) / days.size.coerceAtLeast(1)
            days.forEachIndexed { i, day ->
                val cx = x0 + cw * i + cw / 2
                text(c, day.name, cx, h * 0.3f, 12.5f.sp, white2, Fonts.semibold, Paint.Align.CENTER)
                val dg = WeatherStore.glyph(day.code, true)
                glyph(c, dg, cx, h * 0.5f, 22f.dp, WeatherStore.glyphColor(dg))
                text(c, "${day.hi}°", cx, h * 0.72f, 14f.sp, white, Fonts.semibold, Paint.Align.CENTER)
                text(c, "${day.lo}°", cx, h * 0.72f + 18f.dp, 12.5f.sp, white2, Fonts.regular, Paint.Align.CENTER)
            }
        }
    }

    override fun onTap(x: Float, y: Float) {
        if (L.prefs.weatherLat.isEmpty() && !L.hasWeatherApp()) L.askWeatherCity() else L.openWeather()
    }
}
/**
 * Now Playing widget (iOS Music style): artwork, title, live progress and controls.
 * Sizes: Mini 2x1, Slim 4x1, Small 2x2, Medium 4x2. When nothing plays it opens your music app
 * (Echo Music by default; Settings › Home Screen › Music App).
 */
class MusicWidget(L: Launcher) : WidgetView(L) {
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clipPath = android.graphics.Path()
    private val listener: () -> Unit = { Exec.main.post { invalidate() } }
    private val artRect = RectF()
    private val MA = com.nimbus.launcher.media.MusicApp

    override fun onAttachedToWindow() { super.onAttachedToWindow(); com.nimbus.launcher.media.NowPlaying.addListener(L, listener) }
    override fun onDetachedFromWindow() { com.nimbus.launcher.media.NowPlaying.removeListener(listener); super.onDetachedFromWindow() }

    private fun access(): Boolean = com.nimbus.launcher.BuildConfig.NOTIFICATIONS && SysActions.notificationAccessGranted(L)

    /** Slim (4x1) has room for previous / play / next; Mini (2x1) only for play. */
    private val wideSlim get() = width > 250.dp

    private fun appIcon(pkg: String?): android.graphics.Bitmap? =
        pkg?.let { p -> L.model.apps.firstOrNull { it.pkg == p && !it.isWork }?.let { L.model.icon(it.key) } }

    private fun drawArt(c: Canvas, tr: com.nimbus.launcher.media.NowPlaying.Track?, corner: Float) {
        c.save()
        clipPath.reset(); clipPath.addRoundRect(artRect, corner, corner, android.graphics.Path.Direction.CW)
        c.clipPath(clipPath)
        val icon = if (tr == null) appIcon(MA.pkg(L)) else null
        when {
            tr?.art != null -> c.drawBitmap(tr.art, null, artRect, bp)
            icon != null -> c.drawBitmap(icon, null, artRect, bp)
            else -> {
                p.shader = android.graphics.LinearGradient(artRect.left, artRect.top, artRect.right, artRect.bottom, 0xFFFF5E62.toInt(), 0xFFFF2D55.toInt(), android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(artRect, p); p.shader = null
                glyph(c, Glyph.MUSIC, artRect.centerX(), artRect.centerY(), artRect.width() * 0.5f, Color.WHITE, 2.4f)
            }
        }
        c.restore()
    }

    private fun texts(tr: com.nimbus.launcher.media.NowPlaying.Track?): Pair<String, String> {
        val title = tr?.title ?: if (!com.nimbus.launcher.BuildConfig.NOTIFICATIONS || !access()) MA.label(L) else "Not Playing"
        val sub = tr?.artist?.ifEmpty { null } ?: when {
            tr != null -> appName(tr.pkg)
            !com.nimbus.launcher.BuildConfig.NOTIFICATIONS -> "Needs Notch or Full"
            !access() -> "Tap to allow music access"
            else -> "Tap to open ${MA.label(L)}"
        }
        return title to sub
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val tr = com.nimbus.launcher.media.NowPlaying.track
        val white = ink
        val grey = text2
        val (title, sub) = texts(tr)
        if (isSlim) {
            drawSlim(c, w, h, tr, title, sub)
            if (tr?.playing == true && isShown) postInvalidateDelayed(1000)
            return
        }
        val pad = 15f.dp
        val art = if (isSmall) min(w * 0.46f, h * 0.46f) else h - 2 * pad - 30f.dp
        artRect.set(pad, pad, pad + art, pad + art)
        drawArt(c, tr, 12f.dp)
        if (isSmall) {
            text(c, title, pad, artRect.bottom + 22f.dp, 14.5f.sp, white, Fonts.semibold, maxW = w - 2 * pad)
            text(c, sub, pad, artRect.bottom + 40f.dp, 12.5f.sp, grey, maxW = w - 2 * pad)
            playButton(c, w - pad - 15f.dp, pad + 15f.dp, tr)
        } else {
            val tx = artRect.right + 14f.dp
            val tw = w - tx - pad
            text(c, (if (tr != null) appName(tr.pkg) else MA.label(L)).uppercase(Locale.getDefault()), tx, pad + 11f.dp, 10.5f.sp, grey, Fonts.semibold, maxW = tw)
            text(c, title, tx, pad + 34f.dp, 16f.sp, white, Fonts.semibold, maxW = tw)
            text(c, sub, tx, pad + 54f.dp, 13.5f.sp, grey, maxW = tw)
            val y = h - pad - 8f.dp
            progress(c, pad, w * 0.48f, y, tr)
            val on = if (tr != null) white else (white and 0x00FFFFFF) or 0x66000000
            glyph(c, Glyph.PREV, w * 0.62f, y, 22f.dp, on, 2.4f)
            glyph(c, if (tr?.playing == true) Glyph.PAUSE else Glyph.PLAY, w * 0.77f, y, 28f.dp, if (tr == null) white else on, 2.6f)
            glyph(c, Glyph.NEXT, w * 0.92f, y, 22f.dp, on, 2.4f)
        }
        if (tr?.playing == true && isShown) postInvalidateDelayed(1000)
    }

    /** Mini 2x1 and Slim 4x1: one row with artwork, title and controls. */
    private fun drawSlim(c: Canvas, w: Float, h: Float, tr: com.nimbus.launcher.media.NowPlaying.Track?, title: String, sub: String) {
        val mini = !wideSlim
        val pad = if (mini) 8f.dp else 10f.dp
        val art = h - 2 * pad
        artRect.set(pad, pad, pad + art, pad + art)
        drawArt(c, tr, if (mini) 9f.dp else 10f.dp)
        // Mini is only ~140 dp wide: no play button until something plays, shorter text
        val ctrlW = when { !mini -> 116f.dp; tr != null -> 32f.dp; else -> 0f }
        val tx = artRect.right + (if (mini) 8f.dp else 10f.dp)
        val tw = (w - tx - ctrlW - pad).coerceAtLeast(10f.dp)
        val t1 = if (mini && tr == null) MA.label(L) else title
        val t2 = if (mini && tr == null) (if (com.nimbus.launcher.BuildConfig.NOTIFICATIONS && !access()) "Allow access" else "Not playing") else sub
        text(c, t1, tx, h / 2 - 2f.dp, if (mini) 13f.sp else 14f.sp, ink, Fonts.semibold, maxW = tw)
        text(c, t2, tx, h / 2 + 14f.dp, if (mini) 11f.sp else 11.5f.sp, text2, maxW = tw)
        if (mini) {
            if (tr != null) {
                val cx = w - pad - 13f.dp; val cy = h / 2
                p.color = Glass.buttonFill
                c.drawCircle(cx, cy, 13f.dp, p)
                glyph(c, if (tr.playing) Glyph.PAUSE else Glyph.PLAY, cx, cy, 14f.dp, Glass.buttonInk, 2.6f)
            }
        } else {
            progress(c, tx, tx + tw, h - pad + 2f.dp, tr, thin = true)
            val on = if (tr != null) ink else (ink and 0x00FFFFFF) or 0x66000000
            val cy = h / 2
            glyph(c, Glyph.PREV, w - 98f.dp, cy, 20f.dp, on, 2.4f)
            glyph(c, if (tr?.playing == true) Glyph.PAUSE else Glyph.PLAY, w - 60f.dp, cy, 26f.dp, ink, 2.6f)
            glyph(c, Glyph.NEXT, w - 22f.dp, cy, 20f.dp, on, 2.4f)
        }
    }

    private fun progress(c: Canvas, l: Float, r: Float, y: Float, tr: com.nimbus.launcher.media.NowPlaying.Track?, thin: Boolean = false) {
        val dur = tr?.duration ?: 0L
        if (thin && dur <= 0L) return
        val frac = if (dur > 0) (tr!!.positionNow().toFloat() / dur).coerceIn(0f, 1f) else 0f
        val t = if (thin) 1.5f.dp else 2f.dp
        p.color = (ink and 0x00FFFFFF) or 0x40000000
        rf.set(l, y - t, r, y + t); c.drawRoundRect(rf, t, t, p)
        p.color = ink
        rf.set(l, y - t, l + (r - l) * frac, y + t); c.drawRoundRect(rf, t, t, p)
    }

    private fun playButton(c: Canvas, cx: Float, cy: Float, tr: com.nimbus.launcher.media.NowPlaying.Track?) {
        p.color = Glass.buttonFill
        c.drawCircle(cx, cy, 15f.dp, p)
        glyph(c, if (tr?.playing == true) Glyph.PAUSE else Glyph.PLAY, cx, cy, 16f.dp, Glass.buttonInk, 2.6f)
    }

    private val names = HashMap<String, String>()
    private fun appName(pkg: String) = names.getOrPut(pkg) {
        try { L.packageManager.getApplicationLabel(L.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { "" }
    }

    private fun openMusicApp() { if (!MA.open(L)) L.toast("No music app found") }

    override fun onTap(x: Float, y: Float) {
        val NP = com.nimbus.launcher.media.NowPlaying
        val tr = NP.track
        if (!com.nimbus.launcher.BuildConfig.NOTIFICATIONS) { openMusicApp(); return }
        if (!access()) { SysActions.openNotificationAccess(L); return }
        if (tr == null) { openMusicApp(); return }
        val w = width.toFloat(); val h = height.toFloat()
        when {
            isSlim && wideSlim -> when {
                x < w - 118f.dp -> NP.open(L)
                x < w - 80f.dp -> NP.previous()
                x < w - 40f.dp -> NP.playPause()
                else -> NP.next()
            }
            isSlim -> if (x > w - 46f.dp) NP.playPause() else NP.open(L)
            isSmall -> if (x > w - 50f.dp && y < 50f.dp) NP.playPause() else NP.open(L)
            y > h * 0.62f && x > w * 0.52f -> when {
                x < w * 0.7f -> NP.previous()
                x < w * 0.85f -> NP.playPause()
                else -> NP.next()
            }
            else -> NP.open(L)
        }
        haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
        Exec.main.postDelayed({ invalidate() }, 250)
    }
}

/** Nothing Phone-style dot-matrix clock. */
class DotClockWidget(L: Launcher) : WidgetView(L) {
    companion object {
        private val FONT = mapOf(
            '0' to intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110),
            '1' to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
            '2' to intArrayOf(0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b01000, 0b11111),
            '3' to intArrayOf(0b11111, 0b00010, 0b00100, 0b00010, 0b00001, 0b10001, 0b01110),
            '4' to intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010),
            '5' to intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110),
            '6' to intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110),
            '7' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000),
            '8' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110),
            '9' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100)
        )
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cal = Calendar.getInstance()
        val t = DateFormat.format(if (DateFormat.is24HourFormat(L)) "HH:mm" else "hh:mm", cal).toString()
        val cols = 25
        val pitch = min((w - 28f.dp) / cols, (h * 0.62f) / 7)
        val r = pitch * 0.36f
        val x0 = (w - pitch * cols) / 2 + pitch / 2
        val y0 = h * 0.12f + pitch / 2
        val off = (ink and 0x00FFFFFF) or 0x14000000
        var col = 0
        for (ch in t) {
            if (ch == ':') {
                for (row in 0 until 7) {
                    p.color = if (row == 2 || row == 4) ink else off
                    c.drawCircle(x0 + col * pitch, y0 + row * pitch, r, p)
                }
                col += 2
                continue
            }
            val g = FONT[ch] ?: continue
            for (row in 0 until 7) for (cx in 0 until 5) {
                val on = (g[row] shr (4 - cx)) and 1 == 1
                p.color = if (on) ink else off
                c.drawCircle(x0 + (col + cx) * pitch, y0 + row * pitch, r, p)
            }
            col += 6
        }
        // Nothing-style red dot and spaced date
        p.color = 0xFFD71921.toInt()
        c.drawCircle(w - 20f.dp, h - 20f.dp, 4f.dp, p)
        tp.letterSpacing = 0.18f
        text(c, DateFormat.format("EEE  d  MMM", cal).toString().uppercase(Locale.getDefault()), w / 2, h - 16f.dp, 12.5f.sp, text2, Fonts.semibold, Paint.Align.CENTER)
        tp.letterSpacing = 0f
    }

    override fun onTap(x: Float, y: Float) = L.openClockApp()
}

/** Digital Wellbeing: today's screen time and the apps it went to. */
class ScreenTimeWidget(L: Launcher) : WidgetView(L) {
    private class Usage(val total: Long, val top: List<Pair<String, Long>>, val at: Long)
    companion object {
        @Volatile private var cache: Usage? = null
        private val IGNORE = setOf("com.android.launcher", "com.android.systemui", "com.nimbus.launcher")
    }
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    override fun refresh() {
        val c = cache
        if (c != null && System.currentTimeMillis() - c.at < 60_000L) { invalidate(); return }
        if (!SysActions.usageAccessGranted(L)) { invalidate(); return }
        Exec.bg.execute {
            val u = try {
                val m = com.nimbus.launcher.util.UsageToday.today(L).filter { it.key !in IGNORE && it.value > 30_000 }
                Usage(m.values.sum(), m.entries.sortedByDescending { it.value }.take(4).map { it.key to it.value }, System.currentTimeMillis())
            } catch (e: Exception) { null }
            cache = u
            Exec.main.post { invalidate() }
        }
    }

    private fun fmt(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val pad = 15f.dp
        glyph(c, Glyph.HOURGLASS, pad + 8f.dp, pad + 8f.dp, 16f.dp, Palette.indigo)
        text(c, "Screen Time", pad + 22f.dp, pad + 13f.dp, 13f.sp, text2, Fonts.semibold)
        if (!SysActions.usageAccessGranted(L)) {
            text(c, "Tap to allow Usage access", pad, h * 0.58f, 16f.sp, ink, Fonts.semibold, maxW = w - 2 * pad)
            text(c, "Then your screen time shows here, like Digital Wellbeing", pad, h * 0.58f + 20f.dp, 12f.sp, text2, maxW = w - 2 * pad)
            return
        }
        val u = cache ?: return
        text(c, fmt(u.total), pad, pad + 48f.dp, 28f.sp, ink, Fonts.bold)
        val maxV = (u.top.firstOrNull()?.second ?: 1L).coerceAtLeast(1L)
        if (isSmall) {
            val s = 26f.dp
            u.top.take(3).forEachIndexed { i, pair ->
                iconOf(pair.first)?.let { b -> dst.set(pad + i * (s + 8f.dp), h - pad - s, pad + i * (s + 8f.dp) + s, h - pad); c.drawBitmap(b, null, dst, bp) }
            }
        } else {
            val colors = intArrayOf(Palette.blue, Palette.orange, Palette.green, Palette.purple)
            val x0 = w * 0.42f
            val rowH = (h - 2 * pad) / 4f
            u.top.take(4).forEachIndexed { i, pair ->
                val y = pad + rowH * i + rowH / 2
                iconOf(pair.first)?.let { b -> dst.set(x0, y - 10f.dp, x0 + 20f.dp, y + 10f.dp); c.drawBitmap(b, null, dst, bp) }
                val bx = x0 + 28f.dp
                val bw = (w - pad - bx - 46f.dp) * (pair.second.toFloat() / maxV)
                p.color = colors[i]
                rf.set(bx, y - 4f.dp, bx + bw.coerceAtLeast(6f.dp), y + 4f.dp); c.drawRoundRect(rf, 4f.dp, 4f.dp, p)
                text(c, fmt(pair.second), w - pad, y + 4f.sp, 11.5f.sp, text2, Fonts.medium, Paint.Align.RIGHT)
            }
            text(c, "today", pad, pad + 66f.dp, 12.5f.sp, text2)
        }
    }

    private fun iconOf(pkg: String) = L.model.apps.firstOrNull { it.pkg == pkg && !it.isWork }?.let { L.model.icon(it.key) }

    override fun onTap(x: Float, y: Float) {
        if (!SysActions.usageAccessGranted(L)) SysActions.requestUsageAccess(L) else L.openDigitalWellbeing()
    }
}

/** Nothing-style shortcuts: round app buttons (choose them in Settings, Home Screen, Shortcut Apps). */
class ShortcutsWidget(L: Launcher) : WidgetView(L) {
    private var apps: List<AppInfo> = emptyList()
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    override fun refresh() { apps = ShortcutApps.resolve(L, 8); invalidate() }

    private fun rows() = if (isSlim || height <= width * 0.4f) 1 else 2
    private fun cols() = if (isSmall || (isSlim && width < 250.dp)) 2 else 4

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val cols = cols(); val rows = rows()
        val cw = w / cols; val ch = h / rows
        val d = min(cw, ch) * 0.62f
        for (i in 0 until min(apps.size, cols * rows)) {
            val cx = cw * (i % cols) + cw / 2
            val cy = ch * (i / cols) + ch / 2 - 6f.dp
            p.color = (ink and 0x00FFFFFF) or 0x1F000000
            c.drawCircle(cx, cy, d / 2, p)
            L.model.icon(apps[i].key)?.let { b -> val s = d * 0.62f; dst.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2); c.drawBitmap(b, null, dst, bp) }
            text(c, apps[i].label, cx, cy + d / 2 + 13f.dp, 10.5f.sp, text2, Fonts.medium, Paint.Align.CENTER, cw - 6f.dp)
        }
    }

    override fun onTap(x: Float, y: Float) {
        val cols = cols(); val rows = rows()
        val i = (y / (height / rows.toFloat())).toInt() * cols + (x / (width / cols.toFloat())).toInt()
        apps.getOrNull(i)?.let { L.launchApp(it, null) }
    }
}

/** The apps shown by the Shortcuts widget: chosen in Settings, or sensible defaults. */
object ShortcutApps {
    private val DEFAULTS = listOf("com.whatsapp", "com.instagram.android", "com.android.chrome", "com.google.android.youtube",
        "com.snapchat.android", "com.google.android.apps.maps", "com.spotify.music", "com.google.android.apps.photos",
        "com.google.android.gm", "org.telegram.messenger", "com.phonepe.app", "com.google.android.apps.nbu.paisa.user")

    fun resolve(L: Launcher, n: Int): List<AppInfo> {
        val chosen = L.prefs.shortcutApps.split(',').filter { it.isNotBlank() }.mapNotNull { L.model.app(it) }
        if (chosen.isNotEmpty()) return chosen.take(n)
        val visible = L.model.visibleApps
        val byPkg = visible.filter { !it.isWork }.associateBy { it.pkg }
        val picked = DEFAULTS.mapNotNull { byPkg[it] }.toMutableList()
        if (picked.size < n) picked += L.model.stats.top(visible, n).filter { it !in picked }
        return picked.take(n)
    }
}
