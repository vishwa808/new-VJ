package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class GpsAccuracyTier(val label: String) {
    GOOD("Good GPS"),
    FAIR("Fair GPS — retry outdoors if needed"),
    WEAK("Weak GPS — move outdoors before saving")
}

data class CapturedGpsFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMs: Long,
    val provider: String = "gps"
) {
    val tier: GpsAccuracyTier
        get() = when {
            accuracyMeters <= 20f -> GpsAccuracyTier.GOOD
            accuracyMeters <= 50f -> GpsAccuracyTier.FAIR
            else -> GpsAccuracyTier.WEAK
        }
}

object GpsFixSelector {
    const val MAX_LAST_KNOWN_AGE_MS = 30_000L
    const val MAX_LAST_KNOWN_ACCURACY_M = 50f
    const val EARLY_STOP_ACCURACY_M = 15f

    fun isLastKnownFresh(
        fixTimeMs: Long,
        accuracyMeters: Float,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (fixTimeMs <= 0L || !accuracyMeters.isFinite()) return false
        val ageMs = nowMs - fixTimeMs
        if (ageMs < 0L || ageMs > MAX_LAST_KNOWN_AGE_MS) return false
        return accuracyMeters <= MAX_LAST_KNOWN_ACCURACY_M
    }

    fun pickBestFix(currentBest: CapturedGpsFix?, candidate: CapturedGpsFix): CapturedGpsFix? {
        if (!GoogleMapsLinkParser.isValidCoordinatePair(candidate.latitude, candidate.longitude)) {
            return currentBest
        }
        if (!candidate.accuracyMeters.isFinite() || candidate.accuracyMeters <= 0f) {
            return currentBest
        }
        if (currentBest == null) return candidate
        return if (candidate.accuracyMeters < currentBest.accuracyMeters) candidate else currentBest
    }

    fun shouldStopEarly(fix: CapturedGpsFix): Boolean {
        return fix.accuracyMeters in 0.1f..EARLY_STOP_ACCURACY_M &&
            GoogleMapsLinkParser.isValidCoordinatePair(fix.latitude, fix.longitude)
    }

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusM = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2.0)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusM * c
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.toInt()} m"
        } else {
            String.format(Locale.getDefault(), "%.1f km", meters / 1000.0)
        }
    }
}

object LocationCaptureHelper {

    fun hasFineLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasAnyLocationPermission(context: Context): Boolean =
        hasFineLocationPermission(context) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            runCatching {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }.getOrDefault(false)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun getQuickLastKnownIfFresh(context: Context): CapturedGpsFix? {
        if (!hasAnyLocationPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val loc = runCatching { client.lastLocation.await() }.getOrNull() ?: return null
        if (!GpsFixSelector.isLastKnownFresh(loc.time, loc.accuracy)) return null
        if (!GoogleMapsLinkParser.isValidCoordinatePair(loc.latitude, loc.longitude)) return null
        return CapturedGpsFix(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = loc.accuracy,
            timestampMs = loc.time,
            provider = loc.provider ?: "fused"
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun captureHighAccuracyLocation(
        context: Context,
        timeoutMs: Long = 20_000L,
        onProgress: (String, CapturedGpsFix?) -> Unit = { _, _ -> }
    ): Result<CapturedGpsFix> {
        if (!hasAnyLocationPermission(context)) {
            return Result.failure(SecurityException("PERMISSION_REQUIRED"))
        }
        if (!hasFineLocationPermission(context)) {
            return Result.failure(SecurityException("PRECISE_LOCATION_REQUIRED"))
        }
        if (!isLocationEnabled(context)) {
            return Result.failure(IllegalStateException("GPS_DISABLED"))
        }

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        var bestFix: CapturedGpsFix? = getQuickLastKnownIfFresh(context)
        if (bestFix != null && GpsFixSelector.shouldStopEarly(bestFix)) {
            return Result.success(bestFix)
        }

        onProgress("Locking GPS...", bestFix)

        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<CapturedGpsFix?> { cont ->
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                    .setMinUpdateIntervalMillis(500L)
                    .setMaxUpdateDelayMillis(1_500L)
                    .build()

                val callback = object : LocationCallback() {
                    override fun onLocationResult(locationResult: LocationResult) {
                        val loc: Location = locationResult.lastLocation ?: return
                        val candidate = CapturedGpsFix(
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            accuracyMeters = loc.accuracy,
                            timestampMs = loc.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                            provider = loc.provider ?: "gps"
                        )
                        bestFix = GpsFixSelector.pickBestFix(bestFix, candidate)
                        val current = bestFix
                        if (current != null) {
                            onProgress("Locking GPS... ±${current.accuracyMeters.toInt()}m", current)
                            if (GpsFixSelector.shouldStopEarly(current) && cont.isActive) {
                                fusedClient.removeLocationUpdates(this)
                                cont.resume(current)
                            }
                        }
                    }
                }

                fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
                cont.invokeOnCancellation {
                    fusedClient.removeLocationUpdates(callback)
                }
            }
        }

        val finalFix = result ?: bestFix
        return if (finalFix != null && GoogleMapsLinkParser.isValidCoordinatePair(finalFix.latitude, finalFix.longitude)) {
            Result.success(finalFix)
        } else {
            Result.failure(IllegalStateException("Unable to lock GPS signal. Move outdoors or paste a Google Maps link."))
        }
    }

    suspend fun reverseGeocodeAddress(context: Context, lat: Double, lng: Double): String? {
        if (!GoogleMapsLinkParser.isValidCoordinatePair(lat, lng)) return null
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(5_000L) {
                suspendCancellableCoroutine<String?> { cont ->
                    runCatching {
                        geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                val line = addresses.firstOrNull()?.getAddressLine(0)?.trim()
                                if (cont.isActive) cont.resume(line?.takeIf { it.isNotBlank() })
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()?.getAddressLine(0)?.trim()
                        ?.takeIf { it.isNotBlank() }
                }.getOrNull()
            }
        }
    }
}
