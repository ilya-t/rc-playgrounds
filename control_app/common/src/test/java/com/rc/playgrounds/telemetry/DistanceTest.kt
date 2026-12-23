package com.rc.playgrounds.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DistanceTest {
    @Test
    fun `haversine matches a known city pair`() {
        val meters = haversineMeters(55.7558, 37.6173, 59.9343, 30.3351)
        assertTrue(abs(meters - 634_000.0) < 5_000.0)
    }

    @Test
    fun `same point is zero meters`() {
        assertEquals(0.0, haversineMeters(55.75, 37.62, 55.75, 37.62), 0.001)
    }

    @Test
    fun `distance rounds to five meters and never below five`() {
        assertEquals(5, roundedDistanceMeters(0.0))
        assertEquals(5, roundedDistanceMeters(2.4))
        assertEquals(5, roundedDistanceMeters(7.4))
        assertEquals(10, roundedDistanceMeters(7.5))
        assertEquals(100, roundedDistanceMeters(102.0))
        assertEquals(95, roundedDistanceMeters(97.4))
    }

    @Test
    fun `sharp proximity omits the tilde`() {
        val client = Telemetry.Location(lat = 55.75, lon = 37.62, accuracy = 5.0)
        val car = nearby(client, metersNorth = 100.0, accuracy = 4.0)
        assertEquals("100m", distanceLabel(client, car))
        assertEquals("- distance: 100m", distanceLine(client, car))
    }

    @Test
    fun `coarse proximity prefixes a tilde`() {
        val client = Telemetry.Location(lat = 55.75, lon = 37.62, accuracy = 5.0)
        val car = nearby(client, metersNorth = 100.0, accuracy = 8.0)
        assertEquals("~100m", distanceLabel(client, car))
        assertEquals("- distance: ~100m", distanceLine(client, car))
    }

    @Test
    fun `missing either fix omits the distance line`() {
        val fix = Telemetry.Location(lat = 55.75, lon = 37.62, accuracy = 5.0)
        assertNull(distanceLine(null, fix))
        assertNull(distanceLine(fix, null))
        assertNull(distanceLine(null, null))
    }

    @Test
    fun `combined radius floors each accuracy at five meters`() {
        assertEquals(kotlin.math.hypot(5.0, 5.0), proximityRadiusMeters(3.0, 4.0), 0.0001)
        assertEquals(kotlin.math.hypot(5.0, 12.0), proximityRadiusMeters(5.0, 12.0), 0.0001)
        assertTrue(isProximitySharp(5.0, 5.0))
        assertFalse(isProximitySharp(5.0, 5.1))
    }

    @Test
    fun `usable coordinates become a location fix`() {
        assertEquals(
            Telemetry.Location(lat = 55.75, lon = 37.62, accuracy = 8.0),
            locationFix(55.75, 37.62, 8.0),
        )
        assertNull(locationFix(91.0, 37.62, 8.0))
        assertNull(locationFix(55.75, 181.0, 8.0))
        assertNull(locationFix(55.75, 37.62, 0.0))
        assertNull(locationFix(Double.NaN, 37.62, 8.0))
    }
}

private fun nearby(
    origin: Telemetry.Location,
    metersNorth: Double,
    accuracy: Double,
): Telemetry.Location {
    val deltaLat = metersNorth / 111_320.0
    return Telemetry.Location(
        lat = origin.lat + deltaLat,
        lon = origin.lon,
        accuracy = accuracy,
    )
}
