package com.nimbus.launcher.money

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.nimbus
import com.nimbus.launcher.util.*

/** Shared, foreground-only authenticated surface. Never put payment details into saved instance state. */
abstract class MoneyScreen : Activity() {
    protected val accent get() = if (Palette.dark) 0xFF6BDFC1.toInt() else 0xFF006954.toInt()
    protected val danger get() = if (Palette.dark) 0xFFFF9189.toInt() else 0xFFB6231E.toInt()
    protected val subtle get() = if (Palette.dark) 0xFFB8BEC4.toInt() else 0xFF585F67.toInt()
    protected val secure get() = getSystemService(KeyguardManager::class.java).isDeviceSecure
    protected lateinit var column: LinearLayout
    /** Everything private. Hidden until the screen lock has been passed. */
    private lateinit var content: ViewGroup
    private lateinit var undoBar: LinearLayout
    private var authentication: CancellationSignal? = null
    private val dialogs = ArrayList<Dialog>()
    private var unlocked = false
    private var foreground = false
    private val observer: () -> Unit = { if (active) changed() }
    protected val active get() = foreground && unlocked && !isFinishing && !isDestroyed

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nimbus.applyGlobals()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        try { window.setHideOverlayWindows(true) } catch (_: SecurityException) { }
        window.setDecorFitsSystemWindows(false)
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            isSaveFromParentEnabled = false
        }
        content = container().apply {
            filterTouchesWhenObscured = true
            isSaveFromParentEnabled = false
            visibility = View.INVISIBLE
        }
        undoBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = card(if (Palette.dark) 0xFFE9E9EB.toInt() else 0xFF2C2C2E.toInt(), 16)
            elevation = 6f.dp
            setPadding(16.dp, 4.dp, 8.dp, 4.dp)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Palette.groupedBg)
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(undoBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
            setOnApplyWindowInsetsListener { _, ins ->
                val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                val full = windowManager.currentWindowMetrics.bounds.width()
                val margin = maxOf(16.dp, (full - b.left - b.right - 560.dp) / 2)
                content.setPadding(b.left + margin, b.top + 10.dp, b.right + margin, b.bottom + 24.dp)
                undoBar.layoutParams = (undoBar.layoutParams as FrameLayout.LayoutParams).apply {
                    setMargins(b.left + margin, 0, b.right + margin, b.bottom + 12.dp)
                }
                ins
            }
        }
        setContentView(root)
        val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (Palette.dark) 0 else flags, flags)
    }

    /** The scrolling part that holds [column]. */
    protected open fun container(): ViewGroup = ScrollView(this).apply { addView(column, MATCH, WRAP) }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (unlocked || !secure) reveal() else if (authentication == null) {
            val signal = CancellationSignal()
            authentication = signal
            try {
                BiometricPrompt.Builder(this).setTitle("Unlock Money")
                    .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                    .build().authenticate(signal, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (authentication !== signal) return
                            authentication = null
                            unlocked = true
                            if (foreground) reveal()
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (authentication === signal) finish()
                        }
                    })
            } catch (_: Exception) { toast("Couldn't verify your screen lock"); finish() }
        }
    }

    private fun reveal() {
        unlocked = true
        if (!active) return
        content.visibility = View.VISIBLE
        MoneyStore.addListener(observer)
        MoneyStore.load(this)
        changed()
    }

    override fun onPause() {
        foreground = false
        MoneyStore.removeListener(observer)
        super.onPause()
    }

    override fun onStop() {
        unlocked = false
        closeDialogs()
        hideUndo()
        content.visibility = View.INVISIBLE
        super.onStop()
    }

    override fun onDestroy() {
        val signal = authentication
        authentication = null
        signal?.cancel()
        closeDialogs()
        super.onDestroy()
    }

    protected abstract fun changed()

    protected fun clearPage() {
        column.removeAllViews()
        (content as? ScrollView)?.scrollTo(0, 0)
    }

    /** Follows Tubelight's own light or dark setting, like the fields and buttons placed in it. */
    protected val dialogTheme get() = if (Palette.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
    protected fun alert() = AlertDialog.Builder(this, dialogTheme)

    protected fun show(builder: AlertDialog.Builder): AlertDialog {
        closeDialogs()
        return builder.create().also { showOver(it) }
    }

    /** On top of the dialog that is already open. All of them close when Money locks. */
    protected fun showOver(d: Dialog) {
        dialogs += d
        d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        d.window?.decorView?.filterTouchesWhenObscured = true
        d.show()
    }

    protected fun closeDialogs() {
        val open = dialogs.toList()
        dialogs.clear()
        open.forEach { it.dismiss() }
    }

    private val expireUndo = Runnable { hideUndo() }

    protected fun hideUndo() {
        undoBar.removeCallbacks(expireUndo)
        undoBar.visibility = View.GONE
        undoBar.removeAllViews()
    }

    protected fun offerUndo(message: String, undo: () -> Unit) {
        if (!active) return
        hideUndo()
        undoBar.addView(TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(if (Palette.dark) Color.BLACK else Color.WHITE)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        undoBar.addView(TextView(this).apply {
            text = "Undo"
            textSize = 16f
            typeface = Fonts.semibold
            gravity = Gravity.CENTER
            minHeight = 48.dp
            minWidth = 64.dp
            setPadding(12.dp, 0, 12.dp, 0)
            setTextColor(if (Palette.dark) 0xFF006954.toInt() else 0xFF6BDFC1.toInt())
            filterTouchesWhenObscured = true
            isFocusable = true
            setOnClickListener { hideUndo(); if (active) undo() }
        })
        undoBar.visibility = View.VISIBLE
        val ms = getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(8000,
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS) ?: 8000
        undoBar.postDelayed(expireUndo, ms.toLong())
    }

    protected fun card(color: Int = Palette.cell, radius: Int = 18) = GradientDrawable().apply {
        cornerRadius = radius.dp.toFloat()
        setColor(color)
    }

    protected fun LinearLayout.place(view: View, gap: Int = 8) {
        val params = if (orientation == LinearLayout.HORIZONTAL) LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            marginStart = if (childCount > 0) gap.dp else 0
        } else LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = gap.dp }
        addView(view, params)
    }

    protected fun LinearLayout.row() = LinearLayout(context).also {
        it.gravity = Gravity.CENTER_VERTICAL
        place(it)
    }

    protected fun LinearLayout.panel() = LinearLayout(context).also {
        it.orientation = LinearLayout.VERTICAL
        it.background = card()
        it.setPadding(16.dp, 8.dp, 16.dp, 16.dp)
        place(it, 12)
    }

    protected fun LinearLayout.caption(label: String, size: Int = 14, color: Int = subtle, strong: Boolean = false) =
        TextView(context).apply {
            text = label
            textSize = size.toFloat()
            typeface = if (strong) Fonts.semibold else Fonts.regular
            setTextColor(color)
        }.also { place(it) }

    protected fun LinearLayout.action(label: String, primary: Boolean = false, color: Int = accent, click: () -> Unit) =
        android.widget.Button(context).apply {
            text = label
            isAllCaps = false
            typeface = Fonts.semibold
            textSize = 16f
            minHeight = 48.dp
            stateListAnimator = null // flat: its shadow is cut off in rows
            setPadding(12.dp, 10.dp, 12.dp, 10.dp)
            backgroundTintList = null
            fill(primary, color)
            filterTouchesWhenObscured = true
            setOnClickListener { if (active) click() }
        }.also { place(it) }

    /** Filled for the main action or the chosen option, plain otherwise. */
    protected fun android.widget.Button.fill(on: Boolean, color: Int = accent) {
        setTextColor(if (on) (if (Palette.dark) Color.BLACK else Color.WHITE) else color)
        background = RippleDrawable(android.content.res.ColorStateList.valueOf(color.withAlpha(0.20f)), card(if (on) color else Palette.cell, 15), null)
    }

    protected fun android.widget.Button.choose(on: Boolean) {
        fill(on)
        isSelected = on
        stateDescription = if (on) "Selected" else null
    }

    /** A row that scrolls sideways, for chips and app icons. */
    protected fun LinearLayout.strip(gap: Int = 8) = LinearLayout(context).also {
        place(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(it) }, gap)
    }

    protected fun LinearLayout.chip(label: String, on: Boolean = false, click: () -> Unit) = action(label, on, click = click).apply {
        textSize = 15f
        if (on) stateDescription = "Selected"
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = 6.dp }
    }

    protected fun LinearLayout.purposeChips(into: EditText) {
        val chips = strip()
        for (name in Purposes.BUILT_IN) chips.chip(name) { into.error = null; into.setText(name); into.setSelection(name.length) }
    }

    protected fun field(prompt: String, max: Int, initial: String = "", numeric: Boolean = false) =
        EditText(this).apply {
            isSingleLine = true
            // Request the numeric keyboard without silently deleting minus signs, currency
            // prefixes or separators on paste. Rupees.parse validates the whole string.
            if (numeric) setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            else inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_NEXT
            filters = arrayOf(InputFilter { _, start, end, dest, left, right ->
                if (dest.length - (right - left) + end - start > max) {
                    error = "Use at most $max characters"
                    dest.subSequence(left, right)
                } else null
            })
            hint = prompt
            setText(initial)
            setTextColor(Palette.text)
            setHintTextColor(subtle)
            textSize = if (numeric) 26f else 17f
            typeface = if (numeric) Fonts.bold else Fonts.regular
            background = card()
            setPadding(16.dp, 14.dp, 16.dp, 14.dp)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
        }
}
