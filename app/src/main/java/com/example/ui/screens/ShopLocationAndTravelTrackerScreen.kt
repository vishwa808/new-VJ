package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Streetview
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ShopEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AddShopDialog
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleStatusPill
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.util.AppSoundEffectManager
import com.example.util.CapturedGpsFix
import com.example.util.GoogleMapsLinkParser
import com.example.util.GpsFixSelector
import com.example.util.LocationCaptureHelper
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ShopLocationAndTravelTrackerScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allShops by viewModel.shops.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var currentGpsFix by remember { mutableStateOf<CapturedGpsFix?>(null) }
    var gpsStatusText by remember { mutableStateOf("Tap 'Lock GPS' to measure shop distances") }
    var isLockingGps by remember { mutableStateOf(false) }
    var showGpsDisabledDialog by remember { mutableStateOf(false) }
    var showAddShopDialog by remember { mutableStateOf(false) }

    fun triggerGpsLock() {
        if (!LocationCaptureHelper.hasFineLocationPermission(context)) {
            gpsStatusText = "Precise Location permission required for distance accuracy."
            return
        }
        if (!LocationCaptureHelper.isLocationEnabled(context)) {
            showGpsDisabledDialog = true
            return
        }
        isLockingGps = true
        gpsStatusText = "Locking GPS..."
        scope.launch {
            val res = LocationCaptureHelper.captureHighAccuracyLocation(
                context = context,
                timeoutMs = 20_000L,
                onProgress = { msg, fix ->
                    gpsStatusText = msg
                    if (fix != null) currentGpsFix = fix
                }
            )
            res.onSuccess { fix ->
                currentGpsFix = fix
                gpsStatusText = "GPS Locked: ±${fix.accuracyMeters.toInt()}m (${fix.tier.label})"
            }.onFailure { err ->
                if (err.message == "GPS_DISABLED") {
                    showGpsDisabledDialog = true
                } else {
                    gpsStatusText = err.message ?: "Unable to lock GPS."
                }
            }
            isLockingGps = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            triggerGpsLock()
        } else {
            gpsStatusText = "Precise Location permission not granted."
        }
    }

    val activeShops = remember(allShops, currentUser, activeAdmin, searchQuery) {
        val isRouteLocked = currentUser.role == UserRole.STAFF && activeAdmin == null
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        allShops.filter { shop ->
            val notArchived = !shop.status.equals("ARCHIVED", ignoreCase = true)
            val routeOk = !isRouteLocked || shop.route.trim().equals(currentUser.route.trim(), ignoreCase = true)
            val queryOk = q.isEmpty() ||
                shop.name.lowercase(Locale.getDefault()).contains(q) ||
                shop.address.lowercase(Locale.getDefault()).contains(q) ||
                shop.phone.contains(q)
            notArchived && routeOk && queryOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("route_shop_locations_screen")
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Route & Shop Locations",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = gpsStatusText,
                            fontSize = 11.5.sp,
                            color = SecondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { showAddShopDialog = true },
                        modifier = Modifier.testTag("btn_add_shop_from_locations")
                    ) {
                        Icon(Icons.Outlined.AddLocationAlt, contentDescription = "Add Shop", tint = ForestGreen)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search active shops...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (LocationCaptureHelper.hasFineLocationPermission(context)) {
                                triggerGpsLock()
                            } else {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        enabled = !isLockingGps,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isLockingGps) "..." else "Lock GPS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (activeShops.isEmpty()) {
                item {
                    AppleCard(modifier = Modifier.fillMaxWidth()) {
                        Text("No active shops match this route/search.", fontSize = 13.sp, color = SecondaryMuted)
                    }
                }
            } else {
                items(activeShops, key = { it.id }) { shop ->
                    val parsedCoords = remember(shop.address) {
                        GoogleMapsLinkParser.parseGoogleMapsUrlOrCoordinates(shop.address)
                    }
                    val distanceText = remember(parsedCoords, currentGpsFix) {
                        val fix = currentGpsFix
                        if (parsedCoords != null && fix != null) {
                            val meters = GpsFixSelector.distanceMeters(
                                fix.latitude,
                                fix.longitude,
                                parsedCoords.latitude,
                                parsedCoords.longitude
                            )
                            GpsFixSelector.formatDistance(meters)
                        } else null
                    }

                    AppleCard(modifier = Modifier.fillMaxWidth().testTag("shop_location_card_${shop.id}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shop.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${shop.route} • ${shop.phone}",
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                            AppleStatusPill(
                                text = if (parsedCoords != null) "Exact Pin" else "Needs Pin",
                                contentColor = if (parsedCoords != null) ForestGreen else AlertAmber,
                                containerColor = if (parsedCoords != null) SoftSage else AlertAmberBg
                            )
                        }

                        if (shop.address.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = shop.address,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (parsedCoords != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val coordsLabel = String.format(Locale.US, "%.5f, %.5f", parsedCoords.latitude, parsedCoords.longitude)
                            Text(
                                text = if (distanceText != null) "$coordsLabel • $distanceText away" else coordsLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = ForestGreen
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val targetLat = parsedCoords?.latitude
                            val targetLng = parsedCoords?.longitude
                            val queryFallback = android.net.Uri.encode("${shop.name} ${shop.address}".trim())

                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    if (targetLat != null && targetLng != null) {
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = GoogleMapsLinkParser.buildGoogleMapsPinUri(targetLat, targetLng, shop.name),
                                            fallbackBrowserUrl = GoogleMapsLinkParser.buildGoogleMapsBrowserUrl(targetLat, targetLng)
                                        )
                                    } else {
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = "geo:0,0?q=$queryFallback",
                                            fallbackBrowserUrl = "https://www.google.com/maps/search/?api=1&query=$queryFallback"
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Maps", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    if (targetLat != null && targetLng != null) {
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = GoogleMapsLinkParser.buildGoogleNavigationUri(targetLat, targetLng),
                                            fallbackBrowserUrl = "https://www.google.com/maps/dir/?api=1&destination=$targetLat,$targetLng"
                                        )
                                    } else {
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = "google.navigation:q=$queryFallback",
                                            fallbackBrowserUrl = "https://www.google.com/maps/dir/?api=1&destination=$queryFallback"
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Directions, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Navigate", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    if (targetLat != null && targetLng != null) {
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = GoogleMapsLinkParser.buildStreetViewUri(targetLat, targetLng),
                                            fallbackBrowserUrl = "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=$targetLat,$targetLng"
                                        )
                                    } else {
                                        Toast.makeText(context, "Pin coordinates required for Street View.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                enabled = targetLat != null && targetLng != null,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Streetview, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Street", fontSize = 11.sp)
                            }

                            IconButton(
                                onClick = {
                                    val textToCopy = if (targetLat != null && targetLng != null) {
                                        String.format(Locale.US, "%.6f, %.6f", targetLat, targetLng)
                                    } else {
                                        shop.address.ifBlank { shop.name }
                                    }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Shop Coordinates", textToCopy))
                                    Toast.makeText(context, "Copied: $textToCopy", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy Coords", modifier = Modifier.size(16.dp), tint = ForestGreen)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGpsDisabledDialog) {
        AlertDialog(
            onDismissRequest = { showGpsDisabledDialog = false },
            title = { Text("Turn On Device GPS", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("Enable GPS / Location Services to measure live distances to your route shops.") },
            confirmButton = {
                Button(
                    onClick = {
                        showGpsDisabledDialog = false
                        runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGpsDisabledDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddShopDialog) {
        AddShopDialog(
            isOpen = true,
            initialRoute = currentUser.route,
            availableRoutes = allShops.map { it.route }.distinct().ifEmpty { listOf(currentUser.route) },
            existingShops = allShops,
            onDismiss = { showAddShopDialog = false },
            onShopRegistered = { name, owner, phone, address, route ->
                viewModel.registerNewShop(name = name, ownerName = owner, phone = phone, address = address, route = route)
                showAddShopDialog = false
            }
        )
    }
}
