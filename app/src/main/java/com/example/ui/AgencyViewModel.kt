package com.example.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.AuditLogEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.ShopEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.firestore.OutboxReplayProcessor
import com.example.data.firestore.VariantMutationType
import com.example.data.repository.AgencyRepository
import com.example.data.repository.CartItem
import com.example.data.repository.FirestoreLiveSnapshotRepository
import com.example.data.repository.PurchaseCartItem
import com.example.data.repository.SyncResult
import com.example.data.service.LiveSyncForegroundService
import com.example.data.service.LiveSyncHealthStatus
import com.example.data.service.LiveSyncStatusRegistry
import com.example.data.update.OtaReleaseInfo
import com.example.data.update.OtaUpdateManager
import com.example.data.update.OtaUpdateUiState
import org.json.JSONObject
import com.example.util.WhatsAppHelper
import com.example.util.WhatsAppLaunchResult
import com.example.util.AppSoundEffectManager
import com.example.util.DeviceSecurityManager
import com.example.util.DailyBackupManager
import com.example.ui.auth.AdminLiveOrderAlertState
import com.example.ui.auth.AuthorizedEmailRecord
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.ui.auth.FirebaseAuthRoleState
import com.example.ui.auth.FirebaseAuthRoleStore
import com.example.ui.auth.FirebaseAuthenticatedRole
import com.example.ui.navigation.AuthenticationManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class UiMessage {
    data class Success(val message: String) : UiMessage()
    data class Error(val message: String) : UiMessage()
    data class Info(val message: String) : UiMessage()
}

data class ProductBatchPriceUpdate(
    val productId: String,
    val mrp: Double,
    val sellingPrice: Double,
    val purchaseCost: Double,
    val addStockQuantity: Int = 0,
    val overwriteStockQuantity: Int? = null
)

private data class StockFlowAuxInputs(
    val orders: List<OrderEntity>,
    val purchases: List<ArokyaPurchaseInvoiceEntity>,
    val vans: List<com.example.data.model.VanInventoryEntity>,
    val alertState: com.example.data.stock.StockMonitoringState
)

sealed class SupplierInwardSyncState {
    data object Idle : SupplierInwardSyncState()
    data object Syncing : SupplierInwardSyncState()
    data class SyncedToFirestore(
        val invoiceNumber: String,
        val totalCrates: Int,
        val batchSummary: String,
        val timestamp: Long
    ) : SupplierInwardSyncState()
    data class SavedLocallyPendingAuth(
        val invoiceNumber: String,
        val totalCrates: Int,
        val batchSummary: String
    ) : SupplierInwardSyncState()
    data class Error(val message: String) : SupplierInwardSyncState()
}

sealed class DailyClosingSheetsSyncState {
    data object Idle : DailyClosingSheetsSyncState()
    data object Syncing : DailyClosingSheetsSyncState()
    data class Synced(
        val spreadsheetTitle: String,
        val spreadsheetUrl: String,
        val syncedCount: Int,
        val syncedAt: Long
    ) : DailyClosingSheetsSyncState()
    data object NeedsSetup : DailyClosingSheetsSyncState()
    data class Error(val message: String) : DailyClosingSheetsSyncState()
}

data class CloudAlwaysOnlineWatchdogState(
    val isHeartbeatActive: Boolean = false,
    val lastHeartbeatAtMs: Long = 0L,
    val consecutiveReconnectCount: Int = 0,
    val activeListenerCount: Int = 0,
    val totalListenerCount: Int = 12,
    val lastTokenRefreshAtMs: Long = 0L,
    val lastRecoveryReason: String = "STANDBY",
    val heartbeatIntervalSeconds: Int = 45,
    val isRecovering: Boolean = false
)

data class LiveSnapshotSyncStatus(
    val ordersLive: Boolean = false,
    val productsLive: Boolean = false,
    val vanStockLive: Boolean = false,
    val isOrdersFromCache: Boolean = true,
    val isProductsFromCache: Boolean = true,
    val lastOrdersSnapshotAtMs: Long = 0L,
    val lastProductsSnapshotAtMs: Long = 0L,
    val lastVanSnapshotAtMs: Long = 0L,
    val lastSnapshotError: String? = null
) {
    val isAnyLive: Boolean get() = ordersLive || productsLive || vanStockLive
    val activeRepoChannelsCount: Int get() = listOf(ordersLive, productsLive, vanStockLive).count { it }
}

class AgencyViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val repository = AgencyRepository(database)

    // Unified Secure API Gateway Layer
    val secureApiGateway: com.example.data.service.SecureApiGateway =
        com.example.data.service.SecureApiGateway(database, repository)

    // High Security Hardware Keystore & Device Binding (populated asynchronously on Dispatchers.IO in init)
    private val _deviceSecurityStatus = MutableStateFlow(
        DeviceSecurityManager.SecurityStatus(
            boundDeviceId = "VJ-ADMIN-01",
            terminalName = "Initializing...",
            isHardwareBound = false,
            isKeystoreActive = false,
            isLocked = false,
            failedAttempts = 0,
            tamperDetected = false
        )
    )
    val deviceSecurityStatus: StateFlow<DeviceSecurityManager.SecurityStatus> = _deviceSecurityStatus.asStateFlow()

    // Daylight High-Contrast Mode for dawn street deliveries
    private val _isSunlightModeEnabled = MutableStateFlow(false)
    val isSunlightModeEnabled: StateFlow<Boolean> = _isSunlightModeEnabled.asStateFlow()

    // Authentication State: Strict Admin vs Staff separate sessions (unauthenticated until explicit login)
    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    // Dedicated Admin Session: strictly null until authenticated via Admin Login
    private val _activeAdminSession = MutableStateFlow<UserEntity?>(null)
    val activeAdminSession: StateFlow<UserEntity?> = _activeAdminSession.asStateFlow()

    // Dedicated Staff Session: strictly null until authenticated via Delivery Employee Login
    private val _activeStaffSession = MutableStateFlow<UserEntity?>(null)
    val activeStaffSession: StateFlow<UserEntity?> = _activeStaffSession.asStateFlow()

    // Central AuthenticationManager for route authorization and interception
    val authenticationManager: AuthenticationManager = AuthenticationManager(
        adminSessionFlow = _activeAdminSession,
        staffSessionFlow = _activeStaffSession
    )

    private val unauthenticatedUserPlaceholder = UserEntity(
        id = "",
        name = "",
        phone = "",
        pin = "",
        role = UserRole.STAFF,
        route = "",
        deviceId = ""
    )

    // Current active user for operational flow (updated with exact logged-in Username upon login)
    private val _currentUser = MutableStateFlow<UserEntity>(unauthenticatedUserPlaceholder)
    val currentUser: StateFlow<UserEntity> = _currentUser.asStateFlow()

    // Loading indicator state during authentication
    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    // Transaction safety flag: Prevents duplicate submissions from repeated button clicks
    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    // Persisted active session metadata (exact Username, ID, and Role for audit/sync attribution)
    private val authSessionPrefs = application.getSharedPreferences("vj_auth_session_prefs", android.content.Context.MODE_PRIVATE)
    private val _persistedSessionUsername = MutableStateFlow(
        authSessionPrefs.getString("session_username", "") ?: ""
    )
    val persistedSessionUsername: StateFlow<String> = _persistedSessionUsername.asStateFlow()

    private fun persistAuthenticatedSession(user: UserEntity) {
        authSessionPrefs.edit()
            .putString("session_user_id", user.id)
            .putString("session_username", user.name)
            .putString("session_role", user.role.name)
            .putString("session_route", user.route)
            .apply()
        _persistedSessionUsername.value = user.name
    }

    private fun clearPersistedSession() {
        authSessionPrefs.edit().clear().apply()
        _persistedSessionUsername.value = ""
    }

    // Feedback messages
    private val _uiMessage = MutableStateFlow<UiMessage?>(null)
    val uiMessage: StateFlow<UiMessage?> = _uiMessage.asStateFlow()

    // Database flows
    val shops: StateFlow<List<ShopEntity>> = repository.allShopsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = repository.allProductsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val variants: StateFlow<List<ProductVariantEntity>> = repository.allVariantsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orders: StateFlow<List<OrderEntity>> = repository.allOrdersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orderItems: StateFlow<List<OrderItemEntity>> = repository.allOrderItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val closings: StateFlow<List<DailyClosingEntity>> = repository.allClosingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val replacements: StateFlow<List<ReturnReplacementEntity>> = repository.allReplacementsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val outboxEvents: StateFlow<List<SyncOutboxEntity>> = repository.allOutboxEventsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repository.allAuditLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allUsers: StateFlow<List<UserEntity>> = repository.allUsersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<ArokyaSupplierEntity>> = repository.allSuppliersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<ArokyaPurchaseInvoiceEntity>> = repository.allPurchasesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseItems: StateFlow<List<ArokyaPurchaseItemEntity>> = repository.allPurchaseItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<ArokyaCategoryEntity>> = repository.allCategoriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vanInventories: StateFlow<List<com.example.data.model.VanInventoryEntity>> = repository.allVanInventoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dispatches: StateFlow<List<com.example.data.model.VanDispatchEntity>> = repository.allDispatchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashCollections: StateFlow<List<com.example.data.model.CashCollectionEntity>> = repository.allCashCollectionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Cart / Draft Order for Arokya Distribution
    private val _selectedShopForOrder = MutableStateFlow<ShopEntity?>(null)
    val selectedShopForOrder: StateFlow<ShopEntity?> = _selectedShopForOrder.asStateFlow()

    private val _cartItems = MutableStateFlow<List<CartItem>>(emptyList())
    val cartItems: StateFlow<List<CartItem>> = _cartItems.asStateFlow()

    // Active Billing Tier (Retailer Rate default vs MRP Customer Rate)
    private val _billingTier = MutableStateFlow(com.example.data.repository.BillingTier.RETAILER)
    val billingTier: StateFlow<com.example.data.repository.BillingTier> = _billingTier.asStateFlow()

    fun setBillingTier(tier: com.example.data.repository.BillingTier) {
        if (_billingTier.value == tier) return
        _billingTier.value = tier
        // Immediately re-price all items in the active cart using the newly chosen tier
        _cartItems.value = _cartItems.value.map { item ->
            item.copy(billingTier = tier, customUnitPrice = null)
        }
        AppSoundEffectManager.playClick()
    }

    // Sync State
    private val _syncInProgress = MutableStateFlow(false)
    val syncInProgress: StateFlow<Boolean> = _syncInProgress.asStateFlow()

    private val _isDashboardRefreshing = MutableStateFlow(false)
    val isDashboardRefreshing: StateFlow<Boolean> = _isDashboardRefreshing.asStateFlow()

    private val _lastSyncResult = MutableStateFlow<SyncResult?>(null)
    val lastSyncResult: StateFlow<SyncResult?> = _lastSyncResult.asStateFlow()

    // Realtime Live Streaming for Inbound Invoices and Deliveries
    private val _isRealtimeStreamingActive = MutableStateFlow(true)
    val isRealtimeStreamingActive: StateFlow<Boolean> = _isRealtimeStreamingActive.asStateFlow()

    private val _lastRealtimePing = MutableStateFlow(System.currentTimeMillis())
    val lastRealtimePing: StateFlow<Long> = _lastRealtimePing.asStateFlow()

    private val _newInboundOrderAlert = MutableStateFlow<OrderEntity?>(null)
    val newInboundOrderAlert: StateFlow<OrderEntity?> = _newInboundOrderAlert.asStateFlow()

    // Post-Submission Settlement Screen State
    private val _activeSettlementOrder = MutableStateFlow<OrderEntity?>(null)
    val activeSettlementOrder: StateFlow<OrderEntity?> = _activeSettlementOrder.asStateFlow()

    // Real-Time Multi-Device Cloud Synchronization Engine (Firebase Firestore)
    val firestoreSyncManager = com.example.data.firestore.FirestoreSyncManager(application)
    val syncHealthLogs = firestoreSyncManager.syncLogs
    val firestorePingLatency = firestoreSyncManager.lastPingLatencyMs

    private val _isFirestoreConnected = MutableStateFlow(false)
    val isFirestoreConnected: StateFlow<Boolean> = _isFirestoreConnected.asStateFlow()

    private val _isFirebaseCloudSignedIn = MutableStateFlow(false)
    val isFirebaseCloudSignedIn: StateFlow<Boolean> = _isFirebaseCloudSignedIn.asStateFlow()

    private val _isFirebaseAccountEmailVerified = MutableStateFlow(false)
    val isFirebaseAccountEmailVerified: StateFlow<Boolean> = _isFirebaseAccountEmailVerified.asStateFlow()

    private val _firebaseUserEmail = MutableStateFlow("")
    val firebaseUserEmail: StateFlow<String> = _firebaseUserEmail.asStateFlow()

    private val _isCloudSignInInProgress = MutableStateFlow(false)
    val isCloudSignInInProgress: StateFlow<Boolean> = _isCloudSignInInProgress.asStateFlow()

    private val firebaseRoleStore = FirebaseAuthRoleStore(application)

    private val _firebaseAuthRoleState = MutableStateFlow(FirebaseAuthRoleState())
    val firebaseAuthRoleState: StateFlow<FirebaseAuthRoleState> = _firebaseAuthRoleState.asStateFlow()

    private val _selfAuthorizedEmailObs = MutableStateFlow<AuthorizedEmailRecord?>(null)
    private val _selfUserProfileObs = MutableStateFlow<AuthorizedEmailRecord?>(null)
    private val _selfAuthorizedEmailDone = MutableStateFlow(false)
    private val _selfUserProfileDone = MutableStateFlow(false)
    private val _selfAuthorizedEmailError = MutableStateFlow<Pair<String, String?>?>(null)
    private val _selfUserProfileError = MutableStateFlow<Pair<String, String?>?>(null)
    private val _selfAuthorizedEmailRecord = MutableStateFlow<AuthorizedEmailRecord?>(null)
    val selfAuthorizedEmailRecord: StateFlow<AuthorizedEmailRecord?> = _selfAuthorizedEmailRecord.asStateFlow()
    private val _cloudDirectoryChecked = MutableStateFlow(false)

    private val _matchedEmployeeForCloudEmail = MutableStateFlow<UserEntity?>(null)
    val matchedEmployeeForCloudEmail: StateFlow<UserEntity?> = _matchedEmployeeForCloudEmail.asStateFlow()

    private val _isCloudEmailVerifiedForSync = MutableStateFlow(false)
    val isCloudEmailVerifiedForSync: StateFlow<Boolean> = _isCloudEmailVerifiedForSync.asStateFlow()

    private val _selfAccessRequest = MutableStateFlow<com.example.data.firestore.AccessRequestRecord?>(null)
    val selfAccessRequest: StateFlow<com.example.data.firestore.AccessRequestRecord?> = _selfAccessRequest.asStateFlow()

    private val _pendingAccessRequests = MutableStateFlow<List<com.example.data.firestore.AccessRequestRecord>>(emptyList())
    val pendingAccessRequests: StateFlow<List<com.example.data.firestore.AccessRequestRecord>> = _pendingAccessRequests.asStateFlow()

    private val _activeAdminSessions = MutableStateFlow<List<com.example.data.firestore.AdminSessionRecord>>(emptyList())
    val activeAdminSessions: StateFlow<List<com.example.data.firestore.AdminSessionRecord>> = _activeAdminSessions.asStateFlow()

    private val _currentAdminSessionId = MutableStateFlow("")
    val currentAdminSessionId: StateFlow<String> = _currentAdminSessionId.asStateFlow()

    private val _isGooglePickerActive = MutableStateFlow(false)
    val isGooglePickerActive: StateFlow<Boolean> = _isGooglePickerActive.asStateFlow()

    private val _profileDetailsVersion = MutableStateFlow(0)
    val profileDetailsVersion: StateFlow<Int> = _profileDetailsVersion.asStateFlow()

    private val _restoreStatus = MutableStateFlow(com.example.data.firestore.RoleScopedRestoreStatus())
    val restoreStatus: StateFlow<com.example.data.firestore.RoleScopedRestoreStatus> = _restoreStatus.asStateFlow()

    private val _isRestoringFromCloud = MutableStateFlow(false)
    val isRestoringFromCloud: StateFlow<Boolean> = _isRestoringFromCloud.asStateFlow()

    private val _showFreshInstallRestorePrompt = MutableStateFlow(false)
    val showFreshInstallRestorePrompt: StateFlow<Boolean> = _showFreshInstallRestorePrompt.asStateFlow()

    private val _adminLiveOrderAlertState = MutableStateFlow(AdminLiveOrderAlertState())
    val adminLiveOrderAlertState: StateFlow<AdminLiveOrderAlertState> = _adminLiveOrderAlertState.asStateFlow()

    private val locallySubmittedOrderIds: MutableSet<String> = LiveSyncStatusRegistry.locallySubmittedOrderIds
    private val alertedOrderIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val inFlightStockTxProductIds: MutableSet<String> = LiveSyncStatusRegistry.inFlightProductIds
    private var firebaseAuthListener: FirebaseAuth.AuthStateListener? = null

    // Real-Time Arokya Stock Monitoring Service (navigation badges + threshold alerts)
    val stockMonitoringService = com.example.data.stock.StockMonitoringService()
    val stockAlertState: StateFlow<com.example.data.stock.StockMonitoringState> = stockMonitoringService.state

    // Real-Time Crate & Unit Stock Flow Visualizer (order deductions + supplier inward additions)
    val stockFlowSnapshot: StateFlow<com.example.data.stock.StockFlowSnapshot> = combine(
        combine(products, orderItems, purchaseItems) { prodList, oItems, pItems ->
            Triple(prodList, oItems, pItems)
        },
        combine(orders, purchases, vanInventories, stockAlertState) { orderList, purchaseList, vanList, alertState ->
            StockFlowAuxInputs(orderList, purchaseList, vanList, alertState)
        }
    ) { (prodList, oItems, pItems), aux ->
        com.example.data.stock.StockFlowVisualizerEngine.computeSnapshot(
            products = prodList,
            orderItems = oItems,
            purchaseItems = pItems,
            orders = aux.orders,
            purchases = aux.purchases,
            vanInventories = aux.vans,
            thresholdCrates = aux.alertState.thresholdCrates,
            isRealtimeActive = aux.alertState.isRealtimeActive
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.data.stock.StockFlowSnapshot()
    )

    // Daily Cash Closing Summary Repository (Firestore-aggregated sales & expenses)
    val firestoreCashClosingRepository = com.example.data.firestore.FirestoreCashClosingRepository(application)
    val cashClosingSummaryState: StateFlow<com.example.data.firestore.CashClosingSummaryUiState> =
        firestoreCashClosingRepository.uiState

    private val _inwardSyncState = MutableStateFlow<SupplierInwardSyncState>(SupplierInwardSyncState.Idle)
    val inwardSyncState: StateFlow<SupplierInwardSyncState> = _inwardSyncState.asStateFlow()

    // Google Sheets Live Orders Mirror & Apps Script Webhook (Zero OAuth)
    val googleSheetsSyncRepository = com.example.data.sheets.GoogleSheetsSyncRepository(application)

    private val _sheetWebhookUrl = MutableStateFlow(googleSheetsSyncRepository.getSheetWebhookUrl())
    val sheetWebhookUrl: StateFlow<String> = _sheetWebhookUrl.asStateFlow()

    private val _googleSheetsWorkbook = MutableStateFlow(googleSheetsSyncRepository.getSavedWorkbook())
    val googleSheetsWorkbook: StateFlow<com.example.data.sheets.GoogleSheetsWorkbookConfig?> = _googleSheetsWorkbook.asStateFlow()

    // Start as NeedsSetup (OPTIONAL_STANDBY) until a real verification or sync succeeds.
    private val _googleSheetsState = MutableStateFlow<com.example.data.sheets.GoogleSheetsConnectionState>(
        com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup
    )
    val googleSheetsState: StateFlow<com.example.data.sheets.GoogleSheetsConnectionState> = _googleSheetsState.asStateFlow()

    private val _syncedSheetOrderIds = MutableStateFlow(googleSheetsSyncRepository.getSyncedOrderIds())
    val syncedSheetOrderIds: StateFlow<Set<String>> = _syncedSheetOrderIds.asStateFlow()

    private val _isSheetSyncing = MutableStateFlow(false)
    val isSheetSyncing: StateFlow<Boolean> = _isSheetSyncing.asStateFlow()

    private val _dailyClosingSheetsSyncState = MutableStateFlow<DailyClosingSheetsSyncState>(
        if (googleSheetsSyncRepository.getSavedWorkbook() != null || _sheetWebhookUrl.value.isNotBlank()) {
            DailyClosingSheetsSyncState.Idle
        } else {
            DailyClosingSheetsSyncState.NeedsSetup
        }
    )
    val dailyClosingSheetsSyncState: StateFlow<DailyClosingSheetsSyncState> = _dailyClosingSheetsSyncState.asStateFlow()

    fun reportSheetsAuthError(message: String) {
        _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
            message = message,
            workbook = _googleSheetsWorkbook.value
        )
    }

    fun reportDriveAuthError(message: String) {
        _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
            message = message,
            folder = googleDriveBackupRepository.getSavedFolder()
        )
    }

    fun saveSheetWebhookUrl(rawUrl: String) {
        val clean = rawUrl.trim()
        val updatedWb = googleSheetsSyncRepository.saveSheetWebhookUrl(clean)
        _sheetWebhookUrl.value = googleSheetsSyncRepository.getSheetWebhookUrl()
        _googleSheetsWorkbook.value = updatedWb
        if (clean.isNotBlank() && !clean.equals(com.example.data.sheets.GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true) && updatedWb != null) {
            // Stay NeedsSetup (OPTIONAL_STANDBY) until Test & Sync genuinely verifies the webhook.
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup
            if (_dailyClosingSheetsSyncState.value is DailyClosingSheetsSyncState.NeedsSetup) {
                _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Idle
            }
            viewModelScope.launch {
                if (isFirebaseCloudSyncAllowed()) {
                    firestoreSyncManager.saveGoogleSheetsConfig(
                        config = updatedWb,
                        driveFolder = googleDriveBackupRepository.getSavedFolder(),
                        appVersion = com.example.BuildConfig.VERSION_NAME
                    )
                }
            }
            _uiMessage.value = UiMessage.Success("Apps Script Webhook URL saved. Tap 'Test & Sync' to verify.")
        } else {
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup
            _uiMessage.value = UiMessage.Info("Sheet Webhook URL cleared; Google Sheets sync is in OPTIONAL_STANDBY.")
        }
    }

    fun testSheetWebhookUrl(overrideUrl: String? = null) {
        val target = (overrideUrl ?: _sheetWebhookUrl.value).trim()
        if (target.isBlank()) {
            _uiMessage.value = UiMessage.Info("Webhook URL is blank; Sheets sync skips silently without errors.")
            return
        }
        viewModelScope.launch {
            _isSheetSyncing.value = true
            try {
                val res = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    googleSheetsSyncRepository.testWebhookConnection(target)
                }
                if (res == null) {
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                        message = "Webhook check timed out after 10s. Local records are safe.",
                        workbook = _googleSheetsWorkbook.value
                    )
                    _uiMessage.value = UiMessage.Error("Google Sheets webhook timed out after 10s")
                } else if (res.isSuccess) {
                    val info = res.getOrThrow()
                    val wb = googleSheetsSyncRepository.saveSheetWebhookUrl(target)
                    _sheetWebhookUrl.value = target
                    _googleSheetsWorkbook.value = wb
                    if (wb != null) {
                        _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(
                            workbook = wb,
                            lastSyncAt = System.currentTimeMillis(),
                            latencyMs = info.latencyMs
                        )
                    }
                    _uiMessage.value = UiMessage.Success("Apps Script Webhook verified (${info.latencyMs}ms, HTTP ${info.statusCode})!")
                } else {
                    val msg = res.exceptionOrNull()?.localizedMessage ?: "Webhook check failed"
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                        message = msg,
                        workbook = _googleSheetsWorkbook.value
                    )
                    _uiMessage.value = UiMessage.Error("Webhook test failed: $msg")
                }
            } finally {
                _isSheetSyncing.value = false
            }
        }
    }

    /**
     * Single serialized manual sync entry point for the Google Sheets Webhook card.
     * Saves the URL, runs sync under a strict 10-second timeout, and always resets
     * `_isSheetSyncing` and `_googleSheetsState` so the button never spins infinitely.
     */
    fun testAndSyncSheetWebhookNow(rawUrl: String) {
        val target = rawUrl.trim()
        saveSheetWebhookUrl(target)
        if (target.isBlank()) return
        if (_isSheetSyncing.value) return
        viewModelScope.launch {
            _isSheetSyncing.value = true
            try {
                val completed = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    syncOrdersWithGoogleSheetNowInternal(silent = false)
                }
                if (completed == null) {
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                        message = "Sync timed out after 10s. Local records are safe.",
                        workbook = _googleSheetsWorkbook.value
                    )
                    _uiMessage.value = UiMessage.Error("Google Sheets sync timed out after 10s")
                }
            } finally {
                _isSheetSyncing.value = false
                if (_googleSheetsState.value is com.example.data.sheets.GoogleSheetsConnectionState.Syncing ||
                    _googleSheetsState.value is com.example.data.sheets.GoogleSheetsConnectionState.Connecting
                ) {
                    val wb = _googleSheetsWorkbook.value
                    _googleSheetsState.value = if (wb != null) {
                        com.example.data.sheets.GoogleSheetsConnectionState.Connected(wb)
                    } else {
                        com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup
                    }
                }
            }
        }
    }

    private val _completedOrderHistoryState = MutableStateFlow(CompletedOrderHistoryUiState())
    val completedOrderHistoryState: StateFlow<CompletedOrderHistoryUiState> = _completedOrderHistoryState.asStateFlow()

    // Automatic In-App OTA Update Manager
    private val otaUpdateManager = OtaUpdateManager(application)
    val otaUpdateUiState: StateFlow<OtaUpdateUiState> = otaUpdateManager.uiState
    val isCheckingOtaUpdate: StateFlow<Boolean> = otaUpdateManager.isChecking

    fun checkForAppUpdate(force: Boolean = false) {
        viewModelScope.launch {
            val res = otaUpdateManager.checkForUpdates(force = force)
            if (force) {
                res.onSuccess { hasUpdate ->
                    if (!hasUpdate) {
                        _uiMessage.value = UiMessage.Success(
                            "VJ Agency is up to date (v${com.example.BuildConfig.VERSION_NAME} • ${com.example.BuildConfig.VERSION_CODE})."
                        )
                    }
                }.onFailure { err ->
                    _uiMessage.value = UiMessage.Info(
                        "Unable to check for updates right now: ${err.localizedMessage ?: "Offline"}"
                    )
                }
            }
        }
    }

    fun startOtaUpdate(info: OtaReleaseInfo) {
        otaUpdateManager.startDownloadAndInstall(info)
    }

    fun cancelOtaDownload() {
        otaUpdateManager.cancelDownload()
    }

    fun installDownloadedOtaApk(info: OtaReleaseInfo, apkFile: java.io.File) {
        otaUpdateManager.launchPackageInstaller(info, apkFile)
    }

    fun openOtaInstallSettings() {
        otaUpdateManager.openUnknownSourcesSettings()
    }

    fun dismissOtaUpdateDialog() {
        otaUpdateManager.dismissDialog()
    }

    fun onOtaHostResume() {
        otaUpdateManager.onHostResume()
    }

    // Google Drive Cloud Auto-Backup & In-App Snapshot Restore
    val googleDriveBackupRepository = com.example.data.drive.GoogleDriveBackupRepository(application)

    private val _googleDriveState = MutableStateFlow(googleDriveBackupRepository.buildRestoredInitialState())
    val googleDriveState: StateFlow<com.example.data.drive.GoogleDriveBackupState> = _googleDriveState.asStateFlow()

    private val _driveBackupRevisions = MutableStateFlow<List<com.example.data.drive.DriveBackupRevision>>(emptyList())
    val driveBackupRevisions: StateFlow<List<com.example.data.drive.DriveBackupRevision>> = _driveBackupRevisions.asStateFlow()

    private val _isDriveWorking = MutableStateFlow(false)
    val isDriveWorking: StateFlow<Boolean> = _isDriveWorking.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(googleDriveBackupRepository.isAutoBackupEnabled())
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _lastRestoreReport = MutableStateFlow<com.example.data.drive.BackupRestoreReport?>(null)
    val lastRestoreReport: StateFlow<com.example.data.drive.BackupRestoreReport?> = _lastRestoreReport.asStateFlow()

    private var sheetsPollingJob: Job? = null
    private var cloudHeartbeatJob: Job? = null
    private var cloudRecoveryJob: Job? = null
    private var repoOrdersSnapshotJob: Job? = null
    private var repoProductsSnapshotJob: Job? = null
    private var repoVanInventorySnapshotJob: Job? = null
    @Volatile
    private var lastCloudRecoveryAtMs: Long = 0L

    private val _liveSnapshotStatus = MutableStateFlow(LiveSnapshotSyncStatus())
    val liveSnapshotStatus: StateFlow<LiveSnapshotSyncStatus> = _liveSnapshotStatus.asStateFlow()

    private val _cloudWatchdogState = MutableStateFlow(CloudAlwaysOnlineWatchdogState())
    val cloudWatchdogState: StateFlow<CloudAlwaysOnlineWatchdogState> = _cloudWatchdogState.asStateFlow()

    private val networkMonitor = com.example.util.NetworkConnectivityMonitor(
        context = application,
        onNetworkReconnectOrSwitch = { transport ->
            Log.i("AgencyViewModel", "Network transition ($transport): triggering Always-Online cloud self-healing")
            ensureAllCloudServersOnline(reason = "NETWORK_SWITCH", forcePing = true)
        }
    )
    val networkTransportLabel: StateFlow<String> = networkMonitor.transportLabel

    private val _isTestingPing = MutableStateFlow(false)
    val isTestingPing: StateFlow<Boolean> = _isTestingPing.asStateFlow()

    private val _isPlaceholderGoogleServices = MutableStateFlow(
        com.example.data.firestore.isPlaceholderGoogleServices(application)
    )
    val isPlaceholderGoogleServices: StateFlow<Boolean> = _isPlaceholderGoogleServices.asStateFlow()

    private val _lastFirestoreSyncError = MutableStateFlow<String?>(null)
    val lastFirestoreSyncError: StateFlow<String?> = _lastFirestoreSyncError.asStateFlow()

    fun showCloudAuthNotice(message: String, isError: Boolean = false) {
        _uiMessage.value = if (isError) UiMessage.Error(message) else UiMessage.Info(message)
    }

    private val cloudMigrationManager = com.example.data.firestore.CloudMigrationManager(
        context = application,
        database = database,
        firestoreSyncManager = firestoreSyncManager,
        googleSheetsRepository = googleSheetsSyncRepository
    )
    val cloudMigrationState: StateFlow<com.example.data.firestore.CloudMigrationState> =
        cloudMigrationManager.state

    private val _cloudMigrationPreview =
        MutableStateFlow<com.example.data.firestore.CloudMigrationPreviewSummary?>(null)
    val cloudMigrationPreview: StateFlow<com.example.data.firestore.CloudMigrationPreviewSummary?> =
        _cloudMigrationPreview.asStateFlow()

    private val _isPreviewingMigration = MutableStateFlow(false)
    val isPreviewingMigration: StateFlow<Boolean> = _isPreviewingMigration.asStateFlow()

    fun clearMigrationPreview() {
        _cloudMigrationPreview.value = null
    }

    fun previewLocalToCloudMigration() {
        val admin = _activeAdminSession.value
        val hasCloudAdmin = _firebaseAuthRoleState.value.role == FirebaseAuthenticatedRole.ADMIN
        if ((admin == null || admin.role != UserRole.ADMIN) && !hasCloudAdmin) {
            _uiMessage.value = UiMessage.Error("Only signed-in Admin can preview Local-to-Cloud migration.")
            return
        }
        if (!isFirebaseCloudSyncAllowed()) {
            _uiMessage.value = UiMessage.Error(
                "Sign in with a verified Admin Google account first to preview Cloud Firestore migration."
            )
            return
        }
        if (_isPreviewingMigration.value || cloudMigrationState.value.isRunning) return
        viewModelScope.launch {
            _isPreviewingMigration.value = true
            try {
                val res = cloudMigrationManager.previewLocalToCloudMigration(isAdminCaller = true)
                res.onSuccess { summary ->
                    _cloudMigrationPreview.value = summary
                    _uiMessage.value = UiMessage.Info(
                        "Preview ready: ${summary.totalNewToUpload} new, ${summary.totalMatchingUpToDate} matching, ${summary.totalConflicting} local-newer conflict(s)."
                    )
                }.onFailure { err ->
                    _uiMessage.value = UiMessage.Error(err.localizedMessage ?: "Failed to preview cloud migration")
                }
            } finally {
                _isPreviewingMigration.value = false
            }
        }
    }

    fun triggerOneTimeCloudMigration(retryFailedOnly: Boolean = false) {
        val admin = _activeAdminSession.value
        val hasCloudAdmin = _firebaseAuthRoleState.value.role == FirebaseAuthenticatedRole.ADMIN
        if ((admin == null || admin.role != UserRole.ADMIN) && !hasCloudAdmin) {
            _uiMessage.value = UiMessage.Error("Only signed-in Admin can run Local-to-Cloud migration.")
            return
        }
        if (!isFirebaseCloudSyncAllowed()) {
            _uiMessage.value = UiMessage.Error(
                "Sign in with a verified Admin Google account first to migrate local Room data to Cloud Firestore."
            )
            return
        }
        if (cloudMigrationState.value.isRunning) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                cloudMigrationManager.migrateAllLocalToCloud(
                    retryFailedOnly = retryFailedOnly,
                    actorEmail = _firebaseUserEmail.value,
                    isAdminCaller = true
                )
            }
            if (result.errorMessage != null) {
                _uiMessage.value = UiMessage.Error(result.errorMessage)
            } else if (result.totalFailed > 0) {
                _uiMessage.value = UiMessage.Info(
                    "Cloud migration finished: ${result.totalUploaded} uploaded, ${result.totalSkippedRemoteNewer} newer in cloud, ${result.totalFailed} failed."
                )
            } else {
                _uiMessage.value = UiMessage.Success(
                    "Cloud migration complete: ${result.totalUploaded} record(s) uploaded across ${result.completedCollections} collections."
                )
            }
            refetchProductCacheAuthoritative()
        }
    }

    val failedOutboxEvents: StateFlow<List<SyncOutboxEntity>> = outboxEvents
        .map { list -> list.filter { it.status == "FAILED" || it.firestoreStatus == "FAILED" } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private data class CloudAuthHealthInputs(
        val isPlaceholder: Boolean,
        val isSignedIn: Boolean,
        val email: String,
        val isEmailVerified: Boolean,
        val roleState: FirebaseAuthRoleState
    )

    private data class CloudServerHealthInputs(
        val isOnline: Boolean,
        val watchdog: CloudAlwaysOnlineWatchdogState,
        val listenerCount: Int,
        val telemetry: com.example.data.service.CloudTelemetrySnapshot
    )

    private data class CloudIntegrationHealthInputs(
        val outbox: List<SyncOutboxEntity>,
        val vmError: String?,
        val cashState: com.example.data.firestore.CashClosingSummaryUiState,
        val driveState: com.example.data.drive.GoogleDriveBackupState,
        val sheetsState: com.example.data.sheets.GoogleSheetsConnectionState,
        val webhookUrl: String
    )

    private val lastRecordedDiagnosticState =
        java.util.concurrent.atomic.AtomicReference<com.example.data.firestore.CloudDiagnosticState?>(null)

    val cloudSyncHealth: StateFlow<com.example.data.firestore.CloudSyncHealthSnapshot> = combine(
        combine(
            _isPlaceholderGoogleServices,
            _isFirebaseCloudSignedIn,
            _firebaseUserEmail,
            _isFirebaseAccountEmailVerified,
            _firebaseAuthRoleState
        ) { isPlaceholder, isSignedIn, email, emailVerified, roleState ->
            CloudAuthHealthInputs(isPlaceholder, isSignedIn, email, emailVerified, roleState)
        },
        combine(
            networkMonitor.isNetworkOnline,
            _cloudWatchdogState,
            com.example.data.service.CloudSyncTelemetryStore.snapshot
        ) { isOnline, watchdog, telemetry ->
            CloudServerHealthInputs(
                isOnline = isOnline,
                watchdog = watchdog,
                listenerCount = maxOf(watchdog.activeListenerCount, firestoreSyncManager.activeListenerCount),
                telemetry = telemetry
            )
        },
        combine(
            outboxEvents,
            _lastFirestoreSyncError,
            cashClosingSummaryState,
            combine(_googleDriveState, _googleSheetsState, _sheetWebhookUrl) { d, s, w -> Triple(d, s, w) }
        ) { outbox, vmError, cashState, (driveState, sheetsState, webhookUrl) ->
            CloudIntegrationHealthInputs(
                outbox = outbox,
                vmError = vmError,
                cashState = cashState,
                driveState = driveState,
                sheetsState = sheetsState,
                webhookUrl = webhookUrl
            )
        }
    ) { authInputs, serverInputs, integrationInputs ->
        val roleAllowsSync = authInputs.roleState.role == FirebaseAuthenticatedRole.ADMIN ||
            authInputs.roleState.role == FirebaseAuthenticatedRole.EMPLOYEE ||
            authInputs.roleState.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN

        val outbox = integrationInputs.outbox
        val fsPending = outbox.count { it.firestoreStatus == "PENDING" || it.firestoreStatus == "RETRY" }
        val fsFailed = outbox.count { it.firestoreStatus == "FAILED" }
        val sheetsPending = outbox.count { it.sheetsStatus == "PENDING" || it.sheetsStatus == "RETRY" }
        val sheetsFailed = outbox.count { it.sheetsStatus == "FAILED" }

        // Isolate Firestore failures strictly from optional Google Sheets webhook errors
        val latestFsOutboxErr = outbox.firstOrNull { event ->
            (event.firestoreStatus == "FAILED" || event.firestoreStatus == "RETRY") &&
                !event.lastError.isNullOrBlank() &&
                !event.lastError.trim().startsWith("Sheets:")
        }?.lastError
        val listenerOrProbeErr = serverInputs.telemetry.lastListenerError
            ?: serverInputs.telemetry.lastProbeError
        val combinedFsErr = listenerOrProbeErr ?: integrationInputs.vmError ?: latestFsOutboxErr
        val combinedErrCode = serverInputs.telemetry.lastListenerErrorCode
            ?: serverInputs.telemetry.lastProbeErrorCode
            ?: com.example.data.firestore.extractErrorCodeFromMessage(combinedFsErr)

        val financialEventTypes = setOf(
            "ORDER_CONFIRMED",
            "ORDER_CREATED",
            "CASH_COLLECTION",
            "CASH_COLLECTION_CREATED",
            "DAILY_CLOSING_LOCKED",
            "DAILY_CLOSING_VERIFIED",
            "REPLACEMENT_REQUESTED",
            "REPLACEMENT_APPROVED",
            "REPLACEMENT_DECISION",
            "AROKYA_PURCHASE_RECEIVED",
            "SUPPLIER_UPSERT"
        )
        val financePending = outbox.count {
            it.eventType in financialEventTypes &&
                (it.firestoreStatus == "PENDING" || it.firestoreStatus == "RETRY")
        }
        val financeFailed = outbox.count {
            it.eventType in financialEventTypes && it.firestoreStatus == "FAILED"
        }
        val cashErr = (integrationInputs.cashState as? com.example.data.firestore.CashClosingSummaryUiState.Error)?.message
        val cashLive = (integrationInputs.cashState as? com.example.data.firestore.CashClosingSummaryUiState.Success)
            ?.isFirestoreLive == true

        val (driveStatus, driveDetail) = when (val ds = integrationInputs.driveState) {
            is com.example.data.drive.GoogleDriveBackupState.IdleBackedUp ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_CONNECTED to
                    "Connected (${ds.folder.folderName} • ${ds.recordCount} records)"
            is com.example.data.drive.GoogleDriveBackupState.BackingUp ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_CONNECTED to
                    "Backup running..."
            is com.example.data.drive.GoogleDriveBackupState.Restoring ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_CONNECTED to
                    "Restoring ${ds.fileName}..."
            is com.example.data.drive.GoogleDriveBackupState.Connecting ->
                com.example.data.firestore.OptionalIntegrationStatus.OPTIONAL_STANDBY to
                    "Connecting optional Google Drive backup..."
            is com.example.data.drive.GoogleDriveBackupState.Error ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_ERROR to
                    "Optional backup error: ${ds.message}"
            is com.example.data.drive.GoogleDriveBackupState.NeedsSetup ->
                com.example.data.firestore.OptionalIntegrationStatus.OPTIONAL_STANDBY to
                    "Optional — Not linked (standby)"
        }

        val hasWebhook = integrationInputs.webhookUrl.isNotBlank()
        val (sheetsStatus, sheetsDetail) = when (val ss = integrationInputs.sheetsState) {
            is com.example.data.sheets.GoogleSheetsConnectionState.Connected ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_CONNECTED to
                    if (hasWebhook) {
                        "Connected (${ss.workbook.spreadsheetTitle} + Webhook)"
                    } else {
                        "Connected (${ss.workbook.spreadsheetTitle})"
                    }
            is com.example.data.sheets.GoogleSheetsConnectionState.Syncing ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_CONNECTED to
                    "Syncing ${ss.workbook.spreadsheetTitle}..."
            is com.example.data.sheets.GoogleSheetsConnectionState.Connecting ->
                com.example.data.firestore.OptionalIntegrationStatus.OPTIONAL_STANDBY to
                    "Connecting optional Google Sheets..."
            is com.example.data.sheets.GoogleSheetsConnectionState.Error ->
                com.example.data.firestore.OptionalIntegrationStatus.CONFIGURED_ERROR to
                    "Optional Sheets error: ${ss.message}"
            is com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup ->
                if (hasWebhook) {
                    com.example.data.firestore.OptionalIntegrationStatus.OPTIONAL_STANDBY to
                        "Webhook URL configured — pending verification"
                } else {
                    com.example.data.firestore.OptionalIntegrationStatus.OPTIONAL_STANDBY to
                        "Optional — Not configured (standby)"
                }
        }

        val isInitialConnecting = serverInputs.watchdog.isRecovering ||
            authInputs.roleState.role == FirebaseAuthenticatedRole.RESOLVING ||
            !_cloudDirectoryChecked.value
        val hasServerSnap = serverInputs.telemetry.hasServerConfirmedSnapshot
        val signInUnavailableReason = com.example.util.GoogleSignInHelper.getGoogleSignInAvailabilityReason(getApplication())

        val snapshot = com.example.data.firestore.computeCloudSyncHealthSnapshot(
            firebaseConfigured = isFirebaseConfigured(),
            isPlaceholderConfig = authInputs.isPlaceholder,
            projectId = com.example.data.firestore.resolveConfiguredFirebaseProjectId(getApplication()),
            isGoogleSignedIn = authInputs.isSignedIn,
            signedInEmail = authInputs.email,
            isEmailVerified = authInputs.isEmailVerified,
            isRoleAuthorized = roleAllowsSync,
            roleLabel = authInputs.roleState.role.name,
            isNetworkOnline = serverInputs.isOnline,
            activeListenerCount = serverInputs.listenerCount,
            hasServerConfirmedSnapshot = hasServerSnap,
            isCacheOnlySnapshot = !hasServerSnap,
            lastServerReadAtMs = serverInputs.telemetry.lastServerReadAtMs,
            lastServerWriteAtMs = serverInputs.telemetry.lastServerWriteAtMs,
            firestorePendingCount = fsPending,
            firestoreFailedCount = fsFailed,
            sheetsPendingCount = sheetsPending,
            sheetsFailedCount = sheetsFailed,
            lastFailureReason = combinedFsErr,
            isGoogleSignInAvailable = signInUnavailableReason == null,
            googleSignInUnavailableReason = signInUnavailableReason,
            lastErrorCode = combinedErrCode,
            isInitialSyncConnecting = isInitialConnecting,
            financePendingCount = financePending,
            financeFailedCount = financeFailed,
            financeError = cashErr,
            financeIsLive = cashLive && hasServerSnap,
            driveIntegrationStatus = driveStatus,
            driveDetail = driveDetail,
            sheetsIntegrationStatus = sheetsStatus,
            sheetsDetail = sheetsDetail
        )
        val prevState = lastRecordedDiagnosticState.getAndSet(snapshot.diagnosticState)
        if (prevState != null && prevState != snapshot.diagnosticState) {
            val recoveryLabel = when {
                snapshot.diagnosticState == com.example.data.firestore.CloudDiagnosticState.LIVE -> "RECOVERED"
                snapshot.diagnosticState == com.example.data.firestore.CloudDiagnosticState.OFFLINE -> "WAITING_NETWORK"
                snapshot.diagnosticState == com.example.data.firestore.CloudDiagnosticState.CONNECTING -> "RECONNECTING"
                else -> "PENDING_RECOVERY"
            }
            com.example.data.service.CloudSyncTelemetryStore.recordHealthTransition(
                previousState = prevState.label,
                newState = snapshot.diagnosticState.label,
                reason = snapshot.detail,
                errorCode = snapshot.errorCode,
                recoveryResult = recoveryLabel
            )
        }
        snapshot
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = run {
            val initialSignInReason = com.example.util.GoogleSignInHelper.getGoogleSignInAvailabilityReason(application)
            com.example.data.firestore.computeCloudSyncHealthSnapshot(
                firebaseConfigured = com.example.data.firestore.ensureFirebaseAppsInitialized(application).isNotEmpty(),
                isPlaceholderConfig = _isPlaceholderGoogleServices.value,
                projectId = com.example.data.firestore.resolveConfiguredFirebaseProjectId(application),
                isGoogleSignedIn = false,
                signedInEmail = "",
                isEmailVerified = false,
                isRoleAuthorized = false,
                roleLabel = FirebaseAuthenticatedRole.UNAUTHENTICATED.name,
                isNetworkOnline = networkMonitor.isNetworkOnline.value,
                activeListenerCount = 0,
                hasServerConfirmedSnapshot = false,
                isGoogleSignInAvailable = initialSignInReason == null,
                googleSignInUnavailableReason = initialSignInReason
            )
        }
    )

    fun recheckCloudConnection() {
        if (_isTestingPing.value) return
        viewModelScope.launch {
            _isTestingPing.value = true
            try {
                networkMonitor.refreshSnapshot()
                if (com.example.data.firestore.isPlaceholderGoogleServices(getApplication())) {
                    _isPlaceholderGoogleServices.value = true
                    _isFirestoreConnected.value = false
                    _uiMessage.value = UiMessage.Info(
                        "Placeholder google-services detected (${com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID})."
                    )
                    return@launch
                }
                if (!isFirebaseConfigured()) {
                    _isFirestoreConnected.value = false
                    _uiMessage.value = UiMessage.Info("FirebaseApp is not initialized. Local Room storage only.")
                    return@launch
                }
                if (!isFirebaseCloudSyncAllowed()) {
                    refreshCloudAuthorizationStatus()
                    return@launch
                }
                if (!networkMonitor.isNetworkOnline.value) {
                    _isFirestoreConnected.value = false
                    _uiMessage.value = UiMessage.Info("Device offline • Queued local writes will flush automatically when online.")
                    return@launch
                }
                val completed = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                    firestoreSyncManager.ensureNetworkEnabled()
                    startCloudRealtimeSyncChannels()
                    val userEmail = _firebaseUserEmail.value
                    val roleName = _firebaseAuthRoleState.value.role.name
                    val probe = firestoreSyncManager.runServerReadWriteProbe(email = userEmail, roleLabel = roleName)
                    val outboxRes = syncPendingOutboxWithFirestoreInternal()
                    flushLocalOrdersToFirestoreInternal()
                    firestoreCashClosingRepository.refreshOnce()
                    refetchProductCacheAuthoritative()
                    _isFirestoreConnected.value = probe.isFullyVerified && firestoreSyncManager.isConnected
                    _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                        lastHeartbeatAtMs = System.currentTimeMillis(),
                        activeListenerCount = firestoreSyncManager.activeListenerCount,
                        lastRecoveryReason = "MANUAL_RECHECK"
                    )
                    if (probe.isFullyVerified && outboxRes.failedCount == 0) {
                        _lastFirestoreSyncError.value = null
                        _uiMessage.value = UiMessage.Success(
                            "Server read & write verified (${probe.latencyMs}ms) • ${firestoreSyncManager.activeListenerCount}/12 streams live"
                        )
                    } else {
                        val errMsg = listOfNotNull(probe.errorCode, probe.errorMessage)
                            .joinToString(": ")
                            .ifBlank { outboxRes.message }
                        _lastFirestoreSyncError.value = errMsg
                        _uiMessage.value = UiMessage.Error("Recheck detected issue: $errMsg")
                    }
                }
                if (completed == null) {
                    _uiMessage.value = UiMessage.Info("Connection recheck timed out after 12s. Local Room remains active.")
                }
            } finally {
                _isTestingPing.value = false
            }
        }
    }

    fun runAdminLegacyTimestampBackfill() {
        if (_activeAdminSession.value == null) {
            _uiMessage.value = UiMessage.Error("Only Admin can run legacy timestamp backfill.")
            return
        }
        viewModelScope.launch {
            _uiMessage.value = UiMessage.Info("Scanning legacy shops & van_inventory timestamps...")
            val res = firestoreSyncManager.backfillLegacyUpdatedAtLong()
            res.onSuccess { (updated, skipped) ->
                _uiMessage.value = UiMessage.Success("Legacy backfill complete: updated $updated, skipped $skipped.")
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error("Legacy backfill failed: ${err.localizedMessage ?: err.message}")
            }
        }
    }

    fun retryFailedOutboxEvents() {
        viewModelScope.launch {
            val resetCount = withContext(Dispatchers.IO) {
                repository.retryFailedOutboxEvents()
            }
            if (resetCount <= 0) {
                _uiMessage.value = UiMessage.Info("No failed outbox events waiting for retry.")
                return@launch
            }
            if (!isFirebaseCloudSyncAllowed() || !networkMonitor.isNetworkOnline.value) {
                _uiMessage.value = UiMessage.Info(
                    "Re-queued $resetCount failed event(s). They will flush when authorized and online."
                )
                return@launch
            }
            val result = syncPendingOutboxWithFirestoreInternal()
            if (result.failedCount == 0) {
                _lastFirestoreSyncError.value = null
                _uiMessage.value = UiMessage.Success("Retried $resetCount event(s): all committed to Cloud Firestore.")
            } else {
                _uiMessage.value = UiMessage.Error(result.message)
            }
        }
    }

    private fun isFirebaseCloudSyncAllowed(): Boolean {
        val placeholder = com.example.data.firestore.isPlaceholderGoogleServices(getApplication())
        _isPlaceholderGoogleServices.value = placeholder
        if (!isFirebaseConfigured() || placeholder) return false
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return false
        if (!user.isEmailVerified) return false
        val role = _firebaseAuthRoleState.value.role
        return role == FirebaseAuthenticatedRole.ADMIN ||
            role == FirebaseAuthenticatedRole.EMPLOYEE ||
            role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN
    }

    fun testCloudPing() {
        if (_isTestingPing.value) return
        viewModelScope.launch {
            _isTestingPing.value = true
            try {
                if (com.example.data.firestore.isPlaceholderGoogleServices(getApplication())) {
                    _isPlaceholderGoogleServices.value = true
                    _isFirestoreConnected.value = false
                    _uiMessage.value = UiMessage.Info(
                        "Placeholder google-services detected (${com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID}). Replace google-services.json for Cloud Firestore."
                    )
                    return@launch
                }
                if (!isFirebaseConfigured()) {
                    _isFirestoreConnected.value = false
                    _uiMessage.value = UiMessage.Info(
                        "FirebaseApp is not initialized. Local Room storage only; cross-device sync is disabled."
                    )
                    return@launch
                }
                if (!isFirebaseCloudSyncAllowed()) {
                    _isFirestoreConnected.value = false
                    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
                    val signInUnavailable = com.example.util.GoogleSignInHelper.getGoogleSignInAvailabilityReason(getApplication())
                    val reason = when {
                        user == null && signInUnavailable != null ->
                            "Firebase configured, but Google Sign-In is unavailable: $signInUnavailable"
                        user == null ->
                            "Cloud sync paused: Google sign-in required. Local PIN login does not authorize Cloud Firestore."
                        !user.isEmailVerified ->
                            "Google account '${user.email.orEmpty()}' email is not verified. Cloud Firestore access blocked."
                        else ->
                            "Signed-in Gmail '${user.email.orEmpty()}' is not registered as active Admin or Staff in Firestore."
                    }
                    _uiMessage.value = UiMessage.Info(reason)
                    return@launch
                }
                val pingCompleted = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    firestoreSyncManager.ensureNetworkEnabled()
                    val latency = firestoreSyncManager.measureFirestorePingLatency()
                    _isFirestoreConnected.value = firestoreSyncManager.isConnected
                    _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                        lastHeartbeatAtMs = System.currentTimeMillis(),
                        activeListenerCount = firestoreSyncManager.activeListenerCount
                    )
                    _uiMessage.value = UiMessage.Success(
                        "Ping: Cloud Firestore (default) ${latency}ms • ${if (firestoreSyncManager.isConnected) "Connected (${firestoreSyncManager.activeListenerCount}/12 streams)" else "Standby"}"
                    )
                }
                if (pingCompleted == null) {
                    _uiMessage.value = UiMessage.Info("Firestore ping timed out after 10s. Local Room storage remains active.")
                }
            } finally {
                _isTestingPing.value = false
            }
        }
    }

    /**
     * Unified Always-Online cloud watchdog across Firebase Firestore, Google Sheets, and Google Drive.
     * Debounced to avoid storms on rapid network transitions while guaranteeing immediate recovery on
     * foreground resume, Wi-Fi/5G switches, 45-second heartbeats, and manual diagnostics.
     */
    fun ensureAllCloudServersOnline(
        reason: String,
        forcePing: Boolean = false,
        forceTokenRefresh: Boolean = false,
        showFeedback: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val isManual = reason == "MANUAL"
        if (isManual) {
            com.example.data.service.CloudSyncTelemetryStore.clearAutoRetryBreaker()
        } else if (com.example.data.service.CloudSyncTelemetryStore.isAutoRetryHalted(now)) {
            return
        }
        if (!isManual && !forceTokenRefresh && (now - lastCloudRecoveryAtMs) < 3_000L) {
            return
        }
        if (!isManual && cloudRecoveryJob?.isActive == true) {
            return
        }
        lastCloudRecoveryAtMs = now
        cloudRecoveryJob = viewModelScope.launch {
            _cloudWatchdogState.value = _cloudWatchdogState.value.copy(isRecovering = true)
            try {
                networkMonitor.refreshSnapshot()
                val firebaseReady = isFirebaseCloudSyncAllowed()
                val isPlaceholder = _isPlaceholderGoogleServices.value
                val webhookReady = _sheetWebhookUrl.value.isNotBlank()
                val deviceOnline = networkMonitor.isNetworkOnline.value

                if (!firebaseReady && !webhookReady) {
                    _isFirestoreConnected.value = false
                    _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                        isHeartbeatActive = false,
                        activeListenerCount = firestoreSyncManager.activeListenerCount,
                        lastRecoveryReason = when {
                            isPlaceholder -> "PLACEHOLDER_GOOGLE_SERVICES"
                            else -> "CLOUD_UNCONFIGURED"
                        },
                        isRecovering = false
                    )
                    if (showFeedback) {
                        _uiMessage.value = UiMessage.Info(
                            when {
                                isPlaceholder -> "Placeholder google-services detected (${com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID}). Local offline Room active."
                                else -> "Offline local mode active (Room database)."
                            }
                        )
                    }
                    return@launch
                }

                if (!deviceOnline) {
                    com.example.data.firestore.BackgroundOutboxSyncWorker.enqueueConnectedFlush(getApplication())
                    _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                        isHeartbeatActive = true,
                        activeListenerCount = firestoreSyncManager.activeListenerCount,
                        lastRecoveryReason = "OFFLINE_STANDBY",
                        isRecovering = false
                    )
                    if (showFeedback) {
                        _uiMessage.value = UiMessage.Info(
                            "Device offline • Local Room queue armed for instant cloud reconnect."
                        )
                    }
                    return@launch
                }

                // 1. Firebase Firestore self-healing (requires authenticated Firebase user)
                var listenersWereIncomplete = false
                if (firebaseReady) {
                    firestoreSyncManager.ensureNetworkEnabled()
                    val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
                    LiveSyncStatusRegistry.updateScope(isAdminScope, scopedStaffId, scopedRoute)
                    if (!LiveSyncStatusRegistry.SyncStatusStateFlow.value.isForegroundServiceRunning) {
                        LiveSyncForegroundService.start(getApplication(), reason = reason)
                    } else if (reason == "NETWORK_SWITCH" || isManual) {
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(getApplication(), reason = reason)
                    }
                    val expectedScopeKey = "$isAdminScope|$scopedStaffId|$scopedRoute"
                    listenersWereIncomplete = !firestoreSyncManager.areAllCoreListenersActive ||
                        firestoreSyncManager.activeSyncScopeKey != expectedScopeKey
                    if (listenersWereIncomplete) {
                        startCloudRealtimeSyncChannels()
                    }
                }
                val outboxRes = syncPendingOutboxWithFirestoreInternal()
                if (outboxRes.message.contains("PERMISSION_DENIED", ignoreCase = true)) {
                    _lastFirestoreSyncError.value = outboxRes.message
                }
                if (firebaseReady) {
                    flushLocalOrdersToFirestoreInternal()
                    // Zero periodic Source.SERVER pings on 45s HEARTBEAT ticks; only ping on manual, reconnect, or listener rebind.
                    if (forcePing || isManual || reason == "NETWORK_SWITCH" || listenersWereIncomplete) {
                        runCatching { firestoreSyncManager.measureFirestorePingLatency(allowServerFallbackToDefault = true) }
                    }
                    _isFirestoreConnected.value = firestoreSyncManager.isConnected
                    if (reason == "NETWORK_SWITCH" || isManual) {
                        refetchProductCacheAuthoritative()
                    }
                }

                // 2. Apps Script Sheet Webhook sync (skips cleanly if UNSET/blank)
                val refreshedTokenTs = _cloudWatchdogState.value.lastTokenRefreshAtMs
                if (webhookReady && !_isSheetSyncing.value && (reason == "NETWORK_SWITCH" || reason == "RESUME" || isManual)) {
                    syncOrdersWithGoogleSheetSilentlyIfReady()
                }

                val prev = _cloudWatchdogState.value
                val didReconnect = listenersWereIncomplete || reason != "HEARTBEAT"
                _cloudWatchdogState.value = prev.copy(
                    isHeartbeatActive = true,
                    lastHeartbeatAtMs = System.currentTimeMillis(),
                    consecutiveReconnectCount = if (didReconnect) prev.consecutiveReconnectCount + 1 else prev.consecutiveReconnectCount,
                    activeListenerCount = firestoreSyncManager.activeListenerCount,
                    lastTokenRefreshAtMs = refreshedTokenTs,
                    lastRecoveryReason = reason,
                    isRecovering = false
                )

                if (showFeedback) {
                    _uiMessage.value = UiMessage.Success(
                        "Live sync active • Firestore ${firestoreSyncManager.activeListenerCount}/12 streams"
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("AgencyViewModel", "ensureAllCloudServersOnline($reason) error: ${e.message}")
                _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                    activeListenerCount = firestoreSyncManager.activeListenerCount,
                    isRecovering = false
                )
            }
        }
    }

    init {
        runCatching { repository.attachFirestore(application) }
        // Clear any legacy quick-login auto-fill preference from previous builds
        runCatching {
            application.getSharedPreferences("vj_staff_quick_login", android.content.Context.MODE_PRIVATE)
                .edit().clear().apply()
        }
        viewModelScope.launch(Dispatchers.IO) {
            _deviceSecurityStatus.value = DeviceSecurityManager.initializeHardwareSecurity(application)
            repository.ensureCsvCatalogComplete()
            com.example.data.firestore.BackgroundOutboxSyncWorker.schedulePeriodicConnectedSync(application)
        }
        networkMonitor.start()

        val firebaseReady = isFirebaseConfigured()
        val initialCloudUser = if (firebaseReady) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else {
            null
        }
        _isFirebaseCloudSignedIn.value = initialCloudUser != null
        _isFirebaseAccountEmailVerified.value = initialCloudUser?.isEmailVerified == true
        _firebaseUserEmail.value = initialCloudUser?.email.orEmpty()

        val authListener = FirebaseAuth.AuthStateListener { auth ->
            val user = runCatching { auth.currentUser }.getOrNull()
            val signedIn = user != null
            val wasSignedIn = _isFirebaseCloudSignedIn.value
            val previousEmail = _firebaseUserEmail.value
            val newEmail = user?.email.orEmpty()
            _isFirebaseCloudSignedIn.value = signedIn
            _isFirebaseAccountEmailVerified.value = user?.isEmailVerified == true
            _firebaseUserEmail.value = newEmail
            if (user != null) {
                if (!wasSignedIn || !previousEmail.equals(newEmail, ignoreCase = true)) {
                    resetSelfDirectoryObservations()
                    startSelfAuthorizedEmailObserver(user)
                }
                resolveAndApplyFirebaseUserRole(user)
                if (!wasSignedIn) {
                    onFirebaseCloudAuthenticated(showFeedback = false)
                }
            } else {
                resetSelfDirectoryObservations()
                _matchedEmployeeForCloudEmail.value = null
                _isCloudEmailVerifiedForSync.value = false
                _isFirebaseAccountEmailVerified.value = false
                _firebaseAuthRoleState.value = FirebaseAuthRoleResolver.resolveRole(
                    uid = null,
                    email = null,
                    displayName = null
                )
                stopRepositorySnapshotCollectors()
                firestoreSyncManager.stopOperationalListeners()
                firestoreSyncManager.clearTelemetryOnSignOut()
                firestoreCashClosingRepository.stopObserving()
                _isFirestoreConnected.value = false
                _lastFirestoreSyncError.value = null
                _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                    isOrdersListenerActive = false
                )
                stockMonitoringService.setRealtimeActive(false)
            }
        }
        firebaseAuthListener = authListener
        if (firebaseReady) {
            runCatching { Firebase.auth.addAuthStateListener(authListener) }
        }

        if (initialCloudUser != null) {
            startSelfAuthorizedEmailObserver(initialCloudUser)
            resolveAndApplyFirebaseUserRole(initialCloudUser)
        }

        // Bridge 24/7 LiveSyncForegroundService telemetry & snapshot deltas cleanly into ViewModel UI state
        viewModelScope.launch {
            LiveSyncStatusRegistry.inboundRemoteOrders.collect { remoteOrder ->
                handleIncomingRemoteOrderAlert(remoteOrder)
            }
        }
        viewModelScope.launch {
            LiveSyncStatusRegistry.productSyncSignals.collect { signal ->
                if (signal.deleted) {
                    val curCart = _cartItems.value
                    if (curCart.any { it.product.id == signal.productId }) {
                        _cartItems.value = curCart.filterNot { it.product.id == signal.productId }
                    }
                } else {
                    signal.stockQty?.let { qty ->
                        stockMonitoringService.onRemoteProductStockChanged(
                            signal.productId,
                            qty,
                            isRealtimeActive = true
                        )
                    }
                    recalculateCartForRemoteProductUpdate(
                        productId = signal.productId,
                        productName = signal.productName,
                        sellingPrice = signal.sellingPrice,
                        mrp = signal.mrp,
                        purchaseCost = signal.purchaseCost,
                        stockQty = signal.stockQty,
                        updatedAt = signal.updatedAt
                    )
                }
            }
        }
        viewModelScope.launch {
            LiveSyncStatusRegistry.variantSyncSignals.collect { sig ->
                recalculateCartForRemoteVariantsUpdate(sig.productId, sig.variants)
            }
        }
        viewModelScope.launch {
            LiveSyncStatusRegistry.distinctUiStatusFlow.collect { fgsState ->
                if (fgsState.isForegroundServiceRunning) {
                    val cloudAuthorized = fgsState.isFirebaseAuthenticated && isFirebaseCloudSyncAllowed()
                    firestoreSyncManager.repoProductsSnapshotActive = cloudAuthorized && fgsState.productsListenerActive
                    firestoreSyncManager.repoOrdersSnapshotActive = cloudAuthorized && fgsState.ordersListenerActive
                    firestoreSyncManager.serviceShopsSnapshotActive = cloudAuthorized && fgsState.retailersListenerActive
                    if (cloudAuthorized && fgsState.lastHeartbeatAtMs > 0L && _lastRealtimePing.value != fgsState.lastHeartbeatAtMs) {
                        _lastRealtimePing.value = fgsState.lastHeartbeatAtMs
                    }
                    if (fgsState.isForegroundServiceRunning) {
                        if (repoOrdersSnapshotJob?.isActive == true) {
                            repoOrdersSnapshotJob?.cancel()
                            repoOrdersSnapshotJob = null
                            firestoreSyncManager.repoOrdersSnapshotActive = false
                        }
                        if (repoProductsSnapshotJob?.isActive == true) {
                            repoProductsSnapshotJob?.cancel()
                            repoProductsSnapshotJob = null
                            firestoreSyncManager.repoProductsSnapshotActive = false
                        }
                        firestoreSyncManager.stopShopsListener()
                    }
                    val fgsOnline = cloudAuthorized && (
                        fgsState.status == LiveSyncHealthStatus.LIVE_SYNCED ||
                            fgsState.activeCoreListenerCount > 0
                        )
                    val nextConnected = cloudAuthorized && (fgsOnline || firestoreSyncManager.isConnected)
                    if (_isFirestoreConnected.value != nextConnected) {
                        _isFirestoreConnected.value = nextConnected
                    }
                    val curSnap = _liveSnapshotStatus.value
                    val nextSnap = curSnap.copy(
                        ordersLive = cloudAuthorized && (fgsState.ordersListenerActive || repoOrdersSnapshotJob?.isActive == true),
                        productsLive = cloudAuthorized && (fgsState.productsListenerActive || repoProductsSnapshotJob?.isActive == true),
                        lastOrdersSnapshotAtMs = if (cloudAuthorized) maxOf(curSnap.lastOrdersSnapshotAtMs, fgsState.lastHeartbeatAtMs) else curSnap.lastOrdersSnapshotAtMs,
                        lastProductsSnapshotAtMs = if (cloudAuthorized) maxOf(curSnap.lastProductsSnapshotAtMs, fgsState.lastHeartbeatAtMs) else curSnap.lastProductsSnapshotAtMs
                    )
                    if (nextSnap != curSnap) {
                        _liveSnapshotStatus.value = nextSnap
                    }
                    val curAlert = _adminLiveOrderAlertState.value
                    val nextOrdersListening = cloudAuthorized && firestoreSyncManager.isOrdersListening
                    if (curAlert.isOrdersListenerActive != nextOrdersListening) {
                        _adminLiveOrderAlertState.value = curAlert.copy(
                            isOrdersListenerActive = nextOrdersListening
                        )
                    }
                    val curWatchdog = _cloudWatchdogState.value
                    val nextWatchdog = curWatchdog.copy(
                        isHeartbeatActive = true,
                        activeListenerCount = if (cloudAuthorized) firestoreSyncManager.activeListenerCount else 0,
                        lastHeartbeatAtMs = if (cloudAuthorized) maxOf(curWatchdog.lastHeartbeatAtMs, fgsState.lastHeartbeatAtMs) else curWatchdog.lastHeartbeatAtMs
                    )
                    if (nextWatchdog != curWatchdog) {
                        _cloudWatchdogState.value = nextWatchdog
                    }
                }
            }
        }

        // Continuously monitor Arokya stock levels against threshold
        viewModelScope.launch {
            products.collect { list ->
                stockMonitoringService.onProductsSnapshot(list, _isFirestoreConnected.value)
            }
        }

        // Continuously keep local fallback orders & closings merged with Firestore cash closing summary
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(orders, closings) { localOrders, localClosings ->
                localOrders to localClosings
            }.collect { (localOrders, localClosings) ->
                firestoreCashClosingRepository.updateLocalFallback(localOrders, localClosings)
            }
        }

        viewModelScope.launch {
            shops.collect { list ->
                if (_selectedShopForOrder.value == null) {
                    list.firstOrNull()?.let { _selectedShopForOrder.value = it }
                }
            }
        }

        // Foreground periodic Sheet Webhook flush (every 45s) — only runs when a webhook URL is explicitly configured.
        sheetsPollingJob = viewModelScope.launch {
            while (isActive) {
                delay(45_000L)
                val configuredUrl = _sheetWebhookUrl.value.trim()
                if (_activeAdminSession.value != null &&
                    configuredUrl.isNotBlank() &&
                    !configuredUrl.equals(com.example.data.sheets.GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true) &&
                    !_isSheetSyncing.value
                ) {
                    syncOrdersWithGoogleSheetNowInternal(silent = true)
                }
            }
        }

        // Foreground Always-Online Cloud Heartbeat Watchdog (every 45s) — unrestricted (no OAuth gate)
        cloudHeartbeatJob = viewModelScope.launch {
            if (firebaseReady || _sheetWebhookUrl.value.isNotBlank()) {
                ensureAllCloudServersOnline(reason = "COLD_START", forcePing = true)
            }
            while (isActive) {
                delay(45_000L)
                if (isFirebaseConfigured() || _sheetWebhookUrl.value.isNotBlank()) {
                    ensureAllCloudServersOnline(reason = "HEARTBEAT", forcePing = false)
                }
            }
        }

        if (_autoBackupEnabled.value && googleDriveBackupRepository.getSavedFolder() != null) {
            com.example.data.drive.GoogleDriveAutoBackupWorker.schedulePeriodicBackup(getApplication())
        }
    }

    private fun activeSyncScope(): Triple<Boolean, String, String> {
        val isAdmin = isAdminRoleActive()
        val authRole = _firebaseAuthRoleState.value
        val dirRecord = _selfAuthorizedEmailRecord.value
        val activeUser = _activeAdminSession.value ?: _currentUser.value
        val staffId = if (!isAdmin) {
            dirRecord?.staffId?.takeIf { it.isNotBlank() }
                ?: authRole.matchedUserId?.takeIf { it.isNotBlank() }
                ?: activeUser.id.trim()
        } else {
            authRole.matchedUserId?.takeIf { it.isNotBlank() } ?: activeUser.id.trim()
        }
        val route = if (!isAdmin) {
            dirRecord?.route?.takeIf { it.isNotBlank() }
                ?: authRole.matchedRoute?.takeIf { it.isNotBlank() }
                ?: activeUser.route.trim()
        } else {
            authRole.matchedRoute?.takeIf { it.isNotBlank() } ?: activeUser.route.trim()
        }
        return Triple(isAdmin, staffId, route)
    }

    private fun stopRepositorySnapshotCollectors() {
        repoOrdersSnapshotJob?.cancel()
        repoOrdersSnapshotJob = null
        repoProductsSnapshotJob?.cancel()
        repoProductsSnapshotJob = null
        repoVanInventorySnapshotJob?.cancel()
        repoVanInventorySnapshotJob = null
        firestoreSyncManager.repoOrdersSnapshotActive = false
        firestoreSyncManager.repoProductsSnapshotActive = false
        firestoreSyncManager.repoVanInventorySnapshotActive = false
        _liveSnapshotStatus.value = LiveSnapshotSyncStatus()
    }

    private fun startRepositoryLiveSnapshotCollectors(
        isAdminScope: Boolean,
        scopedStaffId: String
    ) {
        if (FirestoreLiveSnapshotRepository.isConfigured(getApplication())) {
            runCatching { repository.attachFirestore(getApplication()) }
        }
        repoOrdersSnapshotJob?.cancel()
        repoProductsSnapshotJob?.cancel()
        repoVanInventorySnapshotJob?.cancel()

        val coreOwner = com.example.data.firestore.FirestoreQueryBounds.resolveCoreListenerOwner(
            isForegroundServiceRunning = LiveSyncStatusRegistry.SyncStatusStateFlow.value.isForegroundServiceRunning,
            isKillSwitchEnabled = com.example.data.config.AppRemoteConfigManager.isSyncKillSwitchEnabled()
        )
        if (coreOwner == com.example.data.firestore.FirestoreQueryBounds.CoreListenerOwner.NONE) {
            return
        }
        if (coreOwner == com.example.data.firestore.FirestoreQueryBounds.CoreListenerOwner.REPOSITORY_FALLBACK) {
        repoOrdersSnapshotJob = viewModelScope.launch {
            repository.observeLiveOrdersSnapshot(
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId
            ).collect { state ->
                when (state) {
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby -> {
                        firestoreSyncManager.repoOrdersSnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(ordersLive = false)
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Error -> {
                        firestoreSyncManager.repoOrdersSnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            ordersLive = false,
                            lastSnapshotError = state.message
                        )
                        _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                            isOrdersListenerActive = firestoreSyncManager.isOrdersListening,
                            lastSnapshotError = state.message
                        )
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Live -> {
                        firestoreSyncManager.repoOrdersSnapshotActive = true
                        _lastRealtimePing.value = state.lastSnapshotAtMs
                        _isFirestoreConnected.value = firestoreSyncManager.isConnected
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            ordersLive = true,
                            isOrdersFromCache = state.isFromCache,
                            lastOrdersSnapshotAtMs = state.lastSnapshotAtMs,
                            lastSnapshotError = null
                        )
                        _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                            activeListenerCount = firestoreSyncManager.activeListenerCount
                        )
                        _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                            isOrdersListenerActive = true,
                            lastSnapshotError = null
                        )
                        val delta = state.data
                        if (delta.syncedOrders.isNotEmpty()) {
                            firestoreSyncManager.logSyncEvent(
                                eventType = "SNAPSHOT_ORDERS",
                                source = "FIRESTORE_LIVE",
                                details = "SnapshotListener delivered ${delta.syncedOrders.size} order delta(s)",
                                latencyMs = 14L,
                                isSuccess = true
                            )
                        }
                        repository.syncOrdersDeltaToLocal(
                            delta = delta,
                            onNewOrderIngested = { remoteOrder, remoteItems ->
                                Log.i("AgencyViewModel", "SnapshotListener ingested order ${remoteOrder.id}")
                                if (_activeAdminSession.value != null) {
                                    mirrorRemoteOrderToSheetIfReady(remoteOrder, remoteItems, isStatusUpdate = false)
                                }
                            },
                            onOrderUpdatedIngested = { remoteOrder, remoteItems ->
                                Log.i("AgencyViewModel", "SnapshotListener updated order ${remoteOrder.id}")
                                if (_activeAdminSession.value != null) {
                                    mirrorRemoteOrderToSheetIfReady(remoteOrder, remoteItems, isStatusUpdate = true)
                                }
                            }
                        )
                        delta.remoteInboundOrders.forEach { inboundOrder ->
                            handleIncomingRemoteOrderAlert(inboundOrder)
                        }
                    }
                }
            }
        }

        repoProductsSnapshotJob = viewModelScope.launch {
            repository.observeLiveProductsSnapshot().collect { state ->
                when (state) {
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby -> {
                        firestoreSyncManager.repoProductsSnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(productsLive = false)
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Error -> {
                        firestoreSyncManager.repoProductsSnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            productsLive = false,
                            lastSnapshotError = state.message
                        )
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Live -> {
                        firestoreSyncManager.repoProductsSnapshotActive = true
                        _lastRealtimePing.value = state.lastSnapshotAtMs
                        _isFirestoreConnected.value = firestoreSyncManager.isConnected
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            productsLive = true,
                            isProductsFromCache = state.isFromCache,
                            lastProductsSnapshotAtMs = state.lastSnapshotAtMs,
                            lastSnapshotError = null
                        )
                        _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                            activeListenerCount = firestoreSyncManager.activeListenerCount
                        )
                        val delta = state.data
                        if (delta.fullProducts.isNotEmpty() || delta.partialUpdates.isNotEmpty()) {
                            firestoreSyncManager.logSyncEvent(
                                eventType = "SNAPSHOT_PRODUCTS",
                                source = "FIRESTORE_LIVE",
                                details = "SnapshotListener synced ${delta.fullProducts.size + delta.partialUpdates.size} SKU update(s)",
                                latencyMs = 12L,
                                isSuccess = true
                            )
                        }
                        repository.syncProductsDeltaToLocal(
                            delta = delta,
                            inFlightProductIds = inFlightStockTxProductIds.toSet(),
                            onProductApplied = { updatedProd ->
                                stockMonitoringService.onRemoteProductStockChanged(
                                    updatedProd.id,
                                    updatedProd.stockQty,
                                    isRealtimeActive = true
                                )
                                recalculateCartForRemoteProductUpdate(
                                    productId = updatedProd.id,
                                    productName = updatedProd.name,
                                    sellingPrice = updatedProd.sellingPrice,
                                    mrp = updatedProd.mrp,
                                    purchaseCost = updatedProd.purchaseCost,
                                    stockQty = updatedProd.stockQty,
                                    updatedAt = updatedProd.updatedAt
                                )
                            },
                            onVariantsApplied = { pId, parsedVariants ->
                                recalculateCartForRemoteVariantsUpdate(pId, parsedVariants)
                            },
                            onProductDeleted = { removedId ->
                                val curCart = _cartItems.value
                                if (curCart.any { it.product.id == removedId }) {
                                    _cartItems.value = curCart.filterNot { it.product.id == removedId }
                                }
                            }
                        )
                    }
                }
            }
        }
        }

        repoVanInventorySnapshotJob = viewModelScope.launch {
            repository.observeLiveVanInventorySnapshot(
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId
            ).collect { state ->
                when (state) {
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Standby -> {
                        firestoreSyncManager.repoVanInventorySnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(vanStockLive = false)
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Error -> {
                        firestoreSyncManager.repoVanInventorySnapshotActive = false
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            vanStockLive = false,
                            lastSnapshotError = state.message
                        )
                    }
                    is FirestoreLiveSnapshotRepository.LiveSnapshotState.Live -> {
                        firestoreSyncManager.repoVanInventorySnapshotActive = true
                        _isFirestoreConnected.value = firestoreSyncManager.isConnected
                        _liveSnapshotStatus.value = _liveSnapshotStatus.value.copy(
                            vanStockLive = true,
                            lastVanSnapshotAtMs = state.lastSnapshotAtMs,
                            lastSnapshotError = null
                        )
                        _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
                            activeListenerCount = firestoreSyncManager.activeListenerCount
                        )
                        if (state.data.entries.isNotEmpty()) {
                            repository.syncVanInventoryDeltaToLocal(state.data)
                        }
                    }
                }
            }
        }
    }

    private fun startCloudRealtimeSyncChannels() {
        if (!isFirebaseCloudSyncAllowed()) {
            _isFirestoreConnected.value = false
            return
        }
        val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
        Log.i(
            "VJ_SYNC",
            "startCloudRealtimeSyncChannels(isAdmin=$isAdminScope, role=${_firebaseAuthRoleState.value.role}, emailVerified=${_isFirebaseAccountEmailVerified.value}, staffId=$scopedStaffId, route=$scopedRoute)"
        )
        LiveSyncStatusRegistry.updateScope(isAdminScope, scopedStaffId, scopedRoute)
        val fgsRunning = LiveSyncStatusRegistry.SyncStatusStateFlow.value.isForegroundServiceRunning
        if (!fgsRunning && isFirebaseCloudSyncAllowed()) {
            LiveSyncForegroundService.start(getApplication(), reason = "CHANNEL_START")
        }
        repoOrdersSnapshotJob?.cancel()
        repoProductsSnapshotJob?.cancel()
        repoVanInventorySnapshotJob?.cancel()
        firestoreCashClosingRepository.configureScope(isAdminScope, scopedStaffId, scopedRoute)
        firestoreCashClosingRepository.onRemoteClosingsUpdated = { remoteClosings ->
            viewModelScope.launch {
                remoteClosings.forEach { closing ->
                    repository.upsertStreamedDailyClosing(closing)
                }
            }
        }
        firestoreSyncManager.startRealtimeListeners(
            isAdminScope = isAdminScope,
            scopedStaffId = scopedStaffId,
            scopedRoute = scopedRoute,
            skipManagedSnapshotChannels = true,
            skipShopsChannel = fgsRunning,
            onOrderReceived = { _, _ -> },
            onProductUpdated = { _, _, _, _, _, _ -> },
            onShopReceived = { remoteShop ->
                viewModelScope.launch {
                    val existing = repository.getShopById(remoteShop.id)
                    if (existing == null || existing != remoteShop) {
                        repository.upsertStreamedShop(remoteShop)
                        Log.i("AgencyViewModel", "Real-Time Multi-Device Sync: Retailer synced: ${remoteShop.name}")
                    }
                }
            },
            onVariantsUpdated = { _, _ -> },
            onSupplierInwardReceived = { remoteInvoice, remoteItems ->
                viewModelScope.launch {
                    repository.upsertStreamedSupplierInwardPurchase(remoteInvoice, remoteItems)
                    Log.i("AgencyViewModel", "Real-Time Multi-Device Sync: Ingested supplier inward ${remoteInvoice.invoiceNumber}")
                }
            },
            onLiveInboundOrderAlert = { _ -> },
            onOrdersListenerError = { errMsg ->
                _lastFirestoreSyncError.value = errMsg
                _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                    isOrdersListenerActive = firestoreSyncManager.isOrdersListening,
                    lastSnapshotError = errMsg
                )
            },
            onProductCategoryUpdated = { _, _ -> },
            onProductFullSynced = { _ -> },
            onProductRemoved = { _ -> },
            onShopRemoved = { shopId ->
                viewModelScope.launch {
                    repository.deleteStreamedShop(shopId)
                }
            },
            onCashCollectionReceived = { collection ->
                viewModelScope.launch {
                    repository.upsertStreamedCashCollection(collection)
                }
            },
            onPaymentOrderSettlementReceived = { orderId, amountCollected ->
                viewModelScope.launch {
                    val existing = repository.getOrderById(orderId)
                    if (existing != null && amountCollected > existing.cashReceived + 0.01) {
                        repository.updateOrderCashReceived(orderId, amountCollected)
                    }
                }
            },
            onVanDispatchReceived = { dispatch, items ->
                viewModelScope.launch {
                    repository.upsertStreamedVanDispatch(dispatch, items)
                }
            },
            onVanInventoryReceived = { _ -> },
            onReplacementReceived = { rep ->
                viewModelScope.launch {
                    repository.upsertStreamedReplacement(rep)
                }
            },
            onCategoryReceived = { category ->
                viewModelScope.launch {
                    repository.upsertStreamedCategory(category)
                }
            },
            onCategoryRemoved = { categoryId ->
                viewModelScope.launch {
                    repository.deleteStreamedCategory(categoryId)
                }
            },
            onSupplierReceived = { supplier ->
                viewModelScope.launch {
                    repository.upsertStreamedSupplier(supplier)
                }
            },
            onSupplierRemoved = { supplierId ->
                viewModelScope.launch {
                    repository.deleteStreamedSupplier(supplierId)
                }
            },
            onCustomerOrderReceived = { customerOrder ->
                viewModelScope.launch {
                    repository.upsertStreamedCustomerOrder(customerOrder)
                }
            },
            onCustomerOrderRemoved = { customerOrderId ->
                viewModelScope.launch {
                    repository.deleteStreamedCustomerOrderByRemoteId(customerOrderId)
                }
            }
        )
        startRepositoryLiveSnapshotCollectors(
            isAdminScope = isAdminScope,
            scopedStaffId = scopedStaffId
        )
        firestoreSyncManager.startGoogleSheetsConfigListener(
            onConfigUpdated = { sharedWorkbook ->
                val local = _googleSheetsWorkbook.value
                if (sharedWorkbook.sheetWebhookUrl.isNotBlank() &&
                    sharedWorkbook.sheetWebhookUrl != _sheetWebhookUrl.value
                ) {
                    googleSheetsSyncRepository.saveSheetWebhookUrl(sharedWorkbook.sheetWebhookUrl)
                    _sheetWebhookUrl.value = sharedWorkbook.sheetWebhookUrl
                }
                if (local == null ||
                    local.spreadsheetId != sharedWorkbook.spreadsheetId ||
                    local.sheetWebhookUrl != sharedWorkbook.sheetWebhookUrl ||
                    sharedWorkbook.syncedOrderCount > local.syncedOrderCount
                ) {
                    googleSheetsSyncRepository.saveSharedWorkbook(sharedWorkbook)
                    _googleSheetsWorkbook.value = sharedWorkbook
                    // Do not mark Connected from Firestore metadata alone; wait for genuine verification.
                    firestoreSyncManager.logSyncEvent(
                        "INBOUND_GOOGLE_SHEETS",
                        "GOOGLE_SHEETS",
                        "Linked shared Sheet config '${sharedWorkbook.spreadsheetTitle}' (${sharedWorkbook.syncedOrderCount} orders)",
                        18L,
                        true
                    )
                }
                val currentUser = if (isFirebaseConfigured()) {
                    runCatching { Firebase.auth.currentUser }.getOrNull()
                } else null
                if (currentUser != null &&
                    sharedWorkbook.connectedEmail.isNotBlank() &&
                    sharedWorkbook.connectedEmail.equals(currentUser.email, ignoreCase = true)
                ) {
                    resolveAndApplyFirebaseUserRole(currentUser, explicitWorkspaceEmail = sharedWorkbook.connectedEmail)
                }
            },
            onDriveFolderUpdated = { sharedFolder ->
                val localFolder = googleDriveBackupRepository.getSavedFolder()
                if (localFolder == null || localFolder.folderId != sharedFolder.folderId) {
                    googleDriveBackupRepository.saveSharedFolderInfo(sharedFolder)
                    if (_googleDriveState.value is com.example.data.drive.GoogleDriveBackupState.NeedsSetup) {
                        _googleDriveState.value = googleDriveBackupRepository.buildRestoredInitialState()
                    }
                }
            }
        )
        _isFirestoreConnected.value = firestoreSyncManager.isConnected
        _cloudWatchdogState.value = _cloudWatchdogState.value.copy(
            isHeartbeatActive = true,
            activeListenerCount = firestoreSyncManager.activeListenerCount,
            lastHeartbeatAtMs = System.currentTimeMillis()
        )
        _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
            isOrdersListenerActive = firestoreSyncManager.isOrdersListening,
            lastSnapshotError = null
        )
        stockMonitoringService.setRealtimeActive(firestoreSyncManager.isConnected)
        firestoreCashClosingRepository.startObserving()
    }

    private fun isFirebaseConfigured(): Boolean {
        return com.example.data.firestore.ensureFirebaseAppsInitialized(getApplication()).isNotEmpty()
    }

    fun isAdminRoleActive(): Boolean {
        return _activeAdminSession.value != null ||
            _firebaseAuthRoleState.value.role == FirebaseAuthenticatedRole.ADMIN
    }

    /**
     * Ensures the Admin real-time 'orders' Firestore snapshot listener is attached whenever
     * Firebase Auth is active so incoming remote employee orders immediately raise the live alert banner.
     */
    fun ensureAdminOrdersSnapshotListenerActive() {
        val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
        val expectedKey = "$isAdminScope|$scopedStaffId|$scopedRoute"
        if (isFirebaseCloudSyncAllowed() &&
            (!firestoreSyncManager.isOrdersListening || firestoreSyncManager.activeSyncScopeKey != expectedKey)
        ) {
            startCloudRealtimeSyncChannels()
        } else {
            _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                isOrdersListenerActive = firestoreSyncManager.isOrdersListening
            )
        }
    }

    internal fun handleIncomingRemoteOrderAlert(remoteOrder: OrderEntity) {
        val isLocalSubmission = remoteOrder.id in locallySubmittedOrderIds
        val alreadyAlerted = !alertedOrderIds.add(remoteOrder.id)
        if (isLocalSubmission || alreadyAlerted) return

        if (isAdminRoleActive()) {
            _newInboundOrderAlert.value = remoteOrder
            val prev = _adminLiveOrderAlertState.value
            val updatedRecent = (listOf(remoteOrder) + prev.recentAlertedOrders.filterNot { it.id == remoteOrder.id }).take(15)
            _adminLiveOrderAlertState.value = prev.copy(
                activeAlertOrder = remoteOrder,
                recentAlertedOrders = updatedRecent,
                unreadAlertCount = prev.unreadAlertCount + 1,
                isOrdersListenerActive = firestoreSyncManager.isOrdersListening,
                lastReceivedTimestampMs = System.currentTimeMillis(),
                lastSnapshotError = null
            )
            AppSoundEffectManager.playNewOrderAlert()
        }
    }

    private fun resetSelfDirectoryObservations() {
        activeDirectorySyncAdminEmail = null
        _selfAuthorizedEmailObs.value = null
        _selfUserProfileObs.value = null
        _selfAuthorizedEmailDone.value = false
        _selfUserProfileDone.value = false
        _selfAuthorizedEmailError.value = null
        _selfUserProfileError.value = null
        _selfAuthorizedEmailRecord.value = null
        _cloudDirectoryChecked.value = false
    }

    private fun applyMergedDirectoryAndResolve(
        user: FirebaseUser,
        explicitWorkspaceEmail: String? = null
    ) {
        val merged = FirebaseAuthRoleResolver.mergeDirectoryRecords(
            authorizedEmailRecord = _selfAuthorizedEmailObs.value,
            userProfileRecord = _selfUserProfileObs.value
        )
        _selfAuthorizedEmailRecord.value = merged
        _cloudDirectoryChecked.value = merged != null ||
            (_selfAuthorizedEmailDone.value && _selfUserProfileDone.value)

        if (merged == null) {
            val authErr = _selfAuthorizedEmailError.value
            val profileErr = _selfUserProfileError.value
            if (_selfAuthorizedEmailDone.value && _selfUserProfileDone.value &&
                (authErr != null || profileErr != null)
            ) {
                val chosenErr = authErr ?: profileErr
                if (chosenErr != null) {
                    val codePrefix = chosenErr.second?.takeIf { it.isNotBlank() }?.let { "$it: " }.orEmpty()
                    _lastFirestoreSyncError.value = "$codePrefix${chosenErr.first}"
                }
            }
            resolveAndApplyFirebaseUserRole(user, explicitWorkspaceEmail)
            return
        }

        if (merged.isActive) {
            viewModelScope.launch {
                if (merged.role == UserRole.STAFF || merged.staffId.isNotBlank()) {
                    repository.upsertStaffFromCloud(
                        staffId = merged.staffId.ifBlank { "EMP-${merged.email.substringBefore("@").uppercase().take(8)}" },
                        name = merged.displayName.ifBlank { merged.email.substringBefore("@") },
                        phone = "",
                        route = merged.route,
                        role = merged.role,
                        deviceId = "",
                        googleEmail = merged.email,
                        isActive = true
                    )
                }
                resolveAndApplyFirebaseUserRole(user, explicitWorkspaceEmail)
            }
        } else {
            viewModelScope.launch {
                repository.upsertStaffFromCloud(
                    staffId = merged.staffId,
                    name = merged.displayName,
                    phone = "",
                    route = merged.route,
                    role = merged.role,
                    deviceId = "",
                    googleEmail = merged.email,
                    isActive = false
                )
                // Immediately block active employee session & halt operational cloud sync on active=false flip
                if (_activeAdminSession.value == null) {
                    _activeStaffSession.value = null
                    _isLoggedIn.value = false
                }
                stopRepositorySnapshotCollectors()
                firestoreSyncManager.stopOperationalListeners()
                firestoreCashClosingRepository.stopObserving()
                _isFirestoreConnected.value = false
                _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                    isOrdersListenerActive = false
                )
                stockMonitoringService.setRealtimeActive(false)
                _uiMessage.value = UiMessage.Error("ACCESS BLOCKED: Your account was deactivated by Admin.")
                resolveAndApplyFirebaseUserRole(user, explicitWorkspaceEmail)
            }
        }
    }

    private fun startSelfAuthorizedEmailObserver(user: FirebaseUser) {
        val email = user.email.orEmpty().trim().lowercase()
        if (email.isBlank()) {
            _selfAuthorizedEmailObs.value = null
            _selfUserProfileObs.value = null
            _selfAuthorizedEmailDone.value = true
            _selfUserProfileDone.value = true
            _selfAuthorizedEmailRecord.value = null
            _cloudDirectoryChecked.value = true
            return
        }
        firestoreSyncManager.observeSelfAuthorizedEmail(
            email = email,
            onError = { msg, code ->
                _selfAuthorizedEmailError.value = msg to code
                _selfAuthorizedEmailDone.value = true
            },
            onResult = { record ->
                if (record != null) _selfAuthorizedEmailError.value = null
                _selfAuthorizedEmailObs.value = record
                _selfAuthorizedEmailDone.value = true
                applyMergedDirectoryAndResolve(user)
            }
        )
        firestoreSyncManager.observeSelfUserProfile(
            email = email,
            onError = { msg, code ->
                _selfUserProfileError.value = msg to code
                _selfUserProfileDone.value = true
            },
            onResult = { record ->
                if (record != null) _selfUserProfileError.value = null
                _selfUserProfileObs.value = record
                _selfUserProfileDone.value = true
                applyMergedDirectoryAndResolve(user)
            }
        )
    }

    private var activeDirectorySyncAdminEmail: String? = null

    private fun startAdminDirectorySyncChannel(admin: UserEntity) {
        if (!isFirebaseCloudSyncAllowed()) return
        val fbUser = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        val adminEmail = fbUser.email.orEmpty().trim().lowercase()
        if (adminEmail.isNotBlank() && activeDirectorySyncAdminEmail == adminEmail) {
            return
        }
        activeDirectorySyncAdminEmail = adminEmail.ifBlank { null }
        val applyRemoteStaffList: (List<com.example.data.firestore.StaffDirectoryRecord>) -> Unit = { remoteStaffList ->
            viewModelScope.launch {
                for (record in remoteStaffList) {
                    repository.upsertStaffFromCloud(
                        staffId = record.staffId,
                        name = record.name,
                        phone = record.phone,
                        route = record.route,
                        role = record.role,
                        deviceId = record.deviceId,
                        googleEmail = record.googleEmail,
                        isActive = record.isActive
                    )
                }
            }
        }
        firestoreSyncManager.observeAdminStaffDirectory(applyRemoteStaffList)
        firestoreSyncManager.observeAdminUsersCollection(applyRemoteStaffList)
        firestoreSyncManager.observePendingAccessRequests { requests ->
            _pendingAccessRequests.value = requests
        }
        viewModelScope.launch {
            if (adminEmail.isNotBlank()) {
                firestoreSyncManager.bootstrapAdminRegistryAndEmail(adminEmail, admin)
            }
        }
    }

    fun retryCloudEmailVerification() {
        refreshCloudAuthorizationStatus()
    }

    fun refreshCloudAuthorizationStatus() {
        if (!isFirebaseConfigured() || com.example.data.firestore.isPlaceholderGoogleServices(getApplication())) {
            _uiMessage.value = UiMessage.Info("Firebase is not configured with production credentials.")
            return
        }
        val initialUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (initialUser == null) {
            _uiMessage.value = UiMessage.Info("Please sign in with Google first to check your cloud authorization.")
            return
        }
        viewModelScope.launch {
            val reloadErr = runCatching { initialUser.reload().await() }.exceptionOrNull()
            if (reloadErr != null) {
                Log.w("AgencyViewModel", "FirebaseUser.reload() note: ${reloadErr.message}")
            }
            val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull() ?: initialUser
            val tokenResult = runCatching { currentUser.getIdToken(true).await() }.getOrNull()
            val email = currentUser.email.orEmpty().trim().lowercase()
            _isFirebaseCloudSignedIn.value = true
            _isFirebaseAccountEmailVerified.value = currentUser.isEmailVerified
            _firebaseUserEmail.value = currentUser.email.orEmpty()

            if (!currentUser.isEmailVerified) {
                _lastFirestoreSyncError.value = "EMAIL_NOT_VERIFIED: Google account '$email' email is not verified."
                stopRepositorySnapshotCollectors()
                firestoreSyncManager.stopOperationalListeners()
                firestoreCashClosingRepository.stopObserving()
                _isFirestoreConnected.value = false
                resolveAndApplyFirebaseUserRole(currentUser)
                _uiMessage.value = UiMessage.Error("Google account '$email' is still unverified. Verify email first.")
                return@launch
            }

            if (networkMonitor.isNetworkOnline.value && email.isNotBlank()) {
                val dual = firestoreSyncManager.fetchSelfDirectoryRecordsFromServer(email)
                _selfAuthorizedEmailObs.value = dual.authorizedEmail.record
                _selfUserProfileObs.value = dual.userProfile.record
                _selfAuthorizedEmailDone.value = true
                _selfUserProfileDone.value = true
                _selfAuthorizedEmailError.value = dual.authorizedEmail.error?.let { it to dual.authorizedEmail.errorCode }
                _selfUserProfileError.value = dual.userProfile.error?.let { it to dual.userProfile.errorCode }
                applyMergedDirectoryAndResolve(currentUser)
            } else {
                resetSelfDirectoryObservations()
                startSelfAuthorizedEmailObserver(currentUser)
            }

            // Force synchronous claim+merged resolution before probing
            val claims = tokenResult?.claims ?: runCatching { currentUser.getIdToken(false).await().claims }.getOrDefault(emptyMap())
            val knownUsersList = allUsers.value.ifEmpty { com.example.data.local.getFranchiseUsers() }
            val workspaceAdminEmail = _googleSheetsWorkbook.value?.connectedEmail
                ?: firestoreSyncManager.fetchGoogleSheetsConfigOnce()?.connectedEmail
            val resolved = FirebaseAuthRoleResolver.resolveRole(
                uid = currentUser.uid,
                email = currentUser.email,
                displayName = currentUser.displayName,
                customClaims = claims,
                workspaceAdminEmail = workspaceAdminEmail,
                persistedRole = firebaseRoleStore.getSavedRole(currentUser.uid, currentUser.email),
                persistedUserId = firebaseRoleStore.getSavedMatchedUserId(currentUser.uid),
                knownUsers = knownUsersList,
                authorizedEmailRecord = _selfAuthorizedEmailRecord.value,
                cloudDirectoryChecked = _cloudDirectoryChecked.value,
                isEmailVerified = currentUser.isEmailVerified
            )
            _firebaseAuthRoleState.value = resolved
            startSelfAuthorizedEmailObserver(currentUser)

            val roleAllowsSync = resolved.role == FirebaseAuthenticatedRole.ADMIN ||
                resolved.role == FirebaseAuthenticatedRole.EMPLOYEE ||
                resolved.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN

            if (!roleAllowsSync) {
                val authErr = _selfAuthorizedEmailError.value
                val profileErr = _selfUserProfileError.value
                val dirError = authErr ?: profileErr
                if (dirError != null) {
                    val msg = listOfNotNull(dirError.second, dirError.first).joinToString(": ")
                    _lastFirestoreSyncError.value = msg
                    _uiMessage.value = UiMessage.Error("Authorization check failed: $msg")
                } else {
                    _uiMessage.value = UiMessage.Info(
                        "Account '$email' is not active in /authorized_emails or /users yet."
                    )
                }
                return@launch
            }

            if (networkMonitor.isNetworkOnline.value) {
                firestoreSyncManager.ensureNetworkEnabled()
                startCloudRealtimeSyncChannels()
                val probe = firestoreSyncManager.runServerReadWriteProbe(email = email, roleLabel = resolved.role.name)
                if (probe.isFullyVerified) {
                    _lastFirestoreSyncError.value = null
                    syncPendingOutboxWithFirestoreInternal()
                    firestoreCashClosingRepository.refreshOnce()
                    _uiMessage.value = UiMessage.Success(
                        "Authorized as ${resolved.role.name} ($email) • Server read/write verified (${probe.latencyMs}ms)"
                    )
                } else {
                    val errText = listOfNotNull(probe.errorCode, probe.errorMessage).joinToString(": ").ifBlank {
                        "Server probe incomplete"
                    }
                    _lastFirestoreSyncError.value = errText
                    _uiMessage.value = UiMessage.Error("Authorized as ${resolved.role.name}, but server probe reported: $errText")
                }
            } else {
                _uiMessage.value = UiMessage.Info("Authorized offline as ${resolved.role.name} ($email). Waiting for internet.")
            }
        }
    }

    private fun resolveAndApplyFirebaseUserRole(
        user: FirebaseUser,
        explicitWorkspaceEmail: String? = null
    ) {
        val uid = user.uid
        val email = user.email.orEmpty()
        val displayName = user.displayName.orEmpty()

        val currentRoleState = _firebaseAuthRoleState.value
        val sameUserAlreadyResolved = currentRoleState.isAuthenticated &&
            currentRoleState.uid == uid &&
            currentRoleState.email.equals(email, ignoreCase = true) &&
            currentRoleState.role != FirebaseAuthenticatedRole.RESOLVING
        if (!sameUserAlreadyResolved) {
            _firebaseAuthRoleState.value = FirebaseAuthRoleState(
                isAuthenticated = true,
                uid = uid,
                email = email,
                displayName = displayName,
                isEmailVerified = user.isEmailVerified,
                role = FirebaseAuthenticatedRole.RESOLVING,
                resolutionSource = "RESOLVING_CLAIMS_AND_PROFILE"
            )
        }

        viewModelScope.launch {
            val claims: Map<String, Any?> = runCatching {
                user.getIdToken(false).await().claims
            }.getOrDefault(emptyMap())

            val knownUsersList = allUsers.value.ifEmpty {
                com.example.data.local.getFranchiseUsers()
            }
            val workspaceAdminEmail = explicitWorkspaceEmail
                ?: _googleSheetsWorkbook.value?.connectedEmail
                ?: firestoreSyncManager.fetchGoogleSheetsConfigOnce()?.connectedEmail

            val persistedRole = firebaseRoleStore.getSavedRole(uid, email)
            val persistedUserId = firebaseRoleStore.getSavedMatchedUserId(uid)
            val authRecord = _selfAuthorizedEmailRecord.value

            val resolved = FirebaseAuthRoleResolver.resolveRole(
                uid = uid,
                email = email,
                displayName = displayName,
                customClaims = claims,
                workspaceAdminEmail = workspaceAdminEmail,
                persistedRole = persistedRole,
                persistedUserId = persistedUserId,
                knownUsers = knownUsersList,
                authorizedEmailRecord = authRecord,
                cloudDirectoryChecked = _cloudDirectoryChecked.value,
                isEmailVerified = user.isEmailVerified
            )

            if (_firebaseAuthRoleState.value != resolved) {
                _firebaseAuthRoleState.value = resolved
            }

            val matchedStaffEntity = when (resolved.role) {
                FirebaseAuthenticatedRole.EMPLOYEE,
                FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN -> {
                    knownUsersList.firstOrNull {
                        it.id == resolved.matchedUserId && it.role == UserRole.STAFF
                    } ?: knownUsersList.firstOrNull {
                        it.role == UserRole.STAFF &&
                            it.email.isNotBlank() &&
                            it.email.equals(email.trim(), ignoreCase = true)
                    } ?: authRecord?.takeIf { it.isActive && it.role == UserRole.STAFF }?.let { rec ->
                        UserEntity(
                            id = rec.staffId,
                            name = rec.displayName.ifBlank { rec.staffId },
                            phone = "",
                            pin = "",
                            role = UserRole.STAFF,
                            route = rec.route.ifBlank { "Line 1: Central Bazaar & Station Beat" },
                            isActive = true,
                            deviceId = "VJ-LINE-SYNC",
                            email = rec.email
                        )
                    }
                }
                else -> null
            }
            _matchedEmployeeForCloudEmail.value = matchedStaffEntity

            val isEmailVerified = user.isEmailVerified && (
                resolved.role == FirebaseAuthenticatedRole.ADMIN ||
                    resolved.role == FirebaseAuthenticatedRole.EMPLOYEE ||
                    resolved.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN
                )
            _isCloudEmailVerifiedForSync.value = isEmailVerified

            if (!user.isEmailVerified) {
                stopRepositorySnapshotCollectors()
                firestoreSyncManager.stopOperationalListeners()
                firestoreCashClosingRepository.stopObserving()
                _isFirestoreConnected.value = false
                _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                    isOrdersListenerActive = false
                )
                stockMonitoringService.setRealtimeActive(false)
                _lastFirestoreSyncError.value = "Google account email is not verified. Verify email before cloud sync."
                return@launch
            }

            when (resolved.role) {
                FirebaseAuthenticatedRole.ADMIN -> {
                    val activeAdmin = _activeAdminSession.value
                    if (activeAdmin != null) {
                        ensureAdminOrdersSnapshotListenerActive()
                        startAdminDirectorySyncChannel(activeAdmin)
                        registerAndObserveCloudAdminSession(activeAdmin, email.trim().lowercase())
                        checkFreshInstallRestorePrompt(activeAdmin)
                    }
                }
                FirebaseAuthenticatedRole.EMPLOYEE,
                FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN -> {
                    // Only attach operational listeners if Employee is explicitly logged in (never when Admin is active or logged out)
                    val activeStaff = _activeStaffSession.value
                    if (activeStaff != null && _activeAdminSession.value == null) {
                        val (scopeAdmin, scopeStaff, scopeRoute) = activeSyncScope()
                        val expectedKey = "$scopeAdmin|$scopeStaff|$scopeRoute"
                        if (!firestoreSyncManager.isConnected || firestoreSyncManager.activeSyncScopeKey != expectedKey) {
                            startCloudRealtimeSyncChannels()
                        }
                        checkFreshInstallRestorePrompt(activeStaff)
                    }
                }
                FirebaseAuthenticatedRole.UNREGISTERED_EMAIL -> {
                    // Pause operational live sync until Admin registers or re-activates this Gmail
                    if (_activeAdminSession.value == null && resolved.isDeactivated) {
                        _activeStaffSession.value = null
                        _isLoggedIn.value = false
                        _uiMessage.value = UiMessage.Error(
                            "ACCESS BLOCKED: Your employee account has been deactivated by Admin."
                        )
                    }
                    val emailKey = user.email.orEmpty().trim().lowercase()
                    if (emailKey.isNotBlank() && !resolved.isDeactivated) {
                        firestoreSyncManager.observeSelfAccessRequest(emailKey) { req ->
                            _selfAccessRequest.value = req
                            if (req?.status == "APPROVED") {
                                firestoreSyncManager.stopSelfAccessRequestListener()
                                refreshCloudAuthorizationStatus()
                            }
                        }
                    }
                    stopRepositorySnapshotCollectors()
                    firestoreSyncManager.stopOperationalListeners()
                    firestoreCashClosingRepository.stopObserving()
                    _isFirestoreConnected.value = false
                    _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                        isOrdersListenerActive = false
                    )
                    stockMonitoringService.setRealtimeActive(false)
                }
                else -> Unit
            }
        }
    }

    fun setCloudSignInInProgress(inProgress: Boolean) {
        _isCloudSignInInProgress.value = inProgress
    }

    fun refreshFirebaseCloudAuthState() {
        val placeholder = com.example.data.firestore.isPlaceholderGoogleServices(getApplication())
        _isPlaceholderGoogleServices.value = placeholder
        val user = if (isFirebaseConfigured() && !placeholder) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else null
        _isFirebaseCloudSignedIn.value = user != null
        _isFirebaseAccountEmailVerified.value = user?.isEmailVerified == true
        _firebaseUserEmail.value = user?.email.orEmpty()
        if (user != null) {
            _lastFirestoreSyncError.value = null
            startSelfAuthorizedEmailObserver(user)
            resolveAndApplyFirebaseUserRole(user)
        } else {
            resetSelfDirectoryObservations()
            firestoreSyncManager.stopSelfAccessRequestListener()
            _selfAccessRequest.value = null
            _pendingAccessRequests.value = emptyList()
            _matchedEmployeeForCloudEmail.value = null
            _isCloudEmailVerifiedForSync.value = false
            stopRepositorySnapshotCollectors()
            firestoreSyncManager.stopOperationalListeners()
            firestoreSyncManager.clearTelemetryOnSignOut()
            firestoreCashClosingRepository.stopObserving()
            _isFirestoreConnected.value = false
            _firebaseAuthRoleState.value = FirebaseAuthRoleResolver.resolveRole(null, null, null)
        }
    }

    fun onFirebaseCloudAuthenticated(showFeedback: Boolean = true) {
        val placeholder = com.example.data.firestore.isPlaceholderGoogleServices(getApplication())
        _isPlaceholderGoogleServices.value = placeholder
        val user = if (isFirebaseConfigured() && !placeholder) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else null
        _isFirebaseCloudSignedIn.value = user != null
        _isFirebaseAccountEmailVerified.value = user?.isEmailVerified == true
        _firebaseUserEmail.value = user?.email.orEmpty()
        _isCloudSignInInProgress.value = false
        if (user == null) return
        _lastFirestoreSyncError.value = null

        startSelfAuthorizedEmailObserver(user)
        resolveAndApplyFirebaseUserRole(user)

        viewModelScope.launch {
            if (!user.isEmailVerified) {
                if (showFeedback) {
                    _uiMessage.value = UiMessage.Error(
                        "Google account '${user.email.orEmpty()}' does not have a verified email. Cloud Firestore sync blocked."
                    )
                }
                return@launch
            }
            if (!_cloudDirectoryChecked.value && networkMonitor.isNetworkOnline.value) {
                val dual = firestoreSyncManager.fetchSelfDirectoryRecordsFromServer(user.email.orEmpty())
                _selfAuthorizedEmailObs.value = dual.authorizedEmail.record
                _selfUserProfileObs.value = dual.userProfile.record
                _selfAuthorizedEmailDone.value = true
                _selfUserProfileDone.value = true
                _selfAuthorizedEmailError.value = dual.authorizedEmail.error?.let { it to dual.authorizedEmail.errorCode }
                _selfUserProfileError.value = dual.userProfile.error?.let { it to dual.userProfile.errorCode }
                val merged = FirebaseAuthRoleResolver.mergeDirectoryRecords(
                    dual.authorizedEmail.record,
                    dual.userProfile.record
                )
                _selfAuthorizedEmailRecord.value = merged
                _cloudDirectoryChecked.value = true
                val claims = runCatching { user.getIdToken(false).await().claims }.getOrDefault(emptyMap())
                val knownUsersList = allUsers.value.ifEmpty { com.example.data.local.getFranchiseUsers() }
                val resolvedNow = FirebaseAuthRoleResolver.resolveRole(
                    uid = user.uid,
                    email = user.email,
                    displayName = user.displayName,
                    customClaims = claims,
                    workspaceAdminEmail = _googleSheetsWorkbook.value?.connectedEmail
                        ?: firestoreSyncManager.fetchGoogleSheetsConfigOnce()?.connectedEmail,
                    persistedRole = firebaseRoleStore.getSavedRole(user.uid, user.email),
                    persistedUserId = firebaseRoleStore.getSavedMatchedUserId(user.uid),
                    knownUsers = knownUsersList,
                    authorizedEmailRecord = merged,
                    cloudDirectoryChecked = true,
                    isEmailVerified = user.isEmailVerified
                )
                _firebaseAuthRoleState.value = resolvedNow
                resolvedNow.directoryMismatchMessage?.let { mismatch ->
                    _lastFirestoreSyncError.value = mismatch
                    _uiMessage.value = UiMessage.Error(mismatch)
                }
            }
            val role = _firebaseAuthRoleState.value.role
            val canRunOperationalSync = role == FirebaseAuthenticatedRole.ADMIN ||
                role == FirebaseAuthenticatedRole.EMPLOYEE ||
                role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN

            if (!canRunOperationalSync) {
                if (showFeedback) {
                    _uiMessage.value = UiMessage.Info(
                        "Signed in as ${user.email.orEmpty()}. Ask Admin to link your Gmail in Staff Management to activate Live Sync."
                    )
                }
                return@launch
            }

            startCloudRealtimeSyncChannels()
            withContext(Dispatchers.IO) { repository.ensureCsvCatalogComplete() }
            val outboxResult = syncPendingOutboxWithFirestoreInternal()
            val pushedOrders = flushLocalOrdersToFirestoreInternal()
            refetchProductCacheAuthoritative()
            runCatching { firestoreSyncManager.runServerReadWriteProbe(user.email.orEmpty(), role.name) }
            _isFirestoreConnected.value = firestoreSyncManager.isConnected
            _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
                isOrdersListenerActive = firestoreSyncManager.isOrdersListening
            )
            if (_activeAdminSession.value != null) {
                runCatching {
                    val snapshotProds = repository.getAllProductsSnapshot()
                    val snapshotCats = repository.getAllCategoriesList()
                    firestoreSyncManager.syncCatalogReplacementToFirestore(snapshotProds)
                    firestoreSyncManager.syncAllCategoriesToFirestore(snapshotCats)
                }
                syncOrdersWithGoogleSheetSilentlyIfReady()
            }
            if (showFeedback) {
                val syncedOps = outboxResult.successCount + pushedOrders
                val extra = if (syncedOps > 0) " • Synced $syncedOps queued update(s)" else ""
                _uiMessage.value = UiMessage.Success("Live cloud sync active (${user.email ?: "Connected"})$extra")
            }
        }
    }

    fun syncCsvCatalogToCloudNow() {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can sync the master CSV inventory to cloud.")
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.ensureCsvCatalogComplete() }
            val allProds = withContext(Dispatchers.IO) { repository.getAllProductsSnapshot() }
            val allCats = withContext(Dispatchers.IO) { repository.getAllCategoriesList() }
            if (!isFirebaseCloudSyncAllowed()) {
                _uiMessage.value = UiMessage.Info("Verified all ${allProds.size} CSV inventory items locally (Sign in with authorized Google account for Cloud Firestore).")
                return@launch
            }
            val prodRes = firestoreSyncManager.syncCatalogReplacementToFirestore(allProds)
            val catRes = firestoreSyncManager.syncAllCategoriesToFirestore(allCats)
            _uiMessage.value = if (prodRes.isSuccess) {
                UiMessage.Success("Synced ${allProds.size} CSV SKUs (${prodRes.getOrDefault(0)} pushed) & ${allCats.size} categories live!")
            } else {
                UiMessage.Error("CSV catalog cloud sync failed: ${prodRes.exceptionOrNull()?.localizedMessage ?: "offline"}")
            }
        }
    }

    internal fun recalculateCartForRemoteProductUpdate(
        productId: String,
        productName: String,
        sellingPrice: Double,
        mrp: Double,
        purchaseCost: Double,
        stockQty: Int?,
        updatedAt: Long
    ) {
        val currentCart = _cartItems.value
        if (currentCart.none { it.product.id == productId }) return
        var priceModified = false
        var stockReducedQty: Int? = null
        val updatedCart = currentCart.map { item ->
            if (item.product.id == productId) {
                if (item.product.sellingPrice != sellingPrice || item.product.mrp != mrp) {
                    priceModified = true
                }
                if (stockQty != null && (stockQty == 0 || stockQty < item.trayQuantity)) {
                    stockReducedQty = stockQty
                }
                val updatedProd = item.product.copy(
                    sellingPrice = sellingPrice,
                    mrp = mrp,
                    purchaseCost = purchaseCost,
                    stockQty = stockQty ?: item.product.stockQty,
                    updatedAt = maxOf(updatedAt, item.product.updatedAt)
                )
                val isPiece = item.unitType.equals("Piece", ignoreCase = true)
                val updatedUnitPrice = if (isPiece) {
                    (item.variant?.effectiveSellingPrice(sellingPrice) ?: sellingPrice) / updatedProd.safeTrayCount.toDouble()
                } else {
                    null
                }
                item.copy(product = updatedProd, customUnitPrice = updatedUnitPrice)
            } else {
                item
            }
        }
        _cartItems.value = updatedCart
        if (priceModified) {
            _uiMessage.value = UiMessage.Info("Admin updated rate for $productName: ₹$sellingPrice (Cart recalculated)")
            AppSoundEffectManager.playActionSuccess()
        } else if (stockReducedQty != null) {
            _uiMessage.value = if (stockReducedQty == 0) {
                UiMessage.Error("$productName just went out of stock on server")
            } else {
                UiMessage.Info("$productName live stock updated to $stockReducedQty trays")
            }
        }
    }

    internal fun recalculateCartForRemoteVariantsUpdate(
        productId: String,
        parsedVariants: List<ProductVariantEntity>
    ) {
        val currentCart = _cartItems.value
        if (currentCart.none { it.product.id == productId && it.variant != null }) return
        val byVariantId = parsedVariants.associateBy { it.id }
        var rateChanged = false
        var changedLabel = ""
        val updatedCart = currentCart.map { item ->
            val currentVariant = item.variant
            if (item.product.id == productId && currentVariant != null) {
                val nextVariant = byVariantId[currentVariant.id]
                if (nextVariant != null) {
                    if (nextVariant.priceAdjustment != currentVariant.priceAdjustment ||
                        nextVariant.mrpAdjustment != currentVariant.mrpAdjustment
                    ) {
                        rateChanged = true
                        changedLabel = "${item.product.name} (${nextVariant.variantName})"
                    }
                    val isPiece = item.unitType.equals("Piece", ignoreCase = true)
                    val updatedUnitPrice = if (isPiece) {
                        nextVariant.effectiveSellingPrice(item.product.sellingPrice) / item.product.safeTrayCount.toDouble()
                    } else {
                        null
                    }
                    item.copy(variant = nextVariant, customUnitPrice = updatedUnitPrice)
                } else {
                    item
                }
            } else {
                item
            }
        }
        _cartItems.value = updatedCart
        if (rateChanged) {
            _uiMessage.value = UiMessage.Info("Admin updated variant rate for $changedLabel (Cart recalculated)")
            AppSoundEffectManager.playActionSuccess()
        }
    }

    internal suspend fun syncPendingOutboxWithFirestoreInternal(): SyncResult {
        return OutboxReplayProcessor.flushPendingOutbox(getApplication()) { prodId, authStock ->
            stockMonitoringService.onRemoteProductStockChanged(prodId, authStock, _isFirestoreConnected.value)
        }
    }

    private suspend fun flushLocalOrdersToFirestoreInternal(): Int {
        val allLocalOrders = repository.getAllOrdersSnapshot()
        if (allLocalOrders.isEmpty()) return 0
        val ordersWithItems = allLocalOrders.map { order ->
            order to repository.getOrderItems(order.id)
        }
        val fallbackProducts = products.value.associateBy { it.id }
        val fallbackVariants = fallbackProducts.keys.associateWith { pId ->
            repository.getVariantsForProduct(pId)
        }
        val shopRoutes = shops.value.associate { it.id to it.route }
        val staffRoutes = allUsers.value.associate { it.id to it.route }
        return firestoreSyncManager.pushPendingOrdersToFirestore(
            ordersWithItems = ordersWithItems,
            fallbackProducts = fallbackProducts,
            fallbackVariants = fallbackVariants,
            shopRoutes = shopRoutes,
            staffRoutes = staffRoutes
        )
    }

    fun clearNewInboundOrderAlert() {
        _newInboundOrderAlert.value = null
        _adminLiveOrderAlertState.value = _adminLiveOrderAlertState.value.copy(
            activeAlertOrder = null,
            unreadAlertCount = 0
        )
    }

    /**
     * Authoritative product and pricing cache refetch from Firebase Firestore across connected clients.
     */
    fun refetchProductCacheAuthoritative(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                if (!isFirebaseCloudSyncAllowed()) {
                    onComplete()
                    return@launch
                }
                Log.d("AgencyViewModel", "Authoritative refetch of product cache initiated...")
                val updatedCount = withContext(Dispatchers.IO) {
                    var synced = 0
                    val currentProducts = repository.getAllProductsSnapshot().ifEmpty { products.value }
                    try {
                        val firestoreTask = firestoreSyncManager.db.collection("products").get()
                        val snapshots = com.google.android.gms.tasks.Tasks.await(
                            firestoreTask,
                            3500,
                            java.util.concurrent.TimeUnit.MILLISECONDS
                        )
                        if (snapshots != null) {
                            for (doc in snapshots.documents) {
                                val pId = doc.getString("productId") ?: doc.id
                                if (pId.startsWith("PROD-ARO-") || pId.startsWith("PROD-HAT-")) continue
                                if (pId in inFlightStockTxProductIds) continue
                                val sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble()
                                    ?: (doc.get("price") as? Number)?.toDouble()
                                    ?: continue
                                val mrp = (doc.get("mrp") as? Number)?.toDouble() ?: sellingPrice
                                val purchaseCost = (doc.get("purchaseCost") as? Number)?.toDouble()
                                val stockQty = (doc.get("stockQty") as? Number)?.toInt()
                                    ?: (doc.get("stockCount") as? Number)?.toInt()
                                val remoteUpdatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time
                                    ?: doc.getLong("updatedAtMillis")
                                    ?: 0L
                                val incomingName = doc.getString("name")?.trim().orEmpty()
                                val incomingPackSize = doc.getString("packSize")?.trim().orEmpty()
                                val incomingTrayCount = (doc.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1)
                                val localProd = currentProducts.find { it.id == pId }
                                if (localProd == null && incomingName.isNotBlank() && incomingTrayCount != null) {
                                    repository.upsertStreamedProduct(
                                        ProductEntity(
                                            id = pId,
                                            name = incomingName,
                                            sku = doc.getString("sku")?.trim().orEmpty().ifBlank { pId },
                                            category = doc.getString("category")?.trim().orEmpty().ifBlank { "Milk" },
                                            packSize = incomingPackSize,
                                            trayCount = incomingTrayCount,
                                            unit = doc.getString("unit")?.trim().orEmpty().ifBlank {
                                                "Tray ($incomingTrayCount x ${incomingPackSize.ifBlank { "Unit" }})"
                                            },
                                            mrp = mrp,
                                            sellingPrice = sellingPrice,
                                            purchaseCost = purchaseCost ?: 0.0,
                                            stockQty = (stockQty ?: 0).coerceAtLeast(0),
                                            updatedAt = remoteUpdatedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
                                        )
                                    )
                                    synced++
                                } else if (localProd != null && (remoteUpdatedAt >= localProd.updatedAt || localProd.updatedAt == 0L || (stockQty != null && localProd.stockQty != stockQty && remoteUpdatedAt + 10_000L >= localProd.updatedAt))) {
                                    val nextTray = incomingTrayCount ?: localProd.safeTrayCount
                                    val nextPack = incomingPackSize.ifBlank { localProd.displayPackSize }
                                    val nextName = incomingName.ifBlank { localProd.name }
                                    val nextCat = doc.getString("category")?.trim().orEmpty().ifBlank { localProd.category }
                                    if (localProd.sellingPrice != sellingPrice || localProd.mrp != mrp || (purchaseCost != null && localProd.purchaseCost != purchaseCost) || (stockQty != null && localProd.stockQty != stockQty) || localProd.trayCount != nextTray || localProd.packSize != nextPack || localProd.name != nextName || localProd.category != nextCat) {
                                        repository.upsertStreamedProduct(
                                            localProd.copy(
                                                name = nextName,
                                                category = nextCat,
                                                packSize = nextPack,
                                                trayCount = nextTray,
                                                unit = doc.getString("unit")?.trim().orEmpty().ifBlank { "Tray ($nextTray x $nextPack)" },
                                                mrp = mrp,
                                                sellingPrice = sellingPrice,
                                                purchaseCost = purchaseCost ?: localProd.purchaseCost,
                                                stockQty = stockQty ?: localProd.stockQty,
                                                updatedAt = remoteUpdatedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
                                            )
                                        )
                                        synced++
                                        Log.i("AgencyViewModel", "Firestore cache sync updated ${localProd.name}: Rs.$sellingPrice (Stock: $stockQty, updatedAt: $remoteUpdatedAt)")
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.d("AgencyViewModel", "Firestore product refetch note: ${e.message}")
                    }
                    synced
                }

                if (updatedCount > 0) {
                    Log.i("AgencyViewModel", "Authoritative refetch completed: $updatedCount products synchronized.")
                }
                onComplete()
            } catch (e: Exception) {
                Log.w("AgencyViewModel", "Authoritative product cache refetch error: ${e.message}")
                onComplete()
            }
        }
    }

    /**
     * Triggers an on-demand ping and product/sheet sync check via Firestore & Google Sheets.
     */
    fun triggerRealtimePoll() {
        viewModelScope.launch {
            try {
                _lastRealtimePing.value = System.currentTimeMillis()
                if (isFirebaseCloudSyncAllowed()) {
                    val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
                    LiveSyncStatusRegistry.updateScope(isAdminScope, scopedStaffId, scopedRoute)
                    if (!_liveSnapshotStatus.value.productsLive) {
                        startCloudRealtimeSyncChannels()
                    }
                    if (networkMonitor.isNetworkOnline.value) {
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(getApplication(), "MANUAL_POLL")
                    }
                    withContext(Dispatchers.IO) {
                        firestoreSyncManager.measureFirestorePingLatency()
                    }
                    _isFirestoreConnected.value = firestoreSyncManager.isConnected
                    refetchProductCacheAuthoritative()
                } else {
                    _isFirestoreConnected.value = false
                }
                syncOrdersWithGoogleSheetSilentlyIfReady()
            } catch (e: Exception) {
                Log.w("AgencyViewModel", "Realtime stream poll: ${e.message}")
            }
        }
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    // ==========================================
    // TASK 3: STRICT AUTHENTICATION SEPARATION
    // ==========================================

    /**
     * Dedicated Admin Login entry point with ID and PIN/password verification.
     * Enforces server-side Admin role check and rejects unauthorized users.
     */
    fun loginAsAdminWithCredentials(
        identifier: String,
        pin: String,
        onSuccess: (UserEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _authLoading.value = true
            try {
                val result = repository.authenticateAdmin(identifier, pin)
                result.onSuccess { admin ->
                    _activeAdminSession.value = admin
                    _activeStaffSession.value = null
                    _currentUser.value = admin
                    _isLoggedIn.value = true
                    persistAuthenticatedSession(admin)
                    if (isFirebaseCloudSyncAllowed()) {
                        startCloudRealtimeSyncChannels()
                    } else {
                        _isFirestoreConnected.value = false
                    }
                    _uiMessage.value = UiMessage.Success("Admin session authorized: ${admin.name}")
                    onSuccess(admin)
                }.onFailure { err ->
                    val errorMsg = err.message ?: "Invalid credentials for selected role"
                    _uiMessage.value = UiMessage.Error(errorMsg)
                    onError(errorMsg)
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    /**
     * Dedicated Staff Login entry point with Username and exact Password verification.
     * Enforces role policy and rejects Admin accounts from using Employee portal.
     */
    fun loginAsStaffWithCredentials(
        identifier: String,
        pin: String,
        onSuccess: (UserEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _authLoading.value = true
            try {
                val result = repository.authenticateStaff(identifier, pin)
                result.onSuccess { staff ->
                    _activeStaffSession.value = staff
                    _activeAdminSession.value = null
                    _currentUser.value = staff
                    _isLoggedIn.value = true
                    persistAuthenticatedSession(staff)
                    if (isFirebaseCloudSyncAllowed()) {
                        startCloudRealtimeSyncChannels()
                    } else {
                        _isFirestoreConnected.value = false
                    }
                    _uiMessage.value = UiMessage.Success("Welcome, ${staff.name} (${staff.route})")
                    onSuccess(staff)
                }.onFailure { err ->
                    val errorMsg = err.message ?: "Invalid credentials for selected role"
                    _uiMessage.value = UiMessage.Error(errorMsg)
                    onError(errorMsg)
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    /**
     * Unified strict credential login supporting separate roles ('Admin' and 'Delivery Employee').
     * Enforces case-insensitive trimmed Username, salted PIN verification, and strict role isolation.
     */
    fun signOutFirebaseAuthSession() {
        if (isFirebaseConfigured()) {
            runCatching { Firebase.auth.signOut() }
        }
        viewModelScope.launch {
            runCatching {
                androidx.credentials.CredentialManager.create(getApplication())
                    .clearCredentialState(androidx.credentials.ClearCredentialStateRequest())
            }
        }
        refreshFirebaseCloudAuthState()
    }

    fun verifyCurrentStaffPin(pin: String): Boolean {
        val current = _activeStaffSession.value ?: _currentUser.value
        if (current.role != UserRole.STAFF) return false
        return current.pin.isNotBlank() && current.pin == pin.trim()
    }

    fun setGooglePickerActive(active: Boolean) {
        _isGooglePickerActive.value = active
    }

    fun isPinOnlyAdminSession(): Boolean {
        return _activeAdminSession.value != null && !_isCloudEmailVerifiedForSync.value
    }

    fun getOrCreateInstallDeviceUuid(): String {
        val prefs = getApplication<Application>().getSharedPreferences("vj_auth_security_prefs", Context.MODE_PRIVATE)
        val existing = prefs.getString("install_device_uuid", "").orEmpty().trim()
        if (existing.isNotBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString("install_device_uuid", created).apply()
        return created
    }

    private fun markAdminSessionRevokedLocally(sessionId: String) {
        if (sessionId.isBlank()) return
        val prefs = getApplication<Application>().getSharedPreferences("vj_auth_security_prefs", Context.MODE_PRIVATE)
        val set = prefs.getStringSet("revoked_admin_session_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
        set.add(sessionId)
        prefs.edit().putStringSet("revoked_admin_session_ids", set).apply()
    }

    private fun isAdminSessionRevokedLocally(sessionId: String): Boolean {
        if (sessionId.isBlank()) return true
        val prefs = getApplication<Application>().getSharedPreferences("vj_auth_security_prefs", Context.MODE_PRIVATE)
        val set = prefs.getStringSet("revoked_admin_session_ids", emptySet()).orEmpty()
        return sessionId in set
    }

    private fun registerAndObserveCloudAdminSession(admin: UserEntity, adminEmail: String) {
        val cleanEmail = adminEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return
        var sid = _currentAdminSessionId.value
        if (sid.isBlank() || isAdminSessionRevokedLocally(sid)) {
            sid = UUID.randomUUID().toString()
            _currentAdminSessionId.value = sid
        }
        val deviceUuid = getOrCreateInstallDeviceUuid()
        val deviceName = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        val isPrimary = cleanEmail == "capvishwavs360d@gmail.com"
        val session = com.example.data.firestore.AdminSessionRecord(
            sessionId = sid,
            deviceId = deviceUuid,
            deviceName = deviceName,
            androidVersion = "Android ${android.os.Build.VERSION.RELEASE}",
            appVersion = "${com.example.BuildConfig.VERSION_NAME} (${com.example.BuildConfig.VERSION_CODE})".take(32),
            role = if (isPrimary) "ADMIN" else "CO_ADMIN",
            adminEmail = cleanEmail,
            status = "ACTIVE",
            loginAtLong = System.currentTimeMillis(),
            lastSeenAtLong = System.currentTimeMillis()
        )
        viewModelScope.launch {
            val upsertRes = firestoreSyncManager.upsertAdminSession(session)
            if (_activeAdminSession.value == null || _currentAdminSessionId.value != sid) return@launch
            if (upsertRes.isSuccess) {
                firestoreSyncManager.observeOwnAdminSession(sid) {
                    forceLogoutRevokedAdminSession(sid)
                }
                firestoreSyncManager.observeActiveAdminSessions(
                    isPrimaryAdmin = isPrimary,
                    currentEmail = cleanEmail
                ) { list ->
                    _activeAdminSessions.value = list
                }
            } else {
                android.util.Log.w(
                    "VJ_SYNC",
                    com.example.util.CrashReporter.redactPii(
                        "registerAndObserveCloudAdminSession failed for $cleanEmail: ${upsertRes.exceptionOrNull()?.message}"
                    )
                )
            }
        }
    }

    private fun forceLogoutRevokedAdminSession(revokedSessionId: String) {
        markAdminSessionRevokedLocally(revokedSessionId)
        if (_activeAdminSession.value == null) return
        clearAdminSessionStateAndListeners()
        signOutFirebaseAuthSession()
        _uiMessage.value = UiMessage.Error("This Admin session was removed from the Admin Panel.")
    }

    fun lockPinOnlyAdminForInactivity() {
        if (!isPinOnlyAdminSession()) return
        clearAdminSessionStateAndListeners()
        _uiMessage.value = UiMessage.Info("Admin session locked after inactivity.")
    }

    private fun clearAdminSessionStateAndListeners() {
        val prevSid = _currentAdminSessionId.value
        if (prevSid.isNotBlank()) markAdminSessionRevokedLocally(prevSid)
        _activeAdminSession.value = null
        _currentAdminSessionId.value = ""
        activeDirectorySyncAdminEmail = null
        _activeAdminSessions.value = emptyList()
        _pendingAccessRequests.value = emptyList()
        _cartItems.value = emptyList()
        clearNewInboundOrderAlert()
        firestoreSyncManager.stopAdminStaffDirectoryListener()
        firestoreSyncManager.stopOperationalListeners()
        stopRepositorySnapshotCollectors()
        firestoreCashClosingRepository.stopObserving()
        _isFirestoreConnected.value = false
        if (_activeStaffSession.value == null) {
            _currentUser.value = unauthenticatedUserPlaceholder
            _isLoggedIn.value = false
            clearPersistedSession()
        } else {
            _activeStaffSession.value?.let {
                _currentUser.value = it
                persistAuthenticatedSession(it)
            }
        }
    }

    fun revokeAdminSessionById(sessionId: String) {
        val actor = _firebaseUserEmail.value.trim().lowercase()
        viewModelScope.launch {
            val res = firestoreSyncManager.revokeAdminSession(sessionId, actor)
            if (res.isSuccess) {
                if (sessionId == _currentAdminSessionId.value) {
                    forceLogoutRevokedAdminSession(sessionId)
                } else {
                    _uiMessage.value = UiMessage.Success("Admin session removed.")
                }
            } else {
                _uiMessage.value = UiMessage.Error(res.exceptionOrNull()?.message ?: "Failed to remove session.")
            }
        }
    }

    fun signOutAllOtherAdminSessions() {
        val actor = _firebaseUserEmail.value.trim().lowercase()
        val currentSid = _currentAdminSessionId.value
        val all = _activeAdminSessions.value
        viewModelScope.launch {
            val res = firestoreSyncManager.signOutAllOtherAdminSessions(currentSid, actor, all)
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                _uiMessage.value = UiMessage.Success(
                    if (count > 0) "Signed out $count other Admin device(s)." else "No other active Admin sessions found."
                )
            } else {
                _uiMessage.value = UiMessage.Error(res.exceptionOrNull()?.message ?: "Failed to sign out other devices.")
            }
        }
    }

    data class LocalProfileDetails(
        val displayName: String,
        val phone: String,
        val designationOrNote: String,
        val emergencyContact: String,
        val addressNote: String
    )

    fun getLocalProfileDetails(user: UserEntity): LocalProfileDetails {
        val prefs = getApplication<Application>().getSharedPreferences("vj_profile_details_prefs", Context.MODE_PRIVATE)
        val prefix = "profile_${user.id}_"
        return LocalProfileDetails(
            displayName = prefs.getString("${prefix}displayName", user.name).orEmpty().ifBlank { user.name },
            phone = prefs.getString("${prefix}phone", user.phone).orEmpty().ifBlank { user.phone },
            designationOrNote = prefs.getString("${prefix}designation", "").orEmpty(),
            emergencyContact = prefs.getString("${prefix}emergency", "").orEmpty(),
            addressNote = prefs.getString("${prefix}address", "").orEmpty()
        )
    }

    fun updateProfileDetails(
        displayName: String,
        phone: String,
        designationOrNote: String = "",
        emergencyContact: String = "",
        addressNote: String = "",
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val current = _activeAdminSession.value ?: _activeStaffSession.value ?: _currentUser.value
        val cleanName = displayName.trim().ifBlank { current.name }
        val cleanPhone = phone.trim().ifBlank { current.phone }
        val prefs = getApplication<Application>().getSharedPreferences("vj_profile_details_prefs", Context.MODE_PRIVATE)
        val prefix = "profile_${current.id}_"
        prefs.edit()
            .putString("${prefix}displayName", cleanName)
            .putString("${prefix}phone", cleanPhone)
            .putString("${prefix}designation", designationOrNote.trim())
            .putString("${prefix}emergency", emergencyContact.trim())
            .putString("${prefix}address", addressNote.trim())
            .apply()
        _profileDetailsVersion.value += 1

        viewModelScope.launch {
            val updated = current.copy(name = cleanName, phone = cleanPhone)
            repository.upsertStaffFromCloud(
                staffId = updated.id,
                name = updated.name,
                phone = updated.phone,
                route = updated.route,
                role = updated.role,
                deviceId = updated.deviceId,
                googleEmail = updated.email,
                isActive = updated.isActive
            )
            if (_activeAdminSession.value?.id == updated.id) _activeAdminSession.value = updated
            if (_activeStaffSession.value?.id == updated.id) _activeStaffSession.value = updated
            _currentUser.value = updated

            // Only Admin can write staff_directory per firestore.rules; Employee local-only fields stay local to avoid PERMISSION_DENIED
            if (updated.role == UserRole.ADMIN && isFirebaseCloudSyncAllowed() && _isCloudEmailVerifiedForSync.value) {
                val res = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(updated)
                if (res.isFailure) {
                    val errDetail = res.exceptionOrNull()?.message ?: "Unknown error"
                    val msg = "Saved locally; cloud sync note [staff_directory/users/authorized_emails]: $errDetail"
                    _uiMessage.value = UiMessage.Info(msg)
                    onSuccess()
                    return@launch
                }
            }
            _uiMessage.value = UiMessage.Success("Profile details saved.")
            onSuccess()
        }
    }

    val unsyncedPendingCount: StateFlow<Int> = combine(
        repository.allOutboxEventsFlow,
        database.cashCollectionDao().getAllCollectionsFlow()
    ) { outbox, collections ->
        val pendingOutbox = outbox.count { it.status == "PENDING" || it.status == "FAILED" }
        val pendingCollections = collections.count { !it.isSyncedToSupabase }
        pendingOutbox + pendingCollections
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    val otherStaffUnsyncedCount: StateFlow<Int> = combine(
        repository.allOutboxEventsFlow,
        _currentUser
    ) { outbox, user ->
        if (user.role != UserRole.STAFF || user.id.isBlank()) {
            0
        } else {
            outbox.count { event ->
                (event.status == "PENDING" || event.status == "FAILED") &&
                    event.payloadJson.contains("\"staffId\"") &&
                    !event.payloadJson.contains("\"staffId\":\"${user.id}\"")
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    private val _selectedRestoreDateRange = MutableStateFlow(com.example.data.firestore.RestoreDateRange.LAST_30_DAYS)
    val selectedRestoreDateRange: StateFlow<com.example.data.firestore.RestoreDateRange> =
        _selectedRestoreDateRange.asStateFlow()

    fun setRestoreDateRange(range: com.example.data.firestore.RestoreDateRange) {
        _selectedRestoreDateRange.value = range
        _restoreStatus.value = _restoreStatus.value.copy(selectedDateRange = range)
    }

    private val _appVersionPolicy = MutableStateFlow(com.example.data.firestore.AppVersionPolicy())
    val appVersionPolicy: StateFlow<com.example.data.firestore.AppVersionPolicy> = _appVersionPolicy.asStateFlow()

    private val _isForceUpdateRequired = MutableStateFlow(false)
    val isForceUpdateRequired: StateFlow<Boolean> = _isForceUpdateRequired.asStateFlow()

    private val _isPrimaryAdminOutdatedWarning = MutableStateFlow(false)
    val isPrimaryAdminOutdatedWarning: StateFlow<Boolean> = _isPrimaryAdminOutdatedWarning.asStateFlow()

    fun dismissPrimaryAdminOutdatedWarning() {
        _isPrimaryAdminOutdatedWarning.value = false
    }

    fun refreshAppVersionPolicyOnce() {
        if (!_isCloudEmailVerifiedForSync.value || !isFirebaseCloudSyncAllowed()) return
        if (!networkMonitor.isNetworkOnline.value) return
        viewModelScope.launch {
            val res = firestoreSyncManager.fetchAppVersionPolicyFromServer()
            val policy = res.getOrNull() ?: return@launch
            _appVersionPolicy.value = policy
            val installedCode = com.example.BuildConfig.VERSION_CODE
            val outdated = installedCode < policy.minSupportedVersionCode
            val isPrimaryAdmin = _firebaseUserEmail.value.trim().lowercase() == "capvishwavs360d@gmail.com"
            if (outdated) {
                if (isPrimaryAdmin) {
                    _isForceUpdateRequired.value = false
                    _isPrimaryAdminOutdatedWarning.value = true
                } else {
                    _isForceUpdateRequired.value = true
                }
            } else {
                _isForceUpdateRequired.value = false
                _isPrimaryAdminOutdatedWarning.value = false
            }
        }
    }

    fun saveAppVersionPolicy(
        minSupportedVersionCode: Int,
        latestVersionCode: Int,
        updateMessage: String,
        updateUrl: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val policy = com.example.data.firestore.AppVersionPolicy(
                minSupportedVersionCode = minSupportedVersionCode.coerceAtLeast(1),
                latestVersionCode = latestVersionCode.coerceAtLeast(minSupportedVersionCode.coerceAtLeast(1)),
                updateMessage = updateMessage.trim().take(300),
                updateUrl = updateUrl.trim().take(512)
            )
            val res = firestoreSyncManager.saveAppVersionPolicy(policy)
            res.onSuccess {
                _appVersionPolicy.value = policy
                logAdminCriticalActivity(
                    action = "VERSION_POLICY_UPDATED",
                    targetType = "agency_config",
                    targetId = "app_version_policy",
                    summary = "Updated minSupportedVersionCode=${policy.minSupportedVersionCode}, latest=${policy.latestVersionCode}"
                )
                _uiMessage.value = UiMessage.Success("App version policy updated.")
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error("Version policy update failed: ${err.message}")
            }
            onResult(res)
        }
    }

    private val _activityLogs = MutableStateFlow<List<com.example.data.firestore.ActivityLogRecord>>(emptyList())
    val activityLogs: StateFlow<List<com.example.data.firestore.ActivityLogRecord>> = _activityLogs.asStateFlow()

    private val _isLoadingActivityLogs = MutableStateFlow(false)
    val isLoadingActivityLogs: StateFlow<Boolean> = _isLoadingActivityLogs.asStateFlow()

    fun loadActivityLogs() {
        if (!_isCloudEmailVerifiedForSync.value || !isFirebaseCloudSyncAllowed()) {
            _uiMessage.value = UiMessage.Error("Connect Primary Admin Google account first.")
            return
        }
        viewModelScope.launch {
            _isLoadingActivityLogs.value = true
            val res = firestoreSyncManager.fetchLatestActivityLogs(limit = 50L)
            res.onSuccess { _activityLogs.value = it }
                .onFailure { err ->
                    _uiMessage.value = UiMessage.Error(err.message ?: "Failed to load activity logs")
                }
            _isLoadingActivityLogs.value = false
        }
    }

    fun logAdminCriticalActivity(
        action: String,
        targetType: String,
        targetId: String,
        summary: String
    ) {
        val actorEmail = _firebaseUserEmail.value.trim().lowercase()
        if (actorEmail.isBlank() || !_isCloudEmailVerifiedForSync.value || !isFirebaseCloudSyncAllowed()) return
        val actorRole = if (actorEmail == "capvishwavs360d@gmail.com") "ADMIN" else "CO_ADMIN"
        val deviceId = com.example.util.DeviceSecurityManager.getBoundDeviceId(getApplication())
        val deviceName = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        viewModelScope.launch {
            firestoreSyncManager.logCriticalActivity(
                action = action,
                targetType = targetType,
                targetId = targetId,
                summary = summary,
                actorEmail = actorEmail,
                actorRole = actorRole,
                deviceId = deviceId,
                deviceName = deviceName
            )
        }
    }

    fun changeUserPin(
        userId: String,
        newPlainPin: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateUserPinHashed(userId, newPlainPin)
            res.onSuccess { updatedUser ->
                if (_activeAdminSession.value?.id == updatedUser.id) _activeAdminSession.value = updatedUser
                if (_activeStaffSession.value?.id == updatedUser.id) _activeStaffSession.value = updatedUser
                if (_currentUser.value.id == updatedUser.id) _currentUser.value = updatedUser
                logAdminCriticalActivity(
                    action = "PIN_CHANGED",
                    targetType = "user",
                    targetId = updatedUser.id,
                    summary = "Updated device PIN for ${updatedUser.name} (${updatedUser.id})"
                )
                _uiMessage.value = UiMessage.Success("PIN updated securely for ${updatedUser.name}. (Device-local; resets to default on fresh reinstall.)")
                onResult(Result.success(Unit))
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error(err.message ?: "Failed to update PIN.")
                onResult(Result.failure(err))
            }
        }
    }

    fun setShopArchived(shop: ShopEntity, archived: Boolean) {
        viewModelScope.launch {
            val res = repository.setShopArchivedStatus(shop.id, archived)
            res.onSuccess { updated ->
                if (isFirebaseCloudSyncAllowed() && _isCloudEmailVerifiedForSync.value) {
                    firestoreSyncManager.setShopArchivedStatusInFirestore(updated, updated.status)
                }
                logAdminCriticalActivity(
                    action = if (archived) "SHOP_ARCHIVED" else "SHOP_RESTORED",
                    targetType = "shop",
                    targetId = shop.id,
                    summary = "${if (archived) "Archived" else "Restored"} shop ${shop.name} (${shop.id})"
                )
                _uiMessage.value = UiMessage.Success(
                    if (archived) "${shop.name} archived. Historical bills remain intact." else "${shop.name} restored to active shops."
                )
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error(err.message ?: "Failed to update shop status.")
            }
        }
    }

    fun setProductArchived(product: ProductEntity, archived: Boolean) {
        viewModelScope.launch {
            val res = repository.setProductArchived(product.id, archived)
            res.onSuccess { updated ->
                if (isFirebaseCloudSyncAllowed() && _isCloudEmailVerifiedForSync.value) {
                    firestoreSyncManager.setProductArchivedInFirestore(updated, archived)
                }
                logAdminCriticalActivity(
                    action = if (archived) "PRODUCT_ARCHIVED" else "PRODUCT_RESTORED",
                    targetType = "product",
                    targetId = product.id,
                    summary = "${if (archived) "Archived" else "Restored"} product ${product.name} (${product.id})"
                )
                _uiMessage.value = UiMessage.Success(
                    if (archived) "${product.name} archived. Historical bills remain intact." else "${product.name} restored to active catalog."
                )
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error(err.message ?: "Failed to update product archive status.")
            }
        }
    }

    suspend fun exportLocalBackupJsonString(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = com.example.data.drive.AgencyBackupSerializer.serializeSnapshot(
                database = database,
                appVersionName = com.example.BuildConfig.VERSION_NAME
            )
            bundle.jsonContent
        }
    }

    fun inspectLocalBackupJson(rawJson: String): Result<com.example.data.drive.LocalJsonBackupPreview> =
        com.example.data.drive.AgencyBackupSerializer.inspectLocalBackupJson(rawJson)

    fun importLocalBackupJson(rawJson: String, onResult: (Result<String>) -> Unit = {}) {
        val admin = _activeAdminSession.value
        if (admin == null) {
            val err = IllegalStateException("Only Admin can import local JSON backups.")
            _uiMessage.value = UiMessage.Error(err.message ?: "Only Admin can import local JSON backups.")
            onResult(Result.failure(err))
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                com.example.data.drive.AgencyBackupSerializer.importLocalBackupJsonSafely(
                    database = database,
                    rawJson = rawJson,
                    actorId = admin.id,
                    actorName = admin.name
                )
            }
            res.onSuccess { report ->
                val msg = "Imported ${report.shopsRestored} shops, ${report.productsRestored} products, ${report.ordersRestored} orders safely."
                logAdminCriticalActivity(
                    action = "LOCAL_JSON_IMPORT",
                    targetType = "backup",
                    targetId = "saf_json",
                    summary = msg
                )
                _uiMessage.value = UiMessage.Success(msg)
                onResult(Result.success(msg))
            }.onFailure { err ->
                val msg = err.message ?: "JSON import failed."
                _uiMessage.value = UiMessage.Error(msg)
                onResult(Result.failure(err))
            }
        }
    }

    fun dismissFreshInstallRestorePrompt() {
        _showFreshInstallRestorePrompt.value = false
    }

    private fun checkFreshInstallRestorePrompt(user: UserEntity) {
        val prefs = getApplication<Application>().getSharedPreferences("vj_restore_prefs", Context.MODE_PRIVATE)
        val key = "last_restored_at_${user.role.name}_${user.id}"
        val lastAt = prefs.getLong(key, 0L)
        val lastSummary = prefs.getString("last_restored_summary_${user.role.name}_${user.id}", "Not restored yet").orEmpty()
        _restoreStatus.value = com.example.data.firestore.RoleScopedRestoreStatus(
            lastRestoredAtMs = lastAt,
            summaryText = lastSummary,
            selectedDateRange = _selectedRestoreDateRange.value
        )
        viewModelScope.launch {
            val shopCount = withContext(Dispatchers.IO) { database.shopDao().getAllShopsList().size }
            if (lastAt == 0L || shopCount == 0) {
                _showFreshInstallRestorePrompt.value = true
            }
        }
        refreshAppVersionPolicyOnce()
    }

    fun restoreRoleScopedDataNow() {
        val activeUser = _activeAdminSession.value ?: _activeStaffSession.value
        if (activeUser == null) {
            _uiMessage.value = UiMessage.Error("Log in first to restore your data.")
            return
        }
        if (!_isCloudEmailVerifiedForSync.value || !isFirebaseCloudSyncAllowed()) {
            _uiMessage.value = UiMessage.Error("Connect your authorized Google account in Profile before restoring.")
            return
        }
        if (!networkMonitor.isNetworkOnline.value) {
            _uiMessage.value = UiMessage.Error("You are offline. Connect to internet to restore cloud data.")
            return
        }
        if (_isRestoringFromCloud.value) return
        _isRestoringFromCloud.value = true
        _showFreshInstallRestorePrompt.value = false
        val chosenRange = _selectedRestoreDateRange.value
        viewModelScope.launch {
            try {
                val res = com.example.data.firestore.RoleScopedRestoreManager.restoreFromFirestore(
                    db = com.google.firebase.firestore.FirebaseFirestore.getInstance(),
                    database = database,
                    role = activeUser.role,
                    staffId = activeUser.id,
                    route = activeUser.route,
                    dateRange = chosenRange
                )
                val summary = com.example.data.firestore.RoleScopedRestorePlanner.formatRestoreSummary(res)
                val prefs = getApplication<Application>().getSharedPreferences("vj_restore_prefs", Context.MODE_PRIVATE)
                prefs.edit()
                    .putLong("last_restored_at_${activeUser.role.name}_${activeUser.id}", res.restoredAtMs)
                    .putString("last_restored_summary_${activeUser.role.name}_${activeUser.id}", summary)
                    .apply()
                _restoreStatus.value = com.example.data.firestore.RoleScopedRestoreStatus(
                    lastRestoredAtMs = res.restoredAtMs,
                    summaryText = summary,
                    failedCollections = res.failedCollections,
                    selectedDateRange = chosenRange
                )
                if (activeUser.role == UserRole.ADMIN) {
                    logAdminCriticalActivity(
                        action = "CLOUD_RESTORE",
                        targetType = "firestore",
                        targetId = chosenRange.name,
                        summary = summary
                    )
                }
                if (res.isPartialFailure) {
                    _uiMessage.value = UiMessage.Info(summary)
                } else {
                    _uiMessage.value = UiMessage.Success(summary)
                }
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Restore failed: ${e.localizedMessage ?: "Unknown error"}")
            } finally {
                _isRestoringFromCloud.value = false
            }
        }
    }

    fun backupPendingDataNow() {
        if (!_isCloudEmailVerifiedForSync.value || !isFirebaseCloudSyncAllowed()) {
            _uiMessage.value = UiMessage.Error("Connect your authorized Google account in Profile before backing up.")
            return
        }
        triggerCloudSync()
        _uiMessage.value = UiMessage.Info("Syncing pending local records to Cloud...")
    }

    fun loginWithRoleAuth(
        identifier: String,
        pinOrPassword: String,
        role: UserRole,
        onSuccess: (UserEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val lockout = com.example.util.DeviceSecurityManager.getPinLockoutState(getApplication())
            if (lockout.isLockedOut) {
                val lockMsg = "Too many failed attempts. Try again in ${lockout.remainingSeconds}s."
                _uiMessage.value = UiMessage.Error(lockMsg)
                onError(lockMsg)
                return@launch
            }
            _authLoading.value = true
            try {
                if (role == UserRole.ADMIN) {
                    val result = repository.authenticateAdmin(identifier, pinOrPassword)
                    result.onSuccess { admin ->
                        com.example.util.DeviceSecurityManager.resetPinLockout(getApplication())
                        val adminEmail = admin.email.trim().lowercase()
                        val fbUser = if (isFirebaseCloudSyncAllowed()) {
                            runCatching { Firebase.auth.currentUser }.getOrNull()
                        } else null
                        val fbEmail = fbUser?.email.orEmpty().trim().lowercase()

                        // Never reuse an Employee Gmail or mismatched FirebaseAuth token for Admin
                        if (fbUser != null && (adminEmail.isBlank() || fbEmail != adminEmail)) {
                            signOutFirebaseAuthSession()
                        }

                        _currentAdminSessionId.value = UUID.randomUUID().toString()
                        _activeAdminSession.value = admin
                        _activeStaffSession.value = null
                        _currentUser.value = admin
                        _isLoggedIn.value = true
                        persistAuthenticatedSession(admin)

                        val validFbUser = if (isFirebaseCloudSyncAllowed()) {
                            runCatching { Firebase.auth.currentUser }.getOrNull()
                        } else null
                        val validFbEmail = validFbUser?.email.orEmpty().trim().lowercase()
                        if (validFbUser != null && adminEmail.isNotBlank() && validFbEmail == adminEmail) {
                            firebaseRoleStore.saveRoleBinding(validFbUser.uid, validFbUser.email.orEmpty(), UserRole.ADMIN, admin.id)
                            _isCloudEmailVerifiedForSync.value = true
                            _firebaseAuthRoleState.value = _firebaseAuthRoleState.value.copy(
                                isAuthenticated = true,
                                uid = validFbUser.uid,
                                email = validFbUser.email.orEmpty(),
                                role = FirebaseAuthenticatedRole.ADMIN,
                                matchedUserId = admin.id,
                                matchedUserName = admin.name,
                                matchedRoute = admin.route,
                                resolutionSource = "CREDENTIAL_VERIFIED_ADMIN_BINDING"
                            )
                            startAdminDirectorySyncChannel(admin)
                            startCloudRealtimeSyncChannels()
                            ensureAdminOrdersSnapshotListenerActive()
                            registerAndObserveCloudAdminSession(admin, validFbEmail)
                            launch {
                                withContext(Dispatchers.IO) { repository.ensureCsvCatalogComplete() }
                                firestoreSyncManager.syncCatalogReplacementToFirestore(repository.getAllProductsSnapshot())
                                firestoreSyncManager.syncAllCategoriesToFirestore(repository.getAllCategoriesList())
                            }
                        } else {
                            // PIN-only Admin mode until Admin explicitly signs in with Google inside Admin Profile
                            _isCloudEmailVerifiedForSync.value = false
                            _isFirestoreConnected.value = false
                        }
                        syncOrdersWithGoogleSheetSilentlyIfReady()
                        _uiMessage.value = UiMessage.Success("Admin session authorized: ${admin.name}")
                        onSuccess(admin)
                    }.onFailure { err ->
                        val updated = com.example.util.DeviceSecurityManager.recordFailedPinAttempt(getApplication())
                        val errorMsg = if (updated.isLockedOut) {
                            "Too many wrong attempts. Locked for ${updated.remainingSeconds}s."
                        } else {
                            err.message ?: "Invalid credentials for selected role"
                        }
                        _uiMessage.value = UiMessage.Error(errorMsg)
                        onError(errorMsg)
                    }
                } else {
                    val result = repository.authenticateStaff(identifier, pinOrPassword)
                    result.onSuccess { staff ->
                        com.example.util.DeviceSecurityManager.resetPinLockout(getApplication())
                        val staffEmail = staff.email.trim().lowercase()
                        val fbUser = if (isFirebaseCloudSyncAllowed()) {
                            runCatching { Firebase.auth.currentUser }.getOrNull()
                        } else null
                        val fbEmail = fbUser?.email.orEmpty().trim().lowercase()

                        // Never reuse a previous user's FirebaseAuth token on shared phones
                        if (fbUser != null && (staffEmail.isBlank() || fbEmail != staffEmail)) {
                            signOutFirebaseAuthSession()
                        }

                        val prefs = getApplication<Application>().getSharedPreferences("vj_auth_security_prefs", Context.MODE_PRIVATE)
                        val verifiedAtKey = "last_server_verified_at_${staff.id}"
                        val isOnline = networkMonitor.isNetworkOnline.value
                        val matchedFbUser = if (isFirebaseCloudSyncAllowed()) {
                            runCatching { Firebase.auth.currentUser }.getOrNull()
                        } else null

                        // Server verification when online with matching Google account
                        if (isOnline && matchedFbUser != null && staffEmail.isNotBlank()) {
                            val dual = firestoreSyncManager.fetchSelfDirectoryRecordsFromServer(staffEmail)
                            val mergedRecord = FirebaseAuthRoleResolver.mergeDirectoryRecords(
                                dual.authorizedEmail.record,
                                dual.userProfile.record
                            )
                            if (mergedRecord != null) {
                                if (!mergedRecord.isActive) {
                                    repository.toggleEmployeeActiveStatus(staff.id, false, staff.copy(role = UserRole.ADMIN))
                                    signOutFirebaseAuthSession()
                                    val blockedErr = "ACCESS BLOCKED: Your employee account has been deactivated by Admin."
                                    _uiMessage.value = UiMessage.Error(blockedErr)
                                    onError(blockedErr)
                                    return@onSuccess
                                }
                                prefs.edit().putLong(verifiedAtKey, System.currentTimeMillis()).apply()
                            }
                        } else if (!isOnline && staffEmail.isNotBlank()) {
                            val lastVerified = prefs.getLong(verifiedAtKey, 0L)
                            val twelveHoursMs = 12L * 60L * 60L * 1000L
                            if (lastVerified > 0L && (System.currentTimeMillis() - lastVerified) > twelveHoursMs) {
                                val expiredErr = "Offline login expired (12h limit). Please connect to the internet to verify your account."
                                _uiMessage.value = UiMessage.Error(expiredErr)
                                onError(expiredErr)
                                return@onSuccess
                            }
                        }

                        // Device ID binding check (Settings.Secure.ANDROID_ID)
                        val androidId = runCatching {
                            android.provider.Settings.Secure.getString(
                                getApplication<Application>().contentResolver,
                                android.provider.Settings.Secure.ANDROID_ID
                            ).orEmpty().trim()
                        }.getOrDefault("")
                        val defaultPlaceholders = setOf("", "UNBOUND", "DEV-TEST-01", "VJ-LINE-01", "VJ-LINE-02", "VJ-LINE-03", "VJ-LINE-04")
                        if (androidId.isNotBlank()) {
                            if (staff.deviceId.trim() !in defaultPlaceholders && staff.deviceId.trim() != androidId) {
                                val deviceErr = "This account is bound to another device. Ask Admin to Reset Bound Device."
                                _uiMessage.value = UiMessage.Error(deviceErr)
                                onError(deviceErr)
                                return@onSuccess
                            }
                        }

                        _activeStaffSession.value = staff
                        _activeAdminSession.value = null
                        _currentUser.value = staff
                        _isLoggedIn.value = true
                        persistAuthenticatedSession(staff)

                        if (matchedFbUser != null && staffEmail.isNotBlank() && matchedFbUser.email.orEmpty().trim().lowercase() == staffEmail) {
                            firebaseRoleStore.saveRoleBinding(matchedFbUser.uid, matchedFbUser.email.orEmpty(), UserRole.STAFF, staff.id)
                            _firebaseAuthRoleState.value = _firebaseAuthRoleState.value.copy(
                                isAuthenticated = true,
                                uid = matchedFbUser.uid,
                                email = matchedFbUser.email.orEmpty(),
                                role = FirebaseAuthenticatedRole.EMPLOYEE,
                                matchedUserId = staff.id,
                                matchedUserName = staff.name,
                                matchedRoute = staff.route,
                                resolutionSource = "CREDENTIAL_VERIFIED_EMPLOYEE_BINDING"
                            )
                            if (isFirebaseCloudSyncAllowed()) {
                                startCloudRealtimeSyncChannels()
                            }
                        }
                        _uiMessage.value = UiMessage.Success("Welcome, ${staff.name}! Route locked to: ${staff.route}")
                        onSuccess(staff)
                    }.onFailure { err ->
                        val updated = com.example.util.DeviceSecurityManager.recordFailedPinAttempt(getApplication())
                        val errorMsg = if (updated.isLockedOut) {
                            "Too many wrong attempts. Locked for ${updated.remainingSeconds}s."
                        } else {
                            err.message ?: "Invalid credentials for selected role"
                        }
                        _uiMessage.value = UiMessage.Error(errorMsg)
                        onError(errorMsg)
                    }
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    /**
     * Records a cash collection for a delivery staff visit to a shop.
     * Saves to local Room DB, queues for sync, and immediately pushes to Supabase 'cash_collections' table.
     */
    fun recordCashCollection(
        shopId: String,
        shopName: String,
        route: String,
        amountCollected: Double,
        collectedFromPerson: String,
        notes: String,
        count500: Int,
        count200: Int,
        count100: Int,
        count50: Int,
        count20: Int,
        count10: Int,
        countCoins: Int,
        onSuccess: (receiptNumber: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val staff = _currentUser.value
        if (staff.role != UserRole.STAFF) {
            val err = "Only delivery staff can log shop cash collections."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        if (amountCollected <= 0.0) {
            val err = "Collection amount must be greater than ₹0."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(now))
                val timeStr = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
                val receiptNumber = "RCP-$timeStr-${staff.id.takeLast(4)}"
                val collectionId = UUID.randomUUID().toString()

                val entity = com.example.data.model.CashCollectionEntity(
                    id = collectionId,
                    receiptNumber = receiptNumber,
                    shopId = shopId,
                    shopName = shopName,
                    route = route.ifBlank { staff.route },
                    staffId = staff.id,
                    staffName = staff.name,
                    amountCollected = amountCollected,
                    paymentMode = "CASH",
                    collectedFromPerson = collectedFromPerson,
                    notes = notes,
                    count500 = count500,
                    count200 = count200,
                    count100 = count100,
                    count50 = count50,
                    count20 = count20,
                    count10 = count10,
                    countCoins = countCoins,
                    collectionDate = dateStr,
                    isSyncedToSupabase = false,
                    timestamp = now
                )

                // 1. Save to Room database
                repository.insertCashCollection(entity)

                // 2. Queue in sync outbox (with Apps Script webhook fields) & immediately relay
                val cashPayloadJson = org.json.JSONObject().apply {
                    put("action", "CASH_COLLECTION")
                    put("branchId", entity.route.ifBlank { "VJ-HQ" })
                    put("timestamp", now)
                    put("totalAmount", amountCollected)
                    put("staffName", staff.name)
                    put("collectionId", collectionId)
                    put("receiptNumber", receiptNumber)
                    put("amount", amountCollected)
                    put("shopId", shopId)
                    put("shopName", shopName)
                    put("staffId", staff.id)
                    put(
                        "items",
                        org.json.JSONArray().put(
                            org.json.JSONObject().apply {
                                put("collectionId", collectionId)
                                put("receiptNumber", receiptNumber)
                                put("shopId", shopId)
                                put("shopName", shopName)
                                put("paymentMode", "CASH")
                                put("amount", amountCollected)
                            }
                        )
                    )
                }.toString()
                repository.queueOutboxEvent(
                    eventType = "CASH_COLLECTION",
                    entityId = collectionId,
                    payloadJson = cashPayloadJson
                )
                launch {
                    syncPendingOutboxWithFirestoreInternal()
                }
                markDriveDirtyAndScheduleAutoBackup()

                _uiMessage.value = UiMessage.Success("Cash collection ₹$amountCollected logged for $shopName! Receipt: $receiptNumber")
                onSuccess(receiptNumber)
            } catch (e: Exception) {
                val err = "Failed to record cash collection: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Backward-compatible Admin PIN login for testing suite.
     */
    fun loginAsAdmin(pin: String): Boolean {
        var success = false
        viewModelScope.launch {
            val result = repository.authenticateAdmin("", pin)
            result.onSuccess { admin ->
                _activeAdminSession.value = admin
                _uiMessage.value = UiMessage.Success("Welcome, Admin ${admin.name}")
                success = true
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error(err.message ?: "Invalid Admin PIN")
            }
        }
        return success
    }

    /**
     * Backward-compatible Staff PIN login for testing suite.
     */
    fun loginAsStaff(pin: String): Boolean {
        var success = false
        viewModelScope.launch {
            val result = repository.authenticateStaff("", pin)
            result.onSuccess { staff ->
                _activeStaffSession.value = staff
                _currentUser.value = staff
                _isLoggedIn.value = true
                _uiMessage.value = UiMessage.Success("Welcome, ${staff.name} (${staff.route})")
                success = true
            }.onFailure { err ->
                _uiMessage.value = UiMessage.Error(err.message ?: "Invalid Staff PIN")
            }
        }
        return success
    }

    /**
     * Logs out Admin session. Admin & Inward will require re-authentication.
     */
    fun logoutAdmin() {
        val sid = _currentAdminSessionId.value
        val actor = _firebaseUserEmail.value.trim().lowercase()
        if (sid.isNotBlank() && actor.isNotBlank() && isFirebaseCloudSyncAllowed()) {
            viewModelScope.launch {
                runCatching { firestoreSyncManager.revokeAdminSession(sid, actor) }
            }
        }
        clearAdminSessionStateAndListeners()
        signOutFirebaseAuthSession()
        _uiMessage.value = UiMessage.Info("Admin session closed securely.")
    }

    /**
     * Logs out Staff session and clears in-memory carts, drafts, and operational listeners.
     */
    fun logoutStaff() {
        _activeStaffSession.value = null
        _cartItems.value = emptyList()
        _selectedShopForOrder.value = null
        clearNewInboundOrderAlert()
        if (_activeAdminSession.value == null) {
            firestoreSyncManager.stopOperationalListeners()
            stopRepositorySnapshotCollectors()
            firestoreCashClosingRepository.stopObserving()
            _isFirestoreConnected.value = false
            _currentUser.value = unauthenticatedUserPlaceholder
            _isLoggedIn.value = false
            clearPersistedSession()
            signOutFirebaseAuthSession()
        } else {
            _activeAdminSession.value?.let { admin ->
                _currentUser.value = admin
                persistAuthenticatedSession(admin)
                val fbEmail = runCatching { Firebase.auth.currentUser?.email }.getOrNull().orEmpty().trim().lowercase()
                if (admin.email.isBlank() || fbEmail != admin.email.trim().lowercase()) {
                    signOutFirebaseAuthSession()
                }
            }
        }
        _uiMessage.value = UiMessage.Info("Staff session logged out safely.")
    }

    fun showSecurityAlert(message: String) {
        _uiMessage.value = UiMessage.Error(message)
    }

    fun logout() {
        clearAdminSessionStateAndListeners()
        _activeAdminSession.value = null
        _activeStaffSession.value = null
        _currentUser.value = unauthenticatedUserPlaceholder
        _isLoggedIn.value = false
        clearPersistedSession()
        _cartItems.value = emptyList()
        _selectedShopForOrder.value = null
        clearNewInboundOrderAlert()
        signOutFirebaseAuthSession()
        _uiMessage.value = UiMessage.Info("Logged out safely from VJ Agency session.")
    }

    fun switchUserQuickly(user: UserEntity) {
        if (user.role == UserRole.ADMIN) {
            _activeAdminSession.value = user
        } else {
            _activeStaffSession.value = user
        }
        _currentUser.value = user
        _isLoggedIn.value = true
        if (isFirebaseCloudSyncAllowed()) {
            startCloudRealtimeSyncChannels()
        }
        _uiMessage.value = UiMessage.Info("Switched active user to ${user.name} (${user.role.name})")
    }

    fun logSecurityViolation(action: String, details: String) {
        viewModelScope.launch {
            val user = _currentUser.value
            repository.logSecurityViolation(user.id, user.name, action, details)
        }
    }

    // ==========================================
    // TASK 1: ORDER WORKFLOW & WHATSAPP ACTIONS
    // ==========================================

    fun selectShopForOrder(shop: ShopEntity?) {
        _selectedShopForOrder.value = shop
    }

    fun addToCart(
        product: ProductEntity,
        quantity: Int,
        unitType: String = "Tray",
        customUnitPrice: Double? = null,
        variant: ProductVariantEntity? = null
    ) {
        if (quantity <= 0) return
        if (!product.isRateConfigured && (customUnitPrice == null || customUnitPrice <= 0.0)) {
            _uiMessage.value = UiMessage.Error("Rate pending for ${product.name}. Ask Admin to configure a rate before billing.")
            return
        }
        val piecesPerTray = product.safeTrayCount
        val isPiece = unitType.equals("Piece", ignoreCase = true)
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst {
            it.product.id == product.id &&
                it.variant?.id == variant?.id &&
                it.unitType.equals(unitType, ignoreCase = true)
        }
        val newQty = if (index >= 0) current[index].quantity + quantity else quantity
        val baseStockTrays = variant?.stockQty ?: product.stockQty
        val otherLines = current.filterIndexed { idx, c ->
            idx != index && c.product.id == product.id && c.variant?.id == variant?.id
        }
        val otherTrays = otherLines.filter { !it.unitType.equals("Piece", ignoreCase = true) }.sumOf { it.quantity }
        val otherPieces = otherLines.filter { it.unitType.equals("Piece", ignoreCase = true) }.sumOf { it.quantity }
        val combinedTrays = otherTrays + if (isPiece) 0 else newQty
        val combinedPieces = otherPieces + if (isPiece) newQty else 0
        val requiredTrays = combinedTrays + if (combinedPieces > 0) kotlin.math.ceil(combinedPieces / piecesPerTray.toDouble()).toInt() else 0

        if (requiredTrays > baseStockTrays) {
            val label = if (variant != null) "${product.name} (${variant.variantName})" else product.name
            val availableStock = if (isPiece) baseStockTrays * piecesPerTray else baseStockTrays
            _uiMessage.value = UiMessage.Error("Cannot add $newQty $unitType(s) for $label. Total demand ($requiredTrays tray eq.) exceeds available stock ($baseStockTrays trays / $availableStock $unitType)")
            return
        }

        val activeTier = _billingTier.value
        if (index >= 0) {
            current[index] = current[index].copy(
                quantity = newQty,
                trayQuantity = if (isPiece) 0 else newQty,
                pieceQuantity = if (isPiece) newQty else 0,
                customUnitPrice = customUnitPrice ?: current[index].customUnitPrice,
                billingTier = activeTier
            )
        } else {
            current.add(
                CartItem(
                    product = product,
                    quantity = quantity,
                    unitType = unitType,
                    customUnitPrice = customUnitPrice,
                    variant = variant,
                    billingTier = activeTier
                )
            )
        }
        _cartItems.value = current
        val itemLabel = if (variant != null) "${product.name} (${variant.variantName})" else product.name
        _uiMessage.value = UiMessage.Success("Added $itemLabel (x$quantity $unitType) to order")
    }

    fun updateCartItemQuantity(
        productId: String,
        newQty: Int,
        unitType: String = "Tray",
        variantId: String? = null
    ) {
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst {
            it.product.id == productId &&
                it.variant?.id == variantId &&
                (it.unitType.equals(unitType, ignoreCase = true) || current.count { c -> c.product.id == productId && c.variant?.id == variantId } == 1)
        }.let { matched ->
            if (matched >= 0) matched
            else if (variantId == null && current.count { it.product.id == productId } == 1) {
                current.indexOfFirst { it.product.id == productId }
            } else -1
        }
        if (index >= 0) {
            val item = current[index]
            if (newQty <= 0) {
                val removed = current.removeAt(index)
                _cartItems.value = current
                _uiMessage.value = UiMessage.Info("Removed ${removed.displayName} from cart")
                AppSoundEffectManager.playClick()
            } else {
                val piecesPerTray = item.product.safeTrayCount
                val isPiece = item.unitType.equals("Piece", ignoreCase = true)
                val baseStockTrays = item.variant?.stockQty ?: item.product.stockQty
                val otherLines = current.filterIndexed { idx, c ->
                    idx != index && c.product.id == item.product.id && c.variant?.id == item.variant?.id
                }
                val otherTrays = otherLines.filter { !it.unitType.equals("Piece", ignoreCase = true) }.sumOf { it.quantity }
                val otherPieces = otherLines.filter { it.unitType.equals("Piece", ignoreCase = true) }.sumOf { it.quantity }
                val combinedTrays = otherTrays + if (isPiece) 0 else newQty
                val combinedPieces = otherPieces + if (isPiece) newQty else 0
                val requiredTrays = combinedTrays + if (combinedPieces > 0) kotlin.math.ceil(combinedPieces / piecesPerTray.toDouble()).toInt() else 0
                if (requiredTrays > baseStockTrays) {
                    _uiMessage.value = UiMessage.Error("Requested $newQty exceeds available stock ($baseStockTrays trays total)")
                    return
                }
                current[index] = item.copy(
                    quantity = newQty,
                    trayQuantity = if (isPiece) 0 else newQty,
                    pieceQuantity = if (isPiece) newQty else 0
                )
                _cartItems.value = current
            }
        }
    }

    fun removeCartItem(productId: String, unitType: String? = null, variantId: String? = null) {
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst {
            it.product.id == productId &&
                (variantId == null || it.variant?.id == variantId) &&
                (unitType == null || it.unitType.equals(unitType, ignoreCase = true))
        }
        if (index >= 0) {
            val removed = current.removeAt(index)
            _cartItems.value = current
            _uiMessage.value = UiMessage.Info("Removed ${removed.displayName} from cart")
            AppSoundEffectManager.playClick()
        }
    }

    fun clearCart() {
        _cartItems.value = emptyList()
    }

    fun toggleSunlightMode() {
        _isSunlightModeEnabled.value = !_isSunlightModeEnabled.value
        AppSoundEffectManager.playClick()
    }

    fun bindDeviceTerminal(deviceId: String) {
        val ok = DeviceSecurityManager.bindTerminal(getApplication(), deviceId)
        if (ok) {
            _deviceSecurityStatus.value = DeviceSecurityManager.initializeHardwareSecurity(getApplication(), deviceId)
            _uiMessage.value = UiMessage.Success("Device hardware bound to terminal $deviceId")
            AppSoundEffectManager.playSuccess()
        } else {
            _uiMessage.value = UiMessage.Error("Invalid terminal ID $deviceId")
        }
    }

    fun unlockTerminalSecurity(enteredPin: String): Boolean {
        val user = _activeAdminSession.value ?: _currentUser.value
        val ok = DeviceSecurityManager.verifyPinWithLockoutCheck(getApplication(), enteredPin, user.pin)
        if (ok) {
            _deviceSecurityStatus.value = _deviceSecurityStatus.value.copy(isLocked = false, failedAttempts = 0)
            _uiMessage.value = UiMessage.Success("Terminal unlocked successfully")
            AppSoundEffectManager.playSuccess()
            return true
        } else {
            val status = DeviceSecurityManager.initializeHardwareSecurity(getApplication())
            _deviceSecurityStatus.value = status
            _uiMessage.value = UiMessage.Error(if (status.isLocked) "Terminal LOCKED due to multiple failed PIN attempts! Contact Admin." else "Invalid PIN.")
            AppSoundEffectManager.playError()
            return false
        }
    }

    fun triggerBackupExport(context: Context, onResult: (DailyBackupManager.BackupResult) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val res = DailyBackupManager.generateDailyBackup(context, database)
                if (res.success) {
                    _uiMessage.value = UiMessage.Success("Daily Backup Verified (SHA-256: ${res.sha256Checksum.take(8)}... Total: ${res.totalRecords} records)")
                    AppSoundEffectManager.playSuccess()
                } else {
                    _uiMessage.value = UiMessage.Error("Backup failed: ${res.errorMessage}")
                    AppSoundEffectManager.playError()
                }
                onResult(res)
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Backup export error: ${e.message}")
            }
        }
    }

    // 1-Tap Quick Combo Presets
    fun applyTeaStallPreset() {
        val prods = products.value.filter { it.isRateConfigured }
        if (prods.isEmpty()) {
            _uiMessage.value = UiMessage.Error("No priced products available yet. Ask Admin to configure inventory rates.")
            return
        }
        val tonedMilk = prods.find { it.sku.contains("TONED", ignoreCase = true) || it.name.contains("Toned", ignoreCase = true) } ?: prods.firstOrNull()
        val fullCream = prods.find { it.sku.contains("FCM", ignoreCase = true) || it.name.contains("Full Cream", ignoreCase = true) || it.name.contains("Standard", ignoreCase = true) }
        val curd = prods.find { it.sku.contains("CURD", ignoreCase = true) || it.name.contains("Curd", ignoreCase = true) }

        val activeTier = _billingTier.value
        val newCart = mutableListOf<CartItem>()
        tonedMilk?.let { newCart.add(CartItem(product = it, quantity = 2, unitType = "Tray", billingTier = activeTier)) }
        fullCream?.let { newCart.add(CartItem(product = it, quantity = 1, unitType = "Tray", billingTier = activeTier)) }
        curd?.let { newCart.add(CartItem(product = it, quantity = 10, unitType = "Piece", billingTier = activeTier)) }

        if (newCart.isNotEmpty()) {
            _cartItems.value = newCart
            AppSoundEffectManager.playSuccess()
            _uiMessage.value = UiMessage.Success("Applied 'Tea Stall Combo': 2 Trays Toned + 1 Tray FCM + 10 Curd")
        }
    }

    fun applyGroceryPreset() {
        val prods = products.value.filter { it.isRateConfigured }
        if (prods.isEmpty()) {
            _uiMessage.value = UiMessage.Error("No priced products available yet. Ask Admin to configure inventory rates.")
            return
        }
        val stdMilk = prods.find { it.sku.contains("SM", ignoreCase = true) || it.name.contains("Standard", ignoreCase = true) } ?: prods.firstOrNull()
        val tonedMilk = prods.find { it.sku.contains("TONED", ignoreCase = true) || it.name.contains("Toned", ignoreCase = true) }
        val curd = prods.find { it.sku.contains("CURD", ignoreCase = true) || it.name.contains("Curd", ignoreCase = true) }

        val activeTier = _billingTier.value
        val newCart = mutableListOf<CartItem>()
        stdMilk?.let { newCart.add(CartItem(product = it, quantity = 1, unitType = "Tray", billingTier = activeTier)) }
        tonedMilk?.let { newCart.add(CartItem(product = it, quantity = 1, unitType = "Tray", billingTier = activeTier)) }
        curd?.let { newCart.add(CartItem(product = it, quantity = 12, unitType = "Piece", billingTier = activeTier)) }

        if (newCart.isNotEmpty()) {
            _cartItems.value = newCart
            AppSoundEffectManager.playSuccess()
            _uiMessage.value = UiMessage.Success("Applied 'Grocery Store Combo': 1 Tray Std + 1 Tray Toned + 12 Curd")
        }
    }

    fun applyRepeatYesterdayPreset(shopId: String) {
        val pastOrders = orders.value.filter { it.shopId == shopId }.sortedByDescending { it.createdAt }
        val lastOrder = pastOrders.firstOrNull()
        if (lastOrder == null) {
            _uiMessage.value = UiMessage.Info("No previous bill found for this shop. Using quick preset instead.")
            applyTeaStallPreset()
            return
        }

        viewModelScope.launch {
            try {
                val pastItems = repository.getOrderItems(lastOrder.id)
                val prods = products.value
                val activeTier = _billingTier.value
                val newCart = mutableListOf<CartItem>()

                for (itm in pastItems) {
                    val liveProd = prods.find { it.id == itm.productId }
                    if (liveProd != null) {
                        val matchedVariant = itm.variantId?.let { vId ->
                            variants.value.find { v -> v.id == vId }
                        }
                        newCart.add(
                            CartItem(
                                product = liveProd,
                                quantity = itm.quantity,
                                unitType = itm.unit,
                                variant = matchedVariant,
                                billingTier = activeTier
                            )
                        )
                    }
                }
                if (newCart.isNotEmpty()) {
                    _cartItems.value = newCart
                    AppSoundEffectManager.playSuccess()
                    _uiMessage.value = UiMessage.Success("Repeated previous order (${newCart.size} items loaded at live ${activeTier.displayLabel})")
                }
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Failed to repeat order: ${e.message}")
            }
        }
    }

    fun applyQuickTrayIncrement(product: ProductEntity, traysToAdd: Int, variant: ProductVariantEntity? = null) {
        addToCart(product, traysToAdd, unitType = "Tray", variant = variant)
        AppSoundEffectManager.playClick()
    }

    fun applyQuickPieceIncrement(product: ProductEntity, piecesToAdd: Int = 1, variant: ProductVariantEntity? = null) {
        addToCart(product, piecesToAdd, unitType = "Piece", variant = variant)
        AppSoundEffectManager.playClick()
    }

    /**
     * Executes order submission with strict transaction safety.
     * @param sendWhatsApp If false (Option A: Submit), bill is saved to DB and user returned. No WhatsApp opened.
     *                     If true (Option B: Submit and Send Message), bill is saved to DB first,
     *                     then WhatsApp chat is opened directly for the registered retailer's phone.
     */
    fun submitOrder(
        sendWhatsApp: Boolean,
        context: Context,
        onSuccess: (OrderEntity) -> Unit = {}
    ) {
        if (_isSubmitting.value) return // Prevent duplicate clicks during processing

        val shop = _selectedShopForOrder.value
        if (shop == null) {
            _uiMessage.value = UiMessage.Error("Please select a retailer shop first")
            return
        }
        val items = _cartItems.value
        if (items.isEmpty()) {
            _uiMessage.value = UiMessage.Error("Cart is empty. Add Arokya products before submitting.")
            return
        }

        // Validate retailer phone number if WhatsApp delivery requested
        var formattedPhone: String? = null
        if (sendWhatsApp) {
            formattedPhone = WhatsAppHelper.formatIndianMobileNumber(shop.phone)
            if (formattedPhone == null) {
                _uiMessage.value = UiMessage.Error(
                    "Invalid registered mobile number for ${shop.name}: '${shop.phone}'. Must be a 10-digit mobile number."
                )
                return
            }
        }

        val staff = _currentUser.value
        _isSubmitting.value = true

        viewModelScope.launch {
            try {
                // 1. Atomically validate, deduct stock, and save order to SQLite
                val result = repository.confirmOrder(
                    shop = shop,
                    staff = staff,
                    cartItems = items,
                    customerType = _billingTier.value.customerTypeLabel
                )
                if (result.isSuccess) {
                    val order = result.getOrThrow()
                    _cartItems.value = emptyList()
                    _activeSettlementOrder.value = order
                    markDriveDirtyAndScheduleAutoBackup()

                    // Asynchronously sync order & atomic stock deduction to Firebase Firestore (and Google Sheets strictly on Admin consoles)
                    locallySubmittedOrderIds.add(order.id)
                    viewModelScope.launch {
                        val distinctProductIds = items.map { it.product.id }.distinct()
                        inFlightStockTxProductIds.addAll(distinctProductIds)
                        try {
                            val orderItems = repository.getOrderItems(order.id)
                            val fallbackProducts = distinctProductIds.mapNotNull { pId ->
                                repository.getProductById(pId)?.let { pId to it }
                            }.toMap()
                            val fallbackVariants = distinctProductIds.associateWith { pId ->
                                repository.getVariantsForProduct(pId)
                            }

                            // Update local low-stock monitor immediately with Room's deducted quantities
                            for ((pId, prod) in fallbackProducts) {
                                stockMonitoringService.onRemoteProductStockChanged(
                                    productId = pId,
                                    newStockQty = prod.stockQty,
                                    isRealtimeActive = _isFirestoreConnected.value
                                )
                            }

                            val txResult = firestoreSyncManager.commitConfirmedOrderWithStockDeduction(
                                order = order,
                                items = orderItems,
                                fallbackProducts = fallbackProducts,
                                fallbackVariants = fallbackVariants,
                                route = shop.route
                            )
                            txResult.onSuccess { authoritativeStocks ->
                                val now = System.currentTimeMillis()
                                for ((pId, authStock) in authoritativeStocks) {
                                    repository.reconcileProductStockFromCloud(pId, authStock, now)
                                    stockMonitoringService.onRemoteProductStockChanged(
                                        productId = pId,
                                        newStockQty = authStock,
                                        isRealtimeActive = _isFirestoreConnected.value
                                    )
                                }
                                val updatedVan = repository.getVanInventoryForStaff(staff.id)
                                if (updatedVan.isNotEmpty()) {
                                    firestoreSyncManager.pushVanInventoryEntries(updatedVan, route = shop.route)
                                }
                            }.onFailure {
                                // Fallback so queued offline orders still push cleanly via WorkManager when signal returns
                                Log.w("AgencyViewModel", "Atomic stock transaction deferred: ${it.message}")
                                com.example.data.firestore.BackgroundOutboxSyncWorker.enqueueConnectedFlush(getApplication())
                            }
                            val webhookUrl = _sheetWebhookUrl.value.trim()
                            if (webhookUrl.isNotBlank()) {
                                val webhookRes = googleSheetsSyncRepository.postOrderToWebhook(
                                    order = order,
                                    items = orderItems,
                                    route = shop.route,
                                    overrideUrl = webhookUrl
                                )
                                if (webhookRes.isSuccess) {
                                    _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                                    val wb = googleSheetsSyncRepository.getSavedWorkbook()
                                    if (wb != null) {
                                        _googleSheetsWorkbook.value = wb
                                        _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(wb)
                                    }
                                    firestoreSyncManager.logSyncEvent(
                                        "OUTBOUND_GOOGLE_SHEETS",
                                        "GOOGLE_SHEETS",
                                        "Posted Order #${order.id.takeLast(6)} (${shop.name}, ₹${order.totalAmount.toInt()}) to Apps Script Webhook",
                                        webhookRes.getOrNull()?.latencyMs ?: 24L,
                                        true
                                    )
                                }
                            } else if (_activeAdminSession.value != null) {
                                val cachedToken = com.example.data.sheets.GoogleSheetsOAuthHelper.getCachedTokenOrNull()
                                if (!cachedToken.isNullOrBlank() && _googleSheetsWorkbook.value != null) {
                                    val sheetRes = googleSheetsSyncRepository.pushOrderToSheet(
                                        context = getApplication(),
                                        order = order,
                                        items = orderItems,
                                        route = shop.route,
                                        explicitAccessToken = cachedToken
                                    )
                                    if (sheetRes.isSuccess) {
                                        _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("AgencyViewModel", "Firestore/Sheets instant order push: ${e.message}")
                        } finally {
                            inFlightStockTxProductIds.removeAll(distinctProductIds.toSet())
                        }
                    }

                    if (!sendWhatsApp) {
                        // OPTION A: Submit Only
                        _uiMessage.value = UiMessage.Success(
                            "Order ${order.id} confirmed & saved! ₹${order.totalAmount} CASH collected. Bill permanently stored."
                        )
                        onSuccess(order)
                    } else {
                        // OPTION B: Submit and Send Message
                        // Retrieve order items snapshot for accurate historical bill content
                        val orderItems = repository.getOrderItems(order.id)
                        val message = generateWhatsAppInvoiceMessage(order, orderItems, shop)

                        // Launch WhatsApp directly for the registered customer's phone
                        val launchResult = WhatsAppHelper.shareOrderToCustomer(context, shop.phone, message)
                        when (launchResult) {
                            is WhatsAppLaunchResult.Success -> {
                                _uiMessage.value = UiMessage.Success(
                                    "Order ${order.id.takeLast(8)} saved! WhatsApp bill opened for ${shop.name} (${shop.phone}). Review and send."
                                )
                            }
                            is WhatsAppLaunchResult.Failure -> {
                                _uiMessage.value = UiMessage.Info(
                                    "Order ${order.id.takeLast(8)} saved! Could not open WhatsApp: ${launchResult.reason}. You can retry from bill details."
                                )
                            }
                        }
                        onSuccess(order)
                    }
                } else {
                    _uiMessage.value = UiMessage.Error(
                        result.exceptionOrNull()?.message ?: "Order confirmation failed"
                    )
                }
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Error processing order: ${e.localizedMessage}")
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun updateSettlementCashCollected(orderId: String, cashAmount: Double) {
        viewModelScope.launch {
            try {
                repository.updateOrderCashReceived(orderId, cashAmount)
                _activeSettlementOrder.value = _activeSettlementOrder.value?.copy(cashReceived = cashAmount)
                val order = _activeSettlementOrder.value ?: repository.getOrderById(orderId)
                val paymentRoute = order?.let { repository.getShopById(it.shopId)?.route }
                    ?: (_activeAdminSession.value ?: _currentUser.value).route
                firestoreSyncManager.pushPayment(
                    orderId = orderId,
                    shopId = order?.shopId ?: "",
                    shopName = order?.shopName ?: "",
                    staffId = order?.staffId ?: "",
                    amountCollected = cashAmount,
                    changeReturned = (cashAmount - (order?.totalAmount ?: 0.0)).coerceAtLeast(0.0),
                    route = paymentRoute
                )
                if (order != null) {
                    firestoreSyncManager.pushOrderStatusUpdate(
                        orderId = orderId,
                        status = order.status,
                        deliveryStatus = order.deliveryStatus,
                        cashReceived = cashAmount,
                        fallbackOrder = order,
                        route = paymentRoute
                    )
                    if (_googleSheetsWorkbook.value != null) {
                        val orderItems = repository.getOrderItems(orderId)
                        val shopRoute = repository.getShopById(order.shopId)?.route ?: "Assigned Beat"
                        googleSheetsSyncRepository.updateOrderStatusInSheet(
                            context = getApplication(),
                            orderId = orderId,
                            status = order.status,
                            deliveryStatus = order.deliveryStatus,
                            cashReceived = cashAmount,
                            fallbackOrder = order,
                            fallbackItems = orderItems,
                            fallbackRoute = shopRoute
                        )
                        _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                    }
                    markDriveDirtyAndScheduleAutoBackup()
                }
            } catch (e: Exception) {
                Log.e("AgencyViewModel", "Failed to update settlement cash: ${e.message}")
            }
        }
    }

    fun dismissSettlementAndCloseOrder() {
        _activeSettlementOrder.value = null
        _cartItems.value = emptyList()
        _selectedShopForOrder.value = null
        AppSoundEffectManager.playCashDrawer()
    }

    /**
     * Resends WhatsApp invoice from saved bill screen without recreating the order.
     * Can send directly to customer or to the VJ Agency Business HQ WhatsApp (+91 79047 46001).
     */
    fun resendOrderWhatsApp(order: OrderEntity, context: Context, sendToBusinessHq: Boolean = false) {
        viewModelScope.launch {
            val shop = repository.getShopById(order.shopId)
            val items = repository.getOrderItems(order.id)
            val message = generateWhatsAppInvoiceMessage(order, items, shop)
            val launchResult = if (sendToBusinessHq) {
                WhatsAppHelper.shareToBusinessWhatsApp(context, message)
            } else {
                WhatsAppHelper.shareOrderToCustomer(context, shop?.phone, message)
            }
            when (launchResult) {
                is WhatsAppLaunchResult.Success -> {
                    val dest = if (sendToBusinessHq) "VJ Agency Business HQ (+91 79047 46001)" else "${order.shopName} (${shop?.phone ?: "WhatsApp"})"
                    _uiMessage.value = UiMessage.Success("WhatsApp bill opened for $dest")
                }
                is WhatsAppLaunchResult.Failure -> {
                    _uiMessage.value = UiMessage.Error(launchResult.reason)
                }
            }
        }
    }

    /**
     * Shares structured text summary of the current live cart on WhatsApp.
     */
    fun shareCurrentCartWhatsApp(context: Context, toBusinessHq: Boolean = false) {
        val shop = _selectedShopForOrder.value
        val items = _cartItems.value
        if (items.isEmpty()) {
            _uiMessage.value = UiMessage.Error("Cart is empty. Add products to share bill summary.")
            return
        }
        val staff = _currentUser.value
        val message = WhatsAppHelper.generateCartStructuredSummary(
            shop = shop,
            staffName = staff.name,
            cartItems = items,
            businessWhatsApp = WhatsAppHelper.BUSINESS_WHATSAPP_DISPLAY
        )
        val launchResult = if (toBusinessHq) {
            WhatsAppHelper.shareToBusinessWhatsApp(context, message)
        } else {
            WhatsAppHelper.shareOrderToCustomer(context, shop?.phone, message)
        }
        when (launchResult) {
            is WhatsAppLaunchResult.Success -> {
                val dest = if (toBusinessHq) "VJ Agency Business HQ (+91 79047 46001)" else (shop?.name ?: "Customer WhatsApp")
                _uiMessage.value = UiMessage.Success("WhatsApp summary opened for $dest")
            }
            is WhatsAppLaunchResult.Failure -> {
                _uiMessage.value = UiMessage.Error(launchResult.reason)
            }
        }
    }

    // ==========================================
    // RETAILER & PRODUCT MANAGEMENT
    // ==========================================

    fun registerNewShop(name: String, ownerName: String, phone: String, address: String, route: String) {
        if (name.isBlank() || phone.isBlank()) {
            _uiMessage.value = UiMessage.Error("Shop Name and Phone number are required")
            return
        }
        val staff = _currentUser.value
        val shopId = "SHP-${UUID.randomUUID().toString().take(6).uppercase()}"
        val newShop = ShopEntity(
            id = shopId,
            name = name.trim(),
            ownerName = ownerName.trim().ifEmpty { "Retailer Owner" },
            phone = phone.trim(),
            address = address.trim().ifEmpty { "Beat Location" },
            route = route.trim().ifEmpty { staff.route },
            creditLimit = 0.0, // Strictly 0
            status = "ACTIVE",
            registeredByStaffId = staff.id,
            registeredByStaffName = staff.name
        )

        viewModelScope.launch {
            val result = repository.registerShop(newShop, staff)
            if (result.isSuccess) {
                _selectedShopForOrder.value = newShop
                launch {
                    firestoreSyncManager.pushShop(newShop)
                }
                _uiMessage.value = UiMessage.Success("Retailer '${newShop.name}' registered & activated for Arokya delivery!")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Registration failed")
            }
        }
    }

    fun updateSellingPrice(productId: String, newPrice: Double) {
        val user = _activeAdminSession.value ?: _currentUser.value
        if (user.role != UserRole.ADMIN) {
            logSecurityViolation("UPDATE_SELLING_PRICE", "Staff '${user.name}' tried to modify product price.")
            _uiMessage.value = UiMessage.Error("Admin alone can change VJ selling prices. Staff modification is prohibited.")
            return
        }
        viewModelScope.launch {
            val product = repository.getProductById(productId) ?: products.value.find { it.id == productId }
            val mrp = product?.mrp ?: 0.0
            val purchaseCost = product?.purchaseCost

            // 1. Persist price & atomic outbox entry in local Room SQLite (IO)
            val result = repository.updateSellingPriceWithOutbox(productId, newPrice, user)
            if (result.isSuccess) {
                val outboxKey = result.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()
                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = UiMessage.Success(
                    if (firebaseReady) "VJ selling price updated to ₹$newPrice • Syncing live..."
                    else "VJ selling price updated to ₹$newPrice (Saved offline)"
                )
                if (firebaseReady && product != null) {
                    launch(Dispatchers.IO) {
                        val txRes = firestoreSyncManager.commitPriceUpdateTransaction(
                            product = product,
                            newSellingPrice = newPrice,
                            newMrp = mrp,
                            newPurchaseCost = purchaseCost,
                            idempotencyKey = outboxKey
                        )
                        if (txRes.isSuccess) {
                            val authoritativeStock = txRes.getOrThrow()
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            repository.reconcileProductStockFromCloud(productId, authoritativeStock, System.currentTimeMillis())
                            stockMonitoringService.onRemoteProductStockChanged(productId, authoritativeStock, _isFirestoreConnected.value)
                            _uiMessage.value = UiMessage.Success("VJ selling price updated to ₹$newPrice & synced atomically")
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    }
                }
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Price update failed")
            }
        }
    }

    fun restockProduct(productId: String, quantity: Int) {
        val user = _activeAdminSession.value ?: _currentUser.value
        if (user.role != UserRole.ADMIN) {
            logSecurityViolation("RESTOCK_INVENTORY", "Staff '${user.name}' tried to manually adjust stock.")
            _uiMessage.value = UiMessage.Error("Only Admin can adjust stock levels")
            return
        }
        viewModelScope.launch {
            val preEditProd = repository.getProductById(productId) ?: products.value.find { it.id == productId }
            val result = repository.restockProductWithOutbox(productId, quantity, user)
            if (result.isSuccess) {
                val outboxKey = result.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()
                val prod = repository.getProductById(productId) ?: products.value.find { it.id == productId }
                if (prod != null) {
                    stockMonitoringService.onRemoteProductStockChanged(productId, prod.stockQty, _isFirestoreConnected.value)
                }
                val firebaseReady = isFirebaseCloudSyncAllowed()
                val signedQty = if (quantity >= 0) "+$quantity" else "$quantity"
                _uiMessage.value = UiMessage.Success(
                    if (firebaseReady && prod != null) "Stock $signedQty crates updated (${prod.stockQty} live) • Syncing..."
                    else "Adjusted stock by $signedQty crates locally"
                )
                if (firebaseReady && prod != null) {
                    launch(Dispatchers.IO) {
                        inFlightStockTxProductIds.add(productId)
                        try {
                            val txRes = firestoreSyncManager.commitStockDeltaTransaction(
                                product = prod,
                                deltaCrates = quantity,
                                idempotencyKey = outboxKey,
                                preDeltaStockFallback = preEditProd?.stockQty ?: prod.stockQty
                            )
                            if (txRes.isSuccess) {
                                val authoritativeStock = txRes.getOrThrow()
                                repository.markOutboxEventSyncedByKey(outboxKey)
                                repository.reconcileProductStockFromCloud(productId, authoritativeStock, System.currentTimeMillis())
                                stockMonitoringService.onRemoteProductStockChanged(productId, authoritativeStock, _isFirestoreConnected.value)
                                _uiMessage.value = UiMessage.Success("Restocked $signedQty crates (Live stock: $authoritativeStock)")
                            } else {
                                repository.markOutboxEventRetryByKey(outboxKey)
                            }
                        } finally {
                            inFlightStockTxProductIds.remove(productId)
                        }
                    }
                }
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Adjustment failed")
            }
        }
    }

    // ==========================================
    // PRODUCT VARIANT MANAGEMENT (ADMIN ONLY)
    // ==========================================

    fun saveProductVariant(
        productId: String,
        existingVariantId: String? = null,
        attributeType: String,
        attributeValue: String,
        sku: String,
        stockQty: Int,
        priceAdjustment: Double,
        mrpAdjustment: Double,
        onSuccess: (ProductVariantEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can define or edit product variants."
            logSecurityViolation("SAVE_PRODUCT_VARIANT", "Staff '${admin.name}' attempted to manage product variants.")
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        val cleanAttrType = attributeType.trim().ifEmpty { "Size" }
        val cleanAttrVal = attributeValue.trim()
        val variantId = existingVariantId ?: "VAR-${productId.takeLast(6)}-${UUID.randomUUID().toString().take(5).uppercase(Locale.US)}"
        val variant = ProductVariantEntity(
            id = variantId,
            productId = productId,
            attributeType = cleanAttrType,
            attributeValue = cleanAttrVal,
            variantName = "$cleanAttrType: $cleanAttrVal",
            sku = sku.trim().uppercase(Locale.US),
            stockQty = stockQty,
            priceAdjustment = priceAdjustment,
            mrpAdjustment = mrpAdjustment,
            isActive = true,
            updatedAt = System.currentTimeMillis()
        )

        viewModelScope.launch {
            val result = repository.saveProductVariantWithOutbox(variant, admin)
            if (result.isSuccess) {
                val (saved, outboxKey) = result.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()
                val parent = repository.getProductById(productId)
                val allForProduct = repository.getVariantsForProduct(productId)
                var syncedLive = false
                if (parent != null) {
                    inFlightStockTxProductIds.add(productId)
                    try {
                        val txRes = firestoreSyncManager.commitVariantMutationTransaction(
                            product = parent,
                            mutationType = VariantMutationType.UPSERT,
                            variant = saved,
                            localFallbackVariants = allForProduct,
                            idempotencyKey = outboxKey
                        )
                        if (txRes.isSuccess) {
                            val (authStock, mergedVariants) = txRes.getOrThrow()
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            repository.reconcileVariantsFromCloud(productId, authStock, mergedVariants)
                            stockMonitoringService.onRemoteProductStockChanged(productId, authStock, _isFirestoreConnected.value)
                            syncedLive = true
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    } finally {
                        inFlightStockTxProductIds.remove(productId)
                    }
                }
                _uiMessage.value = if (syncedLive) {
                    UiMessage.Success("Variant '${saved.variantName}' (${saved.sku}) saved & synced atomically!")
                } else {
                    UiMessage.Info("Variant '${saved.variantName}' saved locally; queued for atomic cloud sync")
                }
                AppSoundEffectManager.playActionSuccess()
                onSuccess(saved)
            } else {
                val err = result.exceptionOrNull()?.message ?: "Failed to save variant"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun deleteProductVariant(
        variantId: String,
        productId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can delete product variants."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val result = repository.deleteProductVariantWithOutbox(variantId, admin)
            if (result.isSuccess) {
                val outboxKey = result.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()
                val parent = repository.getProductById(productId)
                val remaining = repository.getVariantsForProduct(productId)
                if (parent != null) {
                    inFlightStockTxProductIds.add(productId)
                    try {
                        val txRes = firestoreSyncManager.commitVariantMutationTransaction(
                            product = parent,
                            mutationType = VariantMutationType.DELETE,
                            variantId = variantId,
                            localFallbackVariants = remaining,
                            idempotencyKey = outboxKey
                        )
                        if (txRes.isSuccess) {
                            val (authStock, mergedVariants) = txRes.getOrThrow()
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            repository.reconcileVariantsFromCloud(productId, authStock, mergedVariants)
                            stockMonitoringService.onRemoteProductStockChanged(productId, authStock, _isFirestoreConnected.value)
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    } finally {
                        inFlightStockTxProductIds.remove(productId)
                    }
                }
                _uiMessage.value = UiMessage.Info("Product variant deleted.")
                AppSoundEffectManager.playClick()
                onSuccess()
            } else {
                val err = result.exceptionOrNull()?.message ?: "Failed to delete variant"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun adjustVariantStock(variantId: String, deltaQty: Int) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can adjust variant stock levels.")
            return
        }
        viewModelScope.launch {
            val result = repository.adjustVariantStockWithOutbox(variantId, deltaQty, admin)
            if (result.isSuccess) {
                val (updated, outboxKey) = result.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()
                val parent = repository.getProductById(updated.productId)
                val allForProduct = repository.getVariantsForProduct(updated.productId)
                var authoritativeVariantStock = updated.stockQty
                var syncedLive = false
                if (parent != null) {
                    inFlightStockTxProductIds.add(updated.productId)
                    try {
                        val txRes = firestoreSyncManager.commitVariantMutationTransaction(
                            product = parent,
                            mutationType = VariantMutationType.ADJUST_DELTA,
                            variant = updated,
                            variantId = variantId,
                            deltaQty = deltaQty,
                            localFallbackVariants = allForProduct,
                            idempotencyKey = outboxKey
                        )
                        if (txRes.isSuccess) {
                            val (authParentStock, mergedVariants) = txRes.getOrThrow()
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            repository.reconcileVariantsFromCloud(updated.productId, authParentStock, mergedVariants)
                            stockMonitoringService.onRemoteProductStockChanged(updated.productId, authParentStock, _isFirestoreConnected.value)
                            authoritativeVariantStock = mergedVariants.firstOrNull { it.id == variantId }?.stockQty
                                ?: updated.stockQty
                            syncedLive = true
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    } finally {
                        inFlightStockTxProductIds.remove(updated.productId)
                    }
                }
                _uiMessage.value = if (syncedLive) {
                    UiMessage.Success("${updated.variantName} stock synced atomically to $authoritativeVariantStock crates")
                } else {
                    UiMessage.Info("${updated.variantName} stock ($authoritativeVariantStock) queued for atomic cloud sync")
                }
                AppSoundEffectManager.playClick()
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Stock adjustment failed")
            }
        }
    }

    fun clearInwardSyncState() {
        _inwardSyncState.value = SupplierInwardSyncState.Idle
    }

    fun recordArokyaPurchase(
        supplier: ArokyaSupplierEntity,
        invoiceNumber: String,
        items: List<PurchaseCartItem>,
        notes: String,
        invoiceDateOverride: String? = null
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            logSecurityViolation("RECORD_PURCHASE", "Staff '${admin.name}' tried to record supplier purchase.")
            _uiMessage.value = UiMessage.Error("Only Admin can record Arokya supplier purchases")
            return
        }
        viewModelScope.launch {
            _inwardSyncState.value = SupplierInwardSyncState.Syncing
            val prePurchaseStocks = items.associate { item ->
                item.product.id to (repository.getProductById(item.product.id)?.stockQty ?: item.product.stockQty)
            }
            val result = repository.recordArokyaPurchaseInvoice(
                supplier = supplier,
                invoiceNumber = invoiceNumber,
                items = items,
                notes = notes,
                admin = admin,
                invoiceDateOverride = invoiceDateOverride
            )
            if (result.isSuccess) {
                val inv = result.getOrThrow()
                val outboxKey = "PUR-${inv.id}"
                markDriveDirtyAndScheduleAutoBackup()
                val distinctIds = items.map { it.product.id }.toSet()
                for (pId in distinctIds) {
                    val localUpdated = repository.getProductById(pId)
                    if (localUpdated != null) {
                        stockMonitoringService.onRemoteProductStockChanged(pId, localUpdated.stockQty, _isFirestoreConnected.value)
                    }
                }
                if (!isFirebaseCloudSyncAllowed()) {
                    _inwardSyncState.value = SupplierInwardSyncState.SavedLocallyPendingAuth(
                        invoiceNumber = inv.invoiceNumber,
                        totalCrates = inv.totalCratesOrUnits,
                        batchSummary = inv.batchSummary
                    )
                    _uiMessage.value = UiMessage.Success(
                        "Inward ${inv.invoiceNumber} (+${inv.totalCratesOrUnits} crates) saved locally."
                    )
                    return@launch
                }
                launch(Dispatchers.IO) {
                    inFlightStockTxProductIds.addAll(distinctIds)
                    try {
                        val fsResult = firestoreSyncManager.commitSupplierInwardPurchaseAndInventory(
                            invoice = inv,
                            items = items,
                            prePurchaseStocks = prePurchaseStocks
                        )
                        if (fsResult.isSuccess) {
                            val authoritativeStocks = fsResult.getOrThrow()
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            val now = System.currentTimeMillis()
                            for ((pId, authStock) in authoritativeStocks) {
                                repository.reconcileProductStockFromCloud(pId, authStock, now)
                                stockMonitoringService.onRemoteProductStockChanged(pId, authStock, _isFirestoreConnected.value)
                            }
                            _inwardSyncState.value = SupplierInwardSyncState.SyncedToFirestore(
                                invoiceNumber = inv.invoiceNumber,
                                totalCrates = inv.totalCratesOrUnits,
                                batchSummary = inv.batchSummary,
                                timestamp = now
                            )
                            _uiMessage.value = UiMessage.Success(
                                "Inward ${inv.invoiceNumber} (+${inv.totalCratesOrUnits} crates, Batch: ${inv.batchSummary}) synced atomically!"
                            )
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                            val errMsg = fsResult.exceptionOrNull()?.localizedMessage ?: "Cloud sync deferred"
                            _inwardSyncState.value = SupplierInwardSyncState.Error(errMsg)
                            _uiMessage.value = UiMessage.Info("Saved locally & queued for cloud sync: $errMsg")
                        }
                    } finally {
                        inFlightStockTxProductIds.removeAll(distinctIds)
                    }
                }
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "Purchase recording failed"
                _inwardSyncState.value = SupplierInwardSyncState.Error(errMsg)
                _uiMessage.value = UiMessage.Error(errMsg)
            }
        }
    }

    fun addSupplier(
        name: String,
        code: String,
        contactPerson: String,
        phone: String,
        email: String,
        plantLocation: String,
        gstin: String,
        initialCredit: Double = 0.0,
        paymentTerms: String = "15 Days Net Credit"
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can add Arokya suppliers")
            return
        }
        val cleanCode = code.trim().ifEmpty { "ARO-${System.currentTimeMillis() % 1000}" }
        val supplierId = "SUP-ARO-${System.currentTimeMillis() % 10000}"
        val newSupplier = ArokyaSupplierEntity(
            id = supplierId,
            name = name.trim(),
            supplierCode = cleanCode,
            contactPerson = contactPerson.trim(),
            phone = phone.trim(),
            email = email.trim(),
            plantLocation = plantLocation.trim().ifEmpty { "Regional Processing Plant" },
            gstin = gstin.trim().ifEmpty { "33AAACH1234A1Z5" },
            outstandingCreditBalance = initialCredit.coerceAtLeast(0.0),
            paymentTerms = paymentTerms.trim(),
            isActive = true
        )

        viewModelScope.launch {
            val result = repository.addSupplier(newSupplier, admin)
            if (result.isSuccess) {
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Supplier '${newSupplier.name}' registered with initial credit ₹$initialCredit")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Failed to add supplier")
            }
        }
    }

    fun recordSupplierPayment(
        supplierId: String,
        amount: Double,
        paymentMode: String = "BANK_TRANSFER_NEFT",
        reference: String = "REF-${System.currentTimeMillis() % 100000}"
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can record supplier credit payments")
            return
        }
        viewModelScope.launch {
            val result = repository.recordSupplierPayment(supplierId, amount, paymentMode, reference, admin)
            if (result.isSuccess) {
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Supplier payment of ₹$amount recorded! Outstanding credit updated.")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Failed to record payment")
            }
        }
    }

    fun updateSupplierCreditBalance(supplierId: String, newBalance: Double) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can update supplier credit balance")
            return
        }
        viewModelScope.launch {
            val result = repository.updateSupplierCreditBalance(supplierId, newBalance, admin)
            if (result.isSuccess) {
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Supplier credit balance updated to ₹$newBalance")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Failed to update credit balance")
            }
        }
    }

    fun submitDailyCashClosing(
        totalExpectedCash: Double,
        actualCountedCash: Double,
        variance: Double,
        notes: String,
        count500: Int,
        count200: Int,
        count100: Int,
        count50: Int,
        count20: Int,
        count10: Int,
        countCoins: Int,
        totalOrders: Int,
        targetStaffOverride: UserEntity? = null
    ) {
        val actingUser = _activeAdminSession.value ?: _currentUser.value
        val staff = targetStaffOverride ?: _currentUser.value
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val closingId = "VJ-CLS-${dateStr}-${staff.id.takeLast(4)}"

        val closing = DailyClosingEntity(
            id = closingId,
            dateStr = dateStr,
            staffId = staff.id,
            staffName = staff.name,
            totalOrders = totalOrders,
            totalExpectedCash = totalExpectedCash,
            actualCountedCash = actualCountedCash,
            variance = variance,
            notes = notes,
            count500 = count500,
            count200 = count200,
            count100 = count100,
            count50 = count50,
            count20 = count20,
            count10 = count10,
            countCoins = countCoins,
            isLocked = true,
            closedAt = System.currentTimeMillis()
        )

        viewModelScope.launch {
            val result = repository.recordDailyClosing(closing, actingUser)
            if (result.isSuccess) {
                val savedClosing = result.getOrThrow()
                launch {
                    val syncRes = firestoreCashClosingRepository.syncDailyClosingToFirestore(
                        closing = savedClosing,
                        route = actingUser.route
                    )
                    if (syncRes.isFailure) {
                        com.example.data.firestore.BackgroundOutboxSyncWorker.enqueueConnectedFlush(getApplication())
                    }
                }
                // Sync saved Room closing report to Google Sheets (Cash_Closing tab) when connected
                syncDailyClosingsToGoogleSheets(silent = true, extraClosing = savedClosing)
                markDriveDirtyAndScheduleAutoBackup()
                val statusLabel = if (savedClosing.handoverStatus == "VERIFIED_LOCKED") {
                    "Verified & Locked"
                } else {
                    "Submitted — Pending Admin Cash Handover Verification"
                }
                _uiMessage.value = UiMessage.Success(
                    "Daily Cash Closing $statusLabel for $dateStr! Saved to Room & queued for Google Sheets (Counted: ₹${actualCountedCash.toInt()}, Variance: ₹${variance.toInt()})"
                )
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Daily closing failed")
            }
        }
    }

    /**
     * Syncs all local Room daily cash closing summary reports to the Google Sheets `Cash_Closing` tab.
     */
    fun syncDailyClosingsToGoogleSheets(
        silent: Boolean = false,
        extraClosing: DailyClosingEntity? = null
    ) {
        viewModelScope.launch {
            val currentClosings = buildList {
                if (extraClosing != null) add(extraClosing)
                addAll(closings.value.filter { it.id != extraClosing?.id })
            }
            if (currentClosings.isEmpty()) {
                if (!silent) {
                    _uiMessage.value = UiMessage.Info("Save a daily cash closing report first to sync with Google Sheets.")
                }
                return@launch
            }

            val webhookUrl = _sheetWebhookUrl.value.trim()
            val savedWorkbook = googleSheetsSyncRepository.getSavedWorkbook()
            if (webhookUrl.isNotBlank()) {
                _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Syncing
                var posted = 0
                var lastErr: Throwable? = null
                for (closing in currentClosings) {
                    val outboxEvent = SyncOutboxEntity(
                        id = "CLOSING-WH-${closing.id}",
                        eventType = "DAILY_CLOSING_LOCKED",
                        entityId = closing.id,
                        payloadJson = org.json.JSONObject().apply {
                            put("action", "DAILY_CLOSING_LOCKED")
                            put("closingId", closing.id)
                            put("staffName", closing.staffName)
                            put("totalAmount", closing.actualCountedCash)
                            put("timestamp", closing.closedAt)
                        }.toString(),
                        idempotencyKey = "CLOSING-WH-${closing.id}"
                    )
                    val res = googleSheetsSyncRepository.postOutboxEventToWebhook(
                        event = outboxEvent,
                        repository = repository,
                        overrideUrl = webhookUrl
                    )
                    if (res.isSuccess) posted++ else lastErr = res.exceptionOrNull()
                }
                if (posted > 0 || lastErr == null) {
                    val now = System.currentTimeMillis()
                    _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Synced(
                        spreadsheetTitle = savedWorkbook?.spreadsheetTitle ?: "Apps Script Webhook Sheet",
                        spreadsheetUrl = webhookUrl,
                        syncedCount = posted,
                        syncedAt = now
                    )
                    if (!silent) {
                        _uiMessage.value = UiMessage.Success("Posted $posted daily closing report(s) to Apps Script Webhook!")
                    }
                } else {
                    val errMsg = lastErr?.localizedMessage ?: "Webhook sync failed"
                    _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Error(errMsg)
                    if (!silent) {
                        _uiMessage.value = UiMessage.Error("Webhook closing sync failed: $errMsg")
                    }
                }
                return@launch
            }

            if (savedWorkbook == null) {
                _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.NeedsSetup
                // Blank webhook URL -> skip silently when silent=true
                if (!silent) {
                    _uiMessage.value = UiMessage.Info("No Apps Script Webhook URL configured; daily closings stay saved locally & in Firestore.")
                }
                return@launch
            }

            _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Syncing
            val connectedEmail = savedWorkbook.connectedEmail
            val res = googleSheetsSyncRepository.syncDailyClosingsToSheet(
                context = getApplication(),
                closings = currentClosings,
                connectedEmail = connectedEmail
            )
            if (res.isSuccess) {
                val info = res.getOrThrow()
                _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.Synced(
                    spreadsheetTitle = info.spreadsheetTitle,
                    spreadsheetUrl = info.spreadsheetUrl,
                    syncedCount = info.syncedClosingCount,
                    syncedAt = info.syncedAt
                )
                googleSheetsSyncRepository.getSavedWorkbook()?.let { updatedWb ->
                    _googleSheetsWorkbook.value = updatedWb
                    if (_googleSheetsState.value !is com.example.data.sheets.GoogleSheetsConnectionState.Syncing) {
                        _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(updatedWb)
                    }
                }
                if (!silent) {
                    _uiMessage.value = UiMessage.Success(
                        "Synced ${info.syncedClosingCount} daily cash closing report(s) to Google Sheets!"
                    )
                }
            } else {
                val errMsg = res.exceptionOrNull()?.localizedMessage ?: "Google Sheets sync failed"
                _dailyClosingSheetsSyncState.value = DailyClosingSheetsSyncState.NeedsSetup
                if (!silent) {
                    _uiMessage.value = UiMessage.Info("Daily closings saved in Firestore; configure Apps Script Webhook URL in Sync Settings to push to Sheets.")
                }
            }
        }
    }

    fun dispatchStockToVan(
        staff: UserEntity,
        items: List<com.example.data.model.VanDispatchItemEntity>,
        notes: String,
        onSuccess: () -> Unit
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can dispatch stock to delivery vans")
            return
        }
        viewModelScope.launch {
            val result = repository.dispatchStockToVan(staff, items, notes, admin)
            if (result.isSuccess) {
                val disp = result.getOrThrow()
                launch {
                    syncPendingOutboxWithFirestoreInternal()
                }
                markDriveDirtyAndScheduleAutoBackup()
                _uiMessage.value = UiMessage.Success("Stock assigned to ${staff.name}'s vehicle (${disp.totalTrays} Trays, ${disp.totalPieces} Pcs).")
                onSuccess()
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Dispatch failed")
            }
        }
    }

    fun reconcileAndLockClosing(closing: DailyClosingEntity, adminNotes: String) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can reconcile and verify daily closing")
            return
        }
        viewModelScope.launch {
            val result = repository.reconcileAndLockDailyClosing(closing, admin, adminNotes)
            if (result.isSuccess) {
                val updated = result.getOrThrow()
                launch {
                    val syncRes = firestoreCashClosingRepository.syncDailyClosingToFirestore(updated)
                    if (syncRes.isFailure) {
                        com.example.data.firestore.BackgroundOutboxSyncWorker.enqueueConnectedFlush(getApplication())
                    }
                }
                syncDailyClosingsToGoogleSheets(silent = true, extraClosing = updated)
                _uiMessage.value = UiMessage.Success("Cash closing for ${closing.staffName} verified and locked!")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Verification failed")
            }
        }
    }

    /**
     * 2-Step Cash Handover Sign-Off requiring Admin PIN confirmation before transitioning
     * a staff closing from PENDING_ADMIN_HANDOVER to VERIFIED_LOCKED.
     */
    fun verifyDailyClosingHandoverWithPin(
        closingId: String,
        enteredAdminPin: String,
        adminNotes: String = "",
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val msg = "Only Admin can verify physical cash handovers."
            _uiMessage.value = UiMessage.Error(msg)
            onResult(false, msg)
            return
        }
        viewModelScope.launch {
            val res = repository.verifyDailyClosingHandoverWithPin(closingId, admin, enteredAdminPin, adminNotes)
            if (res.isSuccess) {
                val updated = res.getOrThrow()
                launch {
                    val syncRes = firestoreCashClosingRepository.syncDailyClosingToFirestore(updated)
                    if (syncRes.isFailure) {
                        com.example.data.firestore.BackgroundOutboxSyncWorker.enqueueConnectedFlush(getApplication())
                    }
                }
                syncDailyClosingsToGoogleSheets(silent = true, extraClosing = updated)
                markDriveDirtyAndScheduleAutoBackup()
                val msg = "Handover verified & permanently locked by ${admin.name}!"
                _uiMessage.value = UiMessage.Success(msg)
                onResult(true, msg)
            } else {
                val msg = res.exceptionOrNull()?.message ?: "Cash handover verification failed"
                _uiMessage.value = UiMessage.Error(msg)
                onResult(false, msg)
            }
        }
    }

    /**
     * 1-Tap Repeat Last Order: Re-hydrates a shop's most recent delivery items into the active cart
     * using TODAY'S live selling prices and live warehouse stock caps (clamping or skipping depleted SKUs).
     */
    fun repeatLastOrderForShop(
        shop: ShopEntity,
        onCompleted: (loadedCount: Int, summaryMessage: String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val latestPair = repository.getLatestOrderWithItemsForShop(shop.id)
            if (latestPair == null) {
                val msg = "No previous order history found for ${shop.name}."
                _uiMessage.value = UiMessage.Error(msg)
                onCompleted(0, msg)
                return@launch
            }

            val (_, previousItems) = latestPair
            val liveProductsById = products.value.associateBy { it.id }
            val liveVariantsById = variants.value.associateBy { it.id }
            val newCart = mutableListOf<CartItem>()
            var adjustedStockCount = 0
            var skippedOutOfStockCount = 0
            var repricedCount = 0

            for (oldItem in previousItems) {
                val liveProduct = liveProductsById[oldItem.productId]
                    ?: repository.getProductById(oldItem.productId)
                if (liveProduct == null) {
                    skippedOutOfStockCount++
                    continue
                }
                val liveVariant = oldItem.variantId?.let { vId ->
                    liveVariantsById[vId] ?: repository.getVariantById(vId)
                }
                val isPiece = oldItem.unit.equals("Piece", ignoreCase = true) ||
                    oldItem.unit.contains("piece", ignoreCase = true)
                val unitType = if (isPiece) "Piece" else "Tray"
                val liveTrayStock = liveVariant?.stockQty ?: liveProduct.stockQty
                val piecesPerTray = liveProduct.safeTrayCount
                val maxAllowedUnits = if (isPiece) liveTrayStock * piecesPerTray else liveTrayStock

                if (maxAllowedUnits <= 0) {
                    skippedOutOfStockCount++
                    continue
                }

                val safeQty = oldItem.quantity.coerceAtMost(maxAllowedUnits)
                if (safeQty < oldItem.quantity) {
                    adjustedStockCount++
                }

                val liveTrayPrice = liveVariant?.effectiveSellingPrice(liveProduct.sellingPrice) ?: liveProduct.sellingPrice
                val liveUnitPrice = if (isPiece) liveTrayPrice / piecesPerTray.toDouble() else liveTrayPrice
                if (kotlin.math.abs(liveUnitPrice - oldItem.sellingPrice) >= 0.01) {
                    repricedCount++
                }

                newCart.add(
                    CartItem(
                        product = liveProduct,
                        quantity = safeQty,
                        unitType = unitType,
                        variant = liveVariant
                    )
                )
            }

            if (newCart.isEmpty()) {
                val msg = "Last order items for ${shop.name} are currently out of stock in warehouse."
                _uiMessage.value = UiMessage.Error(msg)
                onCompleted(0, msg)
                return@launch
            }

            _selectedShopForOrder.value = shop
            _cartItems.value = newCart

            val notes = mutableListOf<String>()
            if (repricedCount > 0) notes.add("$repricedCount repriced to live rates")
            if (adjustedStockCount > 0) notes.add("$adjustedStockCount capped to live stock")
            if (skippedOutOfStockCount > 0) notes.add("$skippedOutOfStockCount out-of-stock skipped")
            val detail = if (notes.isNotEmpty()) " (${notes.joinToString(", ")})" else " at today's live rates"
            val msg = "Loaded ${newCart.size} item(s) from ${shop.name}'s last order$detail."
            _uiMessage.value = UiMessage.Success(msg)
            onCompleted(newCart.size, msg)
        }
    }

    fun getLastBackupTimestampMs(): Long? {
        val state = _googleDriveState.value
        val driveTs = when (state) {
            is com.example.data.drive.GoogleDriveBackupState.IdleBackedUp -> state.lastBackupAt
            else -> null
        }
        return driveTs?.takeIf { it > 0L }
    }

    /**
     * Admin modifies product pricing (MRP, Selling Price to retailer, Purchase Cost from supplier)
     * and adds or overwrites stock quantity. Pushes update to Room and Supabase dairy_stock.
     */
    fun updateProductPricingAndStock(
        productId: String,
        mrp: Double,
        sellingPrice: Double,
        purchaseCost: Double,
        addStockQuantity: Int = 0,
        overwriteStockQuantity: Int? = null,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin has permission to modify product prices and warehouse inventory."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                // Capture pre-edit stock BEFORE local Room commit so Firestore fallback seeding never double-counts
                val preEditProduct = repository.getProductById(productId) ?: products.value.find { it.id == productId }

                // 1. Persist locally & record durable outbox event atomically (Dispatchers.IO inside repository)
                val outboxRes = repository.updateProductInventoryAndPricingWithOutbox(
                    productId = productId,
                    mrp = mrp,
                    sellingPrice = sellingPrice,
                    purchaseCost = purchaseCost,
                    addStockQuantity = addStockQuantity,
                    overwriteStockQuantity = overwriteStockQuantity,
                    admin = admin
                )
                if (outboxRes.isFailure) {
                    val err = outboxRes.exceptionOrNull()?.message ?: "Failed to save product update"
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                val outboxKey = outboxRes.getOrThrow()
                markDriveDirtyAndScheduleAutoBackup()

                val updatedProduct = repository.getProductById(productId) ?: products.value.find { it.id == productId }
                if (updatedProduct != null) {
                    stockMonitoringService.onRemoteProductStockChanged(
                        productId,
                        updatedProduct.stockQty,
                        _isFirestoreConnected.value
                    )
                }

                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = if (firebaseReady) {
                    UiMessage.Success("Updated locally • Syncing live to devices...")
                } else {
                    UiMessage.Info("Inventory & pricing saved locally (Offline mode)")
                }
                // Release UI callback immediately after Room write (< 50ms) — zero network wait!
                onSuccess()

                // 2. Push atomic Firestore transaction asynchronously in background IO
                if (firebaseReady && updatedProduct != null) {
                    launch(Dispatchers.IO) {
                        inFlightStockTxProductIds.add(productId)
                        try {
                            val txRes = when {
                                overwriteStockQuantity != null -> firestoreSyncManager.commitAbsoluteStockOverrideTransaction(
                                    product = updatedProduct,
                                    absoluteStockQty = overwriteStockQuantity,
                                    newSellingPrice = sellingPrice,
                                    newMrp = mrp,
                                    newPurchaseCost = purchaseCost,
                                    idempotencyKey = outboxKey
                                )
                                addStockQuantity != 0 -> firestoreSyncManager.commitStockDeltaTransaction(
                                    product = updatedProduct,
                                    deltaCrates = addStockQuantity,
                                    newSellingPrice = sellingPrice,
                                    newMrp = mrp,
                                    newPurchaseCost = purchaseCost,
                                    idempotencyKey = outboxKey,
                                    preDeltaStockFallback = preEditProduct?.stockQty ?: updatedProduct.stockQty
                                )
                                else -> firestoreSyncManager.commitPriceUpdateTransaction(
                                    product = updatedProduct,
                                    newSellingPrice = sellingPrice,
                                    newMrp = mrp,
                                    newPurchaseCost = purchaseCost,
                                    idempotencyKey = outboxKey
                                )
                            }
                            if (txRes.isSuccess) {
                                val authoritativeStock = txRes.getOrThrow()
                                repository.markOutboxEventSyncedByKey(outboxKey)
                                repository.reconcileProductStockFromCloud(productId, authoritativeStock, System.currentTimeMillis())
                                stockMonitoringService.onRemoteProductStockChanged(productId, authoritativeStock, _isFirestoreConnected.value)
                                _uiMessage.value = UiMessage.Success("Inventory & pricing synced atomically!")
                            } else {
                                repository.markOutboxEventRetryByKey(outboxKey)
                            }
                        } finally {
                            inFlightStockTxProductIds.remove(productId)
                        }
                    }
                }
            } catch (e: Exception) {
                val err = "Failed to update inventory: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Batch update multiple product prices and inward stock quantities safely.
     * Persists each update with an outbox entry immediately on IO, releases the UI,
     * and executes atomic Firestore transactions asynchronously in background IO.
     */
    fun updateMultipleProductPricings(
        updates: List<ProductBatchPriceUpdate>,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin has permission to modify product prices."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                data class SavedBatchEntry(
                    val update: ProductBatchPriceUpdate,
                    val outboxKey: String,
                    val product: ProductEntity,
                    val preEditStock: Int
                )

                val savedEntries = withContext(Dispatchers.IO) {
                    val entries = mutableListOf<SavedBatchEntry>()
                    for (update in updates) {
                        val preEdit = repository.getProductById(update.productId)
                            ?: products.value.find { it.id == update.productId }
                        val outboxRes = repository.updateProductInventoryAndPricingWithOutbox(
                            productId = update.productId,
                            mrp = update.mrp,
                            sellingPrice = update.sellingPrice,
                            purchaseCost = update.purchaseCost,
                            addStockQuantity = update.addStockQuantity,
                            overwriteStockQuantity = update.overwriteStockQuantity,
                            admin = admin
                        )
                        if (outboxRes.isFailure) continue
                        val outboxKey = outboxRes.getOrThrow()
                        val updatedProd = repository.getProductById(update.productId)
                            ?: products.value.find { it.id == update.productId }
                        if (updatedProd != null) {
                            entries.add(
                                SavedBatchEntry(
                                    update = update,
                                    outboxKey = outboxKey,
                                    product = updatedProd,
                                    preEditStock = preEdit?.stockQty ?: updatedProd.stockQty
                                )
                            )
                        }
                    }
                    entries
                }

                for (entry in savedEntries) {
                    stockMonitoringService.onRemoteProductStockChanged(
                        entry.product.id,
                        entry.product.stockQty,
                        _isFirestoreConnected.value
                    )
                }

                markDriveDirtyAndScheduleAutoBackup()
                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = if (firebaseReady) {
                    UiMessage.Success("${savedEntries.size} update(s) saved • Syncing live...")
                } else {
                    UiMessage.Info("${savedEntries.size} update(s) saved locally (Offline mode)")
                }
                // Release UI immediately right after local Room commits
                onSuccess()

                if (firebaseReady && savedEntries.isNotEmpty()) {
                    launch(Dispatchers.IO) {
                        var syncedCount = 0
                        var queuedCount = 0
                        for (entry in savedEntries) {
                            val update = entry.update
                            inFlightStockTxProductIds.add(update.productId)
                            try {
                                val txRes = when {
                                    update.overwriteStockQuantity != null -> firestoreSyncManager.commitAbsoluteStockOverrideTransaction(
                                        product = entry.product,
                                        absoluteStockQty = update.overwriteStockQuantity,
                                        newSellingPrice = update.sellingPrice,
                                        newMrp = update.mrp,
                                        newPurchaseCost = update.purchaseCost,
                                        idempotencyKey = entry.outboxKey
                                    )
                                    update.addStockQuantity != 0 -> firestoreSyncManager.commitStockDeltaTransaction(
                                        product = entry.product,
                                        deltaCrates = update.addStockQuantity,
                                        newSellingPrice = update.sellingPrice,
                                        newMrp = update.mrp,
                                        newPurchaseCost = update.purchaseCost,
                                        idempotencyKey = entry.outboxKey,
                                        preDeltaStockFallback = entry.preEditStock
                                    )
                                    else -> firestoreSyncManager.commitPriceUpdateTransaction(
                                        product = entry.product,
                                        newSellingPrice = update.sellingPrice,
                                        newMrp = update.mrp,
                                        newPurchaseCost = update.purchaseCost,
                                        idempotencyKey = entry.outboxKey
                                    )
                                }
                                if (txRes.isSuccess) {
                                    val authoritativeStock = txRes.getOrThrow()
                                    repository.markOutboxEventSyncedByKey(entry.outboxKey)
                                    repository.reconcileProductStockFromCloud(update.productId, authoritativeStock, System.currentTimeMillis())
                                    stockMonitoringService.onRemoteProductStockChanged(update.productId, authoritativeStock, _isFirestoreConnected.value)
                                    syncedCount++
                                } else {
                                    repository.markOutboxEventRetryByKey(entry.outboxKey)
                                    queuedCount++
                                }
                            } finally {
                                inFlightStockTxProductIds.remove(update.productId)
                            }
                        }
                        if (queuedCount == 0 && syncedCount > 0) {
                            _uiMessage.value = UiMessage.Success("$syncedCount product update(s) committed atomically to cloud!")
                        }
                    }
                }
            } catch (e: Exception) {
                val err = "Failed to update prices: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin executes explicit stock conversion workflow (e.g. 1 Tray -> 20 Pieces).
     * Strictly audited. Never converts silently. Commits to Dual Primaries (Supabase + Neon).
     */
    fun convertStock(
        productId: String,
        traysToConvert: Int,
        reason: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin has permission to execute stock conversion."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                val product = products.value.find { it.id == productId }
                    ?: throw IllegalArgumentException("Product not found")

                val piecesPerTray = product.safeTrayCount
                val piecesToAdd = traysToConvert * piecesPerTray

                val result = repository.convertTrayToPieces(productId, traysToConvert, admin, reason)
                if (result.isSuccess) {
                    _uiMessage.value = UiMessage.Success("Stock Conversion: $traysToConvert Trays -> $piecesToAdd Pieces for ${product.name}")
                    onSuccess()
                } else {
                    val err = result.exceptionOrNull()?.message ?: "Conversion failed"
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                }
            } catch (e: Exception) {
                val err = "Stock conversion failed: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin-only: Adds a new product with flexible pack size, individual tray count,
     * per-tray rates, and initial warehouse stock. Synced to Room + Firestore.
     */
    fun addNewProduct(
        name: String,
        sku: String,
        category: String,
        packSize: String,
        trayCount: Int,
        mrpTray: Double,
        sellingPriceTray: Double,
        purchaseCostTray: Double,
        initialStockTrays: Int,
        onSuccess: (ProductEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "ACCESS DENIED: Only Administrators can add new products."
            viewModelScope.launch {
                repository.logSecurityViolation(admin.id, admin.name, "UNAUTHORIZED_PRODUCT_ADD", "Staff '${admin.name}' attempted to add product '$name'.")
            }
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val safeTray = trayCount.coerceAtLeast(1)
            val cleanPack = packSize.trim().ifBlank { "1 Unit" }
            val draft = ProductEntity(
                id = "",
                name = name.trim(),
                sku = sku.trim(),
                category = category.trim().ifBlank { "Milk" },
                packSize = cleanPack,
                trayCount = safeTray,
                unit = "Tray ($safeTray x $cleanPack)",
                mrp = mrpTray.coerceAtLeast(0.0),
                sellingPrice = sellingPriceTray.coerceAtLeast(0.0),
                purchaseCost = purchaseCostTray.coerceAtLeast(0.0),
                stockQty = initialStockTrays.coerceAtLeast(0)
            )
            val result = repository.createProductWithOutbox(draft, admin)
            result.onSuccess { (savedProduct, outboxKey) ->
                markDriveDirtyAndScheduleAutoBackup()
                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = UiMessage.Success(
                    if (firebaseReady) "Added '${savedProduct.name}' • Syncing to cloud..."
                    else "Added '${savedProduct.name}' locally."
                )
                AppSoundEffectManager.playSuccess()
                onSuccess(savedProduct)
                if (firebaseReady) {
                    launch(Dispatchers.IO) {
                        val synced = firestoreSyncManager.pushFullProduct(savedProduct).isSuccess
                        if (synced) {
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            _uiMessage.value = UiMessage.Success(
                                "Added '${savedProduct.name}' (${savedProduct.safeTrayCount} pcs/tray) & synced to cloud!"
                            )
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Failed to add product"
                _uiMessage.value = UiMessage.Error(msg)
                onError(msg)
            }
        }
    }

    /**
     * Admin-only: Updates all editable product attributes including name, SKU, category,
     * pack size, individual tray count, tray rates, and warehouse stock.
     */
    fun updateProductFullDetails(
        productId: String,
        name: String,
        sku: String,
        category: String,
        packSize: String,
        trayCount: Int,
        mrpTray: Double,
        sellingPriceTray: Double,
        purchaseCostTray: Double,
        stockQty: Int,
        onSuccess: (ProductEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "ACCESS DENIED: Only Administrators can edit products."
            viewModelScope.launch {
                repository.logSecurityViolation(admin.id, admin.name, "UNAUTHORIZED_PRODUCT_EDIT", "Staff '${admin.name}' attempted to edit product '$productId'.")
            }
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val safeTray = trayCount.coerceAtLeast(1)
            val cleanPack = packSize.trim().ifBlank { "1 Unit" }
            val updatedInput = ProductEntity(
                id = productId,
                name = name.trim(),
                sku = sku.trim(),
                category = category.trim().ifBlank { "Milk" },
                packSize = cleanPack,
                trayCount = safeTray,
                unit = "Tray ($safeTray x $cleanPack)",
                mrp = mrpTray.coerceAtLeast(0.0),
                sellingPrice = sellingPriceTray.coerceAtLeast(0.0),
                purchaseCost = purchaseCostTray.coerceAtLeast(0.0),
                stockQty = stockQty.coerceAtLeast(0)
            )
            val result = repository.updateFullProductWithOutbox(updatedInput, admin)
            result.onSuccess { (savedProduct, outboxKey) ->
                markDriveDirtyAndScheduleAutoBackup()
                stockMonitoringService.onRemoteProductStockChanged(productId, savedProduct.stockQty, _isFirestoreConnected.value)
                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = UiMessage.Success(
                    if (firebaseReady) "Updated '${savedProduct.name}' • Syncing live..."
                    else "Updated '${savedProduct.name}' locally."
                )
                AppSoundEffectManager.playSuccess()
                onSuccess(savedProduct)
                if (firebaseReady) {
                    launch(Dispatchers.IO) {
                        inFlightStockTxProductIds.add(productId)
                        val synced = try {
                            firestoreSyncManager.pushFullProduct(savedProduct).isSuccess
                        } finally {
                            inFlightStockTxProductIds.remove(productId)
                        }
                        if (synced) {
                            repository.markOutboxEventSyncedByKey(outboxKey)
                            _uiMessage.value = UiMessage.Success(
                                "Updated '${savedProduct.name}' (${savedProduct.safeTrayCount} pcs/tray) & synced!"
                            )
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Failed to update product"
                _uiMessage.value = UiMessage.Error(msg)
                onError(msg)
            }
        }
    }

    /**
     * Admin-only: Removes a product from Room and Firestore catalog.
     */
    fun deleteProduct(
        productId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "ACCESS DENIED: Only Administrators can remove products."
            viewModelScope.launch {
                repository.logSecurityViolation(admin.id, admin.name, "UNAUTHORIZED_PRODUCT_DELETE", "Staff '${admin.name}' attempted to delete product '$productId'.")
            }
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val result = repository.deleteProductWithOutbox(productId, admin)
            result.onSuccess { outboxKey ->
                markDriveDirtyAndScheduleAutoBackup()
                val curCart = _cartItems.value
                if (curCart.any { it.product.id == productId }) {
                    _cartItems.value = curCart.filterNot { it.product.id == productId }
                }
                val firebaseReady = isFirebaseCloudSyncAllowed()
                _uiMessage.value = UiMessage.Success(
                    if (firebaseReady) "Product removed • Syncing across devices..."
                    else "Product removed locally."
                )
                AppSoundEffectManager.playClick()
                onSuccess()
                if (firebaseReady) {
                    launch(Dispatchers.IO) {
                        val synced = firestoreSyncManager.deleteProductInFirestore(productId).isSuccess
                        if (synced) {
                            repository.markOutboxEventSyncedByKey(outboxKey)
                        } else {
                            repository.markOutboxEventRetryByKey(outboxKey)
                        }
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Failed to remove product"
                _uiMessage.value = UiMessage.Error(msg)
                onError(msg)
            }
        }
    }

    /**
     * Admin registers a new delivery employee profile with dedicated route, device ID, and optional worker Gmail.
     */
    fun addEmployee(
        name: String,
        phone: String,
        pin: String,
        route: String,
        deviceId: String,
        email: String = "",
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can register new employees."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        val cleanPin = pin.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.isBlank() || cleanPhone.isBlank() || cleanPin.isBlank()) {
            val err = "Please enter employee name, phone, and PIN."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        val staffId = "USR-STAFF-${System.currentTimeMillis() % 10000}"
        val user = UserEntity(
            id = staffId,
            name = cleanName,
            phone = cleanPhone,
            pin = cleanPin,
            role = UserRole.STAFF,
            route = route.trim().ifEmpty { "Line 1: Central Bazaar & Station Beat" },
            isActive = true,
            deviceId = deviceId.trim().ifEmpty { "VJ-LINE-${System.currentTimeMillis() % 100}" },
            email = cleanEmail
        )

        viewModelScope.launch {
            try {
                val res = repository.registerEmployeeWithValidation(user)
                if (res.isFailure) {
                    val err = res.exceptionOrNull()?.message ?: "Failed to add employee"
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                val savedUser = res.getOrThrow()
                val emailMsg = if (savedUser.email.isNotBlank()) " • Gmail '${savedUser.email}' linked" else ""
                if (isFirebaseCloudSyncAllowed()) {
                    val cloudRes = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(savedUser)
                    if (cloudRes.isFailure) {
                        val cloudErr = cloudRes.exceptionOrNull()?.message ?: "Cloud sync failed"
                        val err = "Employee '${savedUser.name}' saved locally, but cloud authorization failed: $cloudErr"
                        _uiMessage.value = UiMessage.Error(err)
                        onError(err)
                        return@launch
                    }
                } else if (savedUser.email.isNotBlank()) {
                    val err = "Employee '${savedUser.name}' saved locally, but Google Cloud Sync is not connected on this Admin device. Connect Google in Admin Profile and retry."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                _uiMessage.value = UiMessage.Success("Employee '${savedUser.name}' registered for ${savedUser.route}$emailMsg")
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to add employee: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin links, edits, or revokes a worker's personal Gmail address for live cloud sync verification.
     */
    fun updateEmployeeEmail(
        userId: String,
        newEmail: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can link or update worker Gmail accounts."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                val result = repository.updateEmployeeEmail(userId, newEmail, admin)
                if (result.isFailure) {
                    val err = result.exceptionOrNull()?.message ?: "Unable to update worker Gmail."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                val (updatedUser, previousEmail) = result.getOrThrow()
                if (isFirebaseCloudSyncAllowed()) {
                    val cloudRes = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(
                        user = updatedUser,
                        previousEmail = previousEmail
                    )
                    if (cloudRes.isFailure) {
                        val cloudErr = cloudRes.exceptionOrNull()?.message ?: "Firestore write failed"
                        val err = "Saved locally for ${updatedUser.name}, but cloud authorization failed: $cloudErr"
                        _uiMessage.value = UiMessage.Error(err)
                        onError(err)
                        return@launch
                    }
                } else {
                    val err = "Saved locally for ${updatedUser.name}, but Google Cloud Sync is not connected on this Admin device. Connect Google in Admin Profile to authorize in Cloud."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                val msg = if (updatedUser.email.isBlank()) {
                    "Revoked Google Sync Gmail for ${updatedUser.name} & synced to Cloud"
                } else {
                    "Linked '${updatedUser.email}' to ${updatedUser.name} & synced to Cloud"
                }
                _uiMessage.value = UiMessage.Success(msg)
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to update Gmail: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin toggles an employee's active status (active = true/false).
     * When set to false, immediately blocks employee access locally and in Firestore `/users` & `/authorized_emails`.
     */
    fun toggleEmployeeActiveStatus(
        userId: String,
        active: Boolean,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can activate or block employee access."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                val target = repository.getUserById(userId)
                if (target == null) {
                    val err = "Employee profile '$userId' not found."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
                if (target.role == UserRole.ADMIN) {
                    val err = "Cannot deactivate an Admin account."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }

                val updatedTarget = target.copy(isActive = active)

                if (isFirebaseCloudSyncAllowed()) {
                    val cloudRes = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(updatedTarget)
                    if (cloudRes.isFailure) {
                        val rawErr = cloudRes.exceptionOrNull()?.message ?: "Cloud sync error"
                        val err = "Firestore update failed ($rawErr). Switch reverted."
                        _uiMessage.value = UiMessage.Error(err)
                        onError(err)
                        return@launch
                    }
                }

                val result = repository.toggleEmployeeActiveStatus(userId, active, admin)
                if (result.isFailure) {
                    val err = result.exceptionOrNull()?.message ?: "Failed to update employee status."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }

                if (!active && _activeStaffSession.value?.id == userId) {
                    _activeStaffSession.value = null
                    _isLoggedIn.value = false
                }

                val emailWarning = if (updatedTarget.email.isBlank()) {
                    " (Warning: Employee has no linked Gmail; cloud blocking takes effect once Gmail is linked)."
                } else {
                    " • Synced live to Cloud"
                }

                val statusMsg = if (active) {
                    "Restored active access for ${updatedTarget.name}$emailWarning"
                } else {
                    "Blocked access immediately for ${updatedTarget.name}$emailWarning"
                }
                _uiMessage.value = UiMessage.Success(statusMsg)
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to toggle employee status: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun authorizeAdminEmail(
        adminEmail: String,
        adminName: String,
        route: String = "ALL",
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val currentUserEmail = _firebaseUserEmail.value.trim().lowercase()
        val isPrimaryAdmin = currentUserEmail == "capvishwavs360d@gmail.com"
        if (!isPrimaryAdmin) {
            val err = "Only primary Admin (capvishwavs360d@gmail.com) can authorize additional Admin accounts."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        val cleanEmail = adminEmail.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            val err = "Please enter a valid Admin Gmail address."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val res = firestoreSyncManager.authorizeAdminEmailInFirestore(cleanEmail, adminName, route)
            if (res.isSuccess) {
                _uiMessage.value = UiMessage.Success("Authorized new Admin Gmail: $cleanEmail")
                onSuccess()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Failed to authorize Admin email."
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun submitAccessRequest(
        requestedRole: String,
        note: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val email = _firebaseUserEmail.value.trim().lowercase()
        val displayName = runCatching { Firebase.auth.currentUser?.displayName }.getOrNull().orEmpty()
        if (email.isBlank()) {
            val err = "Sign in with Google first to request access."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val res = firestoreSyncManager.submitAccessRequest(email, displayName, requestedRole, note)
            if (res.isSuccess) {
                _uiMessage.value = UiMessage.Success("Access request submitted to Admin.")
                onSuccess()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Failed to submit access request."
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun approveAccessRequest(
        request: com.example.data.firestore.AccessRequestRecord,
        asAdmin: Boolean,
        route: String,
        pin: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val reviewerEmail = _firebaseUserEmail.value.trim().lowercase()
        if (asAdmin && reviewerEmail != "capvishwavs360d@gmail.com") {
            val err = "Only primary Admin (capvishwavs360d@gmail.com) can approve Admin access."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        val cleanPin = pin.trim().ifBlank { "1111" }
        val cleanRoute = if (asAdmin) "ALL" else route.trim().ifBlank { "Line 1: Central Bazaar & Station Beat" }
        val staffId = if (asAdmin) {
            "ADMIN-" + request.email.substringBefore("@").uppercase().take(16)
        } else {
            "USR-STAFF-" + System.currentTimeMillis().toString().takeLast(5)
        }
        val newUser = UserEntity(
            id = staffId,
            name = request.displayName.ifBlank { request.email.substringBefore("@") },
            phone = "0000000000",
            pin = cleanPin,
            role = if (asAdmin) UserRole.ADMIN else UserRole.STAFF,
            route = cleanRoute,
            isActive = true,
            deviceId = "UNBOUND",
            email = request.email.trim().lowercase()
        )
        viewModelScope.launch {
            val res = firestoreSyncManager.approveAccessRequest(request, newUser, reviewerEmail)
            if (res.isSuccess) {
                repository.upsertStaffFromCloud(
                    staffId = newUser.id,
                    name = newUser.name,
                    phone = newUser.phone,
                    route = newUser.route,
                    role = newUser.role,
                    deviceId = newUser.deviceId,
                    googleEmail = newUser.email,
                    isActive = true
                )
                _uiMessage.value = UiMessage.Success("Approved ${request.email} as ${if (asAdmin) "Admin" else "Employee"}.")
                onSuccess()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Failed to approve request."
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    fun rejectAccessRequest(email: String) {
        val reviewerEmail = _firebaseUserEmail.value.trim().lowercase()
        viewModelScope.launch {
            val res = firestoreSyncManager.rejectAccessRequest(email, reviewerEmail)
            if (res.isSuccess) {
                _uiMessage.value = UiMessage.Info("Rejected access request for $email.")
            } else {
                _uiMessage.value = UiMessage.Error(res.exceptionOrNull()?.message ?: "Failed to reject request.")
            }
        }
    }

    fun deleteAccessRequest(email: String) {
        viewModelScope.launch {
            val res = firestoreSyncManager.deleteAccessRequest(email)
            if (res.isSuccess) {
                _uiMessage.value = UiMessage.Info("Removed access request for $email.")
            } else {
                _uiMessage.value = UiMessage.Error(res.exceptionOrNull()?.message ?: "Failed to delete request.")
            }
        }
    }

    fun resetEmployeeBoundDevice(
        userId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can reset bound devices."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }
        viewModelScope.launch {
            val target = repository.getUserById(userId)
            if (target == null) {
                val err = "Staff member '$userId' not found."
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
                return@launch
            }
            val updated = target.copy(deviceId = "UNBOUND")
            if (isFirebaseCloudSyncAllowed()) {
                val cloudRes = firestoreSyncManager.resetBoundDeviceInFirestore(updated)
                if (cloudRes.isFailure) {
                    val err = cloudRes.exceptionOrNull()?.message ?: "Cloud reset failed."
                    _uiMessage.value = UiMessage.Error(err)
                    onError(err)
                    return@launch
                }
            }
            repository.upsertStaffFromCloud(
                staffId = updated.id,
                name = updated.name,
                phone = updated.phone,
                route = updated.route,
                role = updated.role,
                deviceId = "UNBOUND",
                googleEmail = updated.email,
                isActive = updated.isActive
            )
            _uiMessage.value = UiMessage.Success("Device binding reset for ${updated.name}.")
            onSuccess()
        }
    }

    /**
     * Admin permanently relieves/deletes an employee profile and credentials.
     */
    fun deleteEmployee(
        userId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            val err = "Only Admin can delete employee profiles."
            _uiMessage.value = UiMessage.Error(err)
            onError(err)
            return
        }

        viewModelScope.launch {
            try {
                val existing = repository.getUserById(userId)
                repository.deleteEmployee(userId)
                if (isFirebaseCloudSyncAllowed()) {
                    firestoreSyncManager.revokeStaffFromFirestore(userId, existing?.email)
                }
                if (_activeStaffSession.value?.id == userId) {
                    _activeStaffSession.value = null
                }
                _uiMessage.value = UiMessage.Success("Employee profile & cloud Gmail access permanently removed.")
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to delete employee: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin updates a retailer's shop details.
     */
    fun updateShopDetails(
        shopId: String,
        name: String,
        ownerName: String,
        phone: String,
        address: String,
        route: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                repository.updateShop(shopId, name.trim(), ownerName.trim(), phone.trim(), address.trim(), route.trim())
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Retailer shop '${name}' details updated successfully!")
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to update shop: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    /**
     * Admin deletes a retailer shop record.
     */
    fun deleteShop(
        shopId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                repository.deleteShop(shopId)
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Retailer shop deleted from system.")
                onSuccess()
            } catch (e: Exception) {
                val err = "Failed to delete shop: ${e.message}"
                _uiMessage.value = UiMessage.Error(err)
                onError(err)
            }
        }
    }

    suspend fun getDispatchItems(dispatchId: String): List<com.example.data.model.VanDispatchItemEntity> {
        return repository.getItemsForDispatch(dispatchId)
    }

    fun requestReplacement(
        orderId: String,
        shopId: String,
        shopName: String,
        productId: String,
        productName: String,
        quantity: Int,
        reason: String
    ) {
        val staff = _currentUser.value
        viewModelScope.launch {
            val result = repository.requestReplacement(
                originalOrderId = orderId,
                shopId = shopId,
                shopName = shopName,
                productId = productId,
                productName = productName,
                quantity = quantity,
                reason = reason,
                staff = staff
            )
            if (result.isSuccess) {
                launch { syncPendingOutboxWithFirestoreInternal() }
                _uiMessage.value = UiMessage.Success("Arokya return/replacement request logged. Awaiting Admin Approval.")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Request failed")
            }
        }
    }

    fun approveReplacement(replacementId: String, isApproved: Boolean) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            logSecurityViolation("APPROVE_REPLACEMENT", "Staff '${admin.name}' tried to approve replacement.")
            _uiMessage.value = UiMessage.Error("Admin approval required for returns and replacement stock adjustments")
            return
        }
        viewModelScope.launch {
            val result = repository.approveReplacement(replacementId, admin, isApproved)
            if (result.isSuccess) {
                syncPendingOutboxWithFirestoreInternal()
                val actionWord = if (isApproved) "APPROVED (Stock deducted, ₹0 Cash impact)" else "REJECTED"
                _uiMessage.value = UiMessage.Success("Replacement request $actionWord")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Approval action failed")
            }
        }
    }

    fun triggerCloudSync() {
        if (_syncInProgress.value) return
        viewModelScope.launch {
            _syncInProgress.value = true
            try {
                val completed = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    val firebaseReady = isFirebaseCloudSyncAllowed()
                    com.example.data.service.CloudSyncTelemetryStore.clearAutoRetryBreaker()
                    val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
                    LiveSyncStatusRegistry.updateScope(isAdminScope, scopedStaffId, scopedRoute)
                    if (firebaseReady && !firestoreSyncManager.isConnected) {
                        startCloudRealtimeSyncChannels()
                    }
                    if (firebaseReady && networkMonitor.isNetworkOnline.value) {
                        repository.retryFailedOutboxEvents()
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(getApplication(), "TRIGGER_CLOUD_SYNC")
                    }
                    val result = syncPendingOutboxWithFirestoreInternal()
                    if (result.message.contains("PERMISSION_DENIED", ignoreCase = true) ||
                        result.message.contains("RESOURCE_EXHAUSTED", ignoreCase = true)
                    ) {
                        _lastFirestoreSyncError.value = result.message
                    } else if (result.failedCount == 0 && firebaseReady) {
                        _lastFirestoreSyncError.value = null
                    }
                    if (firebaseReady) {
                        flushLocalOrdersToFirestoreInternal()
                        refetchProductCacheAuthoritative()
                        runCatching { firestoreSyncManager.measureFirestorePingLatency(allowServerFallbackToDefault = true) }
                    }
                    _isFirestoreConnected.value = firebaseReady && firestoreSyncManager.isConnected
                    if (_activeAdminSession.value != null && _sheetWebhookUrl.value.isNotBlank()) {
                        syncOrdersWithGoogleSheetNowInternal(silent = true)
                    }
                    _lastSyncResult.value = result
                    val currentPendingCount = runCatching { repository.getPendingOutboxEvents().size }.getOrDefault(0) +
                        failedOutboxEvents.value.size
                    val decision = com.example.data.firestore.resolveSyncNowToastDecision(
                        resultMessage = result.message,
                        resultFailedCount = result.failedCount,
                        pendingOutboxCount = currentPendingCount,
                        cloudSyncHealth = cloudSyncHealth.value,
                        isFirebaseReady = firebaseReady,
                        hasWebhook = _sheetWebhookUrl.value.isNotBlank()
                    )
                    _uiMessage.value = when (decision.kind) {
                        com.example.data.firestore.SyncNowToastKind.ERROR -> UiMessage.Error(decision.message)
                        com.example.data.firestore.SyncNowToastKind.SUCCESS -> UiMessage.Success(decision.message)
                        com.example.data.firestore.SyncNowToastKind.INFO -> UiMessage.Info(decision.message)
                    }
                }
                if (completed == null) {
                    _uiMessage.value = UiMessage.Info("Sync timed out after 10s. Local Room records are safe.")
                }
            } finally {
                _syncInProgress.value = false
                _isSheetSyncing.value = false
            }
        }
    }

    fun buildFullSyncReport(): String {
        val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
        val dirRecord = _selfAuthorizedEmailRecord.value
        val scopeSource = when {
            isAdminScope -> "admin-all"
            dirRecord != null && (dirRecord.staffId.isNotBlank() || dirRecord.route.isNotBlank()) -> "firestore"
            else -> "room-fallback"
        }
        val liveState = LiveSyncStatusRegistry.SyncStatusStateFlow.value
        val telemetry = com.example.data.service.CloudSyncTelemetryStore.snapshot.value
        val haltCode = com.example.data.service.CloudSyncTelemetryStore.autoRetryHaltCode()
        val rateNote = if (haltCode != null) {
            "Blocked ($haltCode)"
        } else {
            "Passive heartbeats (active probes max 1/10m, 20/hr)"
        }
        return com.example.data.firestore.SyncDiagnosticsReportBuilder.buildPlainTextReport(
            com.example.data.firestore.SyncDiagnosticsReportInput(
                versionName = com.example.BuildConfig.VERSION_NAME,
                versionCode = com.example.BuildConfig.VERSION_CODE,
                generatedAtMs = System.currentTimeMillis(),
                isNetworkOnline = networkMonitor.isNetworkOnline.value,
                networkTransport = liveState.networkTransport,
                activeEmail = _firebaseUserEmail.value.trim().lowercase(),
                roleLabel = _firebaseAuthRoleState.value.role.name,
                isEmailVerified = _isFirebaseAccountEmailVerified.value,
                scopedStaffId = scopedStaffId,
                scopedRoute = scopedRoute,
                scopeSource = scopeSource,
                cloudSyncHealth = cloudSyncHealth.value,
                liveSyncState = liveState,
                telemetrySnapshot = telemetry,
                outboxEvents = outboxEvents.value,
                autoRetryHaltCode = haltCode,
                lastSyncNowResult = _lastSyncResult.value?.message,
                probeRateLimitNote = rateNote
            )
        )
    }

    /**
     * Pull-to-refresh handler for AdminDashboardScreen:
     * Re-evaluates stock & alert monitors, refreshes connectivity, drains/pulls Firestore
     * KPI & order data, refreshes cash closing summary, and flushes Apps Script webhook.
     */
    fun refreshAdminDashboard(onComplete: () -> Unit = {}) {
        if (_isDashboardRefreshing.value) return
        viewModelScope.launch {
            _isDashboardRefreshing.value = true
            val startedAt = System.currentTimeMillis()
            try {
                networkMonitor.refreshSnapshot()
                val firebaseReady = isFirebaseCloudSyncAllowed()

                // Re-evaluate live stock & low-stock alerts immediately from current catalog
                stockMonitoringService.onProductsSnapshot(
                    products = products.value,
                    isRealtimeActive = firebaseReady && firestoreSyncManager.isConnected
                )
                _lastRealtimePing.value = System.currentTimeMillis()

                if (networkMonitor.isNetworkOnline.value) {
                    val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
                    LiveSyncStatusRegistry.updateScope(isAdminScope, scopedStaffId, scopedRoute)
                    if (firebaseReady) {
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(getApplication(), "DASHBOARD_PULL_REFRESH")
                        firestoreSyncManager.ensureNetworkEnabled()
                        if (!firestoreSyncManager.isConnected || !firestoreSyncManager.areAllCoreListenersActive) {
                            startCloudRealtimeSyncChannels()
                        }
                    }
                    val syncResult = syncPendingOutboxWithFirestoreInternal()
                    if (syncResult.message.contains("PERMISSION_DENIED", ignoreCase = true)) {
                        _lastFirestoreSyncError.value = syncResult.message
                    }
                    if (firebaseReady) {
                        flushLocalOrdersToFirestoreInternal()
                        refetchProductCacheAuthoritative()
                        runCatching { firestoreSyncManager.measureFirestorePingLatency() }
                        runCatching { firestoreCashClosingRepository.refreshOnce() }
                    }
                    _isFirestoreConnected.value = firebaseReady && firestoreSyncManager.isConnected
                    _lastSyncResult.value = syncResult

                    if (_activeAdminSession.value != null && _sheetWebhookUrl.value.isNotBlank()) {
                        syncOrdersWithGoogleSheetNowInternal(silent = true)
                    }
                } else {
                    _isFirestoreConnected.value = firebaseReady && firestoreSyncManager.isConnected
                }

                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 350L) {
                    kotlinx.coroutines.delay(350L - elapsed)
                }
            } finally {
                _isDashboardRefreshing.value = false
                onComplete()
            }
        }
    }

    fun createStaffAccount(name: String, phone: String, pin: String, route: String, email: String = "") {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            logSecurityViolation("CREATE_STAFF_ACCOUNT", "Staff '${admin.name}' tried to create staff account.")
            _uiMessage.value = UiMessage.Error("Only Admin can create new staff accounts")
            return
        }
        if (name.isBlank() || phone.isBlank() || pin.length < 4) {
            _uiMessage.value = UiMessage.Error("Please provide valid Name, Phone, and at least 4-digit PIN")
            return
        }

        viewModelScope.launch {
            val newUser = UserEntity(
                id = "USR-STAFF-${UUID.randomUUID().toString().take(6).uppercase()}",
                name = name.trim(),
                phone = phone.trim(),
                pin = pin.trim(),
                role = UserRole.STAFF,
                route = route.trim().ifEmpty { "Arokya Delivery Beat" },
                deviceId = "VJ-STAFF-DEV-${(10..99).random()}",
                email = email.trim().lowercase()
            )
            val result = repository.createStaffAccount(newUser, admin)
            if (result.isSuccess) {
                if (isFirebaseCloudSyncAllowed()) {
                    val cloudRes = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(newUser)
                    if (cloudRes.isFailure) {
                        val cloudErr = cloudRes.exceptionOrNull()?.message ?: "Cloud sync failed"
                        _uiMessage.value = UiMessage.Error("Staff '${newUser.name}' saved locally, but cloud authorization failed: $cloudErr")
                        return@launch
                    }
                } else if (newUser.email.isNotBlank()) {
                    _uiMessage.value = UiMessage.Error("Staff '${newUser.name}' saved locally, but Google Cloud Sync is not connected on this Admin device.")
                    return@launch
                }
                _uiMessage.value = UiMessage.Success("Staff account created for ${newUser.name}")
            } else {
                _uiMessage.value = UiMessage.Error(result.exceptionOrNull()?.message ?: "Account creation failed")
            }
        }
    }

    fun generateWhatsAppInvoiceMessage(order: OrderEntity, items: List<OrderItemEntity>, shop: ShopEntity? = null): String {
        return WhatsAppHelper.generateStructuredOrderSummary(order, items, shop, WhatsAppHelper.BUSINESS_WHATSAPP_DISPLAY)
    }

    suspend fun getOrderItems(orderId: String): List<OrderItemEntity> {
        return repository.getOrderItems(orderId)
    }

    suspend fun getShopById(shopId: String): ShopEntity? {
        return repository.getShopById(shopId)
    }



    /**
     * Admin Category Management Operations (Gated via SecureApiGateway RBAC)
     */
    fun createCategory(
        name: String,
        description: String,
        startingPrice: Double,
        imageUrl: String = "",
        priceRange: String = "",
        onSuccess: (com.example.data.model.ArokyaCategoryEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val admin = _activeAdminSession.value ?: _currentUser.value
            val id = "CAT-" + name.uppercase().replace(Regex("[^A-Z0-9]"), "-").take(15) + "-" + System.currentTimeMillis().toString().takeLast(4)
            val category = com.example.data.model.ArokyaCategoryEntity(
                id = id,
                name = name.trim(),
                description = description.trim(),
                startingPrice = startingPrice,
                priceRange = if (priceRange.isNotBlank()) priceRange else "₹${startingPrice.toInt()}+",
                imageUrl = imageUrl.trim(),
                productCount = 0,
                displayOrder = (categories.value.size) + 1,
                isAvailable = true
            )
            when (val res = secureApiGateway.executeCategoryCreate(admin, category)) {
                is com.example.data.service.GatewayResult.Success -> {
                    repository.queueOutboxEvent(
                        eventType = "CATEGORY_UPSERT",
                        entityId = res.data.id,
                        payloadJson = """{"categoryId":"${res.data.id}"}"""
                    )
                    launch { syncPendingOutboxWithFirestoreInternal() }
                    onSuccess(res.data)
                }
                is com.example.data.service.GatewayResult.Rejected -> {
                    onError(res.reason)
                }
                is com.example.data.service.GatewayResult.Error -> {
                    onError(res.message)
                }
            }
        }
    }

    fun updateCategory(
        category: com.example.data.model.ArokyaCategoryEntity,
        onSuccess: (com.example.data.model.ArokyaCategoryEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val admin = _activeAdminSession.value ?: _currentUser.value
            when (val res = secureApiGateway.executeCategoryUpdate(admin, category)) {
                is com.example.data.service.GatewayResult.Success -> {
                    repository.queueOutboxEvent(
                        eventType = "CATEGORY_UPSERT",
                        entityId = res.data.id,
                        payloadJson = """{"categoryId":"${res.data.id}"}"""
                    )
                    launch { syncPendingOutboxWithFirestoreInternal() }
                    onSuccess(res.data)
                }
                is com.example.data.service.GatewayResult.Rejected -> {
                    onError(res.reason)
                }
                is com.example.data.service.GatewayResult.Error -> {
                    onError(res.message)
                }
            }
        }
    }

    fun deleteCategory(
        categoryId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val admin = _activeAdminSession.value ?: _currentUser.value
            when (val res = secureApiGateway.executeCategoryDelete(admin, categoryId)) {
                is com.example.data.service.GatewayResult.Success -> {
                    repository.queueOutboxEvent(
                        eventType = "CATEGORY_DELETED",
                        entityId = categoryId,
                        payloadJson = """{"categoryId":"$categoryId"}"""
                    )
                    launch { syncPendingOutboxWithFirestoreInternal() }
                    onSuccess()
                }
                is com.example.data.service.GatewayResult.Rejected -> {
                    onError(res.reason)
                }
                is com.example.data.service.GatewayResult.Error -> {
                    onError(res.message)
                }
            }
        }
    }

    fun assignProductCategories(
        productId: String,
        categoryList: List<String>,
        onSuccess: (com.example.data.model.ProductEntity) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val admin = _activeAdminSession.value ?: _currentUser.value
            when (val res = secureApiGateway.executeAssignProductCategories(admin, productId, categoryList)) {
                is com.example.data.service.GatewayResult.Success -> {
                    onSuccess(res.data)
                }
                is com.example.data.service.GatewayResult.Rejected -> {
                    onError(res.reason)
                }
                is com.example.data.service.GatewayResult.Error -> {
                    onError(res.message)
                }
            }
        }
    }



    fun updateLowStockThreshold(thresholdCrates: Int) {
        stockMonitoringService.updateThreshold(thresholdCrates)
        _uiMessage.value = UiMessage.Info("Arokya low-stock threshold updated to < $thresholdCrates crates")
    }

    fun dismissStockAlertBanner() {
        stockMonitoringService.dismissBannerAlert()
    }

    fun refreshDailyCashClosingSummary() {
        viewModelScope.launch {
            firestoreCashClosingRepository.refreshOnce()
        }
    }

    fun restartFirestoreSummaryAfterAuth() {
        val (isAdminScope, scopedStaffId, scopedRoute) = activeSyncScope()
        firestoreCashClosingRepository.configureScope(isAdminScope, scopedStaffId, scopedRoute)
        firestoreCashClosingRepository.startObserving()
        viewModelScope.launch {
            firestoreCashClosingRepository.refreshOnce()
        }
        _uiMessage.value = UiMessage.Success("Google account connected! Syncing Firestore sales & expenses.")
    }

    fun addDailyRouteExpense(
        dateStr: String,
        title: String,
        category: String,
        amount: Double,
        paymentMode: String,
        notes: String
    ) {
        val actor = _activeAdminSession.value ?: _currentUser.value
        val (_, _, scopedRoute) = activeSyncScope()
        viewModelScope.launch {
            val result = firestoreCashClosingRepository.addExpense(
                dateStr = dateStr,
                title = title,
                category = category,
                amount = amount,
                staffId = actor.id,
                staffName = actor.name,
                paymentMode = paymentMode,
                notes = notes,
                route = scopedRoute.ifBlank { actor.route }
            )
            if (result.isSuccess) {
                val rec = result.getOrThrow()
                _uiMessage.value = UiMessage.Success(
                    if (rec.syncedToFirestore) {
                        "Expense '₹${rec.amount}' (${rec.title}) saved & synced to Firestore!"
                    } else {
                        "Expense '₹${rec.amount}' (${rec.title}) saved locally & queued for cloud sync."
                    }
                )
            } else {
                _uiMessage.value = UiMessage.Error(
                    result.exceptionOrNull()?.message ?: "Failed to save expense to Firestore"
                )
            }
        }
    }

    // ==========================================
    // GOOGLE SHEETS LIVE SYNC & ADMIN STATUS ROUND-TRIP
    // ==========================================

    /**
     * Connects Google Sheets strictly independently of Google Drive.
     * A Sheets failure NEVER modifies `_googleDriveState` or `_isDriveWorking`.
     */
    fun connectGoogleSheetsWithToken(
        accessToken: String,
        connectedEmail: String = "",
        onComplete: (Result<com.example.data.sheets.GoogleSheetsWorkbookConfig>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSheetSyncing.value = true
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connecting
            try {
                com.example.data.sheets.GoogleSheetsOAuthHelper.cacheSheetsToken(
                    accessToken,
                    com.example.data.sheets.GoogleSheetsConfig.SHEETS_ONLY_SCOPES
                )
                val existingSharedWorkbook = _googleSheetsWorkbook.value
                    ?: firestoreSyncManager.fetchGoogleSheetsConfigOnce()
                val ensureRes = googleSheetsSyncRepository.ensureWorkbookConfigured(
                    accessToken = accessToken,
                    connectedEmail = connectedEmail,
                    existingConfig = existingSharedWorkbook
                )
                if (ensureRes.isFailure) {
                    val err = ensureRes.exceptionOrNull() ?: IllegalStateException("Failed to create Google Sheet")
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                        message = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(
                            err.localizedMessage ?: "Google Sheets setup failed"
                        ),
                        workbook = _googleSheetsWorkbook.value
                    )
                    _uiMessage.value = UiMessage.Error("Google Sheets setup failed: ${err.localizedMessage}")
                    onComplete(Result.failure(err))
                    return@launch
                }

                val workbook = ensureRes.getOrThrow()
                _googleSheetsWorkbook.value = workbook

                firestoreSyncManager.saveGoogleSheetsConfig(
                    config = workbook,
                    driveFolder = googleDriveBackupRepository.getSavedFolder(),
                    appVersion = com.example.BuildConfig.VERSION_NAME
                )
                firestoreSyncManager.logSyncEvent(
                    "OUTBOUND_GOOGLE_SHEETS",
                    "GOOGLE_SHEETS",
                    "Connected '${workbook.spreadsheetTitle}' (${workbook.spreadsheetId.take(10)}...)",
                    22L,
                    true
                )

                val syncRes = syncOrdersWithGoogleSheetNowInternal(explicitAccessToken = accessToken, silent = true)
                val latestWb = syncRes.getOrNull()?.workbook ?: _googleSheetsWorkbook.value ?: workbook

                if (syncRes.isSuccess) {
                    _uiMessage.value = UiMessage.Success(
                        "Google Sheets live! '${latestWb.spreadsheetTitle}' (${latestWb.syncedOrderCount} orders)"
                    )
                    onComplete(Result.success(latestWb))
                } else {
                    val syncErr = syncRes.exceptionOrNull() ?: IllegalStateException("Google Sheets verification failed")
                    onComplete(Result.failure(syncErr))
                }
            } catch (e: Exception) {
                val safeMsg = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(
                    e.localizedMessage ?: "Google Sheets connection error"
                )
                _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                    message = safeMsg,
                    workbook = _googleSheetsWorkbook.value
                )
                _uiMessage.value = UiMessage.Error("Google Sheets error: $safeMsg")
                onComplete(Result.failure(e))
            } finally {
                _isSheetSyncing.value = false
            }
        }
    }

    /**
     * Connects Google Drive Backup strictly independently of Google Sheets.
     * A Drive failure NEVER modifies `_googleSheetsState` or `_isSheetSyncing`.
     */
    fun connectGoogleDriveWithToken(
        accessToken: String,
        connectedEmail: String = "",
        onComplete: (Result<com.example.data.drive.DriveFolderInfo>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isDriveWorking.value = true
            _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Connecting
            try {
                com.example.data.sheets.GoogleSheetsOAuthHelper.cacheDriveToken(
                    accessToken,
                    com.example.data.drive.GoogleDriveConfig.ALL_DRIVE_SCOPES
                )
                val accountRes = googleDriveBackupRepository.verifyDriveAccount(
                    context = getApplication(),
                    explicitAccessToken = accessToken
                )
                if (accountRes.isFailure) {
                    val err = accountRes.exceptionOrNull() ?: IllegalStateException("Google Drive account verification failed")
                    val safeMsg = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(
                        err.localizedMessage ?: "Google Drive verification failed"
                    )
                    _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
                        message = safeMsg,
                        folder = googleDriveBackupRepository.getSavedFolder()
                    )
                    _uiMessage.value = UiMessage.Error("Google Drive error: $safeMsg")
                    onComplete(Result.failure(err))
                    return@launch
                }

                val resolvedEmail = connectedEmail.ifBlank { accountRes.getOrNull()?.emailAddress.orEmpty() }
                val existingFolder = googleDriveBackupRepository.getSavedFolder()
                    ?: firestoreSyncManager.fetchDriveFolderConfigOnce()
                val folderRes = googleDriveBackupRepository.ensureBackupFolder(
                    accessToken = accessToken,
                    connectedEmail = resolvedEmail,
                    existingFolder = existingFolder
                )
                if (folderRes.isFailure) {
                    val err = folderRes.exceptionOrNull() ?: IllegalStateException("Google Drive backup folder setup failed")
                    val safeMsg = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(
                        err.localizedMessage ?: "Google Drive folder setup failed"
                    )
                    _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
                        message = safeMsg,
                        folder = googleDriveBackupRepository.getSavedFolder()
                    )
                    _uiMessage.value = UiMessage.Error("Google Drive error: $safeMsg")
                    onComplete(Result.failure(err))
                    return@launch
                }

                val ensuredFolder = folderRes.getOrThrow()
                val backupRes = performFullBackupInternal(
                    explicitAccessToken = accessToken,
                    connectedEmail = resolvedEmail,
                    silent = true,
                    fallbackWorkbook = _googleSheetsWorkbook.value
                )
                if (backupRes.isSuccess) {
                    refreshDriveBackupsListInternal(explicitAccessToken = accessToken)
                    if (_autoBackupEnabled.value) {
                        com.example.data.drive.GoogleDriveAutoBackupWorker.schedulePeriodicBackup(getApplication())
                    }
                    _uiMessage.value = UiMessage.Success(
                        "Google Drive live! '${ensuredFolder.folderName}' backed up (${backupRes.getOrNull()?.recordCount ?: 0} records)"
                    )
                    onComplete(Result.success(ensuredFolder))
                } else {
                    val bErr = backupRes.exceptionOrNull() ?: IllegalStateException("Google Drive backup failed")
                    onComplete(Result.failure(bErr))
                }
            } catch (e: Exception) {
                val safeMsg = com.example.data.sheets.GoogleSheetsOAuthHelper.redactSensitiveText(
                    e.localizedMessage ?: "Google Drive connection error"
                )
                _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
                    message = safeMsg,
                    folder = googleDriveBackupRepository.getSavedFolder()
                )
                _uiMessage.value = UiMessage.Error("Google Drive error: $safeMsg")
                onComplete(Result.failure(e))
            } finally {
                _isDriveWorking.value = false
            }
        }
    }

    fun syncOrdersWithGoogleSheetNow(
        explicitAccessToken: String? = null,
        onComplete: (Result<com.example.data.sheets.GoogleSheetsSyncSummary>) -> Unit = {}
    ) {
        if (_isSheetSyncing.value) return
        viewModelScope.launch {
            _isSheetSyncing.value = true
            try {
                val res = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                    syncOrdersWithGoogleSheetNowInternal(explicitAccessToken = explicitAccessToken, silent = false)
                } ?: Result.failure<com.example.data.sheets.GoogleSheetsSyncSummary>(
                    java.util.concurrent.TimeoutException("Sync timed out after 10s")
                ).also {
                    _uiMessage.value = UiMessage.Error("Google Sheets sync timed out after 10s")
                }
                onComplete(res)
            } finally {
                _isSheetSyncing.value = false
                if (_googleSheetsState.value is com.example.data.sheets.GoogleSheetsConnectionState.Syncing ||
                    _googleSheetsState.value is com.example.data.sheets.GoogleSheetsConnectionState.Connecting
                ) {
                    val wb = _googleSheetsWorkbook.value
                    _googleSheetsState.value = if (wb != null) {
                        com.example.data.sheets.GoogleSheetsConnectionState.Connected(wb)
                    } else {
                        com.example.data.sheets.GoogleSheetsConnectionState.NeedsSetup
                    }
                }
            }
        }
    }

    fun syncOrdersWithGoogleSheetSilentlyIfReady() {
        val webhookUrl = _sheetWebhookUrl.value.trim()
        val cachedToken = com.example.data.sheets.GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull()
        if ((webhookUrl.isBlank() && cachedToken.isNullOrBlank()) || _isSheetSyncing.value) return
        viewModelScope.launch {
            syncOrdersWithGoogleSheetNowInternal(explicitAccessToken = cachedToken, silent = true)
        }
    }

    private suspend fun mirrorRemoteOrderToSheetIfReady(
        remoteOrder: OrderEntity,
        remoteItems: List<OrderItemEntity>,
        isStatusUpdate: Boolean
    ) {
        val webhookUrl = _sheetWebhookUrl.value.trim()
        val cachedToken = com.example.data.sheets.GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull()
        if (webhookUrl.isBlank() && (cachedToken.isNullOrBlank() || _googleSheetsWorkbook.value == null)) return
        val route = repository.getShopById(remoteOrder.shopId)?.route ?: "Assigned Beat"
        val itemsToWrite = if (remoteItems.isNotEmpty()) remoteItems else repository.getOrderItems(remoteOrder.id)

        if (webhookUrl.isNotBlank()) {
            val res = googleSheetsSyncRepository.postOrderToWebhook(
                order = remoteOrder,
                items = itemsToWrite,
                route = route,
                overrideUrl = webhookUrl
            )
            if (res.isSuccess) {
                _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                firestoreSyncManager.logSyncEvent(
                    "OUTBOUND_GOOGLE_SHEETS",
                    "GOOGLE_SHEETS",
                    "Posted Order #${remoteOrder.id.takeLast(6)} (${remoteOrder.shopName}) to Apps Script Webhook",
                    res.getOrNull()?.latencyMs ?: 20L,
                    true
                )
            }
            return
        }

        val token = cachedToken ?: return
        val res = if (isStatusUpdate && remoteOrder.id in _syncedSheetOrderIds.value) {
            googleSheetsSyncRepository.updateOrderStatusInSheet(
                context = getApplication(),
                orderId = remoteOrder.id,
                status = remoteOrder.status,
                deliveryStatus = remoteOrder.deliveryStatus,
                cashReceived = remoteOrder.cashReceived,
                fallbackOrder = remoteOrder,
                fallbackItems = itemsToWrite,
                fallbackRoute = route,
                explicitAccessToken = token
            )
        } else if (remoteOrder.id !in _syncedSheetOrderIds.value || isStatusUpdate) {
            googleSheetsSyncRepository.pushOrderToSheet(
                context = getApplication(),
                order = remoteOrder,
                items = itemsToWrite,
                route = route,
                explicitAccessToken = token
            )
        } else {
            return
        }

        if (res.isSuccess) {
            _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
            googleSheetsSyncRepository.getSavedWorkbook()?.let { updatedWb ->
                _googleSheetsWorkbook.value = updatedWb
                if (_googleSheetsState.value !is com.example.data.sheets.GoogleSheetsConnectionState.Syncing) {
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(updatedWb)
                }
                firestoreSyncManager.saveGoogleSheetsConfig(
                    config = updatedWb,
                    driveFolder = googleDriveBackupRepository.getSavedFolder(),
                    appVersion = com.example.BuildConfig.VERSION_NAME
                )
            }
            firestoreSyncManager.logSyncEvent(
                "OUTBOUND_GOOGLE_SHEETS",
                "GOOGLE_SHEETS",
                "Relayed Firestore Order #${remoteOrder.id.takeLast(6)} (${remoteOrder.shopName}) to Sheet row #${res.getOrNull() ?: 2}",
                20L,
                true
            )
        }
    }

    private suspend fun syncOrdersWithGoogleSheetNowInternal(
        explicitAccessToken: String? = null,
        silent: Boolean = false
    ): Result<com.example.data.sheets.GoogleSheetsSyncSummary> {
        val webhookUrl = _sheetWebhookUrl.value.trim()
            .takeUnless { it.equals(com.example.data.sheets.GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true) }
            .orEmpty()
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: com.example.data.sheets.GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull()

        if (webhookUrl.isNotBlank() && token.isNullOrBlank()) {
            _isSheetSyncing.value = true
            val start = System.currentTimeMillis()
            val wbBase = _googleSheetsWorkbook.value ?: googleSheetsSyncRepository.saveSheetWebhookUrl(webhookUrl)
                ?: com.example.data.sheets.GoogleSheetsWorkbookConfig(
                    spreadsheetId = com.example.data.sheets.GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID,
                    spreadsheetTitle = "Apps Script Webhook Sheet",
                    spreadsheetUrl = webhookUrl,
                    sheetWebhookUrl = webhookUrl
                )
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Syncing(wbBase)
            val timeoutRes = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                try {
                    val localOrders = repository.getAllOrdersSnapshot()
                    val alreadySynced = googleSheetsSyncRepository.getSyncedOrderIds()
                    var pushedCount = 0
                    var lastErr: Throwable? = null
                    for (ord in localOrders.sortedBy { it.createdAt }) {
                        if (ord.id !in alreadySynced) {
                            val ordItems = repository.getOrderItems(ord.id)
                            val route = repository.getShopById(ord.shopId)?.route ?: "Assigned Beat"
                            val postRes = googleSheetsSyncRepository.postOrderToWebhook(
                                order = ord,
                                items = ordItems,
                                route = route,
                                overrideUrl = webhookUrl
                            )
                            if (postRes.isSuccess) pushedCount++ else lastErr = postRes.exceptionOrNull()
                        }
                    }
                    if (pushedCount == 0 && localOrders.isNotEmpty() && lastErr != null) {
                        val err = lastErr ?: IllegalStateException("Webhook sync failed")
                        _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                            message = err.localizedMessage ?: "Apps Script Webhook error",
                            workbook = wbBase
                        )
                        if (!silent) {
                            _uiMessage.value = UiMessage.Error("Sheet Webhook sync failed: ${err.localizedMessage}")
                        }
                        return@withTimeoutOrNull Result.failure(err)
                    }
                    _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                    val updatedWb = wbBase.copy(
                        syncedOrderCount = _syncedSheetOrderIds.value.size,
                        updatedAt = System.currentTimeMillis(),
                        sheetWebhookUrl = webhookUrl
                    )
                    googleSheetsSyncRepository.saveSharedWorkbook(updatedWb)
                    _googleSheetsWorkbook.value = updatedWb
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(
                        workbook = updatedWb,
                        lastSyncAt = System.currentTimeMillis(),
                        latencyMs = latency
                    )
                    if (isFirebaseCloudSyncAllowed()) {
                        firestoreSyncManager.saveGoogleSheetsConfig(updatedWb)
                    }
                    firestoreSyncManager.logSyncEvent(
                        "OUTBOUND_GOOGLE_SHEETS",
                        "GOOGLE_SHEETS",
                        "Webhook synced +$pushedCount orders (${updatedWb.syncedOrderCount} mirrored)",
                        latency,
                        true
                    )
                    if (!silent) {
                        _uiMessage.value = UiMessage.Success("Sheet Webhook synced (+$pushedCount new orders mirrored)")
                    }
                    Result.success(
                        com.example.data.sheets.GoogleSheetsSyncSummary(
                            workbook = updatedWb,
                            pushedCount = pushedCount,
                            pulledRows = emptyList(),
                            totalSheetOrders = updatedWb.syncedOrderCount,
                            latencyMs = latency
                        )
                    )
                } finally {
                    _isSheetSyncing.value = false
                }
            }
            if (timeoutRes == null) {
                _isSheetSyncing.value = false
                _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                    message = "Sync timed out after 10s. Local records are safe.",
                    workbook = wbBase
                )
                if (!silent) {
                    _uiMessage.value = UiMessage.Error("Google Sheets sync timed out after 10s")
                }
                return Result.failure(java.util.concurrent.TimeoutException("Sync timed out"))
            }
            return timeoutRes
        }

        if (token.isNullOrBlank()) {
            // Zero-OAuth mode: if webhook URL is blank and no explicit OAuth token exists, skip silently without error popups.
            val emptyWb = _googleSheetsWorkbook.value ?: com.example.data.sheets.GoogleSheetsWorkbookConfig(
                spreadsheetId = "",
                spreadsheetTitle = "Apps Script Webhook (Unconfigured)",
                spreadsheetUrl = ""
            )
            return Result.success(
                com.example.data.sheets.GoogleSheetsSyncSummary(
                    workbook = emptyWb,
                    pushedCount = 0,
                    pulledRows = emptyList(),
                    totalSheetOrders = 0,
                    latencyMs = 0L
                )
            )
        }

        _isSheetSyncing.value = true
        _googleSheetsWorkbook.value?.let { wb ->
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Syncing(wb)
        }
        val oauthResult = kotlinx.coroutines.withTimeoutOrNull(10_000L) {
            try {
                val localOrders = repository.getAllOrdersSnapshot()
                val summaryRes = googleSheetsSyncRepository.syncAllOrdersWithSheet(
                    context = getApplication(),
                    localOrders = localOrders,
                    itemsProvider = { orderId -> repository.getOrderItems(orderId) },
                    routeResolver = { shopId -> repository.getShopById(shopId)?.route ?: "Assigned Beat" },
                    stockFlows = stockFlowSnapshot.value.productFlows,
                    closings = closings.value,
                    connectedEmail = _googleSheetsWorkbook.value?.connectedEmail.orEmpty(),
                    explicitAccessToken = token
                )
                if (summaryRes.isFailure) {
                    val err = summaryRes.exceptionOrNull() ?: IllegalStateException("Sync failed")
                    _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                        message = err.localizedMessage ?: "Google Sheets sync error",
                        workbook = _googleSheetsWorkbook.value
                    )
                    if (!silent) {
                        _uiMessage.value = UiMessage.Error(err.localizedMessage ?: "Google Sheets sync failed")
                    }
                    return@withTimeoutOrNull summaryRes
                }

                val summary = summaryRes.getOrThrow()
                val localById = localOrders.associateBy { it.id }
                var pulledNewCount = 0
                var reconciledCount = 0

                for (row in summary.pulledRows) {
                    val existingLocal = localById[row.orderId]
                    if (existingLocal == null) {
                        val createdMs = parseSheetTimestamp(row.orderDateTime)
                        val importedOrder = OrderEntity(
                            id = row.orderId,
                            shopId = row.shopId.ifBlank { "SHP-SHEET" },
                            shopName = row.shopName.ifBlank { "Sheet Retailer" },
                            staffId = row.staffId.ifBlank { "USR-STAFF-SHEET" },
                            staffName = row.staffName.ifBlank { "Field Staff" },
                            status = row.orderStatus,
                            totalAmount = row.totalAmount,
                            totalRetailerMargin = 0.0,
                            paymentMode = row.paymentMode,
                            cashReceived = row.cashCollected,
                            deliveryStatus = row.deliveryStatus,
                            isLocked = true,
                            idempotencyKey = row.orderId,
                            createdAt = createdMs
                        )
                        repository.upsertStreamedOrder(importedOrder, emptyList())
                        firestoreSyncManager.pushOrder(importedOrder, emptyList())
                        pulledNewCount++
                    } else if (
                        existingLocal.status != row.orderStatus ||
                        existingLocal.deliveryStatus != row.deliveryStatus ||
                        kotlin.math.abs(existingLocal.cashReceived - row.cashCollected) > 0.01
                    ) {
                        repository.updateOrderStatusAndCash(
                            orderId = row.orderId,
                            status = row.orderStatus,
                            deliveryStatus = row.deliveryStatus,
                            cashReceived = row.cashCollected
                        )
                        firestoreSyncManager.pushOrderStatusUpdate(
                            orderId = row.orderId,
                            status = row.orderStatus,
                            deliveryStatus = row.deliveryStatus,
                            cashReceived = row.cashCollected,
                            fallbackOrder = existingLocal
                        )
                        reconciledCount++
                    }
                }

                _googleSheetsWorkbook.value = summary.workbook
                _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(
                    workbook = summary.workbook,
                    lastSyncAt = System.currentTimeMillis(),
                    latencyMs = summary.latencyMs
                )
                firestoreSyncManager.saveGoogleSheetsConfig(summary.workbook)
                firestoreSyncManager.logSyncEvent(
                    "OUTBOUND_GOOGLE_SHEETS",
                    "GOOGLE_SHEETS",
                    "Sheet synced: +${summary.pushedCount} pushed, +$pulledNewCount pulled, $reconciledCount updated (${summary.totalSheetOrders} total)",
                    summary.latencyMs,
                    true
                )
                if (!silent) {
                    _uiMessage.value = UiMessage.Success(
                        "Google Sheet synced (${summary.totalSheetOrders} rows • +${summary.pushedCount} sent, +$pulledNewCount pulled)"
                    )
                }
                summaryRes
            } catch (e: Exception) {
                _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                    message = e.localizedMessage ?: "Google Sheets sync failed",
                    workbook = _googleSheetsWorkbook.value
                )
                if (!silent) {
                    _uiMessage.value = UiMessage.Error("Google Sheets sync failed: ${e.localizedMessage}")
                }
                Result.failure(e)
            } finally {
                _isSheetSyncing.value = false
            }
        }
        if (oauthResult == null) {
            _isSheetSyncing.value = false
            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Error(
                message = "Sync timed out after 10s. Local records are safe.",
                workbook = _googleSheetsWorkbook.value
            )
            if (!silent) {
                _uiMessage.value = UiMessage.Error("Google Sheets sync timed out after 10s")
            }
            return Result.failure(java.util.concurrent.TimeoutException("Sync timed out"))
        }
        return oauthResult
    }

    fun updateOrderStatusAndSyncToCloudAndSheet(
        order: OrderEntity,
        newStatus: String,
        newDeliveryStatus: String,
        newCashCollected: Double = order.cashReceived
    ) {
        viewModelScope.launch {
            try {
                repository.updateOrderStatusAndCash(
                    orderId = order.id,
                    status = newStatus,
                    deliveryStatus = newDeliveryStatus,
                    cashReceived = newCashCollected
                )
                val updatedOrder = order.copy(
                    status = newStatus,
                    deliveryStatus = newDeliveryStatus,
                    cashReceived = newCashCollected
                )
                val routeForOrder = repository.getShopById(order.shopId)?.route
                    ?: (_activeAdminSession.value ?: _currentUser.value).route
                val fsOk = firestoreSyncManager.pushOrderStatusUpdate(
                    orderId = order.id,
                    status = newStatus,
                    deliveryStatus = newDeliveryStatus,
                    cashReceived = newCashCollected,
                    fallbackOrder = updatedOrder,
                    route = routeForOrder
                )
                var sheetMsg = ""
                val webhookUrl = _sheetWebhookUrl.value.trim()
                if (webhookUrl.isNotBlank()) {
                    val items = repository.getOrderItems(order.id)
                    val whRes = googleSheetsSyncRepository.postOrderToWebhook(
                        order = updatedOrder,
                        items = items,
                        route = routeForOrder,
                        overrideUrl = webhookUrl
                    )
                    if (whRes.isSuccess) {
                        _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                        sheetMsg = " & Sheet Webhook"
                    }
                } else if (_googleSheetsWorkbook.value != null &&
                    !com.example.data.sheets.GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull().isNullOrBlank()
                ) {
                    val items = repository.getOrderItems(order.id)
                    val route = repository.getShopById(order.shopId)?.route ?: "Assigned Beat"
                    val sheetRes = googleSheetsSyncRepository.updateOrderStatusInSheet(
                        context = getApplication(),
                        orderId = order.id,
                        status = newStatus,
                        deliveryStatus = newDeliveryStatus,
                        cashReceived = newCashCollected,
                        fallbackOrder = updatedOrder,
                        fallbackItems = items,
                        fallbackRoute = route
                    )
                    if (sheetRes.isSuccess) {
                        _syncedSheetOrderIds.value = googleSheetsSyncRepository.getSyncedOrderIds()
                        _googleSheetsWorkbook.value?.let { wb ->
                            _googleSheetsState.value = com.example.data.sheets.GoogleSheetsConnectionState.Connected(wb)
                        }
                        sheetMsg = " & Google Sheet"
                    }
                }
                markDriveDirtyAndScheduleAutoBackup()
                _uiMessage.value = if (fsOk) {
                    UiMessage.Success("Order #${order.id.takeLast(6)} updated ($newStatus)$sheetMsg!")
                } else {
                    UiMessage.Info("Saved locally; cloud sync queued$sheetMsg")
                }
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Status update failed: ${e.localizedMessage}")
            }
        }
    }

    // ==========================================
    // GOOGLE DRIVE CLOUD BACKUP & RESTORE
    // ==========================================

    private fun markDriveDirtyAndScheduleAutoBackup() {
        googleDriveBackupRepository.markDirty()
        if (_autoBackupEnabled.value) {
            com.example.data.drive.GoogleDriveAutoBackupWorker.scheduleDebouncedBackup(getApplication())
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        googleDriveBackupRepository.setAutoBackupEnabled(enabled)
        _autoBackupEnabled.value = enabled
        val currentState = _googleDriveState.value
        if (currentState is com.example.data.drive.GoogleDriveBackupState.IdleBackedUp) {
            _googleDriveState.value = currentState.copy(autoBackupEnabled = enabled)
        }
        if (enabled && googleDriveBackupRepository.getSavedFolder() != null) {
            com.example.data.drive.GoogleDriveAutoBackupWorker.schedulePeriodicBackup(getApplication())
            if (googleDriveBackupRepository.isDirty()) {
                com.example.data.drive.GoogleDriveAutoBackupWorker.scheduleDebouncedBackup(getApplication())
            }
        } else {
            com.example.data.drive.GoogleDriveAutoBackupWorker.cancelPeriodicBackup(getApplication())
        }
        _uiMessage.value = UiMessage.Info(
            if (enabled) "Google Drive Auto-Backup enabled" else "Google Drive Auto-Backup paused"
        )
    }

    fun backupToGoogleDriveNow(
        explicitAccessToken: String? = null,
        onComplete: (Result<com.example.data.drive.GoogleDriveBackupState.IdleBackedUp>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = performFullBackupInternal(
                explicitAccessToken = explicitAccessToken,
                connectedEmail = _googleSheetsWorkbook.value?.connectedEmail
                    ?: googleDriveBackupRepository.getSavedFolder()?.connectedEmail.orEmpty(),
                silent = false,
                fallbackWorkbook = _googleSheetsWorkbook.value
            )
            if (res.isSuccess) {
                refreshDriveBackupsListInternal(explicitAccessToken = explicitAccessToken)
            }
            onComplete(res)
        }
    }

    private suspend fun performFullBackupInternal(
        explicitAccessToken: String? = null,
        connectedEmail: String = "",
        silent: Boolean = false,
        fallbackWorkbook: com.example.data.sheets.GoogleSheetsWorkbookConfig? = _googleSheetsWorkbook.value
    ): Result<com.example.data.drive.GoogleDriveBackupState.IdleBackedUp> {
        _isDriveWorking.value = true
        _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.BackingUp(
            googleDriveBackupRepository.getSavedFolder()
        )
        return try {
            val res = googleDriveBackupRepository.performFullBackup(
                context = getApplication(),
                database = database,
                connectedEmail = connectedEmail,
                appVersionName = com.example.BuildConfig.VERSION_NAME,
                explicitAccessToken = explicitAccessToken
            )
            res.onSuccess { idle ->
                _googleDriveState.value = idle
                firestoreSyncManager.saveDriveBackupMetadata(
                    folder = idle.folder,
                    lastBackupAt = idle.lastBackupAt,
                    lastFileName = idle.lastFileName,
                    lastChecksum = idle.lastChecksum,
                    recordCount = idle.recordCount,
                    autoBackupEnabled = idle.autoBackupEnabled,
                    appVersion = com.example.BuildConfig.VERSION_NAME,
                    fallbackWorkbook = fallbackWorkbook
                )
                if (!silent) {
                    _uiMessage.value = UiMessage.Success(
                        "Google Drive backup complete: ${idle.recordCount} records (${idle.lastFileName})"
                    )
                }
            }.onFailure { err ->
                _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
                    message = err.localizedMessage ?: "Google Drive backup failed",
                    folder = googleDriveBackupRepository.getSavedFolder()
                )
                if (!silent) {
                    _uiMessage.value = UiMessage.Error("Google Drive backup error: ${err.localizedMessage}")
                }
            }
            res
        } finally {
            _isDriveWorking.value = false
        }
    }

    fun refreshDriveBackupsList(explicitAccessToken: String? = null) {
        viewModelScope.launch {
            refreshDriveBackupsListInternal(explicitAccessToken)
        }
    }

    private suspend fun refreshDriveBackupsListInternal(explicitAccessToken: String? = null) {
        val res = googleDriveBackupRepository.listBackupRevisions(
            context = getApplication(),
            explicitAccessToken = explicitAccessToken
        )
        res.onSuccess { list ->
            _driveBackupRevisions.value = list
        }
    }

    fun restoreBackupFromGoogleDrive(
        revision: com.example.data.drive.DriveBackupRevision,
        explicitAccessToken: String? = null,
        onComplete: (Result<com.example.data.drive.BackupRestoreReport>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isDriveWorking.value = true
            _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Restoring(revision.fileName)
            try {
                val actor = _activeAdminSession.value ?: _currentUser.value
                val res = googleDriveBackupRepository.restoreFromBackupRevision(
                    context = getApplication(),
                    database = database,
                    fileId = revision.fileId,
                    fileName = revision.fileName,
                    actorId = actor.id,
                    actorName = actor.name,
                    explicitAccessToken = explicitAccessToken
                )
                res.onSuccess { report ->
                    _lastRestoreReport.value = report
                    _googleDriveState.value = googleDriveBackupRepository.buildRestoredInitialState()
                    firestoreSyncManager.logSyncEvent(
                        "INBOUND_GOOGLE_DRIVE",
                        "GOOGLE_DRIVE",
                        "Restored ${report.restoredRecords} records from '${report.fileName}'",
                        28L,
                        true
                    )
                    _uiMessage.value = UiMessage.Success(
                        "Restored ${report.restoredRecords} records (${report.ordersRestored} orders, ${report.productsRestored} SKUs) from Google Drive!"
                    )
                }.onFailure { err ->
                    _googleDriveState.value = com.example.data.drive.GoogleDriveBackupState.Error(
                        message = err.localizedMessage ?: "Google Drive restore failed",
                        folder = googleDriveBackupRepository.getSavedFolder()
                    )
                    _uiMessage.value = UiMessage.Error("Restore failed: ${err.localizedMessage}")
                }
                onComplete(res)
            } finally {
                _isDriveWorking.value = false
            }
        }
    }

    fun deleteDriveBackupRevision(
        revision: com.example.data.drive.DriveBackupRevision,
        permanentDelete: Boolean = false,
        explicitAccessToken: String? = null,
        onComplete: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isDriveWorking.value = true
            try {
                val res = googleDriveBackupRepository.deleteBackupRevision(
                    context = getApplication(),
                    fileId = revision.fileId,
                    permanentDelete = permanentDelete,
                    explicitAccessToken = explicitAccessToken
                )
                res.onSuccess {
                    _driveBackupRevisions.value = _driveBackupRevisions.value.filterNot { it.fileId == revision.fileId }
                    firestoreSyncManager.logSyncEvent(
                        "DELETE_GOOGLE_DRIVE",
                        "GOOGLE_DRIVE",
                        "Deleted Drive backup '${revision.fileName}'",
                        20L,
                        true
                    )
                    _uiMessage.value = UiMessage.Success("Removed Drive backup '${revision.fileName}'")
                }.onFailure { err ->
                    _uiMessage.value = UiMessage.Error("Delete failed: ${err.localizedMessage}")
                }
                onComplete(res)
            } finally {
                _isDriveWorking.value = false
            }
        }
    }

    suspend fun verifyLocalSnapshotChecksum(): Triple<String, Int, String> {
        val bundle = com.example.data.drive.AgencyBackupSerializer.serializeSnapshot(
            database = database,
            appVersionName = com.example.BuildConfig.VERSION_NAME
        )
        return Triple(bundle.sha256Checksum, bundle.totalRecords, "${bundle.ordersCount} orders")
    }

    private fun parseSheetTimestamp(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "dd/MM/yyyy HH:mm:ss")
        for (pattern in formats) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(raw.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    /**
     * Loads chronological Completed Order History for the current device with strict role scoping:
     * - Admin devices: fetches all employees' completed orders from Firestore AND merges live rows
     *   from the connected Google Sheets `Orders` tab (with local Room offline fallback).
     * - Employee devices: fetches ONLY the current employee's own completed orders from Firestore
     *   (`staffId == currentUser.id`) and NEVER ingests multi-employee Google Sheets rows.
     */
    fun loadCompletedOrderHistory(forceRemoteRefresh: Boolean = true) {
        viewModelScope.launch {
            val adminSession = _activeAdminSession.value
            val staffUser = _currentUser.value
            val isAdminScope = adminSession != null || staffUser.role == UserRole.ADMIN
            val scopedStaffId = if (isAdminScope) "" else staffUser.id
            val scopedStaffName = if (isAdminScope) (adminSession?.name ?: staffUser.name) else staffUser.name
            val shopRouteById = shops.value.associate { it.id to it.route }
            val localOrdersSnapshot = orders.value

            // Immediately show role-scoped local cache while remote sources load
            val initialRecords = mergeCompletedOrderHistory(
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId,
                firestoreOrders = emptyList(),
                sheetRows = emptyList(),
                localOrders = localOrdersSnapshot,
                shopRouteById = shopRouteById
            )

            _completedOrderHistoryState.value = _completedOrderHistoryState.value.copy(
                isLoading = true,
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId,
                scopedStaffName = scopedStaffName,
                records = if (_completedOrderHistoryState.value.records.isEmpty()) initialRecords else _completedOrderHistoryState.value.records,
                errorMessage = null
            )

            val errors = mutableListOf<String>()
            var firestoreOrders: List<OrderEntity> = emptyList()
            var firestoreOk = false

            if (forceRemoteRefresh) {
                val fsRes = firestoreSyncManager.fetchCompletedOrdersFromFirestore(
                    isAdminScope = isAdminScope,
                    scopedStaffId = scopedStaffId
                )
                if (fsRes.isSuccess) {
                    firestoreOrders = fsRes.getOrThrow()
                    firestoreOk = true
                } else {
                    val err = fsRes.exceptionOrNull()?.localizedMessage ?: "Firestore unreachable"
                    errors.add("Cloud: $err")
                }
            }

            // Admin-only: merge Google Sheets live Orders tab when workbook is connected
            var sheetRows: List<com.example.data.sheets.SheetOrderRow> = emptyList()
            var sheetsOk = false
            if (isAdminScope && forceRemoteRefresh) {
                val savedWb = googleSheetsSyncRepository.getSavedWorkbook()
                if (savedWb != null) {
                    val sheetRes = googleSheetsSyncRepository.fetchOrdersFromConnectedSheet(getApplication())
                    if (sheetRes.isSuccess) {
                        sheetRows = sheetRes.getOrThrow()
                        sheetsOk = true
                    } else {
                        val err = sheetRes.exceptionOrNull()?.localizedMessage ?: "Sheets sync pending"
                        errors.add("Sheets: $err")
                    }
                }
            }

            val merged = mergeCompletedOrderHistory(
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId,
                firestoreOrders = firestoreOrders,
                sheetRows = if (isAdminScope) sheetRows else emptyList(),
                localOrders = orders.value,
                shopRouteById = shops.value.associate { it.id to it.route }
            )

            _completedOrderHistoryState.value = CompletedOrderHistoryUiState(
                isLoading = false,
                isAdminScope = isAdminScope,
                scopedStaffId = scopedStaffId,
                scopedStaffName = scopedStaffName,
                records = merged,
                firestoreConnected = firestoreOk || _isFirestoreConnected.value,
                sheetsConnected = isAdminScope && (sheetsOk || _googleSheetsWorkbook.value != null),
                firestoreCount = firestoreOrders.size,
                sheetsCount = if (isAdminScope) sheetRows.count { isCompletedOrderStatus(it.orderStatus, it.deliveryStatus) } else 0,
                lastRefreshedAt = System.currentTimeMillis(),
                errorMessage = errors.takeIf { it.isNotEmpty() && !firestoreOk && !sheetsOk }?.joinToString(" • ")
            )
        }
    }

    /**
     * Admin-only quick update for a product's category (used from Admin Purchase Entry & Inventory).
     * Persists immediately to Room and syncs to Firestore `products/{productId}`.
     */
    fun updateProductCategory(
        productId: String,
        newCategory: String,
        onSuccess: () -> Unit = {}
    ) {
        val admin = _activeAdminSession.value ?: _currentUser.value
        if (admin.role != UserRole.ADMIN) {
            _uiMessage.value = UiMessage.Error("Only Admin can update product categories")
            return
        }
        val cleanCategory = newCategory.trim()
        if (cleanCategory.isBlank()) {
            _uiMessage.value = UiMessage.Error("Category name cannot be empty")
            return
        }
        viewModelScope.launch {
            try {
                val product = products.value.find { it.id == productId }
                    ?: repository.getProductById(productId)
                if (product == null) {
                    _uiMessage.value = UiMessage.Error("Product not found")
                    return@launch
                }
                if (product.category.equals(cleanCategory, ignoreCase = true)) {
                    onSuccess()
                    return@launch
                }
                repository.updateProductCategory(productId, cleanCategory)
                val updatedProduct = product.copy(category = cleanCategory, updatedAt = System.currentTimeMillis())
                if (isFirebaseCloudSyncAllowed()) {
                    launch(Dispatchers.IO) {
                        firestoreSyncManager.updateProductCategoryInFirestore(updatedProduct, cleanCategory)
                    }
                }
                markDriveDirtyAndScheduleAutoBackup()
                _uiMessage.value = UiMessage.Success(
                    "Updated category of ${product.name} to \"$cleanCategory\""
                )
                onSuccess()
            } catch (e: Exception) {
                _uiMessage.value = UiMessage.Error("Failed to update category: ${e.localizedMessage}")
            }
        }
    }

    override fun onCleared() {
        sheetsPollingJob?.cancel()
        cloudHeartbeatJob?.cancel()
        cloudRecoveryJob?.cancel()
        stopRepositorySnapshotCollectors()
        super.onCleared()
        firebaseAuthListener?.let { listener ->
            if (isFirebaseConfigured()) {
                runCatching { com.google.firebase.Firebase.auth.removeAuthStateListener(listener) }
            }
        }
        networkMonitor.stop()
        otaUpdateManager.release()
        firestoreCashClosingRepository.stopObserving()
        firestoreSyncManager.stopListeners()
    }
}

object AdminInactivityLockEvaluator {
    const val BACKGROUND_LOCK_MS = 2L * 60L * 1000L
    const val IDLE_LOCK_MS = 5L * 60L * 1000L

    fun shouldLockForBackground(
        isPinOnlyAdmin: Boolean,
        isGooglePickerActive: Boolean,
        backgroundDurationMs: Long
    ): Boolean {
        return isPinOnlyAdmin && !isGooglePickerActive && backgroundDurationMs > BACKGROUND_LOCK_MS
    }

    fun shouldLockForIdle(
        isPinOnlyAdmin: Boolean,
        isGooglePickerActive: Boolean,
        idleDurationMs: Long
    ): Boolean {
        return isPinOnlyAdmin && !isGooglePickerActive && idleDurationMs > IDLE_LOCK_MS
    }
}
