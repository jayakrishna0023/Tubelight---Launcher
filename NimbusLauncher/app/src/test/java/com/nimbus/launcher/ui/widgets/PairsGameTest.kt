package com.nimbus.launcher.ui.widgets

import org.junit.Assert.*
import org.junit.Test

class PairsGameTest {
    @Test fun duplicateFlipsAreIgnoredAndOnlyMatchesStayVisible() {
        val game = PairsGame()
        val cards = (0..7).groupBy {
            game.flip(it)
            game.flip(it)
            val symbol = game.visible(it)
            assertNotNull(symbol)
            game.conceal()
            symbol
        }
        assertEquals(0, game.turns)
        assertEquals(4, cards.size)
        val groups = cards.values.toList()
        game.flip(groups[0].first())
        game.flip(groups[1].first())
        assertTrue(game.mismatch)
        game.flip(groups[2].first())
        assertNull(game.visible(groups[2].first()))
        game.conceal()
        for (group in groups) {
            assertEquals(2, group.size)
            group.forEach(game::flip)
            assertFalse(game.mismatch)
            assertNotNull(game.visible(group[0]))
        }
        assertTrue(game.finished)
        assertEquals(5, game.turns)
        game.reset()
        assertFalse(game.finished)
        assertTrue((0..7).all { game.visible(it) == null })
    }
}
