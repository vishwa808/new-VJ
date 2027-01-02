package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.heightIn
import com.example.data.firestore.BackgroundOutboxSyncWorker
import com.example.data.model.OrderEntity
import com.example.data.model.UserRole
import com.example.data.service.CloudHeartbeatPeriodicWorker
import com.example.data.service.CloudHeartbeatRegistry
import com.example.data.service.CloudHeartbeatService
import com.example.data.service.CloudServiceProbeStatus
import com.example.data.service.LiveSyncForegroundService
import com.example.data.service.LiveSyncHealthStatus
import com.example.data.service.LiveSyncStatusRegistry
import com.example.data.service.LiveSyncTelemetryState
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.SheetsAuthResult
import com.example.ui.AgencyViewModel
import com.example.ui.UiMessage
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.example.ui.components.RequestReplacementDialog
import androidx.credentials.CredentialManager
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.components.AgencyTabletNavigationRail
import com.example.ui.components.AppleSubScreenHeader
import com.example.ui.components.CompactTopBarSyncDot
import com.example.ui.components.DailyCashClosingSummaryView
import com.example.ui.components.LiveInboundEmployeeOrderBanner
import com.example.ui.components.LiveStockAlertBanner
import com.example.ui.components.OtaUpdateDialog
import com.example.ui.components.StockAlertDialog
import com.example.ui.components.SyncStatusModalSheet
import com.example.ui.components.ThemeModeSegmentedControl
import com.example.ui.components.TopBarThemeToggleAction
import com.example.ui.components.resolveHeaderRedundancyStatuses
import com.example.data.update.OtaUpdateUiState
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.util.AdaptiveLayoutSpec
import com.example.util.GoogleSignInHelper
import com.example.util.LocalAdaptiveLayoutSpec
import com.example.ui.navigation.AppRoute
import com.example.ui.navigation.AuthenticationManager
import com.example.ui.navigation.RouteAccessResult
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AdminFleetLiveMonitorScreen
import com.example.ui.screens.AdminHubScreen
import com.example.ui.screens.AdminInventoryScreen
import com.example.ui.screens.AdminStaffManagementScreen
import com.example.ui.screens.AdminVanDispatchScreen
import com.example.ui.screens.CashCollectionScreen
import com.example.ui.screens.CompletedOrderHistoryScreen
import com.example.ui.screens.CustomerOrdersScreen
import com.example.ui.screens.DailyClosingScreen
import com.example.ui.screens.DailySalesDashboardScreen
import com.example.ui.screens.InwardPurchaseScreen
import com.example.ui.screens.LiveOrdersScreen
import com.example.ui.screens.OrderManagementScreen
import com.example.ui.screens.ProductCatalogScreen
import com.example.ui.screens.RetailerEnquiryScreen
import com.example.ui.screens.RoleSelectionScreen
import com.example.ui.screens.ShopLocationAndTravelTrackerScreen
import com.example.ui.screens.ShopManagementScreen
import com.example.ui.screens.StaffProfileScreen
import com.example.ui.screens.SyncHealthScreen
import com.example.util.AppSoundEffectManager
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.VJAgencyTheme
import com.example.ui.theme.WarmOffWhite
import com.example.ui.theme.agencyColors

import com.example.util.configureAppCheck

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        AppSoundEffectManager.initialize(this)
        ThemePreferenceManager.initialize(this)
        setContent {
            val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()
            VJAgencyTheme(themeMode = currentThemeMode) {
                AgencyApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgencyApp(
    viewModel: AgencyViewModel = viewModel(),
    databaseStatusViewModel: DatabaseStatusViewModel = viewModel()
) {
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val activeStaffSession by viewModel.activeStaffSession.collectAsStateWithLifecycle()
    val outboxEvents by viewModel.outboxEvents.collectAsStateWithLifecycle()
    val syncInProgress by viewModel.syncInProgress.collectAsStateWithLifecycle()
    val isSheetSyncing by viewModel.isSheetSyncing.collectAsStateWithLifecycle()
    val dbClusterStatus by databaseStatusViewModel.uiState.collectAsStateWithLifecycle()
    val isFirestoreConnected by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()
    val firestorePingLatency by viewModel.firestorePingLatency.collectAsStateWithLifecycle()
    val googleSheetsState by viewModel.googleSheetsState.collectAsStateWithLifecycle()
    val googleDriveState by viewModel.googleDriveState.collectAsStateWithLifecycle()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val stockAlertState by viewModel.stockAlertState.collectAsStateWithLifecycle()
    val cashClosingSummaryState by viewModel.cashClosingSummaryState.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val cloudSyncHealth by viewModel.cloudSyncHealth.collectAsStateWithLifecycle()
    val isCloudSignInInProgress by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
    val newInboundOrderAlert by viewModel.newInboundOrderAlert.collectAsStateWithLifecycle()
    val adminLiveOrderAlertState by viewModel.adminLiveOrderAlertState.collectAsStateWithLifecycle()
    val otaUpdateUiState by viewModel.otaUpdateUiState.collectAsStateWithLifecycle()
    val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val onThemeModeSelected: (ThemeMode) -> Unit = remember(context) {
        { mode -> ThemePreferenceManager.setThemeMode(context, mode) }
    }
    val coroutineScope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val workspaceConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val authRes = GoogleSheetsOAuthHelper.extractSheetsTokenFromActivityResult(context, activityResult.data)
        when (authRes) {
            is SheetsAuthResult.Authorized -> {
                val email = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                viewModel.connectGoogleSheetsWithToken(authRes.accessToken, email)
            }
            is SheetsAuthResult.Error -> {
                viewModel.reportSheetsAuthError(authRes.message)
                viewModel.showCloudAuthNotice(authRes.message, isError = true)
            }
            else -> Unit
        }
    }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val authRes = GoogleSheetsOAuthHelper.extractDriveTokenFromActivityResult(context, activityResult.data)
        when (authRes) {
            is SheetsAuthResult.Authorized -> {
                val email = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                viewModel.connectGoogleDriveWithToken(authRes.accessToken, email)
            }
            is SheetsAuthResult.Error -> {
                viewModel.reportDriveAuthError(authRes.message)
                viewModel.showCloudAuthNotice(authRes.message, isError = true)
            }
            else -> Unit
        }
    }

    fun launchGoogleCloudSignIn() {
        viewModel.setCloudSignInInProgress(true)
        viewModel.setGooglePickerActive(true)
        GoogleSignInHelper.onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                viewModel.setGooglePickerActive(false)
                viewModel.onFirebaseCloudAuthenticated(showFeedback = true)
                databaseStatusViewModel.refreshConnections()
            },
            onAuthError = { errMsg ->
                viewModel.setGooglePickerActive(false)
                viewModel.setCloudSignInInProgress(false)
                viewModel.showCloudAuthNotice(errMsg, isError = !errMsg.contains("cancelled", ignoreCase = true))
            },
            onAuthCancelled = {
                viewModel.setGooglePickerActive(false)
                viewModel.setCloudSignInInProgress(false)
            },
            scope = coroutineScope
        )
    }

    fun switchGoogleCloudAccount() {
        viewModel.setCloudSignInInProgress(true)
        GoogleSignInHelper.signOut(
            credentialManager = credentialManager,
            scope = coroutineScope,
            onSignOutComplete = {
                viewModel.refreshFirebaseCloudAuthState()
                launchGoogleCloudSignIn()
            }
        )
    }

    var navigateToSyncHealthCallback: (() -> Unit)? = null

    fun launchGoogleSheetsConnect() {
        coroutineScope.launch {
            when (val res = GoogleSheetsOAuthHelper.requestSheetsAccessToken(context)) {
                is SheetsAuthResult.Authorized -> {
                    val email = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                    viewModel.connectGoogleSheetsWithToken(res.accessToken, email)
                }
                is SheetsAuthResult.NeedsConsent -> {
                    runCatching {
                        val intentSenderReq = IntentSenderRequest.Builder(res.pendingIntent.intentSender).build()
                        workspaceConsentLauncher.launch(intentSenderReq)
                    }.onFailure {
                        val msg = "Google Sheets OAuth consent unavailable. Verify SHA-1 registration in Google Cloud Console."
                        viewModel.reportSheetsAuthError(msg)
                        viewModel.showCloudAuthNotice(msg, isError = false)
                    }
                }
                is SheetsAuthResult.Error -> {
                    viewModel.reportSheetsAuthError(res.message)
                    viewModel.showCloudAuthNotice(res.message, isError = false)
                }
            }
        }
    }

    fun launchGoogleDriveConnect() {
        coroutineScope.launch {
            when (val res = GoogleSheetsOAuthHelper.requestDriveAccessToken(context)) {
                is SheetsAuthResult.Authorized -> {
                    val email = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                    viewModel.connectGoogleDriveWithToken(res.accessToken, email)
                }
                is SheetsAuthResult.NeedsConsent -> {
                    runCatching {
                        val intentSenderReq = IntentSenderRequest.Builder(res.pendingIntent.intentSender).build()
                        driveConsentLauncher.launch(intentSenderReq)
                    }.onFailure {
                        val msg = "Google Drive OAuth consent unavailable. Verify SHA-1 registration in Google Cloud Console."
                        viewModel.reportDriveAuthError(msg)
                        viewModel.showCloudAuthNotice(msg, isError = false)
                    }
                }
                is SheetsAuthResult.Error -> {
                    viewModel.reportDriveAuthError(res.message)
                    viewModel.showCloudAuthNotice(res.message, isError = false)
                }
            }
        }
    }

    var adminBackgroundedAtMs by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        databaseStatusViewModel.refreshConnections()
        CloudHeartbeatPeriodicWorker.schedule(context)
        viewModel.refreshFirebaseCloudAuthState()
        viewModel.ensureAllCloudServersOnline(reason = "STARTUP", forcePing = true)
        CloudHeartbeatService.triggerImmediateBeat(context, reason = "STARTUP")
        viewModel.checkForAppUpdate()
    }

    // Lifecycle-managed CloudHeartbeatService + Always-Online Foreground Resume Hook + PIN-only Admin auto-lock:
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    LiveSyncForegroundService.start(context, reason = "APP_START")
                    CloudHeartbeatService.start(context, reason = "APP_START")
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (adminBackgroundedAtMs > 0L) {
                        val bgMs = System.currentTimeMillis() - adminBackgroundedAtMs
                        adminBackgroundedAtMs = 0L
                        if (com.example.ui.AdminInactivityLockEvaluator.shouldLockForBackground(
                                isPinOnlyAdmin = viewModel.isPinOnlyAdminSession(),
                                isGooglePickerActive = viewModel.isGooglePickerActive.value,
                                backgroundDurationMs = bgMs
                            )
                        ) {
                            viewModel.lockPinOnlyAdminForInactivity()
                        }
                    }
                    databaseStatusViewModel.refreshConnections()
                    LiveSyncForegroundService.start(context, reason = "RESUME")
                    CloudHeartbeatService.triggerImmediateBeat(context, reason = "RESUME")
                    viewModel.ensureAllCloudServersOnline(reason = "RESUME", forcePing = true)
                    LiveSyncForegroundService.triggerForceReconnectAndFlush(context, reason = "RESUME")
                    viewModel.onOtaHostResume()
                }
                Lifecycle.Event.ON_STOP -> {
                    if (viewModel.isPinOnlyAdminSession() && !viewModel.isGooglePickerActive.value) {
                        adminBackgroundedAtMs = System.currentTimeMillis()
                    }
                    // Only stop legacy 45s service; LiveSyncForegroundService stays running 24/7 in background
                    CloudHeartbeatService.stop(context)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            CloudHeartbeatService.stop(context)
        }
    }

    // Single unified source of truth propagating Firestore health & latency into DatabaseStatusViewModel
    LaunchedEffect(Unit) {
        kotlinx.coroutines.flow.combine(
            viewModel.cloudSyncHealth,
            viewModel.isFirestoreConnected,
            viewModel.firestorePingLatency,
            LiveSyncStatusRegistry.SyncStatusStateFlow,
            CloudHeartbeatRegistry.snapshot
        ) { health, isFsConnected, fsLatency, liveState, beatSnap ->
            val authOk = health.firebaseConfigured &&
                !health.isPlaceholderConfig &&
                health.isGoogleSignedIn &&
                health.isEmailVerified &&
                health.isRoleAuthorized
            val serviceLive = liveState.isFirebaseAuthenticated &&
                liveState.status == LiveSyncHealthStatus.LIVE_SYNCED
            val heartbeatLive = beatSnap.beatCount > 0L &&
                beatSnap.firebase.status == CloudServiceProbeStatus.ONLINE
            val unifiedConnected = authOk && (
                (health.isGenuineCloudSyncHealthy && isFsConnected) ||
                    serviceLive ||
                    heartbeatLive
                )
            val unifiedLatency = fsLatency.takeIf { it > 0L }
                ?: liveState.lastPingLatencyMs.takeIf { it > 0L }
                ?: beatSnap.firebase.latencyMs?.takeIf { it > 0L }
                ?: 0L
            unifiedConnected to unifiedLatency
        }
            .distinctUntilChanged()
            .collect { (connected, latency) ->
                databaseStatusViewModel.updateFirestoreStatus(
                    isConnected = connected,
                    latencyMs = latency
                )
            }
    }

    // Keep top status bar role-aware: Admin sees direct Workspace state, Delivery Staff sees Admin-Synced bridge
    LaunchedEffect(activeAdminSession, activeStaffSession) {
        val isAdminRole = activeAdminSession != null || activeStaffSession == null
        databaseStatusViewModel.updateSessionRole(isAdmin = isAdminRole)
    }

    LaunchedEffect(googleSheetsState) {
        databaseStatusViewModel.updateGoogleSheetsState(googleSheetsState)
    }

    LaunchedEffect(googleDriveState) {
        databaseStatusViewModel.updateGoogleDriveState(googleDriveState)
    }

    val pendingSyncCount = remember(outboxEvents) {
        outboxEvents.count { it.status == "PENDING" || it.status == "RETRY" }
    }
    val isOutboxSyncingNow = syncInProgress || isSheetSyncing
    val headerRedundancyStatuses = remember(dbClusterStatus, isOutboxSyncingNow) {
        resolveHeaderRedundancyStatuses(
            clusterState = dbClusterStatus,
            isOutboxSyncing = isOutboxSyncingNow
        )
    }

    val cartItemCount = remember(cartItems) {
        cartItems.sumOf { it.quantity }
    }

    // Active route & selected tab state hoisted cleanly with rememberSaveable so background sync
    // heartbeats or configuration changes never reset or flicker the active tab.
    var selectedRoutePath by rememberSaveable { mutableStateOf(AppRoute.StaffLogin.path) }
    val currentRoute = remember(selectedRoutePath) { AppRoute.fromPath(selectedRoutePath) }
    var lastWorkspaceIsAdmin by rememberSaveable { mutableStateOf(false) }

    // Saved redirect targets for post-login seamless recovery
    var pendingAdminRedirectRoute by remember { mutableStateOf<AppRoute?>(null) }
    var pendingStaffRedirectRoute by remember { mutableStateOf<AppRoute?>(null) }

    var activeReplacementOrder by remember { mutableStateOf<OrderEntity?>(null) }
    var showStockAlertDialog by remember { mutableStateOf(false) }
    var showSyncStatusSheet by remember { mutableStateOf(false) }
    var showAdminProfileDialog by remember { mutableStateOf(false) }
    var dailySalesRouteFilter by rememberSaveable { mutableStateOf("All Lines") }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(activeAdminSession?.id, selectedRoutePath) {
        if (viewModel.isPinOnlyAdminSession()) {
            val idleStartMs = System.currentTimeMillis()
            while (viewModel.isPinOnlyAdminSession()) {
                kotlinx.coroutines.delay(30_000L)
                val idleMs = System.currentTimeMillis() - idleStartMs
                if (com.example.ui.AdminInactivityLockEvaluator.shouldLockForIdle(
                        isPinOnlyAdmin = viewModel.isPinOnlyAdminSession(),
                        isGooglePickerActive = viewModel.isGooglePickerActive.value,
                        idleDurationMs = idleMs
                    )
                ) {
                    viewModel.lockPinOnlyAdminForInactivity()
                    selectedRoutePath = AppRoute.AdminLogin.path
                    break
                }
            }
        }
    }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            when (msg) {
                is UiMessage.Success -> snackbarHostState.showSnackbar("✅ " + msg.message)
                is UiMessage.Error -> snackbarHostState.showSnackbar("❌ " + msg.message)
                is UiMessage.Info -> snackbarHostState.showSnackbar("ℹ️ " + msg.message)
            }
            viewModel.clearUiMessage()
        }
    }

    val authManager = viewModel.authenticationManager

    // Core Navigation Dispatcher with Route Protection via AuthenticationManager:
    // Intercepts access to /admin and /staff routes.
    // Unauthorized access to /admin routes redirects to /login/admin.
    // Unauthorized access to /staff routes redirects to /login/user.
    fun navigateTo(targetRoute: AppRoute) {
        AppSoundEffectManager.playClick()
        when (val accessResult = authManager.interceptRoute(targetRoute)) {
            is RouteAccessResult.Allowed -> {
                if (accessResult.route.path.startsWith("/admin")) {
                    lastWorkspaceIsAdmin = true
                } else if (accessResult.route.path.startsWith("/staff")) {
                    lastWorkspaceIsAdmin = false
                }
                selectedRoutePath = accessResult.route.path
            }
            is RouteAccessResult.Redirect -> {
                if (accessResult.redirectTo == AppRoute.AdminLogin) {
                    pendingAdminRedirectRoute = targetRoute
                    viewModel.showSecurityAlert(accessResult.reason)
                    selectedRoutePath = AppRoute.AdminLogin.path
                } else if (accessResult.redirectTo == AppRoute.StaffLogin) {
                    pendingStaffRedirectRoute = targetRoute
                    viewModel.showSecurityAlert(accessResult.reason)
                    selectedRoutePath = AppRoute.StaffLogin.path
                }
            }
        }
    }
    navigateToSyncHealthCallback = { navigateTo(AppRoute.SyncHealth) }

    // Firebase Authentication Role Observer: conditionally navigates Admin users to
    // AdminDashboard and Delivery Employees to StaffOrders when role resolution completes.
    LaunchedEffect(
        firebaseAuthRoleState.role,
        firebaseAuthRoleState.uid,
        activeAdminSession,
        activeStaffSession
    ) {
        val target = FirebaseAuthRoleResolver.resolveConditionalRouteForRole(
            currentRoute = currentRoute,
            authRoleState = firebaseAuthRoleState,
            activeAdminSession = activeAdminSession,
            activeStaffSession = activeStaffSession
        )
        if (target != null && target != currentRoute) {
            navigateTo(target)
        }
    }

    // Reactive Route Guard: Protects active screen against session expiration or logout
    LaunchedEffect(currentRoute, activeAdminSession, activeStaffSession) {
        when (val guardCheck = authManager.interceptRoute(currentRoute)) {
            is RouteAccessResult.Allowed -> {
                if (guardCheck.route.path.startsWith("/admin")) {
                    lastWorkspaceIsAdmin = true
                } else if (guardCheck.route.path.startsWith("/staff")) {
                    lastWorkspaceIsAdmin = false
                }
            }
            is RouteAccessResult.Redirect -> {
                if (guardCheck.redirectTo == AppRoute.AdminLogin) {
                    pendingAdminRedirectRoute = currentRoute
                    viewModel.showSecurityAlert(guardCheck.reason)
                    selectedRoutePath = AppRoute.AdminLogin.path
                } else if (guardCheck.redirectTo == AppRoute.StaffLogin) {
                    pendingStaffRedirectRoute = currentRoute
                    viewModel.showSecurityAlert(guardCheck.reason)
                    selectedRoutePath = AppRoute.StaffLogin.path
                }
            }
        }
    }

    // BackHandler: Keep Admin and Employee workspaces strictly isolated on Back navigation
    BackHandler(
        enabled = currentRoute != AppRoute.StaffLogin &&
            currentRoute != AppRoute.AdminLogin &&
            currentRoute != AppRoute.StaffOrders &&
            currentRoute != AppRoute.AdminDashboard
    ) {
        when (currentRoute) {
            AppRoute.AdminInventory,
            AppRoute.AdminStaffManagement,
            AppRoute.AdminInwardHub,
            AppRoute.AdminInwardPurchase,
            AppRoute.AdminVanDispatch,
            AppRoute.AdminFleetMonitor,
            AppRoute.AdminLiveOrders,
            AppRoute.AdminCashClosingSummary -> navigateTo(AppRoute.AdminDashboard)

            AppRoute.StaffRetailers,
            AppRoute.StaffRetailerEnquiry,
            AppRoute.StaffCatalog,
            AppRoute.StaffCashCollection,
            AppRoute.StaffClosing,
            AppRoute.StaffProfile,
            AppRoute.StaffMapsTracker -> navigateTo(AppRoute.StaffOrders)

            AppRoute.SyncHealth,
            AppRoute.DailySalesDashboard,
            AppRoute.CompletedOrderHistory,
            AppRoute.CustomerOrders -> {
                if (lastWorkspaceIsAdmin && activeAdminSession != null) {
                    navigateTo(AppRoute.AdminDashboard)
                } else {
                    navigateTo(AppRoute.StaffOrders)
                }
            }
            else -> {
                if (lastWorkspaceIsAdmin && activeAdminSession != null) {
                    navigateTo(AppRoute.AdminDashboard)
                } else {
                    navigateTo(AppRoute.StaffOrders)
                }
            }
        }
    }

    when (currentRoute) {
        AppRoute.StaffLogin -> {
            RoleSelectionScreen(
                viewModel = viewModel,
                initialRole = UserRole.STAFF,
                onActivateCloudSignIn = { launchGoogleCloudSignIn() },
                onSwitchGoogleAccount = { switchGoogleCloudAccount() },
                onLoginSuccess = { role ->
                    lastWorkspaceIsAdmin = (role == UserRole.ADMIN)
                    val target = if (role == UserRole.ADMIN) {
                        pendingAdminRedirectRoute ?: AppRoute.AdminDashboard
                    } else {
                        pendingStaffRedirectRoute ?: AppRoute.StaffOrders
                    }
                    pendingStaffRedirectRoute = null
                    pendingAdminRedirectRoute = null
                    navigateTo(target)
                },
                onBackToHome = {
                    if (activeStaffSession != null) navigateTo(AppRoute.StaffOrders)
                    else if (activeAdminSession != null) navigateTo(AppRoute.AdminDashboard)
                }
            )
        }
        AppRoute.AdminLogin -> {
            RoleSelectionScreen(
                viewModel = viewModel,
                initialRole = UserRole.ADMIN,
                onActivateCloudSignIn = { launchGoogleCloudSignIn() },
                onSwitchGoogleAccount = { switchGoogleCloudAccount() },
                onLoginSuccess = { role ->
                    lastWorkspaceIsAdmin = (role == UserRole.ADMIN)
                    val target = if (role == UserRole.ADMIN) {
                        pendingAdminRedirectRoute ?: AppRoute.AdminDashboard
                    } else {
                        pendingStaffRedirectRoute ?: AppRoute.StaffOrders
                    }
                    pendingAdminRedirectRoute = null
                    pendingStaffRedirectRoute = null
                    navigateTo(target)
                },
                onBackToHome = {
                    if (activeAdminSession != null) navigateTo(AppRoute.AdminDashboard)
                    else if (activeStaffSession != null) navigateTo(AppRoute.StaffOrders)
                }
            )
        }
        else -> {
            val isInAdminWorkspace = currentRoute.path.startsWith("/admin") ||
                (lastWorkspaceIsAdmin && !currentRoute.path.startsWith("/staff") && activeAdminSession != null)

            val isCloudEmailVerifiedForSync by viewModel.isCloudEmailVerifiedForSync.collectAsStateWithLifecycle()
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
            val showCloudBannerAsSignedIn = !dashboardSyncUi.showSyncPausedBanner

            val isForceUpdateRequired by viewModel.isForceUpdateRequired.collectAsStateWithLifecycle()
            val isPrimaryAdminOutdatedWarning by viewModel.isPrimaryAdminOutdatedWarning.collectAsStateWithLifecycle()
            val appVersionPolicy by viewModel.appVersionPolicy.collectAsStateWithLifecycle()

            val remoteConfigSnapshot by com.example.data.config.AppRemoteConfigManager.snapshot.collectAsStateWithLifecycle()
            Column(modifier = Modifier.fillMaxSize()) {
                if (remoteConfigSnapshot.maintenanceBannerEnabled && remoteConfigSnapshot.maintenanceBannerText.isNotBlank()) {
                    Surface(
                        color = AlertAmberBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        Text(
                            text = remoteConfigSnapshot.maintenanceBannerText,
                            color = PrimaryInk,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isForceUpdateRequired) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        com.example.ui.components.AppleCard(modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)) {
                            Text(
                                text = "Update Required",
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = CrimsonError
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = appVersionPolicy.updateMessage.ifBlank {
                                    "This version of VJ Agency (v${BuildConfig.VERSION_NAME}) is outdated. Please update to continue."
                                },
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            if (appVersionPolicy.updateUrl.startsWith("https://")) {
                                com.example.ui.components.ApplePrimaryButton(
                                    text = "Download Latest APK",
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(appVersionPolicy.updateUrl)
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.logout()
                                    navigateTo(AppRoute.StaffLogin)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Log Out")
                            }
                        }
                    }
                }
            } else if (isInAdminWorkspace) {
                if (isPrimaryAdminOutdatedWarning) {
                    Surface(
                        color = AlertAmberBg,
                        modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Update notice: installed v${BuildConfig.VERSION_CODE} < min v${appVersionPolicy.minSupportedVersionCode}",
                                fontSize = 11.5.sp,
                                color = PrimaryInk,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.dismissPrimaryAdminOutdatedWarning() }) {
                                Text("Dismiss", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
                AdminMainScaffold(
                    viewModel = viewModel,
                    databaseStatusViewModel = databaseStatusViewModel,
                    currentRoute = currentRoute,
                    activeAdminSession = activeAdminSession,
                    adminLiveOrderAlertState = adminLiveOrderAlertState,
                    newInboundOrderAlert = newInboundOrderAlert,
                    stockAlertState = stockAlertState,
                    cashClosingSummaryState = cashClosingSummaryState,
                    headerRedundancyStatuses = headerRedundancyStatuses,
                    pendingSyncCount = pendingSyncCount,
                    isOutboxSyncingNow = isOutboxSyncingNow,
                    isCloudSyncAuthorized = showCloudBannerAsSignedIn,
                    isCloudSignInInProgress = isCloudSignInInProgress,
                    dailySalesRouteFilter = dailySalesRouteFilter,
                    onDailySalesRouteFilterChange = { dailySalesRouteFilter = it },
                    snackbarHostState = snackbarHostState,
                    onNavigate = { navigateTo(it) },
                    onLaunchGoogleSheetsConnect = { launchGoogleSheetsConnect() },
                    onLaunchGoogleDriveConnect = { launchGoogleDriveConnect() },
                    onSignInGoogle = { launchGoogleCloudSignIn() },
                    onOpenSyncSheet = { showSyncStatusSheet = true },
                    onOpenStockAlerts = { showStockAlertDialog = true },
                    onOpenAdminProfile = { navigateTo(AppRoute.AdminProfile) },
                    themeMode = currentThemeMode,
                    onThemeModeSelected = onThemeModeSelected,
                    onLogoutAdmin = {
                        viewModel.logoutAdmin()
                        lastWorkspaceIsAdmin = false
                        pendingAdminRedirectRoute = null
                        navigateTo(AppRoute.AdminLogin)
                    }
                )
            } else {
                EmployeeMainScaffold(
                    viewModel = viewModel,
                    databaseStatusViewModel = databaseStatusViewModel,
                    currentRoute = currentRoute,
                    activeStaffSession = activeStaffSession,
                    cartItemCount = cartItemCount,
                    headerRedundancyStatuses = headerRedundancyStatuses,
                    pendingSyncCount = pendingSyncCount,
                    isOutboxSyncingNow = isOutboxSyncingNow,
                    isCloudSyncAuthorized = showCloudBannerAsSignedIn,
                    isCloudSignInInProgress = isCloudSignInInProgress,
                    dailySalesRouteFilter = dailySalesRouteFilter,
                    snackbarHostState = snackbarHostState,
                    onNavigate = { navigateTo(it) },
                    onLaunchGoogleSheetsConnect = { launchGoogleSheetsConnect() },
                    onSignInGoogle = { launchGoogleCloudSignIn() },
                    onSwitchGoogleAccount = { switchGoogleCloudAccount() },
                    onOpenSyncSheet = { showSyncStatusSheet = true },
                    onRequestReplacementForOrder = { activeReplacementOrder = it },
                    themeMode = currentThemeMode,
                    onThemeModeSelected = onThemeModeSelected,
                    onLogoutStaff = {
                        viewModel.logoutStaff()
                        lastWorkspaceIsAdmin = false
                        pendingStaffRedirectRoute = null
                        navigateTo(AppRoute.StaffLogin)
                    }
                )
            }

            if (showSyncStatusSheet) {
                val modalHeartbeatSnapshot by CloudHeartbeatRegistry.snapshot.collectAsStateWithLifecycle()
                val modalLiveSyncTelemetry by LiveSyncStatusRegistry.SyncStatusStateFlow.collectAsStateWithLifecycle()
                SyncStatusModalSheet(
                    statuses = headerRedundancyStatuses,
                    heartbeatSnapshot = modalHeartbeatSnapshot,
                    liveSyncState = modalLiveSyncTelemetry,
                    cloudSyncHealth = cloudSyncHealth,
                    pendingSyncCount = pendingSyncCount,
                    isOutboxSyncing = isOutboxSyncingNow,
                    lowStockAlertCount = stockAlertState.totalAlertCount,
                    onSyncNow = {
                        AppSoundEffectManager.playClick()
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(context, "MANUAL_SYNC_NOW")
                        BackgroundOutboxSyncWorker.enqueueConnectedFlush(context)
                        viewModel.triggerCloudSync()
                    },
                    onOpenStockAlerts = { showStockAlertDialog = true },
                    onOpenFullSyncHealth = { navigateTo(AppRoute.SyncHealth) },
                    onDismiss = { showSyncStatusSheet = false }
                )
            }

            if (showStockAlertDialog) {
                StockAlertDialog(
                    stockAlertState = stockAlertState,
                    isAdmin = activeAdminSession != null && isInAdminWorkspace,
                    onUpdateThreshold = { newThreshold -> viewModel.updateLowStockThreshold(newThreshold) },
                    onNavigateToInventory = { navigateTo(AppRoute.AdminInventory) },
                    onNavigateToInward = { navigateTo(AppRoute.AdminInwardPurchase) },
                    onDismiss = { showStockAlertDialog = false }
                )
            }

            if (showAdminProfileDialog) {
                val adminUser = activeAdminSession
                val fbEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
                val fbSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()
                val fbSigningIn by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
                val fbRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
                val selfReq by viewModel.selfAccessRequest.collectAsStateWithLifecycle()
                val isUnregisteredAdmin = fbSignedIn && fbRoleState.role == com.example.ui.auth.FirebaseAuthenticatedRole.UNREGISTERED_EMAIL
                AlertDialog(
                    onDismissRequest = { showAdminProfileDialog = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    title = {
                        Text(
                            text = adminUser?.name ?: "VJ Admin",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Role: Executive Administrator",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Admin ID: ${adminUser?.id ?: "USR-ADMIN-01"}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Console: ${adminUser?.deviceId ?: "VJ-ADMIN-01"}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Phone: ${adminUser?.phone ?: "—"}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Text(
                                text = "Cloud Sync Account",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    !fbSignedIn -> "Not connected — sign in with Google for live sync"
                                    isUnregisteredAdmin -> "Unregistered Gmail: $fbEmail"
                                    fbRoleState.role == com.example.ui.auth.FirebaseAuthenticatedRole.ADMIN -> "Connected (Admin): $fbEmail"
                                    else -> "Signed in as $fbEmail (not authorized as Admin)"
                                },
                                fontSize = 12.sp,
                                color = if (fbSignedIn && !isUnregisteredAdmin) ForestGreen else SecondaryMuted
                            )
                            if (!fbSignedIn) {
                                Button(
                                    onClick = { launchGoogleCloudSignIn() },
                                    enabled = !fbSigningIn,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_admin_profile_google_signin")
                                ) {
                                    Text(
                                        text = if (fbSigningIn) "Signing in..." else "Sign in with Google",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { switchGoogleCloudAccount() },
                                        enabled = !fbSigningIn,
                                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.4f)),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    ) {
                                        Text("Switch", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.signOutFirebaseAuthSession() },
                                        border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    ) {
                                        Text("Disconnect", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CrimsonError)
                                    }
                                }
                                if (isUnregisteredAdmin) {
                                    Button(
                                        onClick = {
                                            viewModel.submitAccessRequest("ADMIN", "Admin profile request")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AlertAmber, contentColor = PureWhite),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                    ) {
                                        Text(
                                            text = if (selfReq?.status == "PENDING") "Access Request Pending" else "Request Admin Access",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Text(
                                text = "Appearance",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ThemeModeSegmentedControl(
                                selectedMode = currentThemeMode,
                                onModeSelected = onThemeModeSelected
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            OutlinedButton(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    showAdminProfileDialog = false
                                    viewModel.checkForAppUpdate(force = true)
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_settings_check_updates_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Check for Updates (v${com.example.BuildConfig.VERSION_NAME})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAdminProfileDialog = false }) {
                            Text("Close", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showAdminProfileDialog = false
                                viewModel.logoutAdmin()
                                lastWorkspaceIsAdmin = false
                                pendingAdminRedirectRoute = null
                                navigateTo(AppRoute.AdminLogin)
                            }
                        ) {
                            Text("Logout", color = CrimsonError, fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }

            activeReplacementOrder?.let { order ->
                RequestReplacementDialog(
                    order = order,
                    viewModel = viewModel,
                    onDismiss = { activeReplacementOrder = null }
                )
            }
        }
            }
        }
    }

    if (otaUpdateUiState !is OtaUpdateUiState.Hidden) {
        OtaUpdateDialog(
            uiState = otaUpdateUiState,
            onUpdateNow = { info -> viewModel.startOtaUpdate(info) },
            onCancelDownload = { viewModel.cancelOtaDownload() },
            onInstallDownloadedApk = { info, file -> viewModel.installDownloadedOtaApk(info, file) },
            onOpenInstallSettings = { viewModel.openOtaInstallSettings() },
            onDismiss = { viewModel.dismissOtaUpdateDialog() }
        )
    }
}

/**
 * Strictly separated Employee Workspace Scaffold.
 * Bottom navigation contains ONLY the 5 Employee tabs: Orders, Retailers, Cash, Map, Closing.
 * Never renders any Admin tabs or Admin controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmployeeMainScaffold(
    viewModel: AgencyViewModel,
    databaseStatusViewModel: DatabaseStatusViewModel,
    currentRoute: AppRoute,
    activeStaffSession: com.example.data.model.UserEntity?,
    cartItemCount: Int,
    headerRedundancyStatuses: com.example.ui.components.HeaderRedundancyStatuses,
    pendingSyncCount: Int,
    isOutboxSyncingNow: Boolean,
    isCloudSyncAuthorized: Boolean,
    isCloudSignInInProgress: Boolean,
    dailySalesRouteFilter: String,
    snackbarHostState: SnackbarHostState,
    onNavigate: (AppRoute) -> Unit,
    onLaunchGoogleSheetsConnect: () -> Unit,
    onSignInGoogle: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onOpenSyncSheet: () -> Unit,
    onRequestReplacementForOrder: (OrderEntity) -> Unit,
    themeMode: ThemeMode,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onLogoutStaff: () -> Unit
) {
    val context = LocalContext.current
    var showProfileMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdate()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val adaptiveSpec = remember(maxWidth) { AdaptiveLayoutSpec.fromWidth(maxWidth) }
        CompositionLocalProvider(LocalAdaptiveLayoutSpec provides adaptiveSpec) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        expandedHeight = 56.dp,
                        windowInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    color = PureWhite,
                                    shape = RoundedCornerShape(7.dp)
                                ) {
                                    Text(
                                        text = "VJ",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = ForestGreen,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = activeStaffSession?.name?.takeIf { it.isNotBlank() }?.let { "VJ • $it" } ?: "VJ Agency",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("topbar_single_line_title")
                                )
                            }
                        },
                        actions = {
                            TopBarLiveSyncStatusAction(
                                statuses = headerRedundancyStatuses,
                                pendingSyncCount = pendingSyncCount,
                                lowStockAlertCount = 0,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    onOpenSyncSheet()
                                }
                            )

                            TopBarThemeToggleAction(
                                selectedMode = themeMode,
                                onModeSelected = onThemeModeSelected
                            )

                            Box {
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        showProfileMenu = true
                                    },
                                    modifier = Modifier.testTag("topbar_more_actions_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AccountCircle,
                                        contentDescription = "Employee Profile & Logout",
                                        tint = PureWhite
                                    )
                                }
                                DropdownMenu(
                                    expanded = showProfileMenu,
                                    onDismissRequest = { showProfileMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surface
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "View Profile (${activeStaffSession?.name ?: "Staff"})",
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.StaffProfile)
                                        },
                                        modifier = Modifier.testTag("topbar_user_profile_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sync & Cloud Status", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onOpenSyncSheet()
                                        },
                                        modifier = Modifier.testTag("topbar_sync_sheet_menu_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Completed Order History", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.CompletedOrderHistory)
                                        },
                                        modifier = Modifier.testTag("topbar_completed_orders_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Customer Orders Register", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.CustomerOrders)
                                        },
                                        modifier = Modifier.testTag("topbar_customer_orders_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("7-Day Route Sales", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.DailySalesDashboard)
                                        },
                                        modifier = Modifier.testTag("topbar_daily_sales_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Check for App Update", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            viewModel.checkForAppUpdate(force = true)
                                        },
                                        modifier = Modifier.testTag("topbar_check_updates_btn")
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Logout",
                                                fontWeight = FontWeight.SemiBold,
                                                color = CrimsonError
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ExitToApp,
                                                contentDescription = null,
                                                tint = CrimsonError
                                            )
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onLogoutStaff()
                                        },
                                        modifier = Modifier.testTag("employee_logout_btn")
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.agencyColors.topBarContainer,
                            titleContentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("mobile_compact_top_bar")
                    )
                },
                bottomBar = {
                    if (!adaptiveSpec.useNavigationRail) {
                        EmployeeBottomNavBar(
                            currentRoute = currentRoute,
                            cartItemCount = cartItemCount,
                            onNavigate = onNavigate
                        )
                    }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("employee_main_scaffold")
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (adaptiveSpec.useNavigationRail) {
                        AgencyTabletNavigationRail(
                            isInAdminMode = false,
                            currentRoute = currentRoute,
                            unreadAdminOrderAlertCount = 0,
                            lowStockAlertCount = 0,
                            cartItemCount = cartItemCount,
                            onNavigate = onNavigate
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .then(
                                    if (adaptiveSpec.isTablet) {
                                        Modifier.widthIn(max = adaptiveSpec.contentMaxWidth).fillMaxWidth()
                                    } else {
                                        Modifier.fillMaxWidth()
                                    }
                                )
                        ) {
                            OfflineQueueStrip(
                                pendingSyncCount = pendingSyncCount,
                                isOutboxSyncingNow = isOutboxSyncingNow,
                                onSyncNow = {
                                    AppSoundEffectManager.playClick()
                                    BackgroundOutboxSyncWorker.enqueueConnectedFlush(context)
                                    viewModel.triggerCloudSync()
                                }
                            )

                            com.example.ui.components.CloudLiveSyncPromptBanner(
                                isCloudSignedIn = isCloudSyncAuthorized,
                                isSigningIn = isCloudSignInInProgress,
                                isAdminSession = false,
                                onActivateGoogleSignIn = { onNavigate(AppRoute.StaffProfile) }
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .imePadding()
                            ) {
                                when (currentRoute) {
                                    AppRoute.StaffOrders -> {
                                        OrderManagementScreen(
                                            viewModel = viewModel,
                                            onRequestReplacementForOrder = onRequestReplacementForOrder,
                                            onNavigateToMapsTracker = { onNavigate(AppRoute.StaffMapsTracker) }
                                        )
                                    }
                                    AppRoute.StaffRetailers -> {
                                        ShopManagementScreen(
                                            viewModel = viewModel,
                                            onShopSelectedForOrder = { onNavigate(AppRoute.StaffOrders) },
                                            onNavigateToRetailerEnquiry = { onNavigate(AppRoute.StaffRetailerEnquiry) }
                                        )
                                    }
                                    AppRoute.StaffRetailerEnquiry -> {
                                        RetailerEnquiryScreen(
                                            viewModel = viewModel,
                                            onRequestReplacementForOrder = onRequestReplacementForOrder
                                        )
                                    }
                                    AppRoute.StaffCatalog -> {
                                        ProductCatalogScreen(viewModel = viewModel)
                                    }
                                    AppRoute.StaffCashCollection -> {
                                        CashCollectionScreen(
                                            viewModel = viewModel,
                                            onBack = { onNavigate(AppRoute.StaffOrders) }
                                        )
                                    }
                                    AppRoute.StaffClosing -> {
                                        DailyClosingScreen(
                                            viewModel = viewModel,
                                            onConnectGoogleSheets = onLaunchGoogleSheetsConnect
                                        )
                                    }
                                    AppRoute.StaffProfile -> {
                                        StaffProfileScreen(
                                            viewModel = viewModel,
                                            onLogout = onLogoutStaff,
                                            onSignInGoogle = onSignInGoogle,
                                            onSwitchGoogleAccount = onSwitchGoogleAccount,
                                            onDisconnectGoogle = { viewModel.signOutFirebaseAuthSession() }
                                        )
                                    }
                                    AppRoute.StaffMapsTracker -> {
                                        ShopLocationAndTravelTrackerScreen(
                                            viewModel = viewModel,
                                            onBack = { onNavigate(AppRoute.StaffOrders) }
                                        )
                                    }
                                    AppRoute.SyncHealth -> {
                                        SyncHealthScreen(
                                            viewModel = viewModel,
                                            databaseStatusViewModel = databaseStatusViewModel,
                                            onConnectGoogleSheets = onLaunchGoogleSheetsConnect,
                                            onSignInGoogle = onSignInGoogle,
                                            onBack = { onNavigate(AppRoute.StaffOrders) }
                                        )
                                    }
                                    AppRoute.DailySalesDashboard -> {
                                        DailySalesDashboardScreen(
                                            viewModel = viewModel,
                                            initialAdminRoute = dailySalesRouteFilter,
                                            onBack = { onNavigate(AppRoute.StaffOrders) }
                                        )
                                    }
                                    AppRoute.CompletedOrderHistory -> {
                                        CompletedOrderHistoryScreen(
                                            viewModel = viewModel,
                                            onBack = { onNavigate(AppRoute.StaffOrders) }
                                        )
                                    }
                                    AppRoute.CustomerOrders -> {
                                        CustomerOrdersScreen(
                                            onBack = { onNavigate(AppRoute.StaffOrders) },
                                            currentUser = activeStaffSession
                                        )
                                    }
                                    else -> {
                                        OrderManagementScreen(
                                            viewModel = viewModel,
                                            onRequestReplacementForOrder = onRequestReplacementForOrder,
                                            onNavigateToMapsTracker = { onNavigate(AppRoute.StaffMapsTracker) }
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
}

/**
 * Strictly separated Admin Workspace Scaffold.
 * Bottom navigation contains ONLY the 5 Admin tabs: Home, Live, Staff, Inward, Route.
 * Never renders any Employee order-taking tabs or cross-workspace redirects.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminMainScaffold(
    viewModel: AgencyViewModel,
    databaseStatusViewModel: DatabaseStatusViewModel,
    currentRoute: AppRoute,
    activeAdminSession: com.example.data.model.UserEntity?,
    adminLiveOrderAlertState: com.example.ui.auth.AdminLiveOrderAlertState,
    newInboundOrderAlert: OrderEntity?,
    stockAlertState: com.example.data.stock.StockMonitoringState,
    cashClosingSummaryState: com.example.data.firestore.CashClosingSummaryUiState,
    headerRedundancyStatuses: com.example.ui.components.HeaderRedundancyStatuses,
    pendingSyncCount: Int,
    isOutboxSyncingNow: Boolean,
    isCloudSyncAuthorized: Boolean,
    isCloudSignInInProgress: Boolean,
    dailySalesRouteFilter: String,
    onDailySalesRouteFilterChange: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    onNavigate: (AppRoute) -> Unit,
    onLaunchGoogleSheetsConnect: () -> Unit,
    onLaunchGoogleDriveConnect: () -> Unit = onLaunchGoogleSheetsConnect,
    onSignInGoogle: () -> Unit = {},
    onOpenSyncSheet: () -> Unit,
    onOpenStockAlerts: () -> Unit,
    onOpenAdminProfile: () -> Unit,
    themeMode: ThemeMode,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onLogoutAdmin: () -> Unit
) {
    val context = LocalContext.current
    var showProfileMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdate()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val adaptiveSpec = remember(maxWidth) { AdaptiveLayoutSpec.fromWidth(maxWidth) }
        CompositionLocalProvider(LocalAdaptiveLayoutSpec provides adaptiveSpec) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        expandedHeight = 56.dp,
                        windowInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    color = PureWhite,
                                    shape = RoundedCornerShape(7.dp)
                                ) {
                                    Text(
                                        text = "VJ",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = ForestGreen,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "VJ Admin",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("topbar_single_line_title")
                                )
                            }
                        },
                        actions = {
                            TopBarLiveSyncStatusAction(
                                statuses = headerRedundancyStatuses,
                                pendingSyncCount = pendingSyncCount,
                                lowStockAlertCount = stockAlertState.totalAlertCount,
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    onOpenSyncSheet()
                                }
                            )

                            TopBarThemeToggleAction(
                                selectedMode = themeMode,
                                onModeSelected = onThemeModeSelected
                            )

                            Box {
                                IconButton(
                                    onClick = {
                                        AppSoundEffectManager.playClick()
                                        showProfileMenu = true
                                    },
                                    modifier = Modifier.testTag("topbar_more_actions_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AccountCircle,
                                        contentDescription = "Admin Profile & Logout",
                                        tint = PureWhite
                                    )
                                }
                                DropdownMenu(
                                    expanded = showProfileMenu,
                                    onDismissRequest = { showProfileMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surface
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Admin Profile (${activeAdminSession?.name ?: "Admin"})",
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onOpenAdminProfile()
                                        },
                                        modifier = Modifier.testTag("topbar_admin_profile_btn")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (stockAlertState.totalAlertCount > 0) "Low-Stock Alerts (${stockAlertState.totalAlertCount})" else "Low-Stock Alerts",
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Inventory2,
                                                contentDescription = null,
                                                tint = if (stockAlertState.totalAlertCount > 0) CrimsonError else MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onOpenStockAlerts()
                                        },
                                        modifier = Modifier.testTag("topbar_stock_alerts_menu_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sync & Cloud Status", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onOpenSyncSheet()
                                        },
                                        modifier = Modifier.testTag("topbar_sync_sheet_menu_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Completed Order History", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.CompletedOrderHistory)
                                        },
                                        modifier = Modifier.testTag("topbar_completed_orders_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Customer Orders Register", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onNavigate(AppRoute.CustomerOrders)
                                        },
                                        modifier = Modifier.testTag("topbar_customer_orders_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("7-Day Daily Sales Dashboard", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onDailySalesRouteFilterChange("All Lines")
                                            onNavigate(AppRoute.DailySalesDashboard)
                                        },
                                        modifier = Modifier.testTag("topbar_daily_sales_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Check for App Update", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            viewModel.checkForAppUpdate(force = true)
                                        },
                                        modifier = Modifier.testTag("topbar_admin_check_updates_btn")
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Logout Admin",
                                                fontWeight = FontWeight.SemiBold,
                                                color = CrimsonError
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ExitToApp,
                                                contentDescription = null,
                                                tint = CrimsonError
                                            )
                                        },
                                        onClick = {
                                            showProfileMenu = false
                                            onLogoutAdmin()
                                        },
                                        modifier = Modifier.testTag("admin_logout_btn")
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.agencyColors.topBarContainer,
                            titleContentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("mobile_compact_top_bar")
                    )
                },
                bottomBar = {
                    if (!adaptiveSpec.useNavigationRail) {
                        AdminBottomNavBar(
                            currentRoute = currentRoute,
                            unreadAdminOrderAlertCount = adminLiveOrderAlertState.unreadAlertCount,
                            lowStockAlertCount = stockAlertState.totalAlertCount,
                            onNavigate = onNavigate
                        )
                    }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("admin_main_scaffold")
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (adaptiveSpec.useNavigationRail) {
                        AgencyTabletNavigationRail(
                            isInAdminMode = true,
                            currentRoute = currentRoute,
                            unreadAdminOrderAlertCount = adminLiveOrderAlertState.unreadAlertCount,
                            lowStockAlertCount = stockAlertState.totalAlertCount,
                            cartItemCount = 0,
                            onNavigate = onNavigate
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .then(
                                    if (adaptiveSpec.isTablet) {
                                        Modifier.widthIn(max = adaptiveSpec.contentMaxWidth).fillMaxWidth()
                                    } else {
                                        Modifier.fillMaxWidth()
                                    }
                                )
                        ) {
                            OfflineQueueStrip(
                                pendingSyncCount = pendingSyncCount,
                                isOutboxSyncingNow = isOutboxSyncingNow,
                                onSyncNow = {
                                    AppSoundEffectManager.playClick()
                                    BackgroundOutboxSyncWorker.enqueueConnectedFlush(context)
                                    viewModel.triggerCloudSync()
                                }
                            )

                            com.example.ui.components.CloudLiveSyncPromptBanner(
                                isCloudSignedIn = isCloudSyncAuthorized,
                                isSigningIn = isCloudSignInInProgress,
                                isAdminSession = true,
                                onActivateGoogleSignIn = onOpenAdminProfile
                            )

                            LiveInboundEmployeeOrderBanner(
                                order = adminLiveOrderAlertState.activeAlertOrder ?: newInboundOrderAlert,
                                unreadCount = adminLiveOrderAlertState.unreadAlertCount.coerceAtLeast(1),
                                onViewOrder = {
                                    AppSoundEffectManager.playClick()
                                    viewModel.clearNewInboundOrderAlert()
                                    onNavigate(AppRoute.AdminLiveOrders)
                                },
                                onDismiss = { viewModel.clearNewInboundOrderAlert() }
                            )

                            LiveStockAlertBanner(
                                alertItem = stockAlertState.newlyTriggeredAlert,
                                totalAlertCount = stockAlertState.totalAlertCount,
                                onViewAlerts = onOpenStockAlerts,
                                onDismiss = { viewModel.dismissStockAlertBanner() }
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .imePadding()
                            ) {
                                when (currentRoute) {
                                    AppRoute.AdminDashboard -> {
                                        if (activeAdminSession != null) {
                                            AdminDashboardScreen(
                                                viewModel = viewModel,
                                                onNavigateToInward = { onNavigate(AppRoute.AdminInwardPurchase) },
                                                onNavigateToRetailers = { onNavigate(AppRoute.AdminInwardHub) },
                                                onNavigateToReports = { onNavigate(AppRoute.AdminInwardHub) },
                                                onNavigateToVanDispatch = { onNavigate(AppRoute.AdminVanDispatch) },
                                                onNavigateToFleetMonitor = { onNavigate(AppRoute.AdminFleetMonitor) },
                                                onNavigateToInventory = { onNavigate(AppRoute.AdminInventory) },
                                                onNavigateToStaffManagement = { onNavigate(AppRoute.AdminStaffManagement) },
                                                onNavigateToLiveOrders = { onNavigate(AppRoute.AdminLiveOrders) },
                                                onNavigateToSyncHealth = { onNavigate(AppRoute.SyncHealth) },
                                                onNavigateToCashClosingSummary = { onNavigate(AppRoute.AdminCashClosingSummary) },
                                                onNavigateToDailySales = { routeFilter ->
                                                    onDailySalesRouteFilterChange(routeFilter)
                                                    onNavigate(AppRoute.DailySalesDashboard)
                                                },
                                                onConnectGoogleSheets = onLaunchGoogleSheetsConnect,
                                                databaseStatusViewModel = databaseStatusViewModel
                                            )
                                        }
                                    }
                                    AppRoute.AdminCashClosingSummary -> {
                                        if (activeAdminSession != null) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(WarmOffWhite)
                                            ) {
                                                AppleSubScreenHeader(
                                                    title = "Daily Cash Closing Summary",
                                                    onBack = { onNavigate(AppRoute.AdminDashboard) },
                                                    backButtonTestTag = "admin_cash_summary_back_btn"
                                                )
                                                DailyCashClosingSummaryView(
                                                    uiState = cashClosingSummaryState,
                                                    onRefresh = { viewModel.refreshDailyCashClosingSummary() },
                                                    onAddExpense = { dateStr, title, category, amount, mode, expNotes ->
                                                        viewModel.addDailyRouteExpense(dateStr, title, category, amount, mode, expNotes)
                                                    },
                                                    onGoogleSignedIn = { viewModel.restartFirestoreSummaryAfterAuth() },
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                    AppRoute.AdminLiveOrders -> {
                                        if (activeAdminSession != null) {
                                            LiveOrdersScreen(
                                                viewModel = viewModel,
                                                onConnectGoogleSheets = onLaunchGoogleSheetsConnect,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminInventory -> {
                                        if (activeAdminSession != null) {
                                            AdminInventoryScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminProfile -> {
                                        if (activeAdminSession != null) {
                                            com.example.ui.screens.AdminProfileScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) },
                                                onLogout = onLogoutAdmin,
                                                onSignInGoogle = onSignInGoogle,
                                                onDisconnectGoogle = { viewModel.signOutFirebaseAuthSession() },
                                                onNavigateToStaffManagement = { onNavigate(AppRoute.AdminStaffManagement) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminStaffManagement -> {
                                        if (activeAdminSession != null) {
                                            AdminStaffManagementScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) },
                                                onOpenAdminSessions = { onNavigate(AppRoute.AdminProfile) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminVanDispatch -> {
                                        if (activeAdminSession != null) {
                                            AdminVanDispatchScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminFleetMonitor -> {
                                        if (activeAdminSession != null) {
                                            AdminFleetLiveMonitorScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminDashboard) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminInwardHub -> {
                                        if (activeAdminSession != null) {
                                            AdminHubScreen(
                                                viewModel = viewModel,
                                                onNavigateToInwardPurchase = { onNavigate(AppRoute.AdminInwardPurchase) }
                                            )
                                        }
                                    }
                                    AppRoute.AdminInwardPurchase -> {
                                        if (activeAdminSession != null) {
                                            InwardPurchaseScreen(
                                                viewModel = viewModel,
                                                onBack = { onNavigate(AppRoute.AdminInwardHub) }
                                            )
                                        }
                                    }
                                    AppRoute.SyncHealth -> {
                                        SyncHealthScreen(
                                            viewModel = viewModel,
                                            databaseStatusViewModel = databaseStatusViewModel,
                                            onConnectGoogleSheets = onLaunchGoogleSheetsConnect,
                                            onConnectGoogleDrive = onLaunchGoogleDriveConnect,
                                            onSignInGoogle = onSignInGoogle,
                                            onBack = { onNavigate(AppRoute.AdminDashboard) }
                                        )
                                    }
                                    AppRoute.DailySalesDashboard -> {
                                        DailySalesDashboardScreen(
                                            viewModel = viewModel,
                                            initialAdminRoute = dailySalesRouteFilter,
                                            onBack = { onNavigate(AppRoute.AdminDashboard) }
                                        )
                                    }
                                    AppRoute.CompletedOrderHistory -> {
                                        CompletedOrderHistoryScreen(
                                            viewModel = viewModel,
                                            onBack = { onNavigate(AppRoute.AdminDashboard) }
                                        )
                                    }
                                    AppRoute.CustomerOrders -> {
                                        CustomerOrdersScreen(
                                            onBack = { onNavigate(AppRoute.AdminDashboard) },
                                            currentUser = activeAdminSession
                                        )
                                    }
                                    else -> {
                                        if (activeAdminSession != null) {
                                            AdminDashboardScreen(
                                                viewModel = viewModel,
                                                onNavigateToInward = { onNavigate(AppRoute.AdminInwardPurchase) },
                                                onNavigateToRetailers = { onNavigate(AppRoute.AdminInwardHub) },
                                                onNavigateToReports = { onNavigate(AppRoute.AdminInwardHub) },
                                                onNavigateToVanDispatch = { onNavigate(AppRoute.AdminVanDispatch) },
                                                onNavigateToFleetMonitor = { onNavigate(AppRoute.AdminFleetMonitor) },
                                                onNavigateToInventory = { onNavigate(AppRoute.AdminInventory) },
                                                onNavigateToStaffManagement = { onNavigate(AppRoute.AdminStaffManagement) },
                                                onNavigateToLiveOrders = { onNavigate(AppRoute.AdminLiveOrders) },
                                                onNavigateToSyncHealth = { onNavigate(AppRoute.SyncHealth) },
                                                onNavigateToCashClosingSummary = { onNavigate(AppRoute.AdminCashClosingSummary) },
                                                onNavigateToDailySales = { routeFilter ->
                                                    onDailySalesRouteFilterChange(routeFilter)
                                                    onNavigate(AppRoute.DailySalesDashboard)
                                                },
                                                onConnectGoogleSheets = onLaunchGoogleSheetsConnect,
                                                databaseStatusViewModel = databaseStatusViewModel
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
    }
}

@Composable
private fun TopBarLiveSyncStatusAction(
    statuses: com.example.ui.components.HeaderRedundancyStatuses,
    pendingSyncCount: Int,
    lowStockAlertCount: Int,
    onClick: () -> Unit
) {
    val liveSyncState by LiveSyncStatusRegistry.distinctUiStatusFlow.collectAsStateWithLifecycle(
        initialValue = LiveSyncStatusRegistry.SyncStatusStateFlow.value
    )
    CompactTopBarSyncDot(
        statuses = statuses,
        pendingSyncCount = pendingSyncCount,
        lowStockAlertCount = lowStockAlertCount,
        liveSyncState = liveSyncState,
        onClick = onClick
    )
}

@Composable
private fun EmployeeBottomNavBar(
    currentRoute: AppRoute,
    cartItemCount: Int,
    onNavigate: (AppRoute) -> Unit
) {
    val navColors = NavigationBarItemDefaults.colors(
        indicatorColor = Color.Transparent,
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(64.dp)
                    .testTag("employee_bottom_navigation_bar")
            ) {
            val isOrders = currentRoute == AppRoute.StaffOrders
            NavigationBarItem(
                selected = isOrders,
                onClick = { onNavigate(AppRoute.StaffOrders) },
                icon = {
                    if (cartItemCount > 0) {
                        BadgedBox(badge = {
                            Badge(containerColor = ForestGreen) {
                                Text("$cartItemCount", color = PureWhite, fontSize = 9.sp)
                            }
                        }) {
                            Icon(
                                Icons.Outlined.ShoppingBasket,
                                contentDescription = "Orders",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Outlined.ShoppingBasket,
                            contentDescription = "Orders",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                label = {
                    Text(
                        text = "Orders",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isOrders) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("nav_orders")
            )

            val isRetailers = currentRoute == AppRoute.StaffRetailers || currentRoute == AppRoute.StaffRetailerEnquiry
            NavigationBarItem(
                selected = isRetailers,
                onClick = { onNavigate(AppRoute.StaffRetailers) },
                icon = {
                    Icon(
                        Icons.Outlined.Storefront,
                        contentDescription = "Retailers",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Retailers",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isRetailers) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("nav_retailers")
            )

            val isCash = currentRoute == AppRoute.StaffCashCollection
            NavigationBarItem(
                selected = isCash,
                onClick = { onNavigate(AppRoute.StaffCashCollection) },
                icon = {
                    Icon(
                        Icons.Outlined.AccountBalanceWallet,
                        contentDescription = "Cash",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Cash",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isCash) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("nav_cash_collection")
            )

            val isMap = currentRoute == AppRoute.StaffMapsTracker
            NavigationBarItem(
                selected = isMap,
                onClick = { onNavigate(AppRoute.StaffMapsTracker) },
                icon = {
                    Icon(
                        Icons.Outlined.Map,
                        contentDescription = "Map",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Map",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isMap) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("nav_maps_tracker")
            )

            val isClosing = currentRoute == AppRoute.StaffClosing
            NavigationBarItem(
                selected = isClosing,
                onClick = { onNavigate(AppRoute.StaffClosing) },
                icon = {
                    Icon(
                        Icons.Outlined.AssignmentTurnedIn,
                        contentDescription = "Closing",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Closing",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isClosing) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("nav_closing")
            )
            }
        }
    }
}

@Composable
private fun AdminBottomNavBar(
    currentRoute: AppRoute,
    unreadAdminOrderAlertCount: Int,
    lowStockAlertCount: Int,
    onNavigate: (AppRoute) -> Unit
) {
    val navColors = NavigationBarItemDefaults.colors(
        indicatorColor = Color.Transparent,
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(64.dp)
                    .testTag("admin_bottom_navigation_bar")
            ) {
            val isHome = currentRoute == AppRoute.AdminDashboard
            NavigationBarItem(
                selected = isHome,
                onClick = { onNavigate(AppRoute.AdminDashboard) },
                icon = {
                    Icon(
                        Icons.Outlined.Home,
                        contentDescription = "Home",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Home",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isHome) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("admin_nav_dashboard")
            )

            val isLive = currentRoute == AppRoute.AdminFleetMonitor || currentRoute == AppRoute.AdminLiveOrders
            NavigationBarItem(
                selected = isLive,
                onClick = { onNavigate(AppRoute.AdminFleetMonitor) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (unreadAdminOrderAlertCount > 0) {
                                Badge(containerColor = ForestGreen) {
                                    Text(
                                        text = "$unreadAdminOrderAlertCount",
                                        color = PureWhite,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.Outlined.ShowChart,
                            contentDescription = "Live",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                label = {
                    Text(
                        text = "Live",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("admin_nav_live_monitor")
            )

            val isStaff = currentRoute == AppRoute.AdminStaffManagement
            NavigationBarItem(
                selected = isStaff,
                onClick = { onNavigate(AppRoute.AdminStaffManagement) },
                icon = {
                    Icon(
                        Icons.Outlined.Group,
                        contentDescription = "Staff",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Staff",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isStaff) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("admin_nav_staff")
            )

            val isInward = currentRoute == AppRoute.AdminInwardHub || currentRoute == AppRoute.AdminInwardPurchase
            NavigationBarItem(
                selected = isInward,
                onClick = { onNavigate(AppRoute.AdminInwardHub) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (lowStockAlertCount > 0) {
                                Badge(
                                    containerColor = AlertAmber,
                                    modifier = Modifier.testTag("admin_nav_low_stock_badge")
                                ) {
                                    Text(
                                        text = "$lowStockAlertCount",
                                        color = PureWhite,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.Outlined.Inventory2,
                            contentDescription = "Inward",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                label = {
                    Text(
                        text = "Inward",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isInward) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("admin_nav_hub")
            )

            val isRoute = currentRoute == AppRoute.AdminVanDispatch
            NavigationBarItem(
                selected = isRoute,
                onClick = { onNavigate(AppRoute.AdminVanDispatch) },
                icon = {
                    Icon(
                        Icons.Outlined.Route,
                        contentDescription = "Route",
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = "Route",
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isRoute) FontWeight.Bold else FontWeight.Normal
                    )
                },
                colors = navColors,
                modifier = Modifier.testTag("admin_nav_route")
            )
            }
        }
    }
}

@Composable
private fun OfflineQueueStrip(
    pendingSyncCount: Int,
    isOutboxSyncingNow: Boolean,
    onSyncNow: () -> Unit
) {
    if (pendingSyncCount <= 0) return

    Surface(
        color = AlertAmberBg,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_queue_sync_strip")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        tint = AlertAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isOutboxSyncingNow) {
                            "Syncing $pendingSyncCount queued record${if (pendingSyncCount > 1) "s" else ""}..."
                        } else {
                            "$pendingSyncCount record${if (pendingSyncCount > 1) "s" else ""} queued offline • Auto-Sync Armed"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AlertAmber
                    )
                }
                TextButton(
                    onClick = onSyncNow,
                    enabled = !isOutboxSyncingNow,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_offline_queue_sync_now")
                ) {
                    Text(
                        text = if (isOutboxSyncingNow) "Syncing..." else "Sync Now",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
        }
    }
}
