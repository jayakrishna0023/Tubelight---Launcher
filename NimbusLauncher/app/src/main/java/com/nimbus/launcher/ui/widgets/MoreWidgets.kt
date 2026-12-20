@file:Suppress("ViewConstructor")

package com.nimbus.launcher.ui.widgets

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.media.MusicApp
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.util.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** A widget made of a picture and a few lines of text. Lines are measured, so they never spill over whatever the font size. */
abstract class BlockWidget(L: Launcher) : WidgetView(L) {
    /** One line of text. [options]: the same thing said shorter and shorter; [min] = smallest size before it is cut with "…". */
    protected class Line(val options: List<String>, val size: Float, val color: Int, val tf: Typeface, val min: Float = size) {
        constructor(s: String, size: Float, color: Int, tf: Typeface, min: Float = size) : this(listOf(s), size, color, tf, min)
    }

    /** Second lines may shrink by a tenth, but not under 11 sp. */
    protected fun least(size: Float) = maxOf(size * .9f, min(size, 11f.sp))

    /** What a tap does where (filled while drawing). */
    protected val hits = ArrayList<Pair<RectF, () -> Unit>>()
    protected fun hit(cx: Float, cy: Float, half: Float, action: () -> Unit) { hits += RectF(cx - half, cy - half, cx + half, cy + half) to action }
    protected open fun onBackgroundTap() {}
    override fun onTap(x: Float, y: Float) { (hits.lastOrNull { it.first.contains(x, y) }?.second ?: ::onBackgroundTap)() }

    /** Draws [lines] as one block, centred on [cy] and never taller than [maxH] or wider than [room]. Returns its height. */
    protected fun block(c: Canvas, x: Float, cy: Float, room: Float, maxH: Float, lines: List<Line>, align: Paint.Align = Paint.Align.LEFT): Float {
        val shrink = min(1f, maxH / lines.sumOf { (it.size * 1.26f).toDouble() }.toFloat().coerceAtLeast(1f))
        val height = lines.sumOf { (it.size * 1.26f * shrink).toDouble() }.toFloat()
        var y = cy - height / 2f
        for (l in lines) {
            val (str, size) = fit(l, l.size * shrink, l.min * shrink, room)
            text(c, str, x, y + l.size * shrink * 0.97f, size, l.color, l.tf, align, room)
            y += l.size * shrink * 1.26f
        }
        return height
    }

    /** The longest wording that fits, at the largest size that fits. */
    private fun fit(l: Line, size: Float, smallest: Float, room: Float): Pair<String, Float> {
        tp.typeface = face(l.tf); tp.textSize = size
        l.options.firstOrNull { tp.measureText(it) <= room }?.let { return it to size }
        if (smallest < size) for (o in l.options) {
            val need = size * room / tp.measureText(o).coerceAtLeast(1f)
            if (need >= smallest) return o to need * 0.995f
        }
        return l.options.last() to smallest
    }
}

/** Timed appointments in visible calendars, including the one currently in progress. */
class AgendaWidget(L: Launcher) : BlockWidget(L) {
    private data class Event(val id: Long, val title: String, val start: Long, val end: Long)
    private var events: List<Event> = emptyList()
    private var checked = 0L
    private var reading = false
    private val badge = Path()
    private var badgeR = 0f
    private fun allowed() = L.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun refresh() {
        super.refresh()
        if (!allowed()) { checked = 0; events = emptyList(); return }
        val now = System.currentTimeMillis()
        if (reading || now - checked in 0..30_000L && (events.firstOrNull()?.end ?: Long.MAX_VALUE) > now) return
        reading = true
        Exec.io.execute {
            val next = runCatching {
                val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(uri, now)
                ContentUris.appendId(uri, now + 7 * 86_400_000L)
                val cols = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END)
                L.contentResolver.query(uri.build(), cols,
                    "allDay=0 AND visible=1 AND end>? AND (eventStatus IS NULL OR eventStatus!=2)", arrayOf(now.toString()), "begin ASC")?.use { rows ->
                    val out = ArrayList<Event>()
                    while (out.size < 3 && rows.moveToNext()) out += Event(rows.getLong(0), AgendaText.title(rows.getString(1)), rows.getLong(2), rows.getLong(3))
                    out
                }
            }.getOrNull().orEmpty()
            Exec.ui {
                reading = false
                if (allowed()) { events = next; checked = now }
                invalidate()
            }
        }
    }

    private fun whenOf(e: Event, now: Long) = AgendaText.at(now, e.start, e.end, java.time.ZoneId.systemDefault(),
        { DateFormat.getTimeFormat(L).format(Date(it)) }, { DateFormat.format("EEE", it).toString() })

    /** Round badge with a soft scalloped edge, like a wax seal. */
    private fun drawBadge(c: Canvas, cx: Float, cy: Float, r: Float) {
        if (badgeR != r) {
            badgeR = r
            badge.reset()
            for (i in 0 until 144) {
                val a = i * 2.0 * Math.PI / 144
                val d = r * (0.945f + 0.055f * cos(a * 12).toFloat())
                val x = d * sin(a).toFloat(); val y = -d * cos(a).toFloat()
                if (i == 0) badge.moveTo(x, y) else badge.lineTo(x, y)
            }
            badge.close()
        }
        val fill = accentInk
        p.style = Paint.Style.FILL; p.color = fill
        c.save(); c.translate(cx, cy); c.drawPath(badge, p); c.restore()
        glyph(c, Glyph.CALENDAR, cx, cy, r * 0.98f, Contrast.symbol(fill), 2f)
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        hits.clear()
        val now = System.currentTimeMillis()
        val list = events.filter { it.end > now }
        val bold = Fonts.semibold; val plain = Fonts.regular
        // Title and second line when there is no event to show
        val note: Pair<List<String>, List<String>>? = when {
            !allowed() -> listOf("See your next event", "Next event") to listOf("Tap to allow calendar access", "Tap to allow")
            list.isEmpty() && reading -> listOf("Checking calendar…", "Checking…") to listOf("Next 7 days")
            list.isEmpty() -> listOf("No upcoming events", "Nothing planned") to listOf("Next 7 days")
            else -> null
        }
        fun lines(e: Event, big: Float, small: Float, split: Boolean): List<Line> {
            val t = whenOf(e, now)
            val title = Line(e.title, big, ink, bold)
            tp.typeface = face(plain); tp.textSize = small
            return if (split && tp.measureText(t.full) > w - 24f.dp) listOf(title, Line(t.lead, small, text2, plain, least(small)), Line(t.at, small, text2, plain, least(small)))
            else listOf(title, Line(listOf(t.full, t.lead, t.at), small, text2, plain, least(small)))
        }
        fun noteLines(big: Float, small: Float) = listOf(Line(note!!.first, big, ink, bold, big * .88f), Line(note.second, small, text2, plain, least(small)))

        val small = isSmall && !isSlim
        val shown = if (note != null || small || isSlim) list.take(1) else list.take(3)
        if (small) {
            val pad = 12f.dp
            val r = min(w, h) * 0.155f
            drawBadge(c, pad + r, pad + r, r)
            if (list.size > 1) text(c, "+${list.size - 1} more", w - pad, pad + r + 4f.sp, 11.5f.sp, text2, Fonts.medium, Paint.Align.RIGHT, w - 2 * pad - 2 * r - 8f.dp)
            val top = pad + 2 * r + 6f.dp
            val ls = if (note != null) noteLines(15f.sp, 12.5f.sp) else lines(shown[0], 15f.sp, 12.5f.sp, true)
            block(c, pad, (top + h - pad) / 2f, w - 2 * pad, h - pad - top, ls)
        } else {
            val mini = w < 200f.dp
            val r = if (isSlim) min(h * (if (mini) 0.29f else 0.35f), 24f.dp) else min(h * 0.19f, 32f.dp)
            val pad = if (isSlim) (if (mini) 9f.dp else 12f.dp) else 17f.dp
            drawBadge(c, pad + r, h / 2f, r)
            val x = pad + 2 * r + if (mini) 8f.dp else if (isSlim) 12f.dp else 18f.dp
            val room = w - x - if (mini) 8f.dp else 14f.dp
            val (big, low) = when { mini -> 13.5f.sp to 11f.sp; isSlim -> 15.5f.sp to 12.5f.sp; shown.size > 1 -> 14.5f.sp to 12f.sp; else -> 17f.sp to 13.5f.sp }
            if (shown.size <= 1) block(c, x, h / 2f, room, h - 8f.dp, if (note != null) noteLines(big, low) else lines(shown[0], big, low, false))
            else {
                val edge = 10f.dp
                val row = (h - 2 * edge) / shown.size
                shown.forEachIndexed { i, e ->
                    block(c, x, edge + row * (i + .5f), room, row - 4f.dp, lines(e, big, low, false))
                    hits += RectF(0f, edge + row * i, w, edge + row * (i + 1)) to { open(e) }
                }
            }
        }
        contentDescription = note?.let { it.first[0] + ". " + it.second[0] } ?: shown.joinToString(". ") { it.title + ", " + whenOf(it, now).full }
    }

    private fun open(e: Event) {
        if (!L.safeStart(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)))) L.openCalendarApp()
    }

    override fun onBackgroundTap() {
        if (!allowed()) { L.requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 44); return }
        val e = events.firstOrNull { it.end > System.currentTimeMillis() }
        if (e == null) L.openCalendarApp() else open(e)
    }
}

/** What's playing, as a record that turns while the music does. */
class VinylWidget(L: Launcher) : BlockWidget(L) {
    private val listener: () -> Unit = { Exec.ui { invalidate() } }
    private val visibleArea = android.graphics.Rect()
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cover = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = android.graphics.Matrix()
    private var sheenFor = ""
    private var coverOf: android.graphics.Bitmap? = null
    private var angle = 0f
    private var last = 0L
    private var waiting = false
    private val tick = Runnable {
        waiting = false
        if (spinning()) {
            val now = SystemClock.uptimeMillis()
            // One turn in 7 seconds; a pause leaves the record where it stopped
            angle = (angle + min(now - last, 120L) * 360f / 7000f) % 360f
            last = now
            invalidate()
        }
    }

    private fun spinning() = NowPlaying.track?.playing == true && !Anim.reduceMotion && isShown && hasWindowFocus() && getGlobalVisibleRect(visibleArea)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NowPlaying.addListener(L, listener)
    }
    override fun onDetachedFromWindow() {
        removeCallbacks(tick); waiting = false
        NowPlaying.removeListener(listener)
        super.onDetachedFromWindow()
    }

    /** Also runs when only the wallpaper behind moved, so the record starts again when its page comes back. */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!waiting && spinning()) {
            if (SystemClock.uptimeMillis() - last > 200L) last = SystemClock.uptimeMillis()
            waiting = true
            postDelayed(tick, 40)
        }
    }

    private fun record(c: Canvas, cx: Float, cy: Float, r: Float, art: android.graphics.Bitmap?) {
        disc.style = Paint.Style.FILL
        disc.color = 0xFF111114.toInt(); c.drawCircle(cx, cy, r, disc)
        disc.style = Paint.Style.STROKE
        disc.strokeWidth = maxOf(1f, r * .008f)
        for (i in 0..15) {
            disc.color = if (i % 4 == 3) 0xFF050506.toInt() else 0xFF2B2B31.toInt()
            c.drawCircle(cx, cy, r * (.47f + i * .031f), disc)
        }
        // Light falls on the record from one side and stays put while it turns
        val key = "$cx $cy $r"
        if (sheenFor != key) {
            sheenFor = key
            val on = 0x4DFFFFFF; val off = 0x00FFFFFF
            sheen.shader = android.graphics.SweepGradient(cx, cy, intArrayOf(off, off, on, off, off, on, off, off),
                floatArrayOf(0f, .31f, .375f, .44f, .81f, .875f, .94f, 1f))
        }
        c.drawCircle(cx, cy, r * .985f, sheen)
        disc.strokeWidth = maxOf(1f, r * .012f); disc.color = 0x33FFFFFF
        c.drawCircle(cx, cy, r - disc.strokeWidth / 2, disc)
        disc.style = Paint.Style.FILL

        val lr = r * .42f
        val fill = accentInk
        c.save()
        c.rotate(angle, cx, cy)
        if (art != null) {
            if (coverOf !== art) { coverOf = art; cover.shader = android.graphics.BitmapShader(art, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) }
            val k = 2 * lr / min(art.width, art.height)
            matrix.setScale(k, k); matrix.postTranslate(cx - art.width * k / 2, cy - art.height * k / 2)
            cover.shader.setLocalMatrix(matrix)
            c.drawCircle(cx, cy, lr, cover)
        } else {
            coverOf = null; cover.shader = null
            val on = Contrast.symbol(fill)
            disc.color = fill; c.drawCircle(cx, cy, lr, disc)
            glyph(c, Glyph.MUSIC, cx, cy, lr * 1.02f, on)
            disc.color = on; c.drawCircle(cx, cy - lr * .78f, lr * .07f, disc)
        }
        c.restore()
        disc.color = 0xFF111114.toInt(); c.drawCircle(cx, cy, r * .045f, disc)
    }

    private fun playButton(c: Canvas, cx: Float, cy: Float, r: Float, playing: Boolean) {
        val fill = accentInk
        p.style = Paint.Style.FILL; p.color = fill
        c.drawCircle(cx, cy, r, p)
        glyph(c, if (playing) Glyph.PAUSE else Glyph.PLAY, cx, cy, r * .86f, Contrast.symbol(fill))
        hit(cx, cy, maxOf(r, 22f.dp)) { if (NowPlaying.track == null) choose() else { NowPlaying.playPause(); hapticTick() } }
    }

    private fun skip(c: Canvas, g: Glyph, cx: Float, cy: Float, action: () -> Unit) {
        glyph(c, g, cx, cy, 19f.dp, ink)
        hit(cx, cy, 22f.dp) { action(); hapticTick() }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        hits.clear()
        val tr = NowPlaying.track
        val playing = tr?.playing == true
        val title = tr?.title?.let { AgendaText.title(it) } ?: "Nothing playing"
        val sub = tr?.let { listOf(if (it.artist.isBlank()) "Now playing" else AgendaText.title(it.artist)) }
            ?: listOf("Tap play to choose an app", "Tap to choose an app", "Choose an app")
        fun lines(big: Float, low: Float) = listOf(Line(title, big, ink, Fonts.semibold), Line(sub, low, text2, Fonts.regular, least(low)))
        when {
            isSlim -> {
                val r = h / 2f - 5f.dp
                record(c, 7f.dp + r, h / 2f, r, tr?.art)
                val pr = min(h * .34f, 20f.dp)
                val skips = tr != null && w > 250f.dp
                val px = w - 12f.dp - pr - if (skips) 38f.dp else 0f
                if (skips) {
                    skip(c, Glyph.PREV, px - pr - 17f.dp, h / 2f) { NowPlaying.previous() }
                    skip(c, Glyph.NEXT, px + pr + 17f.dp, h / 2f) { NowPlaying.next() }
                }
                playButton(c, px, h / 2f, pr, playing)
                val x = 7f.dp + 2 * r + 10f.dp
                block(c, x, h / 2f, px - pr - (if (skips) 34f.dp else 0f) - 6f.dp - x, h - 6f.dp, lines(14.5f.sp, 12f.sp))
            }
            isSmall -> {
                val r = min(w * .33f, h * .30f)
                val cy = 10f.dp + r
                record(c, w / 2f, cy, r, tr?.art)
                val pr = min(18f.dp, w * .13f)
                playButton(c, min(w / 2f + r * .9f, w - pr - 7f.dp), cy + r * .74f, pr, playing)
                val top = cy + r + 4f.dp
                block(c, w / 2f, (top + h - 7f.dp) / 2f, w - 18f.dp, h - 7f.dp - top, lines(14f.sp, 12f.sp), Paint.Align.CENTER)
            }
            else -> {
                val r = min(h / 2f - 13f.dp, w * .235f)
                record(c, 14f.dp + r, h / 2f, r, tr?.art)
                val x = 14f.dp + 2 * r + 18f.dp
                val room = w - x - 14f.dp
                val pr = min(22f.dp, h * .16f)
                val gap = 10f.dp
                val ls = lines(16f.sp, 12.5f.sp)
                val maxH = h - 2 * 12f.dp - 2 * pr - gap
                val th = min(maxH, ls.sumOf { (it.size * 1.26f).toDouble() }.toFloat())
                val top = (h - th - gap - 2 * pr) / 2f
                block(c, x, top + th / 2f, room, maxH, ls)
                val by = top + th + gap + pr
                if (tr == null) playButton(c, x + pr, by, pr, false)
                else {
                    val slot = min(54f.dp, room / 3f)
                    skip(c, Glyph.PREV, x + slot * .5f, by) { NowPlaying.previous() }
                    skip(c, Glyph.NEXT, x + slot * 2.5f, by) { NowPlaying.next() }
                    playButton(c, x + slot * 1.5f, by, pr, playing)
                }
            }
        }
        contentDescription = "$title, ${sub[0]}"
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) invalidate()
    }

    override fun onBackgroundTap() { if (NowPlaying.track == null) choose() else NowPlaying.open(L) }

    private fun start(pkg: String) {
        val app = L.model.visibleApps.firstOrNull { it.pkg == pkg && !it.isWork }
        if (app != null) L.launchApp(app, this) else if (!MusicApp.open(L)) L.toast("No music app found")
    }

    /** Opens the music app you picked, or asks which one the first time. */
    private fun choose() {
        val ctx = L.applicationContext
        val picked = L.prefs.musicApp
        Exec.io.execute {
            val pm = ctx.packageManager
            val apps = runCatching {
                MusicApp.candidates(ctx).take(8).mapNotNull { pkg -> runCatching { pkg to pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull() }
            }.getOrDefault(emptyList())
            Exec.ui {
                when {
                    !isAttachedToWindow -> {}
                    picked.isNotEmpty() && apps.any { it.first == picked } -> start(picked)
                    apps.size == 1 -> start(apps[0].first)
                    apps.isEmpty() -> if (!MusicApp.open(L)) L.toast("No music app found")
                    else -> IosAlert.show(L, "Play music with", "Tubelight remembers it. Change it later in Settings › Music app.", apps.map { (pkg, name) ->
                        IosAlert.Button(name) { L.prefs.musicApp = pkg; MusicApp.invalidate(); start(pkg) }
                    } + IosAlert.Button("Cancel", IosAlert.CANCEL))
                }
            }
        }
    }

    override fun menu() = buildList {
        add(MenuEntry("Music app", Glyph.MUSIC) { L.openSettings("musicapp") })
        if (com.nimbus.launcher.BuildConfig.NOTIFICATIONS && !SysActions.notificationAccessGranted(L))
            add(MenuEntry("Show what's playing", Glyph.BELL) { SysActions.openNotificationAccess(L) })
    }
}

/** Use the system Clock for the actual alarm, even if the launcher is stopped. */
class TimerWidget(L: Launcher) : WidgetView(L) {
    private val minutes = listOf(5, 15, 25)
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val title = h > 87.dp
        if (title) text(c, "Timer", w / 2f, .26f * h, min(17f.sp, h * .15f), ink, Fonts.semibold, Paint.Align.CENTER)
        val r = min(w * .139f, h * (if (title) .23f else .38f))
        val cy = if (title) h * .62f else h * .5f
        minutes.forEachIndexed { index, n ->
            val cx = w * (index + .5f) / 3f
            p.color = accentInk.withAlpha(.21f)
            c.drawCircle(cx, cy, r, p)
            text(c, "${n}m", cx, cy + r * .2f, min(16f.sp, r * .62f), ink, Fonts.bold, Paint.Align.CENTER)
        }
        contentDescription = "Start a timer in Clock. 5, 15 or 25 minutes"
    }

    override fun onTap(x: Float, y: Float) {
        val n = minutes[(x / width * 3).toInt().coerceIn(0, 2)]
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, n * 60)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        if (!L.safeStart(intent)) L.openClockApp()
    }

    override fun menu() = listOf(MenuEntry("Open Clock", Glyph.CLOCK) { L.openClockApp() })
}

class StorageWidget(L: Launcher) : WidgetView(L) {
    private var storage: SystemInfo.Storage? = null
    private var memory: SystemInfo.Mem? = null
    private var reading = false

    override fun refresh() {
        super.refresh()
        if (reading) return
        reading = true
        Exec.io.execute {
            val disk = SystemInfo.storage()
            val mem = runCatching { SystemInfo.memory(L) }.getOrNull()
            Exec.ui { storage = disk; memory = mem; reading = false; invalidate() }
        }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val side = w > h * 1.7f && w >= 220f.dp
        val cw = if (side) w * .5f else w
        val ch = if (side) h else h * .5f
        val pad = min(14f.dp, maxOf(cw * .09f, 9f.dp))
        val size = minOf(14f.sp, ch * .26f, cw * .14f)
        fun stat(i: Int, label: String, bytes: Long?, usage: Float?, color: Int) {
            val x = pad + if (side) i * cw else 0f
            val y = if (side) 0f else i * ch
            val room = cw - pad * 2
            if (ch < 40f.dp) {
                // Smallest size: name and free space on one line
                val s = min(12.5f.sp, ch * .46f)
                val free = if (bytes == null) "—" else SystemInfo.formatBytes(bytes)
                text(c, free, x + room, y + ch * .56f, s, ink, Fonts.semibold, Paint.Align.RIGHT)
                val used = tp.measureText(free) + 6f.dp
                text(c, label, x, y + ch * .56f, s, text2, Fonts.medium, maxW = maxOf(1f, room - used))
                val b = y + ch * .70f
                p.color = ink.withAlpha(.13f)
                c.drawRoundRect(x, b, x + room, b + 3f.dp, 2f.dp, 2f.dp, p)
                p.color = color
                c.drawRoundRect(x, b, x + room * (usage ?: 0f).coerceIn(0f, 1f), b + 3f.dp, 2f.dp, 2f.dp, p)
                return
            }
            val detail = if (bytes == null) "—" else SystemInfo.formatBytes(bytes) + " free"
            text(c, label, x, y + ch * .31f, size, ink, Fonts.semibold, maxW = room)
            p.color = ink.withAlpha(.13f)
            c.drawRoundRect(x, y + ch * .44f, x + room, y + ch * .53f, 5f.dp, 5f.dp, p)
            p.color = color
            c.drawRoundRect(x, y + ch * .44f, x + room * (usage ?: 0f).coerceIn(0f, 1f), y + ch * .53f, 5f.dp, 5f.dp, p)
            text(c, detail, x, y + ch * .82f, size * .86f, text2, Fonts.medium, maxW = room)
        }
        stat(0, "Storage", storage?.free, storage?.usedFraction, Palette.blue)
        stat(1, "RAM", memory?.avail, memory?.usedFraction, Palette.green)
    }
    override fun onTap(x: Float, y: Float) = L.openDeviceCare()
}

class DateCardWidget(L: Launcher) : BlockWidget(L) {
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val day = LocalDate.now()
        val stacked = w < h * 1.5f
        val pad = if (isSlim) 9f.dp else w * .08f
        val r = if (stacked) min(w * .26f, h * .23f) else min(w * .16f, h * .38f)
        val sx = if (stacked) w / 2 else pad + r + if (isSlim) 0f else w * .03f
        val sy = if (stacked) h * .31f else h * .50f
        p.color = accentInk.withAlpha(.19f)
        c.drawCircle(sx, sy, r, p)
        text(c, day.dayOfMonth.toString(), sx, sy + r * .30f, r * .9f, ink, Fonts.heavy, Paint.Align.CENTER)
        val name = day.format(DateTimeFormatter.ofPattern("EEEE"))
        val month = day.format(DateTimeFormatter.ofPattern("MMM yyyy"))
        val big = if (isSlim) 16f.sp else 21f.sp
        val lines = listOf(Line(listOf(name, day.format(DateTimeFormatter.ofPattern("EEE"))), big, ink, Fonts.bold, big * .78f), Line(month, big * .78f, text2, Fonts.medium, 11f.sp))
        if (stacked) { val top = sy + r + 4f.dp; block(c, sx, (top + h - 8f.dp) / 2, w - 2 * pad, h - 8f.dp - top, lines, Paint.Align.CENTER) }
        else { val x = sx + r + if (isSlim) 9f.dp else 18f.dp; block(c, x, h / 2, w - pad - x, h - 8f.dp, lines) }
        contentDescription = "$name, ${day.dayOfMonth} $month"
    }
    override fun onTap(x: Float, y: Float) = L.openCalendarApp()
}

class DiceWidget(L: Launcher) : WidgetView(L) {
    private var number = 6
    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val size = min(w * .69f, h * .58f)
        val x = w / 2
        val y = h * .40f
        p.color = ink
        c.drawRoundRect(x - size / 2, y - size / 2, x + size / 2, y + size / 2, size * .20f, size * .20f, p)
        p.color = if (Contrast.luminance(ink) > 0.4) 0xFF252633.toInt() else Color.WHITE
        fun pip(dx: Int, dy: Int) = c.drawCircle(x + dx * size * .264f, y + dy * size * .264f, size * .075f, p)
        if (number % 2 == 1) pip(0, 0)
        if (number > 1) { pip(-1, -1); pip(1, 1) }
        if (number > 3) { pip(-1, 1); pip(1, -1) }
        if (number == 6) { pip(-1, 0); pip(1, 0) }
        text(c, "Tap to roll", x, h * .88f, min(16f.sp, size * .22f), ink, Fonts.semibold, Paint.Align.CENTER)
        contentDescription = "Rolled $number. Tap to roll again"
    }
    override fun onTap(x: Float, y: Float) {
        number = Random.nextInt(1, 7)
        invalidate()
        if (!Anim.reduceMotion) { rotation = -7f; animate().rotation(0f).setDuration(Anim.d(180)).start() }
    }
}

class PairsWidget(L: Launcher) : BlockWidget(L) {
    private val game = PairsGame()
    private val reveal = Runnable { game.conceal(); invalidate() }
    override fun onDetachedFromWindow() { removeCallbacks(reveal); game.conceal(); super.onDetachedFromWindow() }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        val size = min(w, h)
        val turns = if (game.turns == 1) "1 turn" else "${game.turns} turns"
        val label = if (game.finished) listOf("Matched in $turns · Replay", "${game.turns} turns · Replay", "Replay") else listOf("Pairs  ·  $turns", turns)
        block(c, w / 2, h * .135f, w * .90f, h * .19f, listOf(Line(label, min(15f.sp, size * .096f), ink, Fonts.semibold)), Paint.Align.CENTER)
        val symbols = listOf(Glyph.HEART, Glyph.BOLT, Glyph.MOON, Glyph.STAR)
        val colors = listOf(Palette.pink, Palette.orange, Palette.indigo, Palette.teal)
        val cw = w * .90f / 4
        val ch = h * .68f / 2
        for (i in 0..7) {
            val x = w * .05f + (i % 4 + .5f) * cw
            val y = h * .25f + (i / 4 + .5f) * ch
            val value = game.visible(i)
            p.style = Paint.Style.FILL
            p.color = if (value == null) ink.withAlpha(.14f) else colors[value].withAlpha(.25f)
            c.drawRoundRect(x - cw * .44f, y - ch * .44f, x + cw * .44f, y + ch * .44f, 9f.dp, 9f.dp, p)
            if (value == null) c.drawCircle(x, y, size * .021f, p)
            else glyph(c, symbols[value], x, y, min(cw, ch) * .58f, ink)
        }
    }

    override fun onTap(x: Float, y: Float) {
        if (game.finished) { game.reset(); invalidate(); return }
        val col = (x / width - .05f) / .225f
        val row = (y / height - .25f) / .34f
        if (col < 0 || col >= 4 || row < 0 || row >= 2) return
        game.flip(row.toInt() * 4 + col.toInt())
        if (game.mismatch) postDelayed(reveal, 750)
        invalidate()
    }

    override fun menu() = listOf(MenuEntry("Shuffle cards", Glyph.REFRESH) { removeCallbacks(reveal); game.reset(); invalidate() })
}

