package com.nimbus.launcher.ui.overlay

import android.annotation.SuppressLint
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.ActionItem
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.AppItem
import com.nimbus.launcher.model.HomeActions
import com.nimbus.launcher.model.Ids
import com.nimbus.launcher.ui.ActionIcons
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.ui.HomeShortcuts
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.toast

/** "Add" in Arrange mode: put an app, one of an app's own shortcuts or a Tubelight action on the page you're on. */
@SuppressLint("ViewConstructor")
class AddSheetOverlay(L: Launcher) : Overlay(L) {
    private sealed class Row {
        class Head(val title: String) : Row()
        class App(val app: AppInfo) : Row()
        class Shortcut(val app: AppInfo, val info: ShortcutInfo, val label: String) : Row()
        class Action(val def: HomeActions.Def) : Row()
        class Note(val text: String, val action: (() -> Unit)?) : Row()
    }

    private val sheet = GlassFrame(L, Glass.Kind.PANEL, 30f.dp)
    private val sheetH = (L.profile.height * 0.84f).toInt()
    private val tabs = ArrayList<TextView>()
    private var tab = 0
    private var rows: List<Row> = emptyList()
    private var shortcuts: List<Pair<AppInfo, List<Row.Shortcut>>>? = null
    private val shortcutIcons = LruCache<String, Drawable>(96)
    private val adapter = Rows()

    private val list = ListView(L).apply {
        divider = null
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        selector = android.graphics.drawable.ColorDrawable(0)
        setOnItemClickListener { _, _, pos, _ -> rows.getOrNull(pos)?.let(::picked) }
    }

    private val search = EditText(L).apply {
        hint = "Search apps, shortcuts and actions"
        isSingleLine = true
        textSize = 16f
        setTextColor(Glass.contentColor)
        setHintTextColor(Glass.contentColor2)
        background = null
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters = arrayOf(InputFilter.LengthFilter(60))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { rebuild(); list.setSelection(0) }
        })
    }

    init {
        setBackgroundColor(0x33000000)
        setOnClickListener { dismiss() }
        sheet.isClickable = true
        val col = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 10.dp, 0, 0) }
        col.addView(View(L).apply {
            background = GradientDrawable().apply { cornerRadius = 3f.dp; setColor(0x66FFFFFF) }
        }, LinearLayout.LayoutParams(38.dp, 5.dp).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = 4.dp })

        val head = FrameLayout(L)
        head.addView(TextView(L).apply { text = "Add to Home"; setTextColor(Glass.contentColor); textSize = 22f; typeface = Fonts.bold; isSingleLine = true },
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = 20.dp; rightMargin = 60.dp })
        head.addView(DrawableView(L, GlyphDrawable(Glyph.CLOSE, Glass.contentColor, 2.4f)).apply {
            contentDescription = "Close"
            drawable = android.graphics.drawable.InsetDrawable(drawable, 12.dp)
            setOnClickListener { dismiss() }
        }, FrameLayout.LayoutParams(48.dp, 48.dp, Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = 10.dp })
        col.addView(head, LinearLayout.LayoutParams(MATCH, 50.dp))

        val field = LinearLayout(L).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = 14f.dp; setColor(if (Palette.dark) 0x33FFFFFF else 0x40FFFFFF) }
            setPadding(14.dp, 0, 6.dp, 0)
            addView(DrawableView(L, GlyphDrawable(Glyph.SEARCH, Glass.contentColor2)), LinearLayout.LayoutParams(18.dp, 18.dp))
            addView(search, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = 10.dp })
            minimumHeight = 48.dp
        }
        col.addView(field, LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = 16.dp; rightMargin = 16.dp; topMargin = 4.dp })

        val tabRow = LinearLayout(L)
        listOf("Apps", "Shortcuts", "Tubelight").forEachIndexed { i, name ->
            val t = TextView(L).apply {
                text = name; typeface = Fonts.semibold; gravity = Gravity.CENTER; isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                setPadding(6.dp, 0, 6.dp, 0)
                setOnClickListener { tab = i; styleTabs(); rebuild(); list.setSelection(0) }
            }
            tabs += t
            tabRow.addView(t, LinearLayout.LayoutParams(0, 44.dp, 1f).apply { if (i > 0) leftMargin = 8.dp })
        }
        col.addView(tabRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = 16.dp; rightMargin = 16.dp; topMargin = 10.dp; bottomMargin = 6.dp })
        list.adapter = adapter
        col.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
        sheet.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(sheet, LayoutParams(MATCH, sheetH, Gravity.BOTTOM).apply { leftMargin = 6.dp; rightMargin = 6.dp })
        onImeInset(0)
        styleTabs()
        rebuild()
        loadShortcuts()
    }

    private fun styleTabs() = tabs.forEachIndexed { i, t ->
        val on = i == tab
        t.background = GradientDrawable().apply { cornerRadius = 22f.dp; setColor(if (on) Palette.accent else if (Palette.dark) 0x26FFFFFF else 0x33FFFFFF) }
        t.setTextColor(if (!on) Glass.contentColor else if (android.graphics.Color.luminance(Palette.accent) > 0.5f) 0xFF1C1C1E.toInt() else -1)
        t.isSelected = on
    }

    // ---------------------------------------------------------------- what's in the list

    /** Asking every app for its shortcuts is slow, so it never happens on the UI thread. */
    private fun loadShortcuts() {
        Exec.io.execute {
            val found = try {
                L.model.allShortcuts().map { (a, l) -> a to l.map { Row.Shortcut(a, it, HomeShortcuts.label(it)) } }
            } catch (e: Exception) { emptyList() }
            Exec.main.post { if (!closing) { shortcuts = found; rebuild() } }
        }
    }

    private fun rebuild() {
        val q = search.text.toString().trim()
        val locked = L.prefs.lockedApps
        val out = ArrayList<Row>()
        fun hit(vararg names: String) = q.isEmpty() || names.any { it.contains(q, ignoreCase = true) }
        val searching = q.isNotEmpty()

        if (tab == 2 || searching) {
            val found = HomeActions.all.filter { hit(it.title, it.sub) }
            if (searching && found.isNotEmpty()) out += Row.Head("Tubelight")
            found.forEach { out += Row.Action(it) }
        }
        if (tab == 0 || searching) {
            val found = L.model.visibleApps.filter { it.key !in locked && hit(it.label) }
            if (searching && found.isNotEmpty()) out += Row.Head("Apps")
            found.forEach { out += Row.App(it) }
        }
        if (tab == 1 || searching) {
            val groups = shortcuts
            if (!searching) when {
                !L.model.hasShortcutPermission() -> out += Row.Note("App shortcuts need Tubelight as your default Home app. Tap to set it.") {
                    dismiss(); SysActions.requestDefaultHome(L, Launcher.REQ_DEFAULT_HOME)
                }
                groups == null -> out += Row.Note("Looking for shortcuts…", null)
                groups.isEmpty() -> out += Row.Note("None of your apps offer shortcuts.", null)
            }
            for ((a, l) in groups.orEmpty()) {
                val found = if (hit(a.label)) l else l.filter { hit(it.label) }
                if (found.isEmpty()) continue
                out += Row.Head(if (searching) "${a.label} shortcuts" else a.label)
                out += found
            }
        }
        if (searching && out.isEmpty()) out += Row.Note("Nothing called “$q”. Locked and hidden apps aren't listed.", null)
        rows = out
        adapter.notifyDataSetChanged()
    }

    private fun onHome(r: Row) = when (r) {
        is Row.App -> L.model.layout.findApp(r.app.key) != null
        is Row.Action -> L.model.layout.allItems().any { it is ActionItem && it.action == r.def.id }
        is Row.Shortcut -> HomeShortcuts.isPinned(L, r.app, r.info)
        else -> false
    }

    private fun picked(r: Row) {
        if (r is Row.Head) return
        if (r is Row.Note) { r.action?.invoke(); return }
        if (onHome(r)) { L.toast("Already on Home"); return }
        when (r) {
            is Row.App -> if (L.model.isVisible(r.app.key) && r.app.key !in L.prefs.lockedApps && L.placeOnPage(AppItem(Ids.next(), r.app.key))) L.toast("${r.app.label} added")
            is Row.Action -> if (L.placeOnPage(ActionItem(Ids.next(), r.def.id))) L.toast("${r.def.title} added")
            is Row.Shortcut -> HomeShortcuts.pin(L, r.app, r.info, atEnd = true)
            else -> {}
        }
        adapter.notifyDataSetChanged()
    }

    // ---------------------------------------------------------------- rows

    private class Holder(val icon: ImageView, val title: TextView, val sub: TextView, val mark: ImageView) { var token = "" }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Head || rows[position] is Row.Note) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = rows[position].let { it !is Row.Head && (it as? Row.Note)?.action != null || it is Row.App || it is Row.Action || it is Row.Shortcut }

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val r = rows[position]
            if (r is Row.Head || r is Row.Note) {
                val t = old as? TextView ?: TextView(L).apply { setPadding(20.dp, 14.dp, 20.dp, 6.dp) }
                t.text = if (r is Row.Head) r.title else (r as Row.Note).text
                t.textSize = if (r is Row.Head) 15f else 15.5f
                t.typeface = if (r is Row.Head) Fonts.semibold else Fonts.regular
                t.setTextColor(if (r is Row.Note && r.action != null) Palette.accent else if (r is Row.Head) Glass.contentColor else Glass.contentColor2)
                t.minHeight = if (r is Row.Note) 52.dp else 0
                return t
            }
            val v = old ?: newRow()
            val h = v.tag as Holder
            h.sub.visibility = View.GONE
            when (r) {
                is Row.App -> { h.token = r.app.key; h.title.text = r.app.label; h.icon.setImageBitmap(L.app.icons.get(r.app.key)) }
                is Row.Action -> {
                    h.token = r.def.id
                    h.title.text = r.def.title
                    h.sub.text = if (r.def.id == "lock" && !BuildConfig.GESTURES) "Needs Tubelight Full" else r.def.sub
                    h.sub.visibility = View.VISIBLE
                    h.icon.setImageBitmap(ActionIcons.get(L.app, r.def.id))
                }
                is Row.Shortcut -> {
                    h.title.text = r.label
                    shortcutIcon(h, r)
                }
                else -> {}
            }
            val on = onHome(r)
            h.mark.setImageDrawable(GlyphDrawable(if (on) Glyph.CHECK else Glyph.PLUS, if (on) Glass.contentColor2 else Glass.contentColor, 2.4f))
            v.contentDescription = "${h.title.text}, " + if (on) "on Home" else "add to Home"
            return v
        }
    }

    private fun newRow(): View {
        val row = LinearLayout(L).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(20.dp, 7.dp, 20.dp, 7.dp); minimumHeight = 58.dp }
        val icon = ImageView(L)
        row.addView(icon, LinearLayout.LayoutParams(42.dp, 42.dp))
        val texts = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; setPadding(14.dp, 0, 12.dp, 0) }
        val title = TextView(L).apply { textSize = 16f; typeface = Fonts.medium; setTextColor(Glass.contentColor); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        val sub = TextView(L).apply { textSize = 13f; setTextColor(Glass.contentColor2); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        texts.addView(title); texts.addView(sub)
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        val mark = ImageView(L)
        row.addView(mark, LinearLayout.LayoutParams(20.dp, 20.dp))
        row.tag = Holder(icon, title, sub, mark)
        return row
    }

    private fun shortcutIcon(h: Holder, r: Row.Shortcut) {
        val key = "${r.app.key}/${r.info.id}"
        h.token = key
        val ready = shortcutIcons.get(key)
        h.icon.setImageDrawable(ready)
        if (ready != null) return
        val density = L.resources.displayMetrics.densityDpi
        Exec.io.execute {
            val d = runCatching { L.getSystemService(LauncherApps::class.java).getShortcutIconDrawable(r.info, density) }.getOrNull() ?: return@execute
            Exec.main.post {
                shortcutIcons.put(key, d)
                if (!closing && h.token == key) h.icon.setImageDrawable(d)
            }
        }
    }

    // ---------------------------------------------------------------- layer

    override fun onImeInset(px: Int) { list.setPadding(0, 0, 0, maxOf(px, L.insetBottom) + 16.dp) }

    override fun onBack(): Boolean {
        if (search.text.isEmpty()) return false
        search.text.clear()
        return true
    }

    override fun animateIn() {
        alpha = 0f
        animate().alpha(1f).setDuration(Anim.d(180)).start()
        sheet.translationY = sheetH.toFloat()
        sheet.animate().translationY(0f).setDuration(Anim.d(380)).setInterpolator(Anim.ease).start()
    }

    override fun animateOut(end: () -> Unit) {
        L.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
        sheet.animate().translationY(sheetH.toFloat()).setDuration(Anim.d(260)).setInterpolator(Anim.accel).start()
        animate().alpha(0f).setDuration(Anim.d(270)).withEndAction(end).start()
    }
}
