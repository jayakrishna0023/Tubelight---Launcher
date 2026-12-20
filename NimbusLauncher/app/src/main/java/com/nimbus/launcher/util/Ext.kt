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

    /** The thinnest lettering this phone really has (some phones only pretend to have thin weights). */
    val thin: Typeface by lazy {
        val found = listOf(Typeface.create(Typeface.SANS_SERIF, 200, false), Typeface.create("sans-serif-thin", Typeface.NORMAL),
            Typeface.create("sans-serif-light", Typeface.NORMAL), light)
        found[TypeChoice.pickThin(found.map { coverage(it) }, coverage(regular))]
    }
    val condensedLight: Typeface by lazy {
        named("sans-serif-condensed-light") ?: named("sans-serif-condensed")?.let { Typeface.create(it, 300, false) } ?: light
    }
    val condensedBold: Typeface by lazy { Typeface.create(named("sans-serif-condensed") ?: Typeface.SANS_SERIF, 700, false) }

    /** Typeface chosen in Look & Feel for widgets and app names (one of [TypeChoice.ALL]). */
    @Volatile var choice = "default"
        set(v) { if (field != v) { field = v; synchronized(styled) { styled.clear() } } }
    private val styled = HashMap<Int, Typeface>()

    /** [base] in the chosen typeface, with about the same weight. */
    fun styled(base: Typeface): Typeface {
        val c = choice
        if (c == "default") return base
        return synchronized(styled) {
            styled.getOrPut(base.weight * 2 + if (base.isItalic) 1 else 0) {
                val family = TypeChoice.pick(c) { named(it) != null }?.let { named(it) }
                if (family == null && TypeChoice.families(c).isNotEmpty()) base
                else Typeface.create(family ?: Typeface.SANS_SERIF, TypeChoice.weight(c, base.weight), base.isItalic)
            }
        }
    }

    /** True when this phone has the typeface (otherwise [styled] keeps the system font). */
    fun has(id: String) = TypeChoice.families(id).isEmpty() || TypeChoice.pick(id) { named(it) != null } != null

    /** A font family by name, or null: Android answers with its default font for names it doesn't know. */
    private fun named(family: String): Typeface? = Typeface.create(family, Typeface.NORMAL).takeIf { it != Typeface.DEFAULT }

    /** How much ink a few digits use. */
    private fun coverage(tf: Typeface): Float {
        val b = android.graphics.Bitmap.createBitmap(120, 48, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).drawText("0238", 2f, 42f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 46f })
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        b.recycle()
        return px.sumOf { it ushr 24 }.toFloat()
    }
}

/** The typefaces offered in Look & Feel and how they fall back. No Android types, so it can be tested. */
object TypeChoice {
    val ALL = listOf(
        "default" to "System", "light" to "Light", "medium" to "Medium", "serif" to "Serif", "condensed" to "Condensed",
        "mono" to "Monospace", "casual" to "Casual", "handwritten" to "Handwritten", "smallcaps" to "Small caps"
    )

    /** Android font family names to try, best first. Empty = the system font in another weight. */
    fun families(id: String): List<String> = when (id) {
        "serif" -> listOf("serif", "noto-serif", "source-sans-pro-serif")
        "condensed" -> listOf("sans-serif-condensed", "roboto-condensed")
        "mono" -> listOf("monospace", "sans-serif-monospace", "droid-sans-mono")
        "casual" -> listOf("casual", "coming-soon")
        "handwritten" -> listOf("cursive", "dancing-script")
        "smallcaps" -> listOf("sans-serif-smallcaps", "carrois-gothic-sc")
        else -> emptyList()
    }

    /** The first family the phone has, or null to keep the system font. */
    fun pick(id: String, exists: (String) -> Boolean): String? = families(id).firstOrNull(exists)

    /** Weight to ask for when a widget wants [base]. */
    fun weight(id: String, base: Int): Int = when (id) {
        "light" -> (base - if (base >= 600) 200 else 100).coerceIn(200, 600)
        "medium" -> base.coerceIn(500, 900)
        else -> base
    }

    /**
     * Index of the font to use for thin numerals, given how much ink each candidate uses: the first that is clearly
     * thinner than the [regular] one, else the thinnest there is.
     */
    fun pickThin(ink: List<Float>, regular: Float): Int {
        val clear = ink.indexOfFirst { it > 0f && it <= regular * 0.82f }
        if (clear >= 0) return clear
        return ink.indices.filter { ink[it] > 0f }.minByOrNull { ink[it] } ?: 0
    }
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

/**
 * Haptic strength from Look & Feel. Android decides how each kind of feedback feels, so "light" and "strong" ask for a
 * lighter or heavier kind; the phone's own touch feedback switch still comes first.
 */
object Haptics {
    val ALL = listOf("off" to "Off", "light" to "Light", "normal" to "Normal", "strong" to "Strong")
    @Volatile var strength = "normal"

    /** The feedback to play instead of [kind], or null for none. */
    fun kind(kind: Int, strength: String): Int? {
        val heavy = kind == HapticFeedbackConstants.LONG_PRESS || kind == HapticFeedbackConstants.CONFIRM || kind == HapticFeedbackConstants.REJECT
        return when (strength) {
            "off" -> null
            "light" -> if (heavy) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.TEXT_HANDLE_MOVE
            "strong" -> if (heavy) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP
            else -> kind
        }
    }
}

/** Every buzz in Tubelight goes through here, so the strength setting reaches all of them. */
fun View.haptic(kind: Int) { Haptics.kind(kind, Haptics.strength)?.let { performHapticFeedback(it) } }
fun View.hapticLong() = haptic(HapticFeedbackConstants.LONG_PRESS)
fun View.hapticTick() = haptic(HapticFeedbackConstants.CLOCK_TICK)
fun View.hapticConfirm() = haptic(HapticFeedbackConstants.CONFIRM)

fun blendColors(a: Int, b: Int, t: Float): Int {
    val inv = 1f - t
    val ca = (a ushr 24) * inv + (b ushr 24) * t
    val cr = ((a shr 16) and 0xFF) * inv + ((b shr 16) and 0xFF) * t
    val cg = ((a shr 8) and 0xFF) * inv + ((b shr 8) and 0xFF) * t
    val cb = (a and 0xFF) * inv + (b and 0xFF) * t
    return (ca.toInt() shl 24) or (cr.toInt() shl 16) or (cg.toInt() shl 8) or cb.toInt()
}
