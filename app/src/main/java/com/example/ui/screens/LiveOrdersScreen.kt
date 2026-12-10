package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ShopEntity
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.ThermalReceiptPreviewDialog
import com.example.ui.components.buildDynamicStaffFilterTabs
import com.example.ui.components.isOrderOnDate
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.CardSurface
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.SoftSage
import com.example.ui.theme.agencyColors
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import com.example.util.ThermalReceiptPrinter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * LiveOrdersScreen Component
 *
 * Dedicated Admin live order monitoring terminal synced with Firebase Firestore & Google Sheets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveOrdersScreen(
    viewModel: AgencyViewModel,
    onConnectGoogleSheets: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current

    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val isRealtimeStreaming by viewModel.isRealtimeStreamingActive.collectAsStateWithLifecycle()
    val newInboundOrderAlert by viewModel.newInboundOrderAlert.collectAsStateWithLifecycle()
    val liveSnapshotStatus by viewModel.liveSnapshotStatus.collectAsStateWithLifecycle()
    val googleSheetsWorkbook by viewModel.googleSheetsWorkbook.collectAsStateWithLifecycle()
    val syncedSheetOrderIds by viewModel.syncedSheetOrderIds.collectAsStateWithLifecycle()
    val isSheetSyncing by viewModel.isSheetSyncing.collectAsStateWithLifecycle()

    LaunchedEffect(googleSheetsWorkbook?.spreadsheetId) {
        if (googleSheetsWorkbook != null) {
            viewModel.syncOrdersWithGoogleSheetSilentlyIfReady()
        }
    }

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }

    var selectedStaffId by remember { mutableStateOf<String?>(null) }
    var showTodayOnly by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var inspectedOrder by remember { mutableStateOf<OrderEntity?>(null) }
    var thermalReceiptOrder by remember { mutableStateOf<OrderEntity?>(null) }

    // Pulsing animation for Realtime live indicator
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    // Consolidated, state-based deduplication of all confirmed orders from Room + Firestore
    val consolidatedOrdersDeduplicated by remember(orders) {
        derivedStateOf {
            orders.distinctBy { it.id }.sortedByDescending { it.createdAt }
        }
    }

    // Today's orders subset
    val todayOrdersDeduplicated by remember(consolidatedOrdersDeduplicated) {
        derivedStateOf {
            consolidatedOrdersDeduplicated.filter { isOrderOnDate(it.createdAt, todayStr) }
        }
    }

    val activeScopeOrders = if (showTodayOnly) todayOrdersDeduplicated else consolidatedOrdersDeduplicated

    val totalScopeSales = remember(activeScopeOrders) {
        activeScopeOrders.sumOf { it.totalAmount }
    }
    val totalScopeCash = remember(activeScopeOrders) {
        activeScopeOrders.sumOf { it.cashReceived }
    }

    val staffTabs = remember(allUsers, activeScopeOrders) {
        buildDynamicStaffFilterTabs(
            staffUsers = allUsers,
            orders = activeScopeOrders,
            allLabelPrefix = "All Staff"
        )
    }

    val selectedTabIndex = remember(staffTabs, selectedStaffId) {
        val idx = staffTabs.indexOfFirst { it.staffId == selectedStaffId }
        if (idx >= 0) idx else 0
    }
    val targetStaffId = staffTabs.getOrNull(selectedTabIndex)?.staffId

    val filteredLiveOrders by remember(activeScopeOrders, targetStaffId, searchQuery) {
        derivedStateOf {
            val listByStaff = if (targetStaffId == null) {
                activeScopeOrders
            } else {
                activeScopeOrders.filter { it.staffId == targetStaffId }
            }

            val searchTrim = searchQuery.trim()
            val searched = if (searchTrim.isEmpty()) {
                listByStaff
            } else {
                listByStaff.filter {
                    it.shopName.contains(searchTrim, ignoreCase = true) ||
                            it.staffName.contains(searchTrim, ignoreCase = true) ||
                            it.staffId.contains(searchTrim, ignoreCase = true) ||
                            it.id.contains(searchTrim, ignoreCase = true)
                }
            }

            searched.sortedByDescending { it.createdAt }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = LightSoftSage,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(10.dp)
                                .alpha(pulseAlpha)
                        ) {}
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "Live Orders Monitor",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                color = PureWhite,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    liveSnapshotStatus.ordersLive && googleSheetsWorkbook != null ->
                                        "SnapshotListener Live + Sheet '${googleSheetsWorkbook?.spreadsheetTitle}'"
                                    liveSnapshotStatus.ordersLive ->
                                        "SnapshotListener Live • Auto-updating orders"
                                    googleSheetsWorkbook != null ->
                                        "Firestore Live + Sheet Webhook '${googleSheetsWorkbook?.spreadsheetTitle}'"
                                    else ->
                                        "Firestore Live • Optional Sheet Webhook"
                                },
                                fontSize = 11.sp,
                                color = PureWhite.copy(alpha = 0.82f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("live_orders_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = PureWhite
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            if (googleSheetsWorkbook == null) {
                                onConnectGoogleSheets()
                            } else {
                                viewModel.syncOrdersWithGoogleSheetNow()
                            }
                        },
                        enabled = !isSheetSyncing,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_orders_sheet_sync_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TableChart,
                            contentDescription = "Sync with Google Sheets",
                            tint = LightSoftSage,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when {
                                isSheetSyncing -> "Syncing..."
                                googleSheetsWorkbook == null -> "Link Sheet"
                                else -> "Sync Sheet"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LightSoftSage,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    IconButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.triggerRealtimePoll()
                            if (googleSheetsWorkbook != null) {
                                viewModel.syncOrdersWithGoogleSheetNow()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("live_orders_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Trigger Refresh",
                            tint = PureWhite
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.agencyColors.topBarContainer,
                    titleContentColor = PureWhite
                )
            )
        },
        containerColor = WarmOffWhite
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live Status Header Banner
            Surface(
                color = ForestGreenDark,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = LightSoftSage,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRealtimeStreaming) "Firestore & Sheets Sync: Active" else "Streaming Ready",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = PureWhite
                        )
                    }
                }
            }

            // Summary Metrics Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppleCard(
                    contentPadding = 12.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (showTodayOnly) "Today's Bills" else "All Bills",
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${activeScopeOrders.size}",
                        style = KpiNumberMediumStyle.copy(fontSize = 20.sp),
                        color = PrimaryInk,
                        maxLines = 1
                    )
                }

                AppleCard(
                    contentPadding = 12.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Total Sales",
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "₹${String.format(Locale.getDefault(), "%,.0f", totalScopeSales)}",
                        style = KpiNumberMediumStyle.copy(fontSize = 20.sp),
                        color = ForestGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AppleCard(
                    contentPadding = 12.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Cash In",
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "₹${String.format(Locale.getDefault(), "%,.0f", totalScopeCash)}",
                        style = KpiNumberMediumStyle.copy(fontSize = 20.sp),
                        color = ForestGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("live_orders_search_input"),
                placeholder = { Text("Search by Retailer, Employee, or Order #...", fontSize = 12.5.sp, color = SecondaryMuted) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = SecondaryMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors()
            )

            // Date Filter & Dynamic Employee Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Synced across Admin & Staff via Firestore",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = SecondaryMuted,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = !showTodayOnly,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showTodayOnly = !showTodayOnly
                    },
                    label = {
                        Text(
                            text = if (showTodayOnly) "Today Only" else "All Dates (${consolidatedOrdersDeduplicated.size})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SoftSage,
                        selectedLabelColor = ForestGreen
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chip_live_orders_date_filter")
                )
            }

            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = CardSurface,
                contentColor = ForestGreen,
                edgePadding = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                staffTabs.forEachIndexed { index, tab ->
                    val isSelected = selectedTabIndex == index
                    Tab(
                        selected = isSelected,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            selectedStaffId = tab.staffId
                        },
                        text = {
                            Text(
                                text = tab.label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) ForestGreen else SecondaryMuted
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_orders_tab_$index")
                    )
                }
            }

            // Main Live Orders Feed List
            if (filteredLiveOrders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Receipt,
                            contentDescription = null,
                            tint = HairlineBorder,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) {
                                "No orders match '$searchQuery'"
                            } else if (showTodayOnly) {
                                "No orders recorded yet today"
                            } else {
                                "No orders recorded yet"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "New orders confirmed by delivery staff sync live via Firestore & Apps Script Webhook across phones.",
                            fontSize = 12.5.sp,
                            color = SecondaryMuted,
                            textAlign = TextAlign.Center
                        )
                        if (showTodayOnly && consolidatedOrdersDeduplicated.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { showTodayOnly = false },
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CardSurface,
                                    contentColor = ForestGreen
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Show All Dates (${consolidatedOrdersDeduplicated.size})", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("live_orders_list")
                ) {
                    items(
                        items = filteredLiveOrders,
                        key = { it.id } // Strict deduplication key on order_id
                    ) { order ->
                        val matchingShop = shops.find { it.id == order.shopId }
                        LiveOrderItemCard(
                            order = order,
                            shop = matchingShop,
                            isSheetSynced = order.id in syncedSheetOrderIds,
                            viewModel = viewModel,
                            onInspect = { inspectedOrder = order },
                            onPrintReceipt = { thermalReceiptOrder = order }
                        )
                    }
                }
            }
        }
    }

    // Modal Inspection Dialog
    inspectedOrder?.let { order ->
        val matchingShop = shops.find { it.id == order.shopId }
        LiveOrderDetailDialog(
            order = order,
            shop = matchingShop,
            viewModel = viewModel,
            onDismiss = { inspectedOrder = null },
            onPrintReceipt = {
                thermalReceiptOrder = order
                inspectedOrder = null
            }
        )
    }

    // Thermal Receipt Preview Dialog
    thermalReceiptOrder?.let { order ->
        var orderItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }
        val matchingShop = shops.find { it.id == order.shopId }

        LaunchedEffect(order.id) {
            orderItems = viewModel.getOrderItems(order.id)
        }

        if (orderItems.isNotEmpty() && matchingShop != null) {
            val validShop = matchingShop
            val formattedReceipt = remember(order, orderItems, validShop) {
                ThermalReceiptPrinter.formatOrderReceipt(order, orderItems, validShop)
            }
            ThermalReceiptPreviewDialog(
                receipt = formattedReceipt,
                onDismiss = { thermalReceiptOrder = null }
            )
        }
    }
}

/**
 * Individual Live Order Item Card with collapsible ordered items and employee/retailer details.
 */
@Composable
private fun LiveOrderItemCard(
    order: OrderEntity,
    shop: ShopEntity?,
    isSheetSynced: Boolean,
    viewModel: AgencyViewModel,
    onInspect: () -> Unit,
    onPrintReceipt: () -> Unit
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(false) }
    var orderItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }

    LaunchedEffect(order.id) {
        orderItems = viewModel.getOrderItems(order.id)
    }

    val isNewToday = remember(order.createdAt) {
        System.currentTimeMillis() - order.createdAt < 300_000L // 5 mins ago
    }

    val relativeTime = remember(order.createdAt) {
        val diffMs = System.currentTimeMillis() - order.createdAt
        val mins = (diffMs / 60_000L).toInt()
        when {
            mins <= 0 -> "Just now"
            mins < 60 -> "${mins}m ago"
            else -> {
                val hours = mins / 60
                "${hours}h ${mins % 60}m ago"
            }
        }
    }

    val exactTime = remember(order.createdAt) {
        SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(order.createdAt))
    }

    AppleCard(
        borderColor = if (isNewToday) AlertAmber else HairlineBorder,
        contentPadding = 16.dp,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("live_order_card_${order.id}")
    ) {
        // Header Row: Order Number, Live Badge, and Timestamp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "#${order.id}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = PrimaryInk
                )
                if (isNewToday) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AppleStatusPill(
                        text = "LIVE",
                        containerColor = AlertAmberBg,
                        contentColor = AlertAmber,
                        icon = Icons.Outlined.Bolt
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = relativeTime,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isNewToday) AlertAmber else SecondaryMuted
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "($exactTime)",
                    fontSize = 10.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Retailer Details Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppleIconBadge(
                icon = Icons.Outlined.Storefront,
                badgeSize = 38.dp,
                iconSize = 20.dp
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = order.shopName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Owner: ${shop?.ownerName ?: "Retailer"} • Phone: ${shop?.phone ?: "—"}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }

            if (!shop?.phone.isNullOrEmpty()) {
                IconButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${shop?.phone}"))
                        context.startActivity(intent)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Call,
                        contentDescription = "Call Retailer",
                        tint = ForestGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Employee Details Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = WarmOffWhite,
                shape = CircleShape,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = SecondaryMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "Staff: ${order.staffName}",
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = PrimaryInk
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                color = WarmOffWhite,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = order.staffId,
                    fontSize = 10.sp,
                    color = SecondaryMuted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (isSheetSynced) {
                AppleStatusPill(
                    text = "Sheet Synced",
                    containerColor = SoftSage,
                    contentColor = ForestGreen,
                    modifier = Modifier.testTag("badge_sheet_synced_${order.id}")
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            AppleStatusPill(
                text = order.status,
                containerColor = SoftSage,
                contentColor = ForestGreen
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Financials Row: Total, Payment Mode, Cash Received
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Order Total", fontSize = 11.sp, color = SecondaryMuted, maxLines = 1, softWrap = false)
                Text(
                    text = "₹${String.format(Locale.getDefault(), "%,.2f", order.totalAmount)}",
                    style = TabularAmountStyle.copy(fontSize = 19.sp),
                    color = ForestGreen,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                AppleStatusPill(
                    text = order.paymentMode,
                    containerColor = if (order.paymentMode == "CASH") SoftSage else WarmOffWhite,
                    contentColor = if (order.paymentMode == "CASH") ForestGreen else PrimaryInk
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Cash: ₹${String.format(Locale.getDefault(), "%,.0f", order.cashReceived)}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        // Expandable Ordered Items Section
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { isExpanded = !isExpanded }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${orderItems.size} Ordered Items",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = ForestGreen
            )
            Icon(
                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (isExpanded) "Collapse items" else "Expand items",
                tint = ForestGreen,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp)
            ) {
                orderItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.productName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = PrimaryInk
                            )
                            Text(
                                text = "${item.quantity} ${item.unit} @ ₹${item.sellingPrice}",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted
                            )
                        }
                        Text(
                            text = "₹${String.format(Locale.getDefault(), "%,.2f", item.lineTotal)}",
                            style = TabularAmountStyle.copy(fontSize = 12.5.sp),
                            color = PrimaryInk
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Action Buttons (clean equal-width 3-column mobile row with >=48.dp touch targets)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    viewModel.resendOrderWhatsApp(order, context)
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CardSurface,
                    contentColor = ForestGreen
                ),
                border = BorderStroke(1.dp, ForestGreen),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("live_card_whatsapp_btn_${order.id}")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(14.dp), tint = ForestGreen)
                Spacer(modifier = Modifier.width(4.dp))
                Text("WhatsApp", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
                onClick = onPrintReceipt,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CardSurface,
                    contentColor = PrimaryInk
                ),
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Print Bill", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }

            Button(
                onClick = onInspect,
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                shape = RoundedCornerShape(10.dp),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Inspect", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Detailed Order Inspection Dialog with comprehensive item breakdown and customer details.
 */
@Composable
private fun LiveOrderDetailDialog(
    order: OrderEntity,
    shop: ShopEntity?,
    viewModel: AgencyViewModel,
    onDismiss: () -> Unit,
    onPrintReceipt: () -> Unit
) {
    val context = LocalContext.current
    var orderItems by remember { mutableStateOf<List<OrderItemEntity>>(emptyList()) }

    LaunchedEffect(order.id) {
        orderItems = viewModel.getOrderItems(order.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Order #${order.id}",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = PrimaryInk
                    )
                    val detailDateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }
                    Text(
                        text = detailDateFormat.format(Date(order.createdAt)),
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
                AppleStatusPill(
                    text = order.status,
                    containerColor = SoftSage,
                    contentColor = ForestGreen
                )
            }
        },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                // Retailer Details
                item {
                    AppleCard(
                        containerColor = WarmOffWhite,
                        contentPadding = 12.dp,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Retailer / Store Details", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = SecondaryMuted)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(order.shopName, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                        Text("Proprietor: ${shop?.ownerName ?: "Store In-charge"}", fontSize = 11.5.sp, color = PrimaryInk)
                        Text("Phone: ${shop?.phone ?: "—"}", fontSize = 11.5.sp, color = PrimaryInk)
                        Text("Route: ${shop?.route ?: "Main Distribution Line"}", fontSize = 11.sp, color = SecondaryMuted)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Employee Details
                item {
                    AppleCard(
                        containerColor = WarmOffWhite,
                        contentPadding = 12.dp,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Delivery Staff Details", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = SecondaryMuted)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Name: ${order.staffName}", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                        Text("Employee ID: ${order.staffId}", fontSize = 11.5.sp, color = PrimaryInk)
                        Text("Delivery Status: ${order.deliveryStatus}", fontSize = 11.5.sp, color = PrimaryInk)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Ordered Items
                item {
                    Text("Itemized Bill Breakdown (${orderItems.size} Items)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    Spacer(modifier = Modifier.height(6.dp))
                }

                items(
                    items = orderItems,
                    key = { "${it.orderId}_${it.productId}_${it.variantId.orEmpty()}" }
                ) { itm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(itm.productName, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
                            Text("${itm.quantity} ${itm.unit} x ₹${itm.sellingPrice}", fontSize = 10.5.sp, color = SecondaryMuted)
                        }
                        Text(
                            text = "₹${String.format(Locale.getDefault(), "%,.2f", itm.lineTotal)}",
                            style = TabularAmountStyle.copy(fontSize = 12.5.sp),
                            color = PrimaryInk
                        )
                    }
                    HorizontalDivider(color = HairlineBorder, thickness = 1.dp)
                }

                // Summary
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Amount", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                        Text(
                            text = "₹${String.format(Locale.getDefault(), "%,.2f", order.totalAmount)}",
                            style = TabularAmountStyle.copy(fontSize = 15.5.sp),
                            color = ForestGreen
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Payment Mode", fontSize = 11.5.sp, color = SecondaryMuted)
                        Text(order.paymentMode, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Cash Collected", fontSize = 11.5.sp, color = SecondaryMuted)
                        Text("₹${String.format(Locale.getDefault(), "%,.2f", order.cashReceived)}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Admin Status Update (Syncs to Cloud & Google Sheet)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.updateOrderStatusAndSyncToCloudAndSheet(
                                    order = order,
                                    newStatus = "DISPATCHED",
                                    newDeliveryStatus = "DISPATCHED"
                                )
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_live_order_mark_dispatched")
                        ) {
                            Text("Dispatched", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                        Button(
                            onClick = {
                                AppSoundEffectManager.playActionSuccess()
                                viewModel.updateOrderStatusAndSyncToCloudAndSheet(
                                    order = order,
                                    newStatus = "DELIVERED",
                                    newDeliveryStatus = "DELIVERED",
                                    newCashCollected = maxOf(order.cashReceived, order.totalAmount)
                                )
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_live_order_mark_delivered")
                        ) {
                            Text("Delivered & Paid", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Business WhatsApp: +91 79047 46001",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                        }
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
                    onClick = {
                        val ctx = context
                        viewModel.resendOrderWhatsApp(order, ctx, sendToBusinessHq = true)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                    border = BorderStroke(1.dp, ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dialog_live_detail_hq_whatsapp_btn")
                ) {
                    Text("HQ", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        val ctx = context
                        viewModel.resendOrderWhatsApp(order, ctx)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dialog_live_detail_customer_whatsapp_btn")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onPrintReceipt,
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenDark, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Receipt", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close", color = SecondaryMuted)
            }
        }
    )
}
