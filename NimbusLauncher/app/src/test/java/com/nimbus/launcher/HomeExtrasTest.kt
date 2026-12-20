package com.nimbus.launcher

import com.nimbus.launcher.model.*
import com.nimbus.launcher.ui.ShakeSequence
import org.junit.Assert.*
import org.junit.Test

class HomeExtrasTest {
    @Test fun daylightFillsTheFirstPageWithoutDisplacingTheDock() {
        for (cols in 3..6) for (rows in 4..8) {
            val layout = HomeLayout()
            layout.dock.add(AppItem(1L, "phone"))
            layout.pages.first().add(AppItem(2L, "maps"))
            val old = layout.toJson()
            HomePreset.DAYLIGHT.applyTo(layout, cols, rows)
            layout.normalize(cols, rows, 4) { true }
            val front = layout.pages.first().filterIsInstance<WidgetItem>()
            assertEquals(HomePreset.DAYLIGHT.kinds, front.map { it.kind })
            assertTrue(front.all { it.sx == cols })
            assertEquals(rows, front.sumOf { it.sy })
            assertEquals("maps", (layout.pages[1].single() as AppItem).key)
            assertEquals("phone", (layout.dock.single() as AppItem).key)
            assertEquals(old.toString(), HomeLayout.fromJson(old).toJson().toString())
        }
    }
    @Test fun shakeRequiresAlternatingMotionAndHasCooldown() {
        val shake = ShakeSequence()
        assertFalse(shake.offer(10, 9.81f))
        assertFalse(shake.offer(100, 15f))
        assertFalse(shake.offer(140, -14f))
        assertFalse(shake.offer(210, 15f))
        assertFalse(shake.offer(290, -15f))
        assertTrue(shake.offer(390, 15f))
        assertFalse(shake.offer(450, -15f))
        assertFalse(shake.offer(550, 15f))
        assertFalse(shake.offer(650, -15f))
    }

    @Test fun shakeResetsWhenLeavingHomeOrWaiting() {
        val shake = ShakeSequence()
        assertFalse(shake.offer(120, 18f))
        assertFalse(shake.offer(260, -14f))
        shake.reset()
        assertFalse(shake.offer(450, 18f))
        assertFalse(shake.offer(640, -14f))
        assertFalse(shake.offer(1100, 18f))
    }

    @Test fun presetsKeepExistingItemsAndReuseWidgets() {
        for (cols in 3..6) for (rows in 4..8) for (preset in HomePreset.entries) {
            val layout = HomeLayout()
            layout.dock.add(AppItem(1, "dock"))
            layout.pages.first().addAll(listOf(
                WidgetItem(2, Widgets.ANDROID, 3, 3, 65),
                ShortcutItem(3, "app", "sid", 4, "Open"),
                FolderItem(4, "Reading", mutableListOf("a", "b")),
                WidgetItem(5, Widgets.ACTIONS, 2, 2)
            ))
            val oldIds = layout.allItems().map { it.id }.toSet()
            fun apply() {
                preset.applyTo(layout, cols, rows)
                layout.normalize(cols, rows, 4) { true }
            }
            apply()
            assertEquals(listOf(65), layout.widgetIds())
            assertEquals(1L, layout.dock.single().id)
            assertTrue(layout.allItems().map { it.id }.toSet().containsAll(oldIds))
            assertTrue(layout.pages.all { Packer.pack(it, cols, rows).overflow.isEmpty() })
            val first = layout.toJson().toString()
            apply()
            assertEquals(first, layout.toJson().toString())
        }
    }

    @Test fun presetsWaitForNothingAndFitEveryGrid() {
        for ((cols, rows) in listOf(4 to 4, 4 to 5, 4 to 6, 4 to 7, 5 to 5, 5 to 6, 5 to 7, 5 to 8, 6 to 7, 6 to 8)) {
            for (preset in listOf(HomePreset.ZPIC, HomePreset.MINIMAL)) {
                val layout = HomeLayout()
                layout.dock.add(AppItem(1, "phone"))
                preset.applyTo(layout, cols, rows)
                layout.normalize(cols, rows, 4) { true }
                assertEquals("$preset ${cols}x$rows", 1, layout.pages.size)
                assertEquals(1, layout.dock.size)
                val kinds = layout.pages[0].map { (it as WidgetItem).kind }
                assertTrue("$preset ${cols}x$rows $kinds", kinds.containsAll(preset.kinds))
                assertEquals(Widgets.STYLECLOCK, kinds.first())
                // Every size is one the widget can really have (full width counts as 4)
                for (w in layout.pages[0].filterIsInstance<WidgetItem>()) {
                    val wide = w.sx == cols || w.sx >= 4
                    assertTrue("$preset ${cols}x$rows ${w.kind} ${w.sx}x${w.sy}",
                        Widgets.sizes(w.kind).any { it.second == w.sy && (it.first == w.sx || (wide && it.first == 4) || (it.first == 2 && w.sx == 3)) })
                }
            }
        }
    }

    @Test fun zpicKeepsTheAskedSizesOnTheUsualGrid() {
        assertEquals(listOf(HomePreset.Piece(Widgets.STYLECLOCK, 4, 2), HomePreset.Piece(Widgets.AGENDA, 4, 1),
            HomePreset.Piece(Widgets.VINYL, 4, 2), HomePreset.Piece(Widgets.SEARCH, 4, 1)), HomePreset.ZPIC.plan(4, 6))
        assertEquals("thin", HomePreset.ZPIC.prefs["clock_style"])
        assertEquals(HomePreset.ZPIC, HomePreset.entries.first())
        // The big clock and the record player survive one row less
        assertEquals(listOf(2, 2, 1, 1), HomePreset.ZPIC.plan(4, 5).map { it.sy })
    }

    @Test fun actionItemsSurviveABackupAndUnknownOnesAreDropped() {
        val layout = HomeLayout(mutableListOf(mutableListOf(ActionItem(1, "torch"), AppItem(2, "a"))), mutableListOf(ActionItem(3, "paylog")))
        val copy = HomeLayout.fromJson(org.json.JSONObject(layout.toJson().toString()))
        copy.normalize(4, 6, 4) { true }
        assertEquals("torch", (copy.pages[0][0] as ActionItem).action)
        assertEquals("paylog", (copy.dock[0] as ActionItem).action)

        val odd = org.json.JSONObject("""{"version":1,"dock":[{"t":"action","a":"rm -rf"},{"t":"app","k":"x"},5],
            "pages":[[{"t":"action"},{"t":"future","z":1},{"t":"widget"},{"t":"action","a":"money"},{"t":"action","a":"money"}],7]}""")
        val loaded = HomeLayout.fromJson(odd)
        loaded.normalize(4, 6, 4) { true }
        assertEquals(listOf("x"), loaded.dock.map { (it as AppItem).key })
        assertEquals(listOf("money"), loaded.pages.single().map { (it as ActionItem).action })

        val sneaked = HomeLayout(mutableListOf(mutableListOf(ActionItem(1, "nope"))))
        sneaked.normalize(4, 6, 4) { true }
        assertTrue(sneaked.isBlank())
    }

    @Test fun layoutsFromOlderVersionsStillLoad() {
        val old = org.json.JSONObject("""{"version":1,"dock":[{"t":"app","k":"d"}],"pages":[[{"t":"widget","kind":"calendar","sx":2,"sy":2,"awid":-1},
            {"t":"folder","n":"F","apps":["a","b"]},{"t":"shortcut","pkg":"p","sid":"s","u":0,"l":"L"}]]}""")
        val l = HomeLayout.fromJson(old)
        assertEquals(1, l.dock.size)
        assertEquals(3, l.pages.single().size)
    }

    @Test fun everyActionIsKnownOnce() {
        assertEquals(HomeActions.all.size, HomeActions.all.map { it.id }.toSet().size)
        for (id in listOf("paylog", "money", "scanpay", "torch", "camera", "lock", "focus", "control", "spotlight", "settings")) assertTrue(id, HomeActions.known(id))
        assertFalse(HomeActions.known("app:com.example"))
    }

    private fun HomeLayout.take(item: Item): ItemSlot {
        val slot = slotOf(item)!!
        remove(item)
        normalize(4, 6, 4) { true }
        return slot
    }

    @Test fun undoPutsThingsBackWhereTheyWere() {
        val items = (1L..6L).map { AppItem(it, "k$it") as Item }
        for (i in items.indices) {
            val l = HomeLayout(mutableListOf(items.toMutableList()))
            val slot = l.take(items[i])
            assertTrue(l.restore(items[i], slot))
            assertEquals(items, l.pages.single())
        }
        // In the dock
        val d = HomeLayout(dock = items.take(4).toMutableList())
        val s = d.take(items[2])
        assertTrue(d.restore(items[2], s))
        assertEquals(items.take(4), d.dock)
    }

    @Test fun undoBringsBackAPageAndFollowsItsNeighbours() {
        val a = AppItem(1, "a"); val b = AppItem(2, "b"); val c = AppItem(3, "c"); val w = WidgetItem(4, Widgets.ANDROID, 4, 2, 77)
        // The only thing on the middle page: the page goes and comes back
        val l = HomeLayout(mutableListOf(mutableListOf(a), mutableListOf(w), mutableListOf(b)))
        val slot = l.take(w)
        assertEquals(2, l.pages.size)
        assertTrue(l.restore(w, slot))
        assertEquals(listOf(listOf<Item>(a), listOf<Item>(w), listOf<Item>(b)), l.pages)
        assertEquals(listOf(77), l.widgetIds())

        // Its page moved to the front while the pill was showing
        val m = HomeLayout(mutableListOf(mutableListOf(a), mutableListOf(b, w, c)))
        val at = m.take(w)
        m.pages.add(0, m.pages.removeAt(1))
        assertTrue(m.restore(w, at))
        assertEquals(listOf<Item>(b, w, c), m.pages[0])

        // Last thing on the last page, then the same app added again: nothing doubles
        val n = HomeLayout(mutableListOf(mutableListOf(a)))
        val only = n.take(a)
        assertTrue(n.isBlank())
        n.pages[0].add(AppItem(9, "a"))
        assertFalse(n.restore(a, only))
        assertEquals(1, n.pages.single().size)
        n.pages[0].clear()
        assertTrue(n.restore(a, only))
        assertEquals(listOf<Item>(a), n.pages.single())
    }

    @Test fun undoNeverUsesAWidgetOrShortcutTwice() {
        val w = WidgetItem(1, Widgets.ANDROID, 2, 2, 42); val s = ShortcutItem(2, "p", "id", 0, "Chat")
        val before = HomeLayout(mutableListOf(mutableListOf(w, s)))
        val copy = HomeLayout.fromJson(before.toJson())
        val slotW = before.slotOf(w)!!; val slotS = before.slotOf(s)!!
        // Another undo replaced the whole layout meanwhile: same widget id, different objects
        assertTrue(copy.holds(w) && copy.holds(s))
        assertFalse(copy.restore(w, slotW))
        assertFalse(copy.restore(s, slotS))
        assertEquals(listOf(42), copy.widgetIds())
        assertFalse(HomeLayout().holds(w))
    }

    @Test fun onlyANewOrLostHomeIsFilled() {
        fun fill(had: Boolean, items: Int, blank: Boolean, done: Boolean, emptied: Boolean = false) = FirstHome.needsDefault(had, items, blank, done, emptied)
        assertTrue(fill(had = false, items = 0, blank = true, done = false))
        assertTrue(fill(had = true, items = 0, blank = true, done = false)) // an empty layout saved before setup was finished
        assertTrue(fill(had = true, items = 20, blank = true, done = true)) // restored from a phone with other apps
        assertFalse(fill(had = true, items = 0, blank = true, done = true)) // emptied on purpose
        assertFalse(fill(had = true, items = 0, blank = true, done = false, emptied = true))
        assertFalse(fill(had = true, items = 5, blank = false, done = false))
    }
}
