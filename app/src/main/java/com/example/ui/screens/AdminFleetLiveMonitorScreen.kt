package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.example.ui.components.AdaptiveChunkedRow
import com.example.util.LocalAdaptiveLayoutSpec
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.Verified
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DailyClosingEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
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
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.util.Locale

/**
 * Admin Real-Time Live Monitoring Dashboard
 *
 * Driven by live Firestore onSnapshot() listeners (orders, daily_closings, payments, shops, users):
 * 1. Booked Bills — employee name, shop name, itemized products, amount, and timestamp
 * 2. Closed / Settled Bills — paid status (PAID/PARTIAL/PENDING), balance amount, and payment mode
 * 3. Cash Counting — currency denomination breakdown, per-employee totals, and grand daily total
 * 4. Shop List — full list of shops, pending/completed delivery status, outstanding balance, and visited employee
 *
 * Includes Employee and Date filters for clean per-account & daily reconciliation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminFleetLiveMonitorScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val closings by viewModel.closings.collectAsStateWithLifecycle()
    val cashCollections by viewModel.cashCollections.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val users by viewModel.allUsers.collectAsStateWithLifecycle()
    val isFirestoreConnected by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()

    val employees = remember(users) { users.filter { it.role == UserRole.STAFF } }
    val todayKey = remember { AdminLiveMonitorAggregator.todayDateKey() }
    val yesterdayKey = remember { AdminLiveMonitorAggregator.yesterdayDateKey() }

    var selectedEmployeeId by remember { mutableStateOf(AdminLiveMonitorAggregator.FILTER_ALL_EMPLOYEES) }
    var selectedDateKey by remember { mutableStateOf(todayKey) }
    var selectedTab by remember { mutableStateOf(AdminLiveMonitorTab.BOOKED_BILLS) }
    var showCustomDateDialog by remember { mutableStateOf(false) }
    var closingToVerify by remember { mutableStateOf<DailyClosingEntity?>(null) }

    val snapshot = remember(
        orders,
        orderItems,
        closings,
        cashCollections,
        shops,
        users,
        selectedEmployeeId,
        selectedDateKey
    ) {
        AdminLiveMonitorAggregator.buildSnapshot(
            orders = orders,
            orderItems = orderItems,
            closings = closings,
            cashCollections = cashCollections,
            shops = shops,
            users = users,
            selectedEmployeeId = selectedEmployeeId,
            selectedDateKey = selectedDateKey
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Live Monitoring Dashboard",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AppleStatusPill(
                                text = if (isFirestoreConnected) "LIVE" else "CACHE",
                                containerColor = if (isFirestoreConnected) ForestGreenDark else AlertAmberBg,
                                contentColor = if (isFirestoreConnected) PureWhite else AlertAmber,
                                icon = if (isFirestoreConnected) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync
                            )
                        }
                        Text(
                            text = "Real-time onSnapshot • Auto-updates without reload",
                            fontSize = 11.sp,
                            color = SoftSage,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("live_monitor_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to Admin Dashboard",
                            tint = PureWhite
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ForestGreen)
            )
        },
        containerColor = WarmOffWhite
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top KPI Strip + Filters Panel
            Surface(
                color = CardSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        // 3 Real-Time Totals Cards
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LiveMonitorKpiPill(
                                label = "Booked",
                                value = "₹${formatMoneyCompact(snapshot.totalBookedAmount)}",
                                accent = PrimaryInk,
                                modifier = Modifier.weight(1f)
                            )
                            LiveMonitorKpiPill(
                                label = "Settled",
                                value = "₹${formatMoneyCompact(snapshot.totalCollectedAmount)}",
                                accent = ForestGreen,
                                modifier = Modifier.weight(1f)
                            )
                            LiveMonitorKpiPill(
                                label = "Pending",
                                value = "₹${formatMoneyCompact(snapshot.totalPendingBalance)}",
                                accent = if (snapshot.totalPendingBalance > 0.0) CrimsonError else SecondaryMuted,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Employee Filter Row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("live_monitor_employee_filters")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = SecondaryMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            FilterChip(
                                selected = selectedEmployeeId == AdminLiveMonitorAggregator.FILTER_ALL_EMPLOYEES,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedEmployeeId = AdminLiveMonitorAggregator.FILTER_ALL_EMPLOYEES
                                },
                                label = { Text("All Staff (${employees.size})", fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = PureWhite,
                                    containerColor = WarmOffWhite,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedEmployeeId == AdminLiveMonitorAggregator.FILTER_ALL_EMPLOYEES,
                                    borderColor = HairlineBorder
                                ),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .testTag("filter_emp_all")
                            )
                            employees.forEach { emp ->
                                val empSelected = selectedEmployeeId == emp.id
                                FilterChip(
                                    selected = empSelected,
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        selectedEmployeeId = emp.id
                                    },
                                    label = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(
                                                        color = if (emp.isActive) ForestGreen else CrimsonError,
                                                        shape = CircleShape
                                                    )
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = emp.name.substringBefore(" "),
                                                fontSize = 11.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ForestGreen,
                                        selectedLabelColor = PureWhite,
                                        containerColor = WarmOffWhite,
                                        labelColor = PrimaryInk
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = empSelected,
                                        borderColor = HairlineBorder
                                    ),
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .testTag("filter_emp_${emp.id}")
                                )
                            }
                        }

                        // Date Filter Row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("live_monitor_date_filters")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = SecondaryMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            FilterChip(
                                selected = selectedDateKey == todayKey,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedDateKey = todayKey
                                },
                                label = { Text("Today", fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftSage,
                                    selectedLabelColor = ForestGreen,
                                    containerColor = WarmOffWhite,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedDateKey == todayKey,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                ),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .testTag("filter_date_today")
                            )
                            FilterChip(
                                selected = selectedDateKey == yesterdayKey,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedDateKey = yesterdayKey
                                },
                                label = { Text("Yesterday", fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftSage,
                                    selectedLabelColor = ForestGreen,
                                    containerColor = WarmOffWhite,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedDateKey == yesterdayKey,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                ),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .testTag("filter_date_yesterday")
                            )
                            FilterChip(
                                selected = selectedDateKey == AdminLiveMonitorAggregator.FILTER_ALL_DATES,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedDateKey = AdminLiveMonitorAggregator.FILTER_ALL_DATES
                                },
                                label = { Text("All Dates", fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftSage,
                                    selectedLabelColor = ForestGreen,
                                    containerColor = WarmOffWhite,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedDateKey == AdminLiveMonitorAggregator.FILTER_ALL_DATES,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                ),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .testTag("filter_date_all")
                            )
                            if (selectedDateKey != todayKey &&
                                selectedDateKey != yesterdayKey &&
                                selectedDateKey != AdminLiveMonitorAggregator.FILTER_ALL_DATES
                            ) {
                                FilterChip(
                                    selected = true,
                                    onClick = { showCustomDateDialog = true },
                                    label = { Text(selectedDateKey, fontSize = 11.5.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SoftSage,
                                        selectedLabelColor = ForestGreen
                                    ),
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    showCustomDateDialog = true
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = CardSurface,
                                    contentColor = ForestGreen
                                ),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("filter_date_custom_btn")
                            ) {
                                Text("Pick Date", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    HorizontalDivider(color = HairlineBorder)
                }
            }

            // 4-Section Mobile Tab Bar
            PrimaryTabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = CardSurface,
                contentColor = ForestGreen,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTab.ordinal),
                        color = ForestGreen
                    )
                },
                divider = { HorizontalDivider(color = HairlineBorder) }
            ) {
                AdminLiveMonitorTab.entries.forEach { tab ->
                    val count = when (tab) {
                        AdminLiveMonitorTab.BOOKED_BILLS -> snapshot.bookedBills.size
                        AdminLiveMonitorTab.SETTLED_BILLS -> snapshot.settledBills.size
                        AdminLiveMonitorTab.CASH_COUNTING -> snapshot.cashCounting.employeeSummaries.size
                        AdminLiveMonitorTab.SHOP_LIST -> snapshot.shopList.size
                    }
                    Tab(
                        selected = selectedTab == tab,
                        onClick = {
                            AppSoundEffectManager.playClick()
                            selectedTab = tab
                        },
                        selectedContentColor = ForestGreen,
                        unselectedContentColor = SecondaryMuted,
                        text = {
                            Text(
                                text = "${tab.label} ($count)",
                                fontSize = 11.5.sp,
                                fontWeight = if (selectedTab == tab) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("tab_live_${tab.name.lowercase(Locale.US)}")
                    )
                }
            }

            // Tab Content Feed (1 column on phones, 2 balanced columns on tablets)
            val tabletFeedColumns = if (LocalAdaptiveLayoutSpec.current.isTablet) 2 else 1
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (selectedTab) {
                    AdminLiveMonitorTab.BOOKED_BILLS -> {
                        if (snapshot.bookedBills.isEmpty()) {
                            item {
                                LiveMonitorEmptyState(
                                    title = "No Booked Bills",
                                    subtitle = "No bills found for the selected employee and date filter."
                                )
                            }
                        } else {
                            items(
                                items = snapshot.bookedBills.chunked(tabletFeedColumns),
                                key = { row -> row.joinToString("_") { it.order.id } }
                            ) { rowEntries ->
                                AdaptiveChunkedRow(items = rowEntries, columns = tabletFeedColumns) { entry ->
                                    BookedBillLiveCard(entry = entry)
                                }
                            }
                        }
                    }

                    AdminLiveMonitorTab.SETTLED_BILLS -> {
                        if (snapshot.settledBills.isEmpty()) {
                            item {
                                LiveMonitorEmptyState(
                                    title = "No Closed / Settled Bills",
                                    subtitle = "Bills settled by delivery employees will appear here instantly."
                                )
                            }
                        } else {
                            items(
                                items = snapshot.settledBills.chunked(tabletFeedColumns),
                                key = { row -> row.joinToString("_") { it.order.id } }
                            ) { rowEntries ->
                                AdaptiveChunkedRow(items = rowEntries, columns = tabletFeedColumns) { entry ->
                                    SettledBillLiveCard(entry = entry)
                                }
                            }
                        }
                    }

                    AdminLiveMonitorTab.CASH_COUNTING -> {
                        item {
                            GrandDailyCashBanner(
                                cashSnapshot = snapshot.cashCounting,
                                dateLabel = if (selectedDateKey == AdminLiveMonitorAggregator.FILTER_ALL_DATES) {
                                    "All Dates Combined"
                                } else {
                                    selectedDateKey
                                }
                            )
                        }
                        if (snapshot.cashCounting.employeeSummaries.isEmpty()) {
                            item {
                                LiveMonitorEmptyState(
                                    title = "No Cash Counting Entries",
                                    subtitle = "Cash denomination entries from employees sync live as they close."
                                )
                            }
                        } else {
                            items(
                                items = snapshot.cashCounting.employeeSummaries.chunked(tabletFeedColumns),
                                key = { row -> row.joinToString("_") { it.employeeId } }
                            ) { rowSummaries ->
                                AdaptiveChunkedRow(items = rowSummaries, columns = tabletFeedColumns) { summary ->
                                    EmployeeCashCountingCard(
                                        summary = summary,
                                        onVerifyClosing = { closing -> closingToVerify = closing }
                                    )
                                }
                            }
                        }
                    }

                    AdminLiveMonitorTab.SHOP_LIST -> {
                        item {
                            val completed = snapshot.shopList.count { it.deliveryStatus == "COMPLETED" }
                            val pending = snapshot.shopList.count { it.deliveryStatus != "COMPLETED" }
                            val totalOutstanding = snapshot.shopList.sumOf { it.outstandingBalance }
                            Surface(
                                color = ForestGreen,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = "SHOP DELIVERY TRACKER",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SoftSage
                                        )
                                        Text(
                                            text = "$completed Completed • $pending Pending",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PureWhite
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Outstanding",
                                            fontSize = 10.5.sp,
                                            color = PureWhite.copy(alpha = 0.78f)
                                        )
                                        Text(
                                            text = "₹${formatMoneyCompact(totalOutstanding)}",
                                            style = TabularAmountStyle,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PureWhite
                                        )
                                    }
                                }
                            }
                        }
                        if (snapshot.shopList.isEmpty()) {
                            item {
                                LiveMonitorEmptyState(
                                    title = "No Shops Found",
                                    subtitle = "No shops match the selected employee beat filter."
                                )
                            }
                        } else {
                            items(
                                items = snapshot.shopList.chunked(tabletFeedColumns),
                                key = { row -> row.joinToString("_") { it.shop.id } }
                            ) { rowShops ->
                                AdaptiveChunkedRow(items = rowShops, columns = tabletFeedColumns) { shopEntry ->
                                    ShopLiveStatusCard(entry = shopEntry)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomDateDialog) {
        var customDateText by remember {
            mutableStateOf(
                if (selectedDateKey == AdminLiveMonitorAggregator.FILTER_ALL_DATES) todayKey else selectedDateKey
            )
        }
        AlertDialog(
            onDismissRequest = { showCustomDateDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = { Text("Filter by Date", fontWeight = FontWeight.SemiBold, color = PrimaryInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter date (YYYY-MM-DD) or tap a recent activity date:",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                    OutlinedTextField(
                        value = customDateText,
                        onValueChange = { customDateText = it.trim() },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (snapshot.availableDates.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            snapshot.availableDates.take(7).forEach { dateOpt ->
                                FilterChip(
                                    selected = customDateText == dateOpt,
                                    onClick = { customDateText = dateOpt },
                                    label = { Text(dateOpt, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SoftSage,
                                        selectedLabelColor = ForestGreen
                                    )
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(customDateText)) {
                            selectedDateKey = customDateText
                            showCustomDateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Apply Date", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCustomDateDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    closingToVerify?.let { closing ->
        var adminNote by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { closingToVerify = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = { Text("Verify Cash Handover", fontWeight = FontWeight.SemiBold, color = PrimaryInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Confirm physical cash received from ${closing.staffName} (${closing.dateStr}):",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                    Text(
                        text = "Counted Cash: ₹${formatMoneyCompact(closing.actualCountedCash)} • Expected: ₹${formatMoneyCompact(closing.totalExpectedCash)}",
                        style = TabularAmountStyle,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                    var adminPinInput by remember(closing.id) { mutableStateOf("") }
                    var pinError by remember(closing.id) { mutableStateOf<String?>(null) }
                    OutlinedTextField(
                        value = adminPinInput,
                        onValueChange = {
                            adminPinInput = it.filter { ch -> ch.isDigit() }.take(6)
                            pinError = null
                        },
                        label = { Text("Enter Admin PIN to Verify") },
                        singleLine = true,
                        isError = pinError != null,
                        supportingText = pinError?.let { err -> { Text(err) } },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = { Text("Admin Verification Note (optional)") },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (adminPinInput.length < 4) {
                                pinError = "Enter your Admin PIN to lock handover."
                            } else {
                                viewModel.verifyDailyClosingHandoverWithPin(
                                    closingId = closing.id,
                                    enteredAdminPin = adminPinInput,
                                    adminNotes = adminNote
                                ) { ok, msg ->
                                    if (ok) {
                                        closingToVerify = null
                                    } else {
                                        pinError = msg
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                    ) {
                        Text("Verify & Lock Handover", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { closingToVerify = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }
}

@Composable
private fun LiveMonitorKpiPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = WarmOffWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(text = label, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = SecondaryMuted)
            Text(
                text = value,
                style = TabularAmountStyle,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BookedBillLiveCard(entry: LiveBookedBillEntry) {
    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("booked_bill_card_${entry.order.id}"),
        contentPadding = 14.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                AppleIconBadge(
                    icon = Icons.Outlined.Receipt,
                    containerColor = SoftSage,
                    iconTint = ForestGreen,
                    badgeSize = 36.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = entry.order.shopName.ifBlank { "Retail Shop" },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "By ${entry.employeeName} • ${entry.formattedTimestamp}",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            }
            Text(
                text = "₹${formatMoneyCompact(entry.order.totalAmount)}",
                style = TabularAmountStyle,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ForestGreen
            )
        }

        if (entry.items.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = HairlineBorder)
            Spacer(modifier = Modifier.height(8.dp))
            entry.items.forEach { item ->
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                ) {
                    Text(
                        text = "• ${item.productName} × ${item.quantity} ${item.unit}",
                        fontSize = 12.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "₹${formatMoneyCompact(item.lineTotal)}",
                        style = TabularAmountStyle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Bill #${entry.order.id.takeLast(8)} • Status: ${entry.order.status}",
                fontSize = 11.5.sp,
                color = SecondaryMuted
            )
        }
    }
}

@Composable
private fun SettledBillLiveCard(entry: LiveSettledBillEntry) {
    val (pillBg, pillFg) = when (entry.paidStatus) {
        "PAID" -> SoftSage to ForestGreen
        "PARTIAL" -> AlertAmberBg to AlertAmber
        else -> CrimsonErrorBg to CrimsonError
    }
    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settled_bill_card_${entry.order.id}"),
        contentPadding = 14.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.order.shopName.ifBlank { "Retail Shop" },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.employeeName} • ${entry.formattedTimestamp}",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppleStatusPill(
                    text = entry.paymentMode.uppercase(Locale.US),
                    containerColor = WarmOffWhite,
                    contentColor = PrimaryInk
                )
                AppleStatusPill(
                    text = entry.paidStatus,
                    containerColor = pillBg,
                    contentColor = pillFg
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = HairlineBorder)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text("Bill Total", fontSize = 10.5.sp, color = SecondaryMuted)
                Text(
                    "₹${formatMoneyCompact(entry.order.totalAmount)}",
                    style = TabularAmountStyle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Paid", fontSize = 10.5.sp, color = SecondaryMuted)
                Text(
                    "₹${formatMoneyCompact(entry.paidAmount)}",
                    style = TabularAmountStyle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreen
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Balance / Pending", fontSize = 10.5.sp, color = SecondaryMuted)
                Text(
                    "₹${formatMoneyCompact(entry.balanceAmount)}",
                    style = TabularAmountStyle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (entry.balanceAmount > 0.01) CrimsonError else ForestGreen
                )
            }
        }
    }
}

@Composable
private fun GrandDailyCashBanner(
    cashSnapshot: LiveCashCountingSnapshot,
    dateLabel: String
) {
    Surface(
        color = ForestGreen,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("grand_daily_cash_banner")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = LightSoftSage, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "GRAND DAILY CASH TOTAL",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LightSoftSage
                    )
                }
                Text(
                    text = dateLabel,
                    fontSize = 11.sp,
                    color = PureWhite.copy(alpha = 0.8f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "₹${formatMoneyCompact(cashSnapshot.grandDailyTotal)}",
                style = KpiNumberMediumStyle,
                fontWeight = FontWeight.SemiBold,
                color = PureWhite
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Expected Sales Cash: ₹${formatMoneyCompact(cashSnapshot.totalExpectedDaily)} • ${cashSnapshot.employeeSummaries.size} Employee(s)",
                fontSize = 11.5.sp,
                color = PureWhite.copy(alpha = 0.82f)
            )
        }
    }
}

@Composable
private fun EmployeeCashCountingCard(
    summary: LiveEmployeeCashSummary,
    onVerifyClosing: (DailyClosingEntity) -> Unit
) {
    val hasDenominations = summary.count500 > 0 || summary.count200 > 0 || summary.count100 > 0 ||
        summary.count50 > 0 || summary.count20 > 0 || summary.count10 > 0 || summary.countCoins > 0

    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cash_count_card_${summary.employeeId}"),
        contentPadding = 14.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary.employeeName,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Text(
                    text = summary.route,
                    fontSize = 11.sp,
                    color = SecondaryMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "₹${formatMoneyCompact(summary.totalCashCollected)}",
                    style = TabularAmountStyle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreen
                )
                val variancePrefix = if (summary.totalVariance >= 0.0) "+" else ""
                Text(
                    text = "Var: ${variancePrefix}₹${formatMoneyCompact(summary.totalVariance)}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (kotlin.math.abs(summary.totalVariance) <= 1.0) ForestGreen else CrimsonError
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = HairlineBorder)
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "DENOMINATION BREAKDOWN",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = SecondaryMuted
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (hasDenominations) {
            val denomItems = listOf(
                "₹500" to (summary.count500 to summary.count500 * 500),
                "₹200" to (summary.count200 to summary.count200 * 200),
                "₹100" to (summary.count100 to summary.count100 * 100),
                "₹50" to (summary.count50 to summary.count50 * 50),
                "₹20" to (summary.count20 to summary.count20 * 20),
                "₹10" to (summary.count10 to summary.count10 * 10),
                "Coins" to (summary.countCoins to summary.countCoins)
            ).filter { it.second.first > 0 }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                denomItems.chunked(2).forEach { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        pair.forEach { (label, pairVal) ->
                            val (cnt, totalVal) = pairVal
                            Surface(
                                color = WarmOffWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (label == "Coins") "Coins" else "$label × $cnt",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PrimaryInk
                                    )
                                    Text(
                                        text = "₹$totalVal",
                                        style = TabularAmountStyle,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ForestGreen
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            Text(
                text = "No denomination notes submitted yet for this period.",
                fontSize = 11.5.sp,
                color = SecondaryMuted
            )
        }

        // Pending handover approval button if applicable
        val pendingClosing = summary.closings.firstOrNull { it.handoverStatus == "PENDING_ADMIN_HANDOVER" }
        if (pendingClosing != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onVerifyClosing(pendingClosing)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("verify_cash_handover_${pendingClosing.id}")
            ) {
                Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Verify & Lock Cash Handover", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ShopLiveStatusCard(entry: LiveShopMonitorEntry) {
    val isCompleted = entry.deliveryStatus == "COMPLETED"
    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_shop_card_${entry.shop.id}"),
        contentPadding = 14.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                AppleIconBadge(
                    icon = Icons.Outlined.Store,
                    containerColor = if (isCompleted) SoftSage else AlertAmberBg,
                    iconTint = if (isCompleted) ForestGreen else AlertAmber,
                    badgeSize = 36.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = entry.shop.name,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.shop.route.ifBlank { "Assigned Route" },
                        fontSize = 11.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            AppleStatusPill(
                text = entry.deliveryStatus,
                containerColor = if (isCompleted) SoftSage else AlertAmberBg,
                contentColor = if (isCompleted) ForestGreen else AlertAmber,
                icon = if (isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.Schedule
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = HairlineBorder)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (!entry.visitedByEmployeeName.isNullOrBlank()) {
                        "Visited by: ${entry.visitedByEmployeeName}"
                    } else {
                        "Not visited yet"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = PrimaryInk
                )
                val visitTimeText = entry.lastVisitTimestamp?.let {
                    AdminLiveMonitorAggregator.formatDateTime(it)
                } ?: "Awaiting route visit"
                Text(
                    text = "$visitTimeText • ${entry.billCountInPeriod} bill(s)",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Outstanding", fontSize = 10.5.sp, color = SecondaryMuted)
                Text(
                    text = "₹${formatMoneyCompact(entry.outstandingBalance)}",
                    style = TabularAmountStyle,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (entry.outstandingBalance > 0.01) CrimsonError else ForestGreen
                )
            }
        }
    }
}

@Composable
private fun LiveMonitorEmptyState(title: String, subtitle: String) {
    AppleCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 24.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppleIconBadge(
                icon = Icons.Outlined.Payments,
                containerColor = SoftSage,
                iconTint = ForestGreen,
                badgeSize = 48.dp,
                iconSize = 24.dp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = subtitle, fontSize = 12.sp, color = SecondaryMuted)
        }
    }
}

private fun formatMoneyCompact(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        String.format(Locale.US, "%,.0f", amount)
    } else {
        String.format(Locale.US, "%,.2f", amount)
    }
}
