package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CurrencyRupee
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Store
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.ReportExportDialog
import com.example.util.ReportGeneratorEngine
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ShopEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cash Collection Input Screen for Delivery Employees.
 *
 * Requirements:
 * 1. Delivery employees can only access and collect cash from shops on their assigned route.
 * 2. Log collected payments per shop visit with detailed currency denominations.
 * 3. Automatically syncs to Firebase Firestore ('cash_collections') for real-time monitoring by admins.
 * 4. Audio chimes (cash drawer sound) and instant receipt generation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashCollectionScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val allCollections by viewModel.cashCollections.collectAsStateWithLifecycle()
    val isFirestoreConnected by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    val collectionTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    // Enforce Route Isolation: Only shops that match this employee's assigned delivery line
    val assignedRouteShops = remember(shops, currentUser) {
        if (currentUser.role == UserRole.STAFF) {
            shops.filter { shop ->
                shop.route.trim().equals(currentUser.route.trim(), ignoreCase = true) ||
                        (currentUser.route.contains("Line 1") && shop.route.contains("Line 1")) ||
                        (currentUser.route.contains("Line 2") && shop.route.contains("Line 2")) ||
                        (currentUser.route.contains("Line 3") && shop.route.contains("Line 3")) ||
                        (currentUser.route.contains("Line 4") && shop.route.contains("Line 4"))
            }
        } else {
            shops
        }
    }

    // Today's collections by this employee
    val staffTodayCollections = remember(allCollections, currentUser, todayStr) {
        allCollections.filter {
            it.staffId == currentUser.id && it.collectionDate == todayStr
        }
    }

    val totalCollectedToday = remember(staffTodayCollections) {
        staffTodayCollections.sumOf { it.amountCollected }
    }

    // Input States
    var selectedShop by remember { mutableStateOf<ShopEntity?>(assignedRouteShops.firstOrNull()) }
    LaunchedEffect(assignedRouteShops) {
        if (selectedShop == null || assignedRouteShops.none { it.id == selectedShop?.id }) {
            selectedShop = assignedRouteShops.firstOrNull()
        }
    }
    var amountInput by remember { mutableStateOf("") }
    var payerNameInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }

    // Currency Denominations
    var count500 by remember { mutableIntStateOf(0) }
    var count200 by remember { mutableIntStateOf(0) }
    var count100 by remember { mutableIntStateOf(0) }
    var count50 by remember { mutableIntStateOf(0) }
    var count20 by remember { mutableIntStateOf(0) }
    var count10 by remember { mutableIntStateOf(0) }
    var countCoins by remember { mutableIntStateOf(0) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastCreatedReceiptNumber by remember { mutableStateOf<String?>(null) }
    var showReceiptDialog by remember { mutableStateOf(false) }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")) }

    // Denomination sum
    val denominationTotal = remember(count500, count200, count100, count50, count20, count10, countCoins) {
        (count500 * 500) + (count200 * 200) + (count100 * 100) +
                (count50 * 50) + (count20 * 20) + (count10 * 10) + countCoins
    }

    val enteredAmount = amountInput.toDoubleOrNull() ?: 0.0

    // Auto-update payer name when shop is selected
    fun onSelectShop(shop: ShopEntity) {
        AppSoundEffectManager.playClick()
        selectedShop = shop
        if (payerNameInput.isBlank()) {
            payerNameInput = shop.ownerName
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("cash_collection_screen"),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Header
        item {
            Surface(
                color = ForestGreen,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 18.dp, start = 12.dp, end = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onBack()
                            },
                            modifier = Modifier.size(48.dp).testTag("cash_back_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Cash Collection",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AppleStatusPill(
                                    text = "LIVE",
                                    containerColor = PureWhite.copy(alpha = 0.2f),
                                    contentColor = PureWhite
                                )
                            }
                            Text(
                                text = "Daily route cash inward & cloud sync",
                                fontSize = 12.sp,
                                color = PureWhite.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Surface(
                            color = PureWhite.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CloudSync,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isFirestoreConnected) "Cloud Live" else "Offline Queue",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        color = PureWhite.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.Lock,
                                containerColor = PureWhite.copy(alpha = 0.2f),
                                iconTint = PureWhite,
                                badgeSize = 36.dp,
                                iconSize = 18.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Assigned Route · ${currentUser.route}",
                                    fontSize = 13.sp,
                                    color = PureWhite,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${currentUser.name} (${currentUser.id}) · ${currentUser.deviceId}",
                                    fontSize = 11.5.sp,
                                    color = PureWhite.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Summary Metric Cards
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppleCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = 14.dp
                ) {
                    Text(
                        text = "Collected Today",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "₹${"%,.2f".format(totalCollectedToday)}",
                        style = KpiNumberMediumStyle,
                        color = ForestGreen
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${staffTodayCollections.size} receipts logged",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }

                AppleCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = 14.dp
                ) {
                    Text(
                        text = "Assigned Shops",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${assignedRouteShops.size} Shops",
                        style = KpiNumberMediumStyle,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = currentUser.route,
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Step 1: Select Retailer Shop
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Store, badgeSize = 32.dp, iconSize = 17.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "1. Select Retailer Shop",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (assignedRouteShops.isEmpty()) {
                    Text(
                        text = "No retailer shops registered for this route line yet.",
                        color = SecondaryMuted,
                        fontSize = 12.5.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        assignedRouteShops.forEach { shop ->
                            val isSelected = selectedShop?.id == shop.id
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) SoftSage else WarmOffWhite,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) ForestGreen else HairlineBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectShop(shop) }
                                    .testTag("shop_choice_${shop.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Store,
                                        contentDescription = null,
                                        tint = if (isSelected) ForestGreen else SecondaryMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = shop.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = if (isSelected) ForestGreen else PrimaryInk
                                        )
                                        Text(
                                            text = "${shop.ownerName} · ${shop.phone}",
                                            fontSize = 11.5.sp,
                                            color = SecondaryMuted
                                        )
                                        Text(
                                            text = shop.address,
                                            fontSize = 11.sp,
                                            color = SecondaryMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = ForestGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Step 2: Payment Amount & Payer Details
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.CurrencyRupee, badgeSize = 32.dp, iconSize = 17.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "2. Collection Amount & Details",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it
                        errorMessage = null
                    },
                    label = { Text("Amount Collected (₹) *") },
                    placeholder = { Text("e.g. 2500") },
                    leadingIcon = {
                        Icon(Icons.Outlined.CurrencyRupee, contentDescription = null, tint = ForestGreen)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection_amount_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(500, 1000, 2000, 5000).forEach { quickAmt ->
                        val selected = enteredAmount == quickAmt.toDouble()
                        FilterChip(
                            selected = selected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                amountInput = quickAmt.toString()
                            },
                            label = { Text("₹$quickAmt", fontSize = 11.5.sp) },
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = WarmOffWhite,
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = payerNameInput,
                    onValueChange = { payerNameInput = it },
                    label = { Text("Received From (Owner / Cashier)") },
                    placeholder = { Text(selectedShop?.ownerName ?: "e.g. Shop Owner") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Person, contentDescription = null, tint = SecondaryMuted)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payer_person_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = notesInput,
                    onValueChange = { notesInput = it },
                    label = { Text("Notes / Invoice Ref (Optional)") },
                    placeholder = { Text("e.g. Full bill settlement for morning delivery") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection_notes_input")
                )
            }
        }

        // Step 3: Currency Denomination Breakdown
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.AccountBalance, badgeSize = 32.dp, iconSize = 17.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "3. Denominations",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            amountInput = denominationTotal.toString()
                        },
                        enabled = denominationTotal > 0
                    ) {
                        Text("Use ₹$denominationTotal", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                CashDenominationRow("₹500 Note", 500, count500) { count500 = it }
                CashDenominationRow("₹200 Note", 200, count200) { count200 = it }
                CashDenominationRow("₹100 Note", 100, count100) { count100 = it }
                CashDenominationRow("₹50 Note", 50, count50) { count50 = it }
                CashDenominationRow("₹20 Note", 20, count20) { count20 = it }
                CashDenominationRow("₹10 Note", 10, count10) { count10 = it }
                CashDenominationRow("Coins (₹1, 2, 5)", 1, countCoins) { countCoins = it }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                val isMatched = enteredAmount > 0 && enteredAmount == denominationTotal.toDouble()
                Surface(
                    color = if (isMatched) SoftSage else WarmOffWhite,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Icon(
                            if (isMatched) Icons.Outlined.CheckCircle else Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (isMatched) ForestGreen else SecondaryMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isMatched) {
                                    "Denominations match total: ₹$denominationTotal"
                                } else {
                                    "Tally: ₹$denominationTotal · Entered: ₹${"%.2f".format(enteredAmount)}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isMatched) ForestGreen else PrimaryInk
                            )
                            if (!isMatched && enteredAmount > 0 && denominationTotal > 0) {
                                Text(
                                    text = "Difference: ₹${"%.2f".format(enteredAmount - denominationTotal)}",
                                    fontSize = 11.sp,
                                    color = AlertAmber
                                )
                            }
                        }
                    }
                }
            }
        }

        // Error Banner
        if (errorMessage != null) {
            item {
                Surface(
                    color = CrimsonErrorBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("collection_error_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = CrimsonError)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage ?: "",
                            fontSize = 12.5.sp,
                            color = CrimsonError,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Submit Button
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                ApplePrimaryButton(
                    text = "Record & Sync Cash Collection",
                    leadingIcon = Icons.Outlined.AccountBalance,
                    onClick = {
                        keyboardController?.hide()
                        val shop = selectedShop
                        if (shop == null) {
                            AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                            errorMessage = "Please select a retailer shop from your route first."
                            return@ApplePrimaryButton
                        }
                        if (!enteredAmount.isFinite() || enteredAmount <= 0.0 || enteredAmount > 10_000_000.0) {
                            AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                            errorMessage = "Please enter a valid cash amount between ₹1 and ₹1,00,00,000."
                            return@ApplePrimaryButton
                        }

                        errorMessage = null
                        AppSoundEffectManager.playCashDrawer()

                        viewModel.recordCashCollection(
                            shopId = shop.id,
                            shopName = shop.name,
                            route = shop.route,
                            amountCollected = enteredAmount,
                            collectedFromPerson = payerNameInput.ifBlank { shop.ownerName },
                            notes = notesInput,
                            count500 = count500,
                            count200 = count200,
                            count100 = count100,
                            count50 = count50,
                            count20 = count20,
                            count10 = count10,
                            countCoins = countCoins,
                            onSuccess = { rcpNo ->
                                lastCreatedReceiptNumber = rcpNo
                                showReceiptDialog = true
                                amountInput = ""
                                payerNameInput = ""
                                notesInput = ""
                                count500 = 0
                                count200 = 0
                                count100 = 0
                                count50 = 0
                                count20 = 0
                                count10 = 0
                                countCoins = 0
                            },
                            onError = { err ->
                                errorMessage = err
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("submit_cash_collection_btn")
                )
            }
        }

        // Step 4: Today's Collection History & Cloud Sync Status
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.History, badgeSize = 32.dp, iconSize = 17.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Today's Collections (${staffTodayCollections.size})",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "₹${"%,.2f".format(totalCollectedToday)}",
                        style = TabularAmountStyle,
                        color = ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val listToExport = if (currentUser.role == UserRole.ADMIN) allCollections else staffTodayCollections
                        activeUniversalReportPayload = ReportGeneratorEngine.buildCollectionsReportPayload(listToExport, currentUser)
                        showUniversalExportDialog = true
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_collections_report")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download Collections Report (PDF / Excel)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (staffTodayCollections.isEmpty()) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No cash collections logged yet today.",
                            fontSize = 12.sp,
                            color = SecondaryMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        staffTodayCollections.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = WarmOffWhite,
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.shopName,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                color = PrimaryInk
                                            )
                                            Text(
                                                text = "${item.receiptNumber} · ${collectionTimeFormat.format(Date(item.timestamp))}",
                                                fontSize = 11.5.sp,
                                                color = SecondaryMuted
                                            )
                                        }
                                        Text(
                                            text = "₹${"%,.2f".format(item.amountCollected)}",
                                            style = TabularAmountStyle,
                                            color = ForestGreen
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Payer: ${item.collectedFromPerson.ifBlank { "Shopkeeper" }}",
                                            fontSize = 11.5.sp,
                                            color = SecondaryMuted
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        AppleStatusPill(
                                            text = if (item.isSyncedToSupabase) "Synced" else "Syncing",
                                            containerColor = SoftSage,
                                            contentColor = ForestGreen,
                                            icon = if (item.isSyncedToSupabase) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Success Receipt Dialog
    if (showReceiptDialog && lastCreatedReceiptNumber != null) {
        AlertDialog(
            onDismissRequest = { showReceiptDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.CheckCircle, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Cash Collection Recorded", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                }
            },
            text = {
                Column {
                    Text(
                        text = "Receipt generated and logged:",
                        fontSize = 12.5.sp,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = lastCreatedReceiptNumber ?: "",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = PrimaryInk
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Synced to cloud database for Admin monitoring.",
                                fontSize = 11.5.sp,
                                color = ForestGreen,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showReceiptDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Text("Done", color = PureWhite)
                }
            }
        )
    }

    val universalPayload = activeUniversalReportPayload
    if (showUniversalExportDialog && universalPayload != null) {
        ReportExportDialog(
            payload = universalPayload,
            currentUser = currentUser,
            onDismiss = {
                showUniversalExportDialog = false
                activeUniversalReportPayload = null
            }
        )
    }
}

@Composable
private fun CashDenominationRow(
    label: String,
    multiplier: Int,
    count: Int,
    onCountChanged: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = PrimaryInk,
            modifier = Modifier.width(114.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    if (count > 0) onCountChanged(count - 1)
                },
                border = BorderStroke(1.dp, HairlineBorder),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Text("−", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            }
            Text(
                text = "$count",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onCountChanged(count + 1)
                },
                border = BorderStroke(1.dp, HairlineBorder),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Text("+", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            }
        }
        Text(
            text = "₹${count * multiplier}",
            style = TabularAmountStyle,
            color = if (count > 0) ForestGreen else SecondaryMuted
        )
    }
}
