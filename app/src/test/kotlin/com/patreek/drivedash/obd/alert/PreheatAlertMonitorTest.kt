package com.patreek.drivedash.obd.alert

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreheatAlertMonitorTest {

    private val monitor = PreheatAlertMonitor()

    @Test
    fun `shows when cold, stationary and rpm above 900`() {
        assertTrue(monitor.update(coolantTempC = 30f, rpm = 1000f, speedKmh = 0f))
    }

    @Test
    fun `hidden at normal idle, when moving, or when warm`() {
        assertFalse(monitor.update(30f, 850f, 0f))
        assertFalse(monitor.update(30f, 1000f, 20f))
        assertFalse(monitor.update(80f, 1000f, 0f))
    }

    @Test
    fun `missing data never triggers the alert`() {
        assertFalse(monitor.update(null, 1000f, 0f))
        assertFalse(monitor.update(30f, null, 0f))
        assertFalse(monitor.update(30f, 1000f, null))
    }

    @Test
    fun `hysteresis keeps it open between 870 and 900 rpm, closes below`() {
        assertTrue(monitor.update(30f, 950f, 0f))
        assertTrue(monitor.update(30f, 880f, 0f))
        assertFalse(monitor.update(30f, 860f, 0f))
        // non si riapre a 880: serve di nuovo superare 900
        assertFalse(monitor.update(30f, 880f, 0f))
    }

    @Test
    fun `closes when the engine warms up`() {
        assertTrue(monitor.update(55f, 950f, 0f))
        assertFalse(monitor.update(61f, 950f, 0f))
    }

    @Test
    fun `acknowledge hides it for the current cycle only`() {
        assertTrue(monitor.update(30f, 1000f, 0f))
        monitor.acknowledge()
        assertFalse(monitor.update(30f, 1000f, 0f))
        assertFalse(monitor.update(30f, 800f, 0f)) // ciclo finito
        assertTrue(monitor.update(30f, 1000f, 0f)) // nuovo ciclo: riappare
    }

    @Test
    fun `reset closes it and clears acknowledgement`() {
        monitor.update(30f, 1000f, 0f)
        monitor.acknowledge()
        monitor.reset()
        assertTrue(monitor.update(30f, 1000f, 0f))
    }
}
