package com.nimbus.launcher.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private val dm get() = Resources.getSystem().displayMetrics

val Int.dp: Int get() = (this * dm.density + 0.5f).toInt()
val Int.dpf: Float get() = this * dm.density
val Float.dp: Float get() = this * dm.density
val Float.sp: Float get() = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, this, dm)
val Int.sp: Float get() = this.toFloat().sp

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Background executors. The launcher never does disk or package-manager work on the UI thread. */
object Exec {
    val bg: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "nimbus-bg").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    val io: ExecutorService = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "nimbus-io").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 }
    }
    val main = Handler(Looper.getMainLooper())
    fun ui(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
}

/** Global animation timing, scaled by the "Animation speed" preference. */
object Anim {
    var speed = 1f
    var reduceMotion = false
    fun d(ms: Long): Long = (ms * speed).toLong().coerceAtLeast(1)
    fun d(ms: Int): Long = d(ms.toLong())
    /** iOS-like ease-out used for most transitions. */
    val ease: Interpolator = PathInterpolator(0.25f, 0.9f, 0.3f, 1f)
    /** Page snapping curve, close to UIScrollView deceleration. */
    val page: Interpolator = PathInterpolator(0.22f, 0.8f, 0.24f, 1f)
    /** Soft spring-ish overshoot for open animations. */
    val spring: Interpolator = PathInterpolator(0.34f, 1.35f, 0.5f, 1f)
    val accel: Interpolator = PathInterpolator(0.5f, 0f, 0.9f, 0.4f)
}

object Fonts {
    val light: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 300, false) }
    val regular: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 400, false) }
    val medium: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 500, false) }
    val semibold: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 600, false) }
    val bold: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 700, false) }
    val heavy: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, 800, false) }
}

fun Context.toast(msg: CharSequence) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.safeStart(intent: Intent, options: Bundle? = null): Boolean = try {
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent, options)
    true
} catch (e: Exception) {
    false
}

fun Context.systemIsDark(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

fun Int.withAlpha(a: Float): Int = (this and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24)
fun Int.withAlpha(a: Int): Int = (this and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun clamp01(v: Float) = v.coerceIn(0f, 1f)

fun View.windowRect(out: RectF = RectF()): RectF {
    val loc = IntArray(2)
    getLocationInWindow(loc)
    out.set(loc[0].toFloat(), loc[1].toFloat(), loc[0] + width.toFloat(), loc[1] + height.toFloat())
    return out
}

fun View.hapticLong() { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
fun View.hapticTick() { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
fun View.hapticConfirm() { performHapticFeedback(HapticFeedbackConstants.CONFIRM) }

fun blendColors(a: Int, b: Int, t: Float): Int {
    val inv = 1f - t
    val ca = (a ushr 24) * inv + (b ushr 24) * t
    val cr = ((a shr 16) and 0xFF) * inv + ((b shr 16) and 0xFF) * t
    val cg = ((a shr 8) and 0xFF) * inv + ((b shr 8) and 0xFF) * t
    val cb = (a and 0xFF) * inv + (b and 0xFF) * t
    return (ca.toInt() shl 24) or (cr.toInt() shl 16) or (cg.toInt() shl 8) or cb.toInt()
}
