package com.rc.playgrounds.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.rc.playgrounds.telemetry.Telemetry
import com.rc.playgrounds.telemetry.locationFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Wraps [LocationManager] and location permission handling.
 * Call [attach] from Activity creation, then [requestPermission] to start updates.
 */
class LocationProvider(
    context: Context,
) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val readings = MutableStateFlow<Telemetry.Location?>(null)
    val location: StateFlow<Telemetry.Location?> = readings

    private var listening = false
    private var asked = false
    private var gpsFix: TimedFix? = null
    private var networkFix: TimedFix? = null
    private var permissionLauncher: ActivityResultLauncher<String>? = null

    private val listener = LocationListener { incoming -> apply(incoming) }
    private val expire = Runnable { publish() }

    fun attach(activity: ComponentActivity) {
        asked = false
        permissionLauncher = activity.registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) {
            syncPermission()
        }
    }

    fun requestPermission() {
        if (hasPermission()) {
            startIfPermitted()
            return
        }
        stop()
        clear()
        if (!asked) {
            asked = true
            permissionLauncher?.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun syncPermission() {
        if (hasPermission()) {
            startIfPermitted()
        } else {
            stop()
            clear()
        }
    }

    private fun startIfPermitted() {
        if (!hasPermission() || manager == null) {
            stop()
            clear()
            return
        }
        if (!listening) {
            start()
        }
        publishLastKnown()
    }

    private fun start() {
        val locationManager = manager ?: return
        listening = true
        request(locationManager, LocationManager.GPS_PROVIDER)
        request(locationManager, LocationManager.NETWORK_PROVIDER)
    }

    private fun request(locationManager: LocationManager, provider: String) {
        if (!locationManager.allProviders.contains(provider)) {
            return
        }
        if (!hasPermission()) {
            return
        }
        try {
            locationManager.requestLocationUpdates(
                provider,
                UPDATE_INTERVAL_MS,
                0f,
                listener,
                Looper.getMainLooper(),
            )
        } catch (_: SecurityException) {
            stop()
            clear()
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun publishLastKnown() {
        val locationManager = manager ?: return
        if (!hasPermission()) {
            return
        }
        try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let(::apply)
            locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let(::apply)
        } catch (_: SecurityException) {
            clear()
        }
    }

    private fun apply(incoming: Location) {
        val mapped = locationFix(
            lat = incoming.latitude,
            lon = incoming.longitude,
            accuracy = incoming.accuracy.toDouble(),
        ) ?: return
        if (!incoming.hasAccuracy()) {
            return
        }
        val timed = TimedFix(
            location = mapped,
            elapsedMs = incoming.elapsedRealtimeNanos / 1_000_000L,
        )
        when (incoming.provider) {
            LocationManager.GPS_PROVIDER -> gpsFix = timed
            else -> networkFix = timed
        }
        publish()
    }

    private fun publish() {
        handler.removeCallbacks(expire)
        val now = SystemClock.elapsedRealtime()
        val gps = gpsFix?.takeIf { now - it.elapsedMs <= FRESH_MS }
        val network = networkFix?.takeIf { now - it.elapsedMs <= FRESH_MS }
        gpsFix = gps
        networkFix = network
        readings.value = (gps ?: network)?.location
        val oldestFresh = listOfNotNull(gps, network).minOfOrNull { FRESH_MS - (now - it.elapsedMs) }
        if (oldestFresh != null && oldestFresh > 0L) {
            handler.postDelayed(expire, oldestFresh)
        }
    }

    private fun stop() {
        if (!listening) {
            return
        }
        listening = false
        handler.removeCallbacks(expire)
        manager?.removeUpdates(listener)
    }

    private fun clear() {
        gpsFix = null
        networkFix = null
        readings.value = null
    }

    private fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private data class TimedFix(
        val location: Telemetry.Location,
        val elapsedMs: Long,
    )

    private companion object {
        const val UPDATE_INTERVAL_MS = 1_000L
        const val FRESH_MS = 10_000L
    }
}
