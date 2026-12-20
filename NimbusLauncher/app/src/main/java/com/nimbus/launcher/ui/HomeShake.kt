package com.nimbus.launcher.ui

import android.app.KeyguardManager
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.money.Money
import com.nimbus.launcher.ui.overlay.IosAlert
import kotlin.math.abs

/** How hard the phone has to be shaken, in m/s² without gravity. Walking stays under about 5. */
enum class ShakeLevel(val id: String, val title: String, val threshold: Float) {
    LIGHT("light", "Light", 9f), NORMAL("normal", "Normal", 12f), FIRM("firm", "Firm", 17f);

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: NORMAL }
}

/** Three alternating lateral impulses, not a tilt, a drop or a single impact. */
internal class ShakeSequence(private val threshold: Float = ShakeLevel.NORMAL.threshold) {
    private var count = 0
    private var last = 0L
    private var direction = 0
    private var cooldown = 0L

    fun reset() { count = 0 }

    fun offer(timeMs: Long, x: Float): Boolean {
        if (timeMs < cooldown || abs(x) < threshold) return false
        val sign = if (x < 0f) -1 else 1
        if (timeMs - last > MAX_GAP_MS) reset() // strides swing slower than a shake
        if (count > 0 && (sign == direction || timeMs - last < 70L)) return false
        last = timeMs
        direction = sign
        if (++count < 3) return false
        cooldown = timeMs + 2500L
        reset()
        return true
    }

    private companion object { const val MAX_GAP_MS = 300L }
}

/**
 * Raw accelerometer readings in, deliberate side-to-side shakes out. Takes gravity away first, so it works the
 * same at any angle, and skips movement that is mostly up-down or front-back, as steps and pockets are.
 */
internal class ShakeMotion(threshold: Float) {
    private val sequence = ShakeSequence(threshold)
    private val gravity = FloatArray(3) { Float.NaN }

    fun reset() {
        sequence.reset()
        gravity.fill(Float.NaN)
    }

    private fun free(axis: Int, v: Float): Float {
        if (gravity[axis].isNaN()) gravity[axis] = v
        gravity[axis] += (v - gravity[axis]) * 0.02f // about a second at 50 readings a second
        return v - gravity[axis]
    }

    fun offer(timeMs: Long, x: Float, y: Float, z: Float): Boolean {
        val side = free(0, x)
        val other = maxOf(abs(free(1, y)), abs(free(2, z)))
        return abs(side) >= other * 0.8f && sequence.offer(timeMs, side)
    }
}

/** Foreground only. No background service, wake lock, payment or automatic logging. */
class HomeShake(private val launcher: Launcher) : SensorEventListener {
    companion object {
        const val KEY = "shake_paylog"
        const val LEVEL = "shake_level"
        fun enabled(sp: SharedPreferences) = sp.getBoolean(KEY, false)
        fun level(sp: SharedPreferences) = ShakeLevel.of(sp.getString(LEVEL, null))
    }
    private val manager = launcher.getSystemService(SensorManager::class.java)
    private val keyguard = launcher.getSystemService(KeyguardManager::class.java)
    private var motion = ShakeMotion(ShakeLevel.NORMAL.threshold)
    private var listening = false

    fun resume() {
        if (listening || !enabled(launcher.prefs.sp)) return
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        motion = ShakeMotion(level(launcher.prefs.sp).threshold)
        listening = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun pause() {
        if (listening) manager?.unregisterListener(this)
        listening = false
        motion.reset()
    }

    /** Home is in front, unlocked and idle: in a pocket the screen is off or locked, so nothing is read there. */
    private fun ready(l: Launcher) = l.hasWindowFocus() && l.model.loaded && !l.editMode && !l.drag.dragging &&
        l.overlays.isEmpty && l.workspace.isHomePage(l.workspace.currentPage) && !IosAlert.isShowing(l)

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening) return
        val l = launcher
        if (!ready(l)) { motion.reset(); return }
        if (!motion.offer(event.timestamp / 1_000_000L, event.values[0], event.values[1], event.values[2])) return
        if (keyguard?.isKeyguardLocked != false) return // a binder call, so only asked once a shake is seen
        Money.shaken = true
        l.performAction("paylog")
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
