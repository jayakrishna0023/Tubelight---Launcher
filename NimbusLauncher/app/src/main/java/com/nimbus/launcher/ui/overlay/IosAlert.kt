package com.nimbus.launcher.ui.overlay

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp

/** UIAlertController-style alert that works inside any activity. */
object IosAlert {
    class Button(val text: String, val style: Int = NORMAL, val action: (String?) -> Unit = {})
    const val NORMAL = 0
    const val CANCEL = 1
    const val DESTRUCTIVE = 2

    private const val TAG = "nimbus_alert"

    fun show(
        activity: Activity, title: String, message: String?, buttons: List<Button>,
        input: String? = null, inputHint: String? = null, multiline: Boolean = false
    ) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val dark = Palette.dark
        val scrim = FrameLayout(activity).apply {
            tag = TAG
            setBackgroundColor(0x66000000)
            isClickable = true
            isFocusable = true
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 16f.dp
                setColor(if (dark) 0xF22C2C2E.toInt() else 0xF7F4F4F6.toInt())
            }
            clipToOutline = true
            elevation = 24f.dp
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp, 20.dp, 18.dp, 18.dp)
        }
        body.addView(TextView(activity).apply {
            text = title
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            textSize = 17f
            typeface = Fonts.semibold
            gravity = Gravity.CENTER
        })
        if (!message.isNullOrEmpty()) body.addView(TextView(activity).apply {
            text = message
            setTextColor(if (dark) 0xDDFFFFFF.toInt() else 0xDD000000.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 4.dp, 0, 0)
            setLineSpacing(0f, 1.12f)
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        var edit: EditText? = null
        if (input != null) {
            edit = EditText(activity).apply {
                setText(input)
                hint = inputHint
                setSelection(text.length)
                textSize = 15f
                setTextColor(if (dark) Color.WHITE else Color.BLACK)
                setHintTextColor(Palette.text3)
                background = GradientDrawable().apply {
                    cornerRadius = 8f.dp
                    setColor(if (dark) 0xFF1C1C1E.toInt() else Color.WHITE)
                    setStroke(1, if (dark) 0xFF48484A.toInt() else 0xFFD1D1D6.toInt())
                }
                setPadding(10.dp, 8.dp, 10.dp, 8.dp)
                if (multiline) {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    minLines = 4; maxLines = 8; gravity = Gravity.TOP or Gravity.START
                } else {
                    isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                }
            }
            body.addView(edit, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = 14.dp })
        }
        card.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))

        val horizontal = buttons.size == 2 && activity.resources.configuration.fontScale <= 1.2f && buttons.all { it.text.length < 16 }
        val btnRow = LinearLayout(activity).apply { orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL }
        val sepColor = if (dark) 0xFF48484A.toInt() else 0xFFC8C8CC.toInt()
        card.addView(View(activity).apply { setBackgroundColor(sepColor) }, LinearLayout.LayoutParams(MATCH, 1))
        buttons.forEachIndexed { i, b ->
            if (i > 0) btnRow.addView(View(activity).apply { setBackgroundColor(sepColor) },
                if (horizontal) LinearLayout.LayoutParams(1, MATCH) else LinearLayout.LayoutParams(MATCH, 1))
            val tv = TextView(activity).apply {
                text = b.text
                minHeight = 48.dp
                setPadding(8.dp, 8.dp, 8.dp, 8.dp)
                textSize = 17f
                gravity = Gravity.CENTER
                typeface = if (b.style == CANCEL) Fonts.semibold else Fonts.regular
                setTextColor(if (b.style == DESTRUCTIVE) Palette.red else Palette.accent)
                background = pressedBg(activity)
                setOnClickListener {
                    val text = edit?.text?.toString()
                    hideIme(activity, edit)
                    dismiss(scrim)
                    b.action(text)
                }
            }
            btnRow.addView(tv, if (horizontal) LinearLayout.LayoutParams(0, WRAP, 1f) else LinearLayout.LayoutParams(MATCH, WRAP))
        }
        card.addView(btnRow, LinearLayout.LayoutParams(MATCH, WRAP))
        // Large fonts and shorter screens must still be able to reach the final action.
        scrim.setOnApplyWindowInsetsListener { view, insets ->
            val safe = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
            view.setPadding(safe.left + 12.dp, safe.top + 8.dp, safe.right + 12.dp, safe.bottom + 8.dp)
            insets
        }
        val viewport = android.widget.ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            addView(card, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        val width = minOf(if (buttons.size > 3) 340.dp else 288.dp, (activity.resources.configuration.screenWidthDp - 24).coerceAtLeast(160).dp)
        scrim.addView(viewport, FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER))
        root.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        scrim.alpha = 0f
        card.scaleX = 1.15f; card.scaleY = 1.15f
        scrim.animate().alpha(1f).setDuration(Anim.d(180)).start()
        card.animate().scaleX(1f).scaleY(1f).setDuration(Anim.d(220)).setInterpolator(Anim.ease).start()
        edit?.let { e ->
            e.requestFocus()
            e.postDelayed({ (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(e, 0) }, 150)
        }
    }

    private fun pressedBg(ctx: Context) = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(if (Palette.dark) 0x33FFFFFF else 0x1A000000))
        addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
    }

    private fun hideIme(activity: Activity, v: View?) {
        if (v == null) return
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun dismiss(scrim: View) {
        scrim.tag = null
        scrim.isClickable = false
        scrim.animate().alpha(0f).setDuration(Anim.d(150)).withEndAction { (scrim.parent as? ViewGroup)?.removeView(scrim) }.start()
    }

    fun isShowing(activity: Activity): Boolean {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        return (0 until root.childCount).any { root.getChildAt(it).tag == TAG }
    }

    /** Dismisses the top-most alert; returns true if one was showing. */
    fun isShowing(activity: Activity): Boolean = activity.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag<View>(TAG) != null

    fun dismissTop(activity: Activity): Boolean {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        for (i in root.childCount - 1 downTo 0) {
            val v = root.getChildAt(i)
            if (v.tag == TAG) { dismiss(v); return true }
        }
        return false
    }

    fun dismissAll(activity: Activity) { while (dismissTopImmediate(activity)) {} }

    private fun dismissTopImmediate(activity: Activity): Boolean {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        for (i in root.childCount - 1 downTo 0) {
            val v = root.getChildAt(i)
            if (v.tag == TAG) { root.removeView(v); return true }
        }
        return false
    }
}
