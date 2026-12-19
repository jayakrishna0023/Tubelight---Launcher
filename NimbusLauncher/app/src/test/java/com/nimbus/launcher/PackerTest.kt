package com.nimbus.launcher

import com.nimbus.launcher.model.Packer
import com.nimbus.launcher.model.WidgetItem
import com.nimbus.launcher.model.Widgets
import org.junit.Assert.assertEquals
import org.junit.Test

class PackerTest {
    @Test fun itemsThatDoNotFitOverflow() {
        val items = listOf(WidgetItem(1, Widgets.SPACER, 4, 4), WidgetItem(2, Widgets.CLOCK, 2, 2), WidgetItem(3, Widgets.CLOCK, 2, 2), WidgetItem(4, Widgets.CLOCK, 2, 2))
        val r = Packer.pack(items, 4, 6)
        assertEquals(3, r.placements.size)
        assertEquals(listOf(4L), r.overflow.map { it.id })
    }
}
