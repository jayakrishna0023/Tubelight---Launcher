package com.nimbus.launcher.ui.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.ui.DrawableView
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GlassFrame
import com.nimbus.launcher.ui.IconGrid
import com.nimbus.launcher.ui.IconView
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Calc
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.GlyphDrawable
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.toast

/** Spotlight: pull down on the home screen. Apps, calculator, settings and web search. */
@SuppressLint("ViewConstructor")
class SpotlightOverlay(L: Launcher) : Overlay(L) {
    private val bar = GlassFrame(L, Glass.Kind.PILL, 22f.dp)
    private val input = EditText(L)
    private val cancel = TextView(L)
    private val scroll = ScrollView(L)
    private val results = LinearLayout(L)
    private var progress = 0f
    private var anim: ValueAnimator? = null
    private var topHit: AppInfo? = null

    init {
        setBackgroundColor(0x00000000)
        val top = L.insetTop + 10.dp
        val row = LinearLayout(L).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(DrawableView(L, GlyphDrawable(Glyph.SEARCH, Glass.contentColor2, 2.4f)), FrameLayout.LayoutParams(18.dp, 18.dp, Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = 13.dp })
        input.apply {
            hint = "Search"
            setHintTextColor(Glass.contentColor2)
            setTextColor(Glass.contentColor)
            textSize = 17f
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(40.dp, 0, 12.dp, 0)
            typeface = Fonts.regular
        }
        bar.addView(input, FrameLayout.LayoutParams(MATCH, MATCH))
        // Voice: say "open WhatsApp" (inspired by SwypLauncher)
        input.setPadding(40.dp, 0, 46.dp, 0)
        bar.addView(DrawableView(L, GlyphDrawable(Glyph.MIC, Glass.contentColor2, 2.2f)).apply {
            setPadding(8.dp, 8.dp, 8.dp, 8.dp)
            setOnClickListener { hideIme(); L.startVoiceSearch() }
        }, FrameLayout.LayoutParams(38.dp, 38.dp, Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = 4.dp })
        row.addView(bar, LinearLayout.LayoutParams(0, 44.dp, 1f))
        cancel.apply {
            text = "Cancel"
            setTextColor(Glass.contentColor)
            textSize = 17f
            typeface = Fonts.medium
            setPadding(14.dp, 8.dp, 4.dp, 8.dp)
            setOnClickListener { dismiss() }
        }
        row.addView(cancel, LinearLayout.LayoutParams(WRAP, WRAP))
        addView(row, LayoutParams(MATCH, 44.dp).apply { topMargin = top; leftMargin = 14.dp; rightMargin = 12.dp })

        results.orientation = LinearLayout.VERTICAL
        results.setPadding(14.dp, 6.dp, 14.dp, 40.dp)
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(results, FrameLayout.LayoutParams(MATCH, WRAP))
        scroll.clipToPadding = false
        addView(scroll, LayoutParams(MATCH, MATCH).apply { topMargin = top + 54.dp })

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { render(s?.toString() ?: "") }
        })
        input.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                val q = input.text.toString().trim()
                val hit = topHit
                if (hit != null) { L.launchApp(hit, null); dismiss(false) }
                else if (q.isNotEmpty()) openWeb(q)
                true
            } else false
        }
        scroll.setOnTouchListener(object : View.OnTouchListener {
            var downY = 0f
            @SuppressLint("ClickableViewAccessibility")
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> downY = e.y
                    MotionEvent.ACTION_MOVE -> if (e.y - downY > 12.dp) hideIme()
                }
                return false
            }
        })
        results.setOnClickListener { if (input.text.isEmpty()) dismiss() }
        render("")
        setProgress(0f)
    }

    fun setProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        alpha = progress.coerceAtLeast(0.001f)
        val t = (1f - progress)
        (getChildAt(0))?.translationY = -t * 40f.dp
        scroll.translationY = -t * 70f.dp
        setBackgroundColor(((0x38 * progress).toInt() shl 24))
    }

    private fun animateProgress(to: Float, dur: Long, end: (() -> Unit)? = null) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(progress, to).apply {
            duration = Anim.d(dur)
            interpolator = Anim.ease
            addUpdateListener { setProgress(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { end?.invoke() }
            })
            start()
        }
    }

    /** Called when the interactive pull passes the threshold. */
    fun commitOpen() {
        L.blur.animateTo(1f)
        animateProgress(1f, 240)
        focusInput()
    }

    override fun animateIn() {
        animateProgress(1f, 280)
        focusInput()
    }

    override fun animateOut(end: () -> Unit) {
        hideIme()
        animateProgress(0f, 220, end)
    }

    private fun focusInput() {
        input.requestFocus()
        input.postDelayed({
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    private fun hideIme() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
    }

    override fun onImeInset(px: Int) {
        results.setPadding(results.paddingLeft, results.paddingTop, results.paddingRight, px + 40.dp)
    }

    // ------------------------------------------------------------- results

    /** Runs the search again (new exchange rates arrived, or Contacts access was just allowed). */
    fun requery() { render(input.text?.toString() ?: "") }

    /** Puts spoken words into the search field. */
    fun setQuery(t: String) { input.setText(t); input.setSelection(t.length) }

    private fun contactRows(q: String): List<Row> {
        val out = ArrayList<Row>()
        try {
            val uri = android.net.Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, android.net.Uri.encode(q))
            context.contentResolver.query(uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null)?.use { c ->
                val seen = HashSet<Long>()
                while (c.moveToNext() && out.size < 4) {
                    if (!seen.add(c.getLong(0))) continue
                    val name = c.getString(1) ?: continue
                    val num = c.getString(2) ?: continue
                    out += Row(name, "$num · tap to call", GlyphDrawable(Glyph.PHONE, Color.WHITE, 2f), 0xFF34C759.toInt()) {
                        context.safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))); dismiss(false)
                    }
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun render(query: String) {
        results.removeAllViews()
        val q = query.trim()
        val apps = L.model.visibleApps
        if (q.isEmpty()) {
            topHit = null
            // Clipboard: only the type is checked here; the text is read when you tap (no "pasted" toast otherwise)
            val cm = context.getSystemService(ClipboardManager::class.java)
            val desc = try { cm.primaryClipDescription } catch (e: Exception) { null }
            if (desc != null && (desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN) || desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_HTML))) {
                header("Clipboard")
                card(listOf(Row("Paste from Clipboard", "Search or open what you copied", GlyphDrawable(Glyph.LIST, Color.WHITE, 2f), 0xFF8E8E93.toInt()) {
                    val t = try { cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty() } catch (e: Exception) { "" }
                    if (t.startsWith("http://") || t.startsWith("https://")) { context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(t))); dismiss(false) }
                    else if (t.isNotEmpty()) setQuery(t.take(200))
                }))
            }
            header("Suggestions")
            appGrid(L.model.stats.top(apps, 8))
            val pay = com.nimbus.launcher.model.PayApps.apps(L)
            if (pay.isNotEmpty()) { header("Payments"); appGrid(pay.take(8)) }
            return
        }
        val matches = SearchEngine.searchApps(apps, q, 13)
        topHit = matches.firstOrNull()
        if (L.prefs.searchCalc) {
            Calc.evaluate(q)?.let { v ->
                header("Calculator")
                val res = Calc.format(v)
                card(listOf(Row("= $res", q, GlyphDrawable(Glyph.CALC, Color.WHITE, 2f), 0xFFFF9500.toInt()) {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("Result", res))
                    context.toast("Copied $res")
                }), big = true)
            }
        }
        if (com.nimbus.launcher.model.PayApps.matchesQuery(q)) {
            val PA = com.nimbus.launcher.model.PayApps
            val acts = PA.actions(L).take(5)
            val pay = PA.apps(L)
            if (acts.isNotEmpty() || pay.isNotEmpty()) {
                header("Payments")
                if (acts.isNotEmpty()) card(acts.map { a -> Row(a.label, a.app.label, null, 0, appIcon = a.app) { PA.run(L, a); dismiss(false) } })
                if (pay.isNotEmpty()) appGrid(pay.take(8))
            }
        }
        if (com.nimbus.launcher.model.FoodApps.matchesQuery(q)) {
            val FA = com.nimbus.launcher.model.FoodApps
            val food = FA.apps(L)
            if (food.isNotEmpty()) {
                header("Food & Groceries")
                val acts = FA.actions(L).take(4)
                if (acts.isNotEmpty()) card(acts.map { a -> Row(a.label, a.app.label, null, 0, appIcon = a.app) { FA.run(L, a); dismiss(false) } })
                appGrid(food.take(8))
            }
        }
        Regex("^(?:note|notes|remember|jot)\\s+(.+)$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
            val t = m.groupValues[1].trim()
            header("Note")
            card(listOf(Row("Save to Notes", "“$t”", GlyphDrawable(Glyph.NOTE, Color.WHITE, 2f), 0xFFFFCC00.toInt()) {
                val cur = L.prefs.notesText
                L.prefs.notesText = if (cur.isBlank()) "• $t" else "$cur\n• $t"
                com.nimbus.launcher.ui.widgets.WidgetRegistry.refreshAll()
                context.toast("Saved to Notes")
                dismiss(false)
            }), big = true)
        }
        Answers.answer(q)?.let { a ->
            header("Answer")
            card(listOf(Row(a.value, a.detail + " · tap to copy", GlyphDrawable(Glyph.SPARKLE, Color.WHITE, 2f), 0xFFAF52DE.toInt()) {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("Answer", a.value)); context.toast("Copied ${a.value}")
            }), big = true)
        }
        QuickCommands.match(q)?.let { cmd ->
            header("Action")
            card(listOf(Row(cmd.title, cmd.subtitle, GlyphDrawable(cmd.glyph, Color.WHITE, 2f), cmd.color) { cmd.run(context); dismiss(false) }), big = true)
        }
        IconColors.queryColor(q)?.let { col ->
            val list = IconColors.matching(L, col)
            if (list.isNotEmpty()) { header(col.replaceFirstChar { it.uppercase() } + " apps"); appGrid(list.take(16)) }
        }
        val conv = Converter.convert(context, q) { if ((input.text?.toString() ?: "").trim() == q) requery() }
        conv?.let { r ->
            header("Converter")
            card(listOf(Row(r.value, r.detail, GlyphDrawable(Glyph.REFRESH, Color.WHITE, 2f), 0xFF5856D6.toInt()) {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("Result", r.value))
                context.toast("Copied ${r.value}")
            }), big = true)
        }
        topHit?.let { hit ->
            header("Top Hit")
            card(listOf(Row(hit.label, if (hit.isWork) "Work app" else "Application", null, 0, appIcon = hit) {
                L.launchApp(hit, null); dismiss(false)
            }))
        }
        if (conv == null && q.length >= 2 && q.any { it.isLetter() }) {
            if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                val people = contactRows(q)
                if (people.isNotEmpty()) { header("Contacts"); card(people) }
            } else if (!L.prefs.sp.getBoolean("contacts_asked", false)) {
                header("Contacts")
                card(listOf(Row("Search Contacts", "Find people as you type (allow once)", GlyphDrawable(Glyph.PERSON, Color.WHITE, 2f), 0xFF34C759.toInt()) {
                    L.prefs.sp.edit().putBoolean("contacts_asked", true).apply()
                    L.requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), 43)
                }))
            }
        }
        if (q.length >= 3) {
            val sc = ShortcutIndex.search(L, q)
            if (sc.isNotEmpty()) {
                header("App Actions")
                card(sc.take(4).map { (si, app) ->
                    Row((si.shortLabel ?: si.longLabel ?: "").toString(), app.label, null, 0, appIcon = app) {
                        com.nimbus.launcher.ui.HomeShortcuts.run(L, app, si)
                        dismiss(false)
                    }
                })
            }
            val pages = if (L.prefs.searchSettings) SettingsIndex.search(q) else emptyList()
            if (pages.isNotEmpty()) {
                header("Tubelight Settings")
                card(pages.take(3).map { pg -> Row(pg.title, pg.sub, GlyphDrawable(pg.glyph, Color.WHITE, 2f), pg.color) { L.openSettings(pg.id); dismiss(false) } })
            }
        }
        if (matches.size > 1) {
            header("Apps")
            appGrid(matches.drop(1).take(12))
        }
        if (L.prefs.searchSettings) {
            val st = SearchEngine.searchSettings(q)
            if (st.isNotEmpty()) {
                header("Settings")
                card(st.map { e ->
                    Row(e.title, e.subtitle, GlyphDrawable(e.glyph, Color.WHITE, 2f), e.color) {
                        if (!context.safeStart(e.intent())) context.toast("Not available on this phone")
                        dismiss(false)
                    }
                })
            }
        }
        header("Search")
        val engine = L.prefs.searchEngine
        val rows = mutableListOf(
            Row("Search ${SearchEngine.engineName(engine)}", "“$q”", GlyphDrawable(Glyph.SEARCH, Color.WHITE, 2.4f), 0xFF007AFF.toInt()) { openWeb(q) },
            Row("Wikipedia", "Quick answer for “$q”", GlyphDrawable(Glyph.INFO, Color.WHITE, 2f), 0xFF636366.toInt()) { wiki(q) },
            Row("Play Store", "Find apps for “$q”", GlyphDrawable(Glyph.PACKAGE, Color.WHITE, 2f), 0xFF34C759.toInt()) {
                if (!context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(q)}"))))
                    context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=${Uri.encode(q)}")))
                dismiss(false)
            },
            Row("YouTube", "Videos for “$q”", GlyphDrawable(Glyph.PLAY, Color.WHITE, 2f), 0xFFFF3B30.toInt()) {
                context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
                dismiss(false)
            },
            Row("Maps", "Places for “$q”", GlyphDrawable(Glyph.LOCATION, Color.WHITE, 2f), 0xFF30B0C7.toInt()) {
                context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(q)}")))
                dismiss(false)
            }
        )
        // Ask an AI app you have installed (the question is only sent when you tap)
        val ai = listOf("com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini")
            .filter { !L.isHiddenApp(it.first) && L.lockedApp(it.first) == null && context.packageManager.getLaunchIntentForPackage(it.first) != null }
        if (q.length >= 3 && ai.isNotEmpty()) {
            header("Ask AI")
            card(ai.map { (pkg, name) ->
                val app = L.model.apps.firstOrNull { it.pkg == pkg && !it.isWork }
                Row("Ask $name", "“$q”", if (app == null) GlyphDrawable(Glyph.SPARKLE, Color.WHITE, 2f) else null, 0xFF5E5CE6.toInt(), appIcon = app) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, q).setPackage(pkg)
                    if (!context.safeStart(send)) context.packageManager.getLaunchIntentForPackage(pkg)?.let { context.safeStart(it) }
                    dismiss(false)
                }
            })
        }
        card(rows)
    }

    /** Kvaesitso-style quick answer: fetched only when you tap, shown in place. */
    private fun wiki(q: String) {
        context.toast("Looking up “$q”…")
        com.nimbus.launcher.util.Exec.io.execute {
            val r = try {
                val c = java.net.URL("https://en.wikipedia.org/api/rest_v1/page/summary/" + Uri.encode(q.trim().replace(' ', '_'))).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", "TubelightLauncher (Android)")
                val o = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                Triple(o.optString("title", q), o.optString("extract", ""), o.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page"))
            } catch (e: Exception) { null }
            com.nimbus.launcher.util.Exec.main.post {
                if (r == null || r.second.isBlank()) { context.toast("No Wikipedia article for “$q”"); return@post }
                IosAlert.show(L, r.first, r.second.take(700), listOf(
                    IosAlert.Button("Close", IosAlert.CANCEL),
                    IosAlert.Button("Open Article") { r.third?.let { u -> context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(u))); dismiss(false) } }
                ))
            }
        }
    }

    private fun openWeb(q: String) {
        context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(SearchEngine.webUrl(L.prefs.searchEngine, q))))
        dismiss(false)
    }

    private fun header(t: String) {
        results.addView(TextView(context).apply {
            text = t
            setTextColor(Glass.contentColor)
            textSize = 20f
            typeface = Fonts.bold
            setPadding(6.dp, 16.dp, 0, 8.dp)
            if (!Glass.lightContent) setShadowLayer(6f.dp, 0f, 1f, 0x55000000)
        }, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun appGrid(list: List<AppInfo>) {
        if (list.isEmpty()) return
        val w = L.profile.width - 28.dp
        val cellW = w / 4
        val icon = (cellW * 0.68f).toInt().coerceAtMost(L.profile.iconSize)
        val grid = IconGrid(context, 4, cellW, icon + 34.dp)
        for (a in list) {
            val v = IconView(context, L)
            v.container = IconView.Container.SEARCH
            v.appKey = a.key
            v.iconSize = icon
            v.label = a.label
            v.icon = L.model.icon(a.key)
            v.labelSize = L.profile.labelTextSize
            v.labelColor = Glass.contentColor
            v.labelShadow = !Glass.lightContent
            grid.addView(v)
        }
        val card = GlassFrame(context, Glass.Kind.TILE, 22f.dp)
        card.setPadding(0, 10.dp, 0, 4.dp)
        card.addView(grid, FrameLayout.LayoutParams(WRAP, WRAP))
        results.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    class Row(val title: String, val sub: String?, val icon: Drawable?, val iconBg: Int, val appIcon: AppInfo? = null, val onClick: () -> Unit)

    private fun card(rows: List<Row>, big: Boolean = false) {
        val card = GlassFrame(context, Glass.Kind.TILE, 18f.dp)
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        rows.forEachIndexed { i, r ->
            if (i > 0) col.addView(View(context).apply { setBackgroundColor(if (Glass.lightContent) 0x1A000000 else 0x26FFFFFF) },
                LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = 60.dp })
            col.addView(rowView(r, big), LinearLayout.LayoutParams(MATCH, if (big) 76.dp else 58.dp))
        }
        card.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        results.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun rowView(r: Row, big: Boolean): View {
        val ctx = context
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12.dp, 0, 12.dp, 0)
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(0x22FFFFFF))
            }
            setOnClickListener { r.onClick() }
        }
        val iconSize = 36.dp
        if (r.appIcon != null) {
            val iv = object : View(ctx) {
                val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                override fun onDraw(canvas: android.graphics.Canvas) {
                    L.model.icon(r.appIcon.key)?.let { canvas.drawBitmap(it, null, android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat()), p) }
                }
            }
            row.addView(iv, LinearLayout.LayoutParams(iconSize, iconSize))
        } else {
            val box = FrameLayout(ctx).apply {
                background = GradientDrawable().apply { cornerRadius = 9f.dp; setColor(r.iconBg) }
            }
            box.addView(DrawableView(ctx, r.icon), FrameLayout.LayoutParams(20.dp, 20.dp, Gravity.CENTER))
            row.addView(box, LinearLayout.LayoutParams(iconSize, iconSize))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(12.dp, 0, 0, 0) }
        texts.addView(TextView(ctx).apply {
            text = r.title
            setTextColor(Glass.contentColor)
            textSize = if (big) 24f else 16f
            typeface = if (big) Fonts.semibold else Fonts.medium
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (!r.sub.isNullOrEmpty()) texts.addView(TextView(ctx).apply {
            text = r.sub
            setTextColor(Glass.contentColor2)
            textSize = 13f
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
        return row
    }
}
