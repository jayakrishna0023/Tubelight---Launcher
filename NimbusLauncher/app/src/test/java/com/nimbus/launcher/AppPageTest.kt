package com.nimbus.launcher

import com.nimbus.launcher.ui.overlay.SettingsIndex
import com.nimbus.launcher.ui.pages.AppPageLayout
import org.junit.Assert.*
import org.junit.Test

class AppPageTest {
    @Test fun gridAdaptsToWidthAndBoundsImportedSettings() {
        for (width in 160..1600 step 10) {
            for (desired in listOf(-1, 0, 3, 4, 5, 6, Int.MAX_VALUE)) {
                val columns = AppPageLayout.columns(width.toFloat(), desired)
                assertTrue(columns in 1..10)
                assertTrue(width / columns >= 58)
            }
        }
        assertEquals(4, AppPageLayout.columns(340f, 0))
        assertEquals(6, AppPageLayout.columns(460f, 6))
    }

    @Test fun findByFeatureAndAliases() {
        assertEquals("extras", SettingsIndex.search("Shake").first().id)
        assertEquals("money", SettingsIndex.search("shake sensitivity").first().id)
        assertEquals("extras", SettingsIndex.search("edit layouts").first().id)
        assertEquals("library", SettingsIndex.search("drawer").first().id)
        assertEquals("money", SettingsIndex.search("payment history").first().id)
        assertEquals("island", SettingsIndex.search("notch").first().id)
        assertEquals("fit", SettingsIndex.search("ALIGNMENT").first().id)
        assertTrue(SettingsIndex.search(" ").isEmpty())
        assertTrue(SettingsIndex.search("mo").isEmpty())
        assertTrue(SettingsIndex.search("mo", 1).any { it.id == "money" })
    }
}
