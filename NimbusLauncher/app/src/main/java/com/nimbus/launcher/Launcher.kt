package com.nimbus.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import com.nimbus.launcher.ui.HomeShortcuts
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import com.nimbus.launcher.icons.IconConfig
import com.nimbus.launcher.model.ActionItem
import com.nimbus.launcher.model.AppInfo
import com.nimbus.launcher.model.AppItem
import com.nimbus.launcher.model.BadgeStore
import com.nimbus.launcher.model.FolderItem
import com.nimbus.launcher.model.HomeActions
import com.nimbus.launcher.model.HomePreset
import com.nimbus.launcher.model.Ids
import com.nimbus.launcher.model.Item
import com.nimbus.launcher.model.LauncherModel
import com.nimbus.launcher.model.ShortcutItem
import com.nimbus.launcher.model.WidgetItem
import com.nimbus.launcher.model.Widgets
import com.nimbus.launcher.optimizer.OptimizerActivity
import com.nimbus.launcher.settings.SettingsActivity
import com.nimbus.launcher.ui.ActionIcons
import com.nimbus.launcher.ui.ArrangeBottomBar
import com.nimbus.launcher.ui.ArrangeMath
import com.nimbus.launcher.ui.ArrangeTopBar
import com.nimbus.launcher.ui.BlurController
import com.nimbus.launcher.ui.CellLayout
import com.nimbus.launcher.ui.DeviceProfile
import com.nimbus.launcher.ui.DockView
import com.nimbus.launcher.ui.DragController
import com.nimbus.launcher.ui.DragLayer
import com.nimbus.launcher.ui.Glass
import com.nimbus.launcher.ui.GridFit
import com.nimbus.launcher.ui.GestureHintView
import com.nimbus.launcher.ui.IconHost
import com.nimbus.launcher.ui.IconView
import com.nimbus.launcher.ui.PageIndicator
import com.nimbus.launcher.ui.TwoFinger
import com.nimbus.launcher.ui.UndoPill
import com.nimbus.launcher.ui.WallpaperView
import com.nimbus.launcher.ui.WidgetContainer
import com.nimbus.launcher.ui.Workspace
import com.nimbus.launcher.ui.overlay.AddSheetOverlay
import com.nimbus.launcher.ui.overlay.ContextMenuOverlay
import com.nimbus.launcher.ui.overlay.ControlCenterOverlay
import com.nimbus.launcher.ui.overlay.FolderOverlay
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.overlay.MenuEntry
import com.nimbus.launcher.ui.overlay.OverlayManager
import com.nimbus.launcher.ui.overlay.SpotlightOverlay
import com.nimbus.launcher.ui.overlay.WidgetPickerOverlay
import com.nimbus.launcher.ui.pages.AppLibraryView
import com.nimbus.launcher.ui.pages.TodayView
import com.nimbus.launcher.ui.widgets.WidgetRegistry
import com.nimbus.launcher.util.Anim
import com.nimbus.launcher.util.Exec
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.MATCH
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.SysActions
import com.nimbus.launcher.util.SystemInfo
import com.nimbus.launcher.util.WRAP
import com.nimbus.launcher.util.clamp01
import com.nimbus.launcher.util.dp
import com.nimbus.launcher.util.safeStart
import com.nimbus.launcher.util.toast
import com.nimbus.launcher.util.windowRect
import com.nimbus.launcher.util.haptic
import kotlin.math.ceil
import kotlin.math.max

class Launcher : Activity(), IconHost, LauncherModel.Listener {
    lateinit var app: NimbusApp
        private set
    val prefs: Prefs get() = app.prefs
    val model: LauncherModel get() = app.model
    lateinit var profile: DeviceProfile
        private set
    var ghostId = -1L
    override var editMode = false
        private set

    lateinit var root: DragLayer
        private set
    private lateinit var wallView: WallpaperView
    private var wallFx: com.nimbus.launcher.ui.WallFxView? = null
    private lateinit var wallBlurView: WallpaperView
    lateinit var home: FrameLayout
        private set
    lateinit var workspace: Workspace
        private set
    lateinit var dock: DockView
        private set
    private lateinit var indicator: PageIndicator
    private lateinit var arrangeTop: ArrangeTopBar
    private lateinit var arrangeBottom: ArrangeBottomBar
    private lateinit var undoPill: UndoPill
    lateinit var hint: GestureHintView
        private set
    private lateinit var overlayLayer: FrameLayout
    lateinit var blur: BlurController
        private set
    lateinit var overlays: OverlayManager
        private set
    lateinit var drag: DragController
        private set
    val pageViews = ArrayList<CellLayout>()
    private var today: TodayView? = null
    private var library: AppLibraryView? = null
    lateinit var widgetHost: AppWidgetHost
        private set
    lateinit var widgetManager: AppWidgetManager
        private set

    var insetTop = 0
        private set
    var insetBottom = 0
        private set
    var insetLeft = 0
        private set
    var insetRight = 0
        private set
    var imeInset = 0
        private set

    private var pullSpot: SpotlightOverlay? = null
    private var pullAction = "none"
    private var stopped = true
    private var bound = false
    private var initialPageSet = false
    private var pendingWidget: AppWidgetProviderInfo? = null
    private var pendingWidgetId = -1
    private val dirtyPrefs = HashSet<String>()
    private var receiversRegistered = false

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        com.nimbus.launcher.service.HomeGuard.homeAlive = true
        super.onCreate(null)
        app = nimbus
        app.applyGlobals()
        // A new install starts with the grid that suits this screen; existing choices are never changed
        com.nimbus.launcher.settings.PhoneFit.onFirstRun(this, prefs)
        if (prefs.firstRun == 0L) prefs.firstRun = System.currentTimeMillis()
        // v1.6.1: the Tubelight pull-down panels were removed; swipe-downs go back to realme's own shade
        if (!prefs.sp.getBoolean("mig_shade_removed", false)) {
            val e = prefs.sp.edit()
            for (k in listOf(Prefs.K.G_SWIPE_DOWN, Prefs.K.G_SWIPE_DOWN_LEFT, Prefs.K.G_SWIPE_DOWN_RIGHT)) {
                if (prefs.sp.getString(k, null) in setOf("notifcenter", "control", "spotlight")) e.remove(k)
            }
            e.putBoolean("mig_shade_removed", true).apply()
        }
        window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false

        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(applicationContext, WIDGET_HOST_ID)

        buildViews()
        setContentView(root)
        profile = initialProfile()
        applyProfileToViews()
        applyIconConfig(reload = true) // only does something when Settings loaded the apps before Home opened
        applyWallpaperMode()
        loadWallpaper()

        model.addListener(this)
        model.registerCallbacks()
        BadgeStore.addListener(badgeListener)
        prefs.sp.registerOnSharedPreferenceChangeListener(prefListener)
        registerReceivers()
        com.nimbus.launcher.util.Modes.schedule(this)
        if (model.loaded) bindAll() else model.load { }
        applyRefreshRate()
    }

    override fun onStart() {
        super.onStart()
        try { widgetHost.startListening() } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        processDirtyPrefs()
        com.nimbus.launcher.util.Modes.tick(this)
        com.nimbus.launcher.util.DailyWallpaper.tick(this)
        wallFx?.let { fx -> fx.mode = prefs.sp.getString("wall_fx", "weather") ?: "weather"; fx.post { fx.start() } }
        WidgetRegistry.refreshAll()
        today?.refresh()
        applyRefreshRate()
        notch?.start()
        refreshBadges()
        invalidateDynamicIcons()
        updateTiltSensor(true)
        homeShake.resume()
        if (stopped && bound) playHomeEntrance()
        stopped = false
        if (bound && !prefs.onboarded) {
            prefs.onboarded = true
            prefs.sp.edit().putBoolean("setup_shown", true).apply()
        }
        if (bound && !prefs.sp.getBoolean("wizard_done", false)) Exec.main.postDelayed({ setupWizard() }, 700)
    }

    /** iOS: when you come back Home (or unlock), the icons settle in from slightly larger. GPU layers only. */
    private fun playHomeEntrance() {
        if (Anim.reduceMotion || !overlays.isEmpty || editMode) return
        val page = workspace.pageView(workspace.currentPage) ?: return
        for (v in listOf(page, dock)) {
            v.animate().cancel()
            v.scaleX = 1.07f; v.scaleY = 1.07f
            if (v === page) v.alpha = 0.35f
            v.animate().scaleX(1f).scaleY(1f).alpha(if (v === page) 1f else v.alpha).setDuration(Anim.d(420)).setInterpolator(Anim.ease).withLayer().start()
        }
    }

    /** Give memory back when Android asks (Home is hidden or the phone is low on RAM). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            WidgetRegistry.trimAll()
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            library?.trim()
            if (!overlays.isEmpty) overlays.dismissAll(false)
            blur.set(0f)
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            today?.let { if (workspace.currentPage != 0) it.trim() }
        }
    }

    override fun onStop() {
        super.onStop()
        wallFx?.stop()
        notch?.stop()
        stopped = true
        exitReach(animate = false)
        if (bound && workspace.isHomePage(workspace.currentPage)) prefs.sp.edit().putInt("last_home_page", workspace.currentPage - workspace.homeStart).apply()
        try { widgetHost.stopListening() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        com.nimbus.launcher.service.HomeGuard.homeAlive = false
        undoPill.settle() // nobody can tap Undo any more
        model.removeListener(this)
        BadgeStore.removeListener(badgeListener)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        if (receiversRegistered) {
            try { unregisterReceiver(timeReceiver); unregisterReceiver(batteryReceiver); unregisterReceiver(powerReceiver) } catch (_: Exception) {}
        }
        Choreographer.getInstance().removeFrameCallback(wiggleCb)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action != Intent.ACTION_MAIN || !intent.hasCategory(Intent.CATEGORY_HOME)) return
        val wasVisible = !stopped
        if (drag.dragging) return
        if (wasVisible) {
            when {
                reachOn -> exitReach()
                IosAlert.dismissTop(this) -> {}
                !overlays.isEmpty -> overlays.dismissAll(true)
                library?.onBack() == true -> {}
                editMode -> exitEditMode()
                workspace.currentPage != workspace.homeStart -> workspace.snapToPage(workspace.homeStart)
            }
        } else {
            overlays.find<ContextMenuOverlay>()?.dismiss(false)
            overlays.find<SpotlightOverlay>()?.dismiss(false)
            overlays.find<ControlCenterOverlay>()?.dismiss(false)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (IosAlert.dismissTop(this)) return
        if (drag.dragging) return
        if (reachOn) { exitReach(); return }
        if (overlays.onBack()) return
        if (notch?.onBack() == true) return // the music card
        if (library?.onBack() == true) return
        if (editMode) { exitEditMode(); return }
        if (workspace.currentPage != workspace.homeStart) workspace.snapToPage(workspace.homeStart)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) processDirtyPrefs()
    }

    // ---------------------------------------------------------------- views

    private fun buildViews() {
        root = DragLayer(this)
        wallView = WallpaperView(this)
        root.addView(wallView, FrameLayout.LayoutParams(MATCH, MATCH))
        wallBlurView = WallpaperView(this).apply { alpha = 0f; visibility = View.INVISIBLE }
        root.addView(wallBlurView, FrameLayout.LayoutParams(MATCH, MATCH))
        wallFx = com.nimbus.launcher.ui.WallFxView(this)
        root.addView(wallFx, FrameLayout.LayoutParams(MATCH, MATCH))
        home = FrameLayout(this)
        root.addView(home, FrameLayout.LayoutParams(MATCH, MATCH))
        workspace = Workspace(this)
        home.addView(workspace, FrameLayout.LayoutParams(MATCH, MATCH))
        indicator = PageIndicator(this).apply { setOnClickListener { openSpotlight() } }
        home.addView(indicator, FrameLayout.LayoutParams(MATCH, 22.dp))
        dock = DockView(this)
        home.addView(dock, FrameLayout.LayoutParams(MATCH, 90.dp))
        arrangeTop = ArrangeTopBar(this, onAddPage = { addPage() }, onGrid = { chooseGrid() }, onDone = { exitEditMode() })
        home.addView(arrangeTop, FrameLayout.LayoutParams(MATCH, 44.dp))
        arrangeBottom = ArrangeBottomBar(this, listOf(
            Triple("Wallpaper", Glyph.WALLPAPER) { openSettings("wallpaper") },
            Triple("Widgets", Glyph.WIDGET) { openWidgetPicker() },
            Triple("Add", Glyph.PLUS) { overlays.show(AddSheetOverlay(this)) },
            Triple("Dock", Glyph.DOCK) { openSettings("dock") },
            Triple("Settings", Glyph.GEAR) { openSettings() }
        ))
        home.addView(arrangeBottom, FrameLayout.LayoutParams(MATCH, 78.dp))
        arrangeTop.visibility = View.GONE
        arrangeBottom.visibility = View.GONE
        notch = com.nimbus.launcher.island.HomeNotch(this)
        home.addView(notch, FrameLayout.LayoutParams(MATCH, MATCH))
        hint = GestureHintView(this)
        root.addView(hint, FrameLayout.LayoutParams(MATCH, MATCH))
        undoPill = UndoPill(this)
        root.addView(undoPill, FrameLayout.LayoutParams(WRAP, 48.dp, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        overlayLayer = FrameLayout(this)
        root.addView(overlayLayer, FrameLayout.LayoutParams(MATCH, MATCH))
        blur = BlurController(home, wallBlurView)
        overlays = OverlayManager(this, overlayLayer)
        drag = DragController(this)
        root.setOnApplyWindowInsetsListener { _, insets -> onInsets(insets); insets }
    }

    private fun initialProfile(): DeviceProfile {
        readInsets(windowManager.currentWindowMetrics.windowInsets)
        return currentProfile()
    }

    /** The Home Screen as it normally is; [profile] is a more compact version of it while arranging. */
    private lateinit var restProfile: DeviceProfile

    private fun currentProfile(): DeviceProfile {
        val b = windowManager.currentWindowMetrics.bounds
        restProfile = DeviceProfile(b.width(), b.height(), insetTop, insetBottom, prefs, insetLeft, insetRight)
        return if (editMode) DeviceProfile(ArrangeMath.spec(restProfile.spec)) else restProfile
    }

    private fun readInsets(ins: WindowInsets) {
        val bars = ins.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())
        val nav = ins.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        insetTop = bars.top
        insetBottom = max(bars.bottom, nav.bottom)
        insetLeft = max(bars.left, nav.left)
        insetRight = max(bars.right, nav.right)
    }

    private fun onInsets(insets: WindowInsets) {
        val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
        if (ime != imeInset) { imeInset = ime; overlays.onImeInset(ime) }
        readInsets(insets)
        recomputeProfile()
    }

    /** Folding, unfolding, resizing and rotation keep this activity (see configChanges); density and font size recreate it. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        readInsets(windowManager.currentWindowMetrics.windowInsets)
        recomputeProfile()
    }

    private fun recomputeProfile(force: Boolean = false) {
        val np = currentProfile()
        if (!force && np.same(profile)) return
        val resized = np.width != profile.width || np.height != profile.height
        profile = np
        if (resized) {
            // Open layers were measured for the old size
            overlays.dismissAll(false)
            exitReach(animate = false)
        }
        applyProfileToViews()
        applyIconConfig(reload = true)
        if (bound) {
            today?.rebuild()
            library?.markDirty()
            rebindPages(false)
            pageViews.forEach { it.requestLayout() }
            if (workspace.hasLibrary && workspace.currentPage == workspace.childCount - 1) library?.onShown()
        }
    }

    private fun applyProfileToViews() {
        val p = profile
        (indicator.layoutParams as FrameLayout.LayoutParams).apply { height = p.indicatorHeight; topMargin = p.indicatorTop; leftMargin = insetLeft; rightMargin = insetRight }
        (dock.layoutParams as FrameLayout.LayoutParams).apply { height = p.dockHeight; topMargin = p.dockTop }
        val top = ArrangeMath.top(restProfile.spec)
        (arrangeTop.layoutParams as FrameLayout.LayoutParams).apply { height = top.height; topMargin = top.top; leftMargin = insetLeft; rightMargin = insetRight }
        arrangeTop.setGrid(p.cols, p.rows)
        val bottom = ArrangeMath.bottom(restProfile.spec)
        (arrangeBottom.layoutParams as FrameLayout.LayoutParams).apply { height = bottom.height; topMargin = bottom.top; leftMargin = insetLeft; rightMargin = insetRight }
        // Just above the page dots
        undoPill.layoutParams = (undoPill.layoutParams as FrameLayout.LayoutParams).apply { topMargin = (p.indicatorTop - 52.dp).coerceAtLeast(insetTop) }
        dock.visibility = if (p.dockEnabled) View.VISIBLE else View.GONE
        home.requestLayout()
        Glass.winW = p.width
        Glass.winH = p.height
        Glass.reduceTransparency = prefs.reduceTransparency
        Glass.solidWidgets = prefs.widgetStyle == "solid"
        Glass.materialWidgets = prefs.widgetStyle == "material"
        Glass.widgetLook = prefs.widgetStyle
        Glass.dockShelf = prefs.sp.getBoolean("dock_shelf", true)
        blur.reduce = prefs.reduceTransparency
        home.pivotX = p.width / 2f
        home.pivotY = p.height / 2f
    }

    private fun applyIconConfig(reload: Boolean) {
        val cfg = IconConfig(prefs.iconShape, prefs.iconStyle, prefs.iconTint, prefs.iconPack)
        // Arranging draws the same icons a little smaller: no need to render them all again
        val changed = app.icons.configure(restProfile.iconSize, cfg)
        if (changed && reload && model.loaded) model.reloadIcons { rebindPages(false); library?.markDirty(); today?.rebuild() }
    }

    // ---------------------------------------------------------------- wallpaper

    private fun applyWallpaperMode() {
        val sys = app.wallpapers.isSystem
        Glass.systemWallpaper = sys
        if (sys) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            wallBlurView.setBackgroundColor(0x59000000)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            wallBlurView.setBackgroundColor(0)
        }
    }

    private fun loadWallpaper() {
        val dark = Palette.dark
        Exec.bg.execute {
            app.wallpapers.load(dark)
            Exec.main.post { applyWallpaperBitmaps() }
        }
    }

    private fun applyWallpaperBitmaps() {
        val w = app.wallpapers
        wallView.bitmap = w.wallpaper
        wallBlurView.bitmap = w.blurred
        val lightTop: Boolean
        if (w.isSystem) {
            val colors: WallpaperColors? = try { WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) } catch (e: Exception) { null }
            val light = colors != null && (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
            Glass.setSource(null, if (light) 0.8f else 0.3f)
            lightTop = light
        } else {
            Glass.setSource(w.blurred, w.luminance)
            lightTop = w.topLuminance > 0.66f
        }
        window.insetsController?.setSystemBarsAppearance(
            if (lightTop) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
        indicator.invalidate()
        dock.invalidate()
        Glass.invalidateAll()
        if (bound) { today?.rebuild(); library?.markDirty() }
    }

    // ---------------------------------------------------------------- binding

    override fun onModelChanged(what: Int) {
        if (what and LauncherModel.LAYOUT != 0 || what and LauncherModel.APPS != 0) {
            if (!bound) bindAll() else rebindPages(false)
            library?.markDirty()
            if (workspace.currentPage == workspace.childCount - 1) library?.onShown()
        }
        if (what and LauncherModel.ICONS != 0) rebindPages(false)
        if (what and LauncherModel.SHORTCUTS != 0) rebindPages(false)
    }

    private fun bindAll() {
        bound = true
        rebindPages(false)
        if (!initialPageSet) {
            initialPageSet = true
            workspace.post {
                val saved = prefs.sp.getInt("last_home_page", 0)
                workspace.setPageImmediate((workspace.homeStart + saved).coerceIn(workspace.homeStart, workspace.homeEnd))
            }
        }
        cleanOrphanWidgets()
        if (!prefs.onboarded && !stopped) {
            prefs.onboarded = true
            Exec.main.postDelayed({ setupWizard() }, 700)
        }
    }

    fun rebindPages(animate: Boolean) {
        val pages = model.layout.pages
        var structural = false
        while (pageViews.size < pages.size) { pageViews += CellLayout(this); structural = true }
        while (pageViews.size > pages.size) { pageViews.removeAt(pageViews.size - 1); structural = true }
        if (prefs.todayEnabled && today == null) { today = TodayView(this); structural = true }
        if (!prefs.todayEnabled && today != null) { today = null; structural = true }
        if (prefs.libraryEnabled && library == null) { library = AppLibraryView(this); structural = true }
        if (!prefs.libraryEnabled && library != null) { library = null; structural = true }
        val expected = pageViews.size + (if (today != null) 1 else 0) + (if (library != null) 1 else 0)
        if (structural || workspace.childCount != expected) {
            workspace.setPages(today, pageViews, library)
            today?.rebuild()
            library?.markDirty()
        }
        pages.forEachIndexed { i, list -> pageViews[i].bind(list, animate); if (pageViews[i].showEmptyHint != editMode) pageViews[i].showEmptyHint = editMode }
        dock.bind(model.layout.dock, animate)
        indicator.count = pages.size
        workspace.post { if (workspace.width > 0) onWorkspaceScroll(workspace.scrollX.toFloat() / workspace.width) }
    }

    fun onLayoutEdited() {
        if (bound) rebindPages(true)
    }

    fun createItemView(item: Item, container: IconView.Container): View = when (item) {
        is WidgetItem -> WidgetContainer(this, item)
        else -> IconView(this, this).also { it.container = container; updateItemView(it, item) }
    }

    fun updateItemView(v: View, item: Item) {
        if (v is WidgetContainer && item is WidgetItem) { v.update(item); return }
        if (v !is IconView) return
        v.item = item
        val inDock = v.container == IconView.Container.DOCK
        val size = if (inDock) profile.dockIconSize else profile.iconSize
        if (v.iconSize != size) v.iconSize = size
        v.showLabel = profile.showLabels && !inDock
        v.labelSize = profile.labelTextSize
        v.badgeStyle = prefs.badgeStyle
        v.editing = editMode
        when (item) {
            is AppItem -> {
                v.kind = IconView.Kind.APP
                v.appKey = item.key
                val a = model.app(item.key)
                v.label = a?.label ?: ""
                v.icon = model.icon(item.key)
                applyDynamic(v, item.key)
                v.newDot = isNewApp(a)
                v.badge = a?.let { BadgeStore.count(it.pkg) } ?: 0
            }
            is FolderItem -> {
                v.kind = IconView.Kind.FOLDER
                v.appKey = null
                v.label = item.name
                val visible = item.apps.filter { model.isVisible(it) }
                val large = item.large && v.container == IconView.Container.PAGE
                v.large = large
                v.largeRect = if (large) profile.widgetInsets(2, 2, RectF()) else null
                v.folderKeys = visible
                v.folderIcons = visible.take(if (large) 12 else 9).map { model.icon(it) }
                v.badge = visible.sumOf { k -> model.app(k)?.let { BadgeStore.count(it.pkg) } ?: 0 }
            }
            is ShortcutItem -> {
                v.kind = IconView.Kind.SHORTCUT
                v.label = item.label
                v.icon = app.icons.get(item.cacheKey) ?: model.pinnedShortcut(item)?.let { app.icons.shortcutIcon(item.cacheKey, it) }
            }
            is ActionItem -> {
                v.kind = IconView.Kind.SHORTCUT
                v.label = HomeActions.get(item.action)?.title ?: ""
                v.icon = ActionIcons.get(app, item.action)
            }
            else -> {}
        }
    }

    // ---------------------------------------------------------------- live Calendar / Clock icons

    private val calendarPkgs: Set<String> by lazy {
        val s = hashSetOf("com.google.android.calendar", "com.coloros.calendar", "com.android.calendar", "com.oplus.calendar", "com.samsung.android.calendar")
        try { packageManager.resolveActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), 0)?.activityInfo?.packageName?.let { if (it != "android") s += it } } catch (_: Exception) {}
        s
    }
    private val clockPkgs: Set<String> by lazy {
        val s = hashSetOf("com.google.android.deskclock", "com.coloros.alarmclock", "com.android.deskclock", "com.oplus.alarmclock", "com.sec.android.app.clockpackage")
        try { packageManager.resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName?.let { if (it != "android") s += it } } catch (_: Exception) {}
        s
    }

    fun applyDynamic(v: IconView, key: String) {
        val pkg = model.app(key)?.pkg
        v.shapeName = if (prefs.iconShape == "system") "squircle" else prefs.iconShape
        v.dynamicDark = prefs.iconStyle != "default"
        v.dynamic = when {
            !prefs.dynamicIcons || pkg == null || prefs.iconPack.isNotEmpty() -> 0
            pkg in calendarPkgs -> 1
            pkg in clockPkgs -> 2
            else -> 0
        }
    }

    private fun invalidateDynamicIcons() {
        for (v in pageViews.flatMap { it.allViews() } + dock.allViews()) if (v is IconView && v.dynamic != 0) v.invalidate()
    }

    fun viewForItem(item: Item): View? {
        for (cl in pageViews) cl.viewFor(item.id)?.let { return it }
        return dock.viewFor(item.id)
    }

    fun currentHomeIndex(): Int = (workspace.currentPage - workspace.homeStart).coerceIn(0, (pageViews.size - 1).coerceAtLeast(0))

    private val badgeListener: () -> Unit = { refreshBadges() }

    private fun refreshBadges() {
        if (!bound) return
        val all = pageViews.flatMap { it.allViews() } + dock.allViews()
        for (v in all) {
            if (v !is IconView) continue
            val item = v.item
            v.badge = when (item) {
                is AppItem -> model.app(item.key)?.let { BadgeStore.count(it.pkg) } ?: 0
                is FolderItem -> item.apps.sumOf { k -> model.app(k)?.let { BadgeStore.count(it.pkg) } ?: 0 }
                else -> 0
            }
        }
    }

    // ---------------------------------------------------------------- workspace callbacks

    fun onWorkspaceScroll(pos: Float) {
        val todayF = if (workspace.hasToday) clamp01(workspace.homeStart - pos) else 0f
        val libF = if (workspace.hasLibrary) clamp01(pos - workspace.homeEnd) else 0f
        val f = max(todayF, libF)
        if (todayF > 0f) today?.ensureBuilt()
        notch?.setOnHome(f == 0f)
        blur.setPage(f)
        dock.alpha = 1f - f
        dock.translationY = f * 70f.dp
        indicator.alpha = 1f - f
        indicator.position = (pos - workspace.homeStart).coerceIn(0f, (pageViews.size - 1).coerceAtLeast(0).toFloat())
        if (libF > 0f) library?.onShown()
        // Only glass on the (at most two) pages currently on screen needs to resample the wallpaper
        val lo = kotlin.math.floor(pos).toInt()
        val hi = kotlin.math.ceil(pos).toInt()
        Glass.invalidateBackdropIf { v -> pageOf(v) in lo..hi }
    }

    private fun pageOf(v: View): Int {
        var child: View = v
        var p = v.parent
        while (p is View && p !== workspace) { child = p; p = p.parent }
        return if (p === workspace) workspace.indexOfChild(child) else -1
    }

    fun onPageSelected(page: Int) {
        if (page == 0 && workspace.hasToday) { today?.ensureBuilt(); today?.refresh() }
        if (workspace.hasLibrary && page == workspace.childCount - 1) library?.onShown() else library?.closeList()
    }

    /** zone: 0 = middle, 1 = top-right, 2 = top-left. */
    fun onPullDownStart(zone: Int) {
        pullAction = when (zone) { 1 -> prefs.gSwipeDownRight; 2 -> prefs.gSwipeDownLeft; else -> prefs.gSwipeDown }
        if (pullAction == "spotlight" && overlays.isEmpty) {
            val s = SpotlightOverlay(this)
            pullSpot = s
            overlays.attach(s)
            s.setProgress(0f)
        }
        hint.begin(GestureHintView.Edge.TOP, resolveAction(pullAction), 60f.dp, when (zone) { 1 -> 0.8f; 2 -> 0.2f; else -> 0.5f }, visible = pullSpot == null)
    }

    fun onPullDownMove(dy: Float) {
        hint.move(dy)
        val s = pullSpot ?: return
        val p = clamp01(dy / 170f.dp)
        s.setProgress(p)
        blur.set(p)
    }

    fun onPullDownEnd(vy: Float) {
        val s = pullSpot
        pullSpot = null
        val ok = hint.end(flick = vy > 900f)
        if (s != null) {
            if (ok) s.commitOpen() else overlays.dismiss(s)
        } else if (ok) performAction(pullAction)
    }

    fun onPullUpStart() = hint.begin(GestureHintView.Edge.BOTTOM, resolveAction(prefs.gSwipeUp), 70f.dp)
    fun onPullUpMove(distance: Float) = hint.move(distance)
    fun onPullUpEnd(vy: Float) { if (hint.end(flick = vy < -1200f)) performAction(prefs.gSwipeUp) }

    /** Pulling past the last page (left) or the first one (right) when that runs an action. */
    fun onSideMove(left: Boolean, distance: Float, threshold: Float) {
        val edge = if (left) GestureHintView.Edge.RIGHT else GestureHintView.Edge.LEFT
        if (!hint.active || hint.currentEdge != edge) {
            if (distance <= 0f) return
            hint.begin(edge, sideAction(left), threshold)
        }
        hint.move(distance)
    }

    /** True when the swipe ran something. */
    fun onSideEnd(left: Boolean, flick: Boolean): Boolean {
        if (!hint.active) return false
        val felt = hint.ticks
        if (!hint.end(flick)) return false
        if (!felt) performHapticFeedbackSafe()
        performAction(sideAction(left))
        return true
    }

    /** The action for a Home Screen side swipe; "pkg:" values fall back to normal paging if that app isn't installed. */
    fun sideAction(left: Boolean): String = resolveAction(if (left) prefs.gSwipeLeft else prefs.gSwipeRight)

    private fun resolveAction(a: String): String {
        if (!a.startsWith("pkg:")) return a
        val pkg = a.removePrefix("pkg:")
        return model.apps.firstOrNull { it.pkg == pkg && !it.isWork }?.let { "app:" + it.key } ?: "page"
    }
    private fun performHapticFeedbackSafe() { try { root.haptic(android.view.HapticFeedbackConstants.CONTEXT_CLICK) } catch (_: Exception) {} }
    fun onDoubleTap() { if (!editMode) performAction(prefs.gDoubleTap) }
    fun onEmptyTap() { if (editMode) exitEditMode() }
    fun onEmptyLongPress() = enterEditMode()

    private var twoKind = TwoFinger.Kind.NONE
    private fun twoAction(k: TwoFinger.Kind) = when (k) {
        TwoFinger.Kind.PINCH_IN -> prefs.gPinchIn
        TwoFinger.Kind.PINCH_OUT -> prefs.gPinchOut
        TwoFinger.Kind.LEFT -> prefs.gTwoLeft
        TwoFinger.Kind.RIGHT -> prefs.gTwoRight
        TwoFinger.Kind.UP -> prefs.gTwoUp
        TwoFinger.Kind.DOWN -> prefs.gTwoDown
        TwoFinger.Kind.NONE -> "none"
    }

    /** Two fingers moving: pinch or swipe, whichever it looks like so far. */
    fun onTwoFingerMove(r: TwoFinger.Read) {
        if (editMode) return
        if (r.kind != twoKind || !hint.active) {
            // Wait until it is clear what it is; the first wobble of two fingers shows nothing
            if (r.progress < 0.2f) { if (hint.active) hint.move(0f); return }
            twoKind = r.kind
            val edge = when (r.kind) {
                TwoFinger.Kind.LEFT -> GestureHintView.Edge.RIGHT
                TwoFinger.Kind.RIGHT -> GestureHintView.Edge.LEFT
                TwoFinger.Kind.UP -> GestureHintView.Edge.BOTTOM
                TwoFinger.Kind.DOWN -> GestureHintView.Edge.TOP
                else -> GestureHintView.Edge.MIDDLE
            }
            hint.begin(edge, resolveAction(twoAction(r.kind)), 1f)
        }
        hint.move(r.progress)
    }

    fun onTwoFingerEnd(cancelled: Boolean) {
        val k = twoKind
        twoKind = TwoFinger.Kind.NONE
        if (!hint.active) return
        if (cancelled || editMode) { hint.cancel(); return }
        val felt = hint.ticks
        if (!hint.end()) return
        if (!felt) performHapticFeedbackSafe()
        performAction(twoAction(k))
    }

    // ---------------------------------------------------------------- Reachability (realme "icon pull-down")

    /** True while the Home Screen is pulled down for one-handed use. */
    var reachOn = false
        private set
    private var reachCatcher: View? = null
    private val reachMax get() = profile.height * 0.40f

    fun onReachMove(dy: Float) {
        home.animate().cancel()
        home.translationY = (dy * 0.85f).coerceIn(0f, reachMax)
        Glass.invalidateBackdrop()
    }

    fun onReachEnd(dy: Float, vy: Float) {
        if (dy > 48.dp || vy > 900f) enterReach() else exitReach()
    }

    fun enterReach() {
        reachOn = true
        animateHomeY(reachMax)
        val c = reachCatcher ?: View(this).also { v ->
            v.setOnClickListener { exitReach() }
            root.addView(v, root.indexOfChild(overlayLayer), FrameLayout.LayoutParams(MATCH, 0))
            reachCatcher = v
        }
        c.layoutParams = (c.layoutParams as FrameLayout.LayoutParams).apply { height = reachMax.toInt() }
        c.visibility = View.VISIBLE
        root.haptic(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }

    fun exitReach(animate: Boolean = true) {
        reachCatcher?.visibility = View.GONE
        if (!reachOn && home.translationY == 0f) return
        reachOn = false
        if (animate) animateHomeY(0f) else { home.animate().cancel(); home.translationY = 0f; Glass.invalidateBackdrop() }
    }

    private fun animateHomeY(to: Float) {
        home.animate().cancel()
        home.animate().translationY(to).setDuration(Anim.d(320)).setInterpolator(Anim.ease)
            .setUpdateListener { Glass.invalidateBackdrop() }.start()
    }

    /** iOS: a blue dot marks apps installed since Tubelight was set up, until they are opened. */
    fun isNewApp(a: AppInfo?): Boolean {
        if (a == null || !prefs.newDot) return false
        val first = prefs.firstRun
        return first > 0 && a.firstInstall > first && model.stats.lastLaunch(a.key) < a.firstInstall &&
            System.currentTimeMillis() - a.firstInstall < 14L * 86_400_000L
    }

    // ---------------------------------------------------------------- perspective (tilt parallax) wallpaper

    private val homeShake by lazy { com.nimbus.launcher.ui.HomeShake(this) }
    private var sensorOn = false
    private var baseX = Float.NaN
    private var baseY = Float.NaN
    private val tiltListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val gx = e.values[0]; val gy = e.values[1]
            if (baseX.isNaN()) { baseX = gx; baseY = gy }
            baseX += (gx - baseX) * 0.01f; baseY += (gy - baseY) * 0.01f
            wallView.setParallax(((gx - baseX) / 3.5f).coerceIn(-1f, 1f), ((gy - baseY) / 3.5f).coerceIn(-1f, 1f))
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }

    private fun updateTiltSensor(on: Boolean) {
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return
        val want = on && prefs.perspective && !app.wallpapers.isSystem
        if (want == sensorOn) return
        sensorOn = want
        if (want) {
            val s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
            baseX = Float.NaN
            sm.registerListener(tiltListener, s, android.hardware.SensorManager.SENSOR_DELAY_GAME)
        } else {
            sm.unregisterListener(tiltListener)
            wallView.setParallax(0f, 0f)
        }
    }

    override fun onPause() {
        super.onPause()
        homeShake.pause()
        updateTiltSensor(false)
    }

    fun performAction(action: String) {
        exitReach()
        val a = resolveAction(action)
        if (a == "page") return
        if (a.startsWith("app:")) {
            val info = model.app(a.removePrefix("app:"))
            if (info != null) launchApp(info, null) else toast("That app isn't installed any more")
            return
        }
        when (a) {
            "spotlight" -> openSpotlight()
            "control" -> openControlCenter()
            "notifcenter" -> openNotificationCenter()
            "notifications" -> if (!SysActions.expandNotifications(this)) promptGestureService()
            "quicksettings" -> if (!SysActions.expandQuickSettings(this)) promptGestureService()
            "library" -> if (workspace.hasLibrary) workspace.snapToPage(workspace.childCount - 1) else openSpotlight()
            "today" -> if (workspace.hasToday) workspace.snapToPage(0)
            "lock" -> lockWithAnimation()
            "recents" -> if (!SysActions.recents()) promptGestureService()
            "settings" -> openSettings()
            "care" -> openDeviceCare()
            "edit" -> enterEditMode()
            "pie" -> overlays.show(com.nimbus.launcher.ui.overlay.PieMenuOverlay(this))
            "widgets" -> openWidgetPicker()
            "camera" -> if (!safeStart(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) toast("No camera app found")
            "assistant" -> if (!safeStart(Intent(Intent.ACTION_VOICE_COMMAND)) && !safeStart(Intent(Intent.ACTION_ASSIST))) toast("No assistant found")
            "voice" -> startVoiceSearch()
            "torch" -> toggleTorch()
            "focus" -> toggleFocusMode()
            "paylog" -> safeStart(com.nimbus.launcher.money.Money.addIntent(this))
            "money" -> safeStart(com.nimbus.launcher.money.Money.openIntent(this))
            "scanpay" -> com.nimbus.launcher.model.PayApps.scanAndPay(this)
        }
    }

    private var notch: com.nimbus.launcher.island.HomeNotch? = null
    private var torchOn = false

    /** Torch on/off from a gesture. */
    fun toggleTorch() {
        try {
            val cm = getSystemService(android.hardware.camera2.CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return toast("No torch on this phone")
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
        } catch (e: Exception) { toast("Couldn't switch the torch") }
    }

    /**
     * Focus Mode (from Zpic and Pixel's Digital Wellbeing): while it's on, every app with a Mindful
     * Pause or a daily limit asks "Stay focused?" before it opens.
     */
    fun toggleFocusMode() {
        prefs.focusMode = !prefs.focusMode
        toast(if (prefs.focusMode) "Focus on: distracting apps need an extra tap" else "Focus off")
        WidgetRegistry.refreshAll()
    }

    fun promptGestureService() {
        if (!BuildConfig.GESTURES) {
            IosAlert.show(
                this, "Needs Tubelight Full",
                "Lock, Recents and Screenshot are optional actions in Tubelight Full. You can choose another gesture here.",
                listOf(IosAlert.Button("OK", IosAlert.CANCEL), IosAlert.Button("Change Gesture") { openSettings("gestures") })
            )
            return
        }
        IosAlert.show(
            this, "Turn on Tubelight Gestures",
            "To lock the screen with a double-tap, open notifications or take screenshots, Android requires the Tubelight accessibility service. It only performs these actions and never reads your screen.",
            listOf(IosAlert.Button("Not Now", IosAlert.CANCEL), IosAlert.Button("Open Settings") { SysActions.openAccessibilitySettings(this) })
        )
    }

    // ---------------------------------------------------------------- open things

    fun openSpotlight() {
        exitReach()
        if (overlays.find<SpotlightOverlay>() != null) return
        if (editMode) exitEditMode()
        overlays.show(SpotlightOverlay(this))
    }

    fun openControlCenter() {
        if (overlays.find<ControlCenterOverlay>() != null) return
        overlays.show(ControlCenterOverlay(this))
    }

    fun openWidgetPicker() = overlays.show(WidgetPickerOverlay(this))

    fun openNotificationCenter() {
        exitReach()
        if (overlays.find<com.nimbus.launcher.ui.overlay.NotificationCenterOverlay>() != null) return
        if (editMode) exitEditMode()
        overlays.show(com.nimbus.launcher.ui.overlay.NotificationCenterOverlay(this))
    }

    fun openSettings(page: String? = null) {
        safeStart(Intent(this, SettingsActivity::class.java).apply { if (page != null) putExtra("page", page) })
    }

    fun openDeviceCare() { safeStart(Intent(this, OptimizerActivity::class.java)) }

    fun openClockApp() {
        if (!safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))) toast("No clock app found")
    }

    fun openCalendarApp() {
        if (!safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))) toast("No calendar app found")
    }

    fun editNote() {
        IosAlert.show(this, "Notes", null, listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") { text -> prefs.notesText = text?.trim().orEmpty(); WidgetRegistry.refreshAll() }
        ), input = prefs.notesText, inputHint = "Write something…", multiline = true)
    }

    /**
     * Pixel style (inspired by Pixel Launcher, PixelOS and Zpic): At a Glance on the wallpaper,
     * a calm empty middle, one row of favourites, the search bar, and a shelf-less dock.
     * Circle icons, Material You colours and tonal widgets; every other app is a swipe up away.
     */
    fun applyPixelStyle() {
        if (model.apps.isEmpty()) { toast("Still loading your apps, try again in a moment"); return }
        prefs.iconShape = "circle"
        prefs.widgetStyle = "material"
        prefs.materialYou = true
        prefs.showLabels = true
        prefs.pageEffect = "slide"
        prefs.sp.edit().putBoolean("dock_shelf", false).putString("home_style", "pixel").apply()
        model.pixelHome()
        app.applyGlobals()
        recreate()
    }

    /** Daily open limit for one app. */
    fun chooseOpenLimit(a: AppInfo) {
        val cur = prefs.openLimit(a.key)
        val buttons = listOf(0, 1, 3, 5, 10, 20).map { n ->
            IosAlert.Button((if (n == cur) "✓  " else "") + if (n == 0) "No Limit" else "$n times a day") {
                prefs.setOpenLimit(a.key, n)
                toast(if (n == 0) "${a.label} has no daily limit" else "${a.label}: $n opens a day")
            }
        } + IosAlert.Button("Cancel", IosAlert.CANCEL)
        IosAlert.show(this, "Daily Limit", "Opened ${prefs.opensToday(a.key)} times today through Tubelight. After the limit, it asks before opening.", buttons)
    }

    /** Checklist widget: one item per line. */
    fun editChecklist() {
        val C = com.nimbus.launcher.ui.widgets.ChecklistWidget
        IosAlert.show(this, "Checklist", "One item per line. Tap an item on the widget to tick it off.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") { text ->
                val old = C.items(prefs.sp).associateBy { it.removePrefix("[x] ") }
                // Keep ticks on items that are still there
                val lines = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.map { l -> old[l.removePrefix("[x] ")] ?: l }
                prefs.sp.edit().putString(C.PREF, lines.joinToString("\n")).apply()
                WidgetRegistry.refreshAll()
            }
        ), input = C.items(prefs.sp).joinToString("\n") { it.removePrefix("[x] ") }, inputHint = "Buy milk", multiline = true)
    }

    /** Clock Styles widget: faces and options, over the Home Screen. */
    fun chooseClockStyle() = overlays.show(com.nimbus.launcher.ui.widgets.ClockSheet(this))

    /** World Clock widget: type up to four cities. */
    fun chooseWorldCities() {
        val W = com.nimbus.launcher.ui.widgets.WorldClockWidget
        val cur = (prefs.sp.getString(W.PREF, W.DEFAULT) ?: W.DEFAULT).split(',').filter { it.isNotBlank() }.joinToString(", ") { W.cityName(it) }
        IosAlert.show(this, "World Clock", "Up to four cities, separated by commas (for example London, Dubai, New York, Tokyo).", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") { text ->
                val zones = W.parse(text.orEmpty())
                if (zones.isEmpty()) { toast("Couldn't find those cities"); return@Button }
                prefs.sp.edit().putString(W.PREF, zones.joinToString(",")).apply()
                WidgetRegistry.refreshAll()
                toast(zones.joinToString(", ") { W.cityName(it) })
            }
        ), input = cur, inputHint = "London, Tokyo")
    }

    /** Countdown widget: name it, then pick the date. */
    fun editCountdown() {
        val C = com.nimbus.launcher.ui.widgets.CountdownWidget
        IosAlert.show(this, "Countdown", "What are you counting down to?", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Next: Pick Date") { text ->
                val title = text?.trim().orEmpty().ifEmpty { "My Day" }
                val cal = java.util.Calendar.getInstance().apply {
                    val saved = prefs.sp.getLong(C.DATE, 0L)
                    timeInMillis = if (saved > System.currentTimeMillis()) saved else C.defaultTarget()
                }
                android.app.DatePickerDialog(this, { _, y, m, d ->
                    val t = java.util.Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }
                    prefs.sp.edit().putString(C.TITLE, title).putLong(C.DATE, t.timeInMillis).apply()
                    WidgetRegistry.refreshAll()
                }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
            }
        ), input = prefs.sp.getString(C.TITLE, "") ?: "", inputHint = "Birthday, Diwali, Exams…")
    }

    fun askWeatherCity() {
        IosAlert.show(this, "Weather", "Type your city (for example Hyderabad), or use your location. Weather data comes from Open-Meteo; only the city's coordinates are sent.", listOf(
            IosAlert.Button("Use My Location") { useMyLocation() },
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") { text ->
                val name = text?.trim().orEmpty()
                if (name.isEmpty()) return@Button
                toast("Finding $name…")
                com.nimbus.launcher.ui.widgets.WeatherStore.setCity(prefs, name) { ok ->
                    toast(if (ok) "Weather set to ${prefs.weatherCity}" else "Couldn't find “$name”. Check the spelling or your internet.")
                    WidgetRegistry.refreshAll()
                }
            }
        ), input = prefs.weatherCity, inputHint = "City")
    }

    private val weatherApps = listOf("com.coloros.weather2", "com.oplus.weather", "com.oneplus.weather", "com.miui.weather2", "com.sec.android.daemonapp")
    fun hasWeatherApp() = weatherApps.any { packageManager.getLaunchIntentForPackage(it) != null }

    /** Asks for approximate location (once) and sets the Weather widget to where you are. */
    fun useMyLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), 42)
            return
        }
        val lm = getSystemService(android.location.LocationManager::class.java)
        fun use(l: android.location.Location) {
            toast("Finding your city…")
            com.nimbus.launcher.ui.widgets.WeatherStore.setLocation(this, prefs, l.latitude, l.longitude) { toast("Weather set to ${prefs.weatherCity}"); WidgetRegistry.refreshAll() }
        }
        val last = listOf(android.location.LocationManager.FUSED_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
        if (last != null) { use(last); return }
        try {
            lm.getCurrentLocation(android.location.LocationManager.NETWORK_PROVIDER, null, mainExecutor) { l -> if (l != null) use(l) else toast("Turn on Location, then try again") }
        } catch (e: Exception) { toast("Turn on Location, then try again") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (requestCode == 42 && ok) useMyLocation()
        if (requestCode == 43 && ok) overlays.find<com.nimbus.launcher.ui.overlay.SpotlightOverlay>()?.requery()
        if (requestCode == 44 && ok) WidgetRegistry.refreshAll()
        if (requestCode == 45) { WidgetRegistry.refreshAll(); Exec.main.postDelayed({ setupWizard() }, 300) }
    }

    /** Opens the phone's own Weather app (realme Weather), or a web forecast when there is none. */
    fun openWeather() {
        for (p in weatherApps) packageManager.getLaunchIntentForPackage(p)?.let { if (safeStart(it)) return }
        val q = android.net.Uri.encode("weather ${prefs.weatherCity}")
        safeStart(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=$q")))
    }

    fun openCategory(title: String, keys: List<String>, from: RectF) {
        overlays.show(FolderOverlay(this, null, title, keys, from))
    }

    private fun openFolder(v: IconView) {
        val f = v.item as? FolderItem ?: return
        val win = v.windowRect()
        val ir = v.iconRect()
        val rect = RectF(win.left + ir.left, win.top + ir.top, win.left + ir.right, win.top + ir.bottom)
        overlays.show(FolderOverlay(this, f, f.name, f.apps.filter { model.isVisible(it) }, rect))
    }

    private var bankPrompted = false

    private fun devOptionsOn() = try { android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (e: Exception) { false }

    /** Apps the user chose to open past their limit or Focus Mode, for this one launch. */
    private val limitGrace = HashMap<String, Long>()
    private fun limitPassed(key: String) = (limitGrace[key] ?: 0L) > android.os.SystemClock.elapsedRealtime()
    private fun passLimit(key: String) { limitGrace[key] = android.os.SystemClock.elapsedRealtime() + 20_000L }

    fun launchApp(a: AppInfo, v: View?, shortcut: ShortcutInfo? = null) {
        // Bank-safe: banking apps block outside accessibility services and Developer options
        if (BuildConfig.GESTURES && !bankPrompted && com.nimbus.launcher.model.PayApps.isPayment(a.pkg, a.label) && SysActions.gestureServiceEnabled(this)) {
            bankPrompted = true
            val dev = if (devOptionsOn()) "\n\nAlso turn off Developer options (Settings › Additional settings › Developer options), if your banking app requires it." else ""
            IosAlert.show(this, "Opening a banking app", "Some bank and UPI apps restrict accessibility services like Tubelight Gestures. Turn it off while you bank? Turn it back on any time in Settings › Setup & Home Style.$dev", listOf(
                IosAlert.Button("Open Anyway", IosAlert.CANCEL) { launchApp(a, v, shortcut) },
                IosAlert.Button("Turn Off & Open") {
                    com.nimbus.launcher.service.GestureService.turnOff()
                    Exec.main.postDelayed({ launchApp(a, v, shortcut) }, 600)
                }
            ))
            return
        }
        // Daily open limit (from Zpic's focus tools)
        val limit = prefs.openLimit(a.key)
        if (limit > 0 && prefs.opensToday(a.key) >= limit && !limitPassed(a.key)) {
            IosAlert.show(this, "Daily limit reached", "You've opened ${a.label} ${prefs.opensToday(a.key)} times today. Your limit is $limit a day.", listOf(
                IosAlert.Button("OK", IosAlert.CANCEL),
                IosAlert.Button("Open Once More") { passLimit(a.key); launchApp(a, v, shortcut) }
            ))
            return
        }
        if (prefs.focusMode && (a.key in prefs.mindfulApps || limit > 0) && !limitPassed(a.key)) {
            IosAlert.show(this, "Stay focused?", "Focus Mode is on, and ${a.label} is one of your distracting apps.", listOf(
                IosAlert.Button("Stay Focused", IosAlert.CANCEL),
                IosAlert.Button("Open ${a.label}") { passLimit(a.key); launchApp(a, v, shortcut) },
                IosAlert.Button("Turn Focus Off") { toggleFocusMode(); launchApp(a, v, shortcut) }
            ))
            return
        }
        if (a.key in prefs.mindfulApps && !com.nimbus.launcher.ui.overlay.MindfulOverlay.inGrace(a.key)) {
            overlays.show(com.nimbus.launcher.ui.overlay.MindfulOverlay(this, a) { launchApp(a, null, shortcut) })
            return
        }
        if (a.key in prefs.lockedApps) { authenticate(a.label) { launchAppNow(a, v, shortcut) }; return }
        launchAppNow(a, v, shortcut)
    }

    /** App Lock: fingerprint (or PIN) via the system BiometricPrompt before opening a locked app. */
    fun authenticate(title: String, onOk: () -> Unit) {
        try {
            val b = android.hardware.biometrics.BiometricPrompt.Builder(this)
                .setTitle("Unlock $title")
                .setSubtitle("Tubelight App Lock")
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            }
            val bm = getSystemService(android.hardware.biometrics.BiometricManager::class.java)
            val can = bm?.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            if (can != null && can != android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS) {
                toast("Set up a fingerprint or screen lock first (Settings › Password & security)")
                return
            }
            b.build().authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { onOk() }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (errorCode != android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                        errorCode != android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED) toast(errString ?: "Authentication failed")
                }
            })
        } catch (e: Exception) {
            toast("Set a screen lock first to use App Lock")
        }
    }

    private fun launchAppNow(a: AppInfo, v: View?, shortcut: ShortcutInfo?) {
        val la = getSystemService(LauncherApps::class.java)
        var bounds: Rect? = null
        var opts: Bundle? = null
        if (v != null && v.isAttachedToWindow) {
            val r = if (v is IconView) v.iconRect() else RectF(0f, 0f, v.width.toFloat(), v.height.toFloat())
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            bounds = Rect((loc[0] + r.left).toInt(), (loc[1] + r.top).toInt(), (loc[0] + r.right).toInt(), (loc[1] + r.bottom).toInt())
            opts = when (prefs.openAnim) {
                "reveal" -> ActivityOptions.makeClipRevealAnimation(v, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt()).toBundle()
                "system" -> null
                else -> ActivityOptions.makeScaleUpAnimation(v, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt()).toBundle()
            }
        }
        prefs.countOpen(a.key)
        val wasNew = isNewApp(a)
        try {
            if (shortcut != null) la.startShortcut(shortcut, bounds, opts)
            else la.startMainActivity(a.component, a.user, bounds, opts)
            model.stats.record(a.key)
            if (wasNew) { (v as? IconView)?.newDot = false; Exec.main.postDelayed({ if (bound) rebindPages(false) }, 800) }
        } catch (e: Exception) {
            toast("Unable to open ${a.label}")
        }
    }

    // ---------------------------------------------------------------- IconHost

    override fun onIconClick(v: IconView) {
        when (v.kind) {
            IconView.Kind.APP -> { val a = v.appKey?.let { model.app(it) } ?: return; launchApp(a, v) }
            IconView.Kind.FOLDER -> {
                val f = v.item as? FolderItem
                val key = v.tappedKey
                if (f != null && f.large && key != null) model.app(key)?.let { launchApp(it, v) } ?: openFolder(v)
                else openFolder(v)
            }
            IconView.Kind.SHORTCUT -> when (val item = v.item) {
                is ShortcutItem -> HomeShortcuts.launch(this, item)
                is ActionItem -> if (HomeActions.known(item.action)) performAction(item.action)
                else -> {}
            }
        }
    }

    override fun canDrag(v: IconView): Boolean = !prefs.lockLayout && when (v.container) {
        IconView.Container.PAGE, IconView.Container.DOCK -> v.item != null
        IconView.Container.FOLDER -> v.folderRef != null
        else -> false
    }

    override fun onIconDragStart(v: IconView, rawX: Float, rawY: Float) {
        if (!canDrag(v)) return
        overlays.find<ContextMenuOverlay>()?.dismiss(false)
        if (!editMode) enterEditMode()
        if (!editMode) return
        if (v.container == IconView.Container.FOLDER) {
            val f = v.folderRef ?: return
            val k = v.appKey ?: return
            drag.startFromFolder(f, k, v, rawX, rawY)
            overlays.find<FolderOverlay>()?.dismiss(false)
        } else {
            val item = v.item ?: return
            drag.start(item, v, rawX, rawY)
        }
    }

    override fun onRemoveClick(v: IconView) { v.item?.let { confirmRemove(it) } }

    override fun onIconLongPress(v: IconView) {
        if (editMode) return
        val win = v.windowRect()
        val ir = v.iconRect()
        val anchor = RectF(win.left + ir.left, win.top + ir.top, win.left + ir.right, win.top + ir.bottom)
        val entries = ArrayList<MenuEntry>()
        when (v.kind) {
            IconView.Kind.APP -> {
                val a = v.appKey?.let { model.app(it) } ?: return
                appMenuEntries(a, v.container, v, entries)
            }
            IconView.Kind.FOLDER -> {
                val f = v.item as? FolderItem ?: return
                entries += MenuEntry("Rename", Glyph.EDIT) { renameFolder(f) }
                if (v.container == IconView.Container.PAGE) entries += MenuEntry(if (f.large) "Make Small Folder" else "Make Large Folder", Glyph.WIDGET) {
                    f.large = !f.large
                    model.normalize(); model.saveLayout(); rebindPages(true)
                }
                entries += MenuEntry("Edit Home Screen", Glyph.GRID) { enterEditMode() }
                entries += MenuEntry("Remove Folder", Glyph.MINUS, destructive = true) { confirmRemove(f) }
            }
            IconView.Kind.SHORTCUT -> {
                val s = v.item ?: return
                entries += MenuEntry("Edit Home Screen", Glyph.GRID) { enterEditMode() }
                entries += MenuEntry(if (s is ActionItem) "Remove Action" else "Remove Bookmark", Glyph.MINUS, destructive = true) { confirmRemove(s) }
            }
        }
        overlays.show(ContextMenuOverlay(this, anchor, v.iconBitmap(), entries))
    }

    fun showAppMenu(a: AppInfo, anchor: RectF, container: IconView.Container) {
        val entries = ArrayList<MenuEntry>()
        appMenuEntries(a, container, null, entries)
        val bmp = model.icon(a.key)
        overlays.show(ContextMenuOverlay(this, anchor, bmp, entries))
    }

    private fun appMenuEntries(a: AppInfo, container: IconView.Container, v: IconView?, entries: ArrayList<MenuEntry>) {
        HomeShortcuts.append(this, a, entries)
        if (SysActions.usageAccessGranted(this)) {
            val ms = try {
                val usm = getSystemService(android.app.usage.UsageStatsManager::class.java)
                val from = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
                com.nimbus.launcher.util.UsageToday.today(this)[a.pkg] ?: 0L
            } catch (e: Exception) { 0L }
            if (ms >= 60_000L) {
                val m = ms / 60_000L
                entries += MenuEntry("Used " + (if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m") + " today", Glyph.HOURGLASS) { openDigitalWellbeing() }.also { it.groupEnd = true }
            }
        }
        val onHome = container == IconView.Container.PAGE || container == IconView.Container.DOCK || container == IconView.Container.FOLDER
        if (onHome) entries += MenuEntry("Edit Home Screen", Glyph.GRID) { enterEditMode() }
        else if (model.layout.findApp(a.key) == null) entries += MenuEntry("Add to Home Screen", Glyph.PLUS) {
            if (model.addToHome(a.key)) toast("Added to Home Screen")
        }
        if (container == IconView.Container.LIBRARY) entries += com.nimbus.launcher.ui.pages.AppGroupMenu.entry(this, a)
        entries += MenuEntry("Rename", Glyph.EDIT) { renameApp(a) }
        entries += MenuEntry("Share App", Glyph.SHARE) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "${a.label}: https://play.google.com/store/apps/details?id=${a.pkg}")
            safeStart(Intent.createChooser(send, "Share ${a.label}"))
        }
        entries += MenuEntry("App Info", Glyph.INFO) {
            try { getSystemService(LauncherApps::class.java).startAppDetailsActivity(a.component, a.user, null, null) } catch (e: Exception) { SysActions.appDetails(this, a.pkg) }
        }
        entries += MenuEntry("Hide App", Glyph.EYE_OFF) { hideApp(a) }
        val mindful = a.key in prefs.mindfulApps
        entries += MenuEntry(if (mindful) "Remove Mindful Pause" else "Add Mindful Pause", Glyph.HOURGLASS) {
            prefs.mindfulApps = if (mindful) prefs.mindfulApps - a.key else prefs.mindfulApps + a.key
            toast(if (mindful) "${a.label} opens straight away again" else "${a.label} now opens after a short mindful pause")
        }
        val lim = prefs.openLimit(a.key)
        entries += MenuEntry(if (lim > 0) "Daily Limit: $lim opens" else "Set Daily Limit", Glyph.HOURGLASS) { chooseOpenLimit(a) }
        val locked = a.key in prefs.lockedApps
        entries += MenuEntry(if (locked) "Remove App Lock" else "Lock with Fingerprint", Glyph.FINGERPRINT) {
            if (locked) authenticate(a.label) { prefs.lockedApps = prefs.lockedApps - a.key; toast("${a.label} unlocked") }
            else { prefs.lockedApps = prefs.lockedApps + a.key; toast("${a.label} now needs your fingerprint") }
        }
        if (container == IconView.Container.FOLDER && v?.folderRef != null) {
            entries += MenuEntry("Remove from Folder", Glyph.FOLDER) { removeFromFolder(v.folderRef!!, a.key) }
        }
        val item = v?.item
        if (onHome && item != null) entries += MenuEntry("Remove App", Glyph.MINUS, destructive = true) { confirmRemove(item) }
        else entries += MenuEntry("Delete App", Glyph.TRASH, destructive = true) { confirmDelete(a) }
    }

    fun onWidgetLongPress(w: WidgetContainer) {
        if (editMode) return
        val entries = ArrayList<MenuEntry>()
        if (w.item.kind == Widgets.NOTES) entries += MenuEntry("Edit Note", Glyph.EDIT) { editNote() }
        if (w.item.kind == Widgets.WEATHER) entries += MenuEntry("Change City", Glyph.LOCATION) { askWeatherCity() }
        if (w.item.kind == Widgets.WEATHER) entries += MenuEntry("Open Weather App", Glyph.CLOUD_SUN) { openWeather() }
        if (w.item.kind == Widgets.SCREENTIME && !SysActions.usageAccessGranted(this)) entries += MenuEntry("Allow Usage Access", Glyph.HOURGLASS) { SysActions.requestUsageAccess(this) }
        if (w.item.kind == Widgets.SCREENTIME) entries += MenuEntry("Open Digital Wellbeing", Glyph.HOURGLASS) { openDigitalWellbeing() }
        when (w.item.kind) {
            Widgets.WORLDCLOCK -> entries += MenuEntry("Choose Cities", Glyph.LOCATION) { chooseWorldCities() }
            Widgets.COUNTDOWN -> entries += MenuEntry("Set Countdown", Glyph.CALENDAR) { editCountdown() }
            Widgets.CHECKLIST -> {
                entries += MenuEntry("Edit Checklist", Glyph.EDIT) { editChecklist() }
                entries += MenuEntry("Clear Done Items", Glyph.MINUS) {
                    val C = com.nimbus.launcher.ui.widgets.ChecklistWidget
                    prefs.sp.edit().putString(C.PREF, C.items(prefs.sp).filter { !it.startsWith("[x] ") }.joinToString("\n")).apply()
                    WidgetRegistry.refreshAll()
                }
            }
            Widgets.STOPWATCH -> entries += MenuEntry("Reset Stopwatch", Glyph.MINUS) {
                com.nimbus.launcher.ui.widgets.StopwatchWidget.reset(prefs.sp); WidgetRegistry.refreshAll()
            }
            Widgets.GAME -> {
                entries += MenuEntry("New Game", Glyph.SPARKLE) { com.nimbus.launcher.ui.widgets.GameWidget.clear(); WidgetRegistry.refreshAll() }
                entries += MenuEntry("Reset Score", Glyph.MINUS) {
                    prefs.sp.edit().remove("ttt_you").remove("ttt_ai").remove("ttt_draw").apply()
                    com.nimbus.launcher.ui.widgets.GameWidget.clear(); WidgetRegistry.refreshAll()
                }
            }
        }
        if ((w.item.kind == Widgets.CALENDAR || w.item.kind == Widgets.GLANCE) && checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            entries += MenuEntry("Show My Events", Glyph.CALENDAR) { requestPermissions(arrayOf(android.Manifest.permission.READ_CALENDAR), 44) }
        w.widget?.menu()?.let { entries += it }
        val sizes = Widgets.sizes(w.item.kind).flatMap { (sx, sy) -> if (sx == 4 && profile.cols > 4) listOf(4 to sy, profile.cols to sy) else listOf(sx to sy) }
            .filter { it.first <= profile.cols && it.second <= profile.rows }
        if (sizes.size > 1 && !prefs.lockLayout) entries += MenuEntry("Resize Widget", Glyph.WIDGET) { chooseWidgetSize(w.item, sizes) }
        entries += MenuEntry("Edit Home Screen", Glyph.GRID) { enterEditMode() }
        entries += MenuEntry("Remove Widget", Glyph.MINUS, destructive = true) { confirmRemove(w.item) }
        overlays.show(ContextMenuOverlay(this, w.contentRectInWindow(), w.snapshot(), entries))
    }

    fun canDragWidget() = !prefs.lockLayout

    /** Google's Digital Wellbeing (or realme's), else Device Care. */
    fun openDigitalWellbeing() {
        val tries = listOf(
            Intent().setClassName("com.google.android.apps.wellbeing", "com.google.android.apps.wellbeing.settings.TopLevelSettingsActivity"),
            Intent("android.settings.DIGITAL_WELLBEING"),
            packageManager.getLaunchIntentForPackage("com.realme.wellbeing"),
            packageManager.getLaunchIntentForPackage("com.google.android.apps.wellbeing")
        )
        for (i in tries) if (i != null && safeStart(i)) return
        openDeviceCare()
    }

    private val REQ_VOICE = 77

    /** Speak to search; "open WhatsApp" (or "WhatsApp kholo") opens the app straight away. */
    fun startVoiceSearch() {
        val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say an app, like “open WhatsApp”")
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        try { startActivityForResult(i, REQ_VOICE) } catch (e: Exception) { toast("Voice input isn't available on this phone") }
    }

    private fun onVoice(text: String?) {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return
        val m = Regex("^(?:open|launch|start|show)\\s+(.+)$", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)
            ?: Regex("^(.+?)\\s+(?:kholo|open karo|chalao|open)$", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)
        val app = m?.let { com.nimbus.launcher.ui.overlay.SearchEngine.searchApps(model.visibleApps, it, 1).firstOrNull() }
        val sp = overlays.find<com.nimbus.launcher.ui.overlay.SpotlightOverlay>()
        if (app != null) { sp?.dismiss(false); launchApp(app, null) }
        else if (sp != null) sp.setQuery(t) else { openSpotlight(); overlays.find<com.nimbus.launcher.ui.overlay.SpotlightOverlay>()?.setQuery(t) }
    }

    /** Old-TV style screen-off: the Home Screen folds into a bright line, then a dot, then the screen locks. */
    private fun lockWithAnimation() {
        if (!SysActions.gestureServiceEnabled(this)) { promptGestureService(); return }
        if (Anim.reduceMotion || !prefs.screenOffAnim) { if (!SysActions.lockScreen()) promptGestureService(); return }
        val v = com.nimbus.launcher.ui.ScreenOffView(this)
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.play {
            if (!SysActions.lockScreen()) promptGestureService()
            root.postDelayed({ root.removeView(v) }, 450)
        }
    }


    /** Mini 2x1, Slim 4x1, Small 2x2, Medium 4x2, Large 4x4: whatever this widget supports. */
    private fun chooseWidgetSize(item: WidgetItem, sizes: List<Pair<Int, Int>>) {
        val buttons = sizes.map { (sx, sy) ->
            val current = item.sx == sx && item.sy == sy
            IosAlert.Button((if (current) "✓  " else "") + "${Widgets.sizeName(sx, sy)}  ·  $sx×$sy") {
                if (!current) {
                    item.sx = sx; item.sy = sy
                    model.normalize(); model.saveLayout(); rebindPages(true)
                }
            }
        } + IosAlert.Button("Cancel", IosAlert.CANCEL)
        IosAlert.show(this, "Widget Size", "To move it, hold the widget and drag it anywhere, or to the screen edge for another page.", buttons)
    }

    fun onWidgetDragStart(w: WidgetContainer, rawX: Float, rawY: Float) {
        if (prefs.lockLayout) return
        overlays.find<ContextMenuOverlay>()?.dismiss(false)
        if (!editMode) enterEditMode()
        drag.start(w.item, w, rawX, rawY)
    }

    // ---------------------------------------------------------------- editing

    fun enterEditMode() {
        exitReach()
        if (editMode || !bound) return // nothing to arrange before the saved layout is there
        if (prefs.lockLayout) { toast("Home Screen layout is locked (Tubelight Settings › Home Screen)"); return }
        editMode = true
        if (!workspace.isHomePage(workspace.currentPage)) workspace.snapToPage(workspace.homeStart)
        library?.closeList()
        setEditingFlags(true)
        window.insetsController?.let {
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsets.Type.statusBars())
        }
        for (bar in listOf(arrangeTop, arrangeBottom)) {
            bar.animate().cancel()
            bar.visibility = View.VISIBLE
            bar.alpha = 0f
            bar.animate().alpha(1f).setDuration(200).start()
        }
        fitToBars()
        startWiggle()
    }

    /** Makes room for the Arrange bars, or takes the whole screen back. */
    private fun fitToBars() {
        profile = currentProfile()
        applyProfileToViews()
        rebindPages(true)
    }

    /** A new page at the end. It stays only if something is put on it. */
    private fun addPage() {
        if (!editMode) return
        val pages = model.layout.pages
        if (pages.last().isNotEmpty()) { pages.add(mutableListOf()); rebindPages(false) }
        else toast("This page is empty. Add something to keep it")
        workspace.post { workspace.snapToPage(workspace.homeStart + pages.size - 1) }
    }

    private fun chooseGrid() {
        val offered = GridFit.offered(restProfile.spec, prefs.sp.getBoolean("fit_large", false))
        IosAlert.show(this, "Grid", "Columns × rows. Anything that no longer fits moves to the next page.", offered.map { (c, r) ->
            IosAlert.Button((if (c == prefs.gridCols && r == prefs.gridRows) "✓  " else "") + "$c × $r") {
                // One change, so the layout is fitted to the new grid once
                prefs.sp.edit().putInt(Prefs.K.GRID_COLS, c).putInt(Prefs.K.GRID_ROWS, r).apply()
            }
        } + IosAlert.Button("Cancel", IosAlert.CANCEL))
    }

    /** Puts a new item in the first free place of the page you're on, and follows it if that page was full. */
    fun placeOnPage(item: Item): Boolean {
        if (!model.loaded || prefs.lockLayout) { toast("Home Screen layout is locked (Tubelight Settings › Home Screen)"); return false }
        val lay = model.layout
        if (lay.pages.isEmpty()) lay.pages.add(mutableListOf())
        lay.pages[currentHomeIndex().coerceIn(0, lay.pages.size - 1)].add(item)
        model.normalize()
        model.saveLayout()
        rebindPages(true)
        library?.markDirty()
        val page = lay.pageIndexOf(item)
        if (page >= 0 && page != currentHomeIndex()) workspace.post { workspace.snapToPage(workspace.homeStart + page) }
        return lay.containerOf(item) != null
    }

    fun exitEditMode() {
        if (!editMode) return
        editMode = false
        setEditingFlags(false)
        window.insetsController?.show(WindowInsets.Type.statusBars())
        for (bar in listOf(arrangeTop, arrangeBottom)) bar.animate().alpha(0f).setDuration(160).withEndAction { bar.visibility = View.GONE }.start()
        stopWiggle()
        model.normalize()
        model.saveLayout()
        fitToBars()
    }

    private fun setEditingFlags(on: Boolean) {
        notch?.invalidate() // it draws nothing while arranging
        WidgetRegistry.refreshAll() // Empty Space shows its outline only while editing
        for (cl in pageViews) for (v in cl.allViews()) {
            (v as? IconView)?.editing = on
            (v as? WidgetContainer)?.editing = on
        }
        for (v in dock.allViews()) (v as? IconView)?.editing = on
    }

    private var wiggleStart = 0L
    private val wiggleCb: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!editMode) return
            val t = (frameTimeNanos - wiggleStart) / 1_000_000_000f
            val cur = currentHomeIndex()
            for (i in cur - 1..cur + 1) pageViews.getOrNull(i)?.setWiggle(t, true)
            dock.setWiggle(t, true)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startWiggle() {
        if (prefs.reduceMotion) return
        wiggleStart = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(wiggleCb)
    }

    private fun stopWiggle() {
        Choreographer.getInstance().removeFrameCallback(wiggleCb)
        pageViews.forEach { it.setWiggle(0f, false) }
        dock.setWiggle(0f, false)
    }

    fun confirmRemove(item: Item) {
        when (item) {
            is AppItem -> {
                val a = model.app(item.key)
                val name = a?.label ?: "App"
                IosAlert.show(this, "Remove “$name”?", "Removing from Home Screen will keep the app in your App Library.", listOf(
                    IosAlert.Button("Delete App", IosAlert.DESTRUCTIVE) { a?.let { SysActions.uninstall(this, it.pkg) } },
                    IosAlert.Button("Remove from Home Screen") { removeItem(item) },
                    IosAlert.Button("Cancel", IosAlert.CANCEL)
                ))
            }
            is FolderItem -> IosAlert.show(this, "Remove “${item.name}”?", "The apps in this folder will stay in your App Library.", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Remove", IosAlert.DESTRUCTIVE) { removeItem(item) }
            ))
            is WidgetItem -> IosAlert.show(this, "Remove “${Widgets.title(item.kind)}”?", "Removing this widget will not delete any data.", listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Remove", IosAlert.DESTRUCTIVE) { removeItem(item) }
            ))
            is ShortcutItem -> IosAlert.show(this, "Remove “${item.label}”?", null, listOf(
                IosAlert.Button("Cancel", IosAlert.CANCEL),
                IosAlert.Button("Remove", IosAlert.DESTRUCTIVE) { removeItem(item) }
            ))
            is ActionItem -> removeItem(item) // nothing is lost, and Undo is right there
        }
    }

    private fun confirmDelete(a: AppInfo) {
        IosAlert.show(this, "Delete “${a.label}”?", "Deleting this app will also delete its data.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Delete", IosAlert.DESTRUCTIVE) { SysActions.uninstall(this, a.pkg) }
        ))
    }

    /** Takes an item off Home. For five seconds Undo puts it back where it was; only then is it really let go. */
    private fun removeItem(item: Item) {
        val slot = model.layout.slotOf(item) ?: return
        undoPill.settle()
        model.layout.remove(item)
        afterEdit()
        undoPill.show(onUndo = {
            if (!model.layout.restore(item, slot)) { release(item); toast("It's already on Home") }
            else {
                afterEdit()
                val page = model.layout.pageIndexOf(item)
                if (page >= 0 && workspace.isHomePage(workspace.currentPage)) workspace.post { workspace.snapToPage(workspace.homeStart + page) }
            }
        }, onExpire = { release(item) })
    }

    private fun afterEdit() {
        model.normalize()
        model.saveLayout()
        model.noteIfEmptied()
        rebindPages(true)
        library?.markDirty()
    }

    /** Gives back what Android or another app was holding for an item that is gone for good. */
    private fun release(item: Item) {
        if (model.layout.holds(item)) return
        when (item) {
            is WidgetItem -> if (item.appWidgetId >= 0 && item.appWidgetId !in com.nimbus.launcher.model.HomeUndo.widgetIds(this))
                try { widgetHost.deleteAppWidgetId(item.appWidgetId) } catch (_: Exception) {}
            is ShortcutItem -> model.unpinShortcut(item)
            else -> {}
        }
    }

    private fun hideApp(a: AppInfo) {
        prefs.hiddenApps = prefs.hiddenApps + a.key
        model.layout.findApp(a.key)?.let { model.layout.remove(it) }
        model.layout.allItems().filterIsInstance<FolderItem>().forEach { it.apps.remove(a.key) }
        model.normalize()
        model.saveLayout()
        model.noteIfEmptied()
        rebindPages(true)
        library?.markDirty()
        overlays.find<FolderOverlay>()?.dismiss()
        toast("${a.label} hidden. Manage in Tubelight Settings › Hidden Apps")
    }

    private fun removeFromFolder(f: FolderItem, key: String) {
        f.apps.remove(key)
        val page = model.layout.pageIndexOf(f).let { if (it < 0) currentHomeIndex() else it }
        model.layout.pages.getOrNull(page)?.add(AppItem(Ids.next(), key)) ?: model.layout.pages.last().add(AppItem(Ids.next(), key))
        model.normalize()
        model.saveLayout()
        overlays.find<FolderOverlay>()?.dismiss()
        rebindPages(true)
    }

    /** Neo / Lawnchair style: give an app your own name (Home Screen, App Library and Search). */
    private fun renameApp(a: AppInfo) {
        val custom = prefs.appRename(a.key) != null
        val buttons = mutableListOf(IosAlert.Button("Cancel", IosAlert.CANCEL))
        if (custom) buttons += IosAlert.Button("Original Name") { prefs.setAppRename(a.key, null); model.reloadApps() }
        buttons += IosAlert.Button("Save") { t ->
            val name = t?.trim().orEmpty()
            if (name.isNotEmpty()) { prefs.setAppRename(a.key, name); model.reloadApps(); toast("Renamed to $name") }
        }
        IosAlert.show(this, "Rename App", "Only changes the name in Tubelight.", buttons, input = a.label)
    }

    private fun renameFolder(f: FolderItem) {
        IosAlert.show(this, "Rename Folder", null, listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Save") { t -> if (!t.isNullOrBlank()) { f.name = t.trim(); model.saveLayout(); rebindPages(false) } }
        ), input = f.name)
    }

    // ---------------------------------------------------------------- widgets

    fun widgetInfo(id: Int): AppWidgetProviderInfo? = try { widgetManager.getAppWidgetInfo(id) } catch (e: Exception) { null }

    fun spansFor(info: AppWidgetProviderInfo): Pair<Int, Int> {
        val p = profile
        val sx = if (info.targetCellWidth > 0) info.targetCellWidth else ceil((info.minWidth + 4.dp) / p.cellW.toFloat()).toInt()
        val sy = if (info.targetCellHeight > 0) info.targetCellHeight else ceil((info.minHeight + 4.dp) / p.cellH.toFloat()).toInt()
        return sx.coerceIn(1, p.cols) to sy.coerceIn(1, p.rows)
    }

    fun addBuiltinWidget(kind: String, sx: Int, sy: Int) {
        val page = currentHomeIndex()
        model.layout.pages[page].add(0, WidgetItem(Ids.next(), kind, sx.coerceAtMost(profile.cols), sy.coerceAtMost(profile.rows)))
        model.normalize()
        model.saveLayout()
        rebindPages(true)
    }

    fun startAddAndroidWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        pendingWidget = info
        pendingWidgetId = id
        val ok = try { widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) } catch (e: Exception) { false }
        if (ok) configureOrAdd()
        else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            try { startActivityForResult(i, REQ_BIND_WIDGET) } catch (e: Exception) { cancelPendingWidget(); toast("This widget can't be added") }
        }
    }

    private fun configureOrAdd() {
        val info = pendingWidget ?: return
        val needsConfig = info.configure != null &&
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0
        if (needsConfig) {
            try { widgetHost.startAppWidgetConfigureActivityForResult(this, pendingWidgetId, 0, REQ_CONFIG_WIDGET, null); return } catch (_: Exception) {}
        }
        addPendingWidget()
    }

    private fun addPendingWidget() {
        val info = pendingWidget ?: return
        val (sx, sy) = spansFor(info)
        model.layout.pages[currentHomeIndex()].add(0, WidgetItem(Ids.next(), Widgets.ANDROID, sx, sy, pendingWidgetId))
        pendingWidget = null
        pendingWidgetId = -1
        model.normalize()
        model.saveLayout()
        rebindPages(true)
    }

    private fun cancelPendingWidget() {
        if (pendingWidgetId >= 0) try { widgetHost.deleteAppWidgetId(pendingWidgetId) } catch (_: Exception) {}
        pendingWidget = null
        pendingWidgetId = -1
    }

    private fun cleanOrphanWidgets() {
        try {
            // Ids of the layout that Settings can still bring back stay too
            val used = model.layout.widgetIds().toSet() + com.nimbus.launcher.model.HomeUndo.widgetIds(this)
            for (id in widgetHost.appWidgetIds) if (id !in used && id != pendingWidgetId) widgetHost.deleteAppWidgetId(id)
        } catch (_: Exception) {}
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            com.nimbus.launcher.ui.widgets.PhotoWidget.REQUEST -> if (resultCode == RESULT_OK)
                com.nimbus.launcher.ui.widgets.PhotoWidget.receive(this, data?.data)
            REQ_BIND_WIDGET -> if (resultCode == RESULT_OK) configureOrAdd() else cancelPendingWidget()
            REQ_CONFIG_WIDGET -> if (resultCode == RESULT_OK) addPendingWidget() else cancelPendingWidget()
            REQ_VOICE -> if (resultCode == RESULT_OK) onVoice(data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
        }
    }

    // ---------------------------------------------------------------- settings & system

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null) return@OnSharedPreferenceChangeListener
        dirtyPrefs += key
        if (!stopped && hasWindowFocus()) processDirtyPrefs()
    }

    private fun processDirtyPrefs() {
        if (dirtyPrefs.isEmpty() || !bound) return
        val keys = HashSet(dirtyPrefs)
        dirtyPrefs.clear()
        val K = Prefs.K
        if (K.THEME in keys || K.ACCENT in keys || "material_you" in keys) { app.applyGlobals(); recreate(); return }
        app.applyGlobals()
        if (keys.any { it in setOf(K.GRID_COLS, K.GRID_ROWS, K.SHOW_LABELS, K.LABEL_SIZE, K.DOCK_ENABLED, K.DOCK_COUNT, K.ICON_SCALE) }) {
            model.normalize(); model.saveLayout(); recomputeProfile(force = true)
        } else recomputeProfile() // notch strip, margins (does nothing when the sizes are the same)
        if (keys.any { it in setOf(K.ICON_SHAPE, K.ICON_STYLE, K.ICON_TINT, K.ICON_PACK) }) applyIconConfig(reload = true)
        if (keys.any { it in setOf(K.WALLPAPER_MODE, K.WALLPAPER_INDEX, K.WALLPAPER_DIM, K.GLASS_BLUR, K.WALLPAPER_VERSION) }) {
            applyWallpaperMode(); loadWallpaper()
        }
        if (K.REDUCE_TRANSPARENCY in keys || K.WIDGET_STYLE in keys || "dock_shelf" in keys) { applyProfileToViews(); Glass.invalidateAll(); WidgetRegistry.refreshAll() }
        if (keys.any { it in setOf(K.TODAY_ENABLED, K.LIBRARY_ENABLED, K.HIDDEN_APPS, K.BADGE_STYLE, K.LAYOUT_VERSION) }) {
            if (K.HIDDEN_APPS in keys) model.normalize()
            rebindPages(false)
            library?.markDirty()
            if (workspace.hasLibrary && workspace.currentPage == workspace.childCount - 1) library?.onShown()
        }
        if (K.TODAY_CARDS in keys) today?.rebuild()
        if (K.HIGH_REFRESH in keys) applyRefreshRate()
        if (K.DYNAMIC_ICONS in keys || K.PAGE_EFFECT in keys || K.NEW_DOT in keys) { workspace.resetEffects(); rebindPages(false) }
        if (K.PERSPECTIVE in keys) { updateTiltSensor(false); updateTiltSensor(!stopped) }
    }

    private fun applyRefreshRate() {
        val d = display ?: return
        val lp = window.attributes
        val target = if (prefs.highRefresh) {
            val cur = d.mode
            d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .maxByOrNull { it.refreshRate }?.modeId ?: 0
        } else 0
        if (lp.preferredDisplayModeId != target) {
            lp.preferredDisplayModeId = target
            window.attributes = lp
        }
    }

    private val timeReceiver = object : BroadcastReceiver() {
        // Widgets refresh only while Home is visible (onResume catches up) — no work every minute in the background
        override fun onReceive(c: Context, i: Intent) { com.nimbus.launcher.util.Modes.tick(c); if (!stopped) { WidgetRegistry.refreshAll(); today?.refresh(); invalidateDynamicIcons() } }
    }
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_POWER_CONNECTED) Exec.main.postDelayed({ showChargingAnimation() }, 300) }
    }

    /** iPhone-style charging ring when you plug in while the Home Screen is open. */
    fun showChargingAnimation() {
        if (stopped || !prefs.chargeAnim || Anim.reduceMotion || !overlays.isEmpty || editMode || !hasWindowFocus()) return
        val level = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            val l = it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val s = it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (l >= 0 && s > 0) l * 100 / s else null
        } ?: SystemInfo.lastBattery?.level ?: return
        val v = com.nimbus.launcher.ui.ChargingView(this, level)
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.play { root.removeView(v) }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { SystemInfo.battery(c, i); WidgetRegistry.refreshAll() }
    }

    private fun registerReceivers() {
        val tf = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED)
        }
        val bf = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(timeReceiver, tf, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(batteryReceiver, bf, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(powerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(powerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED))
            registerReceiver(timeReceiver, tf)
            registerReceiver(batteryReceiver, bf)
        }
        receiversRegistered = true
    }

    private val wizardSkipped = HashSet<String>()
    private var wizardOpen = false

    /**
     * Only offer the Home role during setup. Optional permissions belong with the features that use them.
     */
    private fun setupWizard() {
        if (isFinishing || isDestroyed || wizardOpen || stopped || !overlays.isEmpty || prefs.sp.getBoolean("wizard_done", false)) return
        fun step(id: String, title: String, msg: String, allow: () -> Unit) {
            wizardOpen = true
            IosAlert.show(this, title, msg, listOf(
                IosAlert.Button("Skip", IosAlert.CANCEL) { wizardSkipped += id; wizardOpen = false; Exec.main.postDelayed({ setupWizard() }, 250) },
                IosAlert.Button("Allow") { wizardSkipped += id; wizardOpen = false; allow() }
            ))
        }
        when {
            "home" !in wizardSkipped && !SysActions.isDefaultHome(this) -> step("home", "Welcome to Tubelight",
                "Make Tubelight your Home app to use the Home button and app shortcuts. You can also explore first.") { SysActions.requestDefaultHome(this, REQ_DEFAULT_HOME) }
            "style" !in wizardSkipped -> {
                wizardOpen = true
                IosAlert.show(this, "Home style", "How should your Home Screen look? You can change it any time in Settings › Setup & Home Style.", listOf(
                    IosAlert.Button("Daylight (clock and music)") { wizardSkipped += "style"; wizardOpen = false; model.minimalHome(); setupWizard() },
                    IosAlert.Button("Zpic (big thin clock)") { wizardSkipped += "style"; wizardOpen = false; model.presetHome(HomePreset.ZPIC); setupWizard() },
                    IosAlert.Button("iPhone (apps and widgets)") { wizardSkipped += "style"; wizardOpen = false; model.resetLayout(); prefs.sp.edit().putString("home_style", "ios").apply(); setupWizard() },
                    IosAlert.Button("Nothing (no app icons)") { wizardSkipped += "style"; wizardOpen = false; model.nothingHome(); prefs.sp.edit().putString("home_style", "nothing").apply(); setupWizard() },
                    IosAlert.Button("Pixel (clean, Material You)") { wizardSkipped += "style"; wizardOpen = false; applyPixelStyle(); setupWizard() },
                    IosAlert.Button("Minimal (clock and app names)") { wizardSkipped += "style"; wizardOpen = false; model.presetHome(HomePreset.MINIMAL); setupWizard() },
                    IosAlert.Button("Clean (widgets only)") { wizardSkipped += "style"; wizardOpen = false; model.cleanHome(BuildConfig.NOTIFICATIONS); prefs.sp.edit().putString("home_style", "clean").apply(); setupWizard() },
                    IosAlert.Button("Keep current", IosAlert.CANCEL) { wizardSkipped += "style"; wizardOpen = false; setupWizard() }
                ))
            }
            else -> {
                model.ensureDock()
                prefs.sp.edit().putBoolean("wizard_done", true).apply()
                toast("Tubelight is ready. Settings › Setup & Home Style to change anything")
            }
        }
    }

    companion object {
        const val WIDGET_HOST_ID = 1024
        const val REQ_BIND_WIDGET = 11
        const val REQ_CONFIG_WIDGET = 12
        const val REQ_DEFAULT_HOME = 13
    }
}
