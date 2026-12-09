package com.example.data.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Snapshot of the worker's balanced-power location tracking state during dairy distribution runs.
 */
data class DistributionLocationState(
    val isTracking: Boolean = false,
    val priority: Int = DistributionLocationTracker.BALANCED_POWER_PRIORITY,
    val accuracyModeLabel: String = "Balanced Power (~100m)",
    val updateIntervalMs: Long = DistributionLocationTracker.UPDATE_INTERVAL_MS,
    val minUpdateDistanceMeters: Float = DistributionLocationTracker.MIN_DISPLACEMENT_METERS,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
    val lastAccuracyMeters: Float? = null,
    val lastUpdatedAtMs: Long? = null,
    val trackedDistanceKm: Double = 0.0,
    val waypointCount: Int = 0,
    val hasLocationPermission: Boolean = false,
    val statusMessage: String = "Balanced Power tracking standby"
)

/**
 * Battery-conscious location tracking service for delivery workers during route distribution.
 *
 * Uses [Priority.PRIORITY_BALANCED_POWER_ACCURACY] with a 30-second cadence, 50-meter minimum
 * displacement, and 60-second batching window so field phones rely primarily on Wi-Fi/cell
 * triangulation with opportunistic GPS rather than holding a continuous high-drain GPS lock.
 */
class DistributionLocationTracker(
    private val context: Context,
    private val fusedClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(context)
) {
    private val tag = "DistLocationTracker"

    private val _state = MutableStateFlow(
        DistributionLocationState(
            hasLocationPermission = hasLocationPermission(context)
        )
    )
    val state: StateFlow<DistributionLocationState> = _state.asStateFlow()

    private var activeCallback: LocationCallback? = null
    private var previousAcceptedLocation: Pair<Double, Double>? = null

    fun refreshPermissionState(): Boolean {
        val granted = hasLocationPermission(context)
        _state.update { it.copy(hasLocationPermission = granted) }
        return granted
    }

    /**
     * Starts foreground balanced-power location updates for the active delivery shift.
     * Safe to call repeatedly; ignores duplicate starts if already tracking.
     */
    @SuppressLint("MissingPermission")
    fun startTracking(): Boolean {
        if (!refreshPermissionState()) {
            _state.update {
                it.copy(
                    isTracking = false,
                    statusMessage = "Location permission required for balanced travel tracking"
                )
            }
            return false
        }
        if (activeCallback != null) {
            return true
        }

        val request = createBalancedTravelLocationRequest()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val latest = result.lastLocation ?: return
                onLocationFixReceived(latest)
            }
        }

        return try {
            activeCallback = callback
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            _state.update {
                it.copy(
                    isTracking = true,
                    priority = request.priority,
                    updateIntervalMs = request.intervalMillis,
                    minUpdateDistanceMeters = request.minUpdateDistanceMeters,
                    statusMessage = "Balanced Power active (${request.intervalMillis / 1000}s • ${request.minUpdateDistanceMeters.toInt()}m filter)"
                )
            }

            // Seed immediately from cached last location without triggering high-power GPS spin-up
            fusedClient.lastLocation.addOnSuccessListener { cached ->
                if (cached != null && _state.value.lastLatitude == null) {
                    onLocationFixReceived(cached)
                }
            }
            true
        } catch (se: SecurityException) {
            Log.w(tag, "Location permission revoked while starting balanced tracking: ${se.message}")
            activeCallback = null
            _state.update {
                it.copy(
                    isTracking = false,
                    hasLocationPermission = false,
                    statusMessage = "Location permission denied"
                )
            }
            false
        } catch (e: Exception) {
            Log.e(tag, "Failed to start balanced location tracking: ${e.message}", e)
            activeCallback = null
            _state.update {
                it.copy(
                    isTracking = false,
                    statusMessage = "Location service unavailable: ${e.message ?: "Error"}"
                )
            }
            false
        }
    }

    /**
     * Stops location updates immediately to preserve battery when worker pauses tracking or leaves screen.
     */
    fun stopTracking() {
        val callback = activeCallback
        activeCallback = null
        if (callback != null) {
            runCatching { fusedClient.removeLocationUpdates(callback) }
                .onFailure { Log.w(tag, "Error removing location updates: ${it.message}") }
        }
        _state.update {
            it.copy(
                isTracking = false,
                statusMessage = "Balanced Power tracking paused (battery saved)"
            )
        }
    }

    fun resetTrackedTrip() {
        previousAcceptedLocation = null
        _state.update {
            it.copy(
                trackedDistanceKm = 0.0,
                waypointCount = 0
            )
        }
    }

    internal fun onLocationFixReceived(location: Location) {
        val lat = location.latitude
        val lng = location.longitude
        val accuracy = if (location.hasAccuracy()) location.accuracy else null
        val timestamp = if (location.time > 0L) location.time else System.currentTimeMillis()

        val deltaKm = previousAcceptedLocation?.let { (prevLat, prevLng) ->
            computeFilteredTravelDeltaKm(prevLat, prevLng, lat, lng)
        } ?: 0.0

        val acceptedMove = previousAcceptedLocation == null || deltaKm > 0.0
        if (acceptedMove) {
            previousAcceptedLocation = lat to lng
        }

        _state.update { current ->
            current.copy(
                lastLatitude = lat,
                lastLongitude = lng,
                lastAccuracyMeters = accuracy,
                lastUpdatedAtMs = timestamp,
                trackedDistanceKm = current.trackedDistanceKm + deltaKm,
                waypointCount = if (acceptedMove) current.waypointCount + 1 else current.waypointCount,
                statusMessage = accuracy?.let {
                    "Balanced Power fix (±${it.toInt()}m)"
                } ?: "Balanced Power fix acquired"
            )
        }
    }

    companion object {
        const val BALANCED_POWER_PRIORITY: Int = Priority.PRIORITY_BALANCED_POWER_ACCURACY
        const val UPDATE_INTERVAL_MS: Long = 30_000L
        const val MIN_UPDATE_INTERVAL_MS: Long = 15_000L
        const val MAX_UPDATE_DELAY_MS: Long = 60_000L
        const val MIN_DISPLACEMENT_METERS: Float = 50f
        const val MIN_JITTER_THRESHOLD_METERS: Double = 15.0
        private const val EARTH_RADIUS_KM: Double = 6371.0

        /**
         * Creates the standardized balanced-power [LocationRequest] used across worker route tracking.
         * Uses [Priority.PRIORITY_BALANCED_POWER_ACCURACY] (~100m block-level accuracy), 30s cadence,
         * 60s batching, and 50m displacement throttling to prevent excessive battery drain.
         */
        fun createBalancedTravelLocationRequest(): LocationRequest {
            return LocationRequest.Builder(BALANCED_POWER_PRIORITY, UPDATE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
                .setMaxUpdateDelayMillis(MAX_UPDATE_DELAY_MS)
                .setMinUpdateDistanceMeters(MIN_DISPLACEMENT_METERS)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .setWaitForAccurateLocation(false)
                .build()
        }

        /**
         * Returns true if either coarse (sufficient for balanced power) or fine location is granted.
         */
        fun hasLocationPermission(context: Context): Boolean {
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            return coarse || fine
        }

        /**
         * Computes Haversine travel distance in kilometers between two coordinates, returning 0.0
         * when movement is below [MIN_JITTER_THRESHOLD_METERS] to suppress stationary drift.
         */
        fun computeFilteredTravelDeltaKm(
            startLat: Double,
            startLng: Double,
            endLat: Double,
            endLng: Double
        ): Double {
            val dLat = Math.toRadians(endLat - startLat)
            val dLng = Math.toRadians(endLng - startLng)
            val a = sin(dLat / 2.0).pow(2) +
                cos(Math.toRadians(startLat)) * cos(Math.toRadians(endLat)) *
                sin(dLng / 2.0).pow(2)
            val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
            val distanceKm = EARTH_RADIUS_KM * c
            return if (distanceKm * 1000.0 < MIN_JITTER_THRESHOLD_METERS) 0.0 else distanceKm
        }
    }
}
