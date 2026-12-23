package com.rc.playgrounds.telemetry

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

const val LOCATION_RADIUS_FLOOR_M = 5.0
private const val EARTH_RADIUS_M = 6_371_000.0

fun haversineMeters(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double,
): Double {
    val phi1 = Math.toRadians(lat1)
    val phi2 = Math.toRadians(lat2)
    val dPhi = Math.toRadians(lat2 - lat1)
    val dLambda = Math.toRadians(lon2 - lon1)
    val sinPhi = sin(dPhi / 2.0)
    val sinLambda = sin(dLambda / 2.0)
    val a = sinPhi * sinPhi + cos(phi1) * cos(phi2) * sinLambda * sinLambda
    val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    return EARTH_RADIUS_M * c
}

fun proximityRadiusMeters(clientAccuracy: Double, carAccuracy: Double): Double {
    return hypot(
        clientAccuracy.coerceAtLeast(LOCATION_RADIUS_FLOOR_M),
        carAccuracy.coerceAtLeast(LOCATION_RADIUS_FLOOR_M),
    )
}

/**
 * Sharp means both GPS fixes report a proximity radius of at most 5 m,
 * so the distance can be shown without a leading `~`.
 */
fun isProximitySharp(clientAccuracy: Double, carAccuracy: Double): Boolean {
    return clientAccuracy <= LOCATION_RADIUS_FLOOR_M && carAccuracy <= LOCATION_RADIUS_FLOOR_M
}

fun roundedDistanceMeters(distanceMeters: Double): Int {
    val rounded = (round(distanceMeters / LOCATION_RADIUS_FLOOR_M) * LOCATION_RADIUS_FLOOR_M).toInt()
    return rounded.coerceAtLeast(LOCATION_RADIUS_FLOOR_M.toInt())
}

fun distanceLabel(client: Telemetry.Location, car: Telemetry.Location): String {
    val meters = roundedDistanceMeters(
        haversineMeters(client.lat, client.lon, car.lat, car.lon),
    )
    return if (isProximitySharp(client.accuracy, car.accuracy)) {
        "${meters}m"
    } else {
        "~${meters}m"
    }
}

fun distanceLine(client: Telemetry.Location?, car: Telemetry.Location?): String? {
    if (client == null || car == null) {
        return null
    }
    return "- distance: ${distanceLabel(client, car)}"
}
