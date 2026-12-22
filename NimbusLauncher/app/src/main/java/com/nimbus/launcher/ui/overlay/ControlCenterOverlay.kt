package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.service.BadgeService
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.hapticTick
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/** iOS-style Control Center. Toggles that Android forbids third-party apps from flipping open the system panel instead. */
@SuppressLint("ViewConstructor")
class ControlCenterOverlay(L: Launcher) : Overlay(L) {
    private val grid = Grid(L)
    private val header = Header(L)
    private val cam = L.getSystemService(CameraManager::class.java)
    private val audio = L.getSystemService(AudioManager::class.java)
    private val nm = L.getSystemService(NotificationManager::class.java)
    private var torchId: String? = null
    private var torchOn = false
    private var media: MediaController? = null
    private val tiles = ArrayList<Tile>()

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) { torchOn = enabled; refreshTiles() }
        }
    }
    private val mediaCb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refreshTiles()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refreshTiles()
    }

    init {
        setBackgroundColor(0x40000000)
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, 64.dp).apply { topMargin = L.insetTop + 8.dp })
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = L.insetTop + 76.dp })
        torchId = try {
            cam.cameraIdList.firstOrNull {
                val ch = cam.getCameraCharacteristics(it)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (e: Exception) { null }
        buildTiles()
        setOnClickListener { dismiss() }
    }

    private fun buildTiles() {
        val ctx = context
        fun add(t: Tile, c: Int, r: Int, sx: Int = 1, sy: Int = 1) { t.col = c; t.row = r; t.sx = sx; t.sy = sy; tiles += t; grid.addView(t) }
        add(Connectivity(ctx), 0, 0, 2, 2)
        add(Media(ctx), 2, 0, 2, 2)
        add(Toggle(ctx, Glyph.ROTATE, "Rotation Lock", { rotationLocked() }, { toggleRotation() }, Palette.red), 0, 2)
        add(Toggle(ctx, Glyph.MOON, "Do Not Disturb", { nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL }, { toggleDnd() }, Palette.indigo), 1, 2)
        add(Slider(ctx, Glyph.SUN, { brightness() }, { setBrightness(it) }), 2, 2, 1, 2)
        add(Slider(ctx, Glyph.SPEAKER, { volume() }, { setVolume(it) }), 3, 2, 1, 2)
        add(Toggle(ctx, Glyph.MIRROR, "Screen Mirroring", { false }, { open(Intent(Settings.ACTION_CAST_SETTINGS)) }, Palette.blue), 0, 3, 2, 1)
        add(Toggle(ctx, Glyph.FLASHLIGHT, "Flashlight", { torchOn }, { toggleTorch() }, Palette.blue), 0, 4)
        add(Toggle(ctx, Glyph.TIMER, "Timer", { false }, {
            if (!ctx.safeStart(Intent(AlarmClock.ACTION_SHOW_TIMERS))) open(Intent(AlarmClock.ACTION_SET_TIMER))
            else dismiss(false)
        }, Palette.orange), 1, 4)
        add(Toggle(ctx, Glyph.CALC, "Calculator", { false }, {
            open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
        }, Palette.orange), 2, 4)
        add(Toggle(ctx, Glyph.CAMERA, "Camera", { false }, { open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }, Palette.gray), 3, 4)
        add(Toggle(ctx, Glyph.HEART, "Device Care", { false }, { L.openDeviceCare(); dismiss(false) }, Palette.green), 0, 5)
        add(Toggle(ctx, Glyph.SCREENSHOT, "Screenshot", { false }, { screenshot() }, Palette.gray), 1, 5)
        add(Toggle(ctx, Glyph.LEAF, "Battery Saver", { batterySaver() }, { open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }, Palette.yellow), 2, 5)
        add(Toggle(ctx, Glyph.BELL, "Notifications", { false }, {
            dismiss(false)
            Exec.main.postDelayed({ if (!SysActions.expandNotifications(L)) L.promptGestureService() }, 200)
        }, Palette.red), 3, 5)
        add(Network(ctx), 0, 6, 4, 1)
    }

    private fun open(i: Intent) {
        if (!context.safeStart(i)) context.toast("Not available on this phone")
        else dismiss(false)
    }

    fun refreshTiles() { tiles.forEach { it.invalidate() }; header.invalidate() }

    // ------------------------------------------------------------- state helpers

    private fun rotationLocked() = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0

    private fun toggleRotation() {
        if (!SysActions.canWriteSettings(context)) { askWrite("rotation lock"); return }
        Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationLocked()) 1 else 0)
        refreshTiles()
    }

    private fun toggleDnd() {
        if (!SysActions.dndAccess(context)) {
            IosAlert.show(L, "Allow Do Not Disturb access", "Android needs you to allow Tubelight to change Do Not Disturb. Find Tubelight Launcher in the list and turn it on.",
                listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestDndAccess(L) }))
            return
        }
        val on = nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        refreshTiles()
    }

    private fun toggleTorch() {
        val id = torchId ?: run { context.toast("No flashlight found"); return }
        try { cam.setTorchMode(id, !torchOn); torchOn = !torchOn } catch (e: Exception) { context.toast("Flashlight is busy") }
        refreshTiles()
    }

    private fun batterySaver() = (context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode

    private val maxBrightness: Int by lazy {
        val id = android.content.res.Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        if (id != 0) try { android.content.res.Resources.getSystem().getInteger(id) } catch (e: Exception) { 255 } else 255
    }

    private fun brightness(): Float {
        val b = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        return (b.toFloat() / maxBrightness).coerceIn(0f, 1f).pow(1f / 2.2f)
    }

    private fun setBrightness(v: Float): Boolean {
        if (!SysActions.canWriteSettings(context)) { askWrite("brightness"); return false }
        val cr = context.contentResolver
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (v.pow(2.2f) * maxBrightness).toInt().coerceIn(1, maxBrightness))
        return true
    }

    private fun volume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun setVolume(v: Float): Boolean {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max + 0.5f).toInt(), 0) } catch (_: Exception) {}
        return true
    }

    private fun askWrite(what: String) {
        IosAlert.show(L, "Allow Tubelight to change $what", "Turn on “Modify system settings” for Tubelight Launcher, then come back.",
            listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestWriteSettings(L) }))
    }

    private fun boost() {
        context.toast("Cleaning memory…")
        val pkgs = L.model.apps.map { it.pkg }.toSet()
        Exec.bg.execute {
            val freed = SysActions.boost(L, pkgs)
            Exec.main.post {
                val mem = SystemInfo.memory(L)
                context.toast("Freed ${SystemInfo.formatBytes(freed)} · ${SystemInfo.formatBytes(mem.avail)} available")
            }
        }
    }

    private fun screenshot() {
        dismiss(false)
        Exec.main.postDelayed({ if (!SysActions.screenshot()) L.promptGestureService() }, 450)
    }

    private fun wifiOn() = try { context.getSystemService(WifiManager::class.java).isWifiEnabled } catch (e: Exception) { false }
    private fun btOn() = try { context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true } catch (e: Exception) { false }
    private fun airplaneOn() = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    private fun cellularOn(): Boolean = try {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true }
    } catch (e: Exception) { false }

    private fun loadMedia() {
        media?.unregisterCallback(mediaCb)
        media = try {
            val msm = context.getSystemService(MediaSessionManager::class.java)
            val list = msm.getActiveSessions(ComponentName(context, BadgeService::class.java))
            list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        } catch (e: Exception) { null }
        media?.registerCallback(mediaCb, Exec.main)
    }

    override fun animateIn() {
        loadMedia()
        try { cam.registerTorchCallback(torchCb, Exec.main) } catch (_: Exception) {}
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(200)).start()
        grid.translationY = -50f.dp; grid.scaleX = 0.92f; grid.scaleY = 0.92f; grid.pivotY = 0f
        grid.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(Anim.d(340)).setInterpolator(Anim.spring).start()
    }

    override fun animateOut(end: () -> Unit) {
        grid.animate().translationY(-40f.dp).scaleX(0.94f).scaleY(0.94f).setDuration(Anim.d(200)).start()
        animate().alpha(0f).setDuration(Anim.d(210)).withEndAction(end).start()
    }

    override fun onClosed() {
        media?.unregisterCallback(mediaCb)
        try { cam.unregisterTorchCallback(torchCb) } catch (_: Exception) {}
    }

    // Swipe up anywhere closes Control Center
    private var downY = 0f
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> downY = ev.y
            MotionEvent.ACTION_MOVE -> if (downY - ev.y > 48.dp && !grid.sliding) { dismiss(); return true }
        }
        return false
    }

    // ------------------------------------------------------------- layout

    private inner class Grid(ctx: Context) : ViewGroup(ctx) {
        var sliding = false
        private val gap = 14.dp
        private val margin = 22.dp
        private fun unit(w: Int) = (w - 2 * margin - 3 * gap) / 4
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val u = unit(w)
            var rows = 0
            for (t in tiles) {
                rows = maxOf(rows, t.row + t.sy)
                t.measure(MeasureSpec.makeMeasureSpec(t.sx * u + (t.sx - 1) * gap, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(t.sy * u + (t.sy - 1) * gap, MeasureSpec.EXACTLY))
            }
            setMeasuredDimension(w, rows * u + (rows - 1) * gap)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val u = unit(width)
            for (tile in tiles) {
                val x = margin + tile.col * (u + gap)
                val y = tile.row * (u + gap)
                tile.layout(x, y, x + tile.measuredWidth, y + tile.measuredHeight)
            }
        }
    }

    private inner class Header(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val b = SystemInfo.lastBattery ?: SystemInfo.battery(context)
            p.color = Color.WHITE
            p.typeface = Fonts.bold
            p.textSize = 30f.sp
            p.textAlign = Paint.Align.LEFT
            canvas.drawText(SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()), 24f.dp, 34f.dp, p)
            p.typeface = Fonts.medium
            p.textSize = 15f.sp
            p.color = 0xCCFFFFFF.toInt()
            canvas.drawText(SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date()), 24f.dp, 56f.dp, p)
            p.textAlign = Paint.Align.RIGHT
            p.textSize = 17f.sp
            p.typeface = Fonts.semibold
            p.color = Color.WHITE
            canvas.drawText("${b.level}%" + if (b.charging) " ⚡" else "", width - 24f.dp, 34f.dp, p)
            p.textSize = 13f.sp
            p.typeface = Fonts.regular
            p.color = 0xCCFFFFFF.toInt()
            canvas.drawText(if (SystemInfo.isNarzo50Pro()) "realme narzo 50 Pro 5G" else android.os.Build.MODEL, width - 24f.dp, 56f.dp, p)
        }
    }

    // ------------------------------------------------------------- tiles

    private abstract inner class Tile(ctx: Context) : View(ctx) {
        var col = 0; var row = 0; var sx = 1; var sy = 1
        protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        protected val rf = RectF()
        protected val radius get() = minOf(width, height) * 0.3f
        protected fun glass(canvas: Canvas, fillOverride: Int? = null) {
            if (fillOverride != null) {
                paint.color = fillOverride
                rf.set(0f, 0f, width.toFloat(), height.toFloat())
                canvas.drawRoundRect(rf, radius, radius, paint)
                Glass.drawRim(canvas, 0f, 0f, width.toFloat(), height.toFloat(), radius)
            } else {
                Glass.draw(canvas, this, 0f, 0f, width.toFloat(), height.toFloat(), radius, Glass.Kind.PANEL)
            }
        }
        protected fun glyph(canvas: Canvas, g: Glyph, cx: Float, cy: Float, size: Float, color: Int, stroke: Float = 2.2f) {
            canvas.save()
            canvas.translate(cx - size / 2, cy - size / 2)
            canvas.scale(size / 24f, size / 24f)
            paint.color = color
            Glyphs.draw(canvas, g, paint, stroke)
            canvas.restore()
        }
    }

    private inner class Toggle(
        ctx: Context, val g: Glyph, val label: String, val isOn: () -> Boolean, val onTap: () -> Unit, val onColor: Int
    ) : Tile(ctx) {
        private var pressed = false
        override fun onDraw(canvas: Canvas) {
            val on = isOn()
            glass(canvas, if (on) Color.WHITE else null)
            if (pressed) { paint.color = 0x26000000; canvas.drawRoundRect(rf.apply { set(0f, 0f, width.toFloat(), height.toFloat()) }, radius, radius, paint) }
            val gc = if (on) onColor else Color.WHITE
            if (sx >= 2) {
                val s = height * 0.36f
                glyph(canvas, g, height * 0.5f, height / 2f, s, gc)
                paint.color = if (on) Color.BLACK else Color.WHITE
                paint.textSize = 14f.sp
                paint.typeface = Fonts.semibold
                paint.textAlign = Paint.Align.LEFT
                val avail = width - height * 0.9f - 8f.dp
                if (paint.measureText(label) > avail) paint.textSize = 12f.sp
                val text = TextUtils.ellipsize(label, android.text.TextPaint(paint), width - height * 0.9f - 8f.dp, TextUtils.TruncateAt.END).toString()
                canvas.drawText(text, height * 0.9f, height / 2f - (paint.ascent() + paint.descent()) / 2, paint)
            } else {
                glyph(canvas, g, width / 2f, height / 2f, width * 0.36f, gc)
            }
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { pressed = true; invalidate(); animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start() }
                MotionEvent.ACTION_UP -> {
                    pressed = false; invalidate(); animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                    hapticTick(); onTap(); invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { pressed = false; invalidate(); animate().scaleX(1f).scaleY(1f).setDuration(160).start() }
            }
            return true
        }
    }

    private inner class Slider(ctx: Context, val g: Glyph, val get: () -> Float, val set: (Float) -> Boolean) : Tile(ctx) {
        private var value = -1f
        override fun onDraw(canvas: Canvas) {
            if (value < 0f) value = get()
            val w = width.toFloat(); val h = height.toFloat()
            val r = w * 0.32f
            rf.set(0f, 0f, w, h)
            Glass.draw(canvas, this, 0f, 0f, w, h, r, Glass.Kind.PANEL)
            canvas.save()
            val clip = android.graphics.Path().apply { addRoundRect(rf, r, r, android.graphics.Path.Direction.CW) }
            canvas.clipPath(clip)
            paint.color = Color.WHITE
            canvas.drawRect(0f, h * (1f - value), w, h, paint)
            canvas.restore()
            glyph(canvas, g, w / 2, h - w * 0.42f, w * 0.34f, if (value > 0.18f) 0xFF3A3A3C.toInt() else Color.WHITE)
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { grid.sliding = true; parent?.requestDisallowInterceptTouchEvent(true); update(e.y) }
                MotionEvent.ACTION_MOVE -> update(e.y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { grid.sliding = false; value = get(); invalidate() }
            }
            return true
        }
        private fun update(y: Float) {
            val v = (1f - y / height).coerceIn(0f, 1f)
            if (set(v)) { value = v; invalidate() } else grid.sliding = false
        }
    }

    private inner class Connectivity(ctx: Context) : Tile(ctx) {
        private val items = listOf(
            Triple(Glyph.PLANE, { airplaneOn() }, Palette.orange),
            Triple(Glyph.CELL, { cellularOn() }, Palette.green),
            Triple(Glyph.WIFI, { wifiOn() }, Palette.blue),
            Triple(Glyph.BLUETOOTH, { btOn() }, Palette.blue)
        )
        override fun onDraw(canvas: Canvas) {
            glass(canvas)
            val cw = width / 2f; val ch = height / 2f
            val rad = minOf(cw, ch) * 0.34f
            items.forEachIndexed { i, (g, on, color) ->
                val cx = cw * (i % 2) + cw / 2
                val cy = ch * (i / 2) + ch / 2
                val active = on()
                paint.color = if (active) color else 0x40FFFFFF
                canvas.drawCircle(cx, cy, rad, paint)
                glyph(canvas, g, cx, cy, rad * 1.0f, Color.WHITE)
            }
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                val i = (if (e.x > width / 2f) 1 else 0) + (if (e.y > height / 2f) 2 else 0)
                hapticTick()
                when (i) {
                    0 -> open(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                    1 -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                    2 -> open(Intent(Settings.Panel.ACTION_WIFI))
                    3 -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }
            return true
        }
    }

    private inner class Media(ctx: Context) : Tile(ctx) {
        override fun onDraw(canvas: Canvas) {
            glass(canvas)
            val m = media
            val md = m?.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: if (BadgeStore_connected()) "Not Playing" else "Now Playing"
            val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: if (m != null) appLabel(m.packageName) else if (!com.nimbus.launcher.BuildConfig.NOTIFICATIONS) "Needs Notch or Full" else if (BadgeStore_connected()) "" else "Tap to allow access"
            val pad = 16f.dp
            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.WHITE
            paint.typeface = Fonts.semibold
            paint.textSize = 15f.sp
            val tp = android.text.TextPaint(paint)
            canvas.drawText(TextUtils.ellipsize(title, tp, width - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, pad + 16f.dp, paint)
            paint.typeface = Fonts.regular
            paint.textSize = 13f.sp
            paint.color = 0xB3FFFFFF.toInt()
            canvas.drawText(TextUtils.ellipsize(artist, android.text.TextPaint(paint), width - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, pad + 36f.dp, paint)
            val playing = m?.playbackState?.state == PlaybackState.STATE_PLAYING
            val cy = height - pad - 18f.dp
            val s = 26f.dp
            glyph(canvas, Glyph.PREV, width * 0.2f, cy, s * 0.85f, if (m != null) Color.WHITE else 0x66FFFFFF)
            glyph(canvas, if (playing) Glyph.PAUSE else Glyph.PLAY, width * 0.5f, cy, s, if (m != null) Color.WHITE else 0x66FFFFFF)
            glyph(canvas, Glyph.NEXT, width * 0.8f, cy, s * 0.85f, if (m != null) Color.WHITE else 0x66FFFFFF)
        }
        private fun appLabel(pkg: String): String = try {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) { pkg }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_UP) return true
            val m = media
            if (m == null) {
                if (!com.nimbus.launcher.BuildConfig.NOTIFICATIONS) { dismiss(false); L.openSettings("badges"); return true }
                if (!BadgeStore_connected()) SysActions.openNotificationAccess(L) else loadMedia()
                invalidate(); return true
            }
            val tc = m.transportControls
            hapticTick()
            if (e.y > height * 0.55f) {
                when {
                    e.x < width * 0.35f -> tc.skipToPrevious()
                    e.x > width * 0.65f -> tc.skipToNext()
                    else -> if (m.playbackState?.state == PlaybackState.STATE_PLAYING) tc.pause() else tc.play()
                }
            } else {
                m.sessionActivity?.let { L.withAppLock(m.packageName) { try { it.send() } catch (_: Exception) {} ; dismiss(false) } }
            }
            postDelayed({ invalidate() }, 300)
            return true
        }
    }

    /** Live network card: connection type, signal quality, link speed and real-time ↓/↑ throughput. */
    private inner class Network(ctx: Context) : Tile(ctx) {
        private var lastRx = android.net.TrafficStats.getTotalRxBytes()
        private var lastTx = android.net.TrafficStats.getTotalTxBytes()
        private var lastT = android.os.SystemClock.elapsedRealtime()
        private var down = 0L
        private var up = 0L
        private val ticker = object : Runnable {
            override fun run() { sample(); invalidate(); postDelayed(this, 1000) }
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(ticker, 1000) }
        override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

        private fun sample() {
            val rx = android.net.TrafficStats.getTotalRxBytes(); val tx = android.net.TrafficStats.getTotalTxBytes()
            val now = android.os.SystemClock.elapsedRealtime()
            val dt = (now - lastT).coerceAtLeast(1)
            if (rx >= lastRx) down = (rx - lastRx) * 1000 / dt
            if (tx >= lastTx) up = (tx - lastTx) * 1000 / dt
            lastRx = rx; lastTx = tx; lastT = now
        }

        private fun speed(b: Long): String = when {
            b >= 1_000_000 -> "%.1f MB/s".format(b / 1_000_000f)
            b >= 1_000 -> "${b / 1_000} KB/s"
            else -> "$b B/s"
        }

        override fun onDraw(canvas: Canvas) {
            glass(canvas)
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = try { cm.getNetworkCapabilities(cm.activeNetwork) } catch (e: Exception) { null }
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val cell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val type = when { caps == null -> "Offline"; wifi -> "Wi‑Fi"; cell -> "Mobile Data"; vpn -> "VPN"; else -> "Connected" }
            val sig = caps?.signalStrength ?: Int.MIN_VALUE
            val quality = when {
                sig == Int.MIN_VALUE -> null
                sig > -55 -> "Excellent"; sig > -67 -> "Good"; sig > -78 -> "Fair"; else -> "Weak"
            }
            val link = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }?.let { if (it >= 1000) "${it / 1000} Mbps" else "$it Kbps" }
            val sub = listOfNotNull(if (caps != null && !online) "No internet" else quality, link?.let { "est. $it" }).joinToString(" · ").ifEmpty { if (caps == null) "Tap to connect" else "Online" }

            val h = height.toFloat()
            val r = h * 0.3f
            val cx = 16f.dp + r
            paint.color = when { wifi -> Palette.blue; cell -> Palette.green; caps == null -> 0x40FFFFFF; else -> Palette.indigo }
            canvas.drawCircle(cx, h / 2, r, paint)
            glyph(canvas, if (cell && !wifi) Glyph.CELL else Glyph.WIFI, cx, h / 2, r * 1.05f, Color.WHITE)
            val tx = cx + r + 12f.dp
            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.WHITE; paint.typeface = Fonts.semibold; paint.textSize = 15f.sp
            canvas.drawText(type, tx, h / 2 - 3f.dp, paint)
            paint.typeface = Fonts.regular; paint.textSize = 12f.sp; paint.color = 0xB3FFFFFF.toInt()
            canvas.drawText(TextUtils.ellipsize(sub, android.text.TextPaint(paint), width * 0.42f, TextUtils.TruncateAt.END).toString(), tx, h / 2 + 15f.dp, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Fonts.semibold; paint.textSize = 13.5f.sp; paint.color = Color.WHITE
            canvas.drawText("↓ " + speed(down), width - 16f.dp, h / 2 - 3f.dp, paint)
            paint.typeface = Fonts.medium; paint.textSize = 12.5f.sp; paint.color = 0xB3FFFFFF.toInt()
            canvas.drawText("↑ " + speed(up), width - 16f.dp, h / 2 + 15f.dp, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) { hapticTick(); open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) }
            return true
        }
    }

    private fun BadgeStore_connected() = com.nimbus.launcher.model.BadgeStore.connected || SysActions.notificationAccessGranted(context)
}
