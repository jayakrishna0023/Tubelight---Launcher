package com.nimbus.launcher.settings

import android.app.AlertDialog
import android.hardware.Sensor
import android.hardware.SensorManager
import android.view.View
import com.nimbus.launcher.icons.IconConfig
import com.nimbus.launcher.model.*
import com.nimbus.launcher.ui.DeviceProfile
import com.nimbus.launcher.ui.HomeShake
import com.nimbus.launcher.ui.overlay.IosAlert
import com.nimbus.launcher.ui.widgets.HomeAction
import com.nimbus.launcher.util.Glyph
import com.nimbus.launcher.util.Palette
import com.nimbus.launcher.util.Prefs
import com.nimbus.launcher.util.toast

object HomeExtrasSettings {
    fun confirmMinimal(a: SettingsActivity) {
        if (a.prefs.lockLayout) { a.toast("Unlock the Home layout first"); return }
        IosAlert.show(a, "Apply Daylight?", "Put the clock, next event, record player and Search & Pay on the first page. Your dock and other items stay on Home. Undo in Layouts & Shortcuts.", listOf(
            IosAlert.Button("Cancel", IosAlert.CANCEL),
            IosAlert.Button("Apply") {
                whenHomeReady(a) {
                    if (!a.isDestroyed && !a.isFinishing && a.app.model.minimalHome()) {
                        a.bump()
                        a.toast("Daylight applied")
                        a.refresh()
                    }
                }
            }
        ))
    }

    fun build(a: SettingsActivity, ui: Ui): View {
        val (sv, col) = ui.page()
        val model = a.app.model
        val prefs = a.prefs
        val sp = prefs.sp
        val layouts = ui.group(col, "Home layouts")
        when {
            !model.loaded -> {
                ui.row(layouts, Glyph.HOURGLASS, Palette.blue, "Loading your apps", subtitle = "Layouts appear here in a moment.", chevron = false)
                whenHomeReady(a) { if (!a.isDestroyed && !a.isFinishing) a.refresh() }
            }
            prefs.lockLayout -> ui.row(layouts, Glyph.LOCK, Palette.orange, "Layout locked",
                subtitle = "Unlock the layout in Home Screen settings to edit it.") { a.push("home") }
            else -> {
                presetGallery(a, layouts) { preset ->
                    if (preset == HomePreset.DAYLIGHT) confirmMinimal(a)
                    else IosAlert.show(a, "Apply ${preset.title}?", "Matching widgets move to the front. Your dock and remaining items stay on Home.", listOf(
                        IosAlert.Button("Cancel", IosAlert.CANCEL),
                        IosAlert.Button("Apply") { change(a, preset.prefs) { preset.applyTo(it, prefs.gridCols, prefs.gridRows) } }
                    ))
                }
                ui.row(layouts, Glyph.EDIT, Palette.graphite, "Arrange pages", "${model.layout.pages.size}") { arrange(a) }
                if (HomeUndo.available(a, model.layout)) {
                    ui.row(layouts, Glyph.REFRESH, Palette.orange, "Undo last layout change", chevron = false) {
                        if (!prefs.lockLayout && HomeUndo.undo(a, model, sp)) {
                            a.bump()
                            a.refresh()
                        }
                    }
                }
                ui.footer(col, "Undo is available until the next change to your Home layout. Hold an empty area on Home to drag items.")
            }
        }

        val shortcuts = ui.group(col, "Home shortcuts")
        ui.row(shortcuts, Glyph.STAR, Palette.orange, "Pinned apps", subtitle = "Choose up to eight in your preferred order.") { a.push("shortcuts") }
        ui.row(shortcuts, Glyph.QR, Palette.green, "Payment app") { a.push("payapp") }
        if (a.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) {
            ui.switchRow(shortcuts, Glyph.VIBRATE, Palette.indigo, "Shake for Pay & Log", sp.getBoolean(HomeShake.KEY, false),
                "Shake side to side on Home to enter an amount and purpose. No payment is made.") {
                sp.edit().putBoolean(HomeShake.KEY, it).apply()
            }
        }
        ui.footer(col, "Hold an unlocked app icon and tap Pin a shortcut. Available actions depend on the app and require Tubelight as your default Home app.")

        val quick = ui.group(col, "Quick Actions widget")
        for (i in 0..3) {
            val selected = HomeAction.get(sp, i)
            ui.row(quick, selected.glyph, Palette.blue, "Slot ${i + 1}", selected.title) {
                AlertDialog.Builder(a).setTitle("Choose action ${i + 1}")
                    .setItems(HomeAction.options.map { it.title }.toTypedArray()) { _, index ->
                        sp.edit().putString("quick_action_$i", HomeAction.options[index].id).apply()
                        a.bump()
                        a.refresh()
                    }.setNegativeButton("Cancel", null).show()
            }
        }
        if (model.loaded && !prefs.lockLayout) {
            ui.row(quick, Glyph.PLUS, Palette.green, "Place on first page", chevron = false) {
                change(a) { layout ->
                    val item = layout.allItems().filterIsInstance<WidgetItem>().firstOrNull { it.kind == Widgets.ACTIONS }
                        ?: WidgetItem(Ids.next(), Widgets.ACTIONS, 4, 1)
                    layout.remove(item)
                    layout.pages.first().add(0, item)
                }
            }
        }
        val gestures = ui.group(col, "Gesture guide")
        fun hint(title: String, key: String, action: String) {
            val label = a.actions.firstOrNull { it.first == action }?.second ?: "Custom"
            ui.row(gestures, null, 0, title, subtitle = label) { a.push("gesture:$key") }
        }
        hint("Swipe left with two fingers", Prefs.K.G_TWO_LEFT, prefs.gTwoLeft)
        hint("Swipe right with two fingers", Prefs.K.G_TWO_RIGHT, prefs.gTwoRight)
        hint("Pinch in", Prefs.K.G_PINCH_IN, prefs.gPinchIn)
        hint("Spread two fingers", Prefs.K.G_PINCH_OUT, prefs.gPinchOut)
        ui.row(gestures, Glyph.GESTURE, Palette.orange, "All gestures") { a.push("gestures") }
        return sv
    }

    /**
     * Runs [action] once the apps and the saved layout are loaded, also when Settings was opened before Home
     * ever was. The grid for this screen and the icon size are settled first, exactly as Home does it.
     */
    internal fun whenHomeReady(a: SettingsActivity, action: () -> Unit) {
        val model = a.app.model
        if (!model.loaded) {
            PhoneFit.onFirstRun(a, a.prefs)
            val p = a.prefs
            val icon = DeviceProfile(DeviceProfile.homeSpec(a, p)).iconSize
            if (a.app.icons.size == 0) a.app.icons.configure(icon, IconConfig(p.iconShape, p.iconStyle, p.iconTint, p.iconPack))
        }
        model.whenLoaded(action)
    }

    private fun change(a: SettingsActivity, prefs: Map<String, String> = emptyMap(), edit: (HomeLayout) -> Unit) {
        val model = a.app.model
        if (!model.loaded || a.prefs.lockLayout) return
        val sp = a.prefs.sp
        val was = HomeUndo.remember(sp, prefs.keys)
        val before = model.layout.toJson()
        val draft = HomeLayout.fromJson(before)
        edit(draft)
        model.replaceLayout(draft)
        val after = model.layout.toJson().toString()
        if (prefs.isNotEmpty()) sp.edit().apply { for ((k, v) in prefs) putString(k, v) }.apply()
        val now = HomeUndo.remember(sp, prefs.keys)
        if (before.toString() != after || was.toString() != now.toString()) {
            HomeUndo.record(a, before.toString(), after, was, now)
            a.bump()
            a.toast("Home layout updated")
        }
        a.refresh()
    }

    private fun arrange(a: SettingsActivity) {
        val model = a.app.model
        val current = model.layout
        val snapshot = current.toJson().toString()
        fun name(item: Item) = when (item) {
            is WidgetItem -> Widgets.title(item.kind)
            is AppItem -> model.app(item.key)?.label ?: "App"
            is FolderItem -> item.name
            is ShortcutItem -> item.label
            is ActionItem -> HomeActions.get(item.action)?.title ?: "Action"
        }

        fun choose(title: String, choices: List<String>, picked: (Int) -> Unit) {
            AlertDialog.Builder(a).setTitle(title).setItems(choices.toTypedArray()) { _, i ->
                if (model.layout.toJson().toString() == snapshot && !a.prefs.lockLayout) picked(i) else a.toast("Layout changed. Try again.")
            }.setNegativeButton("Cancel", null).show()
        }

        val pages = current.pages.mapIndexed { i, page ->
            "Page ${i+1}  ·  " + page.joinToString(", ", limit = 3, truncated = "…", transform = ::name)
        }
        if (current.pages.all { it.isEmpty() }) { a.toast("Add an item to Home first"); return }
        choose("Arrange pages", pages) { from ->
            val items = current.pages[from].map(::name)
            val movePage = pages.size > 1
            choose("Choose what to move", (if (movePage) listOf("Move this whole page") else emptyList()) + items) { row ->
                if (movePage && row == 0) {
                    choose("Move to position", pages) { to ->
                        change(a) { it.pages.add(to, it.pages.removeAt(from)) }
                    }
                } else {
                    val index = if (movePage) row - 1 else row
                    val moving = current.pages[from][index]
                    choose("Move ${name(moving)} to", pages + "New page") { to ->
                        val target = current.pages.getOrNull(to).orEmpty().filter { it !== moving }
                        fun place(position: Int) {
                            change(a) {
                                val item = it.pages[from].removeAt(index)
                                if (to == it.pages.size) it.pages.add(mutableListOf())
                                it.pages[to].add(position.coerceAtMost(it.pages[to].size), item)
                            }
                        }
                        if (target.isEmpty()) place(0)
                        else choose("Choose position", target.map { "Before ${name(it)}" } + "Last", ::place)
                    }
                }
            }
        }
    }
}
