package com.nimbus.launcher.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

object Ids {
    private val gen = AtomicLong(System.currentTimeMillis())
    fun next(): Long = gen.incrementAndGet()
}

sealed class Item(val id: Long) {
    open val spanX: Int get() = 1
    open val spanY: Int get() = 1
}

class AppItem(id: Long, val key: String) : Item(id)

/** [large] = realme-style Large Folder: occupies 2x2 and its apps open with one tap. */
class FolderItem(id: Long, var name: String, val apps: MutableList<String>, var large: Boolean = false) : Item(id) {
    override val spanX get() = if (large) 2 else 1
    override val spanY get() = if (large) 2 else 1
}

class ShortcutItem(id: Long, val pkg: String, val shortcutId: String, val userSerial: Long, var label: String) : Item(id) {
    val cacheKey get() = "sc:$pkg/$shortcutId#$userSerial"
}

/** A Tubelight action (Pay & Log, Torch, Search...) as a Home Screen icon. Only ids in [HomeActions] are kept. */
class ActionItem(id: Long, val action: String) : Item(id)

class WidgetItem(id: Long, val kind: String, var sx: Int, var sy: Int, var appWidgetId: Int = -1) : Item(id) {
    override val spanX get() = sx
    override val spanY get() = sy
}

/** Built-in widget kinds. */
object Widgets {
    const val CLOCK = "clock"
    const val TIME = "time"
    const val CALENDAR = "calendar"
    const val BATTERY = "battery"
    const val SYSTEM = "system"
    const val SUGGESTIONS = "suggestions"
    const val NOTES = "notes"
    const val WEATHER = "weather"
    const val MUSIC = "music"
    const val DOTCLOCK = "dotclock"
    const val SCREENTIME = "screentime"
    const val SHORTCUTS = "shortcuts"
    const val SMARTSTACK = "smartstack"
    const val TOGGLES = "toggles"
    const val MODES = "modes"
    const val PAY = "pay"
    const val SEARCH = "search"
    const val FOOD = "food"
    const val GLANCE = "glance"
    const val NOTIFS = "notifs"
    const val MAIL = "mail"
    const val SPACER = "spacer"
    const val ANDROID = "android"
    // v3.0 Advanced widgets
    const val STYLECLOCK = "styleclock"
    const val STOPWATCH = "stopwatch"
    const val WORLDCLOCK = "worldclock"
    const val COUNTDOWN = "countdown"
    const val GAME = "game"
    const val CHECKLIST = "checklist"
    // v3.1
    const val MONEY = "money"
    const val PINNED = "pinned"
    const val INTENTION = "intention"
    const val SHELF = "shelf"
    const val ACTIONS = "actions"
    const val AGENDA = "agenda"
    const val VINYL = "vinyl"
    const val TIMER = "timer"
    const val PHOTO = "photo"
    const val STORAGE = "storage"
    const val DATECARD = "datecard"
    const val DICE = "dice"
    const val PAIRS = "pairs"

    /** Sizes (columns x rows) a widget can be resized to from its long-press menu. */
    fun sizes(kind: String): List<Pair<Int, Int>> = when (kind) {
        MUSIC, PAY -> listOf(2 to 1, 4 to 1, 2 to 2, 4 to 2)
        SEARCH -> listOf(2 to 1, 4 to 1)
        FOOD -> listOf(4 to 1, 2 to 2, 4 to 2)
        GLANCE -> listOf(4 to 1, 4 to 2)
        NOTIFS, MAIL -> listOf(2 to 2, 4 to 2, 4 to 3, 4 to 4)
        SPACER -> listOf(1 to 1, 2 to 1, 4 to 1, 2 to 2, 4 to 2)
        CALENDAR -> listOf(2 to 2, 4 to 2, 4 to 3)
        NOTES -> listOf(2 to 2, 4 to 2, 4 to 4)
        SHORTCUTS, TOGGLES -> listOf(4 to 1, 2 to 2, 4 to 2)
        SUGGESTIONS -> listOf(4 to 1, 4 to 2, 4 to 4)
        ANDROID -> listOf(2 to 1, 4 to 1, 2 to 2, 4 to 2, 4 to 3, 4 to 4)
        CLOCK -> listOf(2 to 2)
        STYLECLOCK -> listOf(2 to 2, 4 to 1, 4 to 2, 2 to 3, 4 to 3)
        VINYL -> listOf(4 to 1, 2 to 2, 4 to 2)
        STOPWATCH, WORLDCLOCK, COUNTDOWN -> listOf(2 to 2, 4 to 1, 4 to 2)
        GAME -> listOf(2 to 2, 4 to 2)
        CHECKLIST -> listOf(2 to 2, 4 to 2, 4 to 3, 4 to 4)
        TIME -> listOf(4 to 2)
        MONEY, AGENDA, TIMER, STORAGE, DATECARD -> listOf(2 to 1, 4 to 1, 2 to 2, 4 to 2)
        "minimal_clock" -> listOf(4 to 2, 4 to 3, 4 to 4)
        "minimal_search" -> listOf(4 to 1)
        PINNED -> listOf(2 to 2, 4 to 2, 4 to 3, 4 to 4)
        INTENTION, SHELF -> listOf(4 to 1)
        ACTIONS -> listOf(4 to 1, 2 to 2, 4 to 2)
        PHOTO -> listOf(2 to 2, 4 to 2, 4 to 3, 4 to 4)
        else -> listOf(2 to 2, 4 to 2)
    }

    fun sizeName(sx: Int, sy: Int) = when {
        sx == 1 && sy == 1 -> "Tiny"
        sy == 1 -> if (sx >= 4) "Slim" else "Mini"
        sy >= 4 -> "Large"
        sy == 3 -> "Tall"
        sx >= 4 -> "Medium"
        else -> "Small"
    }

    fun title(kind: String) = when (kind) {
        CLOCK -> "Clock"
        TIME -> "Date & Time"
        CALENDAR -> "Calendar"
        BATTERY -> "Batteries"
        SYSTEM -> "Device Care"
        SUGGESTIONS -> "Suggestions"
        NOTES -> "Notes"
        WEATHER -> "Weather"
        MUSIC -> "Music"
        DOTCLOCK -> "Dot Clock"
        SCREENTIME -> "Screen Time"
        SHORTCUTS -> "Shortcuts"
        SMARTSTACK -> "Smart Stack"
        TOGGLES -> "Quick Toggles"
        MODES -> "Modes"
        PAY -> "Pay"
        SEARCH -> "Google Search"
        FOOD -> "Food"
        GLANCE -> "At a Glance"
        NOTIFS -> "Notifications"
        MAIL -> "Mail"
        SPACER -> "Empty Space"
        STYLECLOCK -> "Clock Styles"
        STOPWATCH -> "Stopwatch"
        WORLDCLOCK -> "World Clock"
        COUNTDOWN -> "Countdown"
        GAME -> "Noughts & Crosses"
        CHECKLIST -> "Checklist"
        MONEY -> "Money"
        "minimal_clock" -> "Minimal Clock"
        "minimal_search" -> "Search & Pay"
        PINNED -> "Pinned Apps"
        INTENTION -> "Intention"
        SHELF -> "Notification Shelf"
        ACTIONS -> "Quick Actions"
        AGENDA -> "Next Event"
        VINYL -> "Record Player"
        TIMER -> "Timer"
        PHOTO -> "Photo"
        STORAGE -> "Storage & Memory"
        DATECARD -> "Date"
        DICE -> "Dice"
        PAIRS -> "Pairs"
        else -> "Widget"
    }
}

class Placement(val item: Item, val c: Int, val r: Int, val sx: Int, val sy: Int)

class PackResult(val placements: Map<Long, Placement>, val overflow: List<Item>) {
    /** Item occupying grid cell (c, r) or null. */
    fun itemAt(c: Int, r: Int): Item? {
        for (p in placements.values) if (c >= p.c && c < p.c + p.sx && r >= p.r && r < p.r + p.sy) return p.item
        return null
    }
}

/** Where an item was, with its neighbours, so Undo can put it back after the page has changed or gone. */
class ItemSlot(val inDock: Boolean, val page: Int, val index: Int, val siblings: List<Item>)

/** iOS flow layout: items keep their order and fill the first free slot; widgets snap to even columns. */
object Packer {
    fun pack(items: List<Item>, cols: Int, rows: Int): PackResult {
        val occ = Array(rows) { BooleanArray(cols) }
        val out = LinkedHashMap<Long, Placement>()
        val overflow = ArrayList<Item>()
        for (it in items) {
            val sx = min(it.spanX, cols).coerceAtLeast(1)
            val sy = min(it.spanY, rows).coerceAtLeast(1)
            var placed = false
            loop@ for (r in 0..rows - sy) {
                for (c in 0..cols - sx) {
                    if (sx > 1 && cols % 2 == 0 && c % 2 != 0) continue
                    if (fits(occ, r, c, sx, sy)) {
                        for (y in r until r + sy) for (x in c until c + sx) occ[y][x] = true
                        out[it.id] = Placement(it, c, r, sx, sy)
                        placed = true
                        break@loop
                    }
                }
            }
            if (!placed) overflow += it
        }
        return PackResult(out, overflow)
    }

    private fun fits(occ: Array<BooleanArray>, r: Int, c: Int, sx: Int, sy: Int): Boolean {
        for (y in r until r + sy) for (x in c until c + sx) if (occ[y][x]) return false
        return true
    }
}

class HomeLayout(
    val pages: MutableList<MutableList<Item>> = mutableListOf(mutableListOf()),
    val dock: MutableList<Item> = mutableListOf()
) {
    fun containerOf(item: Item): MutableList<Item>? {
        if (dock.any { it === item }) return dock
        for (p in pages) if (p.any { it === item }) return p
        return null
    }

    fun pageIndexOf(item: Item): Int = pages.indexOfFirst { p -> p.any { it === item } }

    fun remove(item: Item) { containerOf(item)?.removeAll { it === item } }

    /** Nothing at all on the pages or in the dock. */
    fun isBlank() = dock.isEmpty() && pages.all { it.isEmpty() }

    /** This item, or another one for the same app, action, shortcut or Android widget (the layout may have been replaced). */
    fun holds(item: Item): Boolean = containerOf(item) != null || when (item) {
        is AppItem -> findApp(item.key) != null
        is ActionItem -> allItems().any { it is ActionItem && it.action == item.action }
        is ShortcutItem -> allItems().any { it is ShortcutItem && it.cacheKey == item.cacheKey }
        is WidgetItem -> item.appWidgetId >= 0 && item.appWidgetId in widgetIds()
        is FolderItem -> false
    }

    fun slotOf(item: Item): ItemSlot? {
        val list = containerOf(item) ?: return null
        return ItemSlot(list === dock, pageIndexOf(item), list.indexOfFirst { it === item }, list.toList())
    }

    /** Puts a removed item back where [slot] says. False when it can't go back (it's on Home again already). */
    fun restore(item: Item, slot: ItemSlot): Boolean {
        if (holds(item)) return false
        fun placeOf(list: List<Item>): Int {
            // Before whatever used to follow it, else after whatever used to come before it
            for (i in slot.index + 1 until slot.siblings.size) {
                val at = list.indexOfFirst { it === slot.siblings[i] }
                if (at >= 0) return at
            }
            for (i in slot.index - 1 downTo 0) {
                val at = list.indexOfFirst { it === slot.siblings[i] }
                if (at >= 0) return at + 1
            }
            return slot.index.coerceIn(0, list.size)
        }
        if (slot.inDock) {
            dock.add(placeOf(dock), item)
            return true
        }
        val others = slot.siblings.filter { it !== item }
        // The page with most of its old neighbours; a page that went away with its last item comes back
        val home = pages.filter { p -> p.any { x -> others.any { it === x } } }.maxByOrNull { p -> p.count { x -> others.any { it === x } } }
            ?: pages.getOrNull(slot.page)?.takeIf { it.isEmpty() }
            ?: mutableListOf<Item>().also { pages.add(slot.page.coerceIn(0, pages.size), it) }
        home.add(placeOf(home), item)
        return true
    }

    fun allItems(): Sequence<Item> = sequence { yieldAll(dock); for (p in pages) yieldAll(p) }

    /** All app keys placed on the home screen (pages, dock and folders). */
    fun appKeys(): Set<String> {
        val s = HashSet<String>()
        for (it in allItems()) when (it) {
            is AppItem -> s += it.key
            is FolderItem -> s.addAll(it.apps)
            else -> {}
        }
        return s
    }

    fun findApp(key: String): Item? = allItems().firstOrNull { it is AppItem && it.key == key }

    fun widgetIds(): List<Int> = allItems().filterIsInstance<WidgetItem>().filter { it.appWidgetId >= 0 }.map { it.appWidgetId }.toList()

    /** Removes missing apps, dissolves tiny folders, pushes overflow to following pages, drops empty pages. */
    fun normalize(cols: Int, rows: Int, dockMax: Int, valid: (String) -> Boolean) {
        fun clean(list: MutableList<Item>) {
            val iter = list.listIterator()
            while (iter.hasNext()) {
                when (val item = iter.next()) {
                    is AppItem -> if (!valid(item.key)) iter.remove()
                    is FolderItem -> {
                        item.apps.retainAll { k -> valid(k) }
                        val dedup = LinkedHashSet(item.apps); item.apps.clear(); item.apps.addAll(dedup)
                        when (item.apps.size) {
                            0 -> iter.remove()
                            1 -> iter.set(AppItem(Ids.next(), item.apps[0]))
                        }
                    }
                    is ActionItem -> if (!HomeActions.known(item.action)) iter.remove()
                    else -> {}
                }
            }
        }
        clean(dock)
        while (dock.size > dockMax) {
            val extra = dock.removeAt(dock.size - 1)
            if (pages.isEmpty()) pages.add(mutableListOf())
            pages[0].add(0, extra)
        }
        dock.removeAll { it is WidgetItem }
        pages.forEach { clean(it) }
        // de-duplicate apps placed twice
        val seen = HashSet<String>()
        for (list in listOf(dock) + pages) {
            list.removeAll { (it is AppItem && !seen.add(it.key)) || (it is ActionItem && !seen.add("action:" + it.action)) }
        }
        var i = 0
        while (i < pages.size) {
            val res = Packer.pack(pages[i], cols, rows)
            if (res.overflow.isNotEmpty()) {
                val ids = res.overflow.map { it.id }.toSet()
                pages[i].removeAll { it.id in ids }
                if (i + 1 >= pages.size) pages.add(mutableListOf())
                pages[i + 1].addAll(0, res.overflow)
            }
            i++
        }
        pages.removeAll { it.isEmpty() }
        if (pages.isEmpty()) pages.add(mutableListOf())
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("version", 1)
        o.put("dock", JSONArray().apply { dock.forEach { put(itemJson(it)) } })
        o.put("pages", JSONArray().apply {
            pages.forEach { p -> put(JSONArray().apply { p.forEach { put(itemJson(it)) } }) }
        })
        return o
    }

    companion object {
        fun itemJson(it: Item): JSONObject = JSONObject().apply {
            when (it) {
                is AppItem -> { put("t", "app"); put("k", it.key) }
                is FolderItem -> { put("t", "folder"); put("n", it.name); put("apps", JSONArray(it.apps)); put("lg", it.large) }
                is WidgetItem -> { put("t", "widget"); put("kind", it.kind); put("sx", it.sx); put("sy", it.sy); put("awid", it.appWidgetId) }
                is ShortcutItem -> { put("t", "shortcut"); put("pkg", it.pkg); put("sid", it.shortcutId); put("u", it.userSerial); put("l", it.label) }
                is ActionItem -> { put("t", "action"); put("a", it.action) }
            }
        }

        fun itemFrom(o: JSONObject): Item? = when (o.optString("t")) {
            "app" -> AppItem(Ids.next(), o.getString("k"))
            "folder" -> {
                val arr = o.optJSONArray("apps") ?: JSONArray()
                FolderItem(Ids.next(), o.optString("n", "Folder"), MutableList(arr.length()) { arr.getString(it) }, o.optBoolean("lg", false))
            }
            "widget" -> WidgetItem(Ids.next(), o.getString("kind"), o.optInt("sx", 2), o.optInt("sy", 2), o.optInt("awid", -1))
            "shortcut" -> ShortcutItem(Ids.next(), o.getString("pkg"), o.getString("sid"), o.optLong("u", 0), o.optString("l"))
            "action" -> o.optString("a").takeIf { HomeActions.known(it) }?.let { ActionItem(Ids.next(), it) }
            else -> null
        }

        /** One damaged item must not cost the whole Home Screen. */
        private fun itemAt(a: JSONArray, i: Int): Item? = try { a.optJSONObject(i)?.let(::itemFrom) } catch (e: Exception) { null }

        fun fromJson(o: JSONObject): HomeLayout {
            val dock = mutableListOf<Item>()
            o.optJSONArray("dock")?.let { a -> for (i in 0 until a.length()) itemAt(a, i)?.let { dock += it } }
            val pages = mutableListOf<MutableList<Item>>()
            o.optJSONArray("pages")?.let { pa ->
                for (i in 0 until pa.length()) {
                    val a = pa.optJSONArray(i) ?: continue
                    val list = mutableListOf<Item>()
                    for (j in 0 until a.length()) itemAt(a, j)?.let { list += it }
                    pages += list
                }
            }
            if (pages.isEmpty()) pages += mutableListOf<Item>()
            return HomeLayout(pages, dock)
        }
    }
}
