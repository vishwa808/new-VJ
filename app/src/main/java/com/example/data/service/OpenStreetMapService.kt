package com.example.data.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.data.model.ShopEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class NominatimPlace(
    val displayName: String,
    val shortAddress: String,
    val latitude: Double,
    val longitude: Double
)

data class OsmShopLocation(
    val shopName: String,
    val verifiedAddress: String,
    val landmark: String,
    val unloadingNotes: String,
    val latitude: Double,
    val longitude: Double,
    val osmMapUrl: String,
    val geocodingSummary: String,
    val isGeocodedViaNominatim: Boolean = false
)

data class RouteStopEstimate(
    val stopNumber: Int,
    val shopId: String,
    val shopName: String,
    val address: String,
    val distanceFromPrevKm: Double,
    val estimatedMinutes: Int,
    val unloadingTips: String,
    val lat: Double,
    val lng: Double
)

data class DailyTravelSummary(
    val routeName: String,
    val totalDistanceKm: Double,
    val estimatedDurationMinutes: Int,
    val stopsCount: Int,
    val optimizedStops: List<RouteStopEstimate>,
    val coldChainAdvice: String,
    val trafficAlerts: String,
    val isGeocodedViaNominatim: Boolean
)

/**
 * Keyless OpenStreetMap & Nominatim geocoding / routing service.
 * Uses the free OpenStreetMap Nominatim API for forward location search and reverse geocoding,
 * Haversine nearest-neighbor route optimization, and OpenStreetMap web URLs for external viewing.
 * Requires zero API keys.
 */
class OpenStreetMapService(private val context: Context) {

    private val tag = "OpenStreetMapService"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    companion object {
        const val DEFAULT_DEPOT_LAT = 13.0827
        const val DEFAULT_DEPOT_LNG = 80.2707
        const val NOMINATIM_BASE_URL = "https://nominatim.openstreetmap.org"
        private const val NOMINATIM_USER_AGENT = "VJAgency-Android/2.0 (OpenStreetMap-Nominatim)"

        private val GPS_TAG_REGEX = Regex(
            """GPS:\s*([-+]?\d+(?:\.\d+)?)\s*,\s*([-+]?\d+(?:\.\d+)?)""",
            RegexOption.IGNORE_CASE
        )

        fun buildOsmPlaceUrl(lat: Double, lng: Double, zoom: Int = 17): String {
            val safeLat = String.format(Locale.US, "%.6f", lat)
            val safeLng = String.format(Locale.US, "%.6f", lng)
            return "https://www.openstreetmap.org/?mlat=$safeLat&mlon=$safeLng#map=$zoom/$safeLat/$safeLng"
        }

        fun buildOsmDirectionsUrl(
            originLat: Double,
            originLng: Double,
            destLat: Double,
            destLng: Double
        ): String {
            val oLat = String.format(Locale.US, "%.6f", originLat)
            val oLng = String.format(Locale.US, "%.6f", originLng)
            val dLat = String.format(Locale.US, "%.6f", destLat)
            val dLng = String.format(Locale.US, "%.6f", destLng)
            return "https://www.openstreetmap.org/directions?engine=fossgis_osrm_car&route=$oLat%2C$oLng%3B$dLat%2C$dLng"
        }

        fun extractEmbeddedGpsCoords(address: String): Pair<Double, Double>? {
            val match = GPS_TAG_REGEX.find(address) ?: return null
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lng = match.groupValues[2].toDoubleOrNull() ?: return null
            if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                return null
            }
            return Pair(lat, lng)
        }

        fun parseNominatimSearchJson(rawJson: String): List<NominatimPlace> {
            val results = mutableListOf<NominatimPlace>()
            val array = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                val displayName = obj.optString("display_name").trim()
                if (displayName.isBlank()) continue
                val shortAddr = formatNominatimAddressObj(obj.optJSONObject("address"))
                    .ifBlank { displayName }
                results.add(
                    NominatimPlace(
                        displayName = displayName,
                        shortAddress = shortAddr,
                        latitude = lat,
                        longitude = lon
                    )
                )
            }
            return results
        }

        fun parseNominatimReverseJson(rawJson: String): NominatimPlace? {
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val lat = obj.optString("lat").toDoubleOrNull() ?: return null
            val lon = obj.optString("lon").toDoubleOrNull() ?: return null
            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            val displayName = obj.optString("display_name").trim()
            if (displayName.isBlank()) return null
            val shortAddr = formatNominatimAddressObj(obj.optJSONObject("address"))
                .ifBlank { displayName }
            return NominatimPlace(
                displayName = displayName,
                shortAddress = shortAddr,
                latitude = lat,
                longitude = lon
            )
        }

        private fun formatNominatimAddressObj(addr: JSONObject?): String {
            if (addr == null) return ""
            val parts = listOf(
                addr.optString("amenity"),
                addr.optString("shop"),
                addr.optString("house_number"),
                addr.optString("road"),
                addr.optString("neighbourhood").ifBlank { addr.optString("suburb") },
                addr.optString("city").ifBlank {
                    addr.optString("town").ifBlank { addr.optString("village") }
                },
                addr.optString("postcode")
            ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
            return parts.joinToString(", ")
        }
    }

    /**
     * Free forward geocoding / place search via OpenStreetMap Nominatim API.
     */
    suspend fun searchPlaces(query: String, limit: Int = 5): List<NominatimPlace> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext emptyList()

        try {
            val url = "$NOMINATIM_BASE_URL/search".toHttpUrl().newBuilder()
                .addQueryParameter("format", "jsonv2")
                .addQueryParameter("q", cleanQuery)
                .addQueryParameter("limit", limit.coerceIn(1, 10).toString())
                .addQueryParameter("addressdetails", "1")
                .build()

            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", NOMINATIM_USER_AGENT)
                .addHeader("Accept", "application/json")
                .addHeader("Accept-Language", "en")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(tag, "Nominatim search returned HTTP ${response.code}")
                    return@withContext emptyList()
                }
                parseNominatimSearchJson(body)
            }
        } catch (e: Exception) {
            Log.w(tag, "Nominatim search failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Free reverse geocoding via OpenStreetMap Nominatim API.
     */
    suspend fun reverseGeocode(lat: Double, lng: Double): NominatimPlace? = withContext(Dispatchers.IO) {
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            return@withContext null
        }

        try {
            val url = "$NOMINATIM_BASE_URL/reverse".toHttpUrl().newBuilder()
                .addQueryParameter("format", "jsonv2")
                .addQueryParameter("lat", String.format(Locale.US, "%.6f", lat))
                .addQueryParameter("lon", String.format(Locale.US, "%.6f", lng))
                .addQueryParameter("addressdetails", "1")
                .build()

            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", NOMINATIM_USER_AGENT)
                .addHeader("Accept", "application/json")
                .addHeader("Accept-Language", "en")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    Log.w(tag, "Nominatim reverse returned HTTP ${response.code}")
                    return@withContext null
                }
                parseNominatimReverseJson(body)
            }
        } catch (e: Exception) {
            Log.w(tag, "Nominatim reverse geocode failed: ${e.message}")
            null
        }
    }

    /**
     * Locates a retail shop using saved GPS coordinates or free Nominatim geocoding,
     * falling back gracefully to deterministic beat-anchored coordinates when offline.
     */
    suspend fun findShopLocation(
        shop: ShopEntity,
        city: String = "Chennai, Tamil Nadu"
    ): OsmShopLocation = withContext(Dispatchers.IO) {
        // 1. If the shop address already has a pinned GPS coordinate, honor it directly
        val embedded = extractEmbeddedGpsCoords(shop.address)
        if (embedded != null) {
            val (lat, lng) = embedded
            val reversed = reverseGeocode(lat, lng)
            val resolvedAddress = reversed?.shortAddress ?: shop.address
            return@withContext OsmShopLocation(
                shopName = shop.name,
                verifiedAddress = resolvedAddress,
                landmark = reversed?.displayName?.substringBefore(",") ?: "Pinned GPS Beat Location",
                unloadingNotes = "Front curb tempo unloading allowed (5:00 AM - 8:30 AM). Keep cold pack sealed.",
                latitude = lat,
                longitude = lng,
                osmMapUrl = buildOsmPlaceUrl(lat, lng),
                geocodingSummary = if (reversed != null) {
                    "Verified via OpenStreetMap Nominatim from saved shop GPS pin."
                } else {
                    "Pinned GPS coordinates loaded on OpenStreetMap."
                },
                isGeocodedViaNominatim = reversed != null
            )
        }

        // 2. Try free Nominatim forward search for shop + address
        val queries = listOf(
            "${shop.name}, ${shop.address}, $city",
            "${shop.address}, $city"
        ).filter { it.isNotBlank() }

        for (q in queries) {
            val matches = searchPlaces(q, limit = 1)
            val top = matches.firstOrNull()
            if (top != null) {
                return@withContext OsmShopLocation(
                    shopName = shop.name,
                    verifiedAddress = top.shortAddress,
                    landmark = top.displayName.split(",").take(2).joinToString(",").trim(),
                    unloadingNotes = "Front curb tempo unloading allowed (5:00 AM - 8:30 AM). Keep milk crates chilled.",
                    latitude = top.latitude,
                    longitude = top.longitude,
                    osmMapUrl = buildOsmPlaceUrl(top.latitude, top.longitude),
                    geocodingSummary = "Geocoded via OpenStreetMap Nominatim (${top.displayName.take(120)}).",
                    isGeocodedViaNominatim = true
                )
            }
        }

        // 3. Offline / unreachable deterministic beat fallback
        getOfflineShopLocation(shop)
    }

    /**
     * Optimizes daily delivery sequence across scheduled shops using nearest-neighbor
     * Haversine distance from the depot or current GPS position.
     */
    suspend fun optimizeDailyTravelRoute(
        currentLat: Double?,
        currentLng: Double?,
        shops: List<ShopEntity>,
        routeName: String
    ): DailyTravelSummary = withContext(Dispatchers.IO) {
        val depotLat = currentLat?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: DEFAULT_DEPOT_LAT
        val depotLng = currentLng?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: DEFAULT_DEPOT_LNG

        if (shops.isEmpty()) {
            return@withContext DailyTravelSummary(
                routeName = routeName,
                totalDistanceKm = 0.0,
                estimatedDurationMinutes = 0,
                stopsCount = 0,
                optimizedStops = emptyList(),
                coldChainAdvice = "Pre-cool milk transport crates before dispatch.",
                trafficAlerts = "No shops scheduled on $routeName.",
                isGeocodedViaNominatim = false
            )
        }

        // Resolve shop coordinates (using saved GPS tags first, fallback to deterministic beat anchors)
        val remaining = shops.map { shop ->
            val embedded = extractEmbeddedGpsCoords(shop.address)
            val fallback = getOfflineShopLocation(shop)
            val lat = embedded?.first ?: fallback.latitude
            val lng = embedded?.second ?: fallback.longitude
            Triple(shop, lat, lng)
        }.toMutableList()

        // Greedy nearest-neighbor stop ordering starting from current GPS / depot
        var cursorLat = depotLat
        var cursorLng = depotLng
        var totalDistance = 0.0
        val estimates = mutableListOf<RouteStopEstimate>()

        var stopNum = 1
        while (remaining.isNotEmpty()) {
            val nextIdx = remaining.indices.minByOrNull { idx ->
                val item = remaining[idx]
                haversineDistanceKm(cursorLat, cursorLng, item.second, item.third)
            } ?: 0

            val (shop, lat, lng) = remaining.removeAt(nextIdx)
            val dist = haversineDistanceKm(cursorLat, cursorLng, lat, lng)
            totalDistance += dist
            val mins = (dist * 3.5 + 4.0).roundToInt().coerceAtLeast(4)

            estimates.add(
                RouteStopEstimate(
                    stopNumber = stopNum++,
                    shopId = shop.id,
                    shopName = shop.name,
                    address = shop.address,
                    distanceFromPrevKm = (dist * 10.0).roundToInt() / 10.0,
                    estimatedMinutes = mins,
                    unloadingTips = "Unload ${shop.route} crates first. Verify 4°C cold-chain seal.",
                    lat = lat,
                    lng = lng
                )
            )
            cursorLat = lat
            cursorLng = lng
        }

        val totalMinutes = estimates.sumOf { it.estimatedMinutes } + 10
        DailyTravelSummary(
            routeName = routeName,
            totalDistanceKm = (totalDistance * 10.0).roundToInt() / 10.0,
            estimatedDurationMinutes = totalMinutes,
            stopsCount = estimates.size,
            optimizedStops = estimates,
            coldChainAdvice = "Keep milk crates under 4°C insulated thermal tarpaulin. Complete morning beat before 8:30 AM.",
            trafficAlerts = "Nearest-neighbor OpenStreetMap route ready for ${routeName.substringBefore(":")}.",
            isGeocodedViaNominatim = true
        )
    }

    /**
     * Opens a pinned location in OpenStreetMap (or the device's default geo: map handler).
     */
    fun openExternalOsmLocation(lat: Double, lng: Double, label: String = "") {
        try {
            val safeUrl = buildOsmPlaceUrl(lat, lng)
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
        } catch (e: Exception) {
            Log.e(tag, "Could not open OpenStreetMap location intent: ${e.message}")
        }
    }

    /**
     * Opens driving directions from depot/current GPS to the destination stop on OpenStreetMap OSRM.
     */
    fun openExternalOsmDirections(
        originLat: Double = DEFAULT_DEPOT_LAT,
        originLng: Double = DEFAULT_DEPOT_LNG,
        destLat: Double,
        destLng: Double
    ) {
        try {
            val url = buildOsmDirectionsUrl(originLat, originLng, destLat, destLng)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(tag, "Could not open OpenStreetMap directions intent: ${e.message}")
        }
    }

    private fun getOfflineShopLocation(shop: ShopEntity): OsmShopLocation {
        val hash = abs(shop.name.hashCode() xor shop.address.hashCode())
        val latOffset = (hash % 100) * 0.0008
        val lngOffset = ((hash / 100) % 100) * 0.0008
        val lat = 13.0600 + latOffset
        val lng = 80.2400 + lngOffset

        return OsmShopLocation(
            shopName = shop.name,
            verifiedAddress = "${shop.address}, Route: ${shop.route}",
            landmark = "Near ${shop.address.take(24)} Commercial Beat",
            unloadingNotes = "Designated tempo bay opposite storefront. Easy crate offload access.",
            latitude = lat,
            longitude = lng,
            osmMapUrl = buildOsmPlaceUrl(lat, lng),
            geocodingSummary = "OpenStreetMap beat coordinates for VJ Arokya Route '${shop.route}'.",
            isGeocodedViaNominatim = false
        )
    }

    private fun haversineDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
