package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.model.ShopEntity
import com.example.data.service.DailyTravelSummary
import com.example.data.service.DistributionLocationTracker
import com.example.data.service.OpenStreetMapService
import com.example.data.service.OsmShopLocation
import com.example.ui.AgencyViewModel
import com.example.ui.components.AddShopDialog
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleSecondaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.LeafletOsmRouteMapView
import com.example.ui.theme.*
import com.example.util.AppSoundEffectManager
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopLocationAndTravelTrackerScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()

    val osmService = remember { OpenStreetMapService(context) }
    val locationTracker = remember(context) { DistributionLocationTracker(context) }
    val locationState by locationTracker.state.collectAsStateWithLifecycle()

    var selectedShop by remember { mutableStateOf<ShopEntity?>(shops.firstOrNull()) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchingGroundedLocation by remember { mutableStateOf(false) }
    var groundedLocation by remember { mutableStateOf<OsmShopLocation?>(null) }

    var isTrackingRequested by remember { mutableStateOf(true) }
    var travelSummary by remember { mutableStateOf<DailyTravelSummary?>(null) }
    var isOptimizingRoute by remember { mutableStateOf(false) }

    var showAddShopDialog by remember { mutableStateOf(false) }
    val visitedShopIds = remember { mutableStateListOf<String>() }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (granted && isTrackingRequested) {
            locationTracker.startTracking()
        } else {
            locationTracker.refreshPermissionState()
        }
    }

    // Lifecycle-safe balanced-power location updates (stops cleanly on pause/exit to save battery)
    DisposableEffect(locationTracker, isTrackingRequested) {
        if (isTrackingRequested && locationTracker.refreshPermissionState()) {
            locationTracker.startTracking()
        } else if (!isTrackingRequested) {
            locationTracker.stopTracking()
        }
        onDispose {
            locationTracker.stopTracking()
        }
    }

    // Initial Nominatim / GPS lookup when shop changes or on start
    LaunchedEffect(selectedShop) {
        selectedShop?.let { shop ->
            isSearchingGroundedLocation = true
            groundedLocation = osmService.findShopLocation(shop)
            isSearchingGroundedLocation = false
        }
    }

    // Load initial travel route with balanced-power coordinates when available
    LaunchedEffect(shops, locationState.lastLatitude, locationState.lastLongitude) {
        if (selectedShop == null) {
            selectedShop = shops.firstOrNull()
        }
        if (shops.isNotEmpty()) {
            travelSummary = osmService.optimizeDailyTravelRoute(
                currentLat = locationState.lastLatitude,
                currentLng = locationState.lastLongitude,
                shops = shops,
                routeName = currentUser.route
            )
        }
    }

    val filteredShops = remember(searchQuery, shops) {
        if (searchQuery.isBlank()) shops else shops.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                    it.address.contains(searchQuery, ignoreCase = true) ||
                    it.route.contains(searchQuery, ignoreCase = true)
        }
    }

    val totalStops = travelSummary?.optimizedStops?.size ?: shops.size
    val completedStops = visitedShopIds.size
    val progressRatio = if (totalStops > 0) (completedStops.toFloat() / totalStops).coerceIn(0f, 1f) else 0f
    val progressPercent = (progressRatio * 100).toInt()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("shop_location_travel_tracker_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Screen Title Header & Actions
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.LocationOn,
                            containerColor = SoftSage,
                            iconTint = ForestGreen
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Route & Live Map",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Beat: ${currentUser.route}",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    // Balanced Power Live Tracking toggle chip (48dp accessible touch target)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (locationState.isTracking) SoftSage else SegmentedTrack,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                AppSoundEffectManager.playClick()
                                if (locationState.isTracking) {
                                    isTrackingRequested = false
                                    locationTracker.stopTracking()
                                } else {
                                    isTrackingRequested = true
                                    if (locationTracker.refreshPermissionState()) {
                                        locationTracker.startTracking()
                                    } else {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.ACCESS_FINE_LOCATION
                                            )
                                        )
                                    }
                                }
                            }
                            .testTag("balanced_location_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(if (locationState.isTracking) ForestGreen else SecondaryMuted, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (locationState.isTracking) "LIVE" else "PAUSED",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = if (locationState.isTracking) ForestGreen else SecondaryMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Balanced Power Accuracy Telemetry Banner
                Surface(
                    color = if (locationState.isTracking) SoftSage.copy(alpha = 0.7f) else WarmOffWhite,
                    border = BorderStroke(
                        1.dp,
                        if (locationState.isTracking) ForestGreen.copy(alpha = 0.28f) else HairlineBorder
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("balanced_power_telemetry_banner")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.BatterySaver,
                                    contentDescription = "Balanced Power Location Mode",
                                    tint = if (locationState.isTracking) ForestGreen else SecondaryMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Mode: ${locationState.accuracyModeLabel}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk
                                )
                            }
                            Text(
                                text = "${locationState.updateIntervalMs / 1000}s • ${locationState.minUpdateDistanceMeters.toInt()}m",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = SecondaryMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (locationState.lastLatitude != null && locationState.lastLongitude != null) {
                                    val acc = locationState.lastAccuracyMeters?.toInt()?.let { " (±${it}m)" } ?: ""
                                    "Live: ${String.format(Locale.US, "%.4f, %.4f", locationState.lastLatitude, locationState.lastLongitude)}$acc"
                                } else {
                                    locationState.statusMessage
                                },
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                modifier = Modifier.weight(1f)
                            )
                            if (locationState.trackedDistanceKm > 0.0) {
                                Text(
                                    text = "${String.format(Locale.getDefault(), "%.2f", locationState.trackedDistanceKm)} km (${locationState.waypointCount} pts)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForestGreen
                                )
                            } else if (!locationState.hasLocationPermission) {
                                TextButton(
                                    onClick = {
                                        isTrackingRequested = true
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.ACCESS_FINE_LOCATION
                                            )
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("grant_balanced_location_btn")
                                ) {
                                    Text("Enable", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Action buttons row: Add New Shop & Open Route in OpenStreetMap
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppleSecondaryButton(
                        text = "Add Shop",
                        leadingIcon = Icons.Outlined.Add,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showAddShopDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_shop_from_tracker_btn")
                    )

                    ApplePrimaryButton(
                        text = "Navigate",
                        leadingIcon = Icons.Outlined.Navigation,
                        onClick = {
                            AppSoundEffectManager.playMapPin()
                            val currentStops = travelSummary?.optimizedStops ?: emptyList()
                            val nextStop = currentStops.firstOrNull { !visitedShopIds.contains(it.shopId) }
                                ?: currentStops.firstOrNull()
                            if (nextStop != null) {
                                osmService.openExternalOsmDirections(
                                    originLat = locationState.lastLatitude ?: OpenStreetMapService.DEFAULT_DEPOT_LAT,
                                    originLng = locationState.lastLongitude ?: OpenStreetMapService.DEFAULT_DEPOT_LNG,
                                    destLat = nextStop.lat,
                                    destLng = nextStop.lng
                                )
                            } else {
                                osmService.openExternalOsmLocation(
                                    lat = locationState.lastLatitude ?: OpenStreetMapService.DEFAULT_DEPOT_LAT,
                                    lng = locationState.lastLongitude ?: OpenStreetMapService.DEFAULT_DEPOT_LNG,
                                    label = "Central Depot"
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_full_route_maps_btn")
                    )
                }
            }
        }

        // 2. Productivity Monitoring Card
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("productivity_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppleIconBadge(
                            icon = Icons.Outlined.Speed,
                            badgeSize = 32.dp,
                            iconSize = 18.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Delivery Progress",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                    }

                    AppleStatusPill(
                        text = "$progressPercent% DONE",
                        containerColor = if (progressPercent >= 80) SoftSage else AlertAmberBg,
                        contentColor = if (progressPercent >= 80) ForestGreen else AlertAmber
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                LinearProgressIndicator(
                    progress = { progressRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = ForestGreen,
                    trackColor = SegmentedTrack,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$completedStops of $totalStops Shops Visited",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted
                    )
                    Text(
                        text = "${totalStops - completedStops} Remaining",
                        fontSize = 12.sp,
                        color = if (totalStops - completedStops == 0) ForestGreen else AlertAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TravelStatBox(
                        title = "Distance",
                        value = "${travelSummary?.totalDistanceKm ?: "14.8"} km",
                        subtitle = "Depot to Beat",
                        icon = Icons.Outlined.Route,
                        iconColor = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                    TravelStatBox(
                        title = "Est. Transit",
                        value = "${travelSummary?.estimatedDurationMinutes ?: "45"} min",
                        subtitle = "Cold-chain",
                        icon = Icons.Outlined.Timer,
                        iconColor = AlertAmber,
                        modifier = Modifier.weight(1f)
                    )
                    TravelStatBox(
                        title = "Cold-Chain",
                        value = "Fresh 4°C",
                        subtitle = "Arokya SLA",
                        icon = Icons.Outlined.AcUnit,
                        iconColor = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Interactive Route Path Visualizer
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Route Timeline & Map",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Central Depot to Retail Stops",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            isOptimizingRoute = true
                            scope.launch {
                                travelSummary = osmService.optimizeDailyTravelRoute(
                                    currentLat = locationState.lastLatitude,
                                    currentLng = locationState.lastLongitude,
                                    shops = shops,
                                    routeName = currentUser.route
                                )
                                isOptimizingRoute = false
                                AppSoundEffectManager.playActionSuccess()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("optimize_route_btn")
                    ) {
                        if (isOptimizingRoute) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = PureWhite,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.AutoMirrored.Outlined.AltRoute, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Optimize", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Interactive Leaflet.js + OpenStreetMap Route Map
                LeafletOsmRouteMapView(
                    depotLat = OpenStreetMapService.DEFAULT_DEPOT_LAT,
                    depotLng = OpenStreetMapService.DEFAULT_DEPOT_LNG,
                    driverLat = locationState.lastLatitude,
                    driverLng = locationState.lastLongitude,
                    stops = travelSummary?.optimizedStops ?: emptyList(),
                    visitedShopIds = visitedShopIds.toSet()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Cold-chain advice note
                travelSummary?.let { summary ->
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.AcUnit, contentDescription = null, tint = AlertAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = summary.coldChainAdvice,
                                fontSize = 11.5.sp,
                                color = PrimaryInk,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // 4. Find Shop Location Section
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(
                        icon = Icons.Outlined.Place,
                        badgeSize = 32.dp,
                        iconSize = 18.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Find Shop on Map",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search shop by name or address...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted) },
                    singleLine = true,
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maps_shop_search_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Select Retail Shop",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = SecondaryMuted
                )
                Spacer(modifier = Modifier.height(6.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredShops, key = { it.id }) { shop ->
                        val isSelected = selectedShop?.id == shop.id
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedShop = shop
                            },
                            label = { Text(shop.name, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Grounded Location Details Card
                if (isSearchingGroundedLocation) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = ForestGreen)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Locating shop via OpenStreetMap...", fontSize = 12.sp, color = SecondaryMuted)
                        }
                    }
                } else {
                    groundedLocation?.let { loc ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = WarmOffWhite,
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = loc.shopName,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = PrimaryInk
                                        )
                                        Text(
                                            text = loc.verifiedAddress,
                                            fontSize = 12.sp,
                                            color = SecondaryMuted
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))
                                    AppleStatusPill(
                                        text = if (loc.isGeocodedViaNominatim) "Verified" else "OSM Pin",
                                        containerColor = SoftSage,
                                        contentColor = ForestGreen,
                                        icon = Icons.Outlined.Verified
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.PinDrop, contentDescription = null, tint = AlertAmber, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Landmark: ${loc.landmark}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PrimaryInk
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.LocalShipping, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Unloading: ${loc.unloadingNotes}",
                                        fontSize = 11.5.sp,
                                        color = SecondaryMuted
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Coordinates: ${String.format("%.4f", loc.latitude)}° N, ${String.format("%.4f", loc.longitude)}° E",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                ApplePrimaryButton(
                                    text = "Open Directions",
                                    leadingIcon = Icons.Outlined.Navigation,
                                    onClick = {
                                        AppSoundEffectManager.playMapPin()
                                        osmService.openExternalOsmDirections(
                                            originLat = locationState.lastLatitude ?: OpenStreetMapService.DEFAULT_DEPOT_LAT,
                                            originLng = locationState.lastLongitude ?: OpenStreetMapService.DEFAULT_DEPOT_LNG,
                                            destLat = loc.latitude,
                                            destLng = loc.longitude
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("launch_osm_maps_btn")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Delivery Route Waypoints & Visit Status Checklist
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Route Stops Checklist",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Tap badge to mark visited",
                    fontSize = 12.sp,
                    color = SecondaryMuted
                )
            }
        }

        val stops = travelSummary?.optimizedStops ?: emptyList()
        items(stops, key = { it.shopId }) { stop ->
            val isVisited = visitedShopIds.contains(stop.shopId)
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("route_stop_card_${stop.stopNumber}"),
                containerColor = if (isVisited) SoftSage.copy(alpha = 0.55f) else PureWhite,
                borderColor = if (isVisited) ForestGreen.copy(alpha = 0.4f) else HairlineBorder,
                contentPadding = 12.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            if (isVisited) {
                                visitedShopIds.remove(stop.shopId)
                            } else {
                                visitedShopIds.add(stop.shopId)
                                AppSoundEffectManager.playActionSuccess()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("toggle_visited_${stop.stopNumber}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(if (isVisited) ForestGreen else PrimaryInk, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isVisited) {
                                Icon(Icons.Outlined.Check, contentDescription = "Visited", tint = PureWhite, modifier = Modifier.size(18.dp))
                            } else {
                                Text(
                                    text = "${stop.stopNumber}",
                                    color = PureWhite,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stop.shopName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = PrimaryInk
                            )
                            if (isVisited) {
                                Spacer(modifier = Modifier.width(8.dp))
                                AppleStatusPill(
                                    text = "VISITED",
                                    containerColor = SoftSage,
                                    contentColor = ForestGreen
                                )
                            }
                        }
                        Text(
                            text = stop.address,
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                        Row(modifier = Modifier.padding(top = 3.dp)) {
                            Text(
                                text = "+${stop.distanceFromPrevKm} km",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "• ~${stop.estimatedMinutes} mins",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            AppSoundEffectManager.playMapPin()
                            osmService.openExternalOsmDirections(
                                originLat = locationState.lastLatitude ?: OpenStreetMapService.DEFAULT_DEPOT_LAT,
                                originLng = locationState.lastLongitude ?: OpenStreetMapService.DEFAULT_DEPOT_LNG,
                                destLat = stop.lat,
                                destLng = stop.lng
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("nav_stop_${stop.stopNumber}")
                    ) {
                        Icon(
                            Icons.Outlined.Directions,
                            contentDescription = "Navigate to ${stop.shopName}",
                            tint = ForestGreen
                        )
                    }
                }
            }
        }
    }

    AddShopDialog(
        isOpen = showAddShopDialog,
        initialRoute = currentUser.route,
        availableRoutes = shops.map { it.route }.distinct(),
        existingShops = shops,
        onDismiss = { showAddShopDialog = false },
        onShopRegistered = { name, owner, phone, address, route ->
            viewModel.registerNewShop(name, owner, phone, address, route)
            showAddShopDialog = false
            AppSoundEffectManager.playActionSuccess()
            scope.launch {
                travelSummary = osmService.optimizeDailyTravelRoute(
                    currentLat = locationState.lastLatitude,
                    currentLng = locationState.lastLongitude,
                    shops = viewModel.shops.value,
                    routeName = currentUser.route
                )
            }
        }
    )
}

@Composable
fun TravelStatBox(
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = value, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
            Text(text = title, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = SecondaryMuted)
        }
    }
}
