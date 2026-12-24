package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sell
import com.example.util.rememberDynamicGreeting
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.ui.components.CashAndRoutePdfExportDialog
import com.example.ui.components.CategoryManagementDialog
import com.example.ui.components.ReportExportDialog
import com.example.util.CashAndRouteReportScope
import com.example.util.ReportGeneratorEngine
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.OrderEntity
import com.example.data.model.UserEntity
import com.example.ui.components.AdminSalesAnalyticsSection
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.DualPrimaryDiagnosticsDialog
import com.example.ui.components.DualPrimaryStatusDashboardCard
import com.example.ui.components.LiveOrdersComponent
import com.example.ui.components.RealTimeStockVisualizerCard
import com.example.ui.components.ResponsiveThreeItemStrip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.DualPrimaryOverallState
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SegmentedTrack
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import androidx.compose.material3.OutlinedTextField
import com.example.ui.theme.AgencyInputDefaults
import com.example.util.GoogleDriveExportManager
import com.example.util.OwnerProfitRiskEngine
import com.example.util.WhatsAppHelper
import com.example.ui.components.OwnerProfitRiskAlertCenterCard
import com.example.ui.components.FourLinePerformanceScorecardCard
import com.example.data.model.DailyClosingEntity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceTelemetry(
    val deviceId: String,
    val deviceLabel: String,
    val operatorName: String,
    val roleType: String,
    val locationName: String,
    val latitude: Double,
    val longitude: Double,
    val status: String, // "DELIVERING", "IN_TRANSIT", "STATIONED_HQ", "ACTIVE_AUDIT"
    val statusColor: Color,
    val cashCollected: Double,
    val pendingCash: Double,
    val vanStockTrays: Int,
    val vanStockPieces: Int,
    val lastPing: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    viewModel: AgencyViewModel,
    onNavigateToInward: () -> Unit,
    onNavigateToRetailers: () -> Unit,
    onNavigateToReports: () -> Unit,
    onNavigateToVanDispatch: () -> Unit = {},
    onNavigateToFleetMonitor: () -> Unit = {},
    onNavigateToInventory: () -> Unit = {},
    onNavigateToStaffManagement: () -> Unit = {},
    onNavigateToLiveOrders: () -> Unit = {},
    onNavigateToSyncHealth: () -> Unit = {},
    onNavigateToCashClosingSummary: () -> Unit = {},
    onNavigateToDailySales: (routeFilter: String) -> Unit = {},
    onConnectGoogleSheets: () -> Unit = {},
    databaseStatusViewModel: DatabaseStatusViewModel = viewModel()
) {
    val context = LocalContext.current
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val orderItems by viewModel.orderItems.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val closings by viewModel.closings.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val replacements by viewModel.replacements.collectAsStateWithLifecycle()
    val vanInventories by viewModel.vanInventories.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val outboxEvents by viewModel.outboxEvents.collectAsStateWithLifecycle()
    val deviceSecurityStatus by viewModel.deviceSecurityStatus.collectAsStateWithLifecycle()
    val dbClusterStatus by databaseStatusViewModel.uiState.collectAsStateWithLifecycle()
    val isFirestoreConnected by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()
    val liveSnapshotStatus by viewModel.liveSnapshotStatus.collectAsStateWithLifecycle()
    val googleDriveState by viewModel.googleDriveState.collectAsStateWithLifecycle()
    val isDashboardRefreshing by viewModel.isDashboardRefreshing.collectAsStateWithLifecycle()
    var refreshEpoch by remember { mutableIntStateOf(0) }
    val pullToRefreshState = rememberPullToRefreshState()
    val effectiveAdmin = activeAdmin ?: currentUser
    val isCloudEmailVerifiedForSync by viewModel.isCloudEmailVerifiedForSync.collectAsStateWithLifecycle()
    val cloudSyncHealth by viewModel.cloudSyncHealth.collectAsStateWithLifecycle()
    val dashboardSyncUi = remember(
        cloudSyncHealth,
        isCloudEmailVerifiedForSync,
        isFirestoreConnected
    ) {
        com.example.data.firestore.evaluateDashboardSyncUiState(
            cloudSyncHealth = cloudSyncHealth,
            isCloudEmailVerifiedForSync = isCloudEmailVerifiedForSync,
            isFirestoreConnected = isFirestoreConnected
        )
    }
    val isSyncLive = dashboardSyncUi.isPillLive

    val profitRiskSnapshot = remember(products, orders, orderItems, shops, closings, allUsers, googleDriveState, refreshEpoch) {
        OwnerProfitRiskEngine.evaluate(
            products = products,
            orders = orders,
            orderItems = orderItems,
            shops = shops,
            closings = closings,
            users = allUsers,
            lastBackupTimestampMs = viewModel.getLastBackupTimestampMs()
        )
    }

    var closingPendingAdminPin by remember { mutableStateOf<DailyClosingEntity?>(null) }
    var handoverPinInput by remember { mutableStateOf("") }
    var handoverVerifyNotes by remember { mutableStateOf("") }
    var handoverPinError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.ensureAdminOrdersSnapshotListenerActive()
        databaseStatusViewModel.refreshConnections()
        viewModel.syncOrdersWithGoogleSheetSilentlyIfReady()
    }

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }

    // Calculations (recomputed reactively whenever orders snapshot updates)
    val todayOrders = remember(orders, todayStr) {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        orders.filter {
            dateFormat.format(Date(it.createdAt)) == todayStr
        }
    }
    val totalCashToday = todayOrders.sumOf { it.cashReceived }
    val totalCratesStock = products.sumOf { it.stockQty }
    val pendingReturnsCount = replacements.count { it.status == "PENDING_APPROVAL" }
    val deliveryStaff = allUsers.filter { it.role == UserRole.STAFF }
    val isRealtimeStreaming by viewModel.isRealtimeStreamingActive.collectAsStateWithLifecycle()
    val lastRealtimePing by viewModel.lastRealtimePing.collectAsStateWithLifecycle()
    val newInboundOrderAlert by viewModel.newInboundOrderAlert.collectAsStateWithLifecycle()
    var selectedActivityTab by remember { mutableIntStateOf(0) }
    var inspectedInvoice by remember { mutableStateOf<OrderEntity?>(null) }
    var showGoogleDriveDialog by remember { mutableStateOf(false) }

    // Daily Price Checkup Notification (Appears once a day on Admin page to direct to Inventory pricing)
    val sharedPrefs = remember(context) { context.getSharedPreferences("vj_admin_prefs", android.content.Context.MODE_PRIVATE) }
    val lastPriceCheckDate = remember { sharedPrefs.getString("vj_daily_price_check_last_date", "") ?: "" }
    var showDailyPriceCheckupDialog by remember { mutableStateOf(lastPriceCheckDate != todayStr) }
    var showDualPrimaryDialog by remember { mutableStateOf(false) }
    val roomCategories by viewModel.categories.collectAsStateWithLifecycle()
    val stockFlowSnapshot by viewModel.stockFlowSnapshot.collectAsStateWithLifecycle()
    var selectedStockCategory by remember { mutableStateOf("All") }
    var showCategoryManagerDialog by remember { mutableStateOf(false) }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }
    var showCashRoutePdfDialog by remember { mutableStateOf(false) }

    // Van Stock in Transit aggregates
    val totalTransitTrays = vanInventories.sumOf { it.trayStock }
    val totalTransitPieces = vanInventories.sumOf { it.pieceStock }

    // Dynamic live telemetry derived from active users, real orders, van stock, and cloud sync status
    val devices = remember(allUsers, todayOrders, vanInventories, totalCashToday, totalCratesStock, isSyncLive) {
        val activeDirectory = allUsers.ifEmpty { com.example.data.local.getFranchiseUsers() }
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val routeCoords = listOf(
            13.0882 to 80.2790,
            13.0924 to 80.2835,
            13.0754 to 80.2618,
            13.0640 to 80.2450
        )

        val adminNodes = activeDirectory
            .filter { it.role == UserRole.ADMIN }
            .mapIndexed { idx, adminUser ->
                DeviceTelemetry(
                    deviceId = adminUser.deviceId.ifBlank { "VJ-ADMIN-0${idx + 1}" },
                    deviceLabel = adminUser.route.ifBlank { "HQ Admin Console ${idx + 1}" },
                    operatorName = adminUser.name,
                    roleType = "ADMIN_CONSOLE",
                    locationName = "Central Cold Store Depot & HQ",
                    latitude = 13.0827 + (idx * 0.0008),
                    longitude = 80.2707 + (idx * 0.0008),
                    status = if (isSyncLive) "ACTIVE_ADMIN" else "LOCAL_ADMIN",
                    statusColor = ForestGreen,
                    cashCollected = totalCashToday,
                    pendingCash = 0.0,
                    vanStockTrays = totalCratesStock,
                    vanStockPieces = 0,
                    lastPing = if (isSyncLive) "Cloud Live" else "Standby (Local)"
                )
            }

        val staffNodes = activeDirectory
            .filter { it.role == UserRole.STAFF }
            .mapIndexed { idx, staffUser ->
                val staffOrders = todayOrders.filter { it.staffId == staffUser.id }
                val collected = staffOrders.sumOf { it.cashReceived }
                val pendingBalance = staffOrders.sumOf { (it.totalAmount - it.cashReceived).coerceAtLeast(0.0) }
                val traysInVan = vanInventories.filter { it.staffId == staffUser.id }.sumOf { it.trayStock }
                val piecesInVan = vanInventories.filter { it.staffId == staffUser.id }.sumOf { it.pieceStock }
                val latestOrderTime = staffOrders.maxOfOrNull { it.createdAt }
                val coord = routeCoords[idx % routeCoords.size]
                val statusLabel = when {
                    staffOrders.isNotEmpty() -> "DELIVERING"
                    traysInVan > 0 || piecesInVan > 0 -> "DISPATCHED"
                    else -> "STANDBY"
                }
                val statusColor = when (statusLabel) {
                    "DELIVERING" -> ForestGreen
                    "DISPATCHED" -> AlertAmber
                    else -> SecondaryMuted
                }
                val pingLabel = when {
                    latestOrderTime != null && isSyncLive -> "Live • ${timeFmt.format(Date(latestOrderTime))}"
                    latestOrderTime != null -> "Last order ${timeFmt.format(Date(latestOrderTime))}"
                    isSyncLive -> "Cloud Live"
                    else -> "Standby (Local)"
                }

                DeviceTelemetry(
                    deviceId = staffUser.deviceId.ifBlank { "VJ-LINE-0${idx + 1}" },
                    deviceLabel = staffUser.route.substringBefore(":").trim().ifBlank { "Line ${idx + 1}" } + " Van",
                    operatorName = staffUser.name,
                    roleType = "DELIVERY_VEHICLE",
                    locationName = staffUser.route,
                    latitude = coord.first,
                    longitude = coord.second,
                    status = statusLabel,
                    statusColor = statusColor,
                    cashCollected = collected,
                    pendingCash = pendingBalance,
                    vanStockTrays = traysInVan,
                    vanStockPieces = piecesInVan,
                    lastPing = pingLabel
                )
            }

        adminNodes + staffNodes
    }

    val totalPendingCash = devices.filter { it.roleType == "DELIVERY_VEHICLE" }.sumOf { it.pendingCash }
    val totalCollectedDeliveryCash = devices.filter { it.roleType == "DELIVERY_VEHICLE" }.sumOf { it.cashCollected }
    val overallCollectionTarget = totalCollectedDeliveryCash + totalPendingCash

    val todaySalesTotal = todayOrders.sumOf { it.totalAmount }

    PullToRefreshBox(
        isRefreshing = isDashboardRefreshing,
        onRefresh = {
            AppSoundEffectManager.playClick()
            databaseStatusViewModel.refreshConnections()
            viewModel.refreshAdminDashboard {
                refreshEpoch++
            }
        },
        state = pullToRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullToRefreshState,
                isRefreshing = isDashboardRefreshing,
                containerColor = MaterialTheme.colorScheme.surface,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("admin_dashboard_pull_to_refresh")
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Calm Apple HIG Greeting Header + Horizontal KPI Summary Cards
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Overview · Today",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = SecondaryMuted
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = rememberDynamicGreeting(),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk,
                            letterSpacing = (-0.4).sp
                        )
                        Text(
                            text = "${activeAdmin?.name ?: currentUser.name} · 4 Delivery Lines",
                            fontSize = 12.5.sp,
                            color = SecondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AppleStatusPill(
                        text = when {
                            isSyncLive && liveSnapshotStatus.ordersLive && liveSnapshotStatus.productsLive -> "Live Snapshot"
                            else -> dashboardSyncUi.pillLabel
                        },
                        containerColor = if (isSyncLive) SoftSage else AlertAmberBg,
                        contentColor = if (isSyncLive) ForestGreen else AlertAmber,
                        icon = if (isSyncLive) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync
                    )
                }

                // Responsive 3-KPI Strip: 3-column on >= 360.dp, 2+1 stacked wrap on narrow screens (< 360.dp)
                ResponsiveThreeItemStrip(
                    spacing = 10.dp,
                    first = { cardModifier ->
                        AppleCard(
                            modifier = cardModifier,
                            contentPadding = 12.dp
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.TrendingUp,
                                badgeSize = 32.dp,
                                iconSize = 17.dp,
                                cornerRadius = 9.dp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Today's Sales",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%,.0f", todaySalesTotal)}",
                                style = KpiNumberMediumStyle.copy(fontSize = 20.sp, lineHeight = 25.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    second = { cardModifier ->
                        AppleCard(
                            modifier = cardModifier,
                            contentPadding = 12.dp
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.Payments,
                                badgeSize = 32.dp,
                                iconSize = 17.dp,
                                cornerRadius = 9.dp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Cash Collected",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%,.0f", totalCashToday)}",
                                style = KpiNumberMediumStyle.copy(fontSize = 20.sp, lineHeight = 25.sp),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    third = { cardModifier ->
                        AppleCard(
                            modifier = cardModifier,
                            contentPadding = 12.dp
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.AccountBalanceWallet,
                                containerColor = if (totalPendingCash > 0) AlertAmberBg else SoftSage,
                                iconTint = if (totalPendingCash > 0) AlertAmber else MaterialTheme.colorScheme.primary,
                                badgeSize = 32.dp,
                                iconSize = 17.dp,
                                cornerRadius = 9.dp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Pending",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%,.0f", totalPendingCash)}",
                                style = KpiNumberMediumStyle.copy(fontSize = 20.sp, lineHeight = 25.sp),
                                color = if (totalPendingCash > 0) AlertAmber else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        }

        // 1A. Daily / Weekly / Monthly / All-Time Sales & Profit Analytics
        item(key = "admin_sales_analytics") {
            AdminSalesAnalyticsSection(
                orders = orders,
                orderItems = orderItems,
                products = products,
                users = allUsers
            )
        }

        // 1B. Owner Profit & Risk Alert Center (Margins, Pending Cash Handovers, Silent Shops, Backup Freshness)
        item {
            OwnerProfitRiskAlertCenterCard(
                snapshot = profitRiskSnapshot,
                onFixPrice = { onNavigateToInventory() },
                onVerifyCashHandover = { closingId ->
                    val target = closings.firstOrNull { it.id == closingId }
                    if (target != null && target.handoverStatus.equals("PENDING_ADMIN_HANDOVER", ignoreCase = true)) {
                        closingPendingAdminPin = target
                        handoverPinInput = ""
                        handoverVerifyNotes = ""
                        handoverPinError = null
                    } else {
                        onNavigateToCashClosingSummary()
                    }
                },
                onSyncAndBackup = { onNavigateToSyncHealth() },
                onWhatsAppSilentShop = { shopName, phone ->
                    val msg = "வணக்கம்! 🙏 VJ Agency Arokya Dairy. We noticed $shopName hasn't placed a milk/curd order in the last 3 days. Reply with tomorrow's crate requirement or call ${WhatsAppHelper.BUSINESS_WHATSAPP_DISPLAY}."
                    WhatsAppHelper.openRetailerChat(context, phone, msg)
                }
            )
        }

        // 1C. 4-Line Performance Scorecard (7-Day Volume, Revenue, Cash %, Silent Shops -> 1-Tap Chart Drill-Down)
        item {
            FourLinePerformanceScorecardCard(
                scorecards = profitRiskSnapshot.routeScorecards,
                onInspectLineDailySales = { routeKey ->
                    onNavigateToDailySales(routeKey)
                }
            )
        }

        // 2. PRIMARY EXECUTIVE ACTIONS: DISPATCH STOCK & FLEET MONITOR
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Warehouse & Fleet Actions",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = PrimaryInk
                )
                Text(
                    text = "Dispatch vans, manage prices, and monitor routes",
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
                            AppSoundEffectManager.playClick()
                            onNavigateToVanDispatch()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("action_dispatch_stock")
                    ) {
                        Icon(Icons.Outlined.LocalShipping, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dispatch Stock", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToFleetMonitor()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = SoftSage, contentColor = ForestGreen),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("action_fleet_monitor")
                    ) {
                        Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Fleet Monitor", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToInward()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_action_inward")
                    ) {
                        Text("Supplier Inward Purchases", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToReports()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_action_reports")
                    ) {
                        Text("Reports & Profit", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToInventory()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_action_inventory")
                    ) {
                        Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Inventory & Rates", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToStaffManagement()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("quick_action_staff_mgmt")
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Staff Credentials", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onNavigateToCashClosingSummary()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("quick_action_cash_closing_summary")
                ) {
                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Daily Cash Closing Summary (Firestore)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen, textAlign = TextAlign.Center)
                }
            }
        }

        // 2A. ENTERPRISE HARDENING & ZERO DATA LOSS CONSOLE
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enterprise_hardening_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        AppleIconBadge(icon = Icons.Outlined.Security)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Security & Cloud Backups",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "SQLite WAL · Firestore · Sheets · Drive",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                    AppleStatusPill(
                        text = "Hardened",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Keystore", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = SecondaryMuted)
                            Text(
                                text = deviceSecurityStatus.boundDeviceId,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("RSA-2048", fontSize = 10.sp, color = ForestGreen, fontWeight = FontWeight.Medium)
                        }
                    }

                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("SQLite WAL", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = SecondaryMuted)
                            Text("Atomic WAL", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            Text("SYNC=NORMAL", fontSize = 10.sp, color = ForestGreen, fontWeight = FontWeight.Medium)
                        }
                    }

                    val pendingCount = outboxEvents.count { it.status == "PENDING" || it.status == "RETRY" }
                    val syncedCount = outboxEvents.count { it.status == "SYNCED" }
                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Outbox", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = SecondaryMuted)
                            Text(
                                text = "$pendingCount Pending",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (pendingCount > 0) AlertAmber else ForestGreen
                            )
                            Text("$syncedCount Synced", fontSize = 10.sp, color = SecondaryMuted)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val driveLinked = viewModel.googleDriveState.value !is com.example.data.drive.GoogleDriveBackupState.NeedsSetup
                    Button(
                        onClick = {
                            AppSoundEffectManager.playActionSuccess()
                            if (driveLinked) {
                                viewModel.backupToGoogleDriveNow()
                            } else {
                                onConnectGoogleSheets()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_google_drive")
                    ) {
                        Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (driveLinked) "Backup to Drive" else "Sheet Webhook Setup",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showGoogleDriveDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(0.8f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_drive_folder_link")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Archive", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showCashRoutePdfDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(12.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_admin_export_cash_route_pdf")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Daily Cash Closing & Route Summary (PDF)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        activeUniversalReportPayload = ReportGeneratorEngine.buildOrdersReportPayload(orders, effectiveAdmin)
                        showUniversalExportDialog = true
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_master_sales_pdf_excel")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Download Master Sales Report (PDF / Excel)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val collections = viewModel.cashCollections.value
                            activeUniversalReportPayload = ReportGeneratorEngine.buildCollectionsReportPayload(collections, effectiveAdmin)
                            showUniversalExportDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_cash_collections_pdf_excel")
                    ) {
                        Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(15.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cash Report", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            activeUniversalReportPayload = ReportGeneratorEngine.buildProductCatalogReportPayload(products, effectiveAdmin)
                            showUniversalExportDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_pricing_master_pdf_excel")
                    ) {
                        Icon(Icons.Outlined.Sell, contentDescription = null, modifier = Modifier.size(15.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Price Master", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onNavigateToSyncHealth()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_configure_cloud_backend")
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(15.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Health", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }

                    Button(
                        onClick = {
                            AppSoundEffectManager.playActionSuccess()
                            viewModel.triggerCloudSync()
                            viewModel.triggerRealtimePoll()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AlertAmberBg, contentColor = AlertAmber),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_sync_all_devices")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync All Devices", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = WarmOffWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Storage: SQLite WAL · Firestore Live · Google Sheets · Google Drive Auto-Backup",
                            fontSize = 10.5.sp,
                            color = SecondaryMuted,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 2A-0. Live Multi-Device Sync Health Card
        item {
            AppleCard(
                onClick = { onNavigateToSyncHealth() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_sync_health_card"),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        AppleIconBadge(icon = Icons.Outlined.CloudSync)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Multi-Device Live Sync",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = PrimaryInk
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isSyncLive) ForestGreen else AlertAmber)
                                )
                            }
                            Text(
                                text = "Firestore Live + Google Sheets + Drive",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { onNavigateToSyncHealth() },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_admin_view_sync_health")
                    ) {
                        Text("View Health", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 2A. Live Cloud & Google Sheets Status Card
        item {
            DualPrimaryStatusDashboardCard(
                state = dbClusterStatus,
                onRefresh = {
                    databaseStatusViewModel.refreshConnections()
                    viewModel.triggerCloudSync()
                    if (viewModel.googleSheetsWorkbook.value != null) {
                        viewModel.syncOrdersWithGoogleSheetNow()
                    }
                },
                onOpenDiagnostics = { showDualPrimaryDialog = true },
                onOpenSyncHealth = onNavigateToSyncHealth
            )
        }

        // 2B. Dedicated Real-Time Live Orders Component
        item {
            LiveOrdersComponent(
                viewModel = viewModel,
                onNavigateToInventory = onNavigateToInventory,
                onNavigateToLiveOrdersScreen = onNavigateToLiveOrders,
                onConnectGoogleSheets = onConnectGoogleSheets
            )
        }

        // 3. Real-Time Crate & Unit Stock Flow Visualizer (Order Deductions + Supplier Inward Additions)
        item {
            val stockCategories = remember(roomCategories, products) {
                (listOf("All") + roomCategories.map { it.name } + products.flatMap { it.categoryList }).distinct()
            }
            RealTimeStockVisualizerCard(
                snapshot = stockFlowSnapshot,
                categories = stockCategories,
                selectedCategory = selectedStockCategory,
                onSelectCategory = { cat ->
                    AppSoundEffectManager.playClick()
                    selectedStockCategory = cat
                },
                onManageCategories = {
                    AppSoundEffectManager.playClick()
                    showCategoryManagerDialog = true
                },
                onNavigateToInward = {
                    AppSoundEffectManager.playClick()
                    onNavigateToInward()
                },
                onNavigateToInventory = {
                    AppSoundEffectManager.playClick()
                    onNavigateToInventory()
                }
            )
        }

        // 4. Pending Cash Collections from all 4 Connected Devices
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        AppleIconBadge(
                            icon = Icons.Outlined.Payments,
                            containerColor = AlertAmberBg,
                            iconTint = AlertAmber
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "Pending Cash Collections",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                    }
                    Text(
                        "₹${String.format(Locale.US, "%,.0f", totalPendingCash)}",
                        style = TabularAmountStyle,
                        color = if (totalPendingCash > 0) AlertAmber else ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                devices.filter { it.roleType == "DELIVERY_VEHICLE" }.forEach { dev ->
                    val devTotal = dev.cashCollected + dev.pendingCash
                    val percent = if (devTotal > 0) ((dev.cashCollected / devTotal) * 100).toInt() else 0
                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${dev.operatorName} · ${dev.deviceId}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = PrimaryInk
                                    )
                                    Text(dev.deviceLabel, fontSize = 11.sp, color = SecondaryMuted)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "₹${String.format(Locale.US, "%,.0f", dev.cashCollected)}",
                                        style = TabularAmountStyle,
                                        fontSize = 13.sp,
                                        color = ForestGreen
                                    )
                                    Text(
                                        "Pending ₹${String.format(Locale.US, "%,.0f", dev.pendingCash)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (dev.pendingCash > 0) AlertAmber else SecondaryMuted
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { (percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = ForestGreen,
                                trackColor = SegmentedTrack,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "$percent% realized today · Van stock: ${dev.vanStockTrays}T / ${dev.vanStockPieces}P",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                }
            }
        }

        // 5. Real-Time Fleet Locations (All 4 Connected Devices)
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppleIconBadge(icon = Icons.Outlined.LocationOn)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "Real-Time Fleet Locations",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                    }
                    AppleStatusPill(
                        text = "Live Radar",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                devices.forEach { dev ->
                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                AppSoundEffectManager.playClick()
                                com.example.util.GoogleMapsLinkParser.launchGoogleMapsIntent(
                                    context = context,
                                    primaryUriString = com.example.util.GoogleMapsLinkParser.buildGoogleMapsPinUri(
                                        lat = dev.latitude,
                                        lng = dev.longitude,
                                        label = dev.operatorName
                                    ),
                                    fallbackBrowserUrl = com.example.util.GoogleMapsLinkParser.buildGoogleMapsBrowserUrl(
                                        lat = dev.latitude,
                                        lng = dev.longitude
                                    )
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                AppleIconBadge(
                                    icon = if (dev.roleType == "ADMIN_CONSOLE") Icons.Outlined.Security else Icons.Outlined.DirectionsCar,
                                    containerColor = SoftSage,
                                    iconTint = ForestGreen,
                                    badgeSize = 36.dp,
                                    iconSize = 18.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        "${dev.operatorName} [${dev.deviceId}]",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = PrimaryInk
                                    )
                                    Text(
                                        dev.locationName,
                                        fontSize = 11.sp,
                                        color = SecondaryMuted
                                    )
                                    Text(
                                        "Coords: ${String.format(Locale.US, "%.4f", dev.latitude)}°N, ${String.format(Locale.US, "%.4f", dev.longitude)}°E · ${dev.lastPing}",
                                        fontSize = 10.sp,
                                        color = SecondaryMuted
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Surface(
                                    color = SoftSage,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        dev.status,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ForestGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Icon(
                                    Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = "View in Maps",
                                    tint = SecondaryMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }

    // Inbound Invoice Inspector Dialog
    inspectedInvoice?.let { ord ->
        val shopRoute = shops.find { it.id == ord.shopId }?.route ?: "Assigned Beat"
        val invoiceDateFormatter = remember { SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.getDefault()) }
        val orderTime = invoiceDateFormatter.format(Date(ord.createdAt))
        AlertDialog(
            onDismissRequest = { inspectedInvoice = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.ReceiptLong)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        "Arokya Delivery Invoice",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = PrimaryInk
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("INVOICE: ${ord.id}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = ForestGreen)
                            Text("Date & Time: $orderTime", fontSize = 11.sp, color = SecondaryMuted)
                            Text("Retailer: ${ord.shopName} ($shopRoute)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = PrimaryInk)
                            Text("Delivered By: ${ord.staffName} (${ord.staffId})", fontSize = 11.sp, color = SecondaryMuted)
                        }
                    }

                    Surface(
                        color = SoftSage,
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Bill Amount:", fontSize = 12.sp, color = PrimaryInk)
                                Text("₹${String.format(Locale.US, "%.2f", ord.totalAmount)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = PrimaryInk)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Cash Collected:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                Text("₹${String.format(Locale.US, "%.2f", ord.cashReceived)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ForestGreen)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Outstanding Balance:", fontSize = 11.sp, color = SecondaryMuted)
                                Text("₹0.00 (Cash Only Policy)", fontWeight = FontWeight.Medium, fontSize = 11.sp, color = SecondaryMuted)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Retailer Margin Provided:", fontSize = 11.sp, color = SecondaryMuted)
                                Text("₹${String.format(Locale.US, "%.2f", ord.totalRetailerMargin)}", fontSize = 11.sp, color = ForestGreen)
                            }
                        }
                    }

                    Text("Status: ${ord.status} · Delivery: ${ord.deliveryStatus}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    Text("Cloud & Sheet Idempotency: ${ord.idempotencyKey.take(16)}...", fontSize = 9.5.sp, color = SecondaryMuted)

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
                                inspectedInvoice = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_admin_invoice_mark_dispatched")
                        ) {
                            Text("Mark Dispatched", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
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
                                inspectedInvoice = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_admin_invoice_mark_delivered")
                        ) {
                            Text("Delivered & Paid", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        inspectedInvoice = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    // Google Drive Cloud Backup & Archive Dialog
    if (showGoogleDriveDialog) {
        var driveUrlInput by remember { mutableStateOf(GoogleDriveExportManager.getGoogleDriveFolderUrl(context)) }
        var saveFeedback by remember { mutableStateOf(false) }
        val driveState by viewModel.googleDriveState.collectAsStateWithLifecycle()

        AlertDialog(
            onDismissRequest = { showGoogleDriveDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Inventory2)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Google Drive Cloud Archive", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Back up all Orders, Stock, Cash & Suppliers directly to your 'VJ Agency Backups' Google Drive folder.",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            AppSoundEffectManager.playActionSuccess()
                            if (driveState is com.example.data.drive.GoogleDriveBackupState.NeedsSetup) {
                                showGoogleDriveDialog = false
                                onConnectGoogleSheets()
                            } else {
                                viewModel.backupToGoogleDriveNow()
                                showGoogleDriveDialog = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dialog_cloud_backup_now_btn")
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (driveState is com.example.data.drive.GoogleDriveBackupState.NeedsSetup) {
                                "Open Sheet Webhook Settings"
                            } else {
                                "Upload Full JSON + CSV Backup Now"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = driveUrlInput,
                        onValueChange = {
                            driveUrlInput = it
                            saveFeedback = false
                        },
                        label = { Text("Google Drive Folder URL") },
                        placeholder = { Text("https://drive.google.com/drive/folders/...", color = SecondaryMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("input_google_drive_url")
                    )

                    if (saveFeedback) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Saved! You can open this destination anytime.", fontSize = 11.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                GoogleDriveExportManager.saveGoogleDriveFolderUrl(context, driveUrlInput)
                                saveFeedback = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Save Link", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (driveUrlInput.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    GoogleDriveExportManager.saveGoogleDriveFolderUrl(context, driveUrlInput)
                                    GoogleDriveExportManager.openGoogleDriveFolder(context)
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Open Folder", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playActionSuccess()
                            GoogleDriveExportManager.createGoogleDriveShareIntent(context, orders)?.let {
                                context.startActivity(it)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dialog_export_to_drive_btn")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Orders CSV via Android Sheet", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGoogleDriveDialog = false }) {
                    Text("Close", color = ForestGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (showDualPrimaryDialog) {
        DualPrimaryDiagnosticsDialog(
            isOpen = showDualPrimaryDialog,
            clusterState = dbClusterStatus,
            onSyncNow = {
                viewModel.triggerCloudSync()
                "Cloud & Google Sheets sync triggered"
            },
            onDismiss = { showDualPrimaryDialog = false }
        )
    }

    // Daily Morning Price Checkup Pop-up Notification Dialog (Once a day on Admin page)
    if (showDailyPriceCheckupDialog) {
        AlertDialog(
            onDismissRequest = {
                showDailyPriceCheckupDialog = false
            },
            containerColor = CardSurface,
            shape = RoundedCornerShape(16.dp),
            icon = {
                AppleIconBadge(icon = Icons.Outlined.Inventory2, badgeSize = 48.dp, iconSize = 24.dp)
            },
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Daily Morning Price Checkup",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = PrimaryInk,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Date: $todayStr · All 4 Delivery Beats",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${rememberDynamicGreeting().removeSuffix(".")}, Admin! Arokya product purchase and retailer prices must be verified or updated before today's delivery lines begin.",
                        fontSize = 13.sp,
                        color = PrimaryInk
                    )
                    Surface(
                        color = SoftSage,
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Instant Multi-Device Sync Active",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                            Text(
                                text = "Any rate you adjust in the Pricing Grid immediately broadcasts live to all 4 employee delivery terminals.",
                                fontSize = 10.5.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                    Text(
                        text = "Would you like to verify or edit today's product pricing grid now?",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = PrimaryInk
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        sharedPrefs.edit().putString("vj_daily_price_check_last_date", todayStr).apply()
                        showDailyPriceCheckupDialog = false
                        onNavigateToInventory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("verify_and_edit_prices_btn")
                ) {
                    Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verify & Edit Today's Prices", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        sharedPrefs.edit().putString("vj_daily_price_check_last_date", todayStr).apply()
                        showDailyPriceCheckupDialog = false
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("prices_verified_today_btn")
                ) {
                    Text("Prices Verified for Today", fontSize = 12.sp, color = SecondaryMuted)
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

    closingPendingAdminPin?.let { pending ->
        AlertDialog(
            onDismissRequest = { closingPendingAdminPin = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Verify Cash Handover (${pending.staffName})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${pending.dateStr} • Counted ₹${pending.actualCountedCash.toInt()} • Variance ₹${pending.variance.toInt()}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    if (pending.notes.isNotBlank()) {
                        Text(
                            text = "Staff Note: ${pending.notes}",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                    OutlinedTextField(
                        value = handoverPinInput,
                        onValueChange = {
                            handoverPinInput = it.filter { ch -> ch.isDigit() }
                            handoverPinError = null
                        },
                        label = { Text("Enter Admin PIN *") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_dashboard_handover_pin_input")
                    )
                    OutlinedTextField(
                        value = handoverVerifyNotes,
                        onValueChange = { handoverVerifyNotes = it },
                        label = { Text("Admin Remarks (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    handoverPinError?.let { err ->
                        Text(text = err, color = CrimsonError, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.verifyDailyClosingHandoverWithPin(
                            closingId = pending.id,
                            enteredAdminPin = handoverPinInput,
                            adminNotes = handoverVerifyNotes
                        ) { ok, err ->
                            if (ok) {
                                closingPendingAdminPin = null
                            } else {
                                handoverPinError = err ?: "Invalid Admin PIN"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_dashboard_confirm_handover_pin_btn")
                ) {
                    Text("Verify & Lock", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { closingPendingAdminPin = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    val universalPayload = activeUniversalReportPayload
    if (showUniversalExportDialog && universalPayload != null) {
        ReportExportDialog(
            payload = universalPayload,
            currentUser = effectiveAdmin,
            onDismiss = {
                showUniversalExportDialog = false
                activeUniversalReportPayload = null
            }
        )
    }

    if (showCashRoutePdfDialog) {
        CashAndRoutePdfExportDialog(
            viewModel = viewModel,
            initialScope = CashAndRouteReportScope.TODAY,
            initialRouteFilter = "All Lines",
            onDismiss = { showCashRoutePdfDialog = false }
        )
    }
}
