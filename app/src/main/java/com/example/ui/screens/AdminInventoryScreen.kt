package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import com.example.ui.components.AdminProductEditorDialog
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.CategoryManagementDialog
import com.example.ui.components.ManageProductVariantsDialog
import com.example.ui.components.ResponsiveTwoPaneRow
import com.example.ui.ProductBatchPriceUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.theme.AgencyInputDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProductEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.ui.theme.agencyColors
import androidx.compose.ui.text.style.TextOverflow
import com.example.util.AppSoundEffectManager
import java.util.Locale

/**
 * Admin Inventory Management Screen featuring an interactive Inline Pricing Grid
 * for editing unit prices, tray pricing, purchase rates, and MRP for all Arokya dairy products.
 *
 * Requirements:
 * 1. Immediate live update for all new bills today across all devices.
 * 2. Inline Grid Table with direct cell editing for tray price, pouch price, purchase cost, and MRP.
 * 3. Dynamic margin calculations (Retailer Margin & VJ Agency Margin).
 * 4. Inward stock adjustment (+ / - crates and pouches).
 * 5. Instant cloud push to Firebase Firestore inventory collection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminInventoryScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val products by viewModel.products.collectAsStateWithLifecycle()
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val variantsByProduct = remember(variants) { variants.groupBy { it.productId } }
    val roomCategories by viewModel.categories.collectAsStateWithLifecycle()
    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val isFirestoreConnected by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()
    val liveSnapshotStatus by viewModel.liveSnapshotStatus.collectAsStateWithLifecycle()
    val outboxEvents by viewModel.outboxEvents.collectAsStateWithLifecycle()
    val pendingSyncCount = remember(outboxEvents) {
        outboxEvents.count {
            it.status != "SYNCED" && (
                it.eventType.contains("PRODUCT", ignoreCase = true) ||
                    it.eventType.contains("STOCK", ignoreCase = true) ||
                    it.eventType.contains("PRICE", ignoreCase = true) ||
                    it.eventType.contains("PURCHASE", ignoreCase = true)
                )
        }
    }
    val assignableCategories = remember(products, roomCategories) {
        (roomCategories.map { it.name } + products.flatMap { it.categoryList })
            .filter { !it.equals("All", ignoreCase = true) && it.isNotBlank() }
            .distinct()
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var isGridView by remember { mutableStateOf(true) } // Default to Inline Grid Table view
    var showCategoryManagerDialog by remember { mutableStateOf(false) }

    // In-memory draft changes for inline grid cells: productId -> DraftRow
    val draftPurchaseCosts = remember { mutableStateMapOf<String, String>() }
    val draftRetailerRates = remember { mutableStateMapOf<String, String>() }
    val draftMrpRates = remember { mutableStateMapOf<String, String>() }
    val draftSinglePouchRates = remember { mutableStateMapOf<String, String>() }
    val draftStockAdditions = remember { mutableStateMapOf<String, Int>() }
    val draftStockInputTexts = remember { mutableStateMapOf<String, String>() }
    val savedProductFeedback = remember { mutableStateMapOf<String, Long>() }
    var categoryDropdownProductId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(savedProductFeedback.size, savedProductFeedback.values.maxOrNull()) {
        if (savedProductFeedback.isNotEmpty()) {
            delay(3100L)
            val cutoff = System.currentTimeMillis() - 3000L
            savedProductFeedback.entries.removeAll { it.value <= cutoff }
        }
    }

    var editingProductModal by remember { mutableStateOf<ProductEntity?>(null) }
    var managingVariantsProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showAddProductDialog by remember { mutableStateOf(false) }
    var editingFullProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var pendingDeleteProduct by remember { mutableStateOf<ProductEntity?>(null) }

    val hasArchivedProducts = remember(products) { products.any { it.isArchived } }
    val categories = remember(products, roomCategories, hasArchivedProducts) {
        val base = (listOf("All") + roomCategories.map { it.name } + products.filter { !it.isArchived }.flatMap { it.categoryList }).distinct()
        if (hasArchivedProducts) base + "Archived" else base
    }

    val filteredProducts = remember(products, searchQuery, selectedCategory) {
        products.filter { p ->
            val matchesArchiveFilter = if (selectedCategory == "Archived") p.isArchived else !p.isArchived
            val matchesCat = selectedCategory == "Archived" || p.matchesCategory(selectedCategory)
            val matchesQuery = searchQuery.isBlank() ||
                    p.name.contains(searchQuery, ignoreCase = true) ||
                    p.sku.contains(searchQuery, ignoreCase = true) ||
                    p.category.contains(searchQuery, ignoreCase = true)
            matchesArchiveFilter && matchesCat && matchesQuery
        }
    }

    val totalCratesStock = remember(products) { products.sumOf { it.stockQty } }
    val totalStockValuation = remember(products) { products.sumOf { it.stockQty * it.purchaseCost } }

    // Derive list of products with uncommitted draft changes
    val dirtyProductUpdates by remember(products) {
        derivedStateOf {
            products.mapNotNull { product ->
                val pouchesPerTray = product.safeTrayCount
                val draftCost = draftPurchaseCosts[product.id]
                val draftRetailer = draftRetailerRates[product.id]
                val draftMrp = draftMrpRates[product.id]
                val draftAddStock = draftStockAdditions[product.id] ?: 0

                val costVal = draftCost?.toDoubleOrNull() ?: product.purchaseCost
                val retailerVal = draftRetailer?.toDoubleOrNull() ?: product.sellingPrice
                val mrpVal = draftMrp?.toDoubleOrNull() ?: product.mrp

                val isCostChanged = draftCost != null && draftCost.toDoubleOrNull()?.let { abs(it - product.purchaseCost) > 0.005 } == true
                val isRetailerChanged = draftRetailer != null && draftRetailer.toDoubleOrNull()?.let { abs(it - product.sellingPrice) > 0.005 } == true
                val isMrpChanged = draftMrp != null && draftMrp.toDoubleOrNull()?.let { abs(it - product.mrp) > 0.005 } == true
                val isStockChanged = draftAddStock != 0

                if (isCostChanged || isRetailerChanged || isMrpChanged || isStockChanged) {
                    ProductBatchPriceUpdate(
                        productId = product.id,
                        mrp = mrpVal,
                        sellingPrice = retailerVal,
                        purchaseCost = costVal,
                        addStockQuantity = draftAddStock
                    )
                } else null
            }
        }
    }

    var isBatchSaving by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .testTag("admin_inventory_screen"),
        contentPadding = PaddingValues(bottom = 48.dp)
    ) {
        // Top Header
        item {
            Surface(
                color = MaterialTheme.agencyColors.topBarContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 18.dp, start = 16.dp, end = 16.dp)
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
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("inventory_back_btn")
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
                                    text = "INVENTORY & PRICING GRID",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                AppleStatusPill(
                                    text = "ADMIN",
                                    containerColor = AlertAmberBg,
                                    contentColor = AlertAmber
                                )
                            }
                            Text(
                                text = "Arokya Cold Store • Tray & Unit Rates • MRP • Live Update",
                                fontSize = 11.sp,
                                color = LightSoftSage,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Live Sync Status Pill (Synced / Syncing / Offline)
                        val isLiveSynced = liveSnapshotStatus.productsLive || isFirestoreConnected
                        Surface(
                            color = if (isLiveSynced) ForestGreenDark else AlertAmberBg,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable {
                                AppSoundEffectManager.playClick()
                                viewModel.triggerRealtimePoll()
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CloudSync,
                                    contentDescription = "Sync status",
                                    tint = if (isLiveSynced) LightSoftSage else AlertAmber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = when {
                                        isLiveSynced && pendingSyncCount == 0 -> "Synced"
                                        pendingSyncCount > 0 -> "Queued ($pendingSyncCount)"
                                        else -> "Offline"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isLiveSynced) PureWhite else AlertAmber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Aggregate Summary KPI Cards (wraps cleanly on narrow screens < 360dp)
                    ResponsiveTwoPaneRow(
                        spacing = 10.dp,
                        first = { cardMod ->
                            Surface(
                                color = ForestGreenDark,
                                shape = RoundedCornerShape(12.dp),
                                modifier = cardMod
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "TOTAL COLD STOCK",
                                        fontSize = 10.sp,
                                        color = LightSoftSage,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "$totalCratesStock Crates",
                                        style = TabularAmountStyle,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${products.size} Arokya Products",
                                        fontSize = 10.5.sp,
                                        color = PureWhite.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        second = { cardMod ->
                            Surface(
                                color = ForestGreenDark,
                                shape = RoundedCornerShape(12.dp),
                                modifier = cardMod
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "STOCK VALUATION",
                                        fontSize = 10.sp,
                                        color = LightSoftSage,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "₹${"%,.0f".format(totalStockValuation)}",
                                        style = TabularAmountStyle,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Factory Purchase Cost Basis",
                                        fontSize = 10.5.sp,
                                        color = PureWhite.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }

        // Live Update Notice Banner
        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Immediate Live Update Active: Editing and saving any tray, pouch, or MRP rate immediately updates all new shop delivery bills across all 4 delivery devices.",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Search, Filters & View Toggle (Inline Grid vs Cards)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Arokya SKU, milk or curd...", fontSize = 12.5.sp, color = SecondaryMuted) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inventory_search_input")
                    )

                    // View Mode Toggle Button
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            isGridView = !isGridView
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isGridView) SoftSage else PureWhite,
                            contentColor = ForestGreen
                        ),
                        border = BorderStroke(1.dp, if (isGridView) ForestGreen.copy(alpha = 0.35f) else HairlineBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("toggle_inventory_view_mode")
                    ) {
                        Icon(
                            if (isGridView) Icons.Outlined.TableChart else Icons.Outlined.GridView,
                            contentDescription = null,
                            tint = ForestGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            if (isGridView) "Grid Table" else "Cards View",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Category Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val isCatSelected = selectedCategory == cat
                        FilterChip(
                            selected = isCatSelected,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                selectedCategory = cat
                            },
                            label = { Text(cat.removePrefix("Arokya "), fontSize = 11.5.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = CardSurface,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isCatSelected,
                                borderColor = HairlineBorder
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Admin Catalog Actions: Add Product, Categories, Sync CSV
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showAddProductDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_add_product_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Product", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Product", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showCategoryManagerDialog = true
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSurface,
                            contentColor = ForestGreen
                        ),
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_open_category_manager")
                    ) {
                        Text("Categories", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.syncCsvCatalogToCloudNow()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SoftSage,
                            contentColor = ForestGreen
                        ),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_sync_csv_catalog_btn")
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = "Sync CSV", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sync CSV", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // =====================================================================
        // VIEW MODE 1: INLINE PRICING GRID TABLE (Interactive & Editable)
        // =====================================================================
        if (isGridView) {
            // Sticky Save All & Live Broadcast Bar (Highlights whenever prices are edited)
            item {
                AppleCard(
                    containerColor = if (dirtyProductUpdates.isNotEmpty()) AlertAmberBg else PureWhite,
                    borderColor = if (dirtyProductUpdates.isNotEmpty()) AlertAmber.copy(alpha = 0.45f) else HairlineBorder,
                    cornerRadius = 14.dp,
                    contentPadding = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("inventory_save_all_bar")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.Bolt,
                                    contentDescription = null,
                                    tint = if (dirtyProductUpdates.isNotEmpty()) AlertAmber else ForestGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (dirtyProductUpdates.isNotEmpty()) {
                                        "${dirtyProductUpdates.size} Rate Changes Pending Live Sync"
                                    } else {
                                        "All Product Rates Synced Live"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = if (dirtyProductUpdates.isNotEmpty()) AlertAmber else PrimaryInk
                                )
                            }
                            Text(
                                text = "Auto-calculates Loose Pouch ↔ Crate Tray rates simultaneously",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val targetUpdates = dirtyProductUpdates.toList()
                                if (targetUpdates.isNotEmpty() && !isBatchSaving) {
                                    val invalid = targetUpdates.firstOrNull {
                                        it.purchaseCost < 0.0 || it.sellingPrice < 0.0 || it.mrp < 0.0 || (it.mrp > 0.0 && it.sellingPrice > it.mrp)
                                    }
                                    if (invalid != null) {
                                        val badName = products.find { it.id == invalid.productId }?.name ?: invalid.productId
                                        viewModel.showSecurityAlert("Invalid rates for $badName: prices cannot be negative and Retailer Rate cannot exceed MRP.")
                                        return@Button
                                    }
                                    isBatchSaving = true
                                    AppSoundEffectManager.playActionSuccess()
                                    viewModel.updateMultipleProductPricings(
                                        updates = targetUpdates,
                                        onSuccess = {
                                            isBatchSaving = false
                                            targetUpdates.forEach { u ->
                                                savedProductFeedback[u.productId] = System.currentTimeMillis()
                                                draftStockAdditions.remove(u.productId)
                                                draftStockInputTexts.remove(u.productId)
                                                draftRetailerRates.remove(u.productId)
                                                draftSinglePouchRates.remove(u.productId)
                                                draftMrpRates.remove(u.productId)
                                                draftPurchaseCosts.remove(u.productId)
                                            }
                                        },
                                        onError = {
                                            isBatchSaving = false
                                        }
                                    )
                                }
                            },
                            enabled = dirtyProductUpdates.isNotEmpty() && !isBatchSaving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (dirtyProductUpdates.isNotEmpty()) ForestGreen else HairlineBorder,
                                contentColor = if (dirtyProductUpdates.isNotEmpty()) PureWhite else SecondaryMuted
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_all_rates_btn")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                if (isBatchSaving) "BROADCASTING..." else if (dirtyProductUpdates.isNotEmpty()) "SAVE ALL (${dirtyProductUpdates.size})" else "RATES LIVE",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            item {
                AppleCard(
                    cornerRadius = 16.dp,
                    contentPadding = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("inventory_inline_grid_table")
                ) {
                    val horizontalScroll = rememberScrollState()

                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Table Title & Tip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(WarmOffWhite)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.TableChart, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Arokya Product Pricing & Inward Stock Grid",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = PrimaryInk
                                )
                            }
                            Text(
                                "Scroll horizontally to edit rates",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        HorizontalDivider(color = HairlineBorder)

                        // Scrollable Grid Table
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(horizontalScroll)
                        ) {
                            // Table Header Row
                            Row(
                                modifier = Modifier
                                    .background(ForestGreen)
                                    .padding(vertical = 10.dp, horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("PRODUCT / SKU", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = PureWhite, modifier = Modifier.width(170.dp))
                                Text("PURCHASE RATE\n(₹/Crate)", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = LightSoftSage, textAlign = TextAlign.Center, modifier = Modifier.width(115.dp))
                                Text("RETAILER RATE\n(₹/Crate)", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = PureWhite, textAlign = TextAlign.Center, modifier = Modifier.width(115.dp))
                                Text("SINGLE POUCH\n(₹/Unit)", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = PureWhite, textAlign = TextAlign.Center, modifier = Modifier.width(115.dp))
                                Text("MRP PRICE\n(₹/Crate)", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = PureWhite, textAlign = TextAlign.Center, modifier = Modifier.width(115.dp))
                                Text("RETAILER\nMARGIN", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = LightSoftSage, textAlign = TextAlign.Center, modifier = Modifier.width(90.dp))
                                Text("AGENCY\nMARGIN", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = LightSoftSage, textAlign = TextAlign.Center, modifier = Modifier.width(90.dp))
                                Text("COLD STOCK\n(Inward + / -)", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = PureWhite, textAlign = TextAlign.Center, modifier = Modifier.width(168.dp))
                                Text("ACTION", fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = PureWhite, textAlign = TextAlign.Center, modifier = Modifier.width(128.dp))
                            }

                            HorizontalDivider(color = HairlineBorder)

                            // Table Data Rows (each row isolated in its own composable scope for zero-lag typing)
                            filteredProducts.forEachIndexed { index, product ->
                                key(product.id) {
                                    AdminInventoryGridRow(
                                        index = index,
                                        product = product,
                                        productVariants = variantsByProduct[product.id].orEmpty(),
                                        assignableCategories = assignableCategories,
                                        isCategoryDropdownOpen = categoryDropdownProductId == product.id,
                                        isSavedRecently = savedProductFeedback.containsKey(product.id),
                                        draftPurchaseCosts = draftPurchaseCosts,
                                        draftRetailerRates = draftRetailerRates,
                                        draftSinglePouchRates = draftSinglePouchRates,
                                        draftMrpRates = draftMrpRates,
                                        draftStockAdditions = draftStockAdditions,
                                        draftStockInputTexts = draftStockInputTexts,
                                        onToggleCategoryDropdown = { open ->
                                            categoryDropdownProductId = if (open) product.id else null
                                        },
                                        onSelectCategory = { catName ->
                                            categoryDropdownProductId = null
                                            viewModel.updateProductCategory(product.id, catName)
                                        },
                                        onManageVariants = { managingVariantsProduct = product },
                                        onShowAlert = { msg -> viewModel.showSecurityAlert(msg) },
                                        onSaveRow = { mrpVal, retailerVal, costVal, draftAddStock ->
                                            viewModel.updateProductPricingAndStock(
                                                productId = product.id,
                                                mrp = mrpVal,
                                                sellingPrice = retailerVal,
                                                purchaseCost = costVal,
                                                addStockQuantity = draftAddStock,
                                                onSuccess = {
                                                    savedProductFeedback[product.id] = System.currentTimeMillis()
                                                    draftStockAdditions.remove(product.id)
                                                    draftStockInputTexts.remove(product.id)
                                                    draftRetailerRates.remove(product.id)
                                                    draftSinglePouchRates.remove(product.id)
                                                    draftMrpRates.remove(product.id)
                                                    draftPurchaseCosts.remove(product.id)
                                                }
                                            )
                                        },
                                        onEditProduct = { editingFullProduct = product },
                                        onDeleteProduct = { pendingDeleteProduct = product }
                                    )
                                    HorizontalDivider(color = HairlineBorder)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // =====================================================================
            // VIEW MODE 2: CARD-BASED VIEW
            // =====================================================================
            items(filteredProducts, key = { it.id }) { product ->
                val pouchesPerTray = product.safeTrayCount
                val singlePouchSellingPrice = product.sellingPrice / pouchesPerTray.toDouble()
                val singlePouchMrp = product.mrp / pouchesPerTray.toDouble()
                val singlePouchCost = product.purchaseCost / pouchesPerTray.toDouble()

                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .testTag("inventory_card_${product.id}"),
                    contentPadding = 16.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = product.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "SKU: ${product.sku} • ${product.unit} ($pouchesPerTray units/crate)",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                            if (!product.isRateConfigured) {
                                Spacer(modifier = Modifier.height(4.dp))
                                AppleStatusPill(
                                    text = "Rate Pending",
                                    containerColor = AlertAmberBg,
                                    contentColor = AlertAmber
                                )
                            }
                        }

                        // Stock Badge
                        Surface(
                            color = if (product.stockQty > 20) SoftSage else AlertAmberBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.End,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${product.stockQty} Crates",
                                    style = TabularAmountStyle,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (product.stockQty > 20) ForestGreen else AlertAmber
                                )
                                Text(
                                    text = "${product.stockQty * pouchesPerTray} Pouches",
                                    fontSize = 9.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = HairlineBorder)
                    Spacer(modifier = Modifier.height(10.dp))

                    // Pricing Matrix (Single Pouch vs Tray/Crate)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("PURCHASE RATE", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = SecondaryMuted)
                            Text("₹${String.format(Locale.US, "%.2f", product.purchaseCost)} /crate", style = TabularAmountStyle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            Text("₹${String.format(Locale.US, "%.2f", singlePouchCost)} /pouch", fontSize = 10.sp, color = SecondaryMuted)
                        }

                        Column {
                            Text("RETAILER RATE", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            Text("₹${String.format(Locale.US, "%.2f", product.sellingPrice)} /crate", style = TabularAmountStyle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            Text("₹${String.format(Locale.US, "%.2f", singlePouchSellingPrice)} /pouch", fontSize = 10.sp, color = ForestGreen)
                        }

                        Column {
                            Text("MRP PRICE", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = SecondaryMuted)
                            Text("₹${String.format(Locale.US, "%.2f", product.mrp)} /crate", style = TabularAmountStyle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            Text("₹${String.format(Locale.US, "%.2f", singlePouchMrp)} /pouch", fontSize = 10.sp, color = SecondaryMuted)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Calculated Profit Margin Bar
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Agency Margin: ₹${String.format(Locale.US, "%.2f", product.agencyMarginPerUnit)} (${String.format(Locale.US, "%.1f", product.agencyMarginPercentage)}%)",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                            Text(
                                text = "Retailer Margin: ₹${String.format(Locale.US, "%.2f", product.retailerMarginPerUnit)} (${String.format(Locale.US, "%.1f", product.retailerMarginPercentage)}%)",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = SecondaryMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val cardVariants = variantsByProduct[product.id].orEmpty()
                    if (cardVariants.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cardVariants.forEach { v ->
                                Surface(
                                    color = SoftSage,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, HairlineBorder)
                                ) {
                                    Text(
                                        text = "${v.attributeValue} • ${v.sku} (${v.stockQty})",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // Action Buttons: Edit Config + Quick Stock/Rate + Variants + Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                editingFullProduct = product
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .testTag("edit_product_${product.id}")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("EDIT CONFIG", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                editingProductModal = product
                            },
                            border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = CardSurface, contentColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("STOCK/RATE", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                pendingDeleteProduct = product
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("admin_delete_card_btn_${product.id}")
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete product", tint = CrimsonError)
                        }
                    }
                }
            }
        }
    }

    // Modal: Detailed Single Product Price & Stock Editor Dialog
    editingProductModal?.let { modalProd ->
        val product = products.find { it.id == modalProd.id } ?: modalProd
        val pouchesPerTray = product.safeTrayCount

        var mrpInput by remember(product.id) { mutableStateOf(product.mrp.toString()) }
        var sellingPriceInput by remember(product.id) { mutableStateOf(product.sellingPrice.toString()) }
        var purchaseCostInput by remember(product.id) { mutableStateOf(product.purchaseCost.toString()) }
        var singlePouchInput by remember(product.id) { mutableStateOf(String.format(Locale.US, "%.2f", product.sellingPrice / pouchesPerTray)) }
        var stockAdditionCount by remember(product.id) { mutableIntStateOf(0) }
        var stockAdditionText by remember(product.id) { mutableStateOf("0") }
        var selectedModalCategory by remember(product.id) { mutableStateOf(product.category) }
        val modalCategories = remember(categories, product.category) {
            (categories.filter { !it.equals("All", ignoreCase = true) && it.isNotBlank() } + product.category)
                .filter { it.isNotBlank() }
                .distinct()
        }

        val newSellingPrice = sellingPriceInput.toDoubleOrNull() ?: product.sellingPrice
        val newPurchaseCost = purchaseCostInput.toDoubleOrNull() ?: product.purchaseCost
        val newMrp = mrpInput.toDoubleOrNull() ?: product.mrp

        AlertDialog(
            onDismissRequest = { editingProductModal = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Column {
                    Text(
                        text = "Modify Product Category, Rates & Stock",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "${product.name} (${product.sku})",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 0. Product Category Quick Selector
                    Text("Product Category:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        modalCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedModalCategory.equals(cat, ignoreCase = true),
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedModalCategory = cat
                                },
                                label = { Text(cat, fontSize = 11.5.sp, fontWeight = FontWeight.Medium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = PureWhite,
                                    containerColor = WarmOffWhite,
                                    labelColor = PrimaryInk
                                ),
                                modifier = Modifier.testTag("modal_category_chip_$cat")
                            )
                        }
                    }

                    HorizontalDivider(color = HairlineBorder)

                    // 1. Manual Stock Addition (Number Input + -1 / +1 steppers)
                    Text("1. Manual Stock Adjustment (Crates):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val next = (stockAdditionCount - 1).coerceAtLeast(-product.stockQty)
                                stockAdditionCount = next
                                stockAdditionText = next.toString()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("modal_stock_dec_btn")
                        ) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Decrease stock by 1", tint = SecondaryMuted, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("1", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                        }

                        OutlinedTextField(
                            value = stockAdditionText,
                            onValueChange = { raw ->
                                val sanitized = raw.filterIndexed { idx, ch ->
                                    ch.isDigit() || (ch == '-' && idx == 0)
                                }
                                stockAdditionText = sanitized
                                val parsed = sanitized.toIntOrNull()
                                if (parsed != null) {
                                    stockAdditionCount = parsed.coerceAtLeast(-product.stockQty)
                                } else if (sanitized.isEmpty()) {
                                    stockAdditionCount = 0
                                }
                            },
                            label = { Text("Add / Adjust Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("modal_stock_manual_input")
                        )

                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val next = stockAdditionCount + 1
                                stockAdditionCount = next
                                stockAdditionText = next.toString()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("modal_stock_inc_btn")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Increase stock by 1", tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("1", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val sign = if (stockAdditionCount >= 0) "+" else ""
                        Text(
                            text = "Current: ${product.stockQty} ($sign$stockAdditionCount) = ${product.stockQty + stockAdditionCount} Crates",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                        if (stockAdditionCount != 0) {
                            TextButton(
                                onClick = {
                                    stockAdditionCount = 0
                                    stockAdditionText = "0"
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Reset", fontSize = 11.sp, color = AlertAmber)
                            }
                        }
                    }

                    // Explicit Admin Stock Conversion (Tray -> Pieces)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(WarmOffWhite, RoundedCornerShape(10.dp))
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Stock Conversion (Tray → Pieces)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            Text("1 Tray = $pouchesPerTray Pieces. Audited & logged.", fontSize = 10.sp, color = SecondaryMuted)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.convertStock(
                                    productId = product.id,
                                    traysToConvert = 1,
                                    reason = "Admin crate unboxing for loose retail delivery"
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Convert 1T → ${pouchesPerTray}P", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    HorizontalDivider(color = HairlineBorder)

                    // Pricing Inputs
                    Text("2. Set Product Rates (Tray & Single Pouch):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)

                    // Factory Purchase Cost
                    OutlinedTextField(
                        value = purchaseCostInput,
                        onValueChange = { purchaseCostInput = it },
                        label = { Text("Purchase Rate (₹/crate from Hatsun)") },
                        supportingText = { Text("₹${String.format(Locale.US, "%.2f", newPurchaseCost / pouchesPerTray)} per single pouch") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Retailer Selling Rate (Per Crate)
                    OutlinedTextField(
                        value = sellingPriceInput,
                        onValueChange = {
                            sellingPriceInput = it
                            val num = it.toDoubleOrNull()
                            if (num != null) {
                                singlePouchInput = String.format(Locale.US, "%.2f", num / pouchesPerTray)
                            }
                        },
                        label = { Text("Retailer Selling Rate (₹/crate)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Single Pouch Rate
                    OutlinedTextField(
                        value = singlePouchInput,
                        onValueChange = {
                            singlePouchInput = it
                            val singleNum = it.toDoubleOrNull()
                            if (singleNum != null) {
                                sellingPriceInput = String.format(Locale.US, "%.2f", singleNum * pouchesPerTray)
                            }
                        },
                        label = { Text("Single Pouch Rate (₹/pouch)") },
                        supportingText = { Text("Direct single pouch price to retailer") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Consumer MRP
                    OutlinedTextField(
                        value = mrpInput,
                        onValueChange = { mrpInput = it },
                        label = { Text("Consumer MRP (₹/crate)") },
                        supportingText = { Text("₹${String.format(Locale.US, "%.2f", newMrp / pouchesPerTray)} per pouch MRP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Live Calculated Margins
                    val agencyMargin = (newSellingPrice - newPurchaseCost).coerceAtLeast(0.0)
                    val retailerMargin = (newMrp - newSellingPrice).coerceAtLeast(0.0)
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Calculated Margin Per Crate:", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = SecondaryMuted)
                            Text("VJ Agency Profit: ₹${String.format(Locale.US, "%.2f", agencyMargin)} | Retailer Profit: ₹${String.format(Locale.US, "%.2f", retailerMargin)}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPurchaseCost < 0.0 || newSellingPrice < 0.0 || newMrp < 0.0 || (newMrp > 0.0 && newSellingPrice > newMrp)) {
                            viewModel.showSecurityAlert("Invalid rates for ${product.name}: prices cannot be negative and Retailer Rate cannot exceed MRP.")
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        if (selectedModalCategory.isNotBlank() && !selectedModalCategory.equals(product.category, ignoreCase = true)) {
                            viewModel.updateProductCategory(product.id, selectedModalCategory)
                        }
                        viewModel.updateProductPricingAndStock(
                            productId = product.id,
                            mrp = newMrp,
                            sellingPrice = newSellingPrice,
                            purchaseCost = newPurchaseCost,
                            addStockQuantity = stockAdditionCount,
                            onSuccess = {
                                savedProductFeedback[product.id] = System.currentTimeMillis()
                                draftStockAdditions[product.id] = 0
                                draftStockInputTexts.remove(product.id)
                                draftRetailerRates.remove(product.id)
                                draftSinglePouchRates.remove(product.id)
                                draftMrpRates.remove(product.id)
                                draftPurchaseCosts.remove(product.id)
                                editingProductModal = null
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("SAVE & LIVE UPDATE TODAY", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingProductModal = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    if (showAddProductDialog || editingFullProduct != null) {
        val target = editingFullProduct
        AdminProductEditorDialog(
            existingProduct = target,
            availableCategories = categories,
            onDismiss = {
                showAddProductDialog = false
                editingFullProduct = null
            },
            onSave = { name, sku, category, packSize, trayCount, mrpTray, sellingPriceTray, purchaseCostTray, stockQty ->
                if (target == null) {
                    viewModel.addNewProduct(
                        name = name,
                        sku = sku,
                        category = category,
                        packSize = packSize,
                        trayCount = trayCount,
                        mrpTray = mrpTray,
                        sellingPriceTray = sellingPriceTray,
                        purchaseCostTray = purchaseCostTray,
                        initialStockTrays = stockQty,
                        onSuccess = {
                            showAddProductDialog = false
                        }
                    )
                } else {
                    viewModel.updateProductFullDetails(
                        productId = target.id,
                        name = name,
                        sku = sku,
                        category = category,
                        packSize = packSize,
                        trayCount = trayCount,
                        mrpTray = mrpTray,
                        sellingPriceTray = sellingPriceTray,
                        purchaseCostTray = purchaseCostTray,
                        stockQty = stockQty,
                        onSuccess = {
                            draftPurchaseCosts.remove(target.id)
                            draftRetailerRates.remove(target.id)
                            draftSinglePouchRates.remove(target.id)
                            draftMrpRates.remove(target.id)
                            draftStockAdditions.remove(target.id)
                            draftStockInputTexts.remove(target.id)
                            savedProductFeedback[target.id] = System.currentTimeMillis()
                            editingFullProduct = null
                        }
                    )
                }
            }
        )
    }

    pendingDeleteProduct?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProduct = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.testTag("confirm_delete_product_dialog"),
            title = {
                Text("Archive Product from Catalog?", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            },
            text = {
                Text(
                    text = "Archive '${target.name}' (${target.displayPackSize}, ${target.safeTrayCount} pcs/tray)? It will be hidden from new-order pickers while keeping historical bills intact.",
                    fontSize = 13.sp,
                    color = SecondaryMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setProductArchived(target, archived = true)
                        pendingDeleteProduct = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_product_btn")
                ) {
                    Text("Archive Product", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteProduct = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    if (showCategoryManagerDialog) {
        CategoryManagementDialog(
            viewModel = viewModel,
            onDismiss = { showCategoryManagerDialog = false }
        )
    }

    managingVariantsProduct?.let { targetProd ->
        val liveProduct = products.find { it.id == targetProd.id } ?: targetProd
        val productVariants = variantsByProduct[liveProduct.id].orEmpty()
        ManageProductVariantsDialog(
            product = liveProduct,
            variants = productVariants,
            viewModel = viewModel,
            onDismiss = { managingVariantsProduct = null }
        )
    }
}

@Composable
private fun AdminInventoryGridRow(
    index: Int,
    product: ProductEntity,
    productVariants: List<com.example.data.model.ProductVariantEntity>,
    assignableCategories: List<String>,
    isCategoryDropdownOpen: Boolean,
    isSavedRecently: Boolean,
    draftPurchaseCosts: SnapshotStateMap<String, String>,
    draftRetailerRates: SnapshotStateMap<String, String>,
    draftSinglePouchRates: SnapshotStateMap<String, String>,
    draftMrpRates: SnapshotStateMap<String, String>,
    draftStockAdditions: SnapshotStateMap<String, Int>,
    draftStockInputTexts: SnapshotStateMap<String, String>,
    onToggleCategoryDropdown: (Boolean) -> Unit,
    onSelectCategory: (String) -> Unit,
    onManageVariants: () -> Unit,
    onShowAlert: (String) -> Unit,
    onSaveRow: (mrpVal: Double, retailerVal: Double, costVal: Double, draftAddStock: Int) -> Unit,
    onEditProduct: () -> Unit,
    onDeleteProduct: () -> Unit
) {
    val pouchesPerTray = product.safeTrayCount
    val draftCost = draftPurchaseCosts[product.id] ?: String.format(Locale.US, "%.2f", product.purchaseCost)
    val draftRetailer = draftRetailerRates[product.id] ?: String.format(Locale.US, "%.2f", product.sellingPrice)
    val draftMrp = draftMrpRates[product.id] ?: String.format(Locale.US, "%.2f", product.mrp)
    val draftSingle = draftSinglePouchRates[product.id]
        ?: String.format(Locale.US, "%.2f", product.sellingPrice / pouchesPerTray.toDouble())
    val draftAddStock = draftStockAdditions[product.id] ?: 0

    val costVal = draftCost.toDoubleOrNull() ?: product.purchaseCost
    val retailerVal = draftRetailer.toDoubleOrNull() ?: product.sellingPrice
    val mrpVal = draftMrp.toDoubleOrNull() ?: product.mrp

    val retailerMarginAmt = (mrpVal - retailerVal).coerceAtLeast(0.0)
    val retailerMarginPct = if (mrpVal > 0) (retailerMarginAmt / mrpVal) * 100 else 0.0
    val agencyMarginAmt = (retailerVal - costVal).coerceAtLeast(0.0)
    val agencyMarginPct = if (retailerVal > 0) (agencyMarginAmt / retailerVal) * 100 else 0.0

    val isDirty = (draftPurchaseCosts[product.id]?.toDoubleOrNull()?.let { abs(it - product.purchaseCost) > 0.005 } == true) ||
        (draftRetailerRates[product.id]?.toDoubleOrNull()?.let { abs(it - product.sellingPrice) > 0.005 } == true) ||
        (draftMrpRates[product.id]?.toDoubleOrNull()?.let { abs(it - product.mrp) > 0.005 } == true) ||
        (draftAddStock != 0)

    Row(
        modifier = Modifier
            .background(if (index % 2 == 0) PureWhite else WarmOffWhite.copy(alpha = 0.65f))
            .padding(vertical = 8.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Product Name, SKU, Inline Category Selector & Variants Trigger
        Column(modifier = Modifier.width(170.dp)) {
            Text(product.name, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = PrimaryInk)
            Text("${product.displayPackSize} • $pouchesPerTray pcs/tray • ${product.sku}", fontSize = 10.sp, color = SecondaryMuted)
            if (!product.isRateConfigured) {
                Text("Rate Pending — Edit", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = AlertAmber)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box {
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .clickable {
                            AppSoundEffectManager.playClick()
                            onToggleCategoryDropdown(true)
                        }
                        .testTag("grid_category_btn_${product.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = product.category.ifBlank { "Set Category" },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = "Update Category",
                            tint = ForestGreen,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = isCategoryDropdownOpen,
                    onDismissRequest = { onToggleCategoryDropdown(false) },
                    containerColor = CardSurface
                ) {
                    assignableCategories.forEach { catName ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = catName,
                                    fontSize = 12.sp,
                                    fontWeight = if (product.category.equals(catName, ignoreCase = true)) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (product.category.equals(catName, ignoreCase = true)) ForestGreen else PrimaryInk
                                )
                            },
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onSelectCategory(catName)
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                color = if (productVariants.isNotEmpty()) SoftSage else WarmOffWhite,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (productVariants.isNotEmpty()) ForestGreen.copy(alpha = 0.35f) else HairlineBorder),
                modifier = Modifier
                    .clickable {
                        AppSoundEffectManager.playClick()
                        onManageVariants()
                    }
                    .testTag("manage_variants_grid_${product.id}")
            ) {
                Text(
                    text = if (productVariants.isNotEmpty()) "Variants (${productVariants.size})" else "+ Add Variant",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (productVariants.isNotEmpty()) ForestGreen else SecondaryMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        // 2. Purchase Cost (₹/crate)
        Column(
            modifier = Modifier.width(115.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedTextField(
                value = draftCost,
                onValueChange = { draftPurchaseCosts[product.id] = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                colors = AgencyInputDefaults.gridInputColors(),
                modifier = Modifier.heightIn(min = 52.dp).fillMaxWidth().testTag("grid_cost_${product.id}")
            )
            Text("₹${String.format(Locale.US, "%.2f", costVal / pouchesPerTray)} /unit", fontSize = 9.sp, color = SecondaryMuted)
        }

        // 3. Retailer Rate (₹/crate) - auto updates Single Pouch rate
        Column(
            modifier = Modifier.width(115.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedTextField(
                value = draftRetailer,
                onValueChange = { newRate ->
                    draftRetailerRates[product.id] = newRate
                    val num = newRate.toDoubleOrNull()
                    if (num != null) {
                        draftSinglePouchRates[product.id] = String.format(Locale.US, "%.2f", num / pouchesPerTray)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, textAlign = TextAlign.Center),
                colors = AgencyInputDefaults.gridInputColors(textColor = ForestGreen),
                modifier = Modifier.heightIn(min = 52.dp).fillMaxWidth().testTag("grid_retailer_${product.id}")
            )
            Text("₹${String.format(Locale.US, "%.2f", retailerVal / pouchesPerTray)} /unit", fontSize = 9.sp, color = ForestGreen)
        }

        // 4. Single Pouch Rate (₹/pouch) - auto updates Crate Tray rate
        Column(
            modifier = Modifier.width(115.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedTextField(
                value = draftSingle,
                onValueChange = { newSingle ->
                    draftSinglePouchRates[product.id] = newSingle
                    val singleNum = newSingle.toDoubleOrNull()
                    if (singleNum != null) {
                        val calculatedTray = singleNum * pouchesPerTray
                        draftRetailerRates[product.id] = String.format(Locale.US, "%.2f", calculatedTray)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, textAlign = TextAlign.Center),
                colors = AgencyInputDefaults.gridInputColors(),
                modifier = Modifier.heightIn(min = 52.dp).fillMaxWidth().testTag("grid_single_${product.id}")
            )
            Text("Single pouch rate", fontSize = 9.sp, color = SecondaryMuted)
        }

        // 5. MRP Price (₹/crate)
        Column(
            modifier = Modifier.width(115.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedTextField(
                value = draftMrp,
                onValueChange = { draftMrpRates[product.id] = it },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                colors = AgencyInputDefaults.gridInputColors(),
                modifier = Modifier.heightIn(min = 52.dp).fillMaxWidth().testTag("grid_mrp_${product.id}")
            )
            Text("₹${String.format(Locale.US, "%.2f", mrpVal / pouchesPerTray)} /unit", fontSize = 9.sp, color = SecondaryMuted)
        }

        // 6. Retailer Margin
        Column(
            modifier = Modifier.width(90.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("+₹${String.format(Locale.US, "%.2f", retailerMarginAmt)}", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = AlertAmber)
            Text("(${String.format(Locale.US, "%.1f", retailerMarginPct)}%)", fontSize = 9.sp, color = SecondaryMuted)
        }

        // 7. Agency Margin
        Column(
            modifier = Modifier.width(90.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("+₹${String.format(Locale.US, "%.2f", agencyMarginAmt)}", fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = ForestGreen)
            Text("(${String.format(Locale.US, "%.1f", agencyMarginPct)}%)", fontSize = 9.sp, color = SecondaryMuted)
        }

        // 8. Manual Cold Stock Adjustment (Manual number input + -1 / +1 steppers)
        val manualDeltaText = draftStockInputTexts[product.id] ?: if (draftAddStock == 0) "" else draftAddStock.toString()
        Column(
            modifier = Modifier.width(168.dp).padding(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val next = (draftAddStock - 1).coerceAtLeast(-product.stockQty)
                        draftStockAdditions[product.id] = next
                        draftStockInputTexts[product.id] = if (next == 0) "" else next.toString()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("grid_stock_dec_${product.id}")
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease stock by 1", tint = SecondaryMuted, modifier = Modifier.size(16.dp))
                }

                OutlinedTextField(
                    value = manualDeltaText,
                    onValueChange = { raw ->
                        val sanitized = raw.filterIndexed { idx, ch ->
                            ch.isDigit() || (ch == '-' && idx == 0)
                        }
                        draftStockInputTexts[product.id] = sanitized
                        val parsed = sanitized.toIntOrNull()
                        if (parsed != null) {
                            draftStockAdditions[product.id] = parsed.coerceAtLeast(-product.stockQty)
                        } else if (sanitized.isEmpty()) {
                            draftStockAdditions[product.id] = 0
                        }
                    },
                    placeholder = { Text("0", fontSize = 10.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (draftAddStock != 0) ForestGreen else PrimaryInk,
                        textAlign = TextAlign.Center
                    ),
                    colors = AgencyInputDefaults.gridInputColors(),
                    modifier = Modifier
                        .width(64.dp)
                        .heightIn(min = 48.dp)
                        .testTag("grid_stock_manual_${product.id}")
                )

                IconButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val next = draftAddStock + 1
                        draftStockAdditions[product.id] = next
                        draftStockInputTexts[product.id] = next.toString()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("grid_stock_inc_${product.id}")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase stock by 1", tint = ForestGreen, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = if (draftAddStock != 0) {
                    val sign = if (draftAddStock > 0) "+" else ""
                    "Stock: ${product.stockQty + draftAddStock} ($sign$draftAddStock)"
                } else {
                    "Stock: ${product.stockQty} (${product.stockQty * pouchesPerTray} pcs)"
                },
                fontSize = 9.sp,
                fontWeight = if (draftAddStock != 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (draftAddStock > 0) ForestGreen else if (draftAddStock < 0) CrimsonError else SecondaryMuted
            )
        }

        // 9. Action Buttons (Save + Edit Config + Delete)
        Column(
            modifier = Modifier.width(128.dp).padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isSavedRecently) {
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Live Sync", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }
            } else {
                Button(
                    onClick = {
                        if (costVal < 0.0 || retailerVal < 0.0 || mrpVal < 0.0 || (mrpVal > 0.0 && retailerVal > mrpVal)) {
                            onShowAlert("Invalid rates for ${product.name}: prices cannot be negative and Retailer Rate cannot exceed MRP.")
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        onSaveRow(mrpVal, retailerVal, costVal, draftAddStock)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDirty) ForestGreen else ForestGreenDark,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .fillMaxWidth()
                        .testTag("save_row_${product.id}")
                ) {
                    Text(
                        if (isDirty) "Save Live" else "Update",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onEditProduct()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("admin_edit_product_btn_${product.id}")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit product details", tint = ForestGreen, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onDeleteProduct()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("admin_delete_product_btn_${product.id}")
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete product", tint = CrimsonError, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
