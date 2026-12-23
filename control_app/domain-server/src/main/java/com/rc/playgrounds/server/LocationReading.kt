package com.rc.playgrounds.server

import com.rc.playgrounds.telemetry.Telemetry
import com.rc.playgrounds.telemetry.locationFix

internal fun locationReading(
    latitude: Double,
    longitude: Double,
    accuracy: Float,
    hasAccuracy: Boolean,
): Telemetry.Location? {
    if (!hasAccuracy) {
        return null
    }
    return locationFix(lat = latitude, lon = longitude, accuracy = accuracy.toDouble())
}
