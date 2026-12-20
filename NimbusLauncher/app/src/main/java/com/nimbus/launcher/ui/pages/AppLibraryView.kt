package com.nimbus.launcher.ui.pages

import android.annotation.SuppressLint
import android.content.Context
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppGroups
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.settings.AppPage
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassButton
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.hapticTick
import com.nimbus.launcher.util.sp

/** App Pages (last page): groups, names, list or grid, with search. Rows are reused, so 300 apps scroll like 30. */
@SuppressLint("ViewConstructor")
class AppLibraryView(private val L: Launcher) : FrameLayout(L) {
    private val adapter = RowAdapter(L) { toggle(it) }
    private val list = PageList(L)
    private val header = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL }
    private val footer = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL }
    private val index = LinkedHashMap<Char, Int>()
    private val rail = LetterRail(L) { ch -> index[ch]?.let { list.jump(it) } }
    private var dirty = true
    private var search: SearchPanel? = null
    /** Group cards that are open (until Tubelight restarts). */
    private val open = HashSet<String>()
    private var rowWidth = 1

    init {
        list.adapter = adapter
        list.setOnScrollListener(railFollower(rail, adapter))
        addView(list, LayoutParams(MATCH, MATCH))
        addView(header, LayoutParams(MATCH, WRAP))
        addView(footer, LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        addView(rail, LayoutParams(LetterRail.WIDTH.dp, MATCH, Gravity.RIGHT))
    }

    fun markDirty() { dirty = true }

    fun trim() {
        closeList()
        header.removeAllViews()
        footer.removeAllViews()
        index.clear()
        adapter.rows = emptyList()
        dirty = true
    }

    fun onShown() { if (dirty) rebuild() }

    fun rebuild() {
        dirty = false
        header.removeAllViews()
        footer.removeAllViews()
        val p = L.profile
        val side = 14.dp
        val mode = AppPage.current(L.prefs)
        val below = searchBelow(L)
        val alpha = mode == AppPage.NAMES || mode == AppPage.LIST && L.prefs.librarySort == "name"
        rowWidth = (p.width - 2 * side - p.insetLeft - p.insetRight).coerceAtLeast(1)
        val top = L.insetTop + 8.dp
        val bodyTop = top + if (below) 50.dp else 106.dp
        val bodyBottom = if (below) L.insetBottom + 8.dp + 48.dp + 4.dp else 0
        header.setPadding(p.insetLeft + side, top, p.insetRight + side, 0)
        footer.setPadding(p.insetLeft + side, 0, p.insetRight + side, L.insetBottom + 8.dp)
        list.layoutParams = LayoutParams(MATCH, MATCH).apply {
            topMargin = bodyTop; bottomMargin = bodyBottom
            leftMargin = p.insetLeft + side; rightMargin = p.insetRight + if (alpha) LetterRail.STRIP.dp else side
        }
        rail.layoutParams = LayoutParams(LetterRail.WIDTH.dp, MATCH, Gravity.RIGHT).apply {
            topMargin = bodyTop + 6.dp
            bottomMargin = if (below) bodyBottom + 6.dp else L.insetBottom + 12.dp
            rightMargin = p.insetRight
        }

        val bar = searchRow(rowWidth)
        val barSize = LinearLayout.LayoutParams(MATCH, 48.dp)
        if (below) footer.addView(bar, barSize) else header.addView(bar, barSize)
        header.addView(tabs(mode), LinearLayout.LayoutParams(MATCH, 44.dp).apply { topMargin = if (below) 0 else 8.dp })
        fill(mode, alpha)

        val s = search
        if (s != null) {
            header.visibility = INVISIBLE
            footer.visibility = INVISIBLE
            // The search bar may have moved to the other end of the screen
            if (s.below != below) closeList() else s.reload()
        }
        rail.visibility = if (alpha && search == null) VISIBLE else GONE
    }

    private fun searchRow(width: Int): LinearLayout {
        val row = LinearLayout(L)
        row.addView(GlassButton(L, "Search apps", Glyph.SEARCH, Glass.Kind.PILL).apply {
            contentDescription = "Search apps"
            bold = false
            alignStart = true
            textSizePx = minOf(16f.sp, 18f.dp)
            setOnClickListener { openList() }
        }, LinearLayout.LayoutParams(0, 48.dp, 1f))
        fun button(glyph: Glyph, title: String, action: () -> Unit) {
            row.addView(GlassButton(L, "", glyph, Glass.Kind.PILL).apply {
                contentDescription = title
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(48.dp, 48.dp).apply { leftMargin = 8.dp })
        }
        if (width > 292.dp) button(Glyph.STAR, "Favourites") { L.overlays.show(com.nimbus.launcher.ui.overlay.PieMenuOverlay(L)) }
        button(Glyph.GEAR, "App Pages settings") { L.openSettings("library") }
        return row
    }

    private fun tabs(mode: AppPage): LinearLayout {
        val tabs = LinearLayout(L)
        AppPage.entries.forEach { page ->
            tabs.addView(TextView(L).apply {
                text = page.title
                gravity = Gravity.CENTER
                textSize = 14f
                typeface = Fonts.semibold
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                isSelected = mode == page
                setTextColor(if (isSelected) 0xff15151a.toInt() else Glass.contentColor)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 22f.dp
                    setColor(if (mode == page) 0xefffffff.toInt() else 0x29ffffff)
                }
                setOnClickListener {
                    if (mode != page) {
                        hapticTick()
                        L.prefs.sp.edit().putString(AppPage.KEY, page.id).apply()
                        rebuild()
                        list.setSelection(0)
                    }
                }
            }, LinearLayout.LayoutParams(0, 44.dp, 1f).apply {
                if (page != AppPage.entries.first()) leftMargin = 6.dp
            })
        }
        return tabs
    }

    /** Lists the rows of the chosen view. */
    private fun fill(mode: AppPage, alpha: Boolean) {
        val apps = L.model.visibleApps
        val rows = ArrayList<Row>()
        index.clear()
        when (mode) {
            AppPage.GROUPS -> groups(apps, rows)
            AppPage.NAMES -> {
                val sorted = LetterIndex.sorted(apps) { it.label }
                val at = LetterIndex.positions(sorted.map { it.label })
                val h = Row.nameHeight()
                sorted.forEachIndexed { i, a -> rows += Row.Name(a, LetterIndex.of(a.label).takeIf { at[it] == i }, h) }
                index.putAll(at)
            }
            AppPage.LIST -> listRows(sorted(L, apps), alpha, rows, index)
            AppPage.ICONS -> {
                val columns = AppPageLayout.columns(rowWidth / 1f.dp, L.prefs.sp.getInt(AppPage.COLUMNS, 0))
                val h = Row.cellHeight()
                for (line in sorted(L, apps).chunked(columns)) rows += Row.Cells(line, columns, h, card = false, last = false, h = h)
            }
        }
        rows += Row.Gap(if (searchBelow(L)) 20.dp else L.insetBottom + 28.dp)
        rail.letters = index.keys.toList()
        adapter.rows = rows
    }

    private fun groups(apps: List<AppInfo>, rows: ArrayList<Row>) {
        val prefs = L.prefs.sp
        // Title and apps; a group of your own may share a name with the first two, so this is not a map
        val cards = ArrayList<Pair<String, List<AppInfo>>>()
        if (prefs.getBoolean(AppPage.SUGGEST, true)) cards += "Suggestions" to L.model.stats.top(apps, 8)
        if (prefs.getBoolean(AppPage.RECENT, true)) cards += "Recently installed" to apps.sortedByDescending { it.firstInstall }.take(8)
        val mine = AppGroups.parse(prefs.getString(AppGroups.PREF, null))
        // A to Z inside each card, so apps stay where you last saw them
        for ((name, list) in AppGroups.group(LetterIndex.sorted(apps) { it.label }, { it.key }, { it.libraryCategory }, mine)) cards += name to list
        val columns = AppPageLayout.columns((rowWidth - 12.dp).coerceAtLeast(1) / 1f.dp, 0)
        val h = Row.cellHeight()
        val gh = Row.groupHeight()
        for ((name, list) in cards) {
            if (list.isEmpty()) continue
            if (rows.isNotEmpty()) rows += Row.Gap(12.dp)
            val more = list.size > columns
            val isOpen = more && name in open
            rows += Row.Group(name, list.size, more, isOpen, gh)
            val lines = (if (isOpen) list else list.take(columns)).chunked(columns)
            lines.forEachIndexed { i, line ->
                val last = i == lines.size - 1
                rows += Row.Cells(line, columns, h, card = true, last = last, h = h + if (last) 12.dp else 4.dp)
            }
        }
    }

    private fun toggle(group: String) {
        if (!open.remove(group)) open += group
        fill(AppPage.GROUPS, false)
    }

    private companion object {
        fun searchBelow(l: Launcher) = l.prefs.sp.getString(AppPage.SEARCH_PLACE, "top") == "bottom"

        fun sorted(l: Launcher, apps: List<AppInfo>) = when (l.prefs.librarySort) {
            "recent" -> apps.sortedByDescending { it.firstInstall }
            "usage" -> apps.sortedByDescending { l.model.stats.score(it.key) }
            else -> LetterIndex.sorted(apps) { it.label }
        }

        /** Icon rows, with a letter above each new one when [alpha]. */
        fun listRows(apps: List<AppInfo>, alpha: Boolean, rows: ArrayList<Row>, index: LinkedHashMap<Char, Int>) {
            val h = Row.itemHeight()
            val hh = Row.headerHeight()
            for (a in apps) {
                if (alpha) {
                    val c = LetterIndex.of(a.label)
                    if (c !in index) { index[c] = rows.size; rows += Row.Header(c, hh) }
                }
                rows += Row.Item(a, h)
            }
        }

        /** Keeps the rail's highlighted letter in step with the list. */
        fun railFollower(rail: LetterRail, adapter: RowAdapter) = object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
            override fun onScroll(view: AbsListView?, first: Int, visible: Int, total: Int) {
                // A row that is almost gone under the top fade doesn't count
                val skip = if ((view?.getChildAt(0)?.bottom ?: 0) < 24.dp) 1 else 0
                when (val r = adapter.rows.getOrNull(first + skip)) {
                    is Row.Name -> rail.current = LetterIndex.of(r.app.label)
                    is Row.Item -> rail.current = LetterIndex.of(r.app.label)
                    is Row.Header -> rail.current = r.letter
                    else -> {}
                }
            }
        }
    }

    fun openList() {
        if (search != null) return
        val s = SearchPanel(L, searchBelow(L)) { closeList() }
        search = s
        header.visibility = INVISIBLE
        footer.visibility = INVISIBLE
        rail.visibility = GONE
        addView(s, LayoutParams(MATCH, MATCH))
        s.requestApplyInsets()
        s.alpha = 0f
        s.animate().alpha(1f).setDuration(180).start()
        // The results replace the page (it would show through the translucent list)
        list.animate().alpha(0f).setDuration(160).withEndAction { if (search != null) list.visibility = View.INVISIBLE }.start()
        if (L.prefs.libraryKeyboard) s.focus()
    }

    fun closeList(): Boolean {
        val s = search ?: return false
        search = null
        header.visibility = VISIBLE
        footer.visibility = VISIBLE
        rail.visibility = if (index.isEmpty()) GONE else VISIBLE
        s.close()
        s.animate().alpha(0f).setDuration(160).withEndAction { removeView(s) }.start()
        list.visibility = View.VISIBLE
        list.animate().alpha(1f).setDuration(180).start()
        return true
    }

    fun onBack(): Boolean = closeList()

    /** Every app A to Z, narrowed down while you type. */
    private class SearchPanel(private val L: Launcher, val below: Boolean, private val onClose: () -> Unit) : FrameLayout(L) {
        private val input = EditText(L)
        private val adapter = RowAdapter(L)
        private val list = PageList(L)
        private val index = LinkedHashMap<Char, Int>()
        private val rail = LetterRail(L) { ch -> index[ch]?.let { list.jump(it) } }
        private val chips = ArrayList<TextView>()
        private val sorts = listOf("name" to "A–Z", "recent" to "Recent", "usage" to "Most Used")
        private var best: AppInfo? = null
        private var closed = false
        private val openOnly = Runnable {
            val q = input.text.toString()
            val app = AppSearch.only(find(q), q)
            if (app == null || closed || !isAttachedToWindow || !hasWindowFocus() || com.nimbus.launcher.ui.overlay.QuickCommands.match(q) != null) return@Runnable
            L.launchApp(app, null)
            onClose()
        }

        init {
            setBackgroundColor(0x40000000)
            setPadding(L.profile.insetLeft, 0, L.profile.insetRight, 0)
            setOnApplyWindowInsetsListener { _, insets ->
                val keyboard = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                setPadding(L.profile.insetLeft, 0, L.profile.insetRight, (keyboard - L.insetBottom).coerceAtLeast(0))
                insets
            }
            isClickable = true
            val bar = GlassFrame(L, Glass.Kind.PILL, 23f.dp)
            bar.addView(DrawableView(L, GlyphDrawable(Glyph.SEARCH, Glass.contentColor2, 2.4f)), LayoutParams(17.dp, 17.dp, Gravity.CENTER_VERTICAL).apply { leftMargin = 14.dp })
            input.apply {
                hint = "Search apps"
                setHintTextColor(Glass.contentColor2)
                setTextColor(Glass.contentColor)
                textSize = 17f
                background = null
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                filters = arrayOf(android.text.InputFilter.LengthFilter(256))
                setPadding(40.dp, 0, 10.dp, 0)
            }
            bar.addView(input, LayoutParams(MATCH, MATCH))
            val row = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(bar, LinearLayout.LayoutParams(0, 46.dp, 1f))
            row.addView(TextView(L).apply {
                text = "Cancel"; setTextColor(Glass.contentColor); textSize = 17f; typeface = Fonts.medium; isSingleLine = true
                gravity = Gravity.CENTER
                setPadding(14.dp, 0, 4.dp, 0)
                setOnClickListener { onClose() }
            }, LinearLayout.LayoutParams(WRAP, 46.dp))
            // realme-style sort options: by name, by install time or by usage
            val chipRow = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            for ((k, n) in sorts) {
                val c = TextView(L).apply {
                    text = n; textSize = 13.5f; typeface = Fonts.semibold; gravity = Gravity.CENTER
                    setPadding(4.dp, 0, 4.dp, 0)
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    setOnClickListener {
                        if (L.prefs.librarySort != k) {
                            L.prefs.librarySort = k
                            hapticTick()
                            styleChips(); render(input.text.toString()); list.setSelection(0)
                        }
                    }
                }
                chips += c
                chipRow.addView(c, LinearLayout.LayoutParams(0, 38.dp, 1f).apply { rightMargin = 8.dp })
            }
            styleChips()

            val top = L.insetTop + 10.dp
            val low = L.insetBottom + 8.dp
            val edge = if (below) Gravity.BOTTOM else Gravity.TOP
            val above = if (below) top else top + 98.dp
            val under = if (below) low + 98.dp else 0
            list.adapter = adapter
            list.setOnScrollListener(railFollower(rail, adapter))
            addView(list, LayoutParams(MATCH, MATCH).apply { topMargin = above; bottomMargin = under; leftMargin = 16.dp; rightMargin = LetterRail.STRIP.dp })
            addView(row, LayoutParams(MATCH, 46.dp, edge).apply {
                if (below) bottomMargin = low else topMargin = top
                leftMargin = 16.dp; rightMargin = 14.dp
            })
            addView(chipRow, LayoutParams(MATCH, 38.dp, edge).apply {
                if (below) bottomMargin = low + 52.dp else topMargin = top + 54.dp
                leftMargin = 16.dp; rightMargin = 8.dp
            })
            addView(rail, LayoutParams(LetterRail.WIDTH.dp, MATCH, Gravity.RIGHT).apply {
                topMargin = above + 6.dp
                bottomMargin = if (below) under + 6.dp else L.insetBottom + 24.dp
            })

            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    render(s?.toString().orEmpty())
                    list.setSelection(0)
                    removeCallbacks(openOnly)
                    // A short wait, so the next letter can still change the result
                    if (L.prefs.sp.getBoolean(AppPage.OPEN_ONLY, false)) postDelayed(openOnly, 350)
                }
            })
            input.setOnEditorActionListener { _, _, _ ->
                removeCallbacks(openOnly)
                best?.let { L.launchApp(it, null) }
                true
            }
            render("")
        }

        override fun onDetachedFromWindow() { removeCallbacks(openOnly); super.onDetachedFromWindow() }

        private fun find(q: String) = AppSearch.find(L.model.visibleApps, q, { it.label }, { it.pkg }, { L.model.stats.score(it.key) })

        private fun answerRow(title: String, sub: String, small: Boolean = false, onClick: () -> Unit): View {
            val box = LinearLayout(L).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16.dp, if (small) 10.dp else 14.dp, 16.dp, if (small) 10.dp else 14.dp)
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 18f.dp; setColor(0x33FFFFFF) }
                setOnClickListener { onClick() }
            }
            box.addView(TextView(L).apply { text = title; setTextColor(Glass.contentColor); textSize = if (small) 16f else 24f; typeface = Fonts.bold })
            box.addView(TextView(L).apply { text = sub; setTextColor(Glass.contentColor2); textSize = 13f })
            // Rows of a list have no margins of their own
            return FrameLayout(L).apply { setPadding(0, 8.dp, 0, 0); addView(box, LayoutParams(MATCH, WRAP)) }
        }

        private fun styleChips() {
            val cur = L.prefs.librarySort
            val lightPage = Glass.lightContent && !com.nimbus.launcher.util.Palette.dark
            sorts.forEachIndexed { i, (k, _) ->
                val on = k == cur
                chips[i].setTextColor(if (on) (if (lightPage) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()) else Glass.contentColor)
                chips[i].background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 15f.dp
                    setColor(if (on) (if (lightPage) 0xE6111111.toInt() else 0xF2FFFFFF.toInt()) else 0x29FFFFFF)
                }
            }
        }

        fun focus() {
            input.requestFocus()
            input.postDelayed({ if (!closed) (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0) }, 150)
        }

        private fun hideKeyboard() {
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        }

        fun close() {
            closed = true
            removeCallbacks(openOnly)
            hideKeyboard()
        }

        fun reload() {
            styleChips()
            render(input.text.toString())
        }

        private fun render(q: String) {
            val rows = ArrayList<Row>()
            index.clear()
            val typed = q.isNotBlank()
            val apps = if (typed) find(q).map { it.item } else sorted(L, L.model.visibleApps)
            best = if (typed) apps.firstOrNull() else null
            val alpha = !typed && L.prefs.librarySort == "name"
            if (typed) answers(q, rows)
            listRows(apps, alpha, rows, index)
            if (typed) {
                askRows(q, rows)
                rows += Row.Custom(TextView(L).apply {
                    text = "Search everywhere for “$q”  ›"
                    setTextColor(Glass.contentColor); textSize = 16f; typeface = Fonts.semibold
                    setPadding(6.dp, 16.dp, 6.dp, 16.dp)
                    setOnClickListener {
                        L.openSpotlight()
                        L.overlays.find<com.nimbus.launcher.ui.overlay.SpotlightOverlay>()?.setQuery(q)
                    }
                })
            }
            rows += Row.Gap(if (below) 16.dp else L.insetBottom + 48.dp)
            rail.visibility = if (alpha) View.VISIBLE else View.GONE
            rail.letters = index.keys.toList()
            adapter.rows = rows
        }

        private fun calc(q: String) = if (L.prefs.searchCalc) com.nimbus.launcher.util.Calc.evaluate(q)?.let { "= " + com.nimbus.launcher.util.Calc.format(it) to "Calculator" } else null

        /** Answers right here: calculator, conversions, instant answers, actions, Tubelight's own settings. */
        private fun answers(q: String, rows: ArrayList<Row>) {
            val ctx = L
            for (r in listOfNotNull(
                calc(q),
                com.nimbus.launcher.ui.overlay.Answers.answer(q)?.let { it.value to it.detail },
                com.nimbus.launcher.ui.overlay.Converter.convert(ctx, q) { render(input.text.toString()) }?.let { it.value to it.detail }
            )) rows += Row.Custom(answerRow(r.first, r.second) {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Answer", r.first.removePrefix("= ")))
                android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            })
            com.nimbus.launcher.ui.overlay.QuickCommands.match(q)?.let { cmd -> rows += Row.Custom(answerRow(cmd.title, cmd.subtitle) { cmd.run(ctx) }) }
            if (L.prefs.searchSettings) for (page in com.nimbus.launcher.ui.overlay.SettingsIndex.search(q).take(3)) {
                rows += Row.Custom(answerRow(page.title, page.sub, small = true) { hideKeyboard(); L.openSettings(page.id) })
            }
        }

        /** Ask AI apps you have installed (sent only when you tap). */
        private fun askRows(q: String, rows: ArrayList<Row>) {
            if (q.length < 3 || calc(q) != null) return
            val ctx = L
            for ((pkg, name) in listOf("com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini")) {
                val app = L.model.visibleApps.firstOrNull { it.pkg == pkg && !it.isWork } ?: continue
                if (app.key in L.prefs.lockedApps || ctx.packageManager.getLaunchIntentForPackage(pkg) == null) continue
                rows += Row.Custom(answerRow("Ask $name", "“$q”", small = true) {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, q).setPackage(pkg)
                    try { ctx.startActivity(send) } catch (e: Exception) { ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it) } }
                })
            }
        }
    }
}
