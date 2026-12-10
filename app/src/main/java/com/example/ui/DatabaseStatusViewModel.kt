package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.local.AppDatabase
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.util.NetworkConnectivityMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Granular connection status for each active cloud sync channel.
 */
enum class ConnectionHealthStatus {
    CONNECTED,
    CONNECTING,
    DEGRADED_FAILOVER,
    OFFLINE,
    UNCONFIGURED
}

/**
 * Aggregate synchronization state across Firebase Firestore Live, Google Sheets Ledger, Google Drive Backups, and Room Cache.
 */
enum class DualPrimaryOverallState {
    ALL_PRIMARIES_SYNCED,
    FAILOVER_ACTIVE,
    SYNCING_RETRY_QUEUED,
    OFFLINE_LOCAL_ONLY
}

/**
 * Health telemetry snapshot for a single cloud sync channel.
 */
data class DatabaseConnectionHealth(
    val id: String,
    val displayName: String,
    val roleLabel: String,
    val status: ConnectionHealthStatus,
    val latencyMs: Long? = null,
    val endpoint: String = "",
    val detailMessage: String = "",
    val lastCheckedAt: Long = 0L,
    val isAdminManagedBridge: Boolean = false
) {
    val isOnline: Boolean get() = status == ConnectionHealthStatus.CONNECTED
    val isConfigured: Boolean get() = status != ConnectionHealthStatus.UNCONFIGURED
}

/**
 * Unified UI state emitted by [DatabaseStatusViewModel] for dashboard and header monitoring.
 */
data class DatabaseClusterStatusUiState(
    val overallState: DualPrimaryOverallState,
    val statusHeadline: String,
    val statusSubtitle: String,
    val activePrimaryRoute: String,
    val firestore: DatabaseConnectionHealth = DatabaseConnectionHealth(
        id = "firestore",
        displayName = "Firestore",
        roleLabel = "Live Backbone",
        status = ConnectionHealthStatus.OFFLINE,
        endpoint = "firestore.googleapis.com",
        detailMessage = "Awaiting real-time channel"
    ),
    val googleSheets: DatabaseConnectionHealth = DatabaseConnectionHealth(
        id = "google_sheets",
        displayName = "Google Sheets",
        roleLabel = "Live Orders Sheet",
        status = ConnectionHealthStatus.UNCONFIGURED,
        endpoint = "sheets.googleapis.com",
        detailMessage = "Connect Google Sheet for Live Orders"
    ),
    val googleDrive: DatabaseConnectionHealth = DatabaseConnectionHealth(
        id = "google_drive",
        displayName = "Google Drive",
        roleLabel = "Cloud Auto-Backup",
        status = ConnectionHealthStatus.UNCONFIGURED,
        endpoint = "drive.googleapis.com",
        detailMessage = "Link Google Drive for auto-backups"
    ),
    val networkTransport: String = "Online",
    val isDeviceOnline: Boolean = true,
    val pendingOutboxCount: Int = 0,
    val healthyPrimaryCount: Int = 0,
    val configuredPrimaryCount: Int = 0,
    val isRefreshing: Boolean = false,
    val lastRefreshTimestamp: Long = 0L
)

/**
 * ViewModel tracking live health, connection latency, OS network transitions,
 * and outbox queue depth across Firebase Firestore, Google Sheets, and Google Drive.
 */
class DatabaseStatusViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "DatabaseStatusVM"

        /**
         * Pure cluster status reducer mapping Firestore, Google Sheets, Google Drive, and outbox backlog
         * into a single [DatabaseClusterStatusUiState].
         */
        fun computeClusterStatus(
            pendingOutboxCount: Int,
            isRefreshing: Boolean,
            lastRefreshTimestamp: Long,
            firestoreConnected: Boolean = false,
            firestoreLatencyMs: Long? = null,
            firestoreEndpoint: String = "firestore.googleapis.com",
            networkTransport: String = "Online",
            isDeviceOnline: Boolean = true,
            googleSheetsState: GoogleSheetsConnectionState = GoogleSheetsConnectionState.NeedsSetup,
            googleDriveState: GoogleDriveBackupState = GoogleDriveBackupState.NeedsSetup,
            isAdminSession: Boolean = true
        ): DatabaseClusterStatusUiState {
            val firestore = mapFirestoreHealth(
                isConnected = firestoreConnected,
                latencyMs = firestoreLatencyMs,
                endpoint = firestoreEndpoint,
                isDeviceOnline = isDeviceOnline
            )
            val rawGoogleSheets = mapGoogleSheetsHealth(googleSheetsState)
            val rawGoogleDrive = mapGoogleDriveHealth(googleDriveState)

            // On Delivery Staff phones, Google Sheets & Google Drive run centrally on the Admin Console
            // bridged in real time via Firebase Firestore. When Firestore is Live, display Admin-Synced
            // instead of alarming amber Setup/Link prompts; when offline, honestly report Offline.
            val googleSheets = if (!isAdminSession && !rawGoogleSheets.isOnline) {
                if (firestore.isOnline) {
                    DatabaseConnectionHealth(
                        id = "google_sheets",
                        displayName = "Google Sheets",
                        roleLabel = "Admin Cloud Bridge",
                        status = ConnectionHealthStatus.CONNECTED,
                        latencyMs = firestore.latencyMs,
                        endpoint = "docs.google.com/spreadsheets",
                        detailMessage = "Synced via Admin Cloud Bridge",
                        isAdminManagedBridge = true
                    )
                } else {
                    DatabaseConnectionHealth(
                        id = "google_sheets",
                        displayName = "Google Sheets",
                        roleLabel = "Admin Cloud Bridge",
                        status = ConnectionHealthStatus.OFFLINE,
                        endpoint = "sheets.googleapis.com",
                        detailMessage = "Waiting for Firestore Live connection",
                        isAdminManagedBridge = true
                    )
                }
            } else {
                rawGoogleSheets
            }

            val googleDrive = if (!isAdminSession && !rawGoogleDrive.isOnline) {
                if (firestore.isOnline) {
                    DatabaseConnectionHealth(
                        id = "google_drive",
                        displayName = "Google Drive",
                        roleLabel = "Admin Auto-Backup",
                        status = ConnectionHealthStatus.CONNECTED,
                        latencyMs = firestore.latencyMs,
                        endpoint = "drive.google.com/drive/folders",
                        detailMessage = "Auto-backed up via Admin Cloud",
                        isAdminManagedBridge = true
                    )
                } else {
                    DatabaseConnectionHealth(
                        id = "google_drive",
                        displayName = "Google Drive",
                        roleLabel = "Admin Auto-Backup",
                        status = ConnectionHealthStatus.OFFLINE,
                        endpoint = "drive.googleapis.com",
                        detailMessage = "Waiting for Firestore Live connection",
                        isAdminManagedBridge = true
                    )
                }
            } else {
                rawGoogleDrive
            }

            val sheetsOffline = googleSheets.status == ConnectionHealthStatus.OFFLINE ||
                googleSheets.status == ConnectionHealthStatus.DEGRADED_FAILOVER
            val driveOffline = googleDrive.status == ConnectionHealthStatus.OFFLINE ||
                googleDrive.status == ConnectionHealthStatus.DEGRADED_FAILOVER
            val firestoreDegraded = firestore.status == ConnectionHealthStatus.DEGRADED_FAILOVER ||
                (firestoreConnected && !isDeviceOnline)

            val totalHealthyCount = (if (firestore.isOnline) 1 else 0) +
                (if (googleSheets.isOnline) 1 else 0) +
                (if (googleDrive.isConfigured && googleDrive.isOnline) 1 else 0)
            val totalConfiguredCount = (if (firestoreConnected || isDeviceOnline) 1 else 0) +
                (if (googleSheets.isConfigured) 1 else 0) +
                (if (googleDrive.isConfigured) 1 else 0)

            val activeRoute = when {
                firestore.isOnline && googleSheets.isAdminManagedBridge && googleDrive.isAdminManagedBridge ->
                    "Firestore Live + Admin Cloud Bridge"
                firestore.isOnline && googleSheets.isOnline && googleDrive.isOnline -> "Firestore + Sheets + Drive"
                firestore.isOnline && googleSheets.isOnline -> "Firestore + Google Sheets"
                firestore.isOnline && googleDrive.isOnline -> "Firestore + Google Drive"
                firestore.isOnline -> "Firestore Live (Always-Online)"
                googleSheets.isOnline && googleDrive.isOnline -> "Sheets + Drive Workspace"
                googleSheets.isOnline -> "Google Sheets Live"
                googleDrive.isOnline -> "Google Drive Backup"
                else -> "Local Room Cache"
            }

            val overallState = when {
                totalHealthyCount == 0 -> DualPrimaryOverallState.OFFLINE_LOCAL_ONLY
                sheetsOffline || driveOffline || firestoreDegraded -> DualPrimaryOverallState.FAILOVER_ACTIVE
                pendingOutboxCount > 0 -> DualPrimaryOverallState.SYNCING_RETRY_QUEUED
                else -> DualPrimaryOverallState.ALL_PRIMARIES_SYNCED
            }

            val headline = when (overallState) {
                DualPrimaryOverallState.ALL_PRIMARIES_SYNCED -> when {
                    firestore.isOnline && googleSheets.isAdminManagedBridge && googleDrive.isAdminManagedBridge ->
                        "Cloud Live (Admin-Synced)"
                    firestore.isOnline && googleSheets.isOnline && googleDrive.isOnline -> "Workspace Live Synced"
                    firestore.isOnline && googleSheets.isOnline -> "Sheets + Firestore Live"
                    firestore.isOnline && googleDrive.isOnline -> "Firestore + Drive Live"
                    else -> "Firestore Live Synced"
                }
                DualPrimaryOverallState.FAILOVER_ACTIVE -> "Sync Reconnecting"
                DualPrimaryOverallState.SYNCING_RETRY_QUEUED -> "Outbox Sync Queued"
                DualPrimaryOverallState.OFFLINE_LOCAL_ONLY -> "Offline Local Mode"
            }

            val subtitle = when (overallState) {
                DualPrimaryOverallState.ALL_PRIMARIES_SYNCED ->
                    when {
                        firestore.isOnline && googleSheets.isAdminManagedBridge && googleDrive.isAdminManagedBridge -> {
                            "Firestore Live active • Sheets & Drive synced via Admin Cloud ($networkTransport)"
                        }
                        firestore.isOnline && googleSheets.isOnline && googleDrive.isOnline -> {
                            val title = (googleSheetsState as? GoogleSheetsConnectionState.Connected)?.workbook?.spreadsheetTitle
                                ?: "VJ Agency Live Orders"
                            "Live '$title' & Drive Auto-Backup active ($networkTransport)"
                        }
                        firestore.isOnline && googleSheets.isOnline -> {
                            val title = (googleSheetsState as? GoogleSheetsConnectionState.Connected)?.workbook?.spreadsheetTitle
                                ?: "VJ Agency Live Orders"
                            "Live order mirror to '$title' & Admin ($networkTransport)"
                        }
                        else -> {
                            "Always-online multi-device Firestore duplex ($networkTransport) • Connect Google Workspace for Sheets & Drive backups"
                        }
                    }
                DualPrimaryOverallState.FAILOVER_ACTIVE -> {
                    val issueNode = when {
                        sheetsOffline -> "Google Sheets"
                        driveOffline -> "Google Drive"
                        else -> "Firestore"
                    }
                    val retryNote = if (pendingOutboxCount > 0) " • $pendingOutboxCount outbox queued" else ""
                    "Serving via $activeRoute ($issueNode recovering)$retryNote"
                }
                DualPrimaryOverallState.SYNCING_RETRY_QUEUED ->
                    "$pendingOutboxCount outbox mutation(s) queued for automatic cloud convergence"
                DualPrimaryOverallState.OFFLINE_LOCAL_ONLY ->
                    if (!firestoreConnected && !googleSheets.isConfigured && !googleDrive.isConfigured) {
                        "Connect Google Workspace or Firestore • Room offline ledger active"
                    } else {
                        "Cloud channels unreachable • $pendingOutboxCount local change(s) queued safely"
                    }
            }

            return DatabaseClusterStatusUiState(
                overallState = overallState,
                statusHeadline = headline,
                statusSubtitle = subtitle,
                activePrimaryRoute = activeRoute,
                firestore = firestore,
                googleSheets = googleSheets,
                googleDrive = googleDrive,
                networkTransport = networkTransport,
                isDeviceOnline = isDeviceOnline,
                pendingOutboxCount = pendingOutboxCount,
                healthyPrimaryCount = totalHealthyCount,
                configuredPrimaryCount = totalConfiguredCount,
                isRefreshing = isRefreshing,
                lastRefreshTimestamp = lastRefreshTimestamp
            )
        }

        private fun mapGoogleDriveHealth(
            state: GoogleDriveBackupState
        ): DatabaseConnectionHealth {
            return when (state) {
                is GoogleDriveBackupState.IdleBackedUp -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.CONNECTED,
                    latencyMs = state.latencyMs.takeIf { it > 0L },
                    endpoint = "drive.google.com/drive/folders",
                    detailMessage = if (state.lastBackupAt > 0L) {
                        "${state.recordCount} records • ${state.folder.folderName}"
                    } else {
                        "Folder '${state.folder.folderName}' ready"
                    },
                    lastCheckedAt = state.lastBackupAt.takeIf { it > 0L } ?: 0L
                )
                is GoogleDriveBackupState.Connecting -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.CONNECTING,
                    endpoint = "drive.googleapis.com",
                    detailMessage = "Linking Google Drive backup folder..."
                )
                is GoogleDriveBackupState.BackingUp -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.CONNECTING,
                    endpoint = "drive.googleapis.com/upload",
                    detailMessage = "Uploading verified snapshot..."
                )
                is GoogleDriveBackupState.Restoring -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.CONNECTING,
                    endpoint = "drive.googleapis.com",
                    detailMessage = "Restoring ${state.fileName}..."
                )
                is GoogleDriveBackupState.Error -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.OFFLINE,
                    endpoint = "drive.googleapis.com",
                    detailMessage = state.message,
                    lastCheckedAt = state.timestamp
                )
                is GoogleDriveBackupState.NeedsSetup -> DatabaseConnectionHealth(
                    id = "google_drive",
                    displayName = "Google Drive",
                    roleLabel = "Cloud Auto-Backup",
                    status = ConnectionHealthStatus.UNCONFIGURED,
                    endpoint = "drive.googleapis.com",
                    detailMessage = "Link Google Drive for auto-backups"
                )
            }
        }

        private fun mapGoogleSheetsHealth(
            state: GoogleSheetsConnectionState
        ): DatabaseConnectionHealth {
            return when (state) {
                is GoogleSheetsConnectionState.Connected -> DatabaseConnectionHealth(
                    id = "google_sheets",
                    displayName = "Google Sheets",
                    roleLabel = "Live Orders Sheet",
                    status = ConnectionHealthStatus.CONNECTED,
                    latencyMs = state.latencyMs.takeIf { it > 0L },
                    endpoint = if (state.workbook.sheetWebhookUrl.isNotBlank()) "script.google.com/macros" else "docs.google.com/spreadsheets",
                    detailMessage = if (state.workbook.sheetWebhookUrl.isNotBlank()) {
                        "Apps Script Webhook Active • ${state.workbook.syncedOrderCount} mirrored"
                    } else {
                        "${state.workbook.syncedOrderCount} orders • ${state.workbook.spreadsheetTitle}"
                    },
                    lastCheckedAt = state.lastSyncAt
                )
                is GoogleSheetsConnectionState.Syncing -> DatabaseConnectionHealth(
                    id = "google_sheets",
                    displayName = "Google Sheets",
                    roleLabel = "Live Orders Sheet",
                    status = ConnectionHealthStatus.CONNECTING,
                    endpoint = "script.google.com/macros",
                    detailMessage = "Sending data to '${state.workbook.spreadsheetTitle}'..."
                )
                is GoogleSheetsConnectionState.Connecting -> DatabaseConnectionHealth(
                    id = "google_sheets",
                    displayName = "Google Sheets",
                    roleLabel = "Live Orders Sheet",
                    status = ConnectionHealthStatus.CONNECTING,
                    endpoint = "script.google.com/macros",
                    detailMessage = "Connecting Apps Script Webhook..."
                )
                is GoogleSheetsConnectionState.Error -> DatabaseConnectionHealth(
                    id = "google_sheets",
                    displayName = "Google Sheets",
                    roleLabel = "Live Orders Sheet",
                    status = ConnectionHealthStatus.OFFLINE,
                    endpoint = "script.google.com/macros",
                    detailMessage = state.message,
                    lastCheckedAt = state.timestamp
                )
                is GoogleSheetsConnectionState.NeedsSetup -> DatabaseConnectionHealth(
                    id = "google_sheets",
                    displayName = "Google Sheets",
                    roleLabel = "Live Orders Sheet",
                    status = ConnectionHealthStatus.UNCONFIGURED,
                    endpoint = "script.google.com/macros",
                    detailMessage = "Optional: Add Apps Script Webhook URL"
                )
            }
        }

        private fun mapFirestoreHealth(
            isConnected: Boolean,
            latencyMs: Long?,
            endpoint: String,
            isDeviceOnline: Boolean
        ): DatabaseConnectionHealth {
            return if (isConnected && isDeviceOnline) {
                DatabaseConnectionHealth(
                    id = "firestore",
                    displayName = "Firestore",
                    roleLabel = "Live Backbone",
                    status = ConnectionHealthStatus.CONNECTED,
                    latencyMs = latencyMs,
                    endpoint = endpoint,
                    detailMessage = "Real-time duplex listeners active"
                )
            } else if (isConnected && !isDeviceOnline) {
                DatabaseConnectionHealth(
                    id = "firestore",
                    displayName = "Firestore",
                    roleLabel = "Live Backbone",
                    status = ConnectionHealthStatus.DEGRADED_FAILOVER,
                    latencyMs = latencyMs,
                    endpoint = endpoint,
                    detailMessage = "Offline persistence active • Auto-reconnecting"
                )
            } else {
                DatabaseConnectionHealth(
                    id = "firestore",
                    displayName = "Firestore",
                    roleLabel = "Live Backbone",
                    status = ConnectionHealthStatus.OFFLINE,
                    endpoint = endpoint,
                    detailMessage = "Realtime channel inactive"
                )
            }
        }
    }

    private val database = AppDatabase.getDatabase(application)
    private val outboxDao = database.syncOutboxDao()

    private val _outboxOverride = MutableStateFlow<Int?>(null)
    private val _deviceOnlineOverride = MutableStateFlow<Boolean?>(null)
    private val _firestoreConnected = MutableStateFlow(false)
    private val _firestoreLatencyMs = MutableStateFlow<Long?>(null)
    private val _googleSheetsState = MutableStateFlow<GoogleSheetsConnectionState>(GoogleSheetsConnectionState.NeedsSetup)
    private val _googleDriveState = MutableStateFlow<GoogleDriveBackupState>(GoogleDriveBackupState.NeedsSetup)
    private val _isAdminSession = MutableStateFlow(true)
    private val _isRefreshing = MutableStateFlow(false)
    private val _lastRefreshTimestamp = MutableStateFlow(0L)

    private var refreshJob: Job? = null

    private val networkMonitor = NetworkConnectivityMonitor(
        context = application,
        onNetworkReconnectOrSwitch = { transport ->
            Log.i(TAG, "OS network change ($transport) -> refreshing sync status")
            refreshConnections()
        }
    )

    private val pendingOutboxCountFlow = outboxDao.getAllOutboxEventsFlow()
        .onStart { emit(emptyList()) }
        .let { flow ->
            combine(flow, _outboxOverride) { events, overrideCount ->
                overrideCount ?: events.count { it.status == "PENDING" || it.status == "RETRY" }
            }
        }

    private data class CloudStatesSnapshot(
        val firestoreConnected: Boolean,
        val firestoreLatencyMs: Long?,
        val sheetsState: GoogleSheetsConnectionState,
        val driveState: GoogleDriveBackupState,
        val isAdminSession: Boolean
    )

    val uiState: StateFlow<DatabaseClusterStatusUiState> = combine(
        combine(
            combine(_firestoreConnected, _firestoreLatencyMs) { c, l -> c to l },
            combine(_googleSheetsState, _googleDriveState, _isAdminSession) { s, d, admin -> Triple(s, d, admin) }
        ) { (connected, latency), (sheetsState, driveState, isAdmin) ->
            CloudStatesSnapshot(connected, latency, sheetsState, driveState, isAdmin)
        },
        pendingOutboxCountFlow,
        combine(_isRefreshing, _lastRefreshTimestamp) { refreshing, ts -> refreshing to ts },
        combine(
            combine(networkMonitor.isNetworkOnline, _deviceOnlineOverride) { online, override -> override ?: online },
            networkMonitor.transportLabel
        ) { online, transport -> online to transport }
    ) { cloud, outboxCount, (refreshing, lastTs), (online, transport) ->
        computeClusterStatus(
            pendingOutboxCount = outboxCount,
            isRefreshing = refreshing,
            lastRefreshTimestamp = lastTs,
            firestoreConnected = cloud.firestoreConnected,
            firestoreLatencyMs = cloud.firestoreLatencyMs,
            networkTransport = transport,
            isDeviceOnline = online,
            googleSheetsState = cloud.sheetsState,
            googleDriveState = cloud.driveState,
            isAdminSession = cloud.isAdminSession
        )
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 0L,
            firestoreConnected = _firestoreConnected.value,
            firestoreLatencyMs = _firestoreLatencyMs.value,
            networkTransport = networkMonitor.transportLabel.value,
            isDeviceOnline = networkMonitor.isNetworkOnline.value,
            googleSheetsState = _googleSheetsState.value,
            googleDriveState = _googleDriveState.value,
            isAdminSession = _isAdminSession.value
        )
    )

    init {
        networkMonitor.start()
    }

    fun updateSessionRole(isAdmin: Boolean) {
        _isAdminSession.value = isAdmin
    }

    fun updateFirestoreStatus(isConnected: Boolean, latencyMs: Long? = null) {
        if (_firestoreConnected.value != isConnected) {
            _firestoreConnected.value = isConnected
        }
        if (latencyMs != null && latencyMs > 0L) {
            val prev = _firestoreLatencyMs.value
            if (prev == null || abs(prev - latencyMs) >= 25L) {
                _firestoreLatencyMs.value = latencyMs
            }
        }
    }

    fun updateGoogleSheetsState(state: GoogleSheetsConnectionState) {
        _googleSheetsState.value = state
    }

    fun updateGoogleDriveState(state: GoogleDriveBackupState) {
        _googleDriveState.value = state
    }

    fun refreshConnections() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch(Dispatchers.IO) {
            refreshConnectionsNow()
        }
    }

    internal suspend fun refreshConnectionsNow() {
        _isRefreshing.value = true
        try {
            networkMonitor.refreshSnapshot()
            _lastRefreshTimestamp.value = System.currentTimeMillis()
        } finally {
            _isRefreshing.value = false
        }
    }

    internal fun setOverridesForTest(
        pendingOutboxCount: Int? = null,
        firestoreConnected: Boolean? = null,
        firestoreLatencyMs: Long? = null,
        googleSheets: GoogleSheetsConnectionState? = null,
        googleDrive: GoogleDriveBackupState? = null,
        isDeviceOnline: Boolean? = null
    ) {
        _outboxOverride.value = pendingOutboxCount
        _deviceOnlineOverride.value = isDeviceOnline
        if (firestoreConnected != null) _firestoreConnected.value = firestoreConnected
        if (firestoreLatencyMs != null) _firestoreLatencyMs.value = firestoreLatencyMs
        if (googleSheets != null) _googleSheetsState.value = googleSheets
        if (googleDrive != null) _googleDriveState.value = googleDrive
    }

    override fun onCleared() {
        refreshJob?.cancel()
        networkMonitor.stop()
        super.onCleared()
    }
}
