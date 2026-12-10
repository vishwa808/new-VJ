package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.OrderEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.ForestGreen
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
 * Live Orders Screen Component for Admin Dashboard.
 *
 * Subscribes to real-time order updates via Firebase Firestore & Google Sheets,
 * displays the newest confirmed orders at the top, enforces strict order_id deduplication,
 * and provides interactive order inspection and beat filtering.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveOrdersComponent(
    viewModel: AgencyViewModel,
    modifier: Modifier = Modifier,
    onNavigateToInventory: () -> Unit = {},
    onNavigateToLiveOrdersScreen: () -> Unit = {},
    onConnectGoogleSheets: () -> Unit = {}
) {
    val context = LocalContext.current
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val isRealtimeStreaming by viewModel.isRealtimeStreamingActive.collectAsStateWithLifecycle()
    val newInboundOrderAlert by viewModel.newInboundOrderAlert.collectAsStateWithLifecycle()
    val googleSheetsWorkbook by viewModel.googleSheetsWorkbook.collectAsStateWithLifecycle()
    val syncedSheetOrderIds by viewModel.syncedSheetOrderIds.collectAsStateWithLifecycle()
    val isSheetSyncing by viewModel.isSheetSyncing.collectAsStateWithLifecycle()

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }

    var selectedStaffId by remember { mutableStateOf<String?>(null) }
    var showTodayOnly by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var inspectedOrder by remember { mutableStateOf<OrderEntity?>(null) }

    val allOrdersDeduplicated by remember(orders) {
        derivedStateOf {
            orders.distinctBy { it.id }.sortedByDescending { it.createdAt }
        }
    }

    val todayOrdersDeduplicated by remember(allOrdersDeduplicated) {
        derivedStateOf {
            allOrdersDeduplicated.filter { isOrderOnDate(it.createdAt, todayStr) }
        }
    }

    val activeScopeOrders = if (showTodayOnly) todayOrdersDeduplicated else allOrdersDeduplicated

    val totalScopeSales = remember(activeScopeOrders) {
        activeScopeOrders.sumOf { it.totalAmount }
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

    Card(
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, if (isRealtimeStreaming) ForestGreen.copy(alpha = 0.35f) else HairlineBorder),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_orders_screen_component")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header with live dot, metrics, and actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(if (isRealtimeStreaming) ForestGreen else AlertAmber, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRealtimeStreaming) "LIVE ORDERS" else "ORDERS (OFFLINE)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = PrimaryInk,
                            letterSpacing = 0.4.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${if (showTodayOnly) "Today's Orders" else "All Orders"}: ${activeScopeOrders.size} • Sales: ₹${String.format(Locale.US, "%,.2f", totalScopeSales)}",
                        style = TabularAmountStyle.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    )
                    Text(
                        text = if (googleSheetsWorkbook != null) {
                            "Firestore Live + Sheet '${googleSheetsWorkbook?.spreadsheetTitle}'"
                        } else if (isRealtimeStreaming) {
                            "Firestore Live Subscribed • Connect Sheet to mirror rows"
                        } else {
                            "Offline Cache • Auto-Reconnecting..."
                        },
                        fontSize = 10.5.sp,
                        color = if (googleSheetsWorkbook != null || isRealtimeStreaming) ForestGreen else SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onNavigateToLiveOrdersScreen,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_orders_open_screen_btn")
                    ) {
                        Text("Monitor", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            if (googleSheetsWorkbook == null) {
                                onConnectGoogleSheets()
                            } else {
                                viewModel.syncOrdersWithGoogleSheetNow()
                            }
                        },
                        enabled = !isSheetSyncing,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_orders_poll_btn")
                    ) {
                        Icon(Icons.Outlined.TableChart, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when {
                                isSheetSyncing -> "Syncing"
                                googleSheetsWorkbook == null -> "Link Sheet"
                                else -> "Sheet"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                }
            }

            // Realtime Price Invalidation notification banner
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = WarmOffWhite,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onNavigateToInventory() }
                    .testTag("pricing_subscription_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bolt,
                            contentDescription = null,
                            tint = ForestGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Realtime Price Sync: Subscribed to 'products' & 'categories'",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = PrimaryInk
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Auto-Refetch",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
            }

            // Inbound live order alert notification banner
            newInboundOrderAlert?.let { alertOrd ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SoftSage,
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            AppSoundEffectManager.playClick()
                            inspectedOrder = alertOrd
                        }
                        .testTag("live_orders_inbound_alert_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Receipt, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Confirmed Order: ${alertOrd.staffName} (${alertOrd.shopName})",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = ForestGreen
                            )
                            Text(
                                text = "Order #${alertOrd.id.takeLast(8)} • ₹${alertOrd.totalAmount} Received",
                                fontSize = 11.sp,
                                color = PrimaryInk
                            )
                        }
                        TextButton(
                            onClick = {
                                inspectedOrder = alertOrd
                                viewModel.clearNewInboundOrderAlert()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Inspect", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                        IconButton(
                            onClick = { viewModel.clearNewInboundOrderAlert() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Dismiss order alert", tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Staff Filter (${staffTabs.size - 1} active)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SecondaryMuted
                )
                FilterChip(
                    selected = !showTodayOnly,
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showTodayOnly = !showTodayOnly
                    },
                    label = {
                        Text(
                            text = if (showTodayOnly) "Today Only" else "All Dates (${allOrdersDeduplicated.size})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SoftSage,
                        selectedLabelColor = ForestGreen,
                        containerColor = WarmOffWhite,
                        labelColor = PrimaryInk
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = !showTodayOnly,
                        borderColor = HairlineBorder,
                        selectedBorderColor = ForestGreen
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chip_live_orders_date_filter")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 0.dp,
                containerColor = WarmOffWhite,
                contentColor = ForestGreen,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTabIndex, matchContentSize = false),
                        color = ForestGreen
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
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
                                tab.label,
                                fontSize = 11.5.sp,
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

            Spacer(modifier = Modifier.height(10.dp))

            // Search input field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter live orders by retailer, staff, or order #...", fontSize = 12.sp, color = SecondaryMuted) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_orders_search_input"),
                colors = AgencyInputDefaults.inputColors(),
                shape = RoundedCornerShape(12.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Live Feed List
            if (filteredLiveOrders.isEmpty()) {
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppleIconBadge(icon = Icons.Outlined.Receipt, badgeSize = 44.dp, iconSize = 22.dp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) {
                                "No matching live orders found"
                            } else if (showTodayOnly) {
                                "No confirmed orders recorded yet today"
                            } else {
                                "No live orders found"
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "When delivery staff confirm bills on Android devices signed in with Google, orders appear here in real time.",
                            fontSize = 11.sp,
                            color = SecondaryMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        if (showTodayOnly && allOrdersDeduplicated.isNotEmpty()) {
                            TextButton(
                                onClick = { showTodayOnly = false },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "View All Dates (${allOrdersDeduplicated.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ForestGreen
                                )
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredLiveOrders.take(12).forEach { ord ->
                        val shop = shops.find { it.id == ord.shopId }
                        val shopRoute = shop?.route ?: "Assigned Beat"
                        val now = System.currentTimeMillis()
                        val diffMs = now - ord.createdAt
                        val relativeTimestamp = when {
                            diffMs < 30_000L -> "Just now"
                            diffMs < 60_000L -> "${diffMs / 1000} sec ago"
                            diffMs < 3600_000L -> "${diffMs / 60_000L} min ago"
                            else -> SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(ord.createdAt))
                        }
                        val exactTimestamp = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(ord.createdAt))

                        Surface(
                            color = WarmOffWhite,
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    AppSoundEffectManager.playClick()
                                    inspectedOrder = ord
                                }
                                .testTag("live_order_card_${ord.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = ord.shopName,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = PrimaryInk
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            color = SoftSage,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = shopRoute,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ForestGreen,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(3.dp))

                                    Text(
                                        text = "Staff: ${ord.staffName} (${ord.staffId}) • Bill #${ord.id.takeLast(8)}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SecondaryMuted
                                    )

                                    Spacer(modifier = Modifier.height(3.dp))

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.Schedule,
                                            contentDescription = null,
                                            tint = SecondaryMuted,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "$relativeTimestamp ($exactTimestamp)",
                                            fontSize = 10.5.sp,
                                            color = SecondaryMuted
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        val isOnSheet = ord.id in syncedSheetOrderIds
                                        Surface(
                                            color = if (isOnSheet) SoftSage else PureWhite,
                                            shape = RoundedCornerShape(4.dp),
                                            border = BorderStroke(0.5.dp, HairlineBorder)
                                        ) {
                                            Text(
                                                text = if (isOnSheet) "Sheet Synced (${ord.status})" else "${ord.status} • id:${ord.id.take(6)}",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isOnSheet) ForestGreen else SecondaryMuted,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", ord.totalAmount)}",
                                        style = TabularAmountStyle.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            color = ForestGreen
                                        )
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "100% Cash Paid",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ForestGreen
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

    // Inspect Order Dialog
    inspectedOrder?.let { ord ->
        val exactTime = SimpleDateFormat("yyyy-MM-dd hh:mm:ss a", Locale.getDefault()).format(Date(ord.createdAt))
        AlertDialog(
            onDismissRequest = { inspectedOrder = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Receipt)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Order #${ord.id.takeLast(8)} Details", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = PrimaryInk)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Retailer: ${ord.shopName}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                    Text("Delivery Staff: ${ord.staffName} (${ord.staffId})", fontSize = 12.5.sp, color = SecondaryMuted)
                    Text("Bill Number: #${ord.id.takeLast(8)}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    Text(
                        text = "Amount Received: ₹${String.format(Locale.US, "%.2f", ord.totalAmount)}",
                        style = TabularAmountStyle.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = ForestGreen
                        )
                    )
                    Text("Payment Mode: ${ord.paymentMode}", fontSize = 12.sp, color = SecondaryMuted)
                    Text("Status: ${ord.status} • Delivery: ${ord.deliveryStatus}", fontSize = 12.sp, color = ForestGreen)
                    Text("Order ID (Unique Key): ${ord.id}", fontSize = 10.5.sp, color = SecondaryMuted)
                    Text("Confirmed Timestamp: $exactTime", fontSize = 10.5.sp, color = SecondaryMuted)

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Admin Status Update (Firestore + Google Sheet)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.updateOrderStatusAndSyncToCloudAndSheet(
                                    order = ord,
                                    newStatus = "DISPATCHED",
                                    newDeliveryStatus = "DISPATCHED"
                                )
                                inspectedOrder = null
                            },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_component_mark_dispatched_btn")
                        ) {
                            Text("Mark Dispatched", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                        Button(
                            onClick = {
                                AppSoundEffectManager.playActionSuccess()
                                viewModel.updateOrderStatusAndSyncToCloudAndSheet(
                                    order = ord,
                                    newStatus = "DELIVERED",
                                    newDeliveryStatus = "DELIVERED",
                                    newCashCollected = maxOf(ord.cashReceived, ord.totalAmount)
                                )
                                inspectedOrder = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_component_mark_delivered_btn")
                        ) {
                            Text("Delivered & Paid", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Business WhatsApp: +91 79047 46001",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val curCtx = context
                            viewModel.resendOrderWhatsApp(ord, curCtx)
                            inspectedOrder = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_order_whatsapp_customer_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("WhatsApp Bill", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = { inspectedOrder = null },
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Close", fontSize = 12.sp, color = PrimaryInk)
                    }
                }
            }
        )
    }
}
