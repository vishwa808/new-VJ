package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.ProductEntity
import com.example.data.repository.PurchaseCartItem
import com.example.ui.SupplierInwardSyncState
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.GoogleSignInHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun SupplierInwardFirestoreStatusBanner(
    isGoogleSignedIn: Boolean,
    syncState: SupplierInwardSyncState,
    onGoogleSignedIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isSignInBusy by remember { mutableStateOf(false) }
    var authErr by remember { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isGoogleSignedIn) SoftSage else PureWhite
        ),
        border = BorderStroke(
            1.dp,
            if (isGoogleSignedIn) ForestGreen.copy(alpha = 0.28f) else HairlineBorder
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("inward_firestore_status_banner")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppleIconBadge(
                    icon = if (isGoogleSignedIn) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                    containerColor = if (isGoogleSignedIn) PureWhite else WarmOffWhite,
                    iconTint = if (isGoogleSignedIn) ForestGreen else SecondaryMuted
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isGoogleSignedIn) {
                            "Real-Time Firestore Inventory Sync Active"
                        } else {
                            "Connect Google Account for Live Firestore Sync"
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = if (isGoogleSignedIn) {
                            "Inward batch receipts atomically update Firestore product stock across all devices."
                        } else {
                            "Purchases save locally offline. Sign in with Google to update inventory live in Firestore."
                        },
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            }

            if (!isGoogleSignedIn) {
                authErr?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = err, fontSize = 11.5.sp, color = CrimsonError)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        isSignInBusy = true
                        authErr = null
                        GoogleSignInHelper.onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isSignInBusy = false
                                onGoogleSignedIn()
                            },
                            onAuthError = { msg ->
                                isSignInBusy = false
                                authErr = msg
                            },
                            scope = scope,
                            onAuthCancelled = { isSignInBusy = false }
                        )
                    },
                    enabled = !isSignInBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("inward_google_signin_btn")
                ) {
                    if (isSignInBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = PureWhite,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("Sign in with Google", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            when (syncState) {
                is SupplierInwardSyncState.Syncing -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ForestGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Updating batch manifest & live Firestore stock...",
                            fontSize = 12.sp,
                            color = ForestGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                is SupplierInwardSyncState.SyncedToFirestore -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inward_sync_success_pill")
                    ) {
                        Text(
                            text = "Synced Live: ${syncState.invoiceNumber} (+${syncState.totalCrates} crates • Batch: ${syncState.batchSummary})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                is SupplierInwardSyncState.SavedLocallyPendingAuth -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Saved locally: ${syncState.invoiceNumber} (+${syncState.totalCrates} crates • Batch: ${syncState.batchSummary}). Sign in above to push to Firestore.",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AlertAmber,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                is SupplierInwardSyncState.Error -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = CrimsonErrorBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = CrimsonError, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = syncState.message,
                                fontSize = 11.5.sp,
                                color = CrimsonError,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                SupplierInwardSyncState.Idle -> Unit
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierInwardPurchaseFormCard(
    currentSupplier: ArokyaSupplierEntity?,
    products: List<ProductEntity>,
    receivedByName: String,
    isSubmitting: Boolean,
    onSubmitPurchase: (
        supplier: ArokyaSupplierEntity,
        invoiceNumber: String,
        invoiceDate: String,
        items: List<PurchaseCartItem>,
        notes: String
    ) -> Unit,
    modifier: Modifier = Modifier,
    availableCategories: List<String> = emptyList(),
    onUpdateProductCategory: ((productId: String, newCategory: String) -> Unit)? = null
) {
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val compactDate = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }

    var invoiceNumber by remember {
        mutableStateOf("HAPL/DEP/$compactDate-${(System.currentTimeMillis() % 1000)}")
    }
    var invoiceDate by remember { mutableStateOf(todayStr) }
    var vehicleNumber by remember { mutableStateOf("TN-09-BK-4521 (Reefer Van)") }
    var temperatureReading by remember { mutableStateOf("3.8°C (Cold Chain Nominal)") }
    var consignmentNotes by remember { mutableStateOf("Chilled milk crates verified upon unsealing.") }

    var consignmentItems by remember { mutableStateOf<List<PurchaseCartItem>>(emptyList()) }

    val allCategoryOptions = remember(products, availableCategories) {
        (availableCategories + products.flatMap { it.categoryList })
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .distinct()
    }
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    val visibleProducts = remember(products, selectedCategoryFilter) {
        if (selectedCategoryFilter == "All") products
        else products.filter { it.matchesCategory(selectedCategoryFilter) }.ifEmpty { products }
    }

    var selectedProductId by remember(visibleProducts) {
        mutableStateOf(visibleProducts.firstOrNull()?.id ?: products.firstOrNull()?.id ?: "")
    }
    val selectedProduct = visibleProducts.firstOrNull { it.id == selectedProductId }
        ?: products.firstOrNull { it.id == selectedProductId }
        ?: visibleProducts.firstOrNull()
        ?: products.firstOrNull()

    var batchNumberInput by remember { mutableStateOf("BCH-$compactDate-01") }
    var crateCountInput by remember { mutableStateOf("1") }
    var selectedUnitType by remember { mutableStateOf("Crates") }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var unitCostInput by remember(selectedProduct) {
        mutableStateOf(selectedProduct?.purchaseCost?.let { String.format(Locale.US, "%.2f", it) } ?: "510.00")
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    var productDropdownExpanded by remember { mutableStateOf(false) }
    var categoryUpdateMenuExpanded by remember { mutableStateOf(false) }
    var selectedProductCategoryOverride by remember(selectedProduct?.id, selectedProduct?.category) {
        mutableStateOf(selectedProduct?.category.orEmpty())
    }

    val totalCrates = consignmentItems.sumOf { it.quantityCrates }
    val totalCost = consignmentItems.sumOf { it.lineTotalCost }

    val yesterdayStr = remember {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    if (showDatePickerDialog) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(invoiceDate)?.time
            }.getOrNull() ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePickerDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            invoiceDate = fmt.format(Date(millis))
                            validationError = null
                        }
                        showDatePickerDialog = false
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_date_picker_confirm_btn")
                ) {
                    Text("Select Date", fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePickerDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("inward_entry_form_card"),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, HairlineBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppleIconBadge(icon = Icons.Outlined.LocalShipping)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Arokya Supplier Inward Purchase",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Record batch number, quantity (crates/units) & purchase date live to Firestore",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = {
                        invoiceNumber = it
                        validationError = null
                    },
                    label = { Text("Invoice Number *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag("inward_invoice_num_input")
                )

                OutlinedTextField(
                    value = invoiceDate,
                    onValueChange = {
                        invoiceDate = it
                        validationError = null
                    },
                    label = { Text("Purchase Date *") },
                    placeholder = { Text("YYYY-MM-DD", color = SecondaryMuted) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                showDatePickerDialog = true
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("inward_purchase_date_picker_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = "Pick Purchase Date",
                                tint = ForestGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("inward_date_input")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = {
                        invoiceDate = todayStr
                        validationError = null
                    },
                    label = { Text("Today ($todayStr)", fontSize = 11.sp, color = PrimaryInk) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = WarmOffWhite),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = HairlineBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_date_today_chip")
                )
                AssistChip(
                    onClick = {
                        invoiceDate = yesterdayStr
                        validationError = null
                    },
                    label = { Text("Yesterday", fontSize = 11.sp, color = PrimaryInk) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = WarmOffWhite),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = HairlineBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_date_yesterday_chip")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = vehicleNumber,
                    onValueChange = { vehicleNumber = it },
                    label = { Text("Reefer Van No.") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.weight(1.2f)
                )

                OutlinedTextField(
                    value = temperatureReading,
                    onValueChange = { temperatureReading = it },
                    label = { Text("Van Temp (°C)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = HairlineBorder)
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Select Product, Category & Batch Quantity",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk
            )

            if (allCategoryOptions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (listOf("All") + allCategoryOptions).forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryFilter == cat,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedCategoryFilter = cat
                                val nextFirst = if (cat == "All") products.firstOrNull()
                                else products.firstOrNull { it.matchesCategory(cat) }
                                if (nextFirst != null) {
                                    selectedProductId = nextFirst.id
                                    unitCostInput = String.format(Locale.US, "%.2f", nextFirst.purchaseCost)
                                }
                            },
                            label = { Text(cat, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedCategoryFilter == cat,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inward_category_filter_$cat")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            ExposedDropdownMenuBox(
                expanded = productDropdownExpanded,
                onExpandedChange = { productDropdownExpanded = it }
            ) {
                OutlinedTextField(
                    value = selectedProduct?.let { "${it.name} - ${it.unit} (In Stock: ${it.stockQty})" }
                        ?: "Select Arokya Product",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Arokya Dairy Product *") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productDropdownExpanded) },
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                        .testTag("inward_product_dropdown")
                )
                ExposedDropdownMenu(
                    expanded = productDropdownExpanded,
                    onDismissRequest = { productDropdownExpanded = false },
                    containerColor = PureWhite
                ) {
                    visibleProducts.forEach { prod ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(prod.name, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = PrimaryInk)
                                    Text(
                                        "${prod.category} • Pack: ${prod.unit} • Stock: ${prod.stockQty} • Cost: ₹${prod.purchaseCost}",
                                        fontSize = 11.sp,
                                        color = SecondaryMuted
                                    )
                                }
                            },
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedProductId = prod.id
                                unitCostInput = String.format(Locale.US, "%.2f", prod.purchaseCost)
                                productDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            // Inline Product Category Quick Update Bar for Admin Purchase Entry
            if (selectedProduct != null && allCategoryOptions.isNotEmpty() && onUpdateProductCategory != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Product Category: ${selectedProductCategoryOverride.ifBlank { selectedProduct.category }}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                categoryUpdateMenuExpanded = true
                            },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inward_product_category_btn")
                        ) {
                            Text("Update Category", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            Icon(
                                imageVector = Icons.Outlined.ArrowDropDown,
                                contentDescription = "Change Product Category",
                                tint = ForestGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = categoryUpdateMenuExpanded,
                            onDismissRequest = { categoryUpdateMenuExpanded = false },
                            containerColor = PureWhite
                        ) {
                            allCategoryOptions.forEach { catName ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = catName,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selectedProductCategoryOverride.equals(catName, ignoreCase = true)) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selectedProductCategoryOverride.equals(catName, ignoreCase = true)) ForestGreen else PrimaryInk
                                        )
                                    },
                                    onClick = {
                                        categoryUpdateMenuExpanded = false
                                        AppSoundEffectManager.playClick()
                                        selectedProductCategoryOverride = catName
                                        onUpdateProductCategory(selectedProduct.id, catName)
                                    },
                                    modifier = Modifier.testTag("inward_category_option_$catName")
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Dedicated Batch Number input + auto-batch suggestion chip
            OutlinedTextField(
                value = batchNumberInput,
                onValueChange = {
                    batchNumberInput = it
                    validationError = null
                },
                label = { Text("Batch Number *") },
                placeholder = { Text("e.g. BCH-$compactDate-A1", color = SecondaryMuted) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inward_batch_number_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val skuPrefix = selectedProduct?.sku?.take(3)?.uppercase(Locale.US) ?: "ARO"
                val suggestedBatch = "$skuPrefix-$compactDate-B${consignmentItems.size + 1}"
                AssistChip(
                    onClick = {
                        batchNumberInput = suggestedBatch
                        validationError = null
                    },
                    label = { Text("Use $suggestedBatch", fontSize = 11.sp, color = PrimaryInk) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = WarmOffWhite),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = HairlineBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_batch_autofill_chip")
                )
                AssistChip(
                    onClick = {
                        batchNumberInput = "LOT-$compactDate-AM"
                        validationError = null
                    },
                    label = { Text("LOT-$compactDate-AM", fontSize = 11.sp, color = PrimaryInk) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = WarmOffWhite),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = HairlineBorder),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Explicit Quantity Unit Type Selector (Crates vs Units)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Measure In:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = SecondaryMuted
                )
                FilterChip(
                    selected = selectedUnitType == "Crates",
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedUnitType = "Crates"
                    },
                    label = { Text("Crates", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SoftSage,
                        selectedLabelColor = ForestGreen,
                        containerColor = WarmOffWhite,
                        labelColor = PrimaryInk
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedUnitType == "Crates",
                        borderColor = HairlineBorder,
                        selectedBorderColor = ForestGreen
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_unit_crates_chip")
                )
                FilterChip(
                    selected = selectedUnitType == "Units",
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedUnitType = "Units"
                    },
                    label = { Text("Units (Packs)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SoftSage,
                        selectedLabelColor = ForestGreen,
                        containerColor = WarmOffWhite,
                        labelColor = PrimaryInk
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedUnitType == "Units",
                        borderColor = HairlineBorder,
                        selectedBorderColor = ForestGreen
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inward_unit_units_chip")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Manual Quantity Entry (-1 / Manual Number / +1) + Unit Cost
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val cur = crateCountInput.toIntOrNull() ?: 1
                        crateCountInput = (cur - 1).coerceAtLeast(1).toString()
                        validationError = null
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("inward_qty_dec_btn")
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease quantity by 1", tint = PrimaryInk, modifier = Modifier.size(16.dp))
                    Text("1", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                }

                OutlinedTextField(
                    value = crateCountInput,
                    onValueChange = { raw ->
                        crateCountInput = raw.filter { it.isDigit() }
                        validationError = null
                    },
                    label = { Text("Qty ($selectedUnitType) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inward_crate_count_input")
                )

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val cur = crateCountInput.toIntOrNull() ?: 0
                        crateCountInput = (cur + 1).toString()
                        validationError = null
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("inward_qty_inc_btn")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase quantity by 1", tint = ForestGreen, modifier = Modifier.size(16.dp))
                    Text("1", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = unitCostInput,
                onValueChange = { raw ->
                    unitCostInput = raw.filter { it.isDigit() || it == '.' }
                },
                label = { Text(if (selectedUnitType == "Crates") "Cost / Crate (₹)" else "Cost / Unit (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inward_unit_cost_input")
            )

            selectedProduct?.let { prod ->
                val enteredQty = crateCountInput.toIntOrNull() ?: 0
                val enteredCost = unitCostInput.toDoubleOrNull() ?: prod.purchaseCost
                val lineCost = enteredQty * enteredCost
                val projectedStock = prod.stockQty + enteredQty
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Stock: ${prod.stockQty} → $projectedStock ${selectedUnitType.lowercase(Locale.US)} (+$enteredQty)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                        Text(
                            text = "Line: ₹${String.format(Locale.US, "%.2f", lineCost)}",
                            style = TabularAmountStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                        )
                    }
                }
            }

            validationError?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = CrimsonErrorBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CrimsonError,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("inward_form_validation_error")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    val prod = selectedProduct
                    if (prod == null) {
                        validationError = "No Arokya product available to inward."
                        return@OutlinedButton
                    }
                    val cleanBatch = batchNumberInput.trim()
                    if (cleanBatch.isBlank()) {
                        validationError = "Please enter a batch number."
                        return@OutlinedButton
                    }
                    val count = crateCountInput.toIntOrNull() ?: 0
                    if (count <= 0) {
                        validationError = "Please enter a positive quantity."
                        return@OutlinedButton
                    }
                    val cost = unitCostInput.toDoubleOrNull() ?: prod.purchaseCost
                    validationError = null
                    AppSoundEffectManager.playClick()

                    val existingIdx = consignmentItems.indexOfFirst {
                        it.product.id == prod.id &&
                            it.batchNumber.equals(cleanBatch, ignoreCase = true) &&
                            it.unitType.equals(selectedUnitType, ignoreCase = true)
                    }
                    consignmentItems = if (existingIdx >= 0) {
                        val existing = consignmentItems[existingIdx]
                        consignmentItems.toMutableList().apply {
                            set(
                                existingIdx,
                                existing.copy(
                                    quantityCrates = existing.quantityCrates + count,
                                    unitPurchaseCost = cost,
                                    batchNumber = cleanBatch,
                                    unitType = selectedUnitType
                                )
                            )
                        }
                    } else {
                        consignmentItems + PurchaseCartItem(
                            product = prod,
                            quantityCrates = count,
                            unitPurchaseCost = cost,
                            batchNumber = cleanBatch,
                            unitType = selectedUnitType
                        )
                    }
                    batchNumberInput = "BCH-$compactDate-${String.format(Locale.US, "%02d", consignmentItems.size + 1)}"
                    crateCountInput = "1"
                },
                border = BorderStroke(1.dp, ForestGreen),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("add_item_to_inward_btn")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Batch & Quantity to Manifest", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }

            if (consignmentItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Inward Batch Manifest (${consignmentItems.size} line${if (consignmentItems.size == 1) "" else "s"})",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Spacer(modifier = Modifier.height(8.dp))

                consignmentItems.forEachIndexed { idx, item ->
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("inward_manifest_item_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.product.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = PrimaryInk
                                )
                                Surface(
                                    color = SoftSage,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Batch: ${item.batchNumber} • ${item.unitType}",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = "${item.quantityCrates} ${item.unitType} (${item.product.unit}) @ ₹${item.unitPurchaseCost}/${item.unitType.dropLast(1).lowercase(Locale.US)}",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )
                                Text(
                                    text = "Live Stock: ${item.product.stockQty} → ${item.product.stockQty + item.quantityCrates} (+${item.quantityCrates} ${item.unitType})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForestGreen
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", item.lineTotalCost)}",
                                    style = TabularAmountStyle.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = PrimaryInk
                                    )
                                )
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        consignmentItems = consignmentItems.filterIndexed { i, _ -> i != idx }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("inward_manifest_remove_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove ${item.product.name} batch ${item.batchNumber}",
                                        tint = CrimsonError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total Quantity Inwarded:", fontSize = 12.sp, color = SecondaryMuted)
                            Text("$totalCrates Crates/Units", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryInk)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total Consignment Cost:", fontSize = 12.sp, color = SecondaryMuted)
                            Text(
                                text = "₹${String.format(Locale.US, "%,.2f", totalCost)}",
                                style = TabularAmountStyle.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = ForestGreen
                                )
                            )
                        }
                        currentSupplier?.let { sup ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Supplier Credit Impact:", fontSize = 11.sp, color = SecondaryMuted)
                                Text(
                                    text = "₹${String.format(Locale.US, "%,.2f", sup.outstandingCreditBalance)} → ₹${String.format(Locale.US, "%,.2f", sup.outstandingCreditBalance + totalCost)}",
                                    style = TabularAmountStyle.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = AlertAmber
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val pendingDirectQty = crateCountInput.toIntOrNull() ?: 0
            val effectiveQtyLabel = if (consignmentItems.isNotEmpty()) {
                "$totalCrates Crates/Units"
            } else {
                "$pendingDirectQty $selectedUnitType"
            }

            Button(
                onClick = {
                    val sup = currentSupplier
                    if (sup == null) {
                        validationError = "Please select an Arokya supplier."
                        return@Button
                    }
                    if (invoiceNumber.isBlank()) {
                        validationError = "Please enter an invoice number."
                        return@Button
                    }
                    if (!invoiceDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
                        validationError = "Purchase date must follow YYYY-MM-DD."
                        return@Button
                    }
                    val itemsToSubmit = if (consignmentItems.isNotEmpty()) {
                        consignmentItems
                    } else {
                        val prod = selectedProduct
                        if (prod == null) {
                            validationError = "No Arokya product available to inward."
                            return@Button
                        }
                        val cleanBatch = batchNumberInput.trim()
                        if (cleanBatch.isBlank()) {
                            validationError = "Please enter a batch number."
                            return@Button
                        }
                        val count = crateCountInput.toIntOrNull() ?: 0
                        if (count <= 0) {
                            validationError = "Please enter a positive quantity in crates or units."
                            return@Button
                        }
                        val cost = unitCostInput.toDoubleOrNull() ?: prod.purchaseCost
                        listOf(
                            PurchaseCartItem(
                                product = prod,
                                quantityCrates = count,
                                unitPurchaseCost = cost,
                                batchNumber = cleanBatch,
                                unitType = selectedUnitType
                            )
                        )
                    }
                    validationError = null
                    AppSoundEffectManager.playActionSuccess()
                    val unitSummary = itemsToSubmit.map { it.unitType }.distinct().joinToString("/")
                    val fullNotes = "$consignmentNotes | Unit: $unitSummary | Van: $vehicleNumber | Temp: $temperatureReading | Received by: $receivedByName"
                    onSubmitPurchase(sup, invoiceNumber.trim(), invoiceDate.trim(), itemsToSubmit, fullNotes)
                    consignmentItems = emptyList()
                    invoiceNumber = "HAPL/DEP/$compactDate-${(System.currentTimeMillis() % 1000)}"
                    batchNumberInput = "BCH-$compactDate-01"
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("confirm_inward_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = PureWhite,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving to Firestore...", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                } else {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = PureWhite)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Save Inward to Firestore ($effectiveQtyLabel)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
