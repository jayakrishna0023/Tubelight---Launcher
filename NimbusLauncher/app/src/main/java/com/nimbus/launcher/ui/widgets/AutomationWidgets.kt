package com.nimbus.launcher.ui.widgets

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.media.NowPlaying
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Modes
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.toast
import com.nimbus.launcher.util.haptic
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.min

/**
 * Smart Stack: several widgets in one place. It picks the card that fits the moment by itself
 * (music while something plays, battery while charging, weather in the morning, app suggestions in
 * the day, Screen Time in the evening). Swipe up or down to flip cards; your choice is kept for 30 min.
 * Cards are ordinary Tubelight widgets drawn by the stack, so there is no extra view or memory per card.
 */
@SuppressLint("ViewConstructor")
class SmartStackWidget(L: Launcher) : WidgetView(L) {
    companion object {
        val CARDS = arrayOf(Widgets.MUSIC, Widgets.WEATHER, Widgets.SUGGESTIONS, Widgets.FOOD, Widgets.SCREENTIME, Widgets.BATTERY, Widgets.CALENDAR)
        private const val HOLD = 30 * 60_000L
        @Volatile private var manualIndex = -1
        @Volatile private var manualUntil = 0L
    }

    private val cards = arrayOfNulls<WidgetView>(CARDS.size)
    private var index = -1
    private var from = -1
    private var progress = 1f
    private var dir = 1
    private var drag = 0f
    private var animator: ValueAnimator? = null
    private val clip = Path()
    private val touchSlop = ViewConfiguration.get(L).scaledTouchSlop
    private var sx = 0f
    private var sy = 0f
    private var dragging = false
    private var released = false
    private var vt: VelocityTracker? = null
    private val npListener: () -> Unit = { Exec.main.post { evaluate(isShown) } }
    private val modeListener: () -> Unit = { Exec.main.post { evaluate(isShown) } }

    private fun card(i: Int): WidgetView? {
        if (i !in cards.indices) return null
        cards[i]?.let { return it }
        val v = WidgetRegistry.create(L, CARDS[i]) ?: return null
        v.host = this
        v.radius = radius
        cards[i] = v
        if (width > 0) layoutCard(v)
        v.refresh()
        return v
    }

    private fun layoutCard(v: View) {
        v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        v.layout(0, 0, width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        for (v in cards) if (v != null) layoutCard(v)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NowPlaying.addListener(L, npListener)
        Modes.addListener(modeListener)
    }

    override fun onDetachedFromWindow() {
        NowPlaying.removeListener(npListener)
        Modes.removeListener(modeListener)
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    /** Keeps only the card on screen when memory is short (others are rebuilt when shown). */
    override fun trim() {
        super.trim()
        for (i in cards.indices) if (i != index && i != from) cards[i] = null
    }

    override fun refresh() {
        evaluate(isShown)
        if (index >= 0) card(index)?.refresh()
        invalidate()
    }

    /** The card that fits right now. */
    private fun autoIndex(): Int {
        val tr = NowPlaying.track
        if (tr?.playing == true) return CARDS.indexOf(Widgets.MUSIC)
        val b = SystemInfo.lastBattery
        if (b != null && ((b.charging && b.level < 100) || b.level <= 20)) return CARDS.indexOf(Widgets.BATTERY)
        val usage = SysActions.usageAccessGranted(L)
        if (Modes.current(L) == Modes.SLEEP) return CARDS.indexOf(if (usage) Widgets.SCREENTIME else Widgets.CALENDAR)
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (com.nimbus.launcher.model.FoodApps.isMealTime(h) && com.nimbus.launcher.model.FoodApps.apps(L).isNotEmpty()) return CARDS.indexOf(Widgets.FOOD)
        return CARDS.indexOf(when (h) {
            in 5..10 -> if (L.prefs.weatherLat.isNotEmpty()) Widgets.WEATHER else Widgets.CALENDAR
            in 11..17 -> Widgets.SUGGESTIONS
            else -> if (usage) Widgets.SCREENTIME else Widgets.SUGGESTIONS
        })
    }

    private fun evaluate(animate: Boolean) {
        if (dragging) return
        val manual = manualIndex >= 0 && System.currentTimeMillis() < manualUntil
        val target = if (manual) manualIndex else autoIndex()
        if (index < 0) { index = target; invalidate(); return }
        if (target != index && (from < 0 || progress >= 1f)) go(target, if (target > index) 1 else -1, 0f, animate)
    }

    private fun neighbor(d: Int) = (index + d + CARDS.size) % CARDS.size

    private fun go(target: Int, d: Int, start: Float, animate: Boolean) {
        animator?.cancel()
        from = index; index = target; dir = d; drag = 0f
        card(index)?.refresh()
        if (!animate || Anim.reduceMotion) { progress = 1f; from = -1; invalidate(); return }
        progress = start
        animator = ValueAnimator.ofFloat(start, 1f).apply {
            duration = Anim.d(((1f - start) * 460).toLong().coerceAtLeast(120))
            interpolator = Anim.ease
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { progress = 1f; from = -1; invalidate() }
            })
            start()
        }
    }

    private fun springBack() {
        animator?.cancel()
        val startDrag = drag
        animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = Anim.d(260); interpolator = Anim.ease
            addUpdateListener { drag = startDrag * (it.animatedValue as Float); invalidate() }
            start()
        }
    }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        if (index < 0) index = autoIndex()
        c.save()
        clip.reset(); rf.set(0f, 0f, w, h); clip.addRoundRect(rf, radius, radius, Path.Direction.CW)
        c.clipPath(clip)
        when {
            from >= 0 && progress < 1f -> {
                drawCard(c, from, -dir * h * progress, w, h)
                drawCard(c, index, dir * h * (1f - progress), w, h)
            }
            drag != 0f -> {
                drawCard(c, index, drag, w, h)
                if (drag < 0) drawCard(c, neighbor(1), drag + h, w, h) else drawCard(c, neighbor(-1), drag - h, w, h)
            }
            else -> drawCard(c, index, 0f, w, h)
        }
        c.restore()
        drawDots(c, w, h)
        // Keep the music card's progress bar moving while it's on screen
        if (from < 0 && CARDS[index] == Widgets.MUSIC && NowPlaying.track?.playing == true && isShown) postInvalidateDelayed(1000)
    }

    private fun drawCard(c: Canvas, i: Int, dy: Float, w: Float, h: Float) {
        if (dy >= h || dy <= -h) return
        val v = card(i) ?: return
        c.save(); c.translate(0f, dy); v.drawContent(c, w, h); c.restore()
    }

    private fun drawDots(c: Canvas, w: Float, h: Float) {
        val n = CARDS.size
        val gap = 7.5f.dp
        val x = w - 7.5f.dp
        val y0 = h / 2 - gap * (n - 1) / 2
        val active = if (from >= 0 && progress < 0.5f) from else index
        for (i in 0 until n) {
            p.color = if (i == active) ink else (ink and 0x00FFFFFF) or 0x40000000
            c.drawCircle(x, y0 + gap * i, if (i == active) 2.6f.dp else 2.1f.dp, p)
        }
    }

    private fun inDots(x: Float, y: Float): Boolean {
        val span = 7.5f.dp * (CARDS.size - 1)
        return x > width - 26f.dp && abs(y - height / 2f) < span / 2 + 14f.dp
    }

    private fun chooseManually(target: Int, d: Int, start: Float) {
        manualIndex = target
        manualUntil = System.currentTimeMillis() + HOLD
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        go(target, d, start, true)
    }

    override fun onTap(x: Float, y: Float) {
        if (inDots(x, y)) { chooseManually(neighbor(1), 1, 0f); return }
        card(index)?.onTap(x, y)
        Exec.main.postDelayed({ invalidate() }, 300)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sx = e.x; sy = e.y; dragging = false; released = false
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e)
                if (!L.editMode) parent?.requestDisallowInterceptTouchEvent(true)
                animate().scaleX(0.98f).scaleY(0.98f).setDuration(90).start()
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                val dx = e.x - sx; val dy = e.y - sy
                if (!dragging && !released) {
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                        // Sideways: let the Home Screen change pages
                        released = true
                        parent?.requestDisallowInterceptTouchEvent(false)
                        animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                    } else if (abs(dy) > touchSlop && from < 0) {
                        dragging = true; sy = e.y
                        animator?.cancel()
                    }
                }
                if (dragging) { drag = (e.y - sy).coerceIn(-height.toFloat(), height.toFloat()); invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                vt?.computeCurrentVelocity(1000)
                val vy = vt?.yVelocity ?: 0f
                if (dragging) finishDrag(vy)
                else if (!released && abs(e.x - sx) < touchSlop && abs(e.y - sy) < touchSlop && !L.editMode) onTap(e.x, e.y)
                vt?.recycle(); vt = null
            }
            MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                if (dragging) finishDrag(0f)
                vt?.recycle(); vt = null
            }
        }
        return true
    }

    private fun finishDrag(vy: Float) {
        dragging = false
        val h = height.toFloat().coerceAtLeast(1f)
        val fling = abs(vy) > 700f.dp && (vy < 0) == (drag < 0)
        if (drag != 0f && (abs(drag) > h * 0.22f || fling)) {
            val d = if (drag < 0) 1 else -1
            chooseManually(neighbor(d), d, (abs(drag) / h).coerceIn(0f, 0.95f))
        } else if (drag != 0f) springBack()
    }
}

/** Shared look for round, Nothing-style buttons laid out in a grid. */
@SuppressLint("ViewConstructor")
abstract class RoundButtonsWidget(L: Launcher) : WidgetView(L) {
    protected var pressed = -1
    private var dx0 = 0f
    private var dy0 = 0f
    private val touchSlop = ViewConfiguration.get(L).scaledTouchSlop

    protected open fun cols() = if (isSmall) 2 else 4
    protected open fun rows() = 2
    protected open fun area(w: Float, h: Float): FloatArray = floatArrayOf(0f, 0f, w, h)

    abstract fun count(): Int
    abstract fun isOn(i: Int): Boolean
    abstract fun glyphOf(i: Int): Glyph
    abstract fun labelOf(i: Int): String
    open fun onColor(i: Int): Int = ink
    abstract fun press(i: Int)

    protected val inverse get() = if (Color.luminance(ink) > 0.5f) 0xFF111111.toInt() else Color.WHITE

    protected fun drawButtons(c: Canvas, w: Float, h: Float) {
        val a = area(w, h)
        val cols = cols(); val rows = rows()
        val cw = (a[2] - a[0]) / cols; val ch = (a[3] - a[1]) / rows
        val d = min(min(cw * 0.7f, ch - 30f.dp), 54f.dp)
        for (i in 0 until min(count(), cols * rows)) {
            val cx = a[0] + cw * (i % cols) + cw / 2
            val cy = a[1] + ch * (i / cols) + ch / 2 - 7f.dp
            val on = isOn(i)
            val r = d / 2 * (if (i == pressed) 0.9f else 1f)
            p.color = if (on) onColor(i) else (ink and 0x00FFFFFF) or 0x1F000000
            c.drawCircle(cx, cy, r, p)
            val gc = if (on) (if (onColor(i) == ink) inverse else Color.WHITE) else ink
            glyph(c, glyphOf(i), cx, cy, d * 0.44f, gc, 2.2f)
            text(c, labelOf(i), cx, cy + d / 2 + 14f.dp, 10.5f.sp, text2, Fonts.medium, Paint.Align.CENTER, cw - 4f.dp)
        }
    }

    private fun hit(x: Float, y: Float): Int {
        val a = area(width.toFloat(), height.toFloat())
        if (x < a[0] || x > a[2] || y < a[1] || y > a[3]) return -1
        val cols = cols(); val rows = rows()
        val col = ((x - a[0]) / ((a[2] - a[0]) / cols)).toInt().coerceIn(0, cols - 1)
        val row = ((y - a[1]) / ((a[3] - a[1]) / rows)).toInt().coerceIn(0, rows - 1)
        return (row * cols + col).takeIf { it < count() } ?: -1
    }

    open fun onTapOutside(x: Float, y: Float) {}

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx0 = e.x; dy0 = e.y; pressed = if (L.editMode) -1 else hit(e.x, e.y); invalidate() }
            MotionEvent.ACTION_MOVE -> if (pressed >= 0 && (abs(e.x - dx0) > touchSlop || abs(e.y - dy0) > touchSlop)) { pressed = -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                val i = pressed
                pressed = -1
                if (!L.editMode && abs(e.x - dx0) < touchSlop && abs(e.y - dy0) < touchSlop) {
                    if (i >= 0) { haptic(HapticFeedbackConstants.VIRTUAL_KEY); press(i) } else onTapOutside(e.x, e.y)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }
}

/** Quick Toggles: Wi-Fi, Bluetooth, Internet, Torch, Do Not Disturb, Sound, Auto-rotate and Battery Saver. */
@SuppressLint("ViewConstructor")
class QuickTogglesWidget(L: Launcher) : RoundButtonsWidget(L) {
    private enum class T { WIFI, BT, DATA, TORCH, DND, RING, ROTATE, SAVER }
    private val small = listOf(T.TORCH, T.WIFI, T.DND, T.RING)
    private val medium = listOf(T.WIFI, T.BT, T.DATA, T.TORCH, T.DND, T.RING, T.ROTATE, T.SAVER)
    private fun list() = if (isSmall || isSlim) small else medium
    override fun rows() = if (isSlim) 1 else 2
    override fun cols() = if (isSmall || (isSlim && width < 250.dp)) 2 else 4

    private val cam = L.getSystemService(CameraManager::class.java)
    private val nm = L.getSystemService(NotificationManager::class.java)
    private val audio = L.getSystemService(AudioManager::class.java)
    private val power = L.getSystemService(PowerManager::class.java)
    private val wifi = L.applicationContext.getSystemService(WifiManager::class.java)
    private val conn = L.getSystemService(ConnectivityManager::class.java)
    private val bt: BluetoothAdapter? = try { L.getSystemService(BluetoothManager::class.java)?.adapter } catch (e: Exception) { null }
    private var torchId: String? = null
    private var torchOn = false
    private var listening = false
    // States are read from Android only when something changes, never while drawing
    private val on = BooleanArray(T.values().size)
    private var ringer = AudioManager.RINGER_MODE_NORMAL

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == torchId) { torchOn = enabled; update() } }
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { update() }
    }
    private val rotationObserver = object : ContentObserver(Exec.main) {
        override fun onChange(selfChange: Boolean) { update() }
    }

    override fun refresh() = update()

    private fun update() {
        ringer = try { audio.ringerMode } catch (e: Exception) { AudioManager.RINGER_MODE_NORMAL }
        for (t in T.values()) on[t.ordinal] = read(t)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (torchId == null) torchId = try {
            cam.cameraIdList.firstOrNull {
                val ch = cam.getCameraCharacteristics(it)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (e: Exception) { null }
        try { cam.registerTorchCallback(torchCb, Exec.main) } catch (_: Exception) {}
        val f = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            @Suppress("DEPRECATION") addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) L.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED) else L.registerReceiver(receiver, f)
            L.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, rotationObserver)
            listening = true
        } catch (_: Exception) {}
    }

    override fun onDetachedFromWindow() {
        try { cam.unregisterTorchCallback(torchCb) } catch (_: Exception) {}
        if (listening) {
            try { L.unregisterReceiver(receiver) } catch (_: Exception) {}
            try { L.contentResolver.unregisterContentObserver(rotationObserver) } catch (_: Exception) {}
            listening = false
        }
        super.onDetachedFromWindow()
    }

    override fun count() = list().size

    private fun cellular(): Boolean = try {
        conn.getNetworkCapabilities(conn.activeNetwork)?.let {
            it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) || it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } ?: false
    } catch (e: Exception) { false }

    override fun isOn(i: Int): Boolean = on[list()[i].ordinal]

    private fun read(t: T): Boolean = when (t) {
        T.WIFI -> try { wifi?.isWifiEnabled == true } catch (e: Exception) { false }
        T.BT -> try { bt?.isEnabled == true } catch (e: Exception) { false }
        T.DATA -> cellular()
        T.TORCH -> torchOn
        T.DND -> try { nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL } catch (e: Exception) { false }
        T.RING -> ringer == AudioManager.RINGER_MODE_NORMAL
        T.ROTATE -> Settings.System.getInt(L.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        T.SAVER -> try { power.isPowerSaveMode } catch (e: Exception) { false }
    }

    override fun onColor(i: Int): Int = if (list()[i] == T.TORCH) 0xFFD71921.toInt() else ink

    override fun glyphOf(i: Int): Glyph = when (list()[i]) {
        T.WIFI -> Glyph.WIFI; T.BT -> Glyph.BLUETOOTH; T.DATA -> Glyph.CELL; T.TORCH -> Glyph.FLASHLIGHT
        T.DND -> Glyph.MOON; T.RING -> if (ringer == AudioManager.RINGER_MODE_NORMAL) Glyph.BELL else Glyph.VIBRATE
        T.ROTATE -> Glyph.ROTATE; T.SAVER -> Glyph.LEAF
    }

    override fun labelOf(i: Int): String = when (list()[i]) {
        T.WIFI -> "Wi-Fi"; T.BT -> "Bluetooth"; T.DATA -> "Internet"; T.TORCH -> "Torch"; T.DND -> "Silence"
        T.RING -> when (ringer) { AudioManager.RINGER_MODE_NORMAL -> "Ring"; AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"; else -> "Silent" }
        T.ROTATE -> "Rotate"; T.SAVER -> "Saver"
    }

    override fun press(i: Int) {
        when (list()[i]) {
            T.WIFI -> open(Intent(Settings.Panel.ACTION_WIFI))
            T.BT -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            T.DATA -> open(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            T.TORCH -> {
                val id = torchId ?: run { L.toast("No flashlight found"); return }
                try { cam.setTorchMode(id, !torchOn); torchOn = !torchOn } catch (e: Exception) { L.toast("Flashlight is busy") }
            }
            T.DND -> {
                if (!SysActions.dndAccess(L)) { askDnd(); return }
                val on = nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
            T.RING -> try {
                audio.ringerMode = if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            } catch (e: SecurityException) { askDnd() }
            T.ROTATE -> {
                if (!SysActions.canWriteSettings(L)) {
                    IosAlert.show(L, "Allow Tubelight to change auto-rotate", "Turn on “Modify system settings” for Tubelight Launcher, then come back.",
                        listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestWriteSettings(L) }))
                    return
                }
                val on = Settings.System.getInt(L.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                Settings.System.putInt(L.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 0 else 1)
            }
            T.SAVER -> open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
        update()
    }

    private fun askDnd() {
        IosAlert.show(L, "Allow Do Not Disturb access", "Android needs you to allow Tubelight to change Do Not Disturb. Find Tubelight Launcher in the list and turn it on.",
            listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestDndAccess(L) }))
    }

    private fun open(i: Intent) { if (!L.safeStart(i)) L.toast("Not available on this phone") }

    override fun drawContent(c: Canvas, w: Float, h: Float) = drawButtons(c, w, h)
}

/** Modes: Personal, Sleep, Work and Driving in one tap, plus Automatic Bedtime. */
@SuppressLint("ViewConstructor")
class ModesWidget(L: Launcher) : RoundButtonsWidget(L) {
    private val listener: () -> Unit = { Exec.main.post { invalidate() } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Modes.addListener(listener) }
    override fun onDetachedFromWindow() { Modes.removeListener(listener); super.onDetachedFromWindow() }

    override fun cols() = 2
    override fun area(w: Float, h: Float): FloatArray = if (isSmall) floatArrayOf(0f, 4f.dp, w, h) else floatArrayOf(w * 0.44f, 4f.dp, w - 4f.dp, h)

    override fun count() = Modes.ALL.size
    override fun isOn(i: Int) = Modes.current(L) == Modes.ALL[i]
    override fun onColor(i: Int) = Modes.color(Modes.ALL[i])
    override fun glyphOf(i: Int) = Modes.glyph(Modes.ALL[i])
    override fun labelOf(i: Int) = Modes.title(Modes.ALL[i])

    override fun press(i: Int) {
        val m = Modes.ALL[i]
        val target = if (Modes.current(L) == m && m != Modes.NORMAL) Modes.NORMAL else m
        Modes.apply(L, target)
        invalidate()
        if (Modes.needsDndAccess(L, target) && target != Modes.NORMAL) {
            IosAlert.show(L, "Allow Do Not Disturb access", "So ${Modes.title(target)} mode can silence notifications, allow Tubelight Launcher in Do Not Disturb access.",
                listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestDndAccess(L) }))
        } else if (target == Modes.SLEEP && !SysActions.canWriteSettings(L) && !L.prefs.sp.getBoolean("mode_asked_write", false)) {
            L.prefs.sp.edit().putBoolean("mode_asked_write", true).apply()
            IosAlert.show(L, "Dim the screen at bedtime?", "To lower the brightness in Sleep mode, turn on “Modify system settings” for Tubelight Launcher.",
                listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.requestWriteSettings(L) }))
        } else {
            L.toast(if (target == Modes.NORMAL) "Personal · everything back to normal" else "${Modes.title(target)} on")
        }
    }

    override fun onTapOutside(x: Float, y: Float) { L.openSettings("modes") }

    override fun drawContent(c: Canvas, w: Float, h: Float) {
        if (!isSmall) {
            val pad = 16f.dp
            val m = Modes.current(L)
            val color = Modes.color(m)
            p.color = color
            c.drawCircle(pad + 14f.dp, pad + 14f.dp, 14f.dp, p)
            glyph(c, Modes.glyph(m), pad + 14f.dp, pad + 14f.dp, 16f.dp, Color.WHITE, 2.2f)
            val maxW = w * 0.44f - pad - 4f.dp
            text(c, "MODE", pad + 36f.dp, pad + 18f.dp, 11f.sp, text2, Fonts.semibold, maxW = maxW - 36f.dp)
            text(c, Modes.title(m), pad, h * 0.56f, 24f.sp, ink, Fonts.bold, maxW = maxW)
            text(c, Modes.describe(m), pad, h * 0.56f + 19f.dp, 12f.sp, text2, maxW = maxW)
            val auto = if (Modes.autoBedtime(L)) "Bedtime ${Modes.hourLabel(Modes.bedStart(L))}–${Modes.hourLabel(Modes.bedEnd(L))}" else "Auto bedtime off"
            text(c, auto, pad, h - pad, 11.5f.sp, if (Modes.autoBedtime(L)) Palette.indigo else text2, Fonts.semibold, maxW = maxW)
        }
        drawButtons(c, w, h)
    }
}
