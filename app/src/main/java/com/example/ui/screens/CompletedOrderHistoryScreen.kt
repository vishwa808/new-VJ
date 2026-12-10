package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.AgencyViewModel
import com.example.ui.CompletedOrderDataSource
import com.example.ui.CompletedOrderDatePreset
import com.example.ui.CompletedOrderHistoryRecord
import com.example.ui.CompletedOrderHistoryUiState
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleSecondaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.filterCompletedOrderHistory
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenLight
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.CompletedOrdersCsvExporter
import com.example.util.ExportedCsvFile
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun CompletedOrderHistoryScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.completedOrderHistoryState.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()

    LaunchedEffect(activeAdminSession?.id, currentUser.id) {
        viewModel.loadCompletedOrderHistory(forceRemoteRefresh = true)
    }

    CompletedOrderHistoryContent(
        uiState = uiState,
        onRefresh = { viewModel.loadCompletedOrderHistory(forceRemoteRefresh = true) },
        onBack = onBack
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompletedOrderHistoryContent(
    uiState: CompletedOrderHistoryUiState,
    onRefresh: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val inrFormat = remember {
        NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 0
        }
    }
    val dateTimeFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val shortDateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var datePreset by remember { mutableStateOf(CompletedOrderDatePreset.ALL) }
    var customStartMillis by remember { mutableStateOf<Long?>(null) }
    var customEndMillis by remember { mutableStateOf<Long?>(null) }
    var selectedStaffId by remember { mutableStateOf<String?>(null) }
    var newestFirst by remember { mutableStateOf(true) }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var exportedCsv by remember { mutableStateOf<ExportedCsvFile?>(null) }
    var exportFilterSummary by remember { mutableStateOf("") }
    var exportErrorMessage by remember { mutableStateOf<String?>(null) }

    // Ensure non-admin devices never retain an admin staff filter
    LaunchedEffect(uiState.isAdminScope) {
        if (!uiState.isAdminScope) {
            selectedStaffId = null
        }
    }

    val effectiveWindow = remember(datePreset, customStartMillis, customEndMillis) {
        computeDateWindowMillis(datePreset, customStartMillis, customEndMillis)
    }

    val distinctEmployees = remember(uiState.records, uiState.isAdminScope) {
        if (!uiState.isAdminScope) emptyList()
        else uiState.records
            .filter { it.staffId.isNotBlank() }
            .distinctBy { it.staffId }
            .map { it.staffId to it.staffName.ifBlank { it.staffId } }
            .sortedBy { it.second.lowercase(Locale.US) }
    }

    val filteredRecords = remember(
        uiState.records,
        searchQuery,
        effectiveWindow,
        selectedStaffId,
        uiState.isAdminScope,
        newestFirst
    ) {
        filterCompletedOrderHistory(
            records = uiState.records,
            searchQuery = searchQuery,
            startDateMillis = effectiveWindow.first,
            endDateMillis = effectiveWindow.second,
            selectedStaffId = selectedStaffId,
            isAdminScope = uiState.isAdminScope,
            newestFirst = newestFirst
        )
    }

    val totalOrderCount = filteredRecords.size
    val totalSalesAmount = remember(filteredRecords) { filteredRecords.sumOf { it.totalAmount } }
    val totalCashCollected = remember(filteredRecords) { filteredRecords.sumOf { it.cashReceived } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .testTag("completed_orders_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Card with Role Scope + Live Cloud/Sheets Connectivity Badges
            item(key = "header") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = ForestGreen),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("completed_orders_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back",
                                    tint = PureWhite
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.completed_order_history_title),
                                    color = PureWhite,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (uiState.isAdminScope) {
                                        "Admin Scope • All Employees"
                                    } else {
                                        "My Completed Orders • ${uiState.scopedStaffName.ifBlank { "Staff" }}"
                                    },
                                    color = PureWhite.copy(alpha = 0.82f),
                                    fontSize = 12.sp,
                                    modifier = Modifier.testTag("completed_orders_scope_subtitle")
                                )
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("completed_orders_refresh_btn")
                            ) {
                                if (uiState.isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = PureWhite,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Refresh Completed Orders",
                                        tint = PureWhite
                                    )
                                }
                            }
                        }

                        // Connectivity Status Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ConnectivityStatusPill(
                                label = if (uiState.firestoreConnected) {
                                    "Firestore Cloud (${uiState.firestoreCount})"
                                } else {
                                    "Cloud Offline Cache"
                                },
                                isOnline = uiState.firestoreConnected,
                                icon = if (uiState.firestoreConnected) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                tag = "completed_orders_cloud_pill"
                            )
                            if (uiState.isAdminScope) {
                                ConnectivityStatusPill(
                                    label = if (uiState.sheetsConnected) {
                                        "Google Sheets (${uiState.sheetsCount})"
                                    } else {
                                        "Sheets Not Linked"
                                    },
                                    isOnline = uiState.sheetsConnected,
                                    icon = Icons.Outlined.TableChart,
                                    tag = "completed_orders_sheets_pill"
                                )
                            }
                        }

                        if (uiState.isLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp)),
                                color = PureWhite,
                                trackColor = PureWhite.copy(alpha = 0.25f)
                            )
                        }

                        if (!uiState.errorMessage.isNullOrBlank()) {
                            Surface(
                                color = AlertAmberBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "Showing cached records • ${uiState.errorMessage}",
                                    color = AlertAmber,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Search + Date Filter + Sort Controls
            item(key = "filters") {
                AppleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("completed_orders_search_input"),
                            placeholder = {
                                Text(
                                    text = if (uiState.isAdminScope) {
                                        "Search shop, Order ID, staff name, route..."
                                    } else {
                                        "Search shop name, Order ID, payment mode..."
                                    },
                                    fontSize = 13.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search Orders",
                                    tint = SecondaryMuted
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("completed_orders_search_clear_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Clear,
                                            contentDescription = "Clear Search",
                                            tint = SecondaryMuted
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = AgencyInputDefaults.inputColors()
                        )

                        // Quick Date Preset Chips
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val quickPresets = listOf(
                                CompletedOrderDatePreset.ALL,
                                CompletedOrderDatePreset.TODAY,
                                CompletedOrderDatePreset.LAST_7_DAYS,
                                CompletedOrderDatePreset.THIS_MONTH
                            )
                            items(quickPresets, key = { it.name }) { preset ->
                                val selected = datePreset == preset
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        datePreset = preset
                                        if (preset != CompletedOrderDatePreset.CUSTOM) {
                                            customStartMillis = null
                                            customEndMillis = null
                                        }
                                    },
                                    label = { Text(preset.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("completed_date_preset_${preset.name}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ForestGreen,
                                        selectedLabelColor = PureWhite,
                                        containerColor = WarmOffWhite,
                                        labelColor = PrimaryInk
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = HairlineBorder,
                                        selectedBorderColor = ForestGreen
                                    )
                                )
                            }
                        }

                        // Custom From / To Date Pickers & Sort Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showStartDatePicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("completed_start_date_btn"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = "From Date",
                                    tint = ForestGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = customStartMillis?.let { shortDateFormatter.format(Date(it)) } ?: "From Date",
                                    fontSize = 11.5.sp,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { showEndDatePicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("completed_end_date_btn"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = "To Date",
                                    tint = ForestGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = customEndMillis?.let { shortDateFormatter.format(Date(it)) } ?: "To Date",
                                    fontSize = 11.5.sp,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { newestFirst = !newestFirst },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("completed_orders_sort_toggle"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SwapVert,
                                    contentDescription = "Toggle Chronological Order",
                                    tint = ForestGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (newestFirst) "Newest" else "Oldest",
                                    fontSize = 11.5.sp,
                                    color = PrimaryInk
                                )
                            }
                        }

                        if (customStartMillis != null || customEndMillis != null || datePreset != CompletedOrderDatePreset.ALL) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        datePreset = CompletedOrderDatePreset.ALL
                                        customStartMillis = null
                                        customEndMillis = null
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("completed_date_clear_btn")
                                ) {
                                    Text("Clear Date Filter", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                }
                            }
                        }

                        // Admin-only Employee Filter Row (never displayed on Employee devices)
                        if (uiState.isAdminScope && distinctEmployees.isNotEmpty()) {
                            HorizontalDivider(color = HairlineBorder)
                            Text(
                                text = "Filter by Delivery Employee",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SecondaryMuted
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("completed_staff_filter_row")
                            ) {
                                item(key = "staff_all") {
                                    val allStaff = selectedStaffId == null
                                    FilterChip(
                                        selected = allStaff,
                                        onClick = { selectedStaffId = null },
                                        label = { Text("All Staff (${uiState.records.size})", fontSize = 12.sp) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Person,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("completed_staff_filter_all"),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ForestGreen,
                                            selectedLabelColor = PureWhite,
                                            selectedLeadingIconColor = PureWhite
                                        )
                                    )
                                }
                                items(distinctEmployees, key = { it.first }) { (staffId, staffName) ->
                                    val isStaffSel = selectedStaffId == staffId
                                    FilterChip(
                                        selected = isStaffSel,
                                        onClick = {
                                            selectedStaffId = if (selectedStaffId == staffId) null else staffId
                                        },
                                        label = { Text(staffName, fontSize = 12.sp) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("completed_staff_filter_$staffId"),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ForestGreen,
                                            selectedLabelColor = PureWhite
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. KPI Summary Strip + Filtered CSV Export Trigger
            item(key = "kpi_summary") {
                AppleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SummaryMetricColumn(
                                label = "Completed",
                                value = "$totalOrderCount",
                                accent = PrimaryInk,
                                modifier = Modifier.testTag("completed_kpi_count")
                            )
                            SummaryMetricColumn(
                                label = "Total Sales",
                                value = inrFormat.format(totalSalesAmount),
                                accent = ForestGreen,
                                modifier = Modifier.testTag("completed_kpi_sales")
                            )
                            SummaryMetricColumn(
                                label = "Collected",
                                value = inrFormat.format(totalCashCollected),
                                accent = ForestGreen,
                                modifier = Modifier.testTag("completed_kpi_cash")
                            )
                        }

                        HorizontalDivider(color = HairlineBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Export Filtered List (CSV)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk
                                )
                                Text(
                                    text = if (filteredRecords.isEmpty()) {
                                        "Adjust filters to include orders"
                                    } else {
                                        "Share ${filteredRecords.size} order(s) via WhatsApp or Email"
                                    },
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val summary = buildActiveFilterSummary(
                                        datePreset = datePreset,
                                        customStartMillis = customStartMillis,
                                        customEndMillis = customEndMillis,
                                        searchQuery = searchQuery,
                                        selectedStaffName = selectedStaffId?.let { id ->
                                            distinctEmployees.firstOrNull { it.first == id }?.second ?: id
                                        },
                                        newestFirst = newestFirst,
                                        shortDateFormatter = shortDateFormatter
                                    )
                                    val result = CompletedOrdersCsvExporter.exportFilteredCompletedOrdersToCsvFile(
                                        context = context,
                                        records = filteredRecords,
                                        isAdminScope = uiState.isAdminScope,
                                        filterSummary = summary
                                    )
                                    result.onSuccess { fileInfo ->
                                        exportErrorMessage = null
                                        exportFilterSummary = summary
                                        exportedCsv = fileInfo
                                    }.onFailure { err ->
                                        exportErrorMessage = err.localizedMessage ?: "Unable to generate CSV file."
                                    }
                                },
                                enabled = filteredRecords.isNotEmpty(),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("completed_orders_export_csv_btn"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = stringResource(R.string.completed_orders_export_csv),
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${stringResource(R.string.completed_orders_export_csv)} (${filteredRecords.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (!exportErrorMessage.isNullOrBlank()) {
                            Text(
                                text = exportErrorMessage.orEmpty(),
                                color = CrimsonError,
                                fontSize = 11.5.sp,
                                modifier = Modifier.testTag("completed_orders_export_error")
                            )
                        }
                    }
                }
            }

            // 4. Empty State or Chronological Order Cards
            if (filteredRecords.isEmpty()) {
                item(key = "empty_state") {
                    AppleCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = 28.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.History,
                                badgeSize = 48.dp,
                                iconSize = 24.dp
                            )
                            Text(
                                text = "No Completed Orders Found",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = if (searchQuery.isNotBlank() || datePreset != CompletedOrderDatePreset.ALL || selectedStaffId != null) {
                                    "Try clearing your search, date range, or employee filter."
                                } else if (uiState.isAdminScope) {
                                    "Completed orders from Firestore and Google Sheets will appear here chronologically."
                                } else {
                                    "Completed deliveries logged by ${uiState.scopedStaffName.ifBlank { "you" }} will appear here."
                                },
                                fontSize = 13.sp,
                                color = SecondaryMuted
                            )
                            if (searchQuery.isNotBlank() || datePreset != CompletedOrderDatePreset.ALL || selectedStaffId != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                ApplePrimaryButton(
                                    text = "Reset Filters",
                                    onClick = {
                                        searchQuery = ""
                                        datePreset = CompletedOrderDatePreset.ALL
                                        customStartMillis = null
                                        customEndMillis = null
                                        selectedStaffId = null
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("completed_orders_reset_filters_btn")
                                )
                            }
                        }
                    }
                }
            } else {
                items(filteredRecords, key = { it.orderId }) { record ->
                    CompletedOrderHistoryCard(
                        record = record,
                        isAdminScope = uiState.isAdminScope,
                        formattedDateTime = if (record.createdAt > 0L) {
                            dateTimeFormatter.format(Date(record.createdAt))
                        } else {
                            "Recorded in Sheet"
                        },
                        inrFormat = inrFormat
                    )
                }
            }
        }
    }

    if (showStartDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = customStartMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showStartDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { picked ->
                            customStartMillis = startOfDayMillis(picked)
                            datePreset = CompletedOrderDatePreset.CUSTOM
                        }
                        showStartDatePicker = false
                    }
                ) { Text("Set From Date") }
            },
            dismissButton = {
                TextButton(onClick = { showStartDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showEndDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = customEndMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showEndDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { picked ->
                            customEndMillis = endOfDayMillis(picked)
                            datePreset = CompletedOrderDatePreset.CUSTOM
                        }
                        showEndDatePicker = false
                    }
                ) { Text("Set To Date") }
            },
            dismissButton = {
                TextButton(onClick = { showEndDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    val activeExport = exportedCsv
    if (activeExport != null) {
        val shareSummaryText = remember(activeExport, uiState.isAdminScope, exportFilterSummary) {
            CompletedOrdersCsvExporter.buildShareSummaryText(
                records = filteredRecords,
                isAdminScope = uiState.isAdminScope,
                filterSummary = exportFilterSummary
            )
        }
        AlertDialog(
            onDismissRequest = { exportedCsv = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.testTag("completed_orders_csv_share_dialog"),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppleIconBadge(
                        icon = Icons.Outlined.TableChart,
                        badgeSize = 36.dp,
                        iconSize = 18.dp
                    )
                    Text(
                        text = stringResource(R.string.completed_orders_csv_ready_title),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = PrimaryInk
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeExport.fileName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = ForestGreen
                            )
                            Text(
                                text = "Orders Exported: ${activeExport.rowCount}  •  Sales: ${inrFormat.format(activeExport.totalSales)}  •  Cash: ${inrFormat.format(activeExport.totalCashCollected)}",
                                fontSize = 12.sp,
                                color = PrimaryInk
                            )
                            if (exportFilterSummary.isNotBlank()) {
                                Text(
                                    text = "Active Filters: $exportFilterSummary",
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                        }
                    }

                    ApplePrimaryButton(
                        text = stringResource(R.string.completed_orders_share_whatsapp),
                        leadingIcon = Icons.Outlined.Share,
                        onClick = {
                            CompletedOrdersCsvExporter.shareCsvViaWhatsApp(
                                context = context,
                                exported = activeExport,
                                summaryText = shareSummaryText
                            )
                            exportedCsv = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("csv_share_whatsapp_btn")
                    )

                    AppleSecondaryButton(
                        text = stringResource(R.string.completed_orders_share_email),
                        leadingIcon = Icons.Outlined.Email,
                        onClick = {
                            CompletedOrdersCsvExporter.shareCsvViaEmail(
                                context = context,
                                exported = activeExport,
                                subject = "VJ Agency Completed Order History (${activeExport.rowCount} Orders)",
                                bodyText = shareSummaryText
                            )
                            exportedCsv = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("csv_share_email_btn")
                    )

                    AppleSecondaryButton(
                        text = stringResource(R.string.completed_orders_share_other),
                        leadingIcon = Icons.Outlined.Share,
                        contentColor = PrimaryInk,
                        onClick = {
                            CompletedOrdersCsvExporter.shareCsvViaOtherApps(
                                context = context,
                                exported = activeExport,
                                chooserTitle = "Share Completed Orders CSV",
                                summaryText = shareSummaryText
                            )
                            exportedCsv = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("csv_share_other_btn")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { exportedCsv = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("csv_share_close_btn")
                ) {
                    Text("Done", color = ForestGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun ConnectivityStatusPill(
    label: String,
    isOnline: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String
) {
    val bg = if (isOnline) PureWhite.copy(alpha = 0.16f) else PureWhite.copy(alpha = 0.10f)
    val fg = if (isOnline) PureWhite else PureWhite.copy(alpha = 0.78f)
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier.testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) SoftSage else PureWhite.copy(alpha = 0.45f))
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                color = fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(text = label, fontSize = 11.5.sp, color = SecondaryMuted)
        Text(
            text = value,
            style = KpiNumberMediumStyle.copy(fontSize = 18.sp),
            color = accent
        )
    }
}

@Composable
private fun CompletedOrderHistoryCard(
    record: CompletedOrderHistoryRecord,
    isAdminScope: Boolean,
    formattedDateTime: String,
    inrFormat: NumberFormat
) {
    val (pillBg, pillText) = when (record.source) {
        CompletedOrderDataSource.CLOUD_AND_SHEETS -> SoftSage to ForestGreen
        CompletedOrderDataSource.FIRESTORE_CLOUD -> SoftSage to ForestGreen
        CompletedOrderDataSource.GOOGLE_SHEETS -> SoftSage to ForestGreenLight
        CompletedOrderDataSource.LOCAL_CACHE -> AlertAmberBg to AlertAmber
    }

    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("completed_order_card_${record.orderId}")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    AppleIconBadge(
                        icon = Icons.Outlined.Store,
                        badgeSize = 32.dp,
                        iconSize = 16.dp
                    )
                    Text(
                        text = record.shopName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                AppleStatusPill(
                    text = record.source.label,
                    containerColor = pillBg,
                    contentColor = pillText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${record.orderId}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = SecondaryMuted
                )
                Text(
                    text = formattedDateTime,
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }

            if (isAdminScope) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = SecondaryMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Staff: ${record.staffName}" + if (record.route.isNotBlank()) " • ${record.route}" else "",
                        fontSize = 12.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (record.itemsSummary.isNotBlank()) {
                Text(
                    text = record.itemsSummary,
                    fontSize = 12.5.sp,
                    color = PrimaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = HairlineBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${record.deliveryStatus} • ${record.paymentMode}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = inrFormat.format(record.totalAmount),
                        style = TabularAmountStyle.copy(fontSize = 16.sp),
                        color = PrimaryInk
                    )
                    val due = (record.totalAmount - record.cashReceived).coerceAtLeast(0.0)
                    Text(
                        text = if (due > 0.5) {
                            "Paid ${inrFormat.format(record.cashReceived)} • Due ${inrFormat.format(due)}"
                        } else {
                            "Collected ${inrFormat.format(record.cashReceived)}"
                        },
                        fontSize = 11.5.sp,
                        color = if (due > 0.5) CrimsonError else SecondaryMuted
                    )
                }
            }
        }
    }
}

private fun startOfDayMillis(millis: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

private fun endOfDayMillis(millis: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }
    return cal.timeInMillis
}

private fun computeDateWindowMillis(
    preset: CompletedOrderDatePreset,
    customStart: Long?,
    customEnd: Long?
): Pair<Long?, Long?> {
    val now = System.currentTimeMillis()
    return when (preset) {
        CompletedOrderDatePreset.ALL -> null to null
        CompletedOrderDatePreset.TODAY -> startOfDayMillis(now) to endOfDayMillis(now)
        CompletedOrderDatePreset.LAST_7_DAYS -> {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, -6)
            }
            startOfDayMillis(cal.timeInMillis) to endOfDayMillis(now)
        }
        CompletedOrderDatePreset.THIS_MONTH -> {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.DAY_OF_MONTH, 1)
            }
            startOfDayMillis(cal.timeInMillis) to endOfDayMillis(now)
        }
        CompletedOrderDatePreset.CUSTOM -> customStart to customEnd
    }
}

private fun buildActiveFilterSummary(
    datePreset: CompletedOrderDatePreset,
    customStartMillis: Long?,
    customEndMillis: Long?,
    searchQuery: String,
    selectedStaffName: String?,
    newestFirst: Boolean,
    shortDateFormatter: SimpleDateFormat
): String {
    val parts = mutableListOf<String>()
    val dateLabel = if (datePreset == CompletedOrderDatePreset.CUSTOM) {
        val from = customStartMillis?.let { shortDateFormatter.format(Date(it)) } ?: "Start"
        val to = customEndMillis?.let { shortDateFormatter.format(Date(it)) } ?: "Now"
        "$from to $to"
    } else {
        datePreset.label
    }
    parts.add("Date: $dateLabel")
    if (!selectedStaffName.isNullOrBlank()) {
        parts.add("Employee: $selectedStaffName")
    }
    if (searchQuery.isNotBlank()) {
        parts.add("Search: \"${searchQuery.trim()}\"")
    }
    parts.add(if (newestFirst) "Newest First" else "Oldest First")
    return parts.joinToString(" • ")
}
