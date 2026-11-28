package com.nimbus.launcher.ui.pages

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.Categorizer
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassButton
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.ui.IconView
import com.nimbus.launcher.ui.overlay.SearchEngine
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.sp
import com.nimbus.launcher.util.windowRect
import kotlin.math.hypot

/** App Library: automatic category groups + searchable A–Z list (last page). */
@SuppressLint("ViewConstructor")
class AppLibraryView(private val L: Launcher) : FrameLayout(L) {
    private val scroll = ScrollView(L)
    private val col = LinearLayout(L)
    private var dirty = true
    private var list: LibraryList? = null

    init {
        col.orientation = LinearLayout.VERTICAL
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(col, LayoutParams(MATCH, WRAP))
        addView(scroll, LayoutParams(MATCH, MATCH))
    }

    fun markDirty() { dirty = true }

    /** Drops the category tiles and list (rebuilt the next time the App Library is shown). */
    fun trim() {
        closeList()
        col.removeAllViews()
        dirty = true
    }

    fun onShown() { if (dirty) rebuild() }

    fun rebuild() {
        dirty = false
        col.removeAllViews()
        val p = L.profile
        val side = 18.dp
        col.setPadding(side, L.insetTop + 12.dp, side, L.insetBottom + 30.dp)
        // Search pill + Pie Menu button side by side
        val topRow = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL }
        topRow.addView(GlassButton(L, "App Library", Glyph.SEARCH, Glass.Kind.PILL).apply {
            bold = false; alignStart = true; textColorOverride = Glass.contentColor2
            setOnClickListener { openList() }
        }, LinearLayout.LayoutParams(0, 42.dp, 1f))
        topRow.addView(GlassButton(L, "", Glyph.APPS, Glass.Kind.PILL).apply {
            setOnClickListener { L.overlays.show(com.nimbus.launcher.ui.overlay.PieMenuOverlay(L)) }
        }, LinearLayout.LayoutParams(42.dp, 42.dp).apply { leftMargin = 10.dp })
        col.addView(topRow, LinearLayout.LayoutParams(MATCH, 42.dp).apply { bottomMargin = 18.dp })

        val apps = L.model.visibleApps
        val groups = LinkedHashMap<String, List<AppInfo>>()
        groups["Suggestions"] = L.model.stats.top(apps, 8)
        groups["Recently Added"] = apps.sortedByDescending { it.firstInstall }.take(8)
        val byCat = apps.groupBy { it.libraryCategory }
        for (c in Categorizer.order) {
            val l = byCat[c] ?: continue
            if (l.isNotEmpty()) groups[c] = l.sortedByDescending { L.model.stats.score(it.key) }
        }
        val gap = 20.dp
        val tileW = (p.width - 2 * side - gap) / 2
        val entries = groups.entries.filter { it.value.isNotEmpty() }.toList()
        var i = 0
        while (i < entries.size) {
            val row = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0..1) {
                val e = entries.getOrNull(i + j) ?: break
                val cell = LinearLayout(L).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
                cell.addView(CategoryTile(L, e.key, e.value), LinearLayout.LayoutParams(tileW, tileW))
                cell.addView(TextView(L).apply {
                    text = e.key
                    setTextColor(Glass.contentColor)
                    textSize = 12.5f
                    typeface = Fonts.medium
                    gravity = Gravity.CENTER
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    if (!Glass.lightContent) setShadowLayer(4f.dp, 0f, 1f, 0x66000000)
                }, LinearLayout.LayoutParams(tileW, WRAP).apply { topMargin = 6.dp })
                row.addView(cell, LinearLayout.LayoutParams(tileW, WRAP).apply { if (j == 1) leftMargin = gap })
            }
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 16.dp })
            i += 2
        }
    }

    fun openList() {
        if (list != null) return
        val l = LibraryList(L) { closeList() }
        list = l
        addView(l, LayoutParams(MATCH, MATCH))
        l.alpha = 0f
        l.animate().alpha(1f).setDuration(180).start()
        // The list replaces the category tiles (they would show through the translucent list)
        scroll.animate().alpha(0f).setDuration(160).withEndAction { if (list != null) scroll.visibility = View.INVISIBLE }.start()
        if (L.prefs.libraryKeyboard) l.focus()
    }

    fun closeList(): Boolean {
        val l = list ?: return false
        list = null
        l.hideIme()
        l.animate().alpha(0f).setDuration(160).withEndAction { removeView(l) }.start()
        scroll.visibility = View.VISIBLE
        scroll.animate().alpha(1f).setDuration(180).start()
        return true
    }

    fun onBack(): Boolean = closeList()

    /** One App Library group: three large icons + a cluster of small icons. */
    private class CategoryTile(private val L: Launcher, private val title: String, private val apps: List<AppInfo>) : View(L) {
        private val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()
        private val slop = ViewConfiguration.get(L).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var longFired = false
        private val longPress = Runnable {
            longFired = true
            val q = quadrant(downX, downY)
            val a = appForQuadrant(q) ?: return@Runnable
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            val r = quadRect(q)
            val win = windowRect()
            L.showAppMenu(a, RectF(win.left + r.left, win.top + r.top, win.left + r.right, win.top + r.bottom), IconView.Container.LIBRARY)
        }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.register(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.unregister(this) }

        private val pad get() = width * 0.1f
        private val gap get() = width * 0.075f
        private val q get() = (width - 2 * pad - gap) / 2f
        private val clustered get() = apps.size > 4

        private fun quadRect(i: Int): RectF {
            val x = pad + (i % 2) * (q + gap)
            val y = pad + (i / 2) * (q + gap)
            return RectF(x, y, x + q, y + q)
        }

        private fun quadrant(x: Float, y: Float) = (if (x > width / 2f) 1 else 0) + (if (y > height / 2f) 2 else 0)
        private fun appForQuadrant(i: Int): AppInfo? = if (i == 3 && clustered) null else apps.getOrNull(i)

        override fun onDraw(canvas: Canvas) {
            Glass.draw(canvas, this, 0f, 0f, width.toFloat(), height.toFloat(), width * 0.2f, Glass.Kind.TILE)
            for (i in 0 until minOf(3, apps.size)) drawIcon(canvas, apps[i], quadRect(i))
            if (!clustered) {
                apps.getOrNull(3)?.let { drawIcon(canvas, it, quadRect(3)) }
            } else {
                val r = quadRect(3)
                val g2 = q * 0.1f
                val m = (q - g2) / 2f
                for (k in 0 until 4) {
                    val a = apps.getOrNull(3 + k) ?: break
                    val x = r.left + (k % 2) * (m + g2)
                    val y = r.top + (k / 2) * (m + g2)
                    drawIcon(canvas, a, RectF(x, y, x + m, y + m))
                }
            }
        }

        private fun drawIcon(c: Canvas, a: AppInfo, r: RectF) {
            L.model.icon(a.key)?.let { c.drawBitmap(it, null, r, bp) }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; longFired = false; postDelayed(longPress, 450) }
                MotionEvent.ACTION_MOVE -> if (hypot(e.x - downX, e.y - downY) > slop) removeCallbacks(longPress)
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(longPress)
                    if (!longFired && hypot(e.x - downX, e.y - downY) < slop) {
                        val qd = quadrant(e.x, e.y)
                        val a = appForQuadrant(qd)
                        if (a != null) L.launchApp(a, null)
                        else L.openCategory(title, apps.map { it.key }, windowRect())
                    }
                }
                MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
            }
            return true
        }
    }

    /** Alphabetical, searchable list of every app. */
    private class LibraryList(private val L: Launcher, private val onClose: () -> Unit) : FrameLayout(L) {
        private val input = EditText(L)
        private val scroll = ScrollView(L)
        private val col = LinearLayout(L)
        private val sections = LinkedHashMap<Char, View>()
        private val chips = ArrayList<TextView>()
        private lateinit var scrubber: View
        private val sorts = listOf("name" to "A–Z", "recent" to "Recent", "usage" to "Most Used")

        init {
            setBackgroundColor(0x40000000)
            isClickable = true
            val top = L.insetTop + 12.dp
            val bar = GlassFrame(L, Glass.Kind.PILL, 21f.dp)
            bar.addView(DrawableView(L, GlyphDrawable(Glyph.SEARCH, Glass.contentColor2, 2.4f)), LayoutParams(17.dp, 17.dp, Gravity.CENTER_VERTICAL).apply { leftMargin = 13.dp })
            input.apply {
                hint = "App Library"
                setHintTextColor(Glass.contentColor2)
                setTextColor(Glass.contentColor)
                textSize = 17f
                background = null
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                setPadding(38.dp, 0, 10.dp, 0)
            }
            bar.addView(input, LayoutParams(MATCH, MATCH))
            val row = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(bar, LinearLayout.LayoutParams(0, 42.dp, 1f))
            row.addView(TextView(L).apply {
                text = "Cancel"; setTextColor(Glass.contentColor); textSize = 17f; typeface = Fonts.medium
                setPadding(14.dp, 8.dp, 2.dp, 8.dp)
                setOnClickListener { onClose() }
            })
            addView(row, LayoutParams(MATCH, 42.dp).apply { topMargin = top; leftMargin = 16.dp; rightMargin = 14.dp })
            // realme-style sort options: by name, by install time or by usage
            val chipRow = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            for ((k, n) in sorts) {
                val c = TextView(L).apply {
                    text = n; textSize = 13.5f; typeface = Fonts.semibold; gravity = Gravity.CENTER
                    setPadding(14.dp, 0, 14.dp, 0)
                    setOnClickListener {
                        if (L.prefs.librarySort != k) {
                            L.prefs.librarySort = k
                            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            styleChips(); render(input.text.toString()); scroll.scrollTo(0, 0)
                        }
                    }
                }
                chips += c
                chipRow.addView(c, LinearLayout.LayoutParams(WRAP, 30.dp).apply { rightMargin = 8.dp })
            }
            styleChips()
            addView(chipRow, LayoutParams(MATCH, 30.dp).apply { topMargin = top + 52.dp; leftMargin = 16.dp })
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(16.dp, 4.dp, 34.dp, L.insetBottom + 60.dp)
            scroll.isVerticalScrollBarEnabled = false
            scroll.addView(col)
            addView(scroll, LayoutParams(MATCH, MATCH).apply { topMargin = top + 90.dp })
            scrubber = Scrubber(L) { ch -> sections[ch]?.let { scroll.scrollTo(0, it.top) } }
            addView(scrubber, LayoutParams(26.dp, MATCH, Gravity.END).apply { topMargin = top + 104.dp; bottomMargin = L.insetBottom + 40.dp })
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = render(s?.toString().orEmpty())
            })
            input.setOnEditorActionListener { _, _, _ ->
                SearchEngine.searchApps(L.model.visibleApps, input.text.toString(), 1).firstOrNull()?.let { L.launchApp(it, null) }
                true
            }
            render("")
        }

        private fun answerRow(title: String, sub: String, small: Boolean = false, onClick: () -> Unit): View {
            val box = LinearLayout(L).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16.dp, if (small) 10.dp else 14.dp, 16.dp, if (small) 10.dp else 14.dp)
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 18f.dp; setColor(0x33FFFFFF) }
                setOnClickListener { onClick() }
            }
            box.addView(TextView(L).apply { text = title; setTextColor(Glass.contentColor); textSize = if (small) 16f else 24f; typeface = Fonts.bold })
            box.addView(TextView(L).apply { text = sub; setTextColor(Glass.contentColor2); textSize = 13f })
            return box.also { it.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = 8.dp } }
        }

        private fun styleChips() {
            val cur = L.prefs.librarySort
            sorts.forEachIndexed { i, (k, _) ->
                val on = k == cur
                chips[i].setTextColor(if (on) (if (Glass.lightContent && !com.nimbus.launcher.util.Palette.dark) 0xFFFFFFFF.toInt() else 0xFF111111.toInt()) else Glass.contentColor)
                chips[i].background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 15f.dp
                    setColor(if (on) (if (Glass.lightContent && !com.nimbus.launcher.util.Palette.dark) 0xE6111111.toInt() else 0xF2FFFFFF.toInt()) else 0x29FFFFFF)
                }
            }
        }

        fun focus() {
            input.requestFocus()
            input.postDelayed({ (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0) }, 150)
        }

        fun hideIme() {
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        }

        private fun render(q: String) {
            col.removeAllViews()
            sections.clear()
            val sort = L.prefs.librarySort
            val apps = when {
                q.isNotBlank() -> SearchEngine.searchApps(L.model.visibleApps, q, 60)
                sort == "recent" -> L.model.visibleApps.sortedByDescending { it.firstInstall }
                sort == "usage" -> L.model.visibleApps.sortedWith(compareByDescending<AppInfo> { L.model.stats.score(it.key) }.thenBy { it.searchLabel })
                else -> L.model.visibleApps
            }
            val alpha = q.isBlank() && sort == "name"
            scrubber.visibility = if (alpha) View.VISIBLE else View.GONE
            var last: Char? = null
            for (a in apps) {
                if (alpha) {
                    val ch = a.label.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it else '#' } ?: '#'
                    if (ch != last) {
                        last = ch
                        val h = TextView(L).apply {
                            text = ch.toString(); setTextColor(Glass.contentColor2); textSize = 13f; typeface = Fonts.bold
                            setPadding(4.dp, 14.dp, 0, 4.dp)
                        }
                        col.addView(h)
                        sections[ch] = h
                    }
                }
                col.addView(AppRow(L, a), LinearLayout.LayoutParams(MATCH, 54.dp))
            }
            if (q.isNotBlank()) {
                // Answers right here: calculator, conversions, instant answers, actions
                val ctx = L
                val calc = if (L.prefs.searchCalc) com.nimbus.launcher.util.Calc.evaluate(q)?.let { "= " + com.nimbus.launcher.util.Calc.format(it) to "Calculator" } else null
                val ans = com.nimbus.launcher.ui.overlay.Answers.answer(q)?.let { it.value to it.detail }
                val conv = com.nimbus.launcher.ui.overlay.Converter.convert(ctx, q) { render(input.text.toString()) }?.let { it.value to it.detail }
                val cmd = com.nimbus.launcher.ui.overlay.QuickCommands.match(q)
                var idx = 0
                for (r in listOfNotNull(calc, ans, conv)) {
                    col.addView(answerRow(r.first, r.second) {
                        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Answer", r.first.removePrefix("= ")))
                        android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                    }, idx++)
                }
                if (cmd != null) col.addView(answerRow(cmd.title, cmd.subtitle) { cmd.run(ctx) }, idx++)
                // Ask AI apps you have installed (sent only when you tap)
                if (q.length >= 3 && calc == null) for ((pkg, name) in listOf("com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini")) {
                    if (ctx.packageManager.getLaunchIntentForPackage(pkg) == null) continue
                    col.addView(answerRow("Ask $name", "“$q”", small = true) {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, q).setPackage(pkg)
                        try { ctx.startActivity(send) } catch (e: Exception) { ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it) } }
                    })
                }
            }
            if (q.isNotBlank()) col.addView(TextView(L).apply {
                text = "Search everywhere for “$q”  ›"
                setTextColor(Glass.contentColor); textSize = 16f; typeface = Fonts.semibold
                setPadding(6.dp, 16.dp, 6.dp, 16.dp)
                setOnClickListener {
                    L.openSpotlight()
                    L.overlays.find<com.nimbus.launcher.ui.overlay.SpotlightOverlay>()?.setQuery(q)
                }
            }, 0)
        }
    }

    private class AppRow(private val L: Launcher, private val app: AppInfo) : View(L) {
        private val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16.5f.sp; typeface = Fonts.regular }
        private val rf = RectF()

        init {
            setOnClickListener { L.launchApp(app, null) }
            setOnLongClickListener {
                val win = windowRect()
                val s = 42.dp
                L.showAppMenu(app, RectF(win.left + 4.dp, win.top + (height - s) / 2, win.left + 4.dp + s, win.top + (height + s) / 2), IconView.Container.LIBRARY)
                true
            }
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(0x22FFFFFF))
            }
        }

        override fun onDraw(canvas: Canvas) {
            val s = 42f.dp
            val y = (height - s) / 2
            rf.set(4f.dp, y, 4f.dp + s, y + s)
            L.model.icon(app.key)?.let { canvas.drawBitmap(it, null, rf, bp) }
            tp.color = Glass.contentColor
            val x = 4f.dp + s + 14f.dp
            val t = TextUtils.ellipsize(app.label, android.text.TextPaint(tp), width - x - 8f.dp, TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, x, height / 2f - (tp.ascent() + tp.descent()) / 2, tp)
            tp.color = if (Glass.lightContent) 0x1A000000 else 0x1FFFFFFF
            canvas.drawRect(x, height - 1f, width.toFloat(), height.toFloat(), tp)
        }
    }

    private class Scrubber(ctx: Context, private val onPick: (Char) -> Unit) : View(ctx) {
        private val letters = ("ABCDEFGHIJKLMNOPQRSTUVWXYZ#").toCharArray()
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.semibold; textSize = 10.5f.sp }
        private var last = ' '
        override fun onDraw(canvas: Canvas) {
            p.color = Glass.contentColor
            val step = height / letters.size.toFloat()
            letters.forEachIndexed { i, c -> canvas.drawText(c.toString(), width / 2f, step * i + step * 0.75f, p) }
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            val i = (e.y / (height / letters.size.toFloat())).toInt().coerceIn(0, letters.size - 1)
            val c = letters[i]
            if (c != last) { last = c; performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); onPick(c) }
            if (e.actionMasked == MotionEvent.ACTION_UP) last = ' '
            return true
        }
    }
}
