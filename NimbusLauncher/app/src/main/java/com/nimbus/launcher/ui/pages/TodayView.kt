package com.nimbus.launcher.ui.pages

import android.annotation.SuppressLint
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassButton
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import java.util.Calendar
import java.util.Locale

/** Today View: the widget stack to the left of the first home page. */
@SuppressLint("ViewConstructor")
class TodayView(private val L: Launcher) : FrameLayout(L) {
    private val scroll = ScrollView(L)
    private val col = LinearLayout(L)
    private val dateView = TextView(L)

    init {
        col.orientation = LinearLayout.VERTICAL
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(col, LayoutParams(MATCH, WRAP))
        addView(scroll, LayoutParams(MATCH, MATCH))
    }

    fun rebuild() {
        col.removeAllViews()
        val p = L.profile
        val side = 16.dp
        col.setPadding(side, L.insetTop + 14.dp, side, L.insetBottom + 40.dp)
        val w = p.width - 2 * side
        val gap = 14.dp
        val smallW = (w - gap) / 2

        dateView.apply {
            text = DateFormat.format("EEEE, d MMMM", Calendar.getInstance()).toString().uppercase(Locale.getDefault())
            setTextColor(Glass.contentColor2)
            textSize = 13f
            typeface = Fonts.semibold
            letterSpacing = 0.02f
        }
        (dateView.parent as? android.view.ViewGroup)?.removeView(dateView)
        col.addView(dateView, LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = 4.dp })
        col.addView(TextView(L).apply {
            text = "Today"
            setTextColor(Glass.contentColor)
            textSize = 34f
            typeface = Fonts.bold
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = 2.dp; bottomMargin = 12.dp })

        col.addView(GlassButton(L, "Search", Glyph.SEARCH, Glass.Kind.PILL).apply {
            bold = false; alignStart = true; textColorOverride = Glass.contentColor2
            setOnClickListener { L.openSpotlight() }
        }, LinearLayout.LayoutParams(MATCH, 42.dp).apply { bottomMargin = gap })

        val sizes = mapOf(
            Widgets.TIME to false, Widgets.WEATHER to false, Widgets.MUSIC to false, Widgets.BATTERY to true, Widgets.CLOCK to true, Widgets.SUGGESTIONS to false,
            Widgets.SYSTEM to false, Widgets.CALENDAR to true, Widgets.NOTES to true
        )
        val kinds = L.prefs.todayCards.split(',').map { it.trim() }.filter { it in sizes }
        var i = 0
        while (i < kinds.size) {
            val k = kinds[i]
            val small = sizes[k] == true
            if (small && i + 1 < kinds.size && sizes[kinds[i + 1]] == true) {
                val row = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL }
                WidgetRegistry.create(L, k)?.let { row.addView(it, LinearLayout.LayoutParams(smallW, smallW)) }
                WidgetRegistry.create(L, kinds[i + 1])?.let { row.addView(it, LinearLayout.LayoutParams(smallW, smallW).apply { leftMargin = gap }) }
                col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = gap })
                i += 2
            } else {
                val v = WidgetRegistry.create(L, k)
                if (v != null) {
                    val lp = if (small) LinearLayout.LayoutParams(smallW, smallW) else LinearLayout.LayoutParams(MATCH, if (k == Widgets.SUGGESTIONS) smallW + 10.dp else smallW)
                    lp.bottomMargin = gap
                    col.addView(v, lp)
                }
                i++
            }
        }

        col.addView(GlassButton(L, "Edit", null, Glass.Kind.BUTTON).apply {
            setOnClickListener { L.openSettings("today") }
        }, LinearLayout.LayoutParams(110.dp, 40.dp).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = 6.dp })
    }

    fun refresh() {
        dateView.text = DateFormat.format("EEEE, d MMMM", Calendar.getInstance()).toString().uppercase(Locale.getDefault())
    }

    fun scrollToTop() = scroll.scrollTo(0, 0)

    /** Frees the widget cards while Home is in the background; rebuilt when needed. */
    fun trim() { col.removeAllViews(); trimmed = true }
    private var trimmed = false
    fun ensureBuilt() { if (trimmed) { trimmed = false; rebuild() } }
}
