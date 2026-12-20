package com.nimbus.launcher

import com.nimbus.launcher.model.AppGroups
import com.nimbus.launcher.model.Categorizer
import com.nimbus.launcher.ui.pages.AppSearch
import com.nimbus.launcher.ui.pages.LetterIndex
import org.junit.Assert.*
import org.junit.Test

class AppFindTest {
    private val apps = listOf("WhatsApp", "Google Pay", "Google Maps", "Google Photos", "YouTube", "YouTube Music", "Facebook", "Maps Offline",
        "Phone", "Phone Pe", "Paytm", "Camera", "Calculator", "Calendar", "Écran", "Amazon", "Play Store", "1mg")
    private val use = mapOf("Google Photos" to 5.0, "Calendar" to 3.0)

    private fun found(q: String) = AppSearch.find(apps, q, { it }, { "com." + it.lowercase().replace(" ", "") }, { use[it] ?: 0.0 })
    private fun names(q: String) = found(q).map { it.item }

    @Test fun wordStartsFindApps() {
        assertEquals("Google Pay", names("go pa").first())
        assertEquals(listOf("Google Pay"), names("pay goo"))
        assertEquals("YouTube Music", names("mus").first())
        assertEquals("YouTube", names("tube").first())
        assertEquals("Écran", names("ecran").first())
        assertEquals("Phone Pe", names("phonepe").first())
        assertTrue("Google Maps" in names("gm"))
    }

    @Test fun bestMatchFirst() {
        assertEquals("Phone", names("phone").first())
        assertEquals("Phone Pe", names("phone")[1])
        // The start of the name beats the start of a later word
        assertEquals(listOf("Maps Offline", "Google Maps"), names("maps"))
        // Equal matches: the app used more comes first
        assertEquals("Google Photos", names("google").first())
        assertEquals("Calendar", names("cal").first())
    }

    @Test fun smallTyposAreForgiven() {
        assertEquals("WhatsApp", names("watsapp").first())
        assertEquals("WhatsApp", names("whatsaap").first())
        assertEquals("Facebook", names("fcaebook").first())
        assertEquals("Camera", names("camra").first())
        assertEquals("Paytm", names("patym").first())
        assertTrue(names("zzzzqq").isEmpty())
        assertTrue(names("x").isEmpty())
    }

    @Test fun guessesHideBehindRealMatches() {
        // "pay" is really there, so "play" (one slip away) is not listed
        assertEquals(setOf("Paytm", "Google Pay"), names("pay").toSet())
    }

    @Test fun onlySureSingleMatchOpensByItself() {
        assertEquals("WhatsApp", AppSearch.only(found("wha"), "wha"))
        assertNull(AppSearch.only(found("watsapp"), "watsapp"))
        assertNull(AppSearch.only(found("w"), "w"))
        assertNull(AppSearch.only(found("goo"), "goo"))
        assertTrue(names("  ").isEmpty())
    }

    @Test fun lettersForTheRail() {
        assertEquals('E', LetterIndex.of("Écran"))
        assertEquals('#', LetterIndex.of("1mg"))
        assertEquals('#', LetterIndex.of(""))
        assertEquals('A', LetterIndex.of(" amazon"))
        val sorted = LetterIndex.sorted(apps) { it }
        assertEquals("1mg", sorted.first())
        assertEquals("YouTube Music", sorted.last())
        val at = LetterIndex.positions(sorted)
        assertEquals(0, at['#'])
        for ((c, i) in at) {
            assertEquals(c, LetterIndex.of(sorted[i]))
            if (i > 0) assertNotEquals(c, LetterIndex.of(sorted[i - 1]))
        }
        assertEquals(sorted.map { LetterIndex.of(it) }.distinct(), at.keys.toList())
    }

    @Test fun yourOwnGroupsWin() {
        val auto = mapOf("a" to Categorizer.SOCIAL, "b" to Categorizer.GAMES, "c" to Categorizer.OTHER, "d" to "", "e" to Categorizer.GAMES)
        var json = AppGroups.changed(null, "b", "  Kids\n games ")
        json = AppGroups.changed(json, "e", Categorizer.SOCIAL)
        val mine = AppGroups.parse(json)
        assertEquals(mapOf("b" to "Kids games", "e" to Categorizer.SOCIAL), mine)
        val g = AppGroups.group(auto.keys.toList(), { it }, { auto.getValue(it) }, mine)
        assertEquals(listOf(Categorizer.SOCIAL, "Kids games", Categorizer.OTHER), g.keys.toList())
        assertEquals(listOf("a", "e"), g[Categorizer.SOCIAL])
        assertEquals(listOf("c", "d"), g[Categorizer.OTHER])
        assertTrue("Kids games" in AppGroups.names(mine))
        // Back to automatic
        assertEquals(setOf("e"), AppGroups.parse(AppGroups.changed(json, "b", null)).keys)
    }

    @Test fun groupOrderDoesNotDependOnAppOrder() {
        val items = listOf("a" to Categorizer.GAMES, "b" to "Zed", "c" to Categorizer.SOCIAL, "d" to "alpha", "e" to Categorizer.OTHER)
        fun order(l: List<Pair<String, String>>) = AppGroups.group(l, { it.first }, { it.second }, emptyMap()).keys.toList()
        assertEquals(order(items), order(items.reversed()))
        assertEquals(Categorizer.OTHER, order(items).last())
    }

    @Test fun badGroupDataIsIgnored() {
        assertTrue(AppGroups.parse("not json").isEmpty())
        assertTrue(AppGroups.parse("{\"a\":\"  \"}").isEmpty())
        assertNull(AppGroups.cleanName(" \n\t "))
        assertEquals(AppGroups.MAX_NAME, AppGroups.cleanName("x".repeat(90))!!.length)
    }
}
