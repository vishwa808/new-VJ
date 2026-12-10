package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Factory
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Payment
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.SupplierInwardSyncState
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.AppleSubScreenHeader
import com.example.ui.components.SupplierInwardFirestoreStatusBanner
import com.example.ui.components.SupplierInwardPurchaseFormCard
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated screen for Supplier Inward Purchases allowing batch numbers & crate
 * quantities entry with atomic real-time inventory updates in Firebase Firestore.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InwardPurchaseScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val roomCategories by viewModel.categories.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val inwardSyncState by viewModel.inwardSyncState.collectAsStateWithLifecycle()
    val effectiveUser = activeAdminSession ?: currentUser
    val isAdmin = effectiveUser.role == UserRole.ADMIN
    val isGoogleSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()

    // Selected supplier
    var selectedSupplierId by remember(suppliers) {
        mutableStateOf(suppliers.firstOrNull()?.id ?: "")
    }
    val currentSupplier = suppliers.firstOrNull { it.id == selectedSupplierId } ?: suppliers.firstOrNull()

    // Dropdown & Dialog states
    var supplierDropdownExpanded by remember { mutableStateOf(false) }
    var showAddSupplierDialog by remember { mutableStateOf(false) }
    var showSettleCreditDialog by remember { mutableStateOf(false) }
    var expandedInvoiceId by remember { mutableStateOf<String?>(null) }

    val totalSupplierCreditAcrossAll = suppliers.sumOf { it.outstandingCreditBalance }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
    ) {
        // TOP HEADER
        AppleSubScreenHeader(
            title = "Supplier Inward Purchases",
            subtitle = "Batch Numbers, Quantities & Live Stock",
            onBack = onBack,
            backButtonTestTag = "inward_back_btn",
            trailingContent = {
                AppleStatusPill(
                    text = "4°C Cold Chain",
                    containerColor = ForestGreenDark,
                    contentColor = PureWhite,
                    icon = Icons.Outlined.Thermostat,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
        )

        // MAIN CONTENT
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // LIVE FIRESTORE SYNC & AUTH STATUS BANNER
            item {
                SupplierInwardFirestoreStatusBanner(
                    isGoogleSignedIn = isGoogleSignedIn,
                    syncState = inwardSyncState,
                    onGoogleSignedIn = {
                        viewModel.onFirebaseCloudAuthenticated(showFeedback = false)
                        viewModel.restartFirestoreSummaryAfterAuth()
                    }
                )
            }

            // KPI STATS CARDS
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Total Outstanding Supplier Credit
                    AppleCard(
                        modifier = Modifier.weight(1.15f),
                        contentPadding = 14.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppleIconBadge(
                                icon = Icons.Outlined.AccountBalanceWallet,
                                containerColor = AlertAmberBg,
                                iconTint = AlertAmber,
                                badgeSize = 32.dp,
                                iconSize = 17.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Supplier Credit",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "₹${String.format(Locale.US, "%,.2f", totalSupplierCreditAcrossAll)}",
                            style = TabularAmountStyle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AlertAmber
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Payable to Arokya Suppliers",
                            fontSize = 10.5.sp,
                            color = SecondaryMuted
                        )
                    }

                    // Total Inward Consignments
                    AppleCard(
                        modifier = Modifier.weight(0.95f),
                        contentPadding = 14.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppleIconBadge(
                                icon = Icons.Outlined.Inventory2,
                                containerColor = SoftSage,
                                iconTint = ForestGreen,
                                badgeSize = 32.dp,
                                iconSize = 17.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Inward Logs",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "${purchases.size} Invoices",
                            style = TabularAmountStyle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${suppliers.size} Plant Suppliers",
                            fontSize = 10.5.sp,
                            color = ForestGreen,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // SUPPLIER SELECTION & CREDIT BALANCE PROFILE CARD
            item {
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_profile_card"),
                    contentPadding = 16.dp
                ) {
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
                                icon = Icons.Outlined.Factory,
                                containerColor = SoftSage,
                                iconTint = ForestGreen,
                                badgeSize = 36.dp,
                                iconSize = 19.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Arokya Supplier Details",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                        }

                        if (isAdmin) {
                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    showAddSupplierDialog = true
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CardSurface,
                                    contentColor = ForestGreen
                                ),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("add_supplier_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New Supplier", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Supplier selector dropdown
                    ExposedDropdownMenuBox(
                        expanded = supplierDropdownExpanded,
                        onExpandedChange = { supplierDropdownExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = currentSupplier?.let { "${it.name} (${it.supplierCode})" } ?: "No Supplier Selected",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Select Arokya Supplier / Dairy Plant") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supplierDropdownExpanded) },
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("supplier_dropdown")
                        )
                        ExposedDropdownMenu(
                            expanded = supplierDropdownExpanded,
                            onDismissRequest = { supplierDropdownExpanded = false },
                            containerColor = CardSurface
                        ) {
                            suppliers.forEach { sup ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(sup.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                                            Text(
                                                "Credit Balance: ₹${String.format(Locale.US, "%,.2f", sup.outstandingCreditBalance)} • ${sup.plantLocation}",
                                                fontSize = 11.5.sp,
                                                color = SecondaryMuted
                                            )
                                        }
                                    },
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        selectedSupplierId = sup.id
                                        supplierDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    currentSupplier?.let { sup ->
                        Spacer(modifier = Modifier.height(12.dp))

                        // Highlighted Outstanding Credit Balance Box
                        Surface(
                            color = AlertAmberBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "OUTSTANDING CREDIT BALANCE",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AlertAmber
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "₹${String.format(Locale.US, "%,.2f", sup.outstandingCreditBalance)}",
                                        style = TabularAmountStyle,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AlertAmber
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Terms: ${sup.paymentTerms} • GSTIN: ${sup.gstin}",
                                        fontSize = 11.sp,
                                        color = PrimaryInk.copy(alpha = 0.78f)
                                    )
                                }

                                if (isAdmin) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            AppSoundEffectManager.playClick()
                                            showSettleCreditDialog = true
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AlertAmber,
                                            contentColor = PureWhite
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("settle_credit_btn")
                                    ) {
                                        Icon(Icons.Outlined.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("Settle / Pay", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Supplier Contact & Plant Details
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = sup.plantLocation,
                                        fontSize = 11.5.sp,
                                        color = SecondaryMuted
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Person, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Contact: ${sup.contactPerson}",
                                        fontSize = 11.5.sp,
                                        color = PrimaryInk,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                if (sup.email.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Email, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = sup.email,
                                            fontSize = 11.sp,
                                            color = ForestGreen
                                        )
                                    }
                                }
                            }

                            if (sup.phone.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${sup.phone}"))
                                        context.startActivity(intent)
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = CardSurface,
                                        contentColor = ForestGreen
                                    ),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Phone, contentDescription = "Call Supplier", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(sup.phone, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // DEDICATED SUPPLIER INWARD PURCHASES FORM (BATCHES + QUANTITIES -> LIVE FIRESTORE STOCK)
            item {
                val allCategoryNames = remember(roomCategories, products) {
                    (roomCategories.map { it.name } + products.flatMap { it.categoryList })
                        .map { it.trim() }
                        .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
                        .distinct()
                }
                SupplierInwardPurchaseFormCard(
                    currentSupplier = currentSupplier,
                    products = products,
                    receivedByName = effectiveUser.name,
                    isSubmitting = inwardSyncState is SupplierInwardSyncState.Syncing,
                    availableCategories = allCategoryNames,
                    onUpdateProductCategory = if (isAdmin) { productId, newCat ->
                        viewModel.updateProductCategory(productId, newCat)
                    } else null,
                    onSubmitPurchase = { sup, invNum, invDate, items, fullNotes ->
                        viewModel.recordArokyaPurchase(
                            supplier = sup,
                            invoiceNumber = invNum,
                            items = items,
                            notes = fullNotes,
                            invoiceDateOverride = invDate
                        )
                    }
                )
            }

            // PAST INWARD PURCHASES HISTORY
            item {
                Text(
                    text = "Arokya Inward Purchase History (${purchases.size})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
            }

            items(purchases, key = { it.id }) { pur ->
                val isExpanded = expandedInvoiceId == pur.id
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("purchase_card_${pur.id}"),
                    onClick = {
                        AppSoundEffectManager.playClick()
                        expandedInvoiceId = if (isExpanded) null else pur.id
                    },
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Invoice: ${pur.invoiceNumber}",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = ForestGreen
                            )
                            Text(
                                text = "Supplier: ${pur.supplierName}",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                            Text(
                                text = "Purchase Date: ${pur.invoiceDate}",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                            if (pur.batchSummary.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                AppleStatusPill(
                                    text = "Batch #: ${pur.batchSummary}",
                                    containerColor = SoftSage,
                                    contentColor = ForestGreen
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            AppleStatusPill(
                                text = if (isGoogleSignedIn) "FIRESTORE SYNCED" else "STOCKED LOCAL",
                                containerColor = SoftSage,
                                contentColor = ForestGreen
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val unitLabel = if (pur.notes.contains("Unit: Units", ignoreCase = true)) "Units" else "Crates"
                            Text(
                                text = "${pur.totalCratesOrUnits} $unitLabel",
                                style = TabularAmountStyle,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = PrimaryInk
                            )
                            if (isAdmin) {
                                Text(
                                    text = "₹${String.format(Locale.US, "%,.2f", pur.totalPurchaseCost)}",
                                    style = TabularAmountStyle,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = ForestGreen
                                )
                            }
                        }
                    }

                    if (isExpanded) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Received by: ${pur.receivedByAdminName}",
                            fontSize = 11.5.sp,
                            color = PrimaryInk
                        )
                        if (pur.notes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Notes: ${pur.notes}",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                }
            }
        }
    }

    // DIALOG: ADD NEW AROKYA SUPPLIER
    if (showAddSupplierDialog) {
        var newSupplierName by remember { mutableStateOf("") }
        var newSupplierCode by remember { mutableStateOf("HAPL-DEP-${(System.currentTimeMillis() % 1000)}") }
        var newContactPerson by remember { mutableStateOf("") }
        var newPhone by remember { mutableStateOf("") }
        var newEmail by remember { mutableStateOf("") }
        var newPlantLocation by remember { mutableStateOf("") }
        var newGstin by remember { mutableStateOf("33AAACH1234A1Z5") }
        var newInitialCreditStr by remember { mutableStateOf("0.00") }
        var newPaymentTerms by remember { mutableStateOf("15 Days Net Credit") }

        AlertDialog(
            onDismissRequest = { showAddSupplierDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Register Arokya Dairy Supplier", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        Text(
                            text = "Add plant/chilling depot and configure credit ledger.",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newSupplierName,
                            onValueChange = { newSupplierName = it },
                            label = { Text("Supplier / Dairy Plant Name *") },
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_sup_name")
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newSupplierCode,
                            onValueChange = { newSupplierCode = it },
                            label = { Text("Supplier Code") },
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newContactPerson,
                            onValueChange = { newContactPerson = it },
                            label = { Text("Contact Person / Dispatch Officer") },
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newPhone,
                            onValueChange = { newPhone = it },
                            label = { Text("Phone Number") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newEmail,
                            onValueChange = { newEmail = it },
                            label = { Text("Email Address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newPlantLocation,
                            onValueChange = { newPlantLocation = it },
                            label = { Text("Plant / Depot Location") },
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newInitialCreditStr,
                            onValueChange = { newInitialCreditStr = it },
                            label = { Text("Initial Outstanding Credit Balance (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("new_sup_initial_credit")
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = newPaymentTerms,
                            onValueChange = { newPaymentTerms = it },
                            label = { Text("Payment Terms") },
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newSupplierName.isBlank()) {
                            Toast.makeText(context, "Supplier name is required", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.addSupplier(
                            name = newSupplierName,
                            code = newSupplierCode,
                            contactPerson = newContactPerson,
                            phone = newPhone,
                            email = newEmail,
                            plantLocation = newPlantLocation,
                            gstin = newGstin,
                            initialCredit = newInitialCreditStr.toDoubleOrNull() ?: 0.0,
                            paymentTerms = newPaymentTerms
                        )
                        showAddSupplierDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_add_supplier_btn")
                ) {
                    Text("Register Supplier", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showAddSupplierDialog = false },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SecondaryMuted),
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // DIALOG: SETTLE / PAY SUPPLIER CREDIT
    if (showSettleCreditDialog && currentSupplier != null) {
        var paymentAmountStr by remember {
            mutableStateOf(String.format(Locale.US, "%.2f", currentSupplier.outstandingCreditBalance.coerceAtLeast(0.0)))
        }
        var paymentMode by remember { mutableStateOf("BANK_TRANSFER_NEFT") }
        val neftDateFormat = remember { SimpleDateFormat("yyyyMMdd", Locale.getDefault()) }
        var paymentReference by remember {
            mutableStateOf("NEFT-${neftDateFormat.format(Date())}-${(System.currentTimeMillis() % 1000)}")
        }

        AlertDialog(
            onDismissRequest = { showSettleCreditDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Settle Supplier Credit", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pay outstanding credit to ${currentSupplier.name}.",
                        fontSize = 12.5.sp,
                        color = SecondaryMuted
                    )
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Current Outstanding: ₹${String.format(Locale.US, "%,.2f", currentSupplier.outstandingCreditBalance)}",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = AlertAmber,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = paymentAmountStr,
                        onValueChange = { paymentAmountStr = it },
                        label = { Text("Payment Amount (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settle_payment_amount_input")
                    )

                    OutlinedTextField(
                        value = paymentMode,
                        onValueChange = { paymentMode = it },
                        label = { Text("Payment Mode (NEFT, RTGS, Cheque)") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = paymentReference,
                        onValueChange = { paymentReference = it },
                        label = { Text("Transaction Reference No.") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amount = paymentAmountStr.toDoubleOrNull() ?: 0.0
                        if (amount <= 0) {
                            Toast.makeText(context, "Enter a valid payment amount", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.recordSupplierPayment(
                            supplierId = currentSupplier.id,
                            amount = amount,
                            paymentMode = paymentMode,
                            reference = paymentReference
                        )
                        showSettleCreditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_settle_payment_btn")
                ) {
                    Text("Confirm Payment", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showSettleCreditDialog = false },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SecondaryMuted),
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
