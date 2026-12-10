package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Factory
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Store
import com.example.data.model.ShopEntity
import com.example.ui.components.AddShopDialog
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.util.AppSoundEffectManager
import com.example.util.GeminiBusinessAdvisorService
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.example.ui.components.ReportExportDialog
import com.example.util.ReportGeneratorEngine
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.OrderEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.UserRole
import com.example.data.repository.PurchaseCartItem
import com.example.ui.AgencyViewModel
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
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHubScreen(
    viewModel: AgencyViewModel,
    onNavigateToInwardPurchase: (() -> Unit)? = null
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val replacements by viewModel.replacements.collectAsStateWithLifecycle()
    val outboxEvents by viewModel.outboxEvents.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val syncInProgress by viewModel.syncInProgress.collectAsStateWithLifecycle()
    val lastSyncResult by viewModel.lastSyncResult.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()

    var selectedSubTab by remember { mutableIntStateOf(0) }

    val effectiveUser = activeAdminSession ?: currentUser
    val isAdmin = effectiveUser.role == UserRole.ADMIN
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
    ) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedSubTab,
            containerColor = CardSurface,
            contentColor = ForestGreen,
            edgePadding = 12.dp,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(selectedSubTab),
                    color = ForestGreen
                )
            },
            divider = { HorizontalDivider(color = HairlineBorder) }
        ) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedSubTab = 0
                },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = { Text("Arokya Inward Purchases (${purchases.size})") }
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedSubTab = 1
                },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = { Text("Arokya Sales & Profit") }
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedSubTab = 2
                },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = { Text("Retailers & Growth (${shops.size})") }
            )
            Tab(
                selected = selectedSubTab == 3,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedSubTab = 3
                },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = { Text("Cold Chain Returns (${replacements.size})") }
            )
            Tab(
                selected = selectedSubTab == 4,
                onClick = {
                    AppSoundEffectManager.playClick()
                    selectedSubTab = 4
                },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = { Text("Cloud Sync & Backup") }
            )
            if (isAdmin) {
                Tab(
                    selected = selectedSubTab == 5,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedSubTab = 5
                    },
                    selectedContentColor = ForestGreen,
                    unselectedContentColor = SecondaryMuted,
                    text = { Text("Create Staff") }
                )
            }
        }

        when (selectedSubTab) {
            0 -> ArokyaPurchasesTab(isAdmin, suppliers, purchases, products, viewModel, onNavigateToInwardPurchase)
            1 -> ArokyaReportsTab(isAdmin, orders, products, effectiveUser, context)
            2 -> AdminRetailersAndExpansionTab(isAdmin, shops, orders, viewModel)
            3 -> ArokyaReplacementsTab(isAdmin, replacements, viewModel)
            4 -> SyncBackupTab(outboxEvents, syncInProgress, lastSyncResult, auditLogs, viewModel, context)
            5 -> CreateStaffTab(viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArokyaPurchasesTab(
    isAdmin: Boolean,
    suppliers: List<ArokyaSupplierEntity>,
    purchases: List<ArokyaPurchaseInvoiceEntity>,
    products: List<ProductEntity>,
    viewModel: AgencyViewModel,
    onNavigateToInwardPurchase: (() -> Unit)? = null
) {
    var showInwardDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Supplier Header
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Arokya Dairy Suppliers & Stock Inward",
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            fontSize = 15.5.sp
                        )
                        Text(
                            text = "Authorized Supply: Hatsun Agro Product Ltd. (Dairy Plants)",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    if (isAdmin) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                if (onNavigateToInwardPurchase != null) {
                                    onNavigateToInwardPurchase()
                                } else {
                                    showInwardDialog = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inward_stock_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Inward Console", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                suppliers.forEach { sup ->
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.Factory,
                                containerColor = SoftSage,
                                iconTint = ForestGreen,
                                badgeSize = 36.dp,
                                iconSize = 18.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(sup.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryInk)
                                Text("${sup.plantLocation} • Contact: ${sup.contactPerson} (${sup.phone})", fontSize = 11.5.sp, color = SecondaryMuted)
                                Text(
                                    text = "Outstanding Credit: ₹${String.format(Locale.US, "%,.2f", sup.outstandingCreditBalance)} • GSTIN: ${sup.gstin}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AlertAmber
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Inward Purchase Invoices
        item {
            Text(
                text = "Arokya Inward Stock Invoices (${purchases.size})",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = PrimaryInk
            )
        }

        items(purchases, key = { it.id }) { pur ->
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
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
                            color = ForestGreen,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Supplier: ${pur.supplierName}",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                    AppleStatusPill(
                        text = "STOCKED",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Received: ${pur.totalCratesOrUnits} Crates/Units",
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = PrimaryInk
                    )
                    if (isAdmin) {
                        Text(
                            text = "VJ Cost: ₹${String.format(Locale.US, "%.2f", pur.totalPurchaseCost)}",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = ForestGreen
                        )
                    }
                }

                if (pur.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Notes: ${pur.notes}", fontSize = 11.5.sp, color = SecondaryMuted)
                }
            }
        }
    }

    // Inward Arokya Stock Recording Dialog
    if (showInwardDialog && suppliers.isNotEmpty() && products.isNotEmpty()) {
        var selectedSupplier by remember { mutableStateOf(suppliers.first()) }
        var invoiceNum by remember { mutableStateOf("HAPL/INV/${System.currentTimeMillis() % 10000}") }
        var selectedProduct by remember { mutableStateOf(products.first()) }
        val batchDateFormatter = remember { SimpleDateFormat("yyyyMMdd", Locale.US) }
        var batchNumStr by remember {
            mutableStateOf("BCH-${batchDateFormatter.format(Date())}-01")
        }
        var qtyCratesStr by remember { mutableStateOf("30") }
        var notes by remember { mutableStateOf("Chilled van cold chain verified (4°C)") }

        var supExpanded by remember { mutableStateOf(false) }
        var prodExpanded by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showInwardDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Supplier Inward Purchases", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Record batch numbers and quantities to auto-update inventory in real-time in Firestore.", fontSize = 11.5.sp, color = SecondaryMuted)

                    // Supplier dropdown
                    ExposedDropdownMenuBox(expanded = supExpanded, onExpandedChange = { supExpanded = it }) {
                        OutlinedTextField(
                            value = selectedSupplier.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Arokya Supplier") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supExpanded) },
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = supExpanded, onDismissRequest = { supExpanded = false }, containerColor = CardSurface) {
                            suppliers.forEach { s ->
                                DropdownMenuItem(text = { Text(s.name) }, onClick = { selectedSupplier = s; supExpanded = false })
                            }
                        }
                    }

                    OutlinedTextField(
                        value = invoiceNum,
                        onValueChange = { invoiceNum = it },
                        label = { Text("Supplier Invoice # *") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Product dropdown
                    ExposedDropdownMenuBox(expanded = prodExpanded, onExpandedChange = { prodExpanded = it }) {
                        OutlinedTextField(
                            value = "${selectedProduct.name} (${selectedProduct.unit})",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Arokya Product Inwarded") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = prodExpanded) },
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = prodExpanded, onDismissRequest = { prodExpanded = false }, containerColor = CardSurface) {
                            products.forEach { p ->
                                DropdownMenuItem(text = { Text("${p.name} - ${p.unit}") }, onClick = { selectedProduct = p; prodExpanded = false })
                            }
                        }
                    }

                    OutlinedTextField(
                        value = batchNumStr,
                        onValueChange = { batchNumStr = it },
                        label = { Text("Batch Number *") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("inward_dialog_batch_input")
                    )

                    OutlinedTextField(
                        value = qtyCratesStr,
                        onValueChange = { qtyCratesStr = it },
                        label = { Text("Quantity in Crates / Units *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("inward_qty_input")
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Cold Chain Receipt Notes") },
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
                        val qty = qtyCratesStr.toIntOrNull() ?: 0
                        if (qty > 0 && invoiceNum.isNotBlank() && batchNumStr.isNotBlank()) {
                            val items = listOf(
                                PurchaseCartItem(
                                    product = selectedProduct,
                                    quantityCrates = qty,
                                    unitPurchaseCost = selectedProduct.purchaseCost,
                                    batchNumber = batchNumStr.trim()
                                )
                            )
                            viewModel.recordArokyaPurchase(selectedSupplier, invoiceNum, items, notes)
                            showInwardDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Inward & Sync Stock", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showInwardDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }
}

@Composable
fun ArokyaReportsTab(
    isAdmin: Boolean,
    orders: List<OrderEntity>,
    products: List<ProductEntity>,
    currentUser: com.example.data.model.UserEntity,
    context: Context
) {
    var showExportDialog by remember { mutableStateOf(false) }
    var activeReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }

    val totalRevenue = orders.sumOf { it.totalAmount }
    val totalRetailerMargin = orders.sumOf { it.totalRetailerMargin }

    // VJ Agency profit calculated exclusively for Arokya distribution
    val totalEstimatedCost = if (isAdmin) {
        totalRevenue * 0.85
    } else 0.0

    val grossAgencyProfit = if (isAdmin) (totalRevenue - totalEstimatedCost).coerceAtLeast(0.0) else 0.0
    val grossAgencyMarginPercent = if (isAdmin && totalRevenue > 0) (grossAgencyProfit / totalRevenue) * 100 else 0.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Text(
                    text = "VJ Arokya Sales & Revenue Performance",
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    fontSize = 15.5.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Arokya Cash Sales", fontSize = 11.5.sp, color = SecondaryMuted)
                        Text(
                            "₹${String.format(Locale.US, "%.2f", totalRevenue)}",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = ForestGreen
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Retailer Margins Generated", fontSize = 11.5.sp, color = AlertAmber)
                        Text(
                            "₹${String.format(Locale.US, "%.2f", totalRetailerMargin)}",
                            style = TabularAmountStyle,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = AlertAmber
                        )
                    }
                }
            }
        }

        // Admin-Only Financial Performance
        item {
            if (isAdmin) {
                AppleCard(
                    containerColor = AlertAmberBg,
                    borderColor = AlertAmber.copy(alpha = 0.25f),
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = AlertAmber, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Admin-Only VJ Arokya Margin & Profit Report",
                            fontWeight = FontWeight.SemiBold,
                            color = AlertAmber,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Arokya Factory Purchase Cost:", fontSize = 11.sp, color = AlertAmber)
                            Text("₹${String.format(Locale.US, "%.2f", totalEstimatedCost)}", style = TabularAmountStyle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("VJ Gross Distribution Profit:", fontSize = 11.sp, color = AlertAmber)
                            Text("₹${String.format(Locale.US, "%.2f", grossAgencyProfit)}", style = TabularAmountStyle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = ForestGreen)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "VJ Operating Margin: ${String.format(Locale.US, "%.1f", grossAgencyMarginPercent)}% • Hidden from all delivery staff",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = AlertAmber
                    )
                }
            } else {
                AppleCard(
                    containerColor = CardSurface,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = SecondaryMuted)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Arokya factory purchase costs and VJ distribution margins are strictly confidential to the Owner/Admin.",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            }
        }

        // Product-wise stock & margin snapshot table
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Text(
                    text = "Arokya Cold Store Inventory & Retailer Margin Summary",
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    fontSize = 14.5.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                products.forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.5f)) {
                            Text(p.name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            Text("${p.unit} • Stock: ${p.stockQty} crates", fontSize = 11.sp, color = SecondaryMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("VJ Rate: ₹${p.sellingPrice}", style = TabularAmountStyle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            Text("Margin: ₹${p.retailerMarginPerUnit} (${String.format(Locale.US, "%.1f", p.retailerMarginPercentage)}%)", fontSize = 11.sp, color = AlertAmber)
                        }
                    }
                    HorizontalDivider(color = HairlineBorder, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }

        // Export Actions (PDF / Excel)
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Text(
                    text = "Official Report Downloads (PDF & Excel)",
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    fontSize = 14.5.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Download formatted vector PDF documents or Excel spreadsheets for WhatsApp sharing, printing, or accounting.",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            activeReportPayload = ReportGeneratorEngine.buildOrdersReportPayload(orders, currentUser)
                            showExportDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_sales_report_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sales Register", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            activeReportPayload = ReportGeneratorEngine.buildProductCatalogReportPayload(products, currentUser)
                            showExportDialog = true
                        },
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardSurface, contentColor = ForestGreen),
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_inventory_report_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Inventory & Price", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        activeReportPayload?.let { payload ->
            ReportExportDialog(
                payload = payload,
                currentUser = currentUser,
                onDismiss = {
                    showExportDialog = false
                    activeReportPayload = null
                }
            )
        }
    }
}

@Composable
fun ArokyaReplacementsTab(
    isAdmin: Boolean,
    replacements: List<ReturnReplacementEntity>,
    viewModel: AgencyViewModel
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AppleCard(
                containerColor = AlertAmberBg,
                borderColor = AlertAmber.copy(alpha = 0.25f),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 14.dp
            ) {
                Text(
                    text = "Mandatory Policy: Admin Approval for Dairy Leakages / Defects",
                    fontWeight = FontWeight.SemiBold,
                    color = AlertAmber,
                    fontSize = 13.5.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Replacement against an already-paid original bill must NOT generate additional sales revenue or cash collection. Approval deducts cold chain replacement inventory only.",
                    fontSize = 11.5.sp,
                    color = PrimaryInk.copy(alpha = 0.8f)
                )
            }
        }

        if (replacements.isEmpty()) {
            item {
                AppleCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Text(
                        text = "No dairy return or replacement requests logged.",
                        fontSize = 13.sp,
                        color = SecondaryMuted
                    )
                }
            }
        }

        items(replacements, key = { it.id }) { rep ->
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(rep.id, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    AppleStatusPill(
                        text = rep.status,
                        containerColor = when (rep.status) {
                            "APPROVED" -> SoftSage
                            "REJECTED" -> CrimsonErrorBg
                            else -> AlertAmberBg
                        },
                        contentColor = when (rep.status) {
                            "APPROVED" -> ForestGreen
                            "REJECTED" -> CrimsonError
                            else -> AlertAmber
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Retailer: ${rep.shopName} (Original Bill: ${rep.originalOrderId})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Arokya Item to Replace: ${rep.quantity}x ${rep.productName}",
                    fontSize = 12.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Reason: ${rep.reason}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
                Text(
                    text = "Cash Generated: ₹0.00 (Mandatory Zero Revenue Rule)",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreen
                )

                if (rep.status == "PENDING_APPROVAL") {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = HairlineBorder)

                    if (isAdmin) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.approveReplacement(rep.id, false) },
                                border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Reject", color = CrimsonError, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { viewModel.approveReplacement(rep.id, true) },
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("approve_replacement_${rep.id}")
                            ) {
                                Text("Approve & Adjust Crate Stock", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        Text(
                            text = "Awaiting VJ Admin Review & Cold Chain Approval.",
                            fontSize = 11.5.sp,
                            color = AlertAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}


@Composable
fun SyncBackupTab(
    outboxEvents: List<com.example.data.model.SyncOutboxEntity>,
    syncInProgress: Boolean,
    lastSyncResult: com.example.data.repository.SyncResult?,
    auditLogs: List<com.example.data.model.AuditLogEntity>,
    viewModel: AgencyViewModel,
    context: Context
) {
    var backupStatusText by remember { mutableStateOf<String?>(null) }
    val hubCoroutineScope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cloud Run / PostgreSQL Sync Card
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VJ Offline Outbox & Firestore Live",
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Pending Events: ${outboxEvents.count { it.status == "PENDING" || it.status == "RETRY" }} • Total: ${outboxEvents.size}",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { viewModel.triggerCloudSync() },
                        enabled = !syncInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("trigger_sync_btn")
                    ) {
                        if (syncInProgress) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = PureWhite, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Sync Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                lastSyncResult?.let { res ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = res.message,
                            fontSize = 12.sp,
                            color = ForestGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // Backup & Recovery Card
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Text(
                    text = "VJ Backup & Recovery Verification",
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Creates full JSON snapshot of local VJ Arokya state with checksum validation.",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            hubCoroutineScope.launch {
                                val (sha256, totalRecords, ordersSummary) = viewModel.verifyLocalSnapshotChecksum()
                                backupStatusText = "SHA-256 Verified (${sha256.take(12)}...) • $totalRecords records ($ordersSummary) Integrity OK."
                                Toast.makeText(context, "VJ Backup SHA-256 verified ($totalRecords records)!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("verify_backup_btn")
                    ) {
                        Text("Verify SHA-256", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = { viewModel.backupToGoogleDriveNow() },
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardSurface, contentColor = ForestGreen),
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_hub_upload_drive")
                    ) {
                        Text("Backup to Drive", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                backupStatusText?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, fontSize = 11.5.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Outbox Events List
        item {
            Text(
                text = "Recent Sync Outbox Events",
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = PrimaryInk
            )
        }

        items(outboxEvents.take(10), key = { it.id }) { ev ->
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 12.dp,
                contentPadding = 12.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(ev.eventType, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = ForestGreen)
                    AppleStatusPill(
                        text = ev.status,
                        containerColor = if (ev.status == "SYNCED") SoftSage else AlertAmberBg,
                        contentColor = if (ev.status == "SYNCED") ForestGreen else AlertAmber
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Entity: ${ev.entityId} • Key: ${ev.idempotencyKey.take(24)}...",
                    fontSize = 10.5.sp,
                    color = SecondaryMuted
                )
            }
        }
    }
}

@Composable
fun CreateStaffTab(viewModel: AgencyViewModel) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var route by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppleCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp
        ) {
            Text(
                text = "VJ Admin Account Creation: New Delivery Staff",
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk,
                fontSize = 15.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Staff accounts deliver Arokya milk and curd to retail points, collect cash, and perform daily closing. Purchase costs & VJ margins remain hidden.",
                fontSize = 11.5.sp,
                color = SecondaryMuted
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Staff Full Name *") },
                singleLine = true,
                colors = AgencyInputDefaults.inputColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Mobile Phone Number *") },
                singleLine = true,
                colors = AgencyInputDefaults.inputColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text("4-Digit Login PIN *") },
                singleLine = true,
                colors = AgencyInputDefaults.inputColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = route,
                onValueChange = { route = it },
                label = { Text("Assigned Arokya Delivery Beat *") },
                placeholder = { Text("e.g. Route 3: Morning Express Beat", color = SecondaryMuted) },
                singleLine = true,
                colors = AgencyInputDefaults.inputColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            ApplePrimaryButton(
                text = "Create Authorized Delivery Staff Account",
                onClick = {
                    viewModel.createStaffAccount(name, phone, pin, route)
                    name = ""
                    phone = ""
                    pin = ""
                    route = ""
                },
                enabled = name.isNotBlank() && phone.isNotBlank() && pin.length >= 4,
                leadingIcon = Icons.Outlined.PersonAdd,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_staff_btn")
            )
        }
    }
}

/**
 * Dedicated Admin Retailers & Customer Growth Tab.
 * Integrates Add New Shop dialog, Gemini AI market expansion advisor,
 * and complete customer onboarding directory.
 */
@Composable
fun AdminRetailersAndExpansionTab(
    isAdmin: Boolean,
    shops: List<ShopEntity>,
    orders: List<OrderEntity>,
    viewModel: AgencyViewModel
) {
    val coroutineScope = rememberCoroutineScope()
    var showAddShopDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedBeatFilter by remember { mutableStateOf("ALL") }

    // Gemini Strategy State
    var isGeneratingStrategy by remember { mutableStateOf(false) }
    var geminiStrategyText by remember { mutableStateOf<String?>(null) }
    var strategyError by remember { mutableStateOf<String?>(null) }

    val distinctRoutes = shops.map { it.route }.distinct()
    val filteredShops = shops.filter { shop ->
        (selectedBeatFilter == "ALL" || shop.route == selectedBeatFilter) &&
        (shop.name.contains(searchQuery, ignoreCase = true) ||
         shop.ownerName.contains(searchQuery, ignoreCase = true) ||
         shop.phone.contains(searchQuery) ||
         shop.address.contains(searchQuery, ignoreCase = true))
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Customer Expansion Banner & Add Shop CTA
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Retailer Base & Customer Growth",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${shops.size} Active Customer Accounts across ${distinctRoutes.size} Beats",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showAddShopDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_add_shop_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add New Shop", fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Adding more retail points (tea stalls, bakeries, grocery stores) directly accelerates daily crate volume and increases distributor cash velocity.",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        // Gemini AI Growth Advisor Card
        item {
            AppleCard(
                containerColor = CardSurface,
                borderColor = ForestGreen.copy(alpha = 0.28f),
                modifier = Modifier.fillMaxWidth(),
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
                            icon = Icons.Outlined.AutoAwesome,
                            containerColor = SoftSage,
                            iconTint = ForestGreen,
                            badgeSize = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Gemini AI Customer Acquisition Advisor",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Powered by Gemini Flash • Firebase AI Logic",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            isGeneratingStrategy = true
                            strategyError = null
                            coroutineScope.launch {
                                try {
                                    val advice = GeminiBusinessAdvisorService.generateExpansionStrategy(
                                        totalShops = shops.size,
                                        routes = distinctRoutes,
                                        totalOrdersCount = orders.size
                                    )
                                    geminiStrategyText = advice
                                    AppSoundEffectManager.playActionSuccess()
                                } catch (e: Exception) {
                                    strategyError = "Strategy generation error: ${e.message}"
                                } finally {
                                    isGeneratingStrategy = false
                                }
                            }
                        },
                        enabled = !isGeneratingStrategy,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("generate_gemini_growth_btn")
                    ) {
                        if (isGeneratingStrategy) {
                            CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Analyzing...", fontSize = 11.5.sp)
                        } else {
                            Text(if (geminiStrategyText == null) "Generate Plan" else "Refresh Plan", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                geminiStrategyText?.let { strategy ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = strategy,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = PrimaryInk
                            )
                        }
                    }
                }

                strategyError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = err, color = CrimsonError, fontSize = 11.5.sp)
                }
            }
        }

        // Search & Beat Filters
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search by shop name, owner, phone, or area...", color = SecondaryMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth().testTag("admin_shop_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val filterChips = listOf("ALL") + distinctRoutes
                    filterChips.forEach { chipRoute ->
                        val isSelected = selectedBeatFilter == chipRoute
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedBeatFilter = chipRoute
                            },
                            label = {
                                Text(
                                    text = if (chipRoute == "ALL") "All Beats (${shops.size})" else chipRoute.take(18) + "..",
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = CardSurface,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = HairlineBorder
                            )
                        )
                    }
                }
            }
        }

        // Retailer Directory List
        items(filteredShops, key = { it.id }) { shop ->
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.Store,
                            containerColor = SoftSage,
                            iconTint = ForestGreen,
                            badgeSize = 36.dp,
                            iconSize = 18.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = shop.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Proprietor: ${shop.ownerName}",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    AppleStatusPill(
                        text = "ACTIVE",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Phone, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = shop.phone,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Icon(Icons.Outlined.Place, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = shop.address,
                        fontSize = 12.sp,
                        color = SecondaryMuted,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                AppleStatusPill(
                    text = "Beat: ${shop.route}",
                    containerColor = AlertAmberBg,
                    contentColor = AlertAmber
                )
            }
        }
    }

    // Add Shop Dialog instance for Admin panel
    AddShopDialog(
        isOpen = showAddShopDialog,
        initialRoute = distinctRoutes.firstOrNull() ?: "Route 1: Central Bazaar & Station Beat",
        availableRoutes = distinctRoutes,
        existingShops = shops,
        onDismiss = { showAddShopDialog = false },
        onShopRegistered = { name, owner, phone, address, route ->
            viewModel.registerNewShop(name, owner, phone, address, route)
            showAddShopDialog = false
        }
    )
}

