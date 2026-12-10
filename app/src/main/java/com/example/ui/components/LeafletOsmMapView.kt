package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.service.NominatimPlace
import com.example.data.service.OpenStreetMapService
import com.example.data.service.RouteStopEstimate
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

private const val LEAFLET_CSS_URL = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"
private const val LEAFLET_JS_URL = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"
private const val OSM_TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

private fun isRobolectricRuntime(): Boolean {
    return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
}

/**
 * Generates self-contained Leaflet.js + OpenStreetMap HTML for the retailer pin-picker map.
 * Properly imports Leaflet CSS & JS and uses DOM text nodes for popups to prevent HTML injection.
 */
internal fun buildLeafletPinPickerHtml(
    initialLat: Double,
    initialLng: Double,
    hasInitialPin: Boolean,
    shopLabel: String
): String {
    val safeLat = if (initialLat.isFinite() && initialLat in -90.0..90.0) initialLat else OpenStreetMapService.DEFAULT_DEPOT_LAT
    val safeLng = if (initialLng.isFinite() && initialLng in -180.0..180.0) initialLng else OpenStreetMapService.DEFAULT_DEPOT_LNG
    val zoom = if (hasInitialPin) 17 else 13
    val quotedLabel = JSONObject.quote(shopLabel.ifBlank { "New Retailer Shop" })

    return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <link rel="stylesheet" href="$LEAFLET_CSS_URL" crossorigin="" />
  <style>
    html, body, #map {
      margin: 0;
      padding: 0;
      width: 100%;
      height: 100%;
      background: #E8F1EE;
      font-family: sans-serif;
    }
    .leaflet-control-attribution {
      font-size: 9px !important;
      background: rgba(255, 255, 255, 0.85) !important;
    }
  </style>
</head>
<body>
  <div id="map"></div>
  <script src="$LEAFLET_JS_URL" crossorigin=""></script>
  <script>
    (function() {
      var map = L.map('map', { zoomControl: true }).setView([$safeLat, $safeLng], $zoom);
      L.tileLayer('$OSM_TILE_URL', {
        maxZoom: 19,
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
      }).addTo(map);

      var marker = null;
      function makePopupNode(text) {
        var el = document.createElement('span');
        el.textContent = text;
        return el;
      }

      window.setPinnedLocation = function(lat, lng, label, animate) {
        if (!isFinite(lat) || !isFinite(lng)) return;
        var text = (label && label.length > 0) ? label : 'New Retailer Shop';
        if (marker) {
          marker.setLatLng([lat, lng]);
          marker.setPopupContent(makePopupNode(text));
        } else {
          marker = L.marker([lat, lng], { draggable: true }).addTo(map);
          marker.bindPopup(makePopupNode(text));
          marker.on('dragend', function(ev) {
            var pos = ev.target.getLatLng();
            if (window.OsmPinBridge && window.OsmPinBridge.onMapTapped) {
              window.OsmPinBridge.onMapTapped(pos.lat, pos.lng);
            }
          });
        }
        if (animate) {
          map.setView([lat, lng], Math.max(map.getZoom(), 16), { animate: true });
        }
      };

      if (${if (hasInitialPin) "true" else "false"}) {
        window.setPinnedLocation($safeLat, $safeLng, $quotedLabel, false);
      }

      map.on('click', function(e) {
        var lat = e.latlng.lat;
        var lng = e.latlng.lng;
        window.setPinnedLocation(lat, lng, $quotedLabel, false);
        if (window.OsmPinBridge && window.OsmPinBridge.onMapTapped) {
          window.OsmPinBridge.onMapTapped(lat, lng);
        }
      });
    })();
  </script>
</body>
</html>
    """.trimIndent()
}

/**
 * Generates self-contained Leaflet.js + OpenStreetMap HTML for the multi-stop delivery route map.
 * Properly imports Leaflet CSS & JS and builds marker popups using safe DOM text nodes.
 */
internal fun buildLeafletRouteMapHtml(
    depotLat: Double,
    depotLng: Double,
    driverLat: Double?,
    driverLng: Double?,
    stops: List<RouteStopEstimate>,
    visitedShopIds: Set<String>
): String {
    val safeDepotLat = if (depotLat.isFinite() && depotLat in -90.0..90.0) depotLat else OpenStreetMapService.DEFAULT_DEPOT_LAT
    val safeDepotLng = if (depotLng.isFinite() && depotLng in -180.0..180.0) depotLng else OpenStreetMapService.DEFAULT_DEPOT_LNG

    val stopsArray = JSONArray()
    stops.forEach { stop ->
        if (stop.lat.isFinite() && stop.lng.isFinite() && stop.lat in -90.0..90.0 && stop.lng in -180.0..180.0) {
            stopsArray.put(
                JSONObject().apply {
                    put("num", stop.stopNumber)
                    put("name", stop.shopName)
                    put("address", stop.address)
                    put("lat", stop.lat)
                    put("lng", stop.lng)
                    put("visited", visitedShopIds.contains(stop.shopId))
                }
            )
        }
    }

    val driverJson = if (driverLat != null && driverLng != null &&
        driverLat.isFinite() && driverLng.isFinite() &&
        driverLat in -90.0..90.0 && driverLng in -180.0..180.0
    ) {
        JSONObject().apply {
            put("lat", driverLat)
            put("lng", driverLng)
        }.toString()
    } else {
        "null"
    }

    return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <link rel="stylesheet" href="$LEAFLET_CSS_URL" crossorigin="" />
  <style>
    html, body, #routeMap {
      margin: 0;
      padding: 0;
      width: 100%;
      height: 100%;
      background: #E8EEF5;
      font-family: sans-serif;
    }
    .stop-badge {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 24px;
      height: 24px;
      border-radius: 50%;
      color: #ffffff;
      font-weight: 700;
      font-size: 11px;
      border: 2px solid #ffffff;
      box-shadow: 0 1px 4px rgba(0, 0, 0, 0.35);
    }
    .leaflet-control-attribution {
      font-size: 9px !important;
      background: rgba(255, 255, 255, 0.85) !important;
    }
  </style>
</head>
<body>
  <div id="routeMap"></div>
  <script src="$LEAFLET_JS_URL" crossorigin=""></script>
  <script>
    (function() {
      var depot = [$safeDepotLat, $safeDepotLng];
      var stops = $stopsArray;
      var driver = $driverJson;

      var map = L.map('routeMap', { zoomControl: true }).setView(depot, 13);
      L.tileLayer('$OSM_TILE_URL', {
        maxZoom: 19,
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
      }).addTo(map);

      function popupEl(title, subtitle) {
        var box = document.createElement('div');
        var strong = document.createElement('strong');
        strong.textContent = title;
        box.appendChild(strong);
        if (subtitle) {
          box.appendChild(document.createElement('br'));
          var small = document.createElement('span');
          small.textContent = subtitle;
          box.appendChild(small);
        }
        return box;
      }

      var boundsPoints = [depot];
      var depotIcon = L.divIcon({
        className: '',
        html: '<div class="stop-badge" style="background:#D97706;">D</div>',
        iconSize: [24, 24],
        iconAnchor: [12, 12]
      });
      L.marker(depot, { icon: depotIcon }).addTo(map).bindPopup(popupEl('Central Depot', 'Dispatch Origin'));

      var lineCoords = [depot];
      for (var i = 0; i < stops.length; i++) {
        var s = stops[i];
        var pt = [s.lat, s.lng];
        lineCoords.push(pt);
        boundsPoints.push(pt);
        var bg = s.visited ? '#059669' : '#2563EB';
        var numInt = parseInt(s.num, 10) || (i + 1);
        var icon = L.divIcon({
          className: '',
          html: '<div class="stop-badge" style="background:' + bg + ';">' + numInt + '</div>',
          iconSize: [24, 24],
          iconAnchor: [12, 12]
        });
        L.marker(pt, { icon: icon }).addTo(map).bindPopup(popupEl(numInt + '. ' + s.name, s.address));
      }

      if (lineCoords.length > 1) {
        L.polyline(lineCoords, {
          color: '#1E3A8A',
          weight: 4,
          dashArray: '8, 6',
          opacity: 0.85
        }).addTo(map);
      }

      if (driver && isFinite(driver.lat) && isFinite(driver.lng)) {
        var dPt = [driver.lat, driver.lng];
        boundsPoints.push(dPt);
        L.circleMarker(dPt, {
          radius: 7,
          color: '#ffffff',
          weight: 2,
          fillColor: '#10B981',
          fillOpacity: 1.0
        }).addTo(map).bindPopup(popupEl('Your Live GPS', 'Delivery Vehicle'));
      }

      if (boundsPoints.length > 1) {
        map.fitBounds(boundsPoints, { padding: [24, 24], maxZoom: 16 });
      }
    })();
  </script>
</body>
</html>
    """.trimIndent()
}

private class OsmPinJsBridge(
    private val onTapped: (Double, Double) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onMapTapped(lat: Double, lng: Double) {
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) return
        mainHandler.post {
            onTapped(lat, lng)
        }
    }
}

private fun configureSafeLeafletWebView(webView: WebView) {
    webView.settings.apply {
        @SuppressLint("SetJavaScriptEnabled")
        javaScriptEnabled = true
        domStorageEnabled = true
        cacheMode = WebSettings.LOAD_DEFAULT
        allowFileAccess = false
        allowContentAccess = false
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        builtInZoomControls = false
        displayZoomControls = false
        userAgentString = "VJAgency-Android/2.0 (OpenStreetMap-Leaflet)"
    }
    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val uri = request?.url ?: return true
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme == "https") {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    view?.context?.startActivity(intent)
                }
            }
            return true
        }
    }
    webView.setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        false
    }
}

/**
 * Embedded Leaflet.js + OpenStreetMap pin picker card for registering a new retailer shop.
 * Includes free Nominatim place search, GPS auto-pinning, tap-to-pin, and keyless OpenStreetMap tiles.
 */
@Composable
fun RetailerOsmMapPinCard(
    pinnedCoords: Pair<Double, Double>?,
    shopLabel: String,
    isDetectingLocation: Boolean,
    onRequestCurrentLocation: () -> Unit,
    onMapLocationPinned: (lat: Double, lng: Double) -> Unit,
    onNominatimPlaceSelected: (place: NominatimPlace) -> Unit,
    onOpenExternalOsmMap: (lat: Double, lng: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val osmService = remember(context) { OpenStreetMapService(context) }

    var placeQuery by remember { mutableStateOf("") }
    var isSearchingNominatim by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<NominatimPlace>>(emptyList()) }
    var searchHint by remember { mutableStateOf<String?>(null) }

    val activeLat = pinnedCoords?.first ?: OpenStreetMapService.DEFAULT_DEPOT_LAT
    val activeLng = pinnedCoords?.second ?: OpenStreetMapService.DEFAULT_DEPOT_LNG

    fun runNominatimSearch() {
        val q = placeQuery.trim()
        if (q.length < 2) {
            searchHint = "Enter at least 2 characters to search via OpenStreetMap."
            return
        }
        isSearchingNominatim = true
        searchHint = null
        scope.launch {
            val found = osmService.searchPlaces(q, limit = 4)
            searchResults = found
            isSearchingNominatim = false
            if (found.isEmpty()) {
                searchHint = "No OpenStreetMap matches found for '$q'."
            }
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("retailer_osm_map_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = WarmOffWhite),
        border = BorderStroke(1.dp, if (pinnedCoords != null) ForestGreen.copy(alpha = 0.55f) else HairlineBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Map,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "OpenStreetMap Shop Location Pin",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AppleStatusPill(
                    text = if (pinnedCoords != null) "Pin Locked" else "Tap to Pin",
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                )
            }

            // Free Nominatim Place Search Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = placeQuery,
                    onValueChange = {
                        placeQuery = it
                        searchHint = null
                    },
                    placeholder = { Text("Search area or street (Nominatim)...", fontSize = 11.5.sp, color = SecondaryMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runNominatimSearch() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("osm_nominatim_search_input")
                )
                IconButton(
                    onClick = { runNominatimSearch() },
                    enabled = !isSearchingNominatim,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ForestGreen)
                        .testTag("osm_nominatim_search_btn")
                ) {
                    if (isSearchingNominatim) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PureWhite
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search OpenStreetMap location",
                            tint = PureWhite,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            searchHint?.let { hint ->
                Text(text = hint, fontSize = 11.sp, color = SecondaryMuted)
            }

            if (searchResults.isNotEmpty()) {
                Surface(
                    color = CardSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        searchResults.forEachIndexed { idx, place ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        searchResults = emptyList()
                                        placeQuery = place.shortAddress
                                        onNominatimPlaceSelected(place)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = ArokyaGreenAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = place.displayName,
                                    fontSize = 11.5.sp,
                                    color = PrimaryInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx < searchResults.lastIndex) {
                                HorizontalDivider(color = HairlineBorder)
                            }
                        }
                    }
                }
            }

            // Live Interactive Leaflet.js + OpenStreetMap Tile Map
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SoftSage)
            ) {
                val isWebViewReady = remember(context) {
                    !isRobolectricRuntime() && com.example.util.DeviceCompatibilityChecker.isWebViewAvailable(context)
                }
                if (isWebViewReady) {
                    LeafletPinPickerWebView(
                        activeLat = activeLat,
                        activeLng = activeLng,
                        hasPin = pinnedCoords != null,
                        shopLabel = shopLabel,
                        onMapLocationPinned = onMapLocationPinned
                    )
                } else {
                    InteractiveOsmTestCanvas(
                        baseLat = activeLat,
                        baseLng = activeLng,
                        hasPin = pinnedCoords != null,
                        onMapLocationPinned = onMapLocationPinned
                    )
                }

                // Bottom-left coordinate pill overlay
                Surface(
                    color = ForestGreen.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .testTag("retailer_map_coords_pill")
                ) {
                    Text(
                        text = pinnedCoords?.let {
                            String.format(Locale.US, "PIN: %.5f, %.5f", it.first, it.second)
                        } ?: "Tap map or Use Current Location",
                        color = PureWhite,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = stringResource(R.string.retailer_map_tap_hint),
                fontSize = 11.sp,
                color = SecondaryMuted
            )

            // Action Buttons: Use Current Location + Open in OpenStreetMap
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRequestCurrentLocation,
                    enabled = !isDetectingLocation,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_detect_current_location")
                ) {
                    if (isDetectingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = PureWhite
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Detecting GPS...", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = "Use Current GPS Location",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.retailer_map_use_current_location),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (pinnedCoords != null) {
                    OutlinedButton(
                        onClick = { onOpenExternalOsmMap(pinnedCoords.first, pinnedCoords.second) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_open_pin_osm_map")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "Open Pinned Shop on OpenStreetMap",
                            tint = ForestGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("OSM", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }
            }
        }
    }
}

@Composable
private fun LeafletPinPickerWebView(
    activeLat: Double,
    activeLng: Double,
    hasPin: Boolean,
    shopLabel: String,
    onMapLocationPinned: (lat: Double, lng: Double) -> Unit
) {
    val latestOnPinned by rememberUpdatedState(onMapLocationPinned)
    val initialHtml = remember {
        buildLeafletPinPickerHtml(
            initialLat = activeLat,
            initialLng = activeLng,
            hasInitialPin = hasPin,
            shopLabel = shopLabel
        )
    }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .testTag("retailer_leaflet_map_view"),
        factory = { ctx ->
            WebView(ctx).apply {
                configureSafeLeafletWebView(this)
                addJavascriptInterface(
                    OsmPinJsBridge { lat, lng -> latestOnPinned(lat, lng) },
                    "OsmPinBridge"
                )
                loadDataWithBaseURL(
                    "https://openstreetmap.local/",
                    initialHtml,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        },
        update = { webView ->
            if (hasPin) {
                val safeLabel = JSONObject.quote(shopLabel.ifBlank { "New Retailer Shop" })
                val js = String.format(
                    Locale.US,
                    "if(window.setPinnedLocation){window.setPinnedLocation(%.6f, %.6f, %s, true);}",
                    activeLat,
                    activeLng,
                    safeLabel
                )
                webView.evaluateJavascript(js, null)
            }
        }
    )
}

/**
 * Interactive Leaflet.js + OpenStreetMap route trail map for the Daily Travel Tracker screen.
 */
@Composable
fun LeafletOsmRouteMapView(
    depotLat: Double,
    depotLng: Double,
    driverLat: Double?,
    driverLng: Double?,
    stops: List<RouteStopEstimate>,
    visitedShopIds: Set<String>,
    modifier: Modifier = Modifier
) {
    val htmlKey = remember(depotLat, depotLng, driverLat, driverLng, stops, visitedShopIds) {
        buildLeafletRouteMapHtml(
            depotLat = depotLat,
            depotLng = depotLng,
            driverLat = driverLat,
            driverLng = driverLng,
            stops = stops,
            visitedShopIds = visitedShopIds
        )
    }

    val context = LocalContext.current
    val isWebViewReady = remember(context) {
        !isRobolectricRuntime() && com.example.util.DeviceCompatibilityChecker.isWebViewAvailable(context)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SoftSage)
            .testTag("osm_route_map_container")
    ) {
        if (isWebViewReady) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("osm_leaflet_route_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        configureSafeLeafletWebView(this)
                        tag = htmlKey
                        loadDataWithBaseURL(
                            "https://openstreetmap.local/",
                            htmlKey,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                },
                update = { webView ->
                    if (webView.tag != htmlKey) {
                        webView.tag = htmlKey
                        webView.loadDataWithBaseURL(
                            "https://openstreetmap.local/",
                            htmlKey,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                }
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (stops.isNotEmpty()) {
                    val points = mutableListOf<Offset>()
                    val startX = 40.dp.toPx()
                    val startY = size.height / 2f
                    points.add(Offset(startX, startY))
                    val spacing = (size.width - 80.dp.toPx()) / stops.size.coerceAtLeast(1)
                    stops.forEachIndexed { i, _ ->
                        val x = startX + (i + 1) * spacing
                        val y = if (i % 2 == 0) startY - 25.dp.toPx() else startY + 25.dp.toPx()
                        points.add(Offset(x, y))
                    }
                    val pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    for (i in 0 until points.size - 1) {
                        drawLine(
                            color = ForestGreen,
                            start = points[i],
                            end = points[i + 1],
                            strokeWidth = 4.dp.toPx(),
                            pathEffect = pathEffect
                        )
                    }
                    drawCircle(color = AlertAmber, radius = 12.dp.toPx(), center = points[0])
                    for (i in 1 until points.size) {
                        val isVisited = visitedShopIds.contains(stops[i - 1].shopId)
                        drawCircle(
                            color = if (isVisited) ForestGreen else Color(0xFF2563EB),
                            radius = 10.dp.toPx(),
                            center = points[i]
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveOsmTestCanvas(
    baseLat: Double,
    baseLng: Double,
    hasPin: Boolean,
    onMapLocationPinned: (lat: Double, lng: Double) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var normalizedPin by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(baseLat, baseLng) {
                detectTapGestures { tapOffset ->
                    if (size.width > 0 && size.height > 0) {
                        val nx = (tapOffset.x / size.width).coerceIn(0.05f, 0.95f)
                        val ny = (tapOffset.y / size.height).coerceIn(0.05f, 0.95f)
                        normalizedPin = Offset(nx, ny)
                        val deltaLng = (nx - 0.5f) * 0.008
                        val deltaLat = (0.5f - ny) * 0.008
                        onMapLocationPinned(baseLat + deltaLat, baseLng + deltaLng)
                    }
                }
            }
            .testTag("retailer_osm_map_interactive_canvas")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = SoftSage)
            val stepX = size.width / 6f
            val stepY = size.height / 4f
            for (i in 1..5) {
                drawLine(
                    color = HairlineBorder,
                    start = Offset(i * stepX, 0f),
                    end = Offset(i * stepX, size.height),
                    strokeWidth = if (i == 3) 6f else 2f
                )
            }
            for (j in 1..3) {
                drawLine(
                    color = HairlineBorder,
                    start = Offset(0f, j * stepY),
                    end = Offset(size.width, j * stepY),
                    strokeWidth = if (j == 2) 7f else 2f
                )
            }
        }

        if (boxSize.width > 0 && boxSize.height > 0) {
            val iconHalfPx = with(density) { 18.dp.toPx() }
            val pinX = (normalizedPin.x * boxSize.width - iconHalfPx).roundToInt()
            val pinY = (normalizedPin.y * boxSize.height - iconHalfPx * 1.7f).roundToInt()
            Icon(
                imageVector = Icons.Outlined.LocationOn,
                contentDescription = "Retailer Shop Pin",
                tint = if (hasPin) CrimsonError else ForestGreen,
                modifier = Modifier
                    .offset { IntOffset(pinX, pinY) }
                    .size(36.dp)
            )
        }
    }
}
