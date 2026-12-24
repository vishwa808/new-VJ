package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.math.abs

data class ParsedLatLng(
    val latitude: Double,
    val longitude: Double,
    val source: String
)

object GoogleMapsLinkParser {

    private val ALLOWED_HOSTS = setOf(
        "maps.app.goo.gl",
        "goo.gl",
        "google.com",
        "www.google.com",
        "maps.google.com"
    )

    private val PIN_3D_4D_REGEX = Regex("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)")
    private val QUERY_PARAM_COORDS_REGEX = Regex("(?:[?&](?:q|query|ll|center|destination)=)(-?\\d+(?:\\.\\d+)?)[,%2C+\\s]+(-?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
    private val AT_COORDS_REGEX = Regex("@(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)")
    private val RAW_COORDS_REGEX = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*[,\\s]+\\s*(-?\\d+(?:\\.\\d+)?)\\s*$")

    fun isValidCoordinatePair(lat: Double, lng: Double): Boolean {
        if (!lat.isFinite() || !lng.isFinite()) return false
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return false
        // Reject Null Island (0.0, 0.0)
        if (abs(lat) < 0.0001 && abs(lng) < 0.0001) return false
        return true
    }

    fun isAllowedGoogleMapsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host !in ALLOWED_HOSTS) return false
        if (host == "goo.gl") {
            val path = uri.path.orEmpty()
            return path.startsWith("/maps")
        }
        return true
    }

    fun parseGoogleMapsUrlOrCoordinates(rawInput: String): ParsedLatLng? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null

        val decoded = runCatching { java.net.URLDecoder.decode(input, "UTF-8") }.getOrDefault(input)

        // 1. Prioritize exact place pin (!3d...!4d...) over @lat,lng viewport center
        PIN_3D_4D_REGEX.find(decoded)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lng = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && isValidCoordinatePair(lat, lng)) {
                return ParsedLatLng(lat, lng, "exact_3d_4d_pin")
            }
        }

        // 2. Query parameter coordinates (q=, query=, ll=, center=, destination=)
        QUERY_PARAM_COORDS_REGEX.find(decoded)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lng = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && isValidCoordinatePair(lat, lng)) {
                return ParsedLatLng(lat, lng, "query_param")
            }
        }

        // 3. @lat,lng viewport center
        AT_COORDS_REGEX.find(decoded)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lng = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && isValidCoordinatePair(lat, lng)) {
                return ParsedLatLng(lat, lng, "at_viewport")
            }
        }

        // 4. Plain "lat, lng" coordinate text
        RAW_COORDS_REGEX.find(decoded)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lng = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && isValidCoordinatePair(lat, lng)) {
                return ParsedLatLng(lat, lng, "raw_coordinates")
            }
        }

        return null
    }

    suspend fun resolveAndParseGoogleMapsInput(rawInput: String): Result<ParsedLatLng> = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Paste a Google Maps link or coordinates."))
        }

        parseGoogleMapsUrlOrCoordinates(trimmed)?.let {
            return@withContext Result.success(it)
        }

        if (!isAllowedGoogleMapsUrl(trimmed)) {
            return@withContext Result.failure(
                IllegalArgumentException("Unsupported link. Paste a Google Maps HTTPS link or 'lat, lng' coordinates.")
            )
        }

        // Safe HTTPS-only allowlisted short-link redirect resolution (max 4 hops)
        var currentUrl = trimmed
        repeat(4) {
            if (!isAllowedGoogleMapsUrl(currentUrl)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Redirect blocked: non-Google Maps domain.")
                )
            }
            val conn = (URL(currentUrl).openConnection() as? HttpURLConnection)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open connection."))
            try {
                conn.instanceFollowRedirects = false
                conn.requestMethod = "HEAD"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.connect()
                val code = conn.responseCode
                val location = conn.getHeaderField("Location").orEmpty().trim()
                if (code in 300..399 && location.isNotEmpty()) {
                    val resolved = URI(currentUrl).resolve(location).toString()
                    parseGoogleMapsUrlOrCoordinates(resolved)?.let {
                        return@withContext Result.success(it)
                    }
                    currentUrl = resolved
                } else {
                    val finalUrl = conn.url?.toString().orEmpty()
                    parseGoogleMapsUrlOrCoordinates(finalUrl)?.let {
                        return@withContext Result.success(it)
                    }
                    return@withContext Result.failure(
                        IllegalArgumentException("Could not find coordinates in link. Use 'Use Current Location' or paste 'lat, lng'.")
                    )
                }
            } catch (e: Exception) {
                return@withContext Result.failure(
                    IllegalStateException("Unable to resolve short link offline. Paste 'lat, lng' or use 'Use Current Location'.", e)
                )
            } finally {
                conn.disconnect()
            }
        }

        Result.failure(
            IllegalArgumentException("Too many redirects. Paste 'lat, lng' coordinates directly.")
        )
    }

    fun buildGoogleMapsPinUri(lat: Double, lng: Double, label: String = "Shop"): String {
        val encoded = Uri.encode(label.ifBlank { "Shop" })
        return "geo:$lat,$lng?q=$lat,$lng($encoded)"
    }

    fun buildGoogleMapsBrowserUrl(lat: Double, lng: Double): String {
        return "https://www.google.com/maps/search/?api=1&query=$lat,$lng"
    }

    fun buildGoogleNavigationUri(lat: Double, lng: Double): String {
        return "google.navigation:q=$lat,$lng"
    }

    fun buildStreetViewUri(lat: Double, lng: Double): String {
        return "google.streetview:cbll=$lat,$lng"
    }

    fun launchGoogleMapsIntent(
        context: Context,
        primaryUriString: String,
        fallbackBrowserUrl: String
    ) {
        val primaryIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primaryUriString)).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedPrimary = runCatching {
            context.startActivity(primaryIntent)
            true
        }.getOrDefault(false)

        if (!launchedPrimary) {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackBrowserUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(browserIntent) }
        }
    }
}
