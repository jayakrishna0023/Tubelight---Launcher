package com.nimbus.launcher.settings

import android.app.Activity
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.nimbus.launcher.BuildConfig
import com.nimbus.launcher.NimbusApp
import com.nimbus.launcher.icons.Shapes
import com.nimbus.launcher.model.HomeLayout
import com.nimbus.launcher.nimbus
import com.nimbus.launcher.optimizer.OptimizerActivity
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.overlay.SearchEngine
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.AppLock
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Fonts
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Glyphs
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.toast
import org.json.JSONObject

/** iOS Settings-style configuration app for Tubelight. */
class SettingsActivity : Activity() {
    internal lateinit var app: NimbusApp
    internal val prefs: Prefs get() = app.prefs
    private lateinit var ui: Ui
    private lateinit var container: FrameLayout
    private lateinit var navTitle: TextView
    private lateinit var navBack: TextView
    private lateinit var navBar: FrameLayout
    private val stack = ArrayList<Pair<String, String>>() // (id, title)
    private var insetTop = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = nimbus
        app.applyGlobals()
        ui = Ui(this)
        window.setDecorFitsSystemWindows(false)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Palette.groupedBg) }
        navBar = FrameLayout(this).apply { setBackgroundColor(Palette.groupedBg) }
        navBack = TextView(this).apply {
            maxWidth = 74.dp
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 17f; setTextColor(Palette.accent); gravity = Gravity.CENTER_VERTICAL
            setPadding(8.dp, 0, 16.dp, 0)
            setOnClickListener { pop() }
        }
        navTitle = TextView(this).apply {
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(12, 17, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            textSize = 17f; typeface = Fonts.semibold; setTextColor(Palette.text); gravity = Gravity.CENTER }
        navBar.addView(navTitle, FrameLayout.LayoutParams(MATCH, 44.dp, Gravity.BOTTOM).apply { leftMargin = 74.dp; rightMargin = 74.dp })
        navBar.addView(navBack, FrameLayout.LayoutParams(WRAP, 44.dp, Gravity.BOTTOM or Gravity.START))
        root.addView(navBar, LinearLayout.LayoutParams(MATCH, 44.dp))
        container = FrameLayout(this)
        root.addView(container, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, ins ->
            val safe = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            root.setPadding(safe.left, 0, safe.right, 0)
            val t = safe.top
            val b = maxOf(safe.bottom, ins.getInsets(WindowInsets.Type.ime()).bottom)
            insetTop = t
            navBar.layoutParams = navBar.layoutParams.apply { height = 44.dp + t }
            container.setPadding(0, 0, 0, b)
            ins
        }
        window.insetsController?.setSystemBarsAppearance(
            if (Palette.dark) 0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
        stack += "root" to "Settings"
        val first = intent.getStringExtra("page")
        if (first != null && !guarded(first)) stack += first to titleFor(first)
        render(false)
        if (first != null && guarded(first)) push(first)
    }

    override fun onResume() {
        super.onResume()
        if (::container.isInitialized && container.childCount > 0) refresh()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (IosAlert.dismissTop(this)) return
        if (stack.size > 1) pop() else super.onBackPressed()
    }

    internal fun push(id: String) = AppLock.guard(this, titleFor(id), guarded(id)) {
        if (stack.last().first != id) {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(container.windowToken, 0)
            stack += id to titleFor(id)
            render(true, forward = true)
        }
    }

    /** Pages that say or change which apps are locked or hidden. */
    private fun guarded(id: String) = (id == "applock" && prefs.lockedApps.isNotEmpty()) ||
        (id == "hidden" && (prefs.hiddenApps.isNotEmpty() || prefs.lockedApps.isNotEmpty()))

    /** They close when you leave Settings, so coming back asks again. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && stack.size > 1 && guarded(stack.last().first)) { stack.removeAt(stack.size - 1); render(false) }
    }

    private fun pop() {
        if (stack.size <= 1) { finish(); return }
        stack.removeAt(stack.size - 1)
        render(true, forward = false)
    }

    private fun render(animate: Boolean, forward: Boolean = true) {
        val (id, title) = stack.last()
        val view = build(id)
        navTitle.text = if (id == "root") "" else title
        navBack.text = "\u2039 Back"
        navBack.visibility = if (stack.size > 1) View.VISIBLE else View.INVISIBLE
        val old = if (container.childCount > 0) container.getChildAt(0) else null
        container.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        if (animate && old != null) {
            val w = container.width.toFloat()
            view.translationX = if (forward) w else -w * 0.3f
            view.animate().translationX(0f).setDuration(Anim.d(300)).setInterpolator(Anim.ease).start()
            old.animate().translationX(if (forward) -w * 0.3f else w).setDuration(Anim.d(300)).setInterpolator(Anim.ease)
                .withEndAction { container.removeView(old) }.start()
        } else if (old != null) container.removeView(old)
    }

    internal fun refresh() {
        val sv = container.getChildAt(container.childCount - 1) as? android.widget.ScrollView
        val y = sv?.scrollY ?: 0
        render(false)
        // Restore the position once the new page is laid out (a plain post ran before layout and snapped to the top)
        val nsv = container.getChildAt(container.childCount - 1) as? android.widget.ScrollView ?: return
        nsv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean { nsv.viewTreeObserver.removeOnPreDrawListener(this); nsv.scrollTo(0, y); return true }
        })
    }

    private fun titleFor(id: String) = when (id) {
        "shake" -> "Shake for Pay & Log"; "money" -> "Money"; "extras" -> "Layouts & Shortcuts"; "look" -> "Look & Feel"; "fit" -> "Fit This Phone"
        "home" -> "Home Screen"; "dock" -> "Dock"; "icons" -> "App Icons"; "collection" -> "Wallpaper collection"; "wallpaper" -> "Wallpaper"
        "appearance" -> "Appearance"; "gestures" -> "Gestures"; "today" -> "Today View"; "library" -> "App Pages"
        "search" -> "Search"; "badges" -> "Notification Badges"; "hidden" -> "Hidden Apps"; "performance" -> "Performance"
        "backup" -> "Backup & Restore"; "about" -> "About"; "effects" -> "Page Transition"; "applock" -> "App Lock"; "island" -> "Dynamic Island"; "shortcuts" -> "Shortcut Apps"; "modes" -> "Modes & Automation"; "musicapp" -> "Music App"; "payapp" -> "Payment App"; "mindful" -> "Mindful Pause & Focus"; "setup" -> "Setup & Home Style"; "keepalive" -> "Keep Tubelight Running"
        else -> if (id.startsWith("gesture:")) gestureTitle(id.removePrefix("gesture:")) else "Settings"
    }

    private fun build(id: String): View = when {
        id == "root" -> rootPage()
        id == "home" -> homePage()
        id == "dock" -> dockPage()
        id == "icons" -> iconsPage()
        id == "collection" -> wallpaperPage(collection = true)
        id == "wallpaper" -> wallpaperPage()
        id == "appearance" -> appearancePage()
        id == "gestures" -> gesturesPage()
        id.startsWith("gesture:") -> gestureChoicePage(id.removePrefix("gesture:"))
        id == "today" -> todayPage()
        id == "library" -> AppPagesSettings.build(this, ui)
        id == "search" -> searchPage()
        id == "badges" -> badgesPage()
        id == "hidden" -> hiddenPage()
        id == "performance" -> performancePage()
        id == "backup" -> backupPage()
        id == "about" -> aboutPage()
        id == "effects" -> effectsPage()
        id == "applock" -> appLockPage()
        id == "island" -> IslandSettings.build(this, ui)
        id == "shake" -> MoneySettings.shakePage(this, ui)
        id == "money" -> MoneySettings.build(this, ui)
        id == "extras" -> HomeExtrasSettings.build(this, ui)
        id == "look" -> LookSettings.build(this, ui)
        id == "fit" -> PhoneFitSettings.build(this, ui)
        id == "shortcuts" -> shortcutsPage()
        id == "modes" -> modesPage()
        id == "musicapp" -> musicAppPage()
        id == "payapp" -> payAppPage()
        id == "mindful" -> mindfulPage()
        id == "setup" -> setupPage()
        id == "keepalive" -> keepAlivePage()
        else -> rootPage()
    }

    // ------------------------------------------------------------- pages

    private fun rootPage(): View {
        val (sv, col) = ui.page()
        ui.largeTitle(col, "Settings")
        SettingsSearch.attach(this, ui, col)
        val shortcuts = LinearLayout(this)
        fun shortcut(name: String, icon: Glyph, tint: Int, page: String) {
            shortcuts.addView(TextView(this).apply {
                text = name
                gravity = Gravity.CENTER
                typeface = Fonts.medium
                textSize = 13f
                setTextColor(Palette.text)
                val symbol = com.nimbus.launcher.util.GlyphDrawable(icon, tint)
                symbol.setBounds(0, 0, 24.dp, 24.dp)
                setCompoundDrawables(null, symbol, null, null)
                compoundDrawablePadding = 6.dp
                setPadding(2.dp, 12.dp, 2.dp, 12.dp)
                minHeight = 72.dp
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf((tint and 0xffffff) or 0x22000000),
                    null, android.graphics.drawable.ColorDrawable(Color.WHITE))
                setOnClickListener { push(page) }
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        shortcut("Layouts", Glyph.GRID, Palette.blue, "extras")
        shortcut("Style", Glyph.PALETTE, Palette.pink, "look")
        shortcut("Island", Glyph.SPARKLE, Palette.purple, "island")
        shortcut("Shake", Glyph.VIBRATE, Palette.indigo, "shake")
        ui.custom(ui.group(col, topGap = false), shortcuts, 4.dp, 0)
        val card = ui.group(col)
        val isDefault = SysActions.isDefaultHome(this)
        val iconBmp = drawableBitmap(R_ICON)
        ui.row(card, null, 0, "Tubelight Launcher", null, false, bitmap = iconBmp,
            subtitle = if (isDefault) "Your Home app · v${BuildConfig.VERSION_NAME}" else "Not your Home app yet")
        if (!isDefault) ui.row(card, Glyph.HOME, Palette.blue, "Set as Default Home App", titleColor = Palette.accent) {
            SysActions.requestDefaultHome(this, 1)
        }

        val g0 = ui.group(col)
        ui.row(g0, Glyph.SPARKLE, Palette.purple, "Setup & Home Style") { push("setup") }

        val g1 = ui.group(col, "Home and appearance")
        ui.row(g1, Glyph.GRID, Palette.blue, "Home Screen", "${prefs.gridCols}×${prefs.gridRows}") { push("home") }
        ui.row(g1, Glyph.APPS, Palette.orange, "Layouts & Shortcuts") { push("extras") }
        ui.row(g1, Glyph.DOCK, Palette.indigo, "Dock", if (prefs.dockEnabled) "${prefs.dockCount} icons" else "Off") { push("dock") }
        ui.row(g1, Glyph.SHAPE, Palette.pink, "App Icons", Shapes.label(prefs.iconShape).substringBefore(" (")) { push("icons") }
        ui.row(g1, Glyph.WALLPAPER, Palette.cyan, "Wallpaper") { push("wallpaper") }
        ui.row(g1, Glyph.PALETTE, Palette.purple, "Appearance", themeLabel()) { push("appearance") }
        ui.row(g1, Glyph.SPARKLE, Palette.pink, "Look & Feel") { push("look") }
        ui.row(g1, Glyph.PHONE, Palette.blue, "Fit This Phone") { push("fit") }

        val g2 = ui.group(col, "Actions and navigation")
        ui.row(g2, Glyph.SPARKLE, Palette.graphite, "Dynamic Island", if (prefs.islandEnabled) "On" else "Off") { push("island") }
        ui.row(g2, Glyph.QR, Palette.green, "Money") { push("money") }
        ui.row(g2, Glyph.MOON, Palette.indigo, "Modes & Automation", com.nimbus.launcher.util.Modes.title(com.nimbus.launcher.util.Modes.current(this))) { push("modes") }
        ui.row(g2, Glyph.GESTURE, Palette.orange, "Gestures") { push("gestures") }
        ui.row(g2, Glyph.WIDGET, Palette.blue, "Today View", if (prefs.todayEnabled) "On" else "Off") { push("today") }
        ui.row(g2, Glyph.APPS, Palette.indigo, "App Pages", if (prefs.libraryEnabled) "On" else "Off") { push("library") }
        ui.row(g2, Glyph.SEARCH, Palette.gray, "Search", SearchEngine.engineName(prefs.searchEngine)) { push("search") }

        val g3 = ui.group(col, "Privacy and focus")
        ui.row(g3, Glyph.BELL, Palette.red, "Notification Badges", if (SysActions.notificationAccessGranted(this)) "On" else "Off") { push("badges") }
        ui.row(g3, Glyph.EYE_OFF, Palette.graphite, "Hidden Apps", prefs.hiddenApps.size.toString()) { push("hidden") }
        ui.row(g3, Glyph.FINGERPRINT, Palette.green, "App Lock", prefs.lockedApps.size.toString()) { push("applock") }
        ui.row(g3, Glyph.HOURGLASS, Palette.indigo, "Mindful Pause & Focus", if (prefs.focusMode) "Focus on" else if (prefs.mindfulApps.isEmpty()) "Off" else prefs.mindfulApps.size.toString()) { push("mindful") }

        val g4 = ui.group(col, "Device and performance")
        ui.row(g4, Glyph.SPEED, Palette.green, "Performance", animLabel(prefs.animSpeed)) { push("performance") }
        ui.row(g4, Glyph.SHIELD, Palette.green, "Keep Tubelight Running", if (prefs.homeGuard) "On" else "Off") { push("keepalive") }
        ui.row(g4, Glyph.HEART, Palette.green, "Device Care") { startActivity(Intent(this, OptimizerActivity::class.java)) }

        val g5 = ui.group(col, "Manage Tubelight")
        ui.row(g5, Glyph.DOWNLOAD, Palette.blue, "Backup & Restore") { push("backup") }
        ui.row(g5, Glyph.REFRESH, Palette.orange, "Restart Launcher") { SysActions.restartLauncher(this) }
        ui.row(g5, Glyph.INFO, Palette.gray, "About") { push("about") }
        ui.footer(col, if (SystemInfo.isNarzo50Pro()) "Tuned for your realme narzo 50 Pro 5G: 90 Hz, Dimensity 920, 1080 × 2400." else "Tuned for realme narzo 50 Pro 5G (works on any Android 12+ phone).")
        return sv
    }

    private fun homePage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Layout")
        ui.row(g, Glyph.GRID, Palette.blue, "Grid & spacing", "${prefs.gridCols}\u00d7${prefs.gridRows}") { push("fit") }
        ui.switchRow(g, Glyph.LOCK, Palette.red, "Lock Home Screen Layout", prefs.lockLayout) { prefs.lockLayout = it }
        ui.row(g, Glyph.MIRROR, Palette.indigo, "Page Transition", effectLabel(prefs.pageEffect)) { push("effects") }
        ui.switchRow(g, Glyph.CLOCK, Palette.orange, "Live Clock & Calendar Icons", prefs.dynamicIcons, "The Clock icon ticks and Calendar shows today's date") { prefs.dynamicIcons = it }
        ui.switchRow(g, Glyph.GESTURE, Palette.blue, "Reachability", prefs.reach, "Swipe down on the lower half of the Home Screen to bring the top icons within thumb reach") { prefs.reach = it }
        ui.switchRow(g, Glyph.SPARKLE, Palette.blue, "Blue Dot on New Apps", prefs.newDot, "Marks newly installed apps until you open them") { prefs.newDot = it }
        ui.footer(col, "Long-press an empty area, or pinch in with two fingers, to jiggle icons. Drag an app onto another to make a folder, or to the screen edge to move it to another page. Long-press a folder › Make Large Folder to open its apps with one tap.")

        ui.header(col, "App names")
        val gN = ui.group(col, topGap = false)
        val names = listOf("hidden", "small", "default", "large")
        val segN = IosSegmented(this, listOf("Off", "Small", "Default", "Large"))
        segN.selected = if (!prefs.showLabels) 0 else names.indexOf(prefs.labelSize).let { if (it <= 0) 2 else it }
        segN.onChange = { i ->
            if (i == 0) prefs.showLabels = false else { prefs.labelSize = names[i]; prefs.showLabels = true }
        }
        ui.custom(gN, segN)

        val g2 = ui.group(col, "Newly downloaded apps")
        ui.checkRow(g2, "Add to Home Screen", prefs.newAppsToHome) { prefs.newAppsToHome = true; refresh() }
        ui.checkRow(g2, "App Library Only", !prefs.newAppsToHome) { prefs.newAppsToHome = false; refresh() }

        val g3 = ui.group(col)
        ui.row(g3, Glyph.GRID, Palette.graphite, "Nothing-Style Home Screen", subtitle = "Dot clock, Smart Stack, shortcuts, Quick Toggles, Modes and Screen Time; apps move to the App Library", chevron = false) {
            IosAlert.show(this, "Nothing-Style Home Screen?", "Your Home Screen becomes two clean pages: a dot-matrix clock, a Smart Stack that changes through the day and big app shortcuts, then Quick Toggles, Modes and Screen Time. Every app stays installed and lives in the App Library (swipe up).", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Apply") { app.model.nothingHome(); bump(); toast("Nothing-style Home Screen applied") }
            ))
        }
        ui.row(g3, Glyph.QR, Palette.green, "Payment App", run {
            val list = app.model.visibleApps.filter { !it.isWork && com.nimbus.launcher.model.PayApps.isPayment(it.pkg, it.label) }
            (list.firstOrNull { it.pkg == prefs.payApp } ?: list.firstOrNull())?.label ?: "None"
        }) { push("payapp") }
        ui.row(g3, Glyph.CALENDAR, Palette.red, "Add At a Glance", subtitle = "Date, weather and what's next, right on your wallpaper", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.GLANCE, 4, 1); bump(); toast("At a Glance added to Home")
        }
        val calOk = checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ui.row(g3, Glyph.CALENDAR, Palette.orange, "Calendar Events in At a Glance", if (calOk) "Allowed" else "Off", chevron = !calOk) {
            if (!calOk) requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), 44)
        }
        ui.row(g3, Glyph.GRID, Palette.graphite, "Add Empty Space", subtitle = "Push widgets down to place them anywhere, even the middle", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.SPACER, 4, 1); bump(); toast("Empty space added. Hold it to resize or drag it")
        }
        ui.row(g3, Glyph.BELL, Palette.red, "Add Mail Widget", subtitle = "Read your latest emails on the Home Screen", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.MAIL, 4, 2); bump(); toast("Mail widget added to Home")
        }
        ui.row(g3, Glyph.BELL, Palette.red, "Add Notifications Widget", subtitle = "Your latest notifications on the Home Screen", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.NOTIFS, 4, 2); bump(); toast("Notifications widget added to Home")
        }
        ui.row(g3, Glyph.SEARCH, Palette.blue, "Add Google Search Bar", subtitle = "A slim search bar at the top of your first page", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.SEARCH, 4, 1); bump(); toast("Google search bar added to Home")
        }
        ui.row(g3, Glyph.QR, Palette.green, "Add Pay Widget", subtitle = "Scan & Pay and your UPI apps on your first page", chevron = false) {
            app.model.addWidgetToTop(com.nimbus.launcher.model.Widgets.PAY, 4, 1); bump(); toast("Pay widget added to Home")
        }
        ui.row(g3, Glyph.MUSIC, Palette.pink, "Music App", com.nimbus.launcher.media.MusicApp.label(this)) { push("musicapp") }
        ui.row(g3, Glyph.APPS, Palette.blue, "Shortcut Apps", if (prefs.shortcutApps.isBlank()) "Automatic" else "${prefs.shortcutApps.split(',').count { it.isNotBlank() }} apps") { push("shortcuts") }
        ui.row(g3, Glyph.SPARKLE, Palette.blue, "Clean Up Home Screen", subtitle = "Only widgets and the dock; every app moves to the App Library", chevron = false) {
            IosAlert.show(this, "Clean Up Home Screen?", "All app icons leave your Home Screen and live in the App Library (swipe up). Weather, Music and other live widgets fill the first page. Apps stay installed.", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Clean Up") { app.model.cleanHome(BuildConfig.NOTIFICATIONS); bump(); toast("Home Screen cleaned up") }
            ))
        }
        ui.row(g3, null, 0, "Reset Home Screen Layout", titleColor = Palette.red, chevron = false) {
            IosAlert.show(this, "Reset Home Screen?", "Your Home Screen will be rebuilt. Apps stay installed and remain in the App Library.", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Reset", IosAlert.DESTRUCTIVE) { app.model.resetLayout(); bump(); toast("Home Screen reset") }
            ))
        }
        return sv
    }

    private fun dockPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col)
        ui.switchRow(g, Glyph.DOCK, Palette.indigo, "Show Dock", prefs.dockEnabled) { prefs.dockEnabled = it }
        ui.switchRow(g, Glyph.DOCK, Palette.gray, "Dock Background", prefs.sp.getBoolean("dock_shelf", true), "Off: icons sit on the wallpaper, like Pixel.") { prefs.sp.edit().putBoolean("dock_shelf", it).apply() }
        ui.header(col, "Icons in dock")
        val g2 = ui.group(col, topGap = false)
        val seg = IosSegmented(this, listOf("4", "5"))
        seg.selected = if (prefs.dockCount >= 5) 1 else 0
        seg.onChange = { prefs.dockCount = if (it == 1) 5 else 4 }
        ui.custom(g2, seg)
        ui.footer(col, "Drag apps or folders in and out of the dock while the icons jiggle.")

        // Pick dock apps from a list
        val max = prefs.dockCount
        val chosen = app.model.dockKeys().toMutableList()
        val g3 = ui.group(col, "Dock apps (up to $max, in the order you pick)")
        ui.row(g3, Glyph.REFRESH, Palette.blue, "Phone, Messages, Browser, Camera", subtitle = "Reset to the usual dock", chevron = false) {
            app.model.setDock(app.model.defaultDockKeys()); bump(); toast("Dock reset"); refresh()
        }
        val g4 = ui.group(col)
        val apps = app.model.visibleApps.filter { !it.isWork }
        val ordered = chosen.mapNotNull { k -> apps.firstOrNull { it.key == k } } + apps.filter { it.key !in chosen }
        for (a in ordered) {
            val idx = chosen.indexOf(a.key)
            ui.checkRow(g4, if (idx >= 0) "${idx + 1}.  ${a.label}" else a.label, idx >= 0, bitmap = app.model.icon(a.key)) {
                if (idx >= 0) chosen.removeAt(idx) else if (chosen.size < max) chosen += a.key else toast("The dock holds $max apps. Remove one first.")
                app.model.setDock(chosen); bump(); refresh()
            }
        }
        return sv
    }

    private fun iconsPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Size")
        val label = TextView(this).apply { textSize = 15f; setTextColor(Palette.text2); text = "${prefs.iconScale}%" }
        val slider = IosSlider(this).apply {
            value = (prefs.iconScale - 80) / 40f
            onChange = { v -> label.text = "${(80 + v * 40).toInt()}%" }
            onRelease = { v -> prefs.iconScale = (80 + v * 40).toInt() }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(slider, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(label, LinearLayout.LayoutParams(56.dp, WRAP).apply { leftMargin = 8.dp })
        ui.custom(g, row)

        val g2 = ui.group(col, "Style")
        val styles = listOf("default", "dark", "tinted")
        val seg = IosSegmented(this, listOf("Default", "Dark", "Tinted"))
        seg.selected = styles.indexOf(prefs.iconStyle).coerceAtLeast(0)
        seg.onChange = { prefs.iconStyle = styles[it]; refresh() }
        ui.custom(g2, seg)
        if (prefs.iconStyle == "tinted") {
            val tints = listOf(0xFF9AD0FF.toInt(), 0xFFFFC56B.toInt(), 0xFFFF8FA3.toInt(), 0xFFB8F28B.toInt(), 0xFFD6B4FF.toInt(), 0xFFFFFFFF.toInt(), 0xFF7FE7DC.toInt())
            ui.custom(g2, ColorDots(tints, prefs.iconTint) { prefs.iconTint = it; refresh() })
        }
        ui.footer(col, "Dark and Tinted use Android 13 themed (monochrome) icons when the app provides them, like iOS 18.")

        val g3 = ui.group(col, "Shape")
        for (s in Shapes.all) ui.checkRow(g3, Shapes.label(s), prefs.iconShape == s) { prefs.iconShape = s; refresh() }

        val g4 = ui.group(col, "Icon pack")
        ui.checkRow(g4, "None (Tubelight icons)", prefs.iconPack.isEmpty()) { prefs.iconPack = ""; refresh() }
        val packs = app.icons.packs.installed()
        for (p in packs) ui.checkRow(g4, p.label, prefs.iconPack == p.pkg) { prefs.iconPack = p.pkg; refresh() }
        ui.footer(col, if (packs.isEmpty()) "Install any ADW / Nova compatible icon pack from the Play Store and it will appear here." else "Icons missing from the pack keep the selected shape.")
        return sv
    }

    private fun wallpaperPage(collection: Boolean = false): View {
        val (sv, col) = ui.page()
        com.nimbus.launcher.wallpaper.WallpaperGallery.add(this, col, ui, prefs, solidsOnly = !collection) {
            bump(Prefs.K.WALLPAPER_VERSION)
            refresh()
        }
        if (collection) return sv
        val g = ui.group(col, "More backgrounds")
        ui.row(g, Glyph.WALLPAPER, Palette.cyan, "Choose from Photos", if (prefs.wallpaperMode == "photo") "In use" else null) { pickPhoto() }
        ui.checkRow(g, "Use System Wallpaper", prefs.wallpaperMode == "system", "Use the background set on your phone") {
            prefs.wallpaperMode = "system"; refresh()
        }
        ui.row(g, Glyph.GRID, Palette.indigo, "Wallpaper collection") { push("collection") }
        val fxNow = prefs.sp.getString("wall_fx", "off") ?: "off"
        val gfx = ui.group(col, "Live effects")
        for ((id, label) in listOf("off" to "Off", "weather" to "Match the weather", "rain" to "Rain", "snow" to "Snow", "stars" to "Stars", "glow" to "Floating light"))
            ui.checkRow(gfx, label, fxNow == id) { prefs.sp.edit().putString("wall_fx", id).apply(); refresh() }
        ui.footer(col, "Runs only while the Home Screen is showing, at a battery-friendly 30 fps, and pauses in Battery Saver.")
        val DW = com.nimbus.launcher.util.DailyWallpaper
        val gd = ui.group(col, "Daily wallpaper")
        ui.switchRow(gd, Glyph.WALLPAPER, Palette.cyan, "New Wallpaper Every Day", DW.enabled(this), "Bing's photo of the day, changed when you open Home") { DW.setEnabled(this, it); if (it) toast("Getting today's photo…") }
        if (DW.enabled(this)) ui.row(gd, Glyph.REFRESH, Palette.blue, "Get Today's Photo Now", chevron = false) {
            toast("Getting today's photo…"); DW.apply(this) { ok -> toast(if (ok) "Wallpaper updated" else "Couldn't get the photo. Check your internet.") }
        }
        ui.footer(col, "Inspired by Olauncher. Only bing.com is contacted, once a day, and only when this is on.")
        val g2 = ui.group(col, "Glass")
        val slider = IosSlider(this).apply { value = prefs.glassBlur / 100f; onRelease = { prefs.glassBlur = (it * 100).toInt() } }
        ui.custom(g2, slider)
        ui.switchRow(g2, Glyph.MOON, Palette.indigo, "Dim Wallpaper in Dark Mode", prefs.wallpaperDimDark) { prefs.wallpaperDimDark = it }
        ui.switchRow(g2, Glyph.PHONE, Palette.blue, "Perspective Zoom", prefs.perspective, "Wallpaper moves slightly as you tilt the phone") { prefs.perspective = it }
        val g3 = ui.group(col)
        ui.row(g3, Glyph.LOCK, Palette.blue, "Also Set on Lock Screen & System", chevron = false) {
            if (prefs.wallpaperMode == "system") { toast("Already using the system wallpaper"); return@row }
            toast("Applying wallpaper…")
            Exec.bg.execute {
                val ok = app.wallpapers.applyToSystem(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                runOnUiThread { toast(if (ok) "Wallpaper applied to lock screen" else "Couldn't set wallpaper") }
            }
        }
        return sv
    }

    private fun appearancePage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Theme")
        for ((k, n) in listOf("auto" to "Automatic", "light" to "Light", "dark" to "Dark")) ui.checkRow(g, n, prefs.theme == k) {
            prefs.theme = k; app.applyGlobals(); recreate()
        }
        val g2 = ui.group(col, "Accent color")
        ui.custom(g2, ColorDots(Palette.accentChoices.map { it.second }, prefs.accent) { prefs.accent = it; app.applyGlobals(); recreate() })
        val gy = ui.group(col)
        ui.switchRow(gy, Glyph.SPARKLE, Palette.purple, "Match Wallpaper Colours", prefs.materialYou, "Material You: the accent follows your wallpaper, like Pixel and PixelOS.") {
            prefs.materialYou = it; app.applyGlobals(); recreate()
        }
        val g3 = ui.group(col, "Widgets")
        ui.row(g3, Glyph.SHAPE, Palette.indigo, "Widget look", com.nimbus.launcher.ui.WidgetLook.ALL.firstOrNull { it.first == prefs.widgetStyle }?.second) { push("look") }
        val g4 = ui.group(col)
        ui.switchRow(g4, Glyph.EYE, Palette.gray, "Reduce Transparency", prefs.reduceTransparency, "Solid panels instead of blur. Saves a little battery.") { prefs.reduceTransparency = it }
        return sv
    }

    private val gestureKeys = listOf(
        Prefs.K.G_SWIPE_DOWN to "Swipe Down",
        Prefs.K.G_SWIPE_DOWN_RIGHT to "Swipe Down (top right)",
        Prefs.K.G_SWIPE_DOWN_LEFT to "Swipe Down (top left)",
        Prefs.K.G_SWIPE_LEFT to "Swipe Left",
        Prefs.K.G_SWIPE_RIGHT to "Swipe Right",
        Prefs.K.G_SWIPE_UP to "Swipe Up",
        Prefs.K.G_DOUBLE_TAP to "Double Tap",
        Prefs.K.G_PINCH_IN to "Pinch In",
        Prefs.K.G_PINCH_OUT to "Pinch Out (spread)",
        Prefs.K.G_TWO_UP to "Two-Finger Swipe Up",
        Prefs.K.G_TWO_DOWN to "Two-Finger Swipe Down",
        Prefs.K.G_TWO_LEFT to "Two-Finger Swipe Left",
        Prefs.K.G_TWO_RIGHT to "Two-Finger Swipe Right"
    )
    internal val actions = listOf(
        "notifications" to "realme Notifications", "quicksettings" to "realme Quick Settings", "spotlight" to "Spotlight Search", "control" to "Tubelight Control Center", "notifcenter" to "Tubelight Notification Centre",
        "library" to "App Library", "today" to "Today View",
        "lock" to "Lock Screen", "recents" to "Recent Apps", "edit" to "Edit Home Screen", "pie" to "Pie Menu (favourite apps)",
        "widgets" to "Add Widget", "camera" to "Camera", "torch" to "Torch", "assistant" to "Assistant", "voice" to "Voice Search",
        "focus" to "Focus Mode On/Off", "paylog" to "Pay & Log", "money" to "Money History", "scanpay" to "Scan & Pay",
        "care" to "Device Care", "settings" to "Tubelight Settings", "none" to "Nothing"
    )

    private fun actionLabel(a: String) = when {
        a == "page" -> "Change Page"
        a.startsWith("app:") -> app.model.app(a.removePrefix("app:"))?.label ?: "App"
        a.startsWith("pkg:") -> app.model.apps.firstOrNull { it.pkg == a.removePrefix("pkg:") }?.label ?: "Change Page"
        else -> actions.firstOrNull { it.first == a }?.second ?: a
    }
    private fun gestureTitle(k: String) = gestureKeys.firstOrNull { it.first == k }?.second ?: "Gesture"
    private fun gestureValue(k: String) = prefs.sp.getString(k, defaultFor(k)) ?: "none"
    private fun defaultFor(k: String) = when (k) {
        Prefs.K.G_SWIPE_DOWN -> "notifications"; Prefs.K.G_SWIPE_DOWN_RIGHT -> "quicksettings"; Prefs.K.G_SWIPE_UP -> "library"
        Prefs.K.G_SWIPE_DOWN_LEFT -> "notifications"
        Prefs.K.G_SWIPE_LEFT -> "pkg:com.whatsapp"
        Prefs.K.G_SWIPE_RIGHT -> "pkg:com.android.chrome"
        Prefs.K.G_PINCH_IN -> "edit"
        Prefs.K.G_PINCH_OUT -> "widgets"
        Prefs.K.G_TWO_UP -> "control"
        Prefs.K.G_TWO_DOWN -> if (BuildConfig.NOTIFICATIONS) "notifcenter" else "notifications"
        Prefs.K.G_TWO_LEFT -> "paylog"
        Prefs.K.G_TWO_RIGHT -> "money"
        else -> if (BuildConfig.GESTURES) "lock" else "none"
    }

    private fun gesturesPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Home screen gestures")
        for ((k, n) in gestureKeys) ui.row(g, null, 0, n, actionLabel(gestureValue(k))) { push("gesture:$k") }
        val gh = ui.group(col)
        ui.switchRow(gh, Glyph.GESTURE, Palette.orange, "Live Hint", prefs.sp.getBoolean(com.nimbus.launcher.ui.GestureHintView.PREF, true),
            "A small tab shows what a swipe or pinch will do and fills up as you go. Move your fingers back to cancel.") {
            prefs.sp.edit().putBoolean(com.nimbus.launcher.ui.GestureHintView.PREF, it).apply()
        }
        if (!BuildConfig.GESTURES) {
            val g2 = ui.group(col, "Lock screen & screenshots")
            ui.row(g2, Glyph.LOCK, Palette.blue, "Get Tubelight Full", subtitle = "Adds double-tap lock, Recents and Screenshot") { showFullEditionHelp() }
            ui.footer(col, "These optional actions use accessibility. Other gestures work without it.")
            return sv
        }
        val g2 = ui.group(col, "Accessibility")
        val on = SysActions.gestureServiceEnabled(this)
        ui.row(g2, Glyph.PERSON, Palette.blue, "Tubelight Gestures Service", if (on) "On" else "Off") { SysActions.openAccessibilitySettings(this) }
        ui.footer(col, "Needed only for Lock Screen, Recent Apps and Screenshot. Swipe Down → Notifications works without it on most phones. Tubelight never reads screen content.")
        return sv
    }

    internal fun showFullEditionHelp() {
        IosAlert.show(this, "Tubelight Full",
            "Full includes an optional accessibility service for locking the screen, recent apps and screenshots. Some payment apps restrict these services. Choose Notch for music and payment alerts without accessibility.",
            listOf(IosAlert.Button("OK", IosAlert.CANCEL)))
    }

    private fun gestureChoicePage(k: String): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, gestureTitle(k))
        val cur = gestureValue(k)
        val needsFull = setOf("lock", "recents", "screenshot")
        val side = k == Prefs.K.G_SWIPE_LEFT || k == Prefs.K.G_SWIPE_RIGHT
        if (side) ui.checkRow(g, if (k == Prefs.K.G_SWIPE_LEFT) "App Library (default)" else "Today View (default)", cur == "page") { prefs.sp.edit().putString(k, "page").apply(); refresh() }
        for ((a, n) in actions) {
            val label = if (!BuildConfig.GESTURES && a in needsFull) "$n (Tubelight Full)" else n
            ui.checkRow(g, label, cur == a) { prefs.sp.edit().putString(k, a).apply(); refresh() }
        }
        if (side) {
            ui.footer(col, if (k == Prefs.K.G_SWIPE_LEFT) "Swipe left on your last Home Screen page (from the middle to the left)." else "Swipe right on your first Home Screen page (from the middle to the right).")
        }
        val g2 = ui.group(col, "Or open an app")
        if (!app.model.loaded) {
            ui.row(g2, Glyph.HOURGLASS, Palette.gray, "Loading your apps", chevron = false)
            HomeExtrasSettings.whenHomeReady(this) { if (!isDestroyed && !isFinishing) refresh() }
        }
        for (a in app.model.visibleApps) {
            ui.checkRow(g2, a.label, cur == "app:" + a.key || (cur == "pkg:" + a.pkg && !a.isWork), bitmap = app.model.icon(a.key)) { prefs.sp.edit().putString(k, "app:" + a.key).apply(); refresh() }
        }
        return sv
    }

    private val todayKinds = listOf("time" to "Date & Time", "weather" to "Weather", "battery" to "Batteries", "clock" to "Clock", "suggestions" to "App Suggestions", "system" to "Device Care", "calendar" to "Calendar", "notes" to "Notes")

    private fun todayPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col)
        ui.switchRow(g, Glyph.WIDGET, Palette.blue, "Today View", prefs.todayEnabled, "Swipe right from the first Home Screen page") { prefs.todayEnabled = it }
        val g2 = ui.group(col, "Widgets")
        val enabled = prefs.todayCards.split(',').map { it.trim() }.toMutableSet()
        for ((k, n) in todayKinds) ui.switchRow(g2, null, 0, n, k in enabled) { on ->
            if (on) enabled += k else enabled -= k
            prefs.todayCards = todayKinds.map { it.first }.filter { it in enabled }.joinToString(",")
        }
        return sv
    }

    private fun libraryPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col)
        ui.switchRow(g, Glyph.APPS, Palette.indigo, "App Library", prefs.libraryEnabled, "Swipe left past your last Home Screen page") { prefs.libraryEnabled = it }
        ui.footer(col, "Apps are grouped automatically: Suggestions, Recently Added, Social, Payments, Food & Groceries, Utilities, Productivity & Finance, Entertainment, Shopping and more.")
        val g2 = ui.group(col, "App list order")
        for ((k, n) in listOf("name" to "Name (A–Z)", "recent" to "Recently Installed", "usage" to "Most Used")) ui.checkRow(g2, n, prefs.librarySort == k) { prefs.librarySort = k; refresh() }
        val g3 = ui.group(col)
        ui.switchRow(g3, Glyph.TEXT, Palette.gray, "Show Keyboard", prefs.libraryKeyboard, "Open the keyboard as soon as you tap the App Library search bar") { prefs.libraryKeyboard = it }
        return sv
    }

    private fun searchPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Search engine")
        for (e in listOf("google", "bing", "duckduckgo", "brave", "perplexity")) ui.checkRow(g, SearchEngine.engineName(e), prefs.searchEngine == e) { prefs.searchEngine = e; refresh() }
        val g2 = ui.group(col, "Results")
        ui.switchRow(g2, Glyph.CALC, Palette.orange, "Calculator", prefs.searchCalc) { prefs.searchCalc = it }
        ui.switchRow(g2, Glyph.GEAR, Palette.gray, "Settings Shortcuts", prefs.searchSettings) { prefs.searchSettings = it }
        ui.footer(col, "Pull down anywhere on the Home Screen to search. Everything except web searches stays on your phone.")
        return sv
    }

    private fun badgesPage(): View {
        val (sv, col) = ui.page()
        if (!BuildConfig.NOTIFICATIONS) {
            ui.footer(col, "The Notch and Full editions support badges with optional notification access. Accessibility is unnecessary for badges.")
            return sv
        }
        val g = ui.group(col)
        val granted = SysActions.notificationAccessGranted(this)
        ui.row(g, Glyph.BELL, Palette.red, "Notification Access", if (granted) "Allowed" else "Not allowed") { SysActions.openNotificationAccess(this) }
        ui.footer(col, "Android grants access to notifications across apps. Tubelight uses this for badges, media controls, notification widgets and payment alerts you choose.")
        val g2 = ui.group(col, "Badge style")
        for ((k, n) in listOf("count" to "Number", "dot" to "Dot", "off" to "Off")) ui.checkRow(g2, n, prefs.badgeStyle == k) { prefs.badgeStyle = k; refresh() }
        return sv
    }

    private fun hiddenPage(): View {
        val (sv, col) = ui.page()
        val hidden = prefs.hiddenApps.toMutableSet()
        val g = ui.group(col, "Hide apps from Home Screen, App Library and Search")
        val apps = app.model.apps
        if (apps.isEmpty()) ui.row(g, null, 0, "Open the Home Screen once to load apps", chevron = false)
        for (a in apps) {
            val sw = IosSwitch(this).apply { setOn(a.key in hidden) }
            sw.onChange = { on -> if (on) hidden += a.key else hidden -= a.key; prefs.hiddenApps = hidden }
            val r = ui.row(g, null, 0, a.label, null, false, bitmap = app.model.icon(a.key), accessory = sw)
            r.setOnClickListener { sw.toggle() }
        }
        return sv
    }

    private val effects = listOf(
        "slide" to "Slide (iOS)", "cube" to "Cube", "depth" to "Depth", "zoom" to "Zoom", "rotate" to "Rotate", "fade" to "Fade",
        "roll" to "Roll", "flip" to "Flip", "tilt" to "Tilt", "card" to "Cards", "stack" to "Stack", "accordion" to "Accordion", "wave" to "Wave",
        "carousel" to "Carousel", "parallax" to "Parallax", "swing" to "Swing"
    )
    private fun effectLabel(e: String) = effects.firstOrNull { it.first == e }?.second?.substringBefore(" (") ?: "Slide"

    private fun effectsPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Swipe between pages")
        for ((k, n) in effects) ui.checkRow(g, n, prefs.pageEffect == k) { prefs.pageEffect = k; refresh() }
        ui.footer(col, "Effects run on the GPU, so swiping stays smooth at 90 Hz. Reduce Motion turns them off.")
        return sv
    }

    private fun calendarOk() = checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun setupPage(): View {
        val (sv, col) = ui.page()
        val style = prefs.sp.getString("home_style", "") ?: ""
        val g = ui.group(col, "Home style")
        fun apply(id: String, title: String, msg: String, run: () -> Unit) {
            IosAlert.show(this, "$title?", msg, listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Apply") {
                    if (!app.model.loaded) toast("Loading your apps…")
                    HomeExtrasSettings.whenHomeReady(this) {
                        run(); prefs.sp.edit().putString("home_style", id).apply(); bump(); toast("$title applied")
                        if (!isDestroyed && !isFinishing) refresh()
                    }
                }
            ))
        }
        ui.checkRow(g, "Daylight", style == "daylight", subtitle = "Stacked clock, agenda, music and shortcuts") {
            HomeExtrasSettings.confirmMinimal(this)
        }
        fun preset(p: com.nimbus.launcher.model.HomePreset, subtitle: String, msg: String) {
            ui.checkRow(g, p.title, style == p.name.lowercase(), subtitle = subtitle) {
                if (prefs.lockLayout) { toast("Home Screen layout is locked. Unlock it in Home Screen settings"); return@checkRow }
                IosAlert.show(this, "${p.title}?", msg, listOf(
                    IosAlert.Button("Cancel", IosAlert.CANCEL),
                    IosAlert.Button("Apply") {
                        if (!app.model.loaded) toast("Loading your apps…")
                        HomeExtrasSettings.whenHomeReady(this) {
                            app.model.presetHome(p); bump(); toast("${p.title} applied")
                            if (!isDestroyed && !isFinishing) refresh()
                        }
                    }
                ))
            }
        }
        preset(com.nimbus.launcher.model.HomePreset.ZPIC, "Big thin clock, next event, record player and search",
            "One calm page: a big thin clock, your next event, a record player and the search bar, with your dock below. App icons and other widgets leave the Home Screen; every app stays in the App Library (swipe up). You can undo it in Layouts & Shortcuts.")
        preset(com.nimbus.launcher.model.HomePreset.MINIMAL, "Big thin clock, the names of your pinned apps and search",
            "A big thin clock, your pinned apps as plain names and the search bar, with your dock below. App icons and other widgets leave the Home Screen; every app stays in the App Library (swipe up). You can undo it in Layouts & Shortcuts.")
        ui.checkRow(g, "iPhone style", style == "ios", subtitle = "Your apps on pages with widgets and the dock") {
            apply("ios", "iPhone style", "Your apps go back on the Home Screen pages, like an iPhone. Widgets you added are removed.") { app.model.resetLayout() }
        }
        ui.checkRow(g, "Pixel style", style == "pixel", subtitle = "Clean like Pixel & Zpic: At a Glance, search bar, Material You, circle icons") {
            IosAlert.show(this, "Pixel style?", "A calm Pixel-style Home Screen: At a Glance on the wallpaper, one row of your most-used apps, the search bar and a shelf-less dock. Icons turn round and colours follow your wallpaper (Material You). Other apps stay in the App Library (swipe up).", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Apply") {
                    if (!app.model.loaded) toast("Loading your apps…")
                    HomeExtrasSettings.whenHomeReady(this) {
                        prefs.iconShape = "circle"; prefs.widgetStyle = "material"; prefs.materialYou = true; prefs.showLabels = true; prefs.pageEffect = "slide"
                        prefs.sp.edit().putBoolean("dock_shelf", false).putString("home_style", "pixel").apply()
                        app.model.pixelHome(); app.applyGlobals(); bump(); toast("Pixel style applied")
                        if (!isDestroyed && !isFinishing) recreate()
                    }
                }
            ))
        }
        ui.checkRow(g, "Nothing style", style == "nothing", subtitle = "No app icons: dot clock, Smart Stack, shortcuts, toggles, modes") {
            apply("nothing", "Nothing style", "Two clean pages with no app icons. Every app stays in the App Library (swipe up).") { app.model.nothingHome() }
        }
        ui.checkRow(g, "Clean", style == "clean", subtitle = "Only widgets and the dock; apps in the App Library") {
            apply("clean", "Clean Home Screen", "All app icons leave the Home Screen and live in the App Library. Live widgets fill the first page.") { app.model.cleanHome(BuildConfig.NOTIFICATIONS) }
        }
        ui.footer(col, "Apps are never uninstalled. You can switch styles any time.")

        val g2 = ui.group(col, "Turn on features")
        fun status(ok: Boolean) = if (ok) "On" else "Turn on"
        ui.row(g2, Glyph.HOME, Palette.blue, "Default Home App", status(SysActions.isDefaultHome(this)), subtitle = "Home button opens Tubelight") {
            SysActions.requestDefaultHome(this, 1)
        }
        if (BuildConfig.GESTURES) {
            ui.row(g2, Glyph.SPARKLE, Palette.graphite, "Tubelight Gestures", status(SysActions.gestureServiceEnabled(this)),
                subtitle = "Optional double-tap lock, recent apps and screenshots") { SysActions.openAccessibilitySettings(this) }
        }
        if (BuildConfig.NOTIFICATIONS) {
            ui.row(g2, Glyph.BELL, Palette.red, "Notification Access", status(SysActions.notificationAccessGranted(this)),
                subtitle = "Music, optional payment alerts, notification widgets and badges") { SysActions.openNotificationAccess(this) }
        }
        ui.row(g2, Glyph.HOURGLASS, Palette.indigo, "Usage Access", status(SysActions.usageAccessGranted(this)),
            subtitle = "Screen Time widget, app usage, Clear-all return") { SysActions.requestUsageAccess(this) }
        if (BuildConfig.GESTURES && SysActions.gestureServiceEnabled(this)) ui.row(g2, Glyph.SHIELD, Palette.green, "Turn off gestures",
            subtitle = "Some payment apps restrict accessibility services. Turn off Tubelight Gestures here.", chevron = false) {
            com.nimbus.launcher.service.GestureService.turnOff(); toast("Check the accessibility setting before opening your bank app"); refresh()
        }
        val devOn = try { android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (e: Exception) { false }
        if (devOn) ui.row(g2, Glyph.SHIELD, Palette.red, "Developer Options Are On",
            subtitle = "Some banking apps restrict Developer options. Tap to review.") {
            safeStart(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        ui.row(g2, Glyph.CALENDAR, Palette.orange, "Calendar", status(calendarOk()), subtitle = "Your events in At a Glance and Calendar") {
            if (!calendarOk()) requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), 44)
        }
        ui.row(g2, Glyph.SUN, Palette.yellow, "Modify System Settings", status(SysActions.canWriteSettings(this)),
            subtitle = "Rotation toggle, dimming in Sleep mode") { SysActions.requestWriteSettings(this) }
        return sv
    }

    private fun mindfulPage(): View {
        val (sv, col) = ui.page()
        val gf = ui.group(col, "Focus")
        ui.switchRow(gf, Glyph.HOURGLASS, Palette.indigo, "Focus Mode", prefs.focusMode, "Apps below, and apps with a daily limit, ask \"Stay focused?\" before opening.") { prefs.focusMode = it }
        val limited = prefs.limitedApps().mapNotNull { app.model.app(it) }
        if (limited.isNotEmpty()) {
            val gl = ui.group(col, "Daily limits")
            for (a in limited) ui.row(gl, null, 0, a.label, "${prefs.opensToday(a.key)} of ${prefs.openLimit(a.key)} today", bitmap = app.model.icon(a.key)) {
                prefs.setOpenLimit(a.key, 0); toast("${a.label}: limit removed"); refresh()
            }
            ui.footer(col, "Tap an app to remove its limit. Set a limit from the app's long-press menu › Set Daily Limit.")
        }
        ui.footer(col, "Before these apps open, Tubelight shows a few calm seconds with a breathing circle and how long you've used the app today. \"Not now\" closes it; after 5 seconds you can still open the app, and it opens straight away for the next 10 minutes.")
        val chosen = prefs.mindfulApps
        val suggested = listOf("com.instagram.android", "com.snapchat.android", "com.google.android.youtube", "com.facebook.katana", "com.twitter.android",
            "com.reddit.frontpage", "in.mohalla.sharechat", "in.mohalla.video", "com.eterno.shortvideos", "com.zhiliaoapp.musically", "com.netflix.mediaclient")
        val apps = app.model.visibleApps.filter { !it.isWork }
        val top = apps.filter { it.pkg in suggested }
        if (top.isNotEmpty()) {
            val g = ui.group(col, "Suggested")
            for (a in top) ui.checkRow(g, a.label, a.key in chosen, bitmap = app.model.icon(a.key)) {
                prefs.mindfulApps = if (a.key in prefs.mindfulApps) prefs.mindfulApps - a.key else prefs.mindfulApps + a.key; refresh()
            }
        }
        val g2 = ui.group(col, "All apps")
        for (a in apps) if (a !in top) ui.checkRow(g2, a.label, a.key in chosen, bitmap = app.model.icon(a.key)) {
            prefs.mindfulApps = if (a.key in prefs.mindfulApps) prefs.mindfulApps - a.key else prefs.mindfulApps + a.key; refresh()
        }
        return sv
    }

    private fun payAppPage(): View {
        val PA = com.nimbus.launcher.model.PayApps
        val (sv, col) = ui.page()
        val cur = prefs.payApp
        fun pick(p: String) { prefs.payApp = p; PA.invalidate(); bump(); refresh() }
        val g = ui.group(col, "Used by Scan & Pay on the Pay widget and in Search")
        ui.checkRow(g, "Automatic", cur.isBlank(), subtitle = "Google Pay, PhonePe or Paytm, whichever is installed first") { pick("") }
        val apps = app.model.visibleApps.filter { !it.isWork && PA.isPayment(it.pkg, it.label) }
        val g2 = ui.group(col, "UPI and bank apps")
        for (a in apps) ui.checkRow(g2, a.label, cur == a.pkg, bitmap = app.model.icon(a.key)) { pick(a.pkg) }
        if (apps.isEmpty()) ui.footer(col, "No UPI or bank apps found.")
        ui.footer(col, "Tubelight never sees your payments: Scan & Pay opens the app's own scanner.")
        return sv
    }

    private fun keepAlivePage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Clear all")
        ui.switchRow(g, Glyph.HOME, Palette.blue, "Return to Tubelight After Clear All", prefs.homeGuard,
            "Uses Usage access to notice when Tubelight was closed (no screen watching)") { prefs.homeGuard = it }
        ui.footer(col, "realme's recents screen is part of realme's own launcher, so after Clear all it can drop you on realme's Home Screen. With this on, Tubelight jumps back right away. With Usage access, it also checks when Tubelight itself was closed.")
        val pm = getSystemService(android.os.PowerManager::class.java)
        val g2 = ui.group(col, "Stop realme closing Tubelight")
        ui.row(g2, Glyph.BATTERY, Palette.green, "Don't Optimise Battery", if (pm.isIgnoringBatteryOptimizations(packageName)) "Allowed" else "Off") {
            safeStart(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        ui.row(g2, Glyph.GEAR, Palette.gray, "App Battery Settings", subtitle = "Battery usage: turn on Allow background activity and Allow auto launch") {
            safeStart(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
        }
        ui.row(g2, Glyph.HOURGLASS, Palette.indigo, "Usage Access", if (SysActions.usageAccessGranted(this)) "Allowed" else "Off") { SysActions.requestUsageAccess(this) }
        val g3 = ui.group(col, "Animations")
        ui.switchRow(g3, Glyph.LOCK, Palette.graphite, "Screen-Off Animation", prefs.screenOffAnim, "Old-TV fold when you double-tap to lock") { prefs.screenOffAnim = it }
        ui.switchRow(g3, Glyph.BOLT, Palette.green, "Charging Animation", prefs.chargeAnim, "A glowing ring when you plug in on the Home Screen") { prefs.chargeAnim = it }
        return sv
    }

    private fun musicAppPage(): View {
        val MA = com.nimbus.launcher.media.MusicApp
        val (sv, col) = ui.page()
        val cur = prefs.musicApp
        fun pick(p: String) { prefs.musicApp = p; MA.invalidate(); bump(); refresh() }
        val g = ui.group(col, "Opens from the Music widget when nothing is playing")
        ui.checkRow(g, "Automatic", cur.isBlank(), subtitle = "Echo Music when it's installed, otherwise your phone's music app") { pick("") }
        val music = MA.candidates(this)
        val apps = app.model.visibleApps.filter { !it.isWork }
        val g2 = ui.group(col, "Music apps")
        for (p in music) {
            val a = apps.firstOrNull { it.pkg == p } ?: continue
            ui.checkRow(g2, a.label, cur == p, bitmap = app.model.icon(a.key)) { pick(p) }
        }
        val g3 = ui.group(col, "All apps")
        for (a in apps) if (a.pkg !in music) ui.checkRow(g3, a.label, cur == a.pkg, bitmap = app.model.icon(a.key)) { pick(a.pkg) }
        ui.footer(col, "While a song plays, the widget always controls the app that's playing it.")
        return sv
    }

    private fun modesPage(): View {
        val M = com.nimbus.launcher.util.Modes
        val (sv, col) = ui.page()
        val cur = M.current(this)
        val g = ui.group(col, "Mode")
        for (m in M.ALL) ui.checkRow(g, M.title(m), cur == m, subtitle = M.describe(m)) { M.apply(this, m); refresh() }
        ui.footer(col, "Sleep turns on Do Not Disturb (alarms and calls from favourites still come through), vibrate and a dim screen. Work: Do Not Disturb and vibrate. Driving: sound on and opens Maps. Personal puts everything back the way it was. You can also switch from the Modes widget.")

        val g2 = ui.group(col, "Automation")
        ui.switchRow(g2, Glyph.MOON, Palette.indigo, "Automatic Bedtime", M.autoBedtime(this),
            "Sleep from ${M.hourLabel(M.bedStart(this))} to ${M.hourLabel(M.bedEnd(this))}") { M.setAutoBedtime(this, it); refresh() }
        if (M.autoBedtime(this)) {
            val gs = ui.group(col, "Bedtime")
            for (h in listOf(21, 22, 23, 0, 1)) ui.checkRow(gs, M.hourLabel(h), M.bedStart(this) == h) { M.setBedtime(this, h, M.bedEnd(this)); refresh() }
            val ge = ui.group(col, "Wake up")
            for (h in listOf(5, 6, 7, 8, 9)) ui.checkRow(ge, M.hourLabel(h), M.bedEnd(this) == h) { M.setBedtime(this, M.bedStart(this), h); refresh() }
        }
        ui.footer(col, "Tubelight switches to Sleep at bedtime and back to Personal when you wake up, using two alarms a day (no background service). If you leave Sleep yourself, it stays off until the next night.")

        val g3 = ui.group(col, "Permissions")
        ui.row(g3, Glyph.MOON, Palette.indigo, "Do Not Disturb Access", if (SysActions.dndAccess(this)) "Allowed" else "Off") { SysActions.requestDndAccess(this) }
        ui.row(g3, Glyph.SUN, Palette.orange, "Modify System Settings", if (SysActions.canWriteSettings(this)) "Allowed" else "Off",
            subtitle = "Dims the screen in Sleep; Auto-rotate toggle") { SysActions.requestWriteSettings(this) }
        ui.row(g3, Glyph.HOURGLASS, Palette.indigo, "Usage Access", if (SysActions.usageAccessGranted(this)) "Allowed" else "Off",
            subtitle = "Screen Time widget and the Smart Stack's evening card") { SysActions.requestUsageAccess(this) }

        val g4 = ui.group(col, "Smart Stack")
        ui.row(g4, Glyph.SPARKLE, Palette.purple, "How it picks a card", chevron = false,
            subtitle = "Music while something plays · Battery while charging or low · Weather in the morning · App suggestions in the day · Screen Time in the evening and in Sleep")
        ui.footer(col, "Swipe up or down on the Smart Stack (or tap its dots) to choose a card yourself; it keeps your choice for 30 minutes, then goes back to automatic.")
        return sv
    }

    private fun shortcutsPage(): View {
        val (sv, col) = ui.page()
        val chosen = prefs.shortcutApps.split(',').filter { it.isNotBlank() }.toMutableList()
        val g = ui.group(col, "Up to 8 apps, in the order you pick them")
        ui.checkRow(g, "Automatic (most used)", chosen.isEmpty()) { prefs.shortcutApps = ""; bump(); refresh() }
        val g2 = ui.group(col)
        for (a in app.model.visibleApps) {
            val idx = chosen.indexOf(a.key)
            ui.checkRow(g2, if (idx >= 0) "${idx + 1}.  ${a.label}" else a.label, idx >= 0, bitmap = app.model.icon(a.key)) {
                if (idx >= 0) chosen.removeAt(idx) else if (chosen.size < 8) chosen += a.key else toast("Up to 8 apps")
                prefs.shortcutApps = chosen.joinToString(","); bump(); refresh()
            }
        }
        return sv
    }

    private fun appLockPage(): View {
        val (sv, col) = ui.page()
        val locked = prefs.lockedApps.toMutableSet()
        val g = ui.group(col, "Ask for fingerprint or PIN before opening")
        val apps = app.model.apps
        if (apps.isEmpty()) ui.row(g, null, 0, "Open the Home Screen once to load apps", chevron = false)
        for (a in apps) {
            val sw = IosSwitch(this).apply { setOn(a.key in locked) }
            sw.onChange = { on -> if (on) locked += a.key else locked -= a.key; prefs.lockedApps = locked }
            val r = ui.row(g, null, 0, a.label, null, false, bitmap = app.model.icon(a.key), accessory = sw)
            r.setOnClickListener { sw.toggle() }
        }
        ui.footer(col, "Tubelight asks for your fingerprint when you open a locked app from the Home Screen, App Library, Spotlight or widgets. For complete protection also use realme's own App Lock (Settings › Privacy › App lock).")
        return sv
    }

    private fun animLabel(s: String) = when (s) { "instant" -> "Instant"; "fast" -> "Fast"; "relaxed" -> "Relaxed"; else -> "Normal" }

    private fun performancePage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col, "Launcher animation speed")
        for (s in listOf("instant", "fast", "normal", "relaxed")) ui.checkRow(g, animLabel(s), prefs.animSpeed == s) { prefs.animSpeed = s; app.applyGlobals(); refresh() }
        val gA = ui.group(col, "Opening apps")
        for ((k, n) in listOf("zoom" to "Zoom from Icon (iOS)", "reveal" to "Reveal", "system" to "System Default")) ui.checkRow(gA, n, prefs.openAnim == k) { prefs.openAnim = k; refresh() }
        val g2 = ui.group(col, "Display")
        ui.switchRow(g2, Glyph.SPEED, Palette.green, "High Refresh Rate (90 Hz)", prefs.highRefresh, "Asks the display to run at its fastest mode on the Home Screen") { prefs.highRefresh = it }
        ui.switchRow(g2, Glyph.GESTURE, Palette.orange, "Reduce Motion", prefs.reduceMotion, "No icon jiggle and fewer animations") { prefs.reduceMotion = it; app.applyGlobals() }
        val g3 = ui.group(col, "Maintenance")
        ui.row(g3, Glyph.REFRESH, Palette.blue, "Rebuild Icon Cache", chevron = false) {
            app.icons.clearAll(); app.model.reloadIcons { }; toast("Icons will be redrawn")
        }
        ui.row(g3, Glyph.TRASH, Palette.red, "Reset App Suggestions", chevron = false) { app.model.stats.clear(); toast("Suggestions reset") }
        ui.row(g3, Glyph.HEART, Palette.green, "Open Device Care") { startActivity(Intent(this, OptimizerActivity::class.java)) }
        ui.footer(col, "Tubelight renders every icon once, caches it on disk and draws glass from a pre-blurred wallpaper, so scrolling stays at 90 fps on the Dimensity 920.")
        return sv
    }

    private fun backupPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col)
        ui.row(g, Glyph.DOWNLOAD, Palette.blue, "Export Backup", chevron = false) {
            AppLock.guard(this, "Export Backup", guarded("hidden")) {
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "nimbus-backup.json")
                try { startActivityForResult(i, REQ_EXPORT) } catch (e: Exception) { toast("No file manager available") }
            }
        }
        // Both files hold the lists of locked and hidden apps, and restoring replaces them
        ui.row(g, Glyph.UPLOAD, Palette.green, "Restore Backup", chevron = false) {
            AppLock.guard(this, "Restore Backup", guarded("hidden")) {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                try { startActivityForResult(i, REQ_IMPORT) } catch (e: Exception) { toast("No file manager available") }
            }
        }
        ui.footer(col, "The backup contains your Home Screen layout, folders and Tubelight settings, including your note, checklist, weather city and the lists of locked and hidden apps. The file isn't encrypted, so keep it private. Your Money log is never in it. Android widgets need to be added again after restoring.")
        return sv
    }

    private fun aboutPage(): View {
        val (sv, col) = ui.page()
        val g = ui.group(col)
        ui.row(g, null, 0, "Version", BuildConfig.VERSION_NAME, false)
        ui.row(g, null, 0, "Device", "${Build.MANUFACTURER} ${Build.MODEL}", false)
        ui.row(g, null, 0, "Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", false)
        ui.row(g, null, 0, "Chipset", SystemInfo.socName(), false)
        val d = display
        if (d != null) ui.row(g, null, 0, "Display", "${d.mode.physicalWidth} × ${d.mode.physicalHeight} · ${d.supportedModes.maxOf { it.refreshRate }.toInt()} Hz", false)
        ui.footer(col, "Tubelight Launcher is an original iOS-inspired home screen built for the realme narzo 50 Pro 5G. It is not affiliated with Apple or realme.")
        return sv
    }

    // ------------------------------------------------------------- helpers

    private fun themeLabel() = when (prefs.theme) { "light" -> "Light"; "dark" -> "Dark"; else -> "Automatic" }

    internal fun bump(key: String = Prefs.K.LAYOUT_VERSION) { prefs.sp.edit().putInt(key, prefs.sp.getInt(key, 0) + 1).apply() }

    private fun pickPhoto() {
        val i = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
        else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(i, REQ_PHOTO) } catch (e: Exception) {
            try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_PHOTO) } catch (_: Exception) { toast("No photo picker found") }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) { refresh(); return }
        when (requestCode) {
            REQ_PHOTO -> {
                toast("Preparing wallpaper…")
                Exec.bg.execute {
                    val ok = app.wallpapers.importPhoto(uri)
                    runOnUiThread {
                        if (ok) { prefs.wallpaperMode = "photo"; bump(Prefs.K.WALLPAPER_VERSION); toast("Wallpaper updated") } else toast("Couldn't read that image")
                        refresh()
                    }
                }
            }
            REQ_EXPORT -> try {
                val o = JSONObject().put("app", "nimbus").put("version", 1).put("prefs", prefs.exportJson()).put("layout", app.model.exportJson())
                contentResolver.openOutputStream(uri)?.use { it.write(o.toString(2).toByteArray()) }
                toast("Backup saved")
            } catch (e: Exception) { toast("Backup failed") }
            REQ_IMPORT -> try {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                val o = JSONObject(text)
                if (o.optString("app") != "nimbus") throw IllegalArgumentException()
                prefs.importJson(o.getJSONObject("prefs"))
                app.model.replaceLayout(HomeLayout.fromJson(o.getJSONObject("layout")))
                toast("Restored — restarting Tubelight")
                container.postDelayed({ SysActions.restartLauncher(this) }, 900)
            } catch (e: Exception) { toast("That file isn't a Tubelight backup") }
        }
    }

    private fun drawableBitmap(res: Int): Bitmap? = try {
        val d = getDrawable(res) ?: throw IllegalStateException()
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val path = Shapes.build("squircle", 96f, 0f, 0f)
        c.clipPath(path)
        d.setBounds(-24, -24, 120, 120)
        if (d is android.graphics.drawable.AdaptiveIconDrawable) { d.background?.apply { setBounds(-24, -24, 120, 120); draw(c) }; d.foreground?.apply { setBounds(-24, -24, 120, 120); draw(c) } } else d.draw(c)
        b
    } catch (e: Exception) { null }

    /** Row of selectable color circles. */
    private inner class ColorDots(private val colors: List<Int>, private val selected: Int, private val onPick: (Int) -> Unit) : View(this@SettingsActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), 40.dp)
        override fun onDraw(canvas: Canvas) {
            val step = width / colors.size.toFloat()
            val r = minOf(step * 0.36f, 15f.dp)
            colors.forEachIndexed { i, c ->
                val cx = step * i + step / 2
                p.style = Paint.Style.FILL; p.color = c
                canvas.drawCircle(cx, height / 2f, r, p)
                if ((c or 0xFF000000.toInt()) == (selected or 0xFF000000.toInt())) {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f.dp; p.color = Palette.text
                    canvas.drawCircle(cx, height / 2f, r + 4f.dp, p)
                }
            }
        }
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            if (e.actionMasked == android.view.MotionEvent.ACTION_UP) {
                val i = (e.x / (width / colors.size.toFloat())).toInt().coerceIn(0, colors.size - 1)
                onPick(colors[i])
            }
            return true
        }
    }

    companion object {
        private const val REQ_PHOTO = 21
        private const val REQ_EXPORT = 22
        private const val REQ_IMPORT = 23
        private val R_ICON = com.nimbus.launcher.R.mipmap.ic_launcher
    }
}
