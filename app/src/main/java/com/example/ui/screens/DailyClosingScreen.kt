package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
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
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DailyClosingEntity
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.ui.AgencyViewModel
import com.example.ui.DailyClosingSheetsSyncState
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.CashAndRoutePdfExportDialog
import com.example.ui.components.DailyCashClosingSummaryView
import com.example.ui.components.ReportExportDialog
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import androidx.compose.material3.MaterialTheme
import com.example.ui.theme.CardSurface
import com.example.ui.theme.WarmOffWhite
import com.example.util.CashAndRouteReportScope
import com.example.util.ReportGeneratorEngine
import com.example.util.WhatsAppHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyClosingScreen(
    viewModel: AgencyViewModel,
    onConnectGoogleSheets: () -> Unit = {}
) {
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val closings by viewModel.closings.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val cashClosingSummaryState by viewModel.cashClosingSummaryState.collectAsStateWithLifecycle()
    val googleSheetsState by viewModel.googleSheetsState.collectAsStateWithLifecycle()
    val closingSheetsSyncState by viewModel.dailyClosingSheetsSyncState.collectAsStateWithLifecycle()

    var selectedClosingTab by remember { mutableIntStateOf(0) }

    val deliveryStaff = remember(allUsers) {
        allUsers.filter { it.role == com.example.data.model.UserRole.STAFF }
    }
    var selectedStaffId by remember(currentUser) {
        mutableStateOf(if (currentUser.role == com.example.data.model.UserRole.STAFF) currentUser.id else deliveryStaff.firstOrNull()?.id ?: "USR-STAFF-01")
    }

    val targetStaff = allUsers.find { it.id == selectedStaffId } ?: currentUser

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val todayStr = remember(dateFormatter) { dateFormatter.format(Date()) }

    // Calculate expected cash today for active delivery staff line
    val todayOrders = remember(orders, targetStaff.id, todayStr, dateFormatter) {
        orders.filter {
            dateFormatter.format(Date(it.createdAt)) == todayStr &&
                it.staffId == targetStaff.id
        }
    }
    val totalExpectedCash = remember(todayOrders) { todayOrders.sumOf { it.totalAmount } }
    val totalOrdersCount = todayOrders.size

    val context = LocalContext.current
    val todayClosing = closings.firstOrNull { it.dateStr == todayStr && it.staffId == targetStaff.id }
    val alreadyClosedToday = todayClosing != null

    // Cash counting mode: Denomination breakdown vs Direct actual cash entry
    var useDirectCashEntry by remember { mutableStateOf(false) }
    var directActualCashInput by remember { mutableStateOf("") }

    // Denomination states
    var count500 by remember { mutableIntStateOf(0) }
    var count200 by remember { mutableIntStateOf(0) }
    var count100 by remember { mutableIntStateOf(0) }
    var count50 by remember { mutableIntStateOf(0) }
    var count20 by remember { mutableIntStateOf(0) }
    var count10 by remember { mutableIntStateOf(0) }
    var countCoins by remember { mutableIntStateOf(0) }
    var notes by remember { mutableStateOf("") }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }
    var showCashRoutePdfDialog by remember { mutableStateOf(false) }
    var cashRoutePdfSpecificDate by remember { mutableStateOf<String?>(null) }
    var cashRoutePdfInitialScope by remember { mutableStateOf(CashAndRouteReportScope.TODAY) }
    var closingPendingAdminPin by remember { mutableStateOf<DailyClosingEntity?>(null) }
    var adminPinInput by remember { mutableStateOf("") }
    var adminVerifyNotes by remember { mutableStateOf("") }
    var adminVerifyError by remember { mutableStateOf<String?>(null) }

    val denominationTotal = (count500 * 500) + (count200 * 200) + (count100 * 100) +
            (count50 * 50) + (count20 * 20) + (count10 * 10) + countCoins
    val actualCountedTotal: Double = if (useDirectCashEntry) {
        directActualCashInput.toDoubleOrNull() ?: 0.0
    } else {
        denominationTotal.toDouble()
    }

    val variance = actualCountedTotal - totalExpectedCash
    val requiresVarianceReason = abs(variance) >= 1.0
    val isVarianceReasonValid = !requiresVarianceReason || notes.trim().length >= 8

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PrimaryTabRow(
            selectedTabIndex = selectedClosingTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(selectedClosingTab),
                    color = MaterialTheme.colorScheme.primary,
                    height = 2.5.dp
                )
            },
            divider = { HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline) }
        ) {
            Tab(
                selected = selectedClosingTab == 0,
                onClick = { selectedClosingTab = 0 },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        "Cash Count & Lock",
                        fontWeight = if (selectedClosingTab == 0) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("closing_tab_register")
            )
            Tab(
                selected = selectedClosingTab == 1,
                onClick = { selectedClosingTab = 1 },
                selectedContentColor = ForestGreen,
                unselectedContentColor = SecondaryMuted,
                text = {
                    Text(
                        "Firestore Summary",
                        fontWeight = if (selectedClosingTab == 1) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("closing_tab_summary")
            )
        }

        if (selectedClosingTab == 1) {
            DailyCashClosingSummaryView(
                uiState = cashClosingSummaryState,
                onRefresh = { viewModel.refreshDailyCashClosingSummary() },
                onAddExpense = { dateStr, title, category, amount, mode, expNotes ->
                    viewModel.addDailyRouteExpense(dateStr, title, category, amount, mode, expNotes)
                },
                onGoogleSignedIn = { viewModel.restartFirestoreSummaryAfterAuth() },
                onExportPdf = { dateFilter ->
                    cashRoutePdfSpecificDate = dateFilter
                    cashRoutePdfInitialScope = if (dateFilter != null) {
                        CashAndRouteReportScope.TODAY
                    } else {
                        CashAndRouteReportScope.LAST_7_DAYS
                    }
                    showCashRoutePdfDialog = true
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Banner
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Daily Cash Closing",
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite,
                                        fontSize = 17.sp
                                    )
                                    Text(
                                        text = "$todayStr · ${targetStaff.name}",
                                        fontSize = 12.5.sp,
                                        color = PureWhite.copy(alpha = 0.85f)
                                    )
                                    Text(
                                        text = targetStaff.route,
                                        fontSize = 11.5.sp,
                                        color = LightSoftSage
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.Payments,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Confirmed Orders", fontSize = 11.5.sp, color = PureWhite.copy(alpha = 0.8f))
                                    Text("$totalOrdersCount bills", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Total Expected Cash", fontSize = 11.5.sp, color = PureWhite.copy(alpha = 0.8f))
                                    Text("₹$totalExpectedCash", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            OutlinedButton(
                                onClick = {
                                    cashRoutePdfSpecificDate = null
                                    cashRoutePdfInitialScope = CashAndRouteReportScope.TODAY
                                    showCashRoutePdfDialog = true
                                },
                                border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = PureWhite.copy(alpha = 0.14f),
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_export_cash_route_pdf_banner")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PictureAsPdf,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Export Cash Closing & Route PDF",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Room DB + Google Sheets Sync Status Card
                item {
                    val isSheetsConnected = googleSheetsState is GoogleSheetsConnectionState.Connected ||
                        googleSheetsState is GoogleSheetsConnectionState.Syncing
                    val connectedSheetTitle = when (val st = googleSheetsState) {
                        is GoogleSheetsConnectionState.Connected -> st.workbook.spreadsheetTitle
                        is GoogleSheetsConnectionState.Syncing -> st.workbook.spreadsheetTitle
                        else -> ""
                    }
                    val isSyncingNow = closingSheetsSyncState is DailyClosingSheetsSyncState.Syncing
                    val syncTimeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

                    AppleCard(
                        borderColor = if (closingSheetsSyncState is DailyClosingSheetsSyncState.Synced) ForestGreen.copy(alpha = 0.45f) else HairlineBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("closing_room_sheets_sync_card")
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Storage,
                                        contentDescription = "Local Room Storage",
                                        tint = ForestGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Room DB: ${closings.size} report${if (closings.size == 1) "" else "s"}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PrimaryInk
                                    )
                                }
                                AppleStatusPill(
                                    text = if (isSheetsConnected) "Sheet Webhook Live" else "Webhook Optional",
                                    containerColor = if (isSheetsConnected) SoftSage else WarmOffWhite,
                                    contentColor = if (isSheetsConnected) ForestGreen else SecondaryMuted,
                                    icon = if (isSheetsConnected) Icons.Outlined.TableChart else Icons.Outlined.CloudOff
                                )
                            }

                            val statusSubtitle = when (val st = closingSheetsSyncState) {
                                is DailyClosingSheetsSyncState.Syncing -> "Posting daily cash closing reports to Apps Script Webhook..."
                                is DailyClosingSheetsSyncState.Synced -> "Posted ${st.syncedCount} report(s) to ${st.spreadsheetTitle} at ${syncTimeFmt.format(Date(st.syncedAt))}"
                                is DailyClosingSheetsSyncState.Error -> "Last Sheet webhook error: ${st.message}"
                                is DailyClosingSheetsSyncState.NeedsSetup -> "Optional: Configure your Apps Script Webhook URL in Sync Settings to auto-log daily closings."
                                DailyClosingSheetsSyncState.Idle -> {
                                    if (connectedSheetTitle.isNotBlank()) {
                                        "Ready to sync with $connectedSheetTitle."
                                    } else {
                                        "Local Room & Firestore reports ready. Add a Webhook URL in Sync Settings to mirror to Sheets."
                                    }
                                }
                            }

                            Text(
                                text = statusSubtitle,
                                fontSize = 12.sp,
                                color = if (closingSheetsSyncState is DailyClosingSheetsSyncState.Error) CrimsonError else SecondaryMuted
                            )

                            Button(
                                onClick = {
                                    if (isSheetsConnected) {
                                        viewModel.syncDailyClosingsToGoogleSheets(silent = false)
                                    } else {
                                        onConnectGoogleSheets()
                                    }
                                },
                                enabled = !isSyncingNow,
                                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_sync_closing_to_sheets")
                            ) {
                                if (isSyncingNow) {
                                    CircularProgressIndicator(
                                        color = PureWhite,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Syncing to Sheet Webhook...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                } else {
                                    Icon(
                                        imageVector = if (isSheetsConnected) Icons.Outlined.CloudSync else Icons.Outlined.CloudDone,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isSheetsConnected) "Sync Closing Reports to Sheet" else "Configure Sheet Webhook",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PureWhite
                                    )
                                }
                            }
                        }
                    }
                }

                if (todayClosing != null) {
                    item {
                        val isVerified = todayClosing.handoverStatus.equals("VERIFIED_LOCKED", ignoreCase = true)
                        AppleCard(
                            containerColor = if (isVerified) SoftSage else AlertAmberBg,
                            borderColor = if (isVerified) ForestGreen.copy(alpha = 0.35f) else AlertAmber.copy(alpha = 0.35f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("today_closing_status_card")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (isVerified) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                                        contentDescription = null,
                                        tint = if (isVerified) ForestGreen else AlertAmber,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isVerified) {
                                                "Verified & Locked by ${todayClosing.verifiedByAdminName.ifBlank { "Admin" }}"
                                            } else {
                                                "Pending Admin Handover Verification"
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isVerified) ForestGreen else AlertAmber,
                                            fontSize = 14.5.sp
                                        )
                                        Text(
                                            text = if (isVerified) {
                                                "Cash register for $todayStr (₹${todayClosing.actualCountedCash.toInt()}) is verified and sealed."
                                            } else {
                                                "Submitted ₹${todayClosing.actualCountedCash.toInt()} for $todayStr. Hand over cash bag & send slip to Admin."
                                            },
                                            fontSize = 12.sp,
                                            color = PrimaryInk
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            val slip = WhatsAppHelper.generateDailyClosingHandoverSummary(
                                                closing = todayClosing,
                                                routeName = targetStaff.route
                                            )
                                            WhatsAppHelper.shareToBusinessWhatsApp(context, slip)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_whatsapp_handover_slip")
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("WhatsApp Slip", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                    }

                                    if (!isVerified && currentUser.role == com.example.data.model.UserRole.ADMIN) {
                                        Button(
                                            onClick = {
                                                closingPendingAdminPin = todayClosing
                                                adminPinInput = ""
                                                adminVerifyNotes = ""
                                                adminVerifyError = null
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryInk),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_verify_handover_pin")
                                        ) {
                                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp), tint = PureWhite)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Verify PIN", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Physical Cash Count Denominations Table
                    item {
                        AppleCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Reconcile Expected vs Actual Cash",
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                fontSize = 15.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Enter cash by denominations or direct total collected.",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = !useDirectCashEntry,
                                    onClick = { useDirectCashEntry = false },
                                    label = { Text("Note Denominations", fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = !useDirectCashEntry,
                                        borderColor = HairlineBorder,
                                        selectedBorderColor = ForestGreen
                                    ),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = WarmOffWhite,
                                        selectedContainerColor = SoftSage,
                                        selectedLabelColor = ForestGreen
                                    ),
                                    modifier = Modifier.testTag("closing_mode_denominations")
                                )
                                FilterChip(
                                    selected = useDirectCashEntry,
                                    onClick = { useDirectCashEntry = true },
                                    label = { Text("Direct Cash Total", fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = useDirectCashEntry,
                                        borderColor = HairlineBorder,
                                        selectedBorderColor = ForestGreen
                                    ),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = WarmOffWhite,
                                        selectedContainerColor = SoftSage,
                                        selectedLabelColor = ForestGreen
                                    ),
                                    modifier = Modifier.testTag("closing_mode_direct")
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (useDirectCashEntry) {
                                OutlinedTextField(
                                    value = directActualCashInput,
                                    onValueChange = { raw ->
                                        directActualCashInput = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    label = { Text("Actual Cash Collected Today (₹) *") },
                                    placeholder = { Text(String.format(Locale.US, "%.2f", totalExpectedCash)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = AgencyInputDefaults.inputColors(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("closing_direct_actual_cash_input")
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                AssistChip(
                                    onClick = {
                                        directActualCashInput = String.format(Locale.US, "%.2f", totalExpectedCash)
                                    },
                                    label = {
                                        Text(
                                            "Match Expected Cash (₹${String.format(Locale.US, "%.2f", totalExpectedCash)})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ForestGreen
                                        )
                                    },
                                    modifier = Modifier.testTag("closing_match_expected_chip")
                                )
                            } else {
                                DenominationRow("₹500 Notes", 500, count500) { count500 = it }
                                DenominationRow("₹200 Notes", 200, count200) { count200 = it }
                                DenominationRow("₹100 Notes", 100, count100) { count100 = it }
                                DenominationRow("₹50 Notes", 50, count50) { count50 = it }
                                DenominationRow("₹20 Notes", 20, count20) { count20 = it }
                                DenominationRow("₹10 Notes", 10, count10) { count10 = it }
                                DenominationRow("Coins (₹1, ₹2, ₹5)", 1, countCoins) { countCoins = it }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = HairlineBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Expected Daily Sales Cash", fontSize = 12.5.sp, color = SecondaryMuted)
                                Text("₹${String.format(Locale.US, "%.2f", totalExpectedCash)}", style = TabularAmountStyle, color = PrimaryInk)
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Actual Cash Collected", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                                Text("₹${String.format(Locale.US, "%.2f", actualCountedTotal)}", style = KpiNumberMediumStyle, color = ForestGreen)
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Variance", fontWeight = FontWeight.Medium, fontSize = 13.sp, color = PrimaryInk)
                                AppleStatusPill(
                                    text = if (abs(variance) < 0.01) "₹0.00 EXACT MATCH" else if (variance > 0) "+₹${String.format(Locale.US, "%.2f", variance)} SURPLUS" else "-₹${String.format(Locale.US, "%.2f", -variance)} SHORTAGE",
                                    containerColor = if (abs(variance) < 0.01) SoftSage else if (variance > 0) AlertAmberBg else CrimsonErrorBg,
                                    contentColor = if (abs(variance) < 0.01) ForestGreen else if (variance > 0) AlertAmber else CrimsonError
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = {
                                    Text(
                                        if (requiresVarianceReason) "Variance Explanation (Required, min 8 chars) *"
                                        else "Closing Remarks / Handover Notes"
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (requiresVarianceReason) "e.g. Paid ₹150 van fuel with bill"
                                        else "e.g. All cash verified and bagged for deposit",
                                        color = SecondaryMuted
                                    )
                                },
                                isError = requiresVarianceReason && !isVarianceReasonValid,
                                supportingText = {
                                    if (requiresVarianceReason && !isVarianceReasonValid) {
                                        Text(
                                            text = "Variance detected — enter reason (min 8 chars) to submit handover",
                                            color = CrimsonError,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = AgencyInputDefaults.inputColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("closing_variance_notes_input")
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            ApplePrimaryButton(
                                text = if (currentUser.role == com.example.data.model.UserRole.ADMIN) {
                                    "Save to Room & Sync Sheets"
                                } else {
                                    "Submit Cash Closing & Sync"
                                },
                                leadingIcon = Icons.Outlined.Lock,
                                enabled = isVarianceReasonValid,
                                onClick = {
                                    viewModel.submitDailyCashClosing(
                                        totalExpectedCash = totalExpectedCash,
                                        actualCountedCash = actualCountedTotal,
                                        variance = variance,
                                        notes = notes,
                                        count500 = if (useDirectCashEntry) 0 else count500,
                                        count200 = if (useDirectCashEntry) 0 else count200,
                                        count100 = if (useDirectCashEntry) 0 else count100,
                                        count50 = if (useDirectCashEntry) 0 else count50,
                                        count20 = if (useDirectCashEntry) 0 else count20,
                                        count10 = if (useDirectCashEntry) 0 else count10,
                                        countCoins = if (useDirectCashEntry) 0 else countCoins,
                                        totalOrders = totalOrdersCount,
                                        targetStaffOverride = targetStaff
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lock_daily_closing_btn")
                            )
                        }
                    }
                }

                // Past Closing History
                item {
                    Text(
                        text = "Previous Cash Closings",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PrimaryInk
                    )
                }

                if (closings.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${closings.size} closed ledgers",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                            OutlinedButton(
                                onClick = {
                                    activeUniversalReportPayload = ReportGeneratorEngine.buildDailyClosingReportPayload(closings, currentUser)
                                    showUniversalExportDialog = true
                                },
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("btn_export_closings_report")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export (PDF/Excel)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                            }
                        }
                    }
                }

                if (closings.isEmpty()) {
                    item {
                        Text(
                            text = "No previous closures recorded yet.",
                            fontSize = 12.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                items(closings, key = { it.id }) { closing ->
                    val isVerifiedClosing = closing.handoverStatus.equals("VERIFIED_LOCKED", ignoreCase = true)
                    AppleCard(
                        borderColor = if (isVerifiedClosing) HairlineBorder else AlertAmber.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = closing.dateStr,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = PrimaryInk
                            )
                            AppleStatusPill(
                                text = if (isVerifiedClosing) "VERIFIED & LOCKED" else "PENDING HANDOVER",
                                containerColor = if (isVerifiedClosing) SoftSage else AlertAmberBg,
                                contentColor = if (isVerifiedClosing) ForestGreen else AlertAmber
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Closed by ${closing.staffName} (${closing.totalOrders} bills)" +
                                if (isVerifiedClosing && closing.verifiedByAdminName.isNotBlank()) " · Verified by ${closing.verifiedByAdminName}" else "",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Expected ₹${closing.totalExpectedCash}", fontSize = 12.sp, color = SecondaryMuted)
                            Text("Counted ₹${closing.actualCountedCash}", style = TabularAmountStyle, color = ForestGreen)
                            Text("Var ₹${closing.variance}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (closing.variance == 0.0) ForestGreen else CrimsonError)
                        }

                        if (closing.notes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Note: ${closing.notes}",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val staffRoute = allUsers.find { it.id == closing.staffId }?.route.orEmpty()
                                    val slip = WhatsAppHelper.generateDailyClosingHandoverSummary(closing, staffRoute)
                                    WhatsAppHelper.shareToBusinessWhatsApp(context, slip)
                                },
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_whatsapp_handover_slip_${closing.id}")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(15.dp), tint = ArokyaGreenAccent)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Send Slip", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ArokyaGreenAccent, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = {
                                    cashRoutePdfSpecificDate = closing.dateStr
                                    cashRoutePdfInitialScope = CashAndRouteReportScope.TODAY
                                    showCashRoutePdfDialog = true
                                },
                                border = BorderStroke(1.dp, HairlineBorder),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_export_closing_pdf_${closing.id}")
                            ) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp), tint = ArokyaGreenAccent)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("PDF Report", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ArokyaGreenAccent, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }

                            if (!isVerifiedClosing && currentUser.role == com.example.data.model.UserRole.ADMIN) {
                                Button(
                                    onClick = {
                                        closingPendingAdminPin = closing
                                        adminPinInput = ""
                                        adminVerifyNotes = ""
                                        adminVerifyError = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_verify_handover_pin_${closing.id}")
                                ) {
                                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(15.dp), tint = PureWhite)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Verify PIN", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    closingPendingAdminPin?.let { pending ->
        AlertDialog(
            onDismissRequest = { closingPendingAdminPin = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            icon = {
                AppleIconBadge(icon = Icons.Outlined.VerifiedUser)
            },
            title = {
                Text(
                    text = "Verify Cash Handover (${pending.staffName})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${pending.dateStr} · Counted ₹${pending.actualCountedCash.toInt()} · Variance ₹${pending.variance.toInt()}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = PrimaryInk
                    )
                    OutlinedTextField(
                        value = adminPinInput,
                        onValueChange = {
                            adminPinInput = it.filter { ch -> ch.isDigit() }
                            adminVerifyError = null
                        },
                        label = { Text("Enter Admin PIN *") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_admin_handover_pin")
                    )
                    OutlinedTextField(
                        value = adminVerifyNotes,
                        onValueChange = { adminVerifyNotes = it },
                        label = { Text("Admin Verification Remarks (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    adminVerifyError?.let { err ->
                        Text(text = err, color = CrimsonError, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.verifyDailyClosingHandoverWithPin(
                            closingId = pending.id,
                            enteredAdminPin = adminPinInput,
                            adminNotes = adminVerifyNotes
                        ) { success, errMsg ->
                            if (success) {
                                closingPendingAdminPin = null
                            } else {
                                adminVerifyError = errMsg ?: "Invalid Admin PIN"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    modifier = Modifier.testTag("btn_confirm_admin_handover_pin")
                ) {
                    Text("Confirm & Lock", fontWeight = FontWeight.SemiBold, color = PureWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { closingPendingAdminPin = null }) {
                    Text("Cancel", color = SecondaryMuted)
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

    if (showCashRoutePdfDialog) {
        CashAndRoutePdfExportDialog(
            viewModel = viewModel,
            initialScope = cashRoutePdfInitialScope,
            specificDateStr = cashRoutePdfSpecificDate,
            initialRouteFilter = if (currentUser.role == com.example.data.model.UserRole.ADMIN) "All Lines" else currentUser.route,
            onDismiss = {
                showCashRoutePdfDialog = false
                cashRoutePdfSpecificDate = null
            }
        )
    }
}

@Composable
fun DenominationRow(
    label: String,
    multiplier: Int,
    count: Int,
    onCountChange: (Int) -> Unit
) {
    var textVal by remember(count) { mutableStateOf(if (count > 0) count.toString() else "") }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1.5f)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
            Text("Total: ₹${count * multiplier}", fontSize = 11.5.sp, color = SecondaryMuted)
        }

        OutlinedTextField(
            value = textVal,
            onValueChange = {
                val clean = it.filter { char -> char.isDigit() }
                textVal = clean
                val num = clean.toIntOrNull() ?: 0
                onCountChange(num)
            },
            placeholder = { Text("0", color = SecondaryMuted) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = AgencyInputDefaults.gridInputColors(),
            modifier = Modifier
                .width(96.dp)
                .heightIn(min = 48.dp)
        )
    }
}
