package com.nimbus.launcher

import com.nimbus.launcher.island.cameraCenter
import com.nimbus.launcher.island.notchStart
import org.junit.Assert.assertEquals
import org.junit.Test

class NotchPositionTest {
    @Test fun narzoLeftCamera() {
        // 1080 x 2400 at 3x, top cutout [0,0] to [150,115].
        val anchor = cameraCenter("RMX3395", 1080, 0, 150, 115)
        assertEquals(105, anchor)
        assertEquals(75, cameraCenter("other", 1080, 0, 150, 115))
        assertEquals(57, notchStart(0, 1080, anchor, 96, 24))
        assertEquals(24, notchStart(0, 1080, anchor, 591, 24))
        assertEquals(24, notchStart(0, 1080, anchor, 566, 24))
    }

    @Test fun rightCenterAndTightInsets() {
        assertEquals(465, notchStart(0, 1080, 1005, 591, 24))
        assertEquals(492, notchStart(0, 1080, 540, 96, 24))
        assertEquals(35, notchStart(30, 340, 50, 300, 24))
    }
}