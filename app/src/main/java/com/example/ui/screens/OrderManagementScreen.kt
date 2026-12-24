package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.ArokyaCategoryEntity
import com.example.util.CoilImageDownscalingPolicy
import com.example.data.model.UserRole
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.WbSunny
import com.example.ui.components.AdaptiveChunkedRow
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.ReportExportDialog
import com.example.util.LocalAdaptiveLayoutSpec
import com.example.util.ReportGeneratorEngine
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ShopEntity
import com.example.data.repository.CartItem
import com.example.ui.AgencyViewModel
import com.example.ui.components.AddShopDialog
import com.example.ui.components.ProductPackagingImage
import com.example.ui.components.ProductQuantityTypeSelectionDialog
import com.example.ui.components.ThermalReceiptPreviewDialog
import androidx.compose.material3.MaterialTheme
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberLargeStyle
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderManagementScreen(
    viewModel: AgencyViewModel,
    onRequestReplacementForOrder: (OrderEntity) -> Unit,
    onNavigateToMapsTracker: () -> Unit = {}
) {
    val allShops by viewModel.shops.collectAsStateWithLifecycle()
    val allProducts by viewModel.products.collectAsStateWithLifecycle()
    val shops = remember(allShops) { allShops.filter { !it.status.equals("ARCHIVED", ignoreCase = true) } }
    val products = remember(allProducts) { allProducts.filter { !it.isArchived } }
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val variantsByProduct = remember(variants) { variants.groupBy { it.productId } }
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val billingTier by viewModel.billingTier.collectAsStateWithLifecycle()
    val selectedShop by viewModel.selectedShopForOrder.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val roomCategories by viewModel.categories.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val activePrintedReceipt by viewModel.activePrintedReceipt.collectAsStateWithLifecycle()
    val isSunlightModeEnabled by viewModel.isSunlightModeEnabled.collectAsStateWithLifecycle()
    val activeSettlementOrder by viewModel.activeSettlementOrder.collectAsStateWithLifecycle()
    val liveSnapshotStatus by viewModel.liveSnapshotStatus.collectAsStateWithLifecycle()

    var selectedTabIndex by remember { mutableIntStateOf(0) } // 0 = New Order, 1 = Order Enquiry, 2 = All Bills
    var shopSearchQuery by remember { mutableStateOf("") }
    var selectedBeatFilter by remember { mutableStateOf("All") }
    var productSearchQuery by remember { mutableStateOf("") }
    var activeCategoryFilter by remember { mutableStateOf("All") }
    var selectedOrderForDetails by remember { mutableStateOf<OrderEntity?>(null) }
    var orderDetailsItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }
    var showAddShopDialog by remember { mutableStateOf(false) }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Handle back button when on Settlement view or Product Ordering view
    BackHandler(enabled = activeSettlementOrder != null) {
        viewModel.dismissSettlementAndCloseOrder()
    }
    BackHandler(enabled = activeSettlementOrder == null && selectedTabIndex == 0 && selectedShop != null) {
        viewModel.selectShopForOrder(null)
    }

    // Ensure cloud SnapshotListeners are active on entry when not already streaming
    androidx.compose.runtime.LaunchedEffect(liveSnapshotStatus.productsLive) {
        if (!liveSnapshotStatus.productsLive) {
            viewModel.triggerRealtimePoll()
        }
    }

    val categories = remember(roomCategories, products) {
        (listOf("All", "Milk", "Curd", "Buttermilk", "Paneer") +
            roomCategories.map { it.name } +
            products.flatMap { it.categoryList })
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    val distinctBeats = remember(shops, currentUser) {
        if (currentUser.role == UserRole.STAFF) {
            listOf(currentUser.route)
        } else {
            listOf("All") + shops.map { it.route }.distinct()
        }
    }

    val filteredShops = remember(shops, shopSearchQuery, selectedBeatFilter, currentUser) {
        shops.filter { shop ->
            val matchesStaffRoute = if (currentUser.role == UserRole.STAFF) {
                shop.route.trim().equals(currentUser.route.trim(), ignoreCase = true) ||
                    (currentUser.route.contains("Line 1") && shop.route.contains("Line 1")) ||
                    (currentUser.route.contains("Line 2") && shop.route.contains("Line 2")) ||
                    (currentUser.route.contains("Line 3") && shop.route.contains("Line 3")) ||
                    (currentUser.route.contains("Line 4") && shop.route.contains("Line 4"))
            } else {
                true
            }
            val matchesBeat = selectedBeatFilter == "All" || shop.route.equals(selectedBeatFilter, ignoreCase = true)
            val matchesSearch = shopSearchQuery.isBlank() ||
                shop.name.contains(shopSearchQuery, ignoreCase = true) ||
                shop.ownerName.contains(shopSearchQuery, ignoreCase = true) ||
                shop.phone.contains(shopSearchQuery, ignoreCase = true) ||
                shop.address.contains(shopSearchQuery, ignoreCase = true) ||
                shop.route.contains(shopSearchQuery, ignoreCase = true)
            matchesStaffRoute && matchesBeat && matchesSearch
        }
    }

    val filteredProducts = remember(products, variantsByProduct, activeCategoryFilter, productSearchQuery) {
        products.filter { product ->
            val matchesCategory = product.matchesCategory(activeCategoryFilter)
            val variantMatches = variantsByProduct[product.id].orEmpty().any { v ->
                v.sku.contains(productSearchQuery, ignoreCase = true) ||
                    v.variantName.contains(productSearchQuery, ignoreCase = true)
            }
            val matchesSearch = productSearchQuery.isBlank() ||
                product.name.contains(productSearchQuery, ignoreCase = true) ||
                product.sku.contains(productSearchQuery, ignoreCase = true) ||
                product.unit.contains(productSearchQuery, ignoreCase = true) ||
                product.category.contains(productSearchQuery, ignoreCase = true) ||
                variantMatches
            matchesCategory && matchesSearch
        }
    }

    val settlementOrder = activeSettlementOrder
    if (settlementOrder != null) {
        SettlementClosingView(
            order = settlementOrder,
            viewModel = viewModel,
            onCompleteAndClose = {
                viewModel.dismissSettlementAndCloseOrder()
                viewModel.selectShopForOrder(null)
                selectedTabIndex = 0
            }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().background(WarmOffWhite)) {
            // Top Navigation Tabs
            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTabIndex),
                        color = MaterialTheme.colorScheme.primary,
                        height = 2.5.dp
                    )
                },
                divider = { HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline) }
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedTabIndex = 0
                    },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "New Order",
                                fontWeight = if (selectedTabIndex == 0) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (cartItems.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = ForestGreen
                                ) {
                                    Text(
                                        text = "${cartItems.sumOf { it.quantity }}",
                                        color = PureWhite,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("tab_new_order")
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedTabIndex = 1
                    },
                    selectedContentColor = ForestGreen,
                    unselectedContentColor = SecondaryMuted,
                    text = {
                        Text(
                            "Enquiry",
                            fontWeight = if (selectedTabIndex == 1) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("tab_order_enquiry")
                )
                Tab(
                    selected = selectedTabIndex == 2,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        selectedTabIndex = 2
                    },
                    selectedContentColor = ForestGreen,
                    unselectedContentColor = SecondaryMuted,
                    text = {
                        Text(
                            "Bills (${orders.size})",
                            fontWeight = if (selectedTabIndex == 2) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("tab_order_history")
                )
            }

        when (selectedTabIndex) {
            0 -> {
                // ORDER CREATION WORKFLOW: Step 1 (Shop selection) -> Step 2 (Product catalog)
                val currentSelectedShop = selectedShop
                if (currentSelectedShop == null) {
                    ShopSelectionView(
                        shops = filteredShops,
                        allShopsCount = shops.size,
                        searchQuery = shopSearchQuery,
                        onSearchQueryChange = { shopSearchQuery = it },
                        selectedBeat = selectedBeatFilter,
                        distinctBeats = distinctBeats,
                        onSelectBeat = { selectedBeatFilter = it },
                        currentUserRoute = currentUser.route,
                        orders = orders,
                        onShopSelected = { shop ->
                            AppSoundEffectManager.playClick()
                            viewModel.selectShopForOrder(shop)
                        },
                        onAddNewShopClick = {
                            AppSoundEffectManager.playClick()
                            showAddShopDialog = true
                        },
                        onNavigateToMapsTracker = onNavigateToMapsTracker,
                        isLiveCatalogSynced = liveSnapshotStatus.productsLive
                    )
                } else {
                    ProductOrderingView(
                        shop = currentSelectedShop,
                        products = filteredProducts,
                        variantsByProduct = variantsByProduct,
                        cartItems = cartItems,
                        categories = categories,
                        roomCategories = roomCategories,
                        activeCategoryFilter = activeCategoryFilter,
                        onCategorySelect = { activeCategoryFilter = it },
                        productSearchQuery = productSearchQuery,
                        onProductSearchChange = { productSearchQuery = it },
                        onChangeShopClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.selectShopForOrder(null)
                        },
                        onAddToCart = { product, qty, unitType, unitPrice, variant ->
                            viewModel.addToCart(product, qty, unitType, unitPrice, variant)
                        },
                        onUpdateQty = { productId, newQty, unitType, variantId ->
                            viewModel.updateCartItemQuantity(productId, newQty, unitType, variantId)
                        },
                        onRemoveCartItem = { productId, unitType, variantId ->
                            viewModel.removeCartItem(productId, unitType, variantId)
                        },
                        onClearCart = {
                            viewModel.clearCart()
                        },
                        isSubmitting = isSubmitting,
                        onSubmitOptionA = {
                            AppSoundEffectManager.playOrderConfirm()
                            viewModel.submitOrder(
                                sendWhatsApp = false,
                                context = context,
                                onSuccess = {
                                    AppSoundEffectManager.playActionSuccess()
                                    selectedTabIndex = 2 // Redirect to bills tab
                                }
                            )
                        },
                        onSubmitOptionB = {
                            AppSoundEffectManager.playCashDrawer()
                            viewModel.submitOrder(
                                sendWhatsApp = true,
                                context = context,
                                onSuccess = {
                                    AppSoundEffectManager.playActionSuccess()
                                    selectedTabIndex = 2 // Redirect to bills tab
                                }
                            )
                        },
                        onShareCurrentOrderWhatsApp = {
                            AppSoundEffectManager.playClick()
                            viewModel.shareCurrentCartWhatsApp(context)
                        },
                        onShareToBusinessWhatsApp = {
                            AppSoundEffectManager.playClick()
                            viewModel.shareCurrentCartWhatsApp(context, toBusinessHq = true)
                        },
                        isSunlightModeEnabled = isSunlightModeEnabled,
                        onToggleSunlightMode = { viewModel.toggleSunlightMode() },
                        onApplyTeaStallPreset = { viewModel.applyTeaStallPreset() },
                        onApplyGroceryPreset = { viewModel.applyGroceryPreset() },
                        hasPriorOrdersForShop = selectedShop?.let { s -> orders.any { it.shopId == s.id } } == true,
                        onApplyRepeatYesterdayPreset = { selectedShop?.let { viewModel.repeatLastOrderForShop(it) } },
                        onQuickTrayIncrement = { product, trays, variant -> viewModel.applyQuickTrayIncrement(product, trays, variant) },
                        onQuickPieceIncrement = { product, pieces, variant -> viewModel.applyQuickPieceIncrement(product, pieces, variant) },
                        billingTier = billingTier,
                        onBillingTierChange = { viewModel.setBillingTier(it) }
                    )
                }
            }
            1 -> {
                // RETAILER ENQUIRY & HISTORICAL ORDER SUMMARY CHARTS
                RetailerEnquiryScreen(
                    viewModel = viewModel,
                    onRequestReplacementForOrder = onRequestReplacementForOrder
                )
            }
            2 -> {
                // AUTHORIZED BILLS & ORDER HISTORY
                AuthorizedBillsView(
                    orders = orders,
                    context = context,
                    viewModel = viewModel,
                    currentUser = currentUser,
                    onExportReport = {
                        activeUniversalReportPayload = ReportGeneratorEngine.buildOrdersReportPayload(orders, currentUser)
                        showUniversalExportDialog = true
                    },
                    onRequestReplacementForOrder = onRequestReplacementForOrder,
                    onViewBill = { order ->
                        scope.launch {
                            val items = viewModel.getOrderItems(order.id)
                            selectedOrderForDetails = order
                            orderDetailsItems = items
                        }
                    }
                )
            }
        }
    }
}

    // Invoice Details Dialog
    selectedOrderForDetails?.let { order ->
        InvoiceDetailsDialog(
            order = order,
            items = orderDetailsItems,
            onDismiss = { selectedOrderForDetails = null },
            onSendWhatsApp = {
                viewModel.resendOrderWhatsApp(order, context)
                selectedOrderForDetails = null
            },
            onSendBusinessWhatsApp = {
                viewModel.resendOrderWhatsApp(order, context, sendToBusinessHq = true)
                selectedOrderForDetails = null
            },
            onPrintThermal = {
                val shop = shops.find { it.id == order.shopId }
                viewModel.printThermalReceiptForOrder(order, orderDetailsItems, shop)
            }
        )
    }

    // Mobile ESC/POS Thermal Receipt Preview Dialog
    activePrintedReceipt?.let { receipt ->
        ThermalReceiptPreviewDialog(
            receipt = receipt,
            onDismiss = { viewModel.dismissPrintedReceipt() }
        )
    }

    // Add Shop Dialog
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
        }
    )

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

/**
 * Step 1: Shows Retailer Shop Information ONLY.
 * The user first selects a shop, which then triggers the page transmission to the products catalog.
 */
@Composable
private fun ShopSelectionView(
    shops: List<ShopEntity>,
    allShopsCount: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedBeat: String,
    distinctBeats: List<String>,
    onSelectBeat: (String) -> Unit,
    currentUserRoute: String,
    orders: List<OrderEntity>,
    onShopSelected: (ShopEntity) -> Unit,
    onAddNewShopClick: () -> Unit,
    onNavigateToMapsTracker: () -> Unit,
    isLiveCatalogSynced: Boolean = false
) {
    val ordersByShop = remember(orders) { orders.groupBy { it.shopId } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Daily Beat & Live Route Map Banner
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
                        AppleIconBadge(icon = Icons.Outlined.Map)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = com.example.util.rememberDynamicGreeting(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = ForestGreen
                            )
                            Text(
                                text = "Beat · $currentUserRoute",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "$allShopsCount retailers · Cash on delivery",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playMapPin()
                            onNavigateToMapsTracker()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("order_view_route_map_btn")
                    ) {
                        Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Route Map", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Header & Add Shop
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
                        AppleIconBadge(icon = Icons.Outlined.Store)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Select Retailer",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = if (isLiveCatalogSynced) {
                                    "Choose a shop · Live catalog & stock synced"
                                } else {
                                    "Choose a shop to open live catalog & rates."
                                },
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onAddNewShopClick,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(10.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("order_add_new_shop_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Shop", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                    }
                }
            }
        }

        // Shop Search Field
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shop_search_field"),
                placeholder = { Text("Search shop, owner, phone, or address", fontSize = 13.sp, color = SecondaryMuted) },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Clear", tint = SecondaryMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                singleLine = true
            )
        }

        // Beat Filter Chips
        if (distinctBeats.size > 2) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    distinctBeats.forEach { beat ->
                        val isSelected = selectedBeat == beat
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectBeat(beat) },
                            label = {
                                Text(
                                    if (beat == "All") "All Beats" else beat,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = CardSurface,
                                labelColor = PrimaryInk,
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite
                            )
                        )
                    }
                }
            }
        }

        if (shops.isEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.Store,
                            badgeSize = 52.dp,
                            iconSize = 26.dp,
                            cornerRadius = 14.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No Retailer Found", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = PrimaryInk)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Adjust your search or add a new shop to this beat.", fontSize = 12.sp, color = SecondaryMuted)
                        Spacer(modifier = Modifier.height(14.dp))
                        ApplePrimaryButton(
                            text = "Register New Shop",
                            onClick = onAddNewShopClick,
                            leadingIcon = Icons.Outlined.Add,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            items(shops, key = { it.id }) { shop ->
                val shopOrders = ordersByShop[shop.id].orEmpty()
                val pastOrderCount = shopOrders.size
                val lastOrderDate = shopOrders.maxByOrNull { it.createdAt }?.createdAt

                AppleCard(
                    onClick = { onShopSelected(shop) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop_card_${shop.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = shop.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = PrimaryInk
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Prop: ${shop.ownerName}",
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = SecondaryMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        AppleStatusPill(
                            text = "CASH ONLY",
                            containerColor = SoftSage,
                            contentColor = ForestGreen
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Phone, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(shop.phone, fontSize = 12.5.sp, color = PrimaryInk, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.width(12.dp))
                        Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(shop.route, fontSize = 12.sp, color = SecondaryMuted)
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = shop.address,
                        fontSize = 12.sp,
                        color = SecondaryMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (pastOrderCount > 0) "$pastOrderCount past orders" else "New retailer",
                                fontSize = 12.sp,
                                color = PrimaryInk,
                                fontWeight = FontWeight.Medium
                            )
                            if (lastOrderDate != null) {
                                val lastOrderFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
                                Text(
                                    text = "Last: ${lastOrderFormatter.format(Date(lastOrderDate))}",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )
                            }
                        }

                        Button(
                            onClick = { onShopSelected(shop) },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(10.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("select_shop_${shop.id}")
                        ) {
                            Text(
                                text = "Select Shop →",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = PureWhite
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Step 2: Product Catalog & Ordering Page (Opened after selecting a shop).
 * Displays selected shop banner, live product search, category chips,
 * REAL product packaging images per size, quantity steppers, cart review,
 * and Option A / Option B cash-only submission.
 */
@Composable
private fun ProductOrderingView(
    shop: ShopEntity,
    products: List<ProductEntity>,
    variantsByProduct: Map<String, List<ProductVariantEntity>> = emptyMap(),
    cartItems: List<CartItem>,
    categories: List<String>,
    roomCategories: List<ArokyaCategoryEntity>,
    activeCategoryFilter: String,
    onCategorySelect: (String) -> Unit,
    productSearchQuery: String,
    onProductSearchChange: (String) -> Unit,
    onChangeShopClick: () -> Unit,
    onAddToCart: (ProductEntity, Int, String, Double?, ProductVariantEntity?) -> Unit,
    onUpdateQty: (String, Int, String, String?) -> Unit,
    onRemoveCartItem: (String, String, String?) -> Unit = { _, _, _ -> },
    onClearCart: () -> Unit,
    isSubmitting: Boolean,
    onSubmitOptionA: () -> Unit,
    onSubmitOptionB: () -> Unit,
    onShareCurrentOrderWhatsApp: () -> Unit = {},
    onShareToBusinessWhatsApp: () -> Unit = {},
    isSunlightModeEnabled: Boolean = false,
    onToggleSunlightMode: () -> Unit = {},
    onApplyTeaStallPreset: () -> Unit = {},
    onApplyGroceryPreset: () -> Unit = {},
    hasPriorOrdersForShop: Boolean = false,
    onApplyRepeatYesterdayPreset: () -> Unit = {},
    onQuickTrayIncrement: (ProductEntity, Int, ProductVariantEntity?) -> Unit = { _, _, _ -> },
    onQuickPieceIncrement: (ProductEntity, Int, ProductVariantEntity?) -> Unit = { _, _, _ -> },
    billingTier: com.example.data.repository.BillingTier = com.example.data.repository.BillingTier.RETAILER,
    onBillingTierChange: (com.example.data.repository.BillingTier) -> Unit = {}
) {
    var productForQuantityDialog by remember { mutableStateOf<ProductEntity?>(null) }
    var cartItemForDialog by remember { mutableStateOf<CartItem?>(null) }
    val productGridColumns = LocalAdaptiveLayoutSpec.current.gridColumns.coerceIn(1, 3)
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isBillReviewVisible by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == "bill_review_card" }
        }
    }

    val productRows = remember(products, productGridColumns) { products.chunked(productGridColumns) }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Selected Shop Banner with "Change Shop" action
        item {
            AppleCard(
                borderColor = ForestGreen,
                modifier = Modifier.fillMaxWidth()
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
                        AppleIconBadge(icon = Icons.Outlined.Store)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = shop.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AppleStatusPill(
                                    text = "SELECTED",
                                    containerColor = SoftSage,
                                    contentColor = ForestGreen
                                )
                            }
                            Text(
                                text = "${shop.ownerName} · ${shop.phone} · ${shop.route}",
                                fontSize = 12.sp,
                                color = SecondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onChangeShopClick,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_change_shop")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Change", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (hasPriorOrdersForShop) {
                    Spacer(modifier = Modifier.height(12.dp))
                    ApplePrimaryButton(
                        text = "Repeat Last Order (Live Rates & Stock Checked)",
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onApplyRepeatYesterdayPreset()
                        },
                        leadingIcon = Icons.Outlined.Repeat,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_repeat_last_order")
                    )
                }
            }
        }

        // 1-Tap Rapid Order Presets Bar & Sunlight Mode Toggle
        item {
            AppleCard(
                containerColor = if (isSunlightModeEnabled) AlertAmberBg else PureWhite,
                borderColor = if (isSunlightModeEnabled) AlertAmber else HairlineBorder,
                contentPadding = 12.dp,
                modifier = Modifier.fillMaxWidth().testTag("quick_presets_bar")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.FlashOn, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Quick Order Presets",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = PrimaryInk
                        )
                    }
                    OutlinedButton(
                        onClick = onToggleSunlightMode,
                        border = BorderStroke(1.dp, if (isSunlightModeEnabled) AlertAmber else HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("toggle_sunlight_mode_btn")
                    ) {
                        Icon(
                            Icons.Outlined.WbSunny,
                            contentDescription = null,
                            tint = if (isSunlightModeEnabled) AlertAmber else ForestGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isSunlightModeEnabled) "Sunlight: ON" else "Sunlight",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSunlightModeEnabled) AlertAmber else ForestGreen
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApplyTeaStallPreset,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("preset_tea_stall_btn")
                    ) {
                        Text("Tea Stall (2T Toned+FCM+Curd)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                    }
                    Button(
                        onClick = onApplyGroceryPreset,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenDark),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("preset_grocery_btn")
                    ) {
                        Text("Grocery (1T Std+1T Toned)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                    }
                    OutlinedButton(
                        onClick = onApplyRepeatYesterdayPreset,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("preset_repeat_yesterday_btn")
                    ) {
                        Text("Repeat Last Order", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    }
                }
            }
        }

        // Search Products Field
        item {
            OutlinedTextField(
                value = productSearchQuery,
                onValueChange = onProductSearchChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_search_field"),
                placeholder = { Text("Search Arokya & Hatsun products by size, name, SKU", fontSize = 13.sp, color = SecondaryMuted) },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (productSearchQuery.isNotBlank()) {
                        IconButton(onClick = { onProductSearchChange("") }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Clear", tint = SecondaryMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                singleLine = true
            )
        }

        // Arokya Product Categories Showcase (Stored in Room Database with Names, Prices, Image URLs)
        if (roomCategories.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Arokya Categories (${roomCategories.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Tap category to filter",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        roomCategories.forEach { cat ->
                            val isSelected = activeCategoryFilter.equals(cat.name, ignoreCase = true) ||
                                (activeCategoryFilter != "All" && cat.name.contains(activeCategoryFilter, ignoreCase = true))

                            Card(
                                colors = CardDefaults.cardColors(containerColor = if (isSelected) SoftSage else PureWhite),
                                shape = RoundedCornerShape(16.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) ForestGreen else HairlineBorder),
                                modifier = Modifier
                                    .width(170.dp)
                                    .clickable {
                                        AppSoundEffectManager.playClick()
                                        onCategorySelect(if (isSelected) "All" else cat.name)
                                    }
                                    .testTag("category_card_${cat.id}")
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    // Category Image Loaded via Coil with OOM-safe Downscaling Policy & Dairy Fallback
                                    val imgContext = androidx.compose.ui.platform.LocalContext.current
                                    val categoryImageRequest = remember(cat.imageUrl, imgContext) {
                                        CoilImageDownscalingPolicy.buildCategoryCardRequest(imgContext, cat.imageUrl)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(84.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(WarmOffWhite),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SubcomposeAsyncImage(
                                            model = categoryImageRequest,
                                            contentDescription = cat.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                            loading = {
                                                Box(contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ForestGreen)
                                                }
                                            },
                                            error = {
                                                Icon(
                                                    imageVector = when {
                                                        cat.id.contains("MILK") -> Icons.Outlined.LocalDrink
                                                        cat.id.contains("CURD") -> Icons.Outlined.Kitchen
                                                        cat.id.contains("GHEE") -> Icons.Outlined.Layers
                                                        cat.id.contains("PANEER") -> Icons.Outlined.GridView
                                                        cat.id.contains("BUTTER") -> Icons.Outlined.Layers
                                                        cat.id.contains("CHEESE") -> Icons.Outlined.GridView
                                                        else -> Icons.Outlined.Inventory2
                                                    },
                                                    contentDescription = cat.name,
                                                    tint = ForestGreen,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = cat.name,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        color = PrimaryInk
                                    )

                                    Text(
                                        text = "Starts at ₹${String.format(Locale.US, "%.0f", cat.startingPrice)}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = ForestGreen
                                    )

                                    Text(
                                        text = "${cat.productCount} packs · ${cat.priceRange}",
                                        fontSize = 10.sp,
                                        color = SecondaryMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Billing Rate Tier Switcher (Retailer Rate vs MRP Customer Rate)
        item {
            AppleCard(
                borderColor = if (billingTier == com.example.data.repository.BillingTier.CUSTOMER_MRP) AlertAmber else ForestGreen,
                contentPadding = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("billing_tier_switcher_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Billing Rate Tier",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = if (billingTier == com.example.data.repository.BillingTier.RETAILER) {
                                "Shop wholesale rate (Default for Retailers)"
                            } else {
                                "Direct Customer MRP billing rate active"
                            },
                            fontSize = 11.sp,
                            color = SecondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AppleStatusPill(
                        text = billingTier.customerTypeLabel.uppercase(),
                        containerColor = if (billingTier == com.example.data.repository.BillingTier.CUSTOMER_MRP) AlertAmberBg else SoftSage,
                        contentColor = if (billingTier == com.example.data.repository.BillingTier.CUSTOMER_MRP) AlertAmber else ForestGreen
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isRetailerSelected = billingTier == com.example.data.repository.BillingTier.RETAILER
                    Button(
                        onClick = { onBillingTierChange(com.example.data.repository.BillingTier.RETAILER) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRetailerSelected) ForestGreen else WarmOffWhite,
                            contentColor = if (isRetailerSelected) PureWhite else PrimaryInk
                        ),
                        border = if (isRetailerSelected) null else BorderStroke(1.dp, HairlineBorder),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("billing_tier_retailer_btn")
                    ) {
                        Text(
                            text = "Retailer Rate",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onBillingTierChange(com.example.data.repository.BillingTier.CUSTOMER_MRP) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isRetailerSelected) AlertAmber else WarmOffWhite,
                            contentColor = if (!isRetailerSelected) PureWhite else PrimaryInk
                        ),
                        border = if (!isRetailerSelected) null else BorderStroke(1.dp, HairlineBorder),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("billing_tier_customer_mrp_btn")
                    ) {
                        Text(
                            text = "MRP (Customer)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Category Filter Chips (All, Milk, Curd, Buttermilk, Paneer)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val isSelected = activeCategoryFilter == cat
                    FilterChip(
                        selected = isSelected,
                        onClick = { onCategorySelect(cat) },
                        label = { Text(cat, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = HairlineBorder,
                            selectedBorderColor = ForestGreen
                        ),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = CardSurface,
                            labelColor = PrimaryInk,
                            selectedContainerColor = ForestGreen,
                            selectedLabelColor = PureWhite
                        ),
                        modifier = Modifier.testTag("category_chip_${cat.lowercase().replace(" ", "_")}")
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Products (${products.size})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = PrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${billingTier.displayLabel} · Spot Cash",
                    fontSize = 12.sp,
                    color = SecondaryMuted,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Product Cards with Real Product Packaging Visuals per Size
        if (products.isEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(icon = Icons.Outlined.Search)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No matching products found", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                        Text("Try clearing your search or switching categories.", fontSize = 12.sp, color = SecondaryMuted)
                    }
                }
            }
        } else {
            items(
                items = productRows,
                key = { row -> row.joinToString("_") { it.id } }
            ) { rowProducts ->
                AdaptiveChunkedRow(
                    items = rowProducts,
                    columns = productGridColumns,
                    horizontalSpacing = 10.dp
                ) { product ->
                    val prodVariants = variantsByProduct[product.id].orEmpty()
                    val productCartItems = cartItems.filter { it.product.id == product.id }
                    val inCart = productCartItems.firstOrNull()
                    val currentQty = productCartItems.sumOf { it.quantity }

                    MobileOrderProductCard(
                        product = product,
                        prodVariants = prodVariants,
                        productCartItems = productCartItems,
                        inCart = inCart,
                        currentQty = currentQty,
                        billingTier = billingTier,
                        onCardClick = {
                            AppSoundEffectManager.playClick()
                            cartItemForDialog = null
                            productForQuantityDialog = product
                        },
                        onQuickTrayClick = {
                            if (prodVariants.size > 1) {
                                AppSoundEffectManager.playClick()
                                cartItemForDialog = null
                                productForQuantityDialog = product
                            } else {
                                onQuickTrayIncrement(product, 1, prodVariants.firstOrNull())
                            }
                        },
                        onQuickPieceClick = {
                            if (prodVariants.size > 1) {
                                AppSoundEffectManager.playClick()
                                cartItemForDialog = null
                                productForQuantityDialog = product
                            } else {
                                onQuickPieceIncrement(product, 1, prodVariants.firstOrNull())
                            }
                        },
                        onVariantClick = { v ->
                            AppSoundEffectManager.playClick()
                            cartItemForDialog = cartItems.find { it.product.id == product.id && it.variant?.id == v.id }
                            productForQuantityDialog = product
                        }
                    )
                }
            }
        }

        // Cart Review & Bill Review Card (Apple HIG Calm Dairy Layout)
        if (cartItems.isNotEmpty()) {
            item(key = "bill_review_card") {
                AppleCard(
                    borderColor = ForestGreen,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bill Review (${cartItems.size} items)",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = shop.name,
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onClearCart()
                            },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(14.dp), tint = CrimsonError)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear", fontSize = 11.sp, color = CrimsonError, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

                    cartItems.forEach { item ->
                        val tagSuffix = if (item.variant != null) "${item.product.id}_${item.variant.id}" else item.product.id
                        Surface(
                            color = WarmOffWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .testTag("cart_review_item_$tagSuffix")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            AppSoundEffectManager.playClick()
                                            cartItemForDialog = item
                                            productForQuantityDialog = item.product
                                        }
                                ) {
                                    Text(
                                        text = "${item.quantity} × ${item.displayName}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PrimaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.variant != null) {
                                        Text(
                                            text = "SKU: ${item.effectiveSku}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = ForestGreen
                                        )
                                    }
                                    Text(
                                        text = "${item.unitType} (${item.qtyPieces} pcs) · ₹${String.format(Locale.US, "%.2f", item.effectiveUnitPrice)}/${if (item.unitType.equals("Piece", true)) "pc" else "T"}",
                                        fontSize = 11.sp,
                                        color = SecondaryMuted
                                    )
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", item.lineTotal)}",
                                        style = TabularAmountStyle,
                                        color = ForestGreen
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Stepper with Minus, Quantity, Plus
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .background(CardSurface, RoundedCornerShape(8.dp))
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 2.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            AppSoundEffectManager.playClick()
                                            onUpdateQty(item.product.id, item.quantity - 1, item.unitType, item.variant?.id)
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("btn_cart_minus_$tagSuffix")
                                    ) {
                                        Icon(
                                            Icons.Outlined.Remove,
                                            contentDescription = "Reduce quantity",
                                            modifier = Modifier.size(16.dp),
                                            tint = PrimaryInk
                                        )
                                    }

                                    Text(
                                        text = "${item.quantity}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = PrimaryInk,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp)
                                            .clickable {
                                                cartItemForDialog = item
                                                productForQuantityDialog = item.product
                                            }
                                            .testTag("txt_cart_qty_$tagSuffix")
                                    )

                                    IconButton(
                                        onClick = {
                                            AppSoundEffectManager.playClick()
                                            onAddToCart(item.product, 1, item.unitType, item.customUnitPrice, item.variant)
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("btn_cart_plus_$tagSuffix")
                                    ) {
                                        Icon(
                                            Icons.Outlined.Add,
                                            contentDescription = "Increase quantity",
                                            modifier = Modifier.size(16.dp),
                                            tint = PrimaryInk
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(6.dp))

                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        onRemoveCartItem(item.product.id, item.unitType, item.variant?.id)
                                    },
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(CrimsonErrorBg, RoundedCornerShape(8.dp))
                                        .testTag("btn_remove_cart_item_$tagSuffix")
                                ) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "Remove product",
                                        modifier = Modifier.size(16.dp),
                                        tint = CrimsonError
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

                    val totalAmount = cartItems.sumOf { it.lineTotal }
                    val totalRetailerMargin = cartItems.sumOf { it.lineRetailerMargin }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Total", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", totalAmount)}",
                            style = KpiNumberMediumStyle,
                            color = PrimaryInk
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Retailer Profit Margin", fontSize = 12.sp, color = SecondaryMuted, fontWeight = FontWeight.Medium)
                        Text("+₹${String.format(Locale.US, "%.2f", totalRetailerMargin)}", fontSize = 12.sp, color = AlertAmber, fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Subtle Ready Indicator Banner
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_ready_for_confirmation_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.CheckCircle,
                                containerColor = ForestGreen,
                                iconTint = PureWhite,
                                badgeSize = 32.dp,
                                iconSize = 18.dp,
                                cornerRadius = 16.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Ready for Confirmation",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = ForestGreen
                                )
                                Text(
                                    text = "${billingTier.displayLabel} · ${cartItems.sumOf { it.qtyPieces }} pcs · ₹${String.format(Locale.US, "%.2f", totalAmount)}",
                                    fontSize = 11.5.sp,
                                    color = PrimaryInk
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // OPTION A: CONFIRM ORDER (SAVE ONLY)
                    ApplePrimaryButton(
                        text = if (isSubmitting) "Confirming..." else "Confirm Order (Save Only)",
                        onClick = onSubmitOptionA,
                        enabled = !isSubmitting,
                        leadingIcon = Icons.Outlined.Check,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("action_submit_only")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // OPTION B: CONFIRM & SEND TO WHATSAPP
                    ApplePrimaryButton(
                        text = if (isSubmitting) "Sending..." else "Confirm & Send Retailer WhatsApp",
                        onClick = onSubmitOptionB,
                        enabled = !isSubmitting,
                        containerColor = ForestGreenDark,
                        leadingIcon = Icons.AutoMirrored.Outlined.Send,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("action_submit_and_send_whatsapp")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // SHARE CURRENT ORDER SUMMARY (WHATSAPP)
                    OutlinedButton(
                        onClick = onShareCurrentOrderWhatsApp,
                        enabled = !isSubmitting && cartItems.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("action_share_current_order_whatsapp")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Share Summary (WhatsApp)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = ForestGreen,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Business WhatsApp Information Banner
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Official WhatsApp: +91 79047 46001",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PrimaryInk
                                )
                            }
                            Text(
                                text = "Send to HQ ↗",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                modifier = Modifier.clickable { onShareToBusinessWhatsApp() }
                            )
                        }
                    }
                }
            }
        }
    }

        if (cartItems.isNotEmpty() && !isBillReviewVisible) {
            val totalCartAmount = cartItems.sumOf { it.lineTotal }
            Surface(
                onClick = {
                    AppSoundEffectManager.playClick()
                    coroutineScope.launch {
                        val targetIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        listState.animateScrollToItem(targetIndex)
                    }
                },
                shape = RoundedCornerShape(999.dp),
                color = ForestGreen,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(min = 50.dp)
                    .testTag("floating_confirm_bill_pill")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${cartItems.size} Item${if (cartItems.size == 1) "" else "s"} • ₹${String.format(Locale.US, "%,.0f", totalCartAmount)}",
                        color = PureWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Confirm Bill",
                            color = PureWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    // Explicit Unit, Variant & Quantity Entry Dialog (Mandatory business rule)
    productForQuantityDialog?.let { prod ->
        val prodVariants = variantsByProduct[prod.id].orEmpty()
        val editingItem = cartItemForDialog ?: cartItems.find { it.product.id == prod.id }
        ProductQuantityTypeSelectionDialog(
            isOpen = true,
            product = prod,
            currentCartItem = editingItem,
            variants = prodVariants,
            initialVariant = editingItem?.variant,
            billingTier = billingTier,
            onDismiss = {
                productForQuantityDialog = null
                cartItemForDialog = null
            },
            onConfirm = { unitType, qty, customUnitPrice, selectedVariant ->
                val activeCartEditing = cartItemForDialog
                if (activeCartEditing != null &&
                    activeCartEditing.variant?.id == selectedVariant?.id &&
                    activeCartEditing.unitType.equals(unitType, ignoreCase = true)
                ) {
                    onUpdateQty(prod.id, qty, unitType, selectedVariant?.id)
                } else {
                    onAddToCart(prod, qty, unitType, customUnitPrice, selectedVariant)
                }
                productForQuantityDialog = null
                cartItemForDialog = null
            }
        )
    }
}

/**
 * Tab 2: Authorized Order History & Bills View
 */
@Composable
private fun AuthorizedBillsView(
    orders: List<OrderEntity>,
    context: Context,
    viewModel: AgencyViewModel,
    currentUser: com.example.data.model.UserEntity,
    onExportReport: () -> Unit,
    onRequestReplacementForOrder: (OrderEntity) -> Unit,
    onViewBill: (OrderEntity) -> Unit
) {
    val billScope = rememberCoroutineScope()
    val sortedOrders = remember(orders) { orders.sortedByDescending { it.createdAt } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (orders.isNotEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth().testTag("export_bills_header_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (currentUser.role == UserRole.STAFF) "My Route Sales Report" else "Agency Sales Register",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "${orders.size} Orders · ₹${String.format(Locale.US, "%.2f", orders.sumOf { it.totalAmount })}",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onExportReport,
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_export_all_bills")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Export",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
        if (orders.isEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(icon = Icons.Outlined.Receipt)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No authorized bills found", fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                        Text("Submit orders to view authorized bills here.", fontSize = 12.sp, color = SecondaryMuted)
                    }
                }
            }
        }

        items(sortedOrders, key = { it.id }) { order ->
            MobileAuthorizedBillCard(
                order = order,
                onRequestReplacement = { onRequestReplacementForOrder(order) },
                onViewBill = { onViewBill(order) },
                onPrint = {
                    val shop = viewModel.shops.value.find { it.id == order.shopId }
                    billScope.launch {
                        val items = viewModel.getOrderItems(order.id)
                        viewModel.printThermalReceiptForOrder(order, items, shop)
                    }
                },
                onSendWhatsApp = { viewModel.resendOrderWhatsApp(order, context) }
            )
        }
    }
}

/**
 * Clean 3-row mobile Product Card designed for narrow phones (320dp–412dp) and large system fonts.
 */
@Composable
fun MobileOrderProductCard(
    product: ProductEntity,
    prodVariants: List<ProductVariantEntity> = emptyList(),
    productCartItems: List<CartItem> = emptyList(),
    inCart: CartItem? = null,
    currentQty: Int = 0,
    billingTier: com.example.data.repository.BillingTier = com.example.data.repository.BillingTier.RETAILER,
    onCardClick: () -> Unit,
    onQuickTrayClick: () -> Unit,
    onQuickPieceClick: () -> Unit = {},
    onVariantClick: (ProductVariantEntity) -> Unit = {}
) {
    val isCustomerMrp = billingTier == com.example.data.repository.BillingTier.CUSTOMER_MRP
    val activeTrayRate = if (isCustomerMrp) product.mrp else product.sellingPrice
    val activePieceRate = if (isCustomerMrp) product.pieceMrp else product.pieceSellingPrice

    AppleCard(
        onClick = onCardClick,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_card_${product.id}")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Small product thumbnail + Product Name, Tray info & SKU
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProductPackagingImage(
                    product = product,
                    size = 56.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = product.name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!product.isRateConfigured) {
                            Spacer(modifier = Modifier.width(6.dp))
                            AppleStatusPill(
                                text = "Rate Pending",
                                containerColor = AlertAmberBg,
                                contentColor = AlertAmber
                            )
                        } else if (product.updatedAt > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            AppleStatusPill(
                                text = product.category,
                                containerColor = SoftSage,
                                contentColor = ForestGreen
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "1 Tray = ${product.safeTrayCount} pcs · ${product.displayPackSize} · ${product.sku}",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Row 2: Price & Stock 2-column grid (reflecting active Retailer vs MRP tier)
            Surface(
                color = WarmOffWhite,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (isCustomerMrp) "MRP" else "Retailer"}: ₹${String.format(Locale.US, "%.2f", activeTrayRate)}/T",
                            style = TabularAmountStyle,
                            color = if (isCustomerMrp) AlertAmber else ForestGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("product_rate_${product.id}")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", activePieceRate)}/pc",
                            style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = PrimaryInk,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.End,
                            modifier = Modifier.testTag("product_mrp_${product.id}")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppleStatusPill(
                            text = if (isCustomerMrp) {
                                "Customer MRP · ₹${String.format(Locale.US, "%.0f", product.pieceMrp)}/pc"
                            } else {
                                "MRP ₹${String.format(Locale.US, "%.0f", product.pieceMrp)}/pc (+₹${String.format(Locale.US, "%.0f", product.retailerMarginPerUnit)}/T)"
                            },
                            containerColor = AlertAmberBg,
                            contentColor = AlertAmber
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Stock: ${product.stockQty} T",
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (product.stockQty <= 5) CrimsonError else ForestGreen,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Optional horizontal variant chips
            if (prodVariants.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    prodVariants.forEach { v ->
                        val effRate = if (isCustomerMrp) v.effectiveMrp(product.mrp) else v.effectiveSellingPrice(product.sellingPrice)
                        Surface(
                            color = if (v.stockQty > 0) SoftSage else CrimsonErrorBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (v.stockQty > 0) ForestGreen.copy(alpha = 0.25f) else CrimsonError.copy(alpha = 0.3f)),
                            modifier = Modifier.clickable { onVariantClick(v) }
                        ) {
                            Text(
                                text = "${v.attributeValue} · ₹${String.format(Locale.US, "%.0f", effRate)} (${v.stockQty} crt)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (v.stockQty > 0) ForestGreen else CrimsonError,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Row 3: Quick Tray (+1T = N pcs) and Custom/Cart Entry side-by-side with generous >= 100dp widths
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (product.stockQty > 0 && product.isRateConfigured) {
                        OutlinedButton(
                            onClick = onQuickTrayClick,
                            enabled = product.isRateConfigured && product.stockQty > 0,
                            border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("quick_tray_${product.id}")
                        ) {
                            Text(
                                text = "+1T (${product.safeTrayCount})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (currentQty > 0) {
                        Button(
                            onClick = onCardClick,
                            colors = ButtonDefaults.buttonColors(containerColor = SoftSage),
                            border = BorderStroke(1.dp, ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("edit_cart_${product.id}")
                        ) {
                            Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreen)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${productCartItems.sumOf { it.qtyPieces }} pcs",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Button(
                            onClick = onCardClick,
                            enabled = product.isRateConfigured && (product.stockQty > 0 || prodVariants.any { it.stockQty > 0 }),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                disabledContainerColor = HairlineBorder
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("add_to_cart_${product.id}")
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (product.isRateConfigured) PureWhite else SecondaryMuted
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (product.isRateConfigured) "Qty" else "Rate Pending",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (product.isRateConfigured) PureWhite else SecondaryMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (product.stockQty > 0 && product.isRateConfigured) {
                    OutlinedButton(
                        onClick = onQuickPieceClick,
                        enabled = product.isRateConfigured && product.stockQty > 0,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quick_piece_${product.id}")
                    ) {
                        Text(
                            text = "+1 Loose Piece",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Mobile-safe Authorized Bill Card with non-wrapping status pill and clean 2x2 action grid.
 */
@Composable
fun MobileAuthorizedBillCard(
    order: OrderEntity,
    onRequestReplacement: () -> Unit,
    onViewBill: () -> Unit,
    onPrint: () -> Unit,
    onSendWhatsApp: () -> Unit
) {
    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_card_${order.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = order.shopName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    color = PrimaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Inv · ${order.id}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            AppleStatusPill(
                text = "CASH DELIVERED",
                containerColor = SoftSage,
                contentColor = ForestGreen,
                modifier = Modifier.testTag("bill_badge_${order.id}")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val billDateFormat = remember { SimpleDateFormat("dd MMM yyyy · hh:mm a", Locale.getDefault()) }
        Text(
            text = "${billDateFormat.format(Date(order.createdAt))} · ${order.staffName}",
            fontSize = 12.sp,
            color = SecondaryMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                style = KpiNumberMediumStyle,
                color = PrimaryInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            AppleStatusPill(
                text = "Margin ₹${String.format(Locale.US, "%.2f", order.totalRetailerMargin)}",
                containerColor = AlertAmberBg,
                contentColor = AlertAmber
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRequestReplacement,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("cold_chain_return_${order.id}")
                ) {
                    Text(
                        text = "Return",
                        fontSize = 12.sp,
                        color = PrimaryInk,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onViewBill,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("view_bill_${order.id}")
                ) {
                    Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(15.dp), tint = PrimaryInk)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "View Bill",
                        fontSize = 12.sp,
                        color = PrimaryInk,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPrint,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("print_bill_${order.id}")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(15.dp), tint = ForestGreen)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Print",
                        fontSize = 12.sp,
                        color = ForestGreen,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onSendWhatsApp,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("resend_whatsapp_${order.id}")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(15.dp), tint = PureWhite)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "WhatsApp",
                        fontSize = 12.sp,
                        color = PureWhite,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Bill Invoice Details Dialog
 */
@Composable
private fun InvoiceDetailsDialog(
    order: OrderEntity,
    items: List<OrderItemEntity>,
    onDismiss: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onSendBusinessWhatsApp: () -> Unit = {},
    onPrintThermal: () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(icon = Icons.Outlined.Receipt, badgeSize = 36.dp, iconSize = 18.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("Authorized Invoice", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                    Text(order.id, fontSize = 11.5.sp, color = SecondaryMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                val invoiceDialogDateFormat = remember { SimpleDateFormat("dd MMM yyyy · hh:mm a", Locale.getDefault()) }
                Text(order.shopName, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                Text(invoiceDialogDateFormat.format(Date(order.createdAt)), fontSize = 11.5.sp, color = SecondaryMuted)
                Spacer(modifier = Modifier.height(4.dp))
                AppleStatusPill(text = "CASH ONLY · DELIVERED", containerColor = SoftSage, contentColor = ForestGreen)

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = HairlineBorder)

                items.forEach { itm ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val itemTitle = if (!itm.variantName.isNullOrBlank()) {
                                "${itm.quantity} × ${itm.productName} (${itm.variantName})"
                            } else {
                                "${itm.quantity} × ${itm.productName}"
                            }
                            Text(itemTitle, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
                            val skuPrefix = if (itm.sku.isNotBlank()) "SKU: ${itm.sku} · " else ""
                            Text("${skuPrefix}Rate ₹${itm.sellingPrice} · MRP ₹${itm.mrp}", fontSize = 10.5.sp, color = SecondaryMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("₹${itm.lineTotal}", style = TabularAmountStyle, color = PrimaryInk)
                            Text("+₹${itm.lineRetailerMargin} margin", fontSize = 10.sp, color = AlertAmber)
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = HairlineBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                    Text("₹${order.totalAmount}", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = ForestGreen)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Official Business WhatsApp: +91 79047 46001",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = ForestGreen
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onPrintThermal,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.testTag("dialog_print_thermal_btn")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreen)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Print", fontSize = 11.5.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onSendBusinessWhatsApp,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.testTag("dialog_whatsapp_hq_btn")
                ) {
                    Text("HQ ↗", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onSendWhatsApp,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    modifier = Modifier.testTag("dialog_whatsapp_customer_btn")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(14.dp), tint = PureWhite)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp", fontSize = 11.5.sp, color = PureWhite)
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Text("Close", color = SecondaryMuted)
            }
        }
    )
}

/**
 * Dedicated Full-Screen Settlement & Cash Change Return Step.
 */
@Composable
fun SettlementClosingView(
    order: OrderEntity,
    viewModel: AgencyViewModel,
    onCompleteAndClose: () -> Unit
) {
    val context = LocalContext.current
    var cashCollectedInput by remember(order.id) {
        mutableStateOf(String.format(Locale.US, "%.0f", order.totalAmount))
    }
    var orderItems by remember(order.id) {
        mutableStateOf<List<OrderItemEntity>>(emptyList())
    }

    androidx.compose.runtime.LaunchedEffect(order.id) {
        orderItems = viewModel.getOrderItems(order.id)
    }

    val cashCollected = cashCollectedInput.toDoubleOrNull() ?: 0.0
    val changeToReturn = (cashCollected - order.totalAmount).coerceAtLeast(0.0)
    val balancePending = (order.totalAmount - cashCollected).coerceAtLeast(0.0)
    val isExactPayment = kotlin.math.abs(cashCollected - order.totalAmount) < 0.01

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Success Header
        Card(
            colors = CardDefaults.cardColors(containerColor = ForestGreen),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settlement_success_header")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(PureWhite.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = "Success",
                        tint = PureWhite,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "ORDER CONFIRMED",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LightSoftSage
                )
                Text(
                    text = "Invoice #${order.id.takeLast(8)}",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PureWhite
                )
                val settlementDateFormat = remember { SimpleDateFormat("dd MMM yyyy · hh:mm a", Locale.getDefault()) }
                Text(
                    text = settlementDateFormat.format(Date(order.createdAt)),
                    fontSize = 12.sp,
                    color = PureWhite.copy(alpha = 0.82f)
                )
            }
        }

        // Retailer Shop Details Card
        AppleCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.shopName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Delivered by ${order.staffName}",
                        fontSize = 12.5.sp,
                        color = SecondaryMuted
                    )
                }
                AppleStatusPill(
                    text = "CASH PAYMENT",
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                )
            }
        }

        // Total Bill Amount Highlight Card
        AppleCard(
            borderColor = ForestGreen,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settlement_total_card")
        ) {
            Text(
                text = "Total Bill Amount",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = SecondaryMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                    style = KpiNumberLargeStyle,
                    color = ForestGreen
                )
                Text(
                    text = "${orderItems.size} items",
                    fontSize = 12.sp,
                    color = SecondaryMuted,
                    fontWeight = FontWeight.Medium
                )
            }

            if (order.totalRetailerMargin > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Retailer Margin: +₹${String.format(Locale.US, "%.2f", order.totalRetailerMargin)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AlertAmber
                )
            }

            if (orderItems.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)
                orderItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val label = if (!item.variantName.isNullOrBlank()) {
                            "${item.quantity} ${item.unit} · ${item.productName} (${item.variantName})"
                        } else {
                            "${item.quantity} ${item.unit} · ${item.productName}"
                        }
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = PrimaryInk,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", item.lineTotal)}",
                            style = TabularAmountStyle,
                            color = PrimaryInk
                        )
                    }
                }
            }
        }

        // Cash Collection & Return Change Calculator Card
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settlement_calculator_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Cash Collection & Change Return",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Text(
                    text = "Enter amount received from the retailer to calculate change:",
                    fontSize = 12.sp,
                    color = SecondaryMuted
                )

                OutlinedTextField(
                    value = cashCollectedInput,
                    onValueChange = { cashCollectedInput = it },
                    label = { Text("Cash Received from Retailer (₹)") },
                    prefix = { Text("₹ ", fontWeight = FontWeight.SemiBold, color = PrimaryInk) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_cash_collected"),
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isExactPayment,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            cashCollectedInput = String.format(Locale.US, "%.0f", order.totalAmount)
                        },
                        label = { Text("Exact (₹${order.totalAmount.toInt()})", fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ForestGreen,
                            selectedLabelColor = PureWhite
                        ),
                        modifier = Modifier.testTag("chip_exact_cash")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val nextHundred = (kotlin.math.ceil(order.totalAmount / 100.0) * 100.0).toInt()
                            val target = if (nextHundred > order.totalAmount) nextHundred else nextHundred + 100
                            cashCollectedInput = target.toString()
                        },
                        label = { Text("Round ₹100", fontSize = 11.5.sp) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val nextFiveHundred = (kotlin.math.ceil(order.totalAmount / 500.0) * 500.0).toInt()
                            val target = if (nextFiveHundred > order.totalAmount) nextFiveHundred else nextFiveHundred + 500
                            cashCollectedInput = target.toString()
                        },
                        label = { Text("Round ₹500", fontSize = 11.5.sp) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val currentVal = cashCollectedInput.toDoubleOrNull() ?: order.totalAmount
                            cashCollectedInput = (currentVal + 100).toInt().toString()
                        },
                        label = { Text("+₹100", fontSize = 11.5.sp) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val currentVal = cashCollectedInput.toDoubleOrNull() ?: order.totalAmount
                            cashCollectedInput = (currentVal + 500).toInt().toString()
                        },
                        label = { Text("+₹500", fontSize = 11.5.sp) }
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                if (cashCollected >= order.totalAmount) {
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("banner_change_return")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "CHANGE TO RETURN",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", changeToReturn)}",
                                style = KpiNumberLargeStyle,
                                color = ForestGreen
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (changeToReturn == 0.0) "Exact cash collected. No change needed." else "Return ₹${String.format(Locale.US, "%.2f", changeToReturn)} to retailer",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryInk
                            )
                        }
                    }
                } else {
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("banner_balance_pending")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "PARTIAL CASH RECEIVED",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AlertAmber
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Pending: ₹${String.format(Locale.US, "%.2f", balancePending)}",
                                style = KpiNumberMediumStyle,
                                color = AlertAmber
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", balancePending)} balance remains for ${order.shopName}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryInk
                            )
                        }
                    }
                }
            }
        }

        // WhatsApp & Thermal Print Actions
        AppleCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Bill Dispatch (+91 79047 46001)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SecondaryMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.resendOrderWhatsApp(order, context, sendToBusinessHq = false)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_settlement_whatsapp_customer")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retailer WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                    }
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.resendOrderWhatsApp(order, context, sendToBusinessHq = true)
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_settlement_whatsapp_hq")
                    ) {
                        Text("VJ Agency HQ ↗", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val targetShop = viewModel.shops.value.find { it.id == order.shopId }
                        viewModel.printThermalReceiptForOrder(order, orderItems, targetShop)
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_settlement_thermal_print")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp), tint = PrimaryInk)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Thermal Print Receipt (58mm)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Complete & Next Shop on Route Button
        ApplePrimaryButton(
            text = "Complete & Next Shop on Route →",
            onClick = {
                AppSoundEffectManager.playOrderConfirm()
                viewModel.updateSettlementCashCollected(order.id, cashCollected)
                onCompleteAndClose()
            },
            leadingIcon = Icons.Outlined.CheckCircle,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("btn_complete_close_order")
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}
