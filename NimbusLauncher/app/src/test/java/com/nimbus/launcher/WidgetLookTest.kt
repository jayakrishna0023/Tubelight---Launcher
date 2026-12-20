package com.nimbus.launcher

import com.nimbus.launcher.ui.Contrast
import com.nimbus.launcher.ui.WidgetLook
import com.nimbus.launcher.util.Palette
import org.junit.Assert.*
import org.junit.Test

class WidgetLookTest {
    /** Tubelight's own accents, and others that Match Wallpaper Colours could bring. */
    private val accents = Palette.accentChoices.map { it.second } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, 0xFF777777, 0xFF00FF00, 0xFF0000FF, 0xFFFF00FF, 0xFF6750A4, 0xFF7D5260).map { it.toInt() }

    @Test fun knownRatios() {
        assertEquals(21.0, Contrast.ratio(Contrast.BLACK, Contrast.WHITE), 0.01)
        assertEquals(1.0, Contrast.ratio(Contrast.DARK, Contrast.DARK), 0.0001)
        assertEquals(4.54, Contrast.ratio(0xFF767676.toInt(), Contrast.WHITE), 0.01)
    }

    @Test fun textIsReadableOnEveryLook() {
        for ((id) in WidgetLook.ALL) for (dark in listOf(true, false)) for (accent in accents) {
            val look = WidgetLook.of(id, dark, accent) ?: continue
            val at = "$id dark=$dark accent=${Integer.toHexString(accent)}"
            assertTrue("$at ink ${Contrast.worst(look.ink, look.cards)}", Contrast.worst(look.ink, look.cards) >= Contrast.TEXT)
            assertTrue("$at ink2 ${Contrast.worst(look.ink2, look.cards)}", Contrast.worst(look.ink2, look.cards) >= Contrast.TEXT)
            for (c in accents) assertTrue("$at accent text", Contrast.worst(Contrast.readable(c, look.cards), look.cards) >= Contrast.TEXT)
        }
    }

    @Test fun wallpaperDecidesForGlassAndNone() {
        assertNull(WidgetLook.of("glass", true, accents[0]))
        assertNull(WidgetLook.of("none", false, accents[0]))
        assertNull(WidgetLook.of("unknown", false, accents[0]))
        assertFalse(WidgetLook.isKnown("unknown"))
        assertEquals(9, WidgetLook.ALL.size)
    }

    @Test fun readableColoursStayAsTheyAre() {
        val card = intArrayOf(Contrast.WHITE)
        assertEquals(0xFF0000AA.toInt(), Contrast.readable(0xFF0000AA.toInt(), card))
        assertNotEquals(0xFFFFCC00.toInt(), Contrast.readable(0xFFFFCC00.toInt(), card))
    }

    @Test fun flattenSeeThroughColours() {
        assertEquals(Contrast.WHITE, Contrast.over(0x00123456, Contrast.WHITE))
        assertEquals(0xFF123456.toInt(), Contrast.over(0xFF123456.toInt(), Contrast.WHITE))
    }
}
