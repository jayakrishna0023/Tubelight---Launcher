package com.nimbus.launcher

import com.nimbus.launcher.wallpaper.Wallpapers
import org.junit.Assert.*
import org.junit.Test

class WallpaperChoiceTest {
    @Test fun savedWallpaperIdsStayStable() {
        assertEquals("Aurora", Wallpapers.all.first().name)
        assertEquals("Rose", Wallpapers.all[9].name)
        assertEquals(25, Wallpapers.defaultIndex)
        assertEquals("Charcoal", Wallpapers.all[Wallpapers.defaultIndex].name)
    }

    @Test fun solidChoicesAreOpaqueAndUnpatterned() {
        val choices = Wallpapers.all.drop(Wallpapers.defaultIndex)
        assertEquals(6, choices.distinctBy { it.top }.size)
        for (wall in choices) {
            assertEquals(255, wall.top ushr 24)
            assertEquals(wall.top, wall.bottom)
            assertTrue(wall.blobs.isEmpty() && wall.studyIndex < 0)
        }
    }
}