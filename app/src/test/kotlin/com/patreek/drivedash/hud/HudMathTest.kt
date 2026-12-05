package com.patreek.drivedash.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HudMathTest {

    @Test
    fun `boost is intake minus barometric in bar`() {
        assertEquals(1.2f, HudMath.boostBar(221f, 101f)!!, 0.001f)
    }

    @Test
    fun `missing or implausible baro falls back to standard atmosphere`() {
        val expected = 1.0f // (201.3 - 101.3) / 100
        assertEquals(expected, HudMath.boostBar(201.3f, null)!!, 0.001f)
        assertEquals(expected, HudMath.boostBar(201.3f, 0f)!!, 0.001f)
        assertEquals(expected, HudMath.boostBar(201.3f, 255f)!!, 0.001f)
    }

    @Test
    fun `no intake pressure means no boost value`() {
        assertNull(HudMath.boostBar(null, 101f))
    }

    @Test
    fun `zoom goes from stopped to fast linearly and clamps`() {
        assertEquals(HudMath.ZOOM_STOPPED, HudMath.zoomForSpeed(0f), 1e-9)
        assertEquals(HudMath.ZOOM_FAST, HudMath.zoomForSpeed(HudMath.ZOOM_FAST_AT_KMH), 1e-9)
        assertEquals(HudMath.ZOOM_FAST, HudMath.zoomForSpeed(250f), 1e-9)
        assertEquals((HudMath.ZOOM_STOPPED + HudMath.ZOOM_FAST) / 2, HudMath.zoomForSpeed(65f), 1e-9)
    }
}
