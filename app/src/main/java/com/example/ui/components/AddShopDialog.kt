package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.ShopEntity
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.GeminiBusinessAdvisorService
import com.example.util.GeminiShopSuggestion
import com.example.util.GoogleMapsLinkParser
import com.example.util.GpsAccuracyTier
import com.example.util.LocationCaptureHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddShopDialog(
    isOpen: Boolean,
    initialRoute: String,
    availableRoutes: List<String>,
    existingShops: List<ShopEntity>,
    onDismiss: () -> Unit,
    onShopRegistered: (name: String, ownerName: String, phone: String, address: String, route: String) -> Unit
) {
    if (!isOpen) return

    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var shopName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var route by remember { mutableStateOf(initialRoute.ifEmpty { "Route 1: Central Bazaar & Station Beat" }) }

    val context = LocalContext.current
    var isDetectingLocation by remember { mutableStateOf(false) }
    var locationStatusMessage by remember { mutableStateOf<String?>(null) }
    var locationCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var capturedAccuracyMeters by remember { mutableStateOf<Float?>(null) }
    var capturedAccuracyTier by remember { mutableStateOf<GpsAccuracyTier?>(null) }
    var showGpsDisabledDialog by remember { mutableStateOf(false) }
    var mapsLinkInput by remember { mutableStateOf("") }
    var isResolvingLink by remember { mutableStateOf(false) }
    var showManualCoords by remember { mutableStateOf(false) }
    var manualLatInput by remember { mutableStateOf("") }
    var manualLngInput by remember { mutableStateOf("") }
    var hasLocationPermission by remember {
        mutableStateOf(LocationCaptureHelper.hasAnyLocationPermission(context))
    }

    fun applyCapturedPin(
        lat: Double,
        lng: Double,
        sourcePrefix: String,
        accuracyMeters: Float? = null,
        tier: GpsAccuracyTier? = null,
        forceAddressUpdate: Boolean = false
    ) {
        if (!GoogleMapsLinkParser.isValidCoordinatePair(lat, lng)) {
            locationStatusMessage = "Rejected invalid coordinates ($lat, $lng)."
            isDetectingLocation = false
            return
        }
        locationCoords = Pair(lat, lng)
        manualLatInput = String.format(Locale.US, "%.6f", lat)
        manualLngInput = String.format(Locale.US, "%.6f", lng)
        capturedAccuracyMeters = accuracyMeters
        capturedAccuracyTier = tier
        val coordLabel = String.format(Locale.US, "%.5f, %.5f", lat, lng)
        locationStatusMessage = if (accuracyMeters != null) {
            "$sourcePrefix: $coordLabel (±${accuracyMeters.toInt()}m)"
        } else {
            "$sourcePrefix: $coordLabel"
        }

        if (address.isBlank() || forceAddressUpdate) {
            coroutineScope.launch {
                val detected = LocationCaptureHelper.reverseGeocodeAddress(context, lat, lng)
                if (!detected.isNullOrBlank() && (address.isBlank() || forceAddressUpdate)) {
                    address = detected
                }
            }
        }
    }

    fun performLocationDetection() {
        if (!LocationCaptureHelper.hasFineLocationPermission(context)) {
            locationStatusMessage = "Approximate location only. Please grant Precise Location for accurate shop pinning."
            return
        }
        if (!LocationCaptureHelper.isLocationEnabled(context)) {
            showGpsDisabledDialog = true
            locationStatusMessage = "Device GPS / Location Services are turned off."
            return
        }
        isDetectingLocation = true
        locationStatusMessage = "Locking GPS..."
        coroutineScope.launch {
            val res = LocationCaptureHelper.captureHighAccuracyLocation(
                context = context,
                timeoutMs = 20_000L,
                onProgress = { status, _ -> locationStatusMessage = status }
            )
            res.onSuccess { fix ->
                applyCapturedPin(
                    lat = fix.latitude,
                    lng = fix.longitude,
                    sourcePrefix = "GPS Pin",
                    accuracyMeters = fix.accuracyMeters,
                    tier = fix.tier
                )
                AppSoundEffectManager.playSuccess()
            }.onFailure { err ->
                when (err.message) {
                    "GPS_DISABLED" -> {
                        showGpsDisabledDialog = true
                        locationStatusMessage = "Device GPS is off. Enable Location Services."
                    }
                    "PRECISE_LOCATION_REQUIRED" -> {
                        locationStatusMessage = "Switch to Precise Location in permission settings for shop pin accuracy."
                    }
                    else -> {
                        locationStatusMessage = err.message ?: "GPS fix unavailable. Paste a Google Maps link or enter manually."
                    }
                }
            }
            isDetectingLocation = false
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = fineGranted || coarseGranted
        if (fineGranted) {
            performLocationDetection()
        } else if (coarseGranted) {
            locationStatusMessage = "Approximate location granted. Switch to Precise Location for shop pin accuracy."
        } else {
            locationStatusMessage = "Location permission denied. Paste a Google Maps link or enter address manually."
        }
    }

    // Gemini AI Assistant State
    var showAiAssistant by remember { mutableStateOf(false) }
    var aiRawNotes by remember { mutableStateOf("") }
    var isAiAnalyzing by remember { mutableStateOf(false) }
    var aiSuggestion by remember { mutableStateOf<GeminiShopSuggestion?>(null) }
    var aiErrorMessage by remember { mutableStateOf<String?>(null) }

    // Strict Validation & Duplicate Checking (blocks wrong inputs with clear inline fix prompts)
    val cleanPhone = phone.trim()
    val cleanName = shopName.trim()
    val cleanOwner = ownerName.trim()
    val cleanAddress = address.trim()
    val cleanRoute = route.trim()
    val validIndianMobileRegex = remember { Regex("^[6-9]\\d{9}$") }

    val phoneExisting = existingShops.find { it.phone.trim() == cleanPhone && cleanPhone.isNotBlank() }
    val nameExisting = existingShops.find {
        it.name.trim().equals(cleanName, ignoreCase = true) &&
            it.route.trim().equals(cleanRoute, ignoreCase = true) &&
            cleanName.isNotBlank()
    }

    val invalidCoordsWarning = locationCoords?.let { (lat, lng) ->
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            "Pinned GPS coordinates are out of valid geographic bounds. Re-pin location on the map."
        } else null
    }

    val inlineValidationError = when {
        cleanName.isNotBlank() && cleanName.length < 2 -> "Shop name must be at least 2 characters."
        cleanOwner.isNotBlank() && cleanOwner.length < 2 -> "Proprietor / contact name must be at least 2 characters."
        cleanPhone.isNotBlank() && cleanPhone.length != 10 -> "Phone number must be exactly 10 digits."
        cleanPhone.length == 10 && !validIndianMobileRegex.matches(cleanPhone) ->
            "Enter a valid 10-digit Indian mobile number starting with 6, 7, 8, or 9."
        phoneExisting != null -> "Phone number already registered for '${phoneExisting.name}'."
        nameExisting != null -> "Shop '$cleanName' is already registered on beat '$cleanRoute'."
        cleanRoute.isBlank() -> "Please assign a delivery beat route."
        invalidCoordsWarning != null -> invalidCoordsWarning
        else -> null
    }

    var submitAttempted by remember { mutableStateOf(false) }

    val missingRequiredPrompt = when {
        cleanName.length < 2 -> "Please enter a valid Shop Name (min 2 characters)."
        cleanOwner.length < 2 -> "Please enter the Proprietor / Contact Person name."
        !validIndianMobileRegex.matches(cleanPhone) -> "Please enter a valid 10-digit mobile number starting with 6–9."
        cleanAddress.length < 3 && locationCoords == null -> "Please enter a Shop Address or pin the shop on the map."
        cleanRoute.isBlank() -> "Please select or enter a delivery beat route."
        else -> null
    }

    val isFormValid = inlineValidationError == null && missingRequiredPrompt == null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(icon = Icons.Outlined.Store)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Add New Retailer Shop",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Customer Acquisition • Instant Beat Activation",
                        fontSize = 11.5.sp,
                        color = ForestGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Gemini AI Smart Assistant Accordion Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = SoftSage),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showAiAssistant = !showAiAssistant },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = ForestGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Smart Shop Assist",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = ForestGreen
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (showAiAssistant) "Hide" else "Expand",
                                    fontSize = 12.sp,
                                    color = ForestGreen,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = if (showAiAssistant) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = ForestGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (showAiAssistant) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Paste rough notes or spoken address to auto-fill details, detect route, and calculate milk demand:",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            OutlinedTextField(
                                value = aiRawNotes,
                                onValueChange = { aiRawNotes = it },
                                placeholder = {
                                    Text(
                                        "e.g., Sri Annapoorna bakery opp bus stand, owner Ramesh, 9840123456, needs 30 milk pouches daily",
                                        fontSize = 12.sp,
                                        color = SecondaryMuted
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = AgencyInputDefaults.inputColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_notes_input"),
                                maxLines = 3
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    isAiAnalyzing = true
                                    aiErrorMessage = null
                                    coroutineScope.launch {
                                        try {
                                            val suggestion = GeminiBusinessAdvisorService.parseAndSuggestShop(
                                                rawNotes = aiRawNotes,
                                                existingRoutes = availableRoutes.ifEmpty { listOf(route) }
                                            )
                                            aiSuggestion = suggestion
                                            shopName = suggestion.shopName
                                            ownerName = suggestion.ownerName
                                            if (suggestion.phone.length == 10) {
                                                phone = suggestion.phone
                                            }
                                            address = suggestion.address
                                            if (suggestion.suggestedRoute.isNotBlank()) {
                                                route = suggestion.suggestedRoute
                                            }
                                            AppSoundEffectManager.playActionSuccess()
                                        } catch (e: Exception) {
                                            aiErrorMessage = "Analysis error: ${e.message}"
                                        } finally {
                                            isAiAnalyzing = false
                                        }
                                    }
                                },
                                enabled = aiRawNotes.isNotBlank() && !isAiAnalyzing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreen,
                                    contentColor = PureWhite
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("gemini_autofill_btn")
                            ) {
                                if (isAiAnalyzing) {
                                    CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Analyzing...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Auto-Fill & Recommend", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            aiSuggestion?.let { sug ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = CardSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "Business Insight",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "• Category: ${sug.shopCategory} | Est. Demand: ~${sug.estimatedDailyCrates} crates/day",
                                            fontSize = 11.sp,
                                            color = PrimaryInk
                                        )
                                        Text(
                                            text = "• Pitch (தமிழ்): \"${sug.retailerPitchTamil}\"",
                                            fontSize = 10.5.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                }
                            }

                            aiErrorMessage?.let { err ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(text = err, color = CrimsonError, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Shop Name
                OutlinedTextField(
                    value = shopName,
                    onValueChange = { shopName = it },
                    label = { Text("Shop Name *") },
                    placeholder = { Text("e.g. Sri Murugan Daily Provisions", color = SecondaryMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Store, contentDescription = null, tint = ForestGreen) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_shop_name_input")
                )

                // Owner Name
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Proprietor / Contact Person *") },
                    placeholder = { Text("e.g. K. Murugan", color = SecondaryMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null, tint = ForestGreen) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_shop_owner_input")
                )

                // Phone Number
                OutlinedTextField(
                    value = phone,
                    onValueChange = { if (it.length <= 10 && it.all { ch -> ch.isDigit() }) phone = it },
                    label = { Text("WhatsApp / Phone Number (10 digits) *") },
                    placeholder = { Text("e.g. 9840123456", color = SecondaryMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null, tint = ForestGreen) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_shop_phone_input")
                )

                // Foreground-Only GPS Privacy Disclosure Notice (Google Play Policy compliance)
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gps_privacy_disclosure_banner")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Foreground Location Privacy Notice",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "VJ Agency accesses your GPS location only while this screen is open and you tap 'Use Current Location' to pin the retailer shop address. Location is never tracked in the background.",
                            fontSize = 10.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                // Google Maps Pin Picker & High-Accuracy GPS Location Card
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = CardSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth().testTag("google_maps_pin_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Shop Location Pin (Google Maps)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = PrimaryInk
                                )
                                val tier = capturedAccuracyTier
                                if (tier != null) {
                                    val badgeColor = when (tier) {
                                        GpsAccuracyTier.GOOD -> ForestGreen
                                        GpsAccuracyTier.FAIR -> AlertAmber
                                        GpsAccuracyTier.WEAK -> CrimsonError
                                    }
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${capturedAccuracyMeters?.toInt() ?: 0}m • ${tier.name}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        AppSoundEffectManager.playMapPin()
                                        if (LocationCaptureHelper.hasFineLocationPermission(context)) {
                                            performLocationDetection()
                                        } else {
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    },
                                    enabled = !isDetectingLocation,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("btn_use_current_location")
                                ) {
                                    Text(
                                        text = if (isDetectingLocation) "Locking GPS..." else "Use Current Location",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val lat = locationCoords?.first ?: 10.4812
                                        val lng = locationCoords?.second ?: 77.7541
                                        GoogleMapsLinkParser.launchGoogleMapsIntent(
                                            context = context,
                                            primaryUriString = GoogleMapsLinkParser.buildGoogleMapsPinUri(lat, lng, shopName.ifBlank { "Shop Pin" }),
                                            fallbackBrowserUrl = GoogleMapsLinkParser.buildGoogleMapsBrowserUrl(lat, lng)
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("btn_open_google_maps_picker")
                                ) {
                                    Text("Open Google Maps", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = mapsLinkInput,
                                    onValueChange = { mapsLinkInput = it },
                                    label = { Text("Paste Google Maps Link or lat, lng") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = AgencyInputDefaults.inputColors(),
                                    modifier = Modifier.weight(1f).testTag("input_google_maps_link")
                                )
                                Button(
                                    onClick = {
                                        isResolvingLink = true
                                        coroutineScope.launch {
                                            val res = GoogleMapsLinkParser.resolveAndParseGoogleMapsInput(mapsLinkInput)
                                            res.onSuccess { parsed ->
                                                applyCapturedPin(
                                                    lat = parsed.latitude,
                                                    lng = parsed.longitude,
                                                    sourcePrefix = "Maps Link (${parsed.source})"
                                                )
                                                AppSoundEffectManager.playSuccess()
                                            }.onFailure { err ->
                                                locationStatusMessage = err.message ?: "Invalid Google Maps link."
                                            }
                                            isResolvingLink = false
                                        }
                                    },
                                    enabled = mapsLinkInput.isNotBlank() && !isResolvingLink,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_extract_maps_pin")
                                ) {
                                    Text(if (isResolvingLink) "..." else "Extract Pin", fontSize = 12.sp)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (locationCoords != null) {
                                    TextButton(
                                        onClick = {
                                            val (lat, lng) = locationCoords ?: return@TextButton
                                            applyCapturedPin(lat, lng, "Address Updated", forceAddressUpdate = true)
                                        }
                                    ) {
                                        Text("Update Address from Pin", fontSize = 11.5.sp, color = ForestGreen)
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                TextButton(onClick = { showManualCoords = !showManualCoords }) {
                                    Text(if (showManualCoords) "Hide Manual Coords" else "Manual Lat/Lng", fontSize = 11.5.sp)
                                }
                            }

                            if (showManualCoords) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = manualLatInput,
                                        onValueChange = { manualLatInput = it },
                                        label = { Text("Latitude") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = manualLngInput,
                                        onValueChange = { manualLngInput = it },
                                        label = { Text("Longitude") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val lat = manualLatInput.trim().toDoubleOrNull()
                                        val lng = manualLngInput.trim().toDoubleOrNull()
                                        if (lat != null && lng != null && GoogleMapsLinkParser.isValidCoordinatePair(lat, lng)) {
                                            applyCapturedPin(lat, lng, "Manual Pin")
                                        } else {
                                            locationStatusMessage = "Enter valid non-zero Latitude (-90..90) and Longitude (-180..180)."
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Apply Manual Coordinates", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (showGpsDisabledDialog) {
                        AlertDialog(
                            onDismissRequest = { showGpsDisabledDialog = false },
                            title = { Text("Turn On Device GPS", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                            text = { Text("Location Services are turned off. Enable GPS in Settings for accurate shop pinning.") },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showGpsDisabledDialog = false
                                        runCatching {
                                            context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                                ) {
                                    Text("Open GPS Settings")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showGpsDisabledDialog = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Address / Beat Landmark") },
                        placeholder = { Text("e.g. No. 12, Gandhi Road, Opp Town Hall", color = SecondaryMuted) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = if (address.isNotBlank()) ForestGreen else SecondaryMuted
                            )
                        },
                        singleLine = false,
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_shop_address_input")
                    )

                    locationStatusMessage?.let { status ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Icon(
                                imageVector = if (locationCoords != null) Icons.Outlined.CheckCircle else Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = if (locationCoords != null) ForestGreen else SecondaryMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = status,
                                fontSize = 11.5.sp,
                                color = if (locationCoords != null) ForestGreen else SecondaryMuted,
                                fontWeight = if (locationCoords != null) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }

                // Route / Delivery Beat Selection
                Column {
                    Text(
                        text = "Select or Assign Beat Route:",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val routes = if (availableRoutes.isNotEmpty()) availableRoutes else listOf(
                            "Route 1: Central Bazaar & Station Beat",
                            "Route 2: Bus Stand & Market Beat",
                            "Route 3: Highway & Industrial Beat"
                        )
                        routes.distinct().forEach { beatOption ->
                            val isSelected = route == beatOption
                            Surface(
                                color = if (isSelected) ForestGreen else PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (isSelected) ForestGreen else HairlineBorder),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        AppSoundEffectManager.playClick()
                                        route = beatOption
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = beatOption,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isSelected) PureWhite else PrimaryInk
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = route,
                        onValueChange = { route = it },
                        label = { Text("Custom Route Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_shop_route_input")
                    )
                }

                // Mandatory Business Rules Note
                Surface(
                    color = AlertAmberBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "VJ Mandatory Rule: Instant Activation & Cash-Only",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = AlertAmber
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "• Shop is activated immediately for morning milk orders.\n• Credit limit is fixed at ₹0.00 (Strict Cash-On-Delivery).\n• Permanent audit log created.",
                            fontSize = 10.5.sp,
                            color = PrimaryInk
                        )
                    }
                }

                // Inline Validation & Fix Prompt Banner
                val activeFixPrompt = inlineValidationError ?: if (submitAttempted) missingRequiredPrompt else null
                activeFixPrompt?.let { warning ->
                    Surface(
                        color = CrimsonErrorBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reg_shop_validation_error")
                    ) {
                        Text(
                            text = warning,
                            color = CrimsonError,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    submitAttempted = true
                    if (isFormValid) {
                        AppSoundEffectManager.playActionSuccess()
                        val rawAddr = cleanAddress
                        val finalAddress = locationCoords?.let { (lat, lng) ->
                            val gpsTag = String.format(Locale.US, "GPS: %.5f, %.5f", lat, lng)
                            when {
                                rawAddr.isBlank() -> gpsTag
                                rawAddr.contains("GPS:", ignoreCase = true) -> rawAddr
                                else -> "$rawAddr ($gpsTag)"
                            }
                        } ?: rawAddr
                        onShopRegistered(cleanName, cleanOwner, cleanPhone, finalAddress, cleanRoute)
                        onDismiss()
                    } else {
                        AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFormValid) ForestGreen else SecondaryMuted,
                    contentColor = PureWhite
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("submit_reg_shop_btn")
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Register & Activate Shop", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onDismiss()
                },
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_reg_shop_btn")
            ) {
                Text("Cancel", color = PrimaryInk, fontWeight = FontWeight.Medium)
            }
        }
    )
}
