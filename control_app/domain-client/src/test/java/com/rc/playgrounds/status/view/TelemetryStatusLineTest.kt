package com.rc.playgrounds.status.view

import com.rc.playgrounds.telemetry.Telemetry
import com.rc.playgrounds.telemetry.distanceLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelemetryStatusLineTest {
    @Test
    fun `cellular line includes strength when present`() {
        assertEquals("- signal: 72% 4G", cellularLine(Telemetry.Cellular(strength = 72, generation = "4G")))
        assertEquals("- signal: 3G", cellularLine(Telemetry.Cellular(strength = null, generation = "3G")))
    }

    @Test
    fun `battery line adds charging only while charging`() {
        assertEquals("- server.battery: 85% charging", batteryLine(Telemetry.Battery(charge = 85, charging = true)))
        assertEquals("- server.battery: 85%", batteryLine(Telemetry.Battery(charge = 85, charging = false)))
    }

    @Test
    fun `distance line is sharp or approximate from both fixes`() {
        val client = Telemetry.Location(lat = 55.75, lon = 37.62, accuracy = 5.0)
        val sharpCar = Telemetry.Location(lat = 55.7509, lon = 37.62, accuracy = 5.0)
        val coarseCar = Telemetry.Location(lat = 55.7509, lon = 37.62, accuracy = 12.0)
        assertEquals("- distance: 100m", distanceLine(client, sharpCar))
        assertEquals("- distance: ~100m", distanceLine(client, coarseCar))
        assertNull(distanceLine(client, null))
        assertNull(distanceLine(null, sharpCar))
    }
}
