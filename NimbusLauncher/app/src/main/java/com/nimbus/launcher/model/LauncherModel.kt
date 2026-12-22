package com.nimbus.launcher.model

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Telephony
import com.nimbus.launcher.NimbusApp
import com.nimbus.launcher.util.Exec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

class LauncherModel(private val app: NimbusApp) {
    private val la = app.getSystemService(LauncherApps::class.java)
    private val um = app.getSystemService(UserManager::class.java)
    val stats = LaunchStats(app)

    @Volatile var apps: List<AppInfo> = emptyList()
        private set
    private var byKey: Map<String, AppInfo> = emptyMap()
    var layout = HomeLayout()
        private set
    var loaded = false
        private set

    private val layoutFile = File(app.filesDir, "layout.json")
    private val knownFile = File(app.filesDir, "known_apps.json")

    fun interface Listener { fun onModelChanged(what: Int) }
    private val listeners = CopyOnWriteArrayList<Listener>()
    fun addListener(l: Listener) { listeners += l }
    fun removeListener(l: Listener) { listeners -= l }
    fun notifyChanged(what: Int) = Exec.ui { listeners.forEach { it.onModelChanged(what) } }

    fun app(key: String): AppInfo? = byKey[key]

    fun icon(key: String): Bitmap? = app.icons.get(key) ?: byKey[key]?.let { app.icons.load(it) }

    val visibleApps: List<AppInfo>
        get() {
            val hidden = app.prefs.hiddenApps
            return if (hidden.isEmpty()) apps else apps.filter { it.key !in hidden }
        }

    fun isVisible(key: String) = byKey.containsKey(key) && key !in app.prefs.hiddenApps

    fun keyFor(cn: ComponentName, user: UserHandle) = "${cn.flattenToShortString()}#${um.getSerialNumberForUser(user)}"

    fun userFor(serial: Long): UserHandle = um.getUserForSerialNumber(serial) ?: Process.myUserHandle()

    // ---------------------------------------------------------------- loading

    private var loading = false
    /** Android has told us which apps are installed (see [startLoad]). Until then nothing is dropped or saved. */
    private var appsKnown = false
    private val waiting = ArrayList<() -> Unit>()
    /** The default Home exactly as it was built, to tell it from one that has been changed since. */
    private var builtJson: String? = null

    /** Runs [action] now, or as soon as the apps and the saved layout are loaded. Main thread only. */
    fun whenLoaded(action: () -> Unit) { if (loaded) action() else load(action) }

    fun load(onDone: () -> Unit) {
        if (loaded) { onDone(); return }
        waiting += onDone
        if (loading) return
        loading = true
        startLoad(0)
    }

    private fun startLoad(attempt: Int) {
        Exec.bg.execute {
            val list = queryApps()
            // Right after an install or a restart Android can answer with no apps but our own. Judging the saved
            // layout (or building the first one) by that list would leave an empty page and no dock.
            val ready = list.any { it.pkg != app.packageName }
            if (!ready && attempt < LOAD_TRIES) {
                Exec.main.postDelayed({ startLoad(attempt + 1) }, 500)
                return@execute
            }
            val map = list.associateBy { it.key }
            val saved = readLayout()
            val known = readKnown()
            val savedItems = saved?.allItems()?.count() ?: 0
            val valid = { k: String -> !ready || map.containsKey(k) }
            saved?.normalize(app.prefs.gridCols, app.prefs.gridRows, app.prefs.dockCount, valid)
            val fresh = FirstHome.needsDefault(saved != null, savedItems, saved?.isBlank() ?: true,
                setupDone = app.prefs.sp.getBoolean("wizard_done", false), emptied = app.prefs.sp.getBoolean(PREF_EMPTIED, false))
            val lay = if (saved == null || fresh) buildDefault(list) else saved
            // Without a list of the apps seen before, none of them can be called new
            if (!fresh && ready && known != null && app.prefs.newAppsToHome) {
                val placed = lay.appKeys()
                appendApps(lay, list.map { it.key }.filter { it !in known && it !in placed })
            }
            lay.normalize(app.prefs.gridCols, app.prefs.gridRows, app.prefs.dockCount, valid)
            if (ready) writeKnown(list.map { it.key })
            app.icons.loadAll(list)
            val json = lay.toJson().toString()
            Exec.main.post {
                apps = list
                byKey = map
                layout = lay
                loaded = true
                loading = false
                appsKnown = ready
                if (saved == null || fresh) builtJson = json
                // Still no apps: show what there is, but never save over the user's layout because of it
                if (ready) writeLayoutAsync(json)
                val todo = waiting.toList()
                waiting.clear()
                todo.forEach { it() }
                notifyChanged(APPS or LAYOUT)
                if (!ready) askAgain()
            }
        }
    }

    private var asking = false
    /** While Android still hides the other apps, keeps asking for them: every 2 seconds for a minute, and when you come Home. */
    fun askAgain(tries: Int = 30) {
        if (!loaded || appsKnown || asking) return
        asking = true
        reloadApps()
        Exec.main.postDelayed({ asking = false; if (tries > 1) askAgain(tries - 1) }, 2_000)
    }

    /** Re-queries apps after install/uninstall/update and reconciles the home screen. */
    fun reloadApps(changedPackages: Collection<String> = emptyList()) {
        if (!loaded) { if (loading) waiting += { reloadApps(changedPackages) }; return }
        Exec.bg.execute {
            val list = queryApps()
            if (list.none { it.pkg != app.packageName }) return@execute // no answer, not "everything was uninstalled"
            val map = list.associateBy { it.key }
            for (a in list) if (a.pkg in changedPackages) app.icons.forget(a.key)
            app.icons.loadAll(list)
            val known = readKnown()
            val newKeys = if (known == null) emptyList() else list.map { it.key }.filter { it !in known }
            writeKnown(list.map { it.key })
            Exec.main.post {
                apps = list
                byKey = map
                val late = !appsKnown
                appsKnown = true
                // On a new phone Android lists its apps bit by bit. A Home built too early is built again,
                // but only while setup isn't finished and nobody has changed anything on it.
                val untouched = builtJson != null && layout.toJson().toString() == builtJson
                val again = untouched && !app.prefs.sp.getBoolean("wizard_done", false) &&
                    (layout.dock.isEmpty() || newKeys.size > 1)
                if (again) layout = buildDefault(list)
                else if (app.prefs.newAppsToHome) {
                    val placed = layout.appKeys()
                    appendApps(layout, newKeys.filter { it !in placed })
                }
                // A style picked before the apps were known couldn't fill the dock
                if (late && builtJson != null && layout.dock.isEmpty()) defaultDockKeys().forEach { layout.dock.add(AppItem(Ids.next(), it)) }
                normalize()
                if (untouched) builtJson = layout.toJson().toString()
                saveLayout()
                notifyChanged(APPS or LAYOUT)
            }
        }
    }

    fun reloadIcons(onDone: () -> Unit) {
        Exec.bg.execute {
            app.icons.loadAll(apps)
            Exec.main.post { onDone(); notifyChanged(ICONS) }
        }
    }

    private fun queryApps(): List<AppInfo> {
        val out = ArrayList<AppInfo>()
        val self = app.packageName
        for (user in la.profiles) {
            val serial = um.getSerialNumberForUser(user)
            val list = try { la.getActivityList(null, user) } catch (e: Exception) { emptyList() }
            for (info in list) {
                val cn = info.componentName
                if (cn.packageName == self && cn.className.endsWith(".Launcher")) continue
                val ai = info.applicationInfo
                val lastUpdate = try { File(ai.sourceDir).lastModified() } catch (e: Exception) { 0L }
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
                val a = AppInfo(
                    key = "${cn.flattenToShortString()}#$serial",
                    component = cn, user = user, userSerial = serial,
                    label = app.prefs.appRename("${cn.flattenToShortString()}#$serial") ?: label,
                    firstInstall = info.firstInstallTime,
                    lastUpdate = lastUpdate,
                    category = ai.category,
                    isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0,
                    info = info
                )
                a.libraryCategory = Categorizer.categorize(a)
                out += a
            }
        }
        out.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        return out
    }

    // ---------------------------------------------------------------- layout

    fun normalize() {
        layout.normalize(app.prefs.gridCols, app.prefs.gridRows, app.prefs.dockCount) { !appsKnown || byKey.containsKey(it) }
    }

    /** Takes hidden apps off Home, out of folders and out of the dock. */
    fun dropHidden() {
        if (!loaded) return
        for (key in app.prefs.hiddenApps) {
            layout.allItems().filter { it is AppItem && it.key == key }.toList().forEach { layout.remove(it) }
            layout.allItems().filterIsInstance<FolderItem>().forEach { it.apps.remove(key) }
        }
        normalize()
        saveLayout()
        noteIfEmptied()
    }

    /** Never writes before the saved layout was read: that would replace it with an empty one. */
    fun saveLayout() {
        if (!loaded || !appsKnown) return
        if (!layout.isBlank() && app.prefs.sp.getBoolean(PREF_EMPTIED, false)) app.prefs.sp.edit().remove(PREF_EMPTIED).apply()
        writeLayoutAsync(layout.toJson().toString())
    }

    /** Call after the user took something off Home: an empty Home they made themselves is never refilled. */
    fun noteIfEmptied() { if (loaded && layout.isBlank()) app.prefs.sp.edit().putBoolean(PREF_EMPTIED, true).apply() }

    fun replaceLayout(newLayout: HomeLayout) {
        if (!loaded) {
            // A backup restored before Home ever opened: keep every item, the next start sorts out missing apps
            if (loading) waiting += { replaceLayout(newLayout) }
            writeLayoutAsync(newLayout.toJson().toString())
            return
        }
        layout = newLayout
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
    }

    fun addToHome(key: String): Boolean {
        if (!loaded) { whenLoaded { addToHome(key) }; return true }
        if (layout.findApp(key) != null) return false
        appendApps(layout, listOf(key))
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
        return true
    }

    fun addShortcut(item: ShortcutItem) {
        if (!loaded) { whenLoaded { addShortcut(item) }; return }
        layout.pages.last().add(item)
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
    }

    /**
     * "Clean Up Home Screen": removes every app icon from the Home Screen (apps stay installed and in the
     * App Library), keeps the first page's widgets and folders, and fills the page with live widgets.
     */
    fun cleanHome(withMusic: Boolean) {
        if (!loaded) { whenLoaded { cleanHome(withMusic) }; return }
        val cols = app.prefs.gridCols
        val rows = app.prefs.gridRows
        val first = layout.pages.firstOrNull() ?: mutableListOf()
        val keep = first.filter { it is WidgetItem || it is FolderItem }.toMutableList()
        var used = keep.sumOf { it.spanX * it.spanY }
        fun has(kind: String) = keep.any { it is WidgetItem && it.kind == kind }
        fun tryAdd(kind: String, atTop: Boolean) {
            if (has(kind) || used + 4 * 2 > cols * rows) return
            val w = WidgetItem(Ids.next(), kind, minOf(4, cols), 2)
            if (atTop) keep.add(0, w) else keep.add(w)
            used += w.spanX * w.spanY
        }
        tryAdd(Widgets.WEATHER, true)
        if (withMusic) tryAdd(Widgets.MUSIC, false)
        tryAdd(Widgets.SUGGESTIONS, false)
        layout.pages.clear()
        layout.pages.add(keep)
        app.prefs.newAppsToHome = false
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
        ensureDock()
    }

    /**
     * Nothing Phone-style Home Screen, every app in the App Library:
     * page 1 dot clock, Smart Stack and app shortcuts; page 2 Quick Toggles, Modes and Screen Time.
     */
    fun nothingHome() {
        if (!loaded) { whenLoaded { nothingHome() }; return }
        val wide = minOf(4, app.prefs.gridCols)
        val page1 = mutableListOf<Item>(
            WidgetItem(Ids.next(), Widgets.DOTCLOCK, wide, 2),
            WidgetItem(Ids.next(), Widgets.SMARTSTACK, wide, 2),
            WidgetItem(Ids.next(), Widgets.SHORTCUTS, wide, 2)
        )
        val page2 = mutableListOf<Item>(
            WidgetItem(Ids.next(), Widgets.TOGGLES, wide, 2),
            WidgetItem(Ids.next(), Widgets.MODES, wide, 2),
            WidgetItem(Ids.next(), Widgets.SCREENTIME, wide, 2)
        )
        layout.pages.clear()
        layout.pages.add(page1)
        layout.pages.add(page2)
        app.prefs.newAppsToHome = false
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
        ensureDock()
    }

    /**
     * Pixel / Zpic-style Home Screen: At a Glance, empty space, a row of your most-used apps and the
     * search bar on one page. Everything else lives in the App Library (swipe up), as on a Pixel.
     */
    fun pixelHome(): Boolean {
        // The app list loads in the background; building now would leave the page and dock empty
        if (apps.isEmpty()) return false
        val cols = app.prefs.gridCols
        val rows = app.prefs.gridRows
        val wide = minOf(4, cols)
        val dockKeys = layout.dock.filterIsInstance<AppItem>().map { it.key }.toSet()
        val pool = visibleApps.filter { !it.isWork && it.key !in dockKeys && it.pkg != app.packageName }
        val preferred = listOf("com.google.android.apps.photos", "com.google.android.gm", "com.android.vending", "com.google.android.youtube",
            "com.whatsapp", "com.google.android.apps.maps", "com.google.android.calendar", "com.instagram.android")
        val favs = (stats.top(pool, cols) + preferred.mapNotNull { p -> pool.firstOrNull { it.pkg == p } } + pool)
            .distinctBy { it.key }.take(cols)
        val page = mutableListOf<Item>(WidgetItem(Ids.next(), Widgets.GLANCE, wide, if (rows >= 6) 2 else 1))
        val gap = (rows - (if (rows >= 6) 2 else 1) - 2).coerceIn(0, 4)
        if (gap > 0) page += WidgetItem(Ids.next(), Widgets.SPACER, wide, gap)
        favs.forEach { page += AppItem(Ids.next(), it.key) }
        page += WidgetItem(Ids.next(), Widgets.SEARCH, wide, 1)
        layout.pages.clear()
        layout.pages.add(page)
        app.prefs.newAppsToHome = false
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
        ensureDock()
        return true
    }

    /** Puts a widget at the top of the first Home Screen page (from Settings, even when the layout is locked). */
    fun addWidgetToTop(kind: String, sx: Int, sy: Int) {
        if (!loaded) { whenLoaded { addWidgetToTop(kind, sx, sy) }; return }
        if (layout.pages.isEmpty()) layout.pages.add(mutableListOf())
        layout.pages[0].add(0, WidgetItem(Ids.next(), kind, sx.coerceAtMost(app.prefs.gridCols), sy))
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
    }

    /** Phone, Messages, browser and Camera: what a fresh dock starts with. */
    fun defaultDockKeys(): List<String> = buildDefault(apps).dock.filterIsInstance<AppItem>().map { it.key }

    fun dockKeys(): List<String> = layout.dock.filterIsInstance<AppItem>().map { it.key }

    /** Replaces the apps in the dock (in this order). Folders, shortcuts and actions there stay, after the apps. */
    fun setDock(keys: List<String>) {
        if (!loaded) return
        val others = layout.dock.filter { it !is AppItem }
        layout.dock.clear()
        keys.distinct().take(app.prefs.dockCount).forEach { layout.dock.add(AppItem(Ids.next(), it)) }
        layout.dock.addAll(others)
        normalize(); saveLayout(); noteIfEmptied(); notifyChanged(LAYOUT)
    }

    /** Never leave the dock empty after a Home style change. */
    fun ensureDock() { if (layout.dock.isEmpty()) setDock(defaultDockKeys()) }

    /**
     * A preset as the whole Home Screen: one page and the dock, every app in the App Library (swipe up).
     * Can be undone in Settings › Layouts & Shortcuts.
     */
    fun presetHome(preset: HomePreset) {
        if (preset == HomePreset.DAYLIGHT) { minimalHome(); return }
        if (!loaded) { whenLoaded { presetHome(preset) }; return }
        val sp = app.prefs.sp
        val keys = preset.prefs.keys + listOf("home_style", com.nimbus.launcher.util.Prefs.K.NEW_APPS_HOME)
        val before = layout.toJson().toString()
        val was = HomeUndo.remember(sp, keys)
        layout.pages.clear()
        preset.applyTo(layout, app.prefs.gridCols, app.prefs.gridRows)
        sp.edit().apply { for ((k, v) in preset.prefs) putString(k, v) }
            .putString("home_style", preset.name.lowercase()).putBoolean(com.nimbus.launcher.util.Prefs.K.NEW_APPS_HOME, false).apply()
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
        ensureDock()
        HomeUndo.record(app, before, layout.toJson().toString(), was, HomeUndo.remember(sp, keys))
    }

    /** Add a Daylight page without removing other pages, Android widgets or dock shortcuts. */
    fun minimalHome(): Boolean {
        if (app.prefs.lockLayout) return false
        if (!loaded) { whenLoaded { minimalHome() }; return true }
        val before = layout.toJson().toString()
        val sp = app.prefs.sp
        val keys = setOf("home_style")
        val was = HomeUndo.remember(sp, keys)
        HomePreset.DAYLIGHT.applyTo(layout, app.prefs.gridCols, app.prefs.gridRows)
        normalize()
        saveLayout()
        sp.edit().putString("home_style", "daylight").putInt("last_home_page", 0).apply()
        val after = layout.toJson().toString()
        val now = HomeUndo.remember(sp, keys)
        if (before != after || was.toString() != now.toString()) HomeUndo.record(app, before, after, was, now)
        notifyChanged(LAYOUT)
        return true
    }

    fun resetLayout() {
        if (!loaded) { whenLoaded { resetLayout() }; return }
        layout = buildDefault(apps)
        normalize()
        saveLayout()
        notifyChanged(LAYOUT)
    }

    private fun appendApps(lay: HomeLayout, keys: List<String>) {
        if (keys.isEmpty()) return
        if (lay.pages.isEmpty()) lay.pages.add(mutableListOf())
        val last = lay.pages.last()
        keys.forEach { last.add(AppItem(Ids.next(), it)) }
    }

    private fun readLayout(): HomeLayout? = try {
        if (layoutFile.exists()) HomeLayout.fromJson(JSONObject(layoutFile.readText())) else null
    } catch (e: Exception) {
        null
    }

    private fun writeLayoutAsync(json: String) {
        Exec.io.execute {
            synchronized(layoutFile) {
                try {
                    val tmp = File(layoutFile.path + ".tmp")
                    tmp.writeText(json)
                    if (!tmp.renameTo(layoutFile)) { layoutFile.writeText(json); tmp.delete() }
                } catch (_: Exception) {}
            }
        }
    }

    /** Null when there is no list yet. */
    private fun readKnown(): Set<String>? = try {
        if (!knownFile.exists()) null else {
            val a = JSONArray(knownFile.readText())
            (0 until a.length()).map { a.getString(it) }.toSet()
        }
    } catch (e: Exception) {
        null
    }

    private fun writeKnown(keys: List<String>) {
        try { knownFile.writeText(JSONArray(keys).toString()) } catch (_: Exception) {}
    }

    private fun buildDefault(list: List<AppInfo>): HomeLayout {
        val pm = app.packageManager
        fun pkgFor(i: Intent): String? = try {
            pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                ?.takeIf { it != "android" && !it.contains("resolver", true) }
        } catch (e: Exception) { null }
        fun first(pkg: String?): AppInfo? = pkg?.let { p -> list.firstOrNull { it.pkg == p && !it.isWork } }
        fun pkgs(vararg p: String): AppInfo? = p.firstNotNullOfOrNull { first(it) }
        fun cat(c: String): AppInfo? = first(pkgFor(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, c)))
        fun cls(suffix: String): AppInfo? = list.firstOrNull { it.pkg == app.packageName && it.component.className.endsWith(suffix) }

        val dock = listOfNotNull(
            first(pkgFor(Intent(Intent.ACTION_DIAL))) ?: pkgs("com.google.android.dialer", "com.android.dialer", "com.oplus.dialer"),
            first(Telephony.Sms.getDefaultSmsPackage(app)) ?: pkgs("com.google.android.apps.messaging", "com.android.mms"),
            first(pkgFor(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))) ?: pkgs("com.android.chrome"),
            first(pkgFor(Intent(MediaStore.ACTION_IMAGE_CAPTURE))) ?: pkgs("com.oplus.camera", "com.android.camera", "com.google.android.GoogleCamera")
        ).distinctBy { it.key }.take(app.prefs.dockCount).ifEmpty {
            // None of the usual apps (a tablet, a bare phone): a first Home still gets a dock
            list.filter { it.pkg != app.packageName && !it.isWork }.sortedBy { it.isSystem }.take(minOf(4, app.prefs.dockCount))
        }

        val used = LinkedHashSet<String>()
        dock.forEach { used += it.key }
        val preferred = listOfNotNull(
            cat(Intent.CATEGORY_APP_GALLERY) ?: pkgs("com.google.android.apps.photos", "com.coloros.gallery3d"),
            first(pkgFor(Intent(AlarmClock.ACTION_SHOW_ALARMS))) ?: pkgs("com.google.android.deskclock", "com.coloros.alarmclock"),
            cat(Intent.CATEGORY_APP_CALENDAR) ?: pkgs("com.google.android.calendar"),
            pkgs("com.android.settings"),
            pkgs("com.android.vending"),
            cat(Intent.CATEGORY_APP_MAPS) ?: pkgs("com.google.android.apps.maps"),
            pkgs("com.google.android.youtube"),
            cat(Intent.CATEGORY_APP_EMAIL) ?: pkgs("com.google.android.gm"),
            pkgs("com.whatsapp"),
            pkgs("com.instagram.android"),
            cat(Intent.CATEGORY_APP_MUSIC) ?: pkgs("com.spotify.music", "com.google.android.apps.youtube.music"),
            cat(Intent.CATEGORY_APP_CALCULATOR) ?: pkgs("com.google.android.calculator", "com.coloros.calculator"),
            pkgs("com.google.android.apps.nbu.files", "com.coloros.filemanager", "com.android.documentsui"),
            pkgs("com.phonepe.app", "com.google.android.apps.nbu.paisa.user", "net.one97.paytm"),
            cls(".OptimizerActivity"),
            cls(".SettingsActivity")
        ).filter { used.add(it.key) }

        val page0 = mutableListOf<Item>(
            WidgetItem(Ids.next(), Widgets.CALENDAR, 2, 2),
            WidgetItem(Ids.next(), Widgets.BATTERY, 2, 2)
        )
        preferred.forEach { page0 += AppItem(Ids.next(), it.key) }
        val pages = mutableListOf(page0)
        // Remaining user-installed apps on following pages; system apps stay in App Library
        val rest = list.filter { it.key !in used && (!it.isSystem || it.isWork) }
        var cur = mutableListOf<Item>()
        val per = app.prefs.gridCols * app.prefs.gridRows
        for (a in rest) {
            cur += AppItem(Ids.next(), a.key)
            if (cur.size >= per) { pages += cur; cur = mutableListOf() }
        }
        if (cur.isNotEmpty()) pages += cur
        return HomeLayout(pages, dock.map { AppItem(Ids.next(), it.key) as Item }.toMutableList())
    }

    // ---------------------------------------------------------------- shortcuts

    fun hasShortcutPermission(): Boolean = try { la.hasShortcutHostPermission() } catch (e: Exception) { false }

    fun shortcutsFor(a: AppInfo): List<ShortcutInfo> {
        if (!hasShortcutPermission()) return emptyList()
        return try {
            val q = LauncherApps.ShortcutQuery()
                .setPackage(a.pkg)
                .setActivity(a.component)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            (la.getShortcuts(q, a.user) ?: emptyList())
                .filter { it.isEnabled }
                .sortedWith(compareBy<ShortcutInfo>({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
                .take(4)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * The long-press shortcuts of every visible, unlocked app, grouped by app in name order. One query for each
     * profile instead of one for each app, but still slow: call it off the UI thread.
     */
    fun allShortcuts(): List<Pair<AppInfo, List<ShortcutInfo>>> {
        if (!hasShortcutPermission()) return emptyList()
        val locked = app.prefs.lockedApps
        val byComponent = visibleApps.filter { it.key !in locked }.associateBy { it.component to it.userSerial }
        val found = HashMap<AppInfo, MutableList<ShortcutInfo>>()
        for (user in la.profiles) {
            val serial = um.getSerialNumberForUser(user)
            val list = try {
                la.getShortcuts(LauncherApps.ShortcutQuery()
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST), user)
            } catch (e: Exception) { null } ?: continue
            for (si in list) {
                if (!si.isEnabled) continue
                val owner = byComponent[(si.activity ?: continue) to serial] ?: continue
                found.getOrPut(owner) { ArrayList() } += si
            }
        }
        return found.entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.key.label }).map { (a, l) ->
            a to l.sortedWith(compareBy({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank })).take(8)
        }
    }

    fun pinnedShortcut(item: ShortcutItem): ShortcutInfo? {
        if (!hasShortcutPermission()) return null
        return try {
            val q = LauncherApps.ShortcutQuery().setPackage(item.pkg).setShortcutIds(listOf(item.shortcutId))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            la.getShortcuts(q, userFor(item.userSerial))?.firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    fun unpinShortcut(item: ShortcutItem) {
        try {
            val user = userFor(item.userSerial)
            val q = LauncherApps.ShortcutQuery().setPackage(item.pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            val remaining = (la.getShortcuts(q, user) ?: emptyList()).map { it.id }.filter { it != item.shortcutId }
            la.pinShortcuts(item.pkg, remaining, user)
        } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- package callbacks

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reloadApps(listOf(packageName))
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadApps(listOf(packageName))
        override fun onPackageChanged(packageName: String, user: UserHandle) = reloadApps(listOf(packageName))
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps(packageNames.toList())
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps(packageNames.toList())
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
            notifyChanged(SHORTCUTS)
        }
    }

    private var registered = false
    fun registerCallbacks() {
        if (registered) return
        registered = true
        la.registerCallback(callback, Exec.main)
    }

    fun exportJson(): JSONObject = layout.toJson()

    companion object {
        private const val LOAD_TRIES = 12
        /** Set when the user removed the last item themselves, so an empty Home is never refilled. */
        const val PREF_EMPTIED = "home_emptied"
        const val APPS = 1
        const val LAYOUT = 2
        const val ICONS = 4
        const val SHORTCUTS = 8
    }
}
