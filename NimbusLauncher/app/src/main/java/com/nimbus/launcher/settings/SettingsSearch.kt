package com.nimbus.launcher.settings

import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.overlay.SettingsIndex
import com.nimbus.launcher.util.*

/** A local filter above the settings cards. No history, network requests or system search. */
object SettingsSearch {
    fun attach(a: SettingsActivity, ui: Ui, col: LinearLayout) {
        val input = EditText(a).apply {
            hint = "Search settings"
            isSingleLine = true
            textSize = 16f
            setTextColor(Palette.text)
            setHintTextColor(Palette.text2)
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            filters = arrayOf(InputFilter.LengthFilter(80))
        }
        val clear = TextView(a).apply {
            text = "×"
            contentDescription = "Clear search"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Palette.text2)
            visibility = View.GONE
            setOnClickListener { input.text.clear() }
        }
        val bar = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = 13f.dp; setColor(Palette.cell) }
            setPadding(14.dp, 0, 0, 0)
            addView(DrawableView(a, GlyphDrawable(Glyph.SEARCH, Palette.text2)), LinearLayout.LayoutParams(18.dp, 18.dp))
            addView(input, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = 10.dp })
            addView(clear, LinearLayout.LayoutParams(48.dp, 48.dp))
            minimumHeight = 48.dp
        }
        col.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 14.dp })
        val results = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        col.addView(results, LinearLayout.LayoutParams(MATCH, WRAP))
        val firstCard = col.childCount
        fun open(id: String) {
            a.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(input.windowToken, 0)
            a.push(id)
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                val show = q.isNotBlank()
                clear.visibility = if (show) View.VISIBLE else View.GONE
                for (i in firstCard until col.childCount) col.getChildAt(i).visibility = if (show) View.GONE else View.VISIBLE
                results.visibility = clear.visibility
                results.removeAllViews()
                if (!show) return
                val pages = SettingsIndex.search(q, 1)
                if (pages.isEmpty()) ui.footer(results, "No matching settings")
                else {
                    val group = ui.group(results, topGap = false)
                    pages.forEach { item ->
                        ui.row(group, item.glyph, item.color, item.title, subtitle = item.sub) { open(item.id) }
                    }
                }
            }
        })
        input.setOnEditorActionListener { _, _, _ ->
            SettingsIndex.search(input.text.toString(), 1).firstOrNull()?.let { open(it.id) }
            true
        }
    }
}
