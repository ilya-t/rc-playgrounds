package com.rc.playgrounds.telemetry

fun locationFix(lat: Double, lon: Double, accuracy: Double): Telemetry.Location? {
    if (!lat.isFinite() || lat !in -90.0..90.0) {
        return null
    }
    if (!lon.isFinite() || lon !in -180.0..180.0) {
        return null
    }
    if (!accuracy.isFinite() || accuracy <= 0.0) {
        return null
    }
    return Telemetry.Location(lat = lat, lon = lon, accuracy = accuracy)
}
