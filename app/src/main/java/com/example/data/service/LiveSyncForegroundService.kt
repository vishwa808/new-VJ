package com.example.data.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.firestore.BackgroundOutboxSyncWorker
import com.example.data.firestore.OutboxReplayProcessor
import com.example.data.firestore.extractFirestoreErrorCode
import com.example.data.local.AppDatabase
import com.example.data.model.ShopEntity
import com.example.data.repository.AgencyRepository
import com.example.data.repository.FirestoreLiveSnapshotRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit

/**
 * Layer 1 & Layer 3: Persistent 24/7 Foreground Live Sync Service.
 *
 * - Runs as an Android `dataSync` Foreground Service (`START_STICKY`) with a silent notification
 *   ("VJ Agency · Live Sync Active") so stock, orders, and cash sync never drop when the screen
 *   locks or the app is minimized.
 * - Hosts lifecycle-independent Firestore `addSnapshotListener`s (`products`, `orders`, `shops` retailers)
 *   and the `SyncOutboxEntity` outbox processor writing directly to Room (`Dispatchers.IO`).
 * - Integrates [NetworkMonitor] (`ConnectivityManager.registerDefaultNetworkCallback`) to flush queued
 *   mutations and re-bind listeners on every Wi-Fi <-> Mobile Data or dead-zone transition.
 * - Executes a 15-second heartbeat ping with a 4-second timeout that updates
 *   [LiveSyncStatusRegistry.SyncStatusStateFlow] and force-reinitializes stale/zombie listeners.
 */
class LiveSyncForegroundService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): LiveSyncForegroundService = this@LiveSyncForegroundService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository
    private lateinit var networkMonitor: NetworkMonitor

    private var productsListenerReg: ListenerRegistration? = null
    private var ordersListenerReg: ListenerRegistration? = null
    private var retailersListenerReg: ListenerRegistration? = null
    private var authStateListener: FirebaseAuth.AuthStateListener? = null

    private var heartbeatJob: Job? = null
    private var outboxObserverJob: Job? = null
    private var scopeObserverJob: Job? = null
    private var remoteConfigObserverJob: Job? = null
    private var outboxFlushJob: Job? = null

    @Volatile
    private var lastScopeKey: String = ""

    @Volatile
    private var stopRequestedExplicitly: Boolean = false

    @Volatile
    private var isServiceDestroyed: Boolean = false

    @Volatile
    private var isPingHealthy: Boolean = false

    @Volatile
    private var consecutivePingFailures: Int = 0

    @Volatile
    private var isReconnectingNow: Boolean = false

    @Volatile
    private var pendingOutboxCount: Int = 0

    @Volatile
    private var productsListenerError: String? = null

    @Volatile
    private var ordersListenerError: String? = null

    @Volatile
    private var retailersListenerError: String? = null

    @Volatile
    private var lastListenerErrorCode: String? = null

    @Volatile
    private var lastFailedCollection: String? = null

    @Volatile
    private var lastBindStartedAtMs: Long = 0L

    @Volatile
    private var lastRetryEmitElapsedMs: Long = 0L

    @Volatile
    private var lastHealthyHeartbeatEmitElapsedMs: Long = 0L

    @Volatile
    private var lastNotifiedStatus: LiveSyncHealthStatus? = null

    @Volatile
    private var lastNotifiedPendingCount: Int = -1

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        stopRequestedExplicitly = false
        ensureNotificationChannel()
        promoteToForeground(pendingCount = 0, status = LiveSyncHealthStatus.RECONNECTING)

        database = AppDatabase.getDatabase(applicationContext)
        repository = AgencyRepository(database)

        networkMonitor = NetworkMonitor(
            context = applicationContext,
            debounceMs = 350L,
            onNetworkReconnectOrSwitch = { transport ->
                handleNetworkTransition(transport)
            },
            onNetworkLostCallback = {
                updateSyncState(reason = "NETWORK_LOST", pingHealthy = false, reconnecting = false)
            }
        )
        networkMonitor.start()

        attachFirebaseAuthObserver()
        startScopeObserver()
        startOutboxQueueObserver()
        startRemoteConfigObserver()
        startFifteenSecondHeartbeatLoop()

        LiveSyncStatusRegistry.updateState {
            it.copy(
                isForegroundServiceRunning = true,
                isNetworkOnline = networkMonitor.isOnline.value,
                networkTransport = networkMonitor.transportLabel.value,
                lastSyncTriggerReason = "SERVICE_CREATED"
            )
        }

        // Initial listener attachment + immediate outbox flush
        serviceScope.launch {
            reinitializeCloudSync(reason = "SERVICE_CREATE", forceReconnectNetwork = false)
        }
        Log.i(TAG, "LiveSyncForegroundService created and active 24/7")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_LIVE_SYNC
        val reason = intent?.getStringExtra(EXTRA_REASON) ?: "START_STICKY"

        if (action == ACTION_STOP_LIVE_SYNC) {
            stopRequestedExplicitly = true
            stopAllListeners()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        stopRequestedExplicitly = false
        promoteToForeground(
            pendingCount = pendingOutboxCount,
            status = LiveSyncStatusRegistry.SyncStatusStateFlow.value.status
        )

        if (action == ACTION_FORCE_RECONNECT_AND_FLUSH) {
            serviceScope.launch {
                reinitializeCloudSync(reason = reason, forceReconnectNetwork = true)
            }
        } else {
            serviceScope.launch {
                ensureListenersBound(reason = reason)
                flushOutboxNow(reason = reason)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.w(TAG, "Task removed from recents — scheduling immediate self-restart for 24/7 sync")
        if (!stopRequestedExplicitly) {
            scheduleImmediateSelfRestart(applicationContext, reason = "ON_TASK_REMOVED")
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Android dataSync foreground service timeout signaled; handing off to WorkManager restart")
        scheduleImmediateSelfRestart(applicationContext, reason = "FGS_TIMEOUT_HANDOFF")
        stopSelf(startId)
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        heartbeatJob?.cancel()
        outboxObserverJob?.cancel()
        scopeObserverJob?.cancel()
        remoteConfigObserverJob?.cancel()
        outboxFlushJob?.cancel()
        detachFirebaseAuthObserver()
        stopAllListeners()
        if (::networkMonitor.isInitialized) {
            networkMonitor.stop()
        }
        LiveSyncStatusRegistry.updateState {
            it.copy(
                isForegroundServiceRunning = false,
                productsListenerActive = false,
                ordersListenerActive = false,
                retailersListenerActive = false
            )
        }
        if (!stopRequestedExplicitly) {
            scheduleImmediateSelfRestart(applicationContext, reason = "ON_DESTROY_STICKY")
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isFirebaseConfigured(): Boolean {
        return runCatching {
            if (FirebaseApp.getApps(applicationContext).isEmpty()) {
                FirebaseApp.initializeApp(applicationContext)
            }
            FirebaseApp.getApps(applicationContext).isNotEmpty()
        }.getOrDefault(false)
    }

    private fun getSafeFirestore(): FirebaseFirestore? {
        if (!isFirebaseConfigured()) return null
        return try {
            FirebaseFirestore.getInstance().apply {
                runCatching {
                    firestoreSettings = FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                        .build()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Firestore instance unavailable: ${t.message}")
            null
        }
    }

    private fun getSignedInUid(): String? {
        if (!isFirebaseConfigured()) return null
        if (com.example.data.firestore.isPlaceholderGoogleServices(applicationContext)) return null
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return null
        if (!user.isEmailVerified) return null
        return user.uid.takeIf { it.isNotBlank() }
    }

    private fun hasVerifiedAuth(): Boolean = getSignedInUid() != null

    private fun isWebhookConfigured(): Boolean = runCatching {
        com.example.data.sheets.GoogleSheetsSyncRepository(applicationContext).getSheetWebhookUrl().isNotBlank()
    }.getOrDefault(false)

    private fun attachFirebaseAuthObserver() {
        if (!isFirebaseConfigured()) return
        val listener = FirebaseAuth.AuthStateListener { _ ->
            val signedInVerified = hasVerifiedAuth()
            serviceScope.launch {
                if (signedInVerified) {
                    reinitializeCloudSync(reason = "AUTH_SIGNED_IN", forceReconnectNetwork = false)
                } else {
                    stopAllListeners()
                    isPingHealthy = false
                    isReconnectingNow = false
                    updateSyncState(
                        reason = "AUTH_SIGNED_OUT",
                        pingHealthy = false,
                        reconnecting = false,
                        error = null
                    )
                }
            }
        }
        authStateListener = listener
        runCatching { Firebase.auth.addAuthStateListener(listener) }
    }

    private fun detachFirebaseAuthObserver() {
        val listener = authStateListener ?: return
        authStateListener = null
        if (runCatching { FirebaseApp.getApps(applicationContext).isNotEmpty() }.getOrDefault(false)) {
            runCatching { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    private fun startScopeObserver() {
        scopeObserverJob?.cancel()
        scopeObserverJob = serviceScope.launch {
            LiveSyncStatusRegistry.scopeConfig
                .distinctUntilChanged { old, new -> old.scopeKey == new.scopeKey }
                .collect { config ->
                    val nextKey = config.scopeKey
                    if (nextKey != lastScopeKey) {
                        lastScopeKey = nextKey
                        rebindSnapshotListeners(config, reason = "SCOPE_UPDATED")
                    }
                }
        }
    }

    private fun startRemoteConfigObserver() {
        remoteConfigObserverJob?.cancel()
        remoteConfigObserverJob = serviceScope.launch {
            var previousKillSwitch = com.example.data.config.AppRemoteConfigManager.isSyncKillSwitchEnabled()
            com.example.data.config.AppRemoteConfigManager.snapshot
                .map { it.syncKillSwitchEnabled }
                .distinctUntilChanged()
                .collect { currentKillSwitch ->
                    if (currentKillSwitch && !previousKillSwitch) {
                        stopAllListeners()
                        updateSyncState(
                            reason = "REMOTE_CONFIG_KILL_SWITCH",
                            pingHealthy = false,
                            reconnecting = false
                        )
                    } else if (com.example.data.config.AppRemoteConfigManager.shouldResumeSyncOnKillSwitchTransition(
                            previousKillSwitchEnabled = previousKillSwitch,
                            currentKillSwitchEnabled = currentKillSwitch
                        )
                    ) {
                        reinitializeCloudSync(
                            reason = "REMOTE_CONFIG_KILL_SWITCH_CLEARED",
                            forceReconnectNetwork = false
                        )
                    }
                    previousKillSwitch = currentKillSwitch
                }
        }
    }

    private fun startOutboxQueueObserver() {
        outboxObserverJob?.cancel()
        outboxObserverJob = serviceScope.launch {
            database.syncOutboxDao().getAllOutboxEventsFlow()
                .map { events -> events.count { it.status == "PENDING" || it.status == "RETRY" } }
                .distinctUntilChanged()
                .collect { pending ->
                    val previousPending = pendingOutboxCount
                    pendingOutboxCount = pending
                    updateSyncState(
                        reason = if (pending > 0) "OUTBOX_PENDING($pending)" else "OUTBOX_CLEAR",
                        pingHealthy = isPingHealthy,
                        reconnecting = isReconnectingNow
                    )
                    if (pending > 0 && (pending > previousPending || previousPending == 0) && networkMonitor.isOnline.value) {
                        scheduleOutboxFlush(reason = "ROOM_OUTBOX_CHANGED")
                    }
                }
        }
    }

    private fun startFifteenSecondHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                try {
                    runHeartbeatCycle()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "15s heartbeat cycle exception: ${e.message}")
                }
            }
        }
    }

    private suspend fun runHeartbeatCycle() {
        networkMonitor.refreshSnapshot()
        val isOnline = networkMonitor.isOnline.value
        val firebaseConfigured = isFirebaseConfigured()
        val webhookConfigured = isWebhookConfigured()

        if (!isOnline) {
            isPingHealthy = false
            isReconnectingNow = false
            updateSyncState(reason = "HEARTBEAT_OFFLINE", pingHealthy = false, reconnecting = false)
            return
        }

        if (!firebaseConfigured || !hasVerifiedAuth()) {
            stopAllListeners()
            CloudSyncTelemetryStore.clearAllOnSignOut()
            if (webhookConfigured && pendingOutboxCount > 0) {
                flushOutboxNow(reason = "HEARTBEAT_WEBHOOK_FLUSH")
            }
            isPingHealthy = false
            isReconnectingNow = false
            val standbyReason = when {
                !firebaseConfigured -> if (webhookConfigured) "WEBHOOK_SYNC_ACTIVE" else "LOCAL_ONLY_NO_FIREBASE"
                com.example.data.firestore.isPlaceholderGoogleServices(applicationContext) -> "PLACEHOLDER_CONFIG"
                else -> "AUTH_REQUIRED_STANDBY"
            }
            updateSyncState(
                reason = standbyReason,
                pingHealthy = false,
                reconnecting = false
            )
            return
        }

        if (CloudSyncTelemetryStore.isAutoRetryHalted()) {
            val haltCode = CloudSyncTelemetryStore.autoRetryHaltCode() ?: "HALTED"
            isPingHealthy = false
            isReconnectingNow = false
            updateSyncState(
                reason = "AUTO_RETRY_HALTED_$haltCode",
                pingHealthy = false,
                reconnecting = false,
                error = "Sync paused ($haltCode) — tap Sync Now or re-login to retry"
            )
            return
        }

        val db = getSafeFirestore() ?: return
        try {
            // Passive 15s check: zero Source.SERVER reads and zero sync_probes writes.
            if (!areAllCoreListenersBound()) {
                rebindSnapshotListeners(LiveSyncStatusRegistry.scopeConfig.value, reason = "HEARTBEAT_HEAL_LISTENERS")
            }

            if (pendingOutboxCount > 0 && !CloudSyncTelemetryStore.isAutoRetryHalted()) {
                flushOutboxNow(reason = "HEARTBEAT_FLUSH")
            }

            val hasServerSnap = CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value
            val coreBound = areAllCoreListenersBound()
            val passiveHealthy = coreBound && (hasServerSnap || isPingHealthy)
            isPingHealthy = passiveHealthy
            isReconnectingNow = false
            val latencyMs = LiveSyncStatusRegistry.SyncStatusStateFlow.value.lastPingLatencyMs
                .takeIf { it > 0L }
                ?: CloudSyncTelemetryStore.snapshot.value.lastPingLatencyMs

            val resolvedStatus = LiveSyncStatusRegistry.resolveStatus(
                isNetworkOnline = true,
                pendingOutboxCount = pendingOutboxCount,
                isPingHealthy = passiveHealthy,
                isReconnecting = false,
                hasActiveListeners = coreBound
            )
            val nowElapsed = SystemClock.elapsedRealtime()
            val prevState = LiveSyncStatusRegistry.SyncStatusStateFlow.value
            val transportNow = networkMonitor.transportLabel.value
            val prodActive = productsListenerReg != null
            val ordersActive = ordersListenerReg != null
            val retailersActive = retailersListenerReg != null
            val materialStateChanged = prevState.status != resolvedStatus ||
                prevState.pendingOutboxCount != pendingOutboxCount ||
                !prevState.isForegroundServiceRunning ||
                !prevState.isNetworkOnline ||
                prevState.networkTransport != transportNow ||
                prevState.productsListenerActive != prodActive ||
                prevState.ordersListenerActive != ordersActive ||
                prevState.retailersListenerActive != retailersActive ||
                prevState.hasServerConfirmedSnapshot != hasServerSnap ||
                prevState.lastError != null ||
                prevState.heartbeatCount == 0L

            if (stopRequestedExplicitly || isServiceDestroyed) return
            if (materialStateChanged || (nowElapsed - lastHealthyHeartbeatEmitElapsedMs) >= HEARTBEAT_TELEMETRY_THROTTLE_MS) {
                lastHealthyHeartbeatEmitElapsedMs = nowElapsed
                LiveSyncStatusRegistry.updateState { current ->
                    current.copy(
                        status = resolvedStatus,
                        pendingOutboxCount = pendingOutboxCount,
                        isForegroundServiceRunning = true,
                        isNetworkOnline = true,
                        networkTransport = transportNow,
                        isFirebaseConfigured = true,
                        isFirebaseAuthenticated = true,
                        productsListenerActive = prodActive,
                        ordersListenerActive = ordersActive,
                        retailersListenerActive = retailersActive,
                        hasServerConfirmedSnapshot = hasServerSnap,
                        lastHeartbeatAtMs = System.currentTimeMillis(),
                        lastPingLatencyMs = latencyMs,
                        heartbeatCount = current.heartbeatCount + 1L,
                        lastSyncTriggerReason = "HEARTBEAT_PASSIVE_OK",
                        lastError = null,
                        autoRetryHaltCode = null
                    )
                }
                refreshForegroundNotification()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            Log.w(TAG, "15s passive heartbeat check failed (${err.message})")
            handleHeartbeatFailureAndReconnect("HEARTBEAT_CHECK_ERROR", err)
        }
    }

    private suspend fun handleHeartbeatFailureAndReconnect(reason: String, error: Throwable) {
        val errCode = extractFirestoreErrorCode(error)
        val errMsg = error.localizedMessage ?: reason
        val isTransient = CloudSyncTelemetryStore.isTransientFirestoreError(errCode ?: reason, errMsg)
        consecutivePingFailures = if (isTransient) consecutivePingFailures + 1 else CloudSyncTelemetryStore.TRANSIENT_FAILURE_THRESHOLD
        CloudSyncTelemetryStore.recordPingResult(
            ok = false,
            latencyMs = PING_TIMEOUT_MS,
            errorMessage = errMsg,
            errorCode = errCode ?: if (isTransient) "DEADLINE_EXCEEDED" else null
        )

        // Single transient ping blip while listeners are already bound should NOT tear down sockets via disableNetwork().
        if (isTransient && isPingHealthy && areAllCoreListenersBound() &&
            consecutivePingFailures < CloudSyncTelemetryStore.TRANSIENT_FAILURE_THRESHOLD
        ) {
            Log.i(TAG, "Transient ping blip ($consecutivePingFailures/${CloudSyncTelemetryStore.TRANSIENT_FAILURE_THRESHOLD}): keeping healthy listeners bound")
            return
        }

        isPingHealthy = false
        isReconnectingNow = true
        val nowElapsed = SystemClock.elapsedRealtime()
        val prevState = LiveSyncStatusRegistry.SyncStatusStateFlow.value
        val shouldEmitRetry = prevState.status != LiveSyncHealthStatus.RECONNECTING ||
            (nowElapsed - lastRetryEmitElapsedMs) >= RETRY_STATUS_DEBOUNCE_MS
        if (shouldEmitRetry) {
            lastRetryEmitElapsedMs = nowElapsed
            LiveSyncStatusRegistry.updateState { current ->
                current.copy(
                    status = LiveSyncHealthStatus.RECONNECTING,
                    reconnectCount = current.reconnectCount + 1L,
                    heartbeatCount = current.heartbeatCount + 1L,
                    lastHeartbeatAtMs = System.currentTimeMillis(),
                    lastSyncTriggerReason = reason,
                    lastError = errMsg
                )
            }
            refreshForegroundNotification()
        }
        reinitializeCloudSync(reason = reason, forceReconnectNetwork = true)
    }

    private suspend fun handleNetworkTransition(transport: String) {
        isReconnectingNow = true
        updateSyncState(reason = "NETWORK_SWITCH($transport)", pingHealthy = false, reconnecting = true)
        reinitializeCloudSync(reason = "NET_CHANGE_$transport", forceReconnectNetwork = true)
    }

    private suspend fun reinitializeCloudSync(reason: String, forceReconnectNetwork: Boolean) {
        val db = getSafeFirestore()
        val webhookConfigured = isWebhookConfigured()
        val verifiedAuth = hasVerifiedAuth()
        if (!networkMonitor.isOnline.value) {
            isReconnectingNow = false
            updateSyncState(reason = reason, pingHealthy = false, reconnecting = false)
            return
        }
        val scope = LiveSyncStatusRegistry.scopeConfig.value
        val canBind = canBindCloudListeners(
            hasVerifiedAuth = verifiedAuth,
            isScopeConfirmed = scope.isScopeConfirmed,
            isAutoRetryHalted = CloudSyncTelemetryStore.isAutoRetryHalted()
        )
        if (db == null || !verifiedAuth || !scope.isScopeConfirmed) {
            stopAllListeners()
            if (webhookConfigured && pendingOutboxCount > 0 && scope.isScopeConfirmed) {
                flushOutboxNow(reason = reason)
            }
            isPingHealthy = false
            isReconnectingNow = false
            updateSyncState(
                reason = when {
                    db == null -> reason
                    !verifiedAuth -> "AUTH_REQUIRED_STANDBY"
                    else -> "SCOPE_PENDING_STANDBY"
                },
                pingHealthy = false,
                reconnecting = false
            )
            return
        }

        try {
            runCatching { db.enableNetwork().await() }

            // Re-bind SnapshotListeners only if any core listener dropped or errored
            if (canBind && !areAllCoreListenersBound()) {
                rebindSnapshotListeners(scope, reason = reason)
            }

            // Flush outbox immediately on the network channel
            if (!CloudSyncTelemetryStore.isAutoRetryHalted()) {
                flushOutboxNow(reason = reason)
            }

            // Do not mark ping healthy purely from local rebind; wait for server-confirmed snapshot/ping.
            isReconnectingNow = false
            updateSyncState(reason = reason, pingHealthy = isPingHealthy, reconnecting = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "reinitializeCloudSync($reason) failed: ${e.message}")
            isReconnectingNow = false
            updateSyncState(reason = reason, pingHealthy = false, reconnecting = false, error = e.message)
        }
    }

    private fun scheduleOutboxFlush(reason: String) {
        if (outboxFlushJob?.isActive == true) return
        outboxFlushJob = serviceScope.launch {
            flushOutboxNow(reason)
        }
    }

    private suspend fun flushOutboxNow(reason: String) {
        if (com.example.data.config.AppRemoteConfigManager.isSyncKillSwitchEnabled()) return
        if (!networkMonitor.isOnline.value) return
        if (!isFirebaseConfigured() && !isWebhookConfigured()) return
        try {
            val result = OutboxReplayProcessor.flushPendingOutbox(applicationContext)
            pendingOutboxCount = runCatching {
                database.syncOutboxDao().getPendingEvents().size
            }.getOrDefault(0)
            if (result.successCount > 0) {
                Log.i(TAG, "Flushed ${result.successCount} pending outbox record(s) [$reason]")
            }
            updateSyncState(reason = reason, pingHealthy = isPingHealthy, reconnecting = isReconnectingNow)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Outbox flush ($reason) failed: ${e.message}")
        }
    }

    private fun ensureListenersBound(reason: String) {
        val scope = LiveSyncStatusRegistry.scopeConfig.value
        if (!areAllCoreListenersBound() &&
            isFirebaseConfigured() &&
            canBindCloudListeners(
                hasVerifiedAuth = hasVerifiedAuth(),
                isScopeConfirmed = scope.isScopeConfirmed,
                isAutoRetryHalted = CloudSyncTelemetryStore.isAutoRetryHalted()
            )
        ) {
            rebindSnapshotListeners(scope, reason = reason)
        }
    }

    private fun areAllCoreListenersBound(): Boolean =
        productsListenerReg != null && productsListenerError == null &&
            ordersListenerReg != null && ordersListenerError == null &&
            retailersListenerReg != null && retailersListenerError == null

    @Synchronized
    private fun rebindSnapshotListeners(scope: LiveSyncScopeConfig, reason: String) {
        stopAllListeners()
        if (com.example.data.config.AppRemoteConfigManager.isSyncKillSwitchEnabled()) {
            isPingHealthy = false
            isReconnectingNow = false
            updateSyncState(
                reason = "REMOTE_CONFIG_KILL_SWITCH",
                pingHealthy = false,
                reconnecting = false
            )
            return
        }
        productsListenerError = null
        ordersListenerError = null
        retailersListenerError = null
        lastListenerErrorCode = null
        lastFailedCollection = null
        lastBindStartedAtMs = System.currentTimeMillis()

        val db = getSafeFirestore() ?: return
        val uid = getSignedInUid()
        if (uid == null || !scope.isScopeConfirmed) {
            isPingHealthy = false
            isReconnectingNow = false
            updateSyncState(
                reason = if (uid == null) "AUTH_REQUIRED_SKIP_LISTENERS" else "SCOPE_PENDING_SKIP_LISTENERS",
                pingHealthy = false,
                reconnecting = false
            )
            return
        }
        val isAdminScope = scope.isAdminScope
        val cleanStaffId = scope.scopedStaffId.trim()
        val cleanRoute = scope.scopedRoute.trim()

        Log.i(
            TAG,
            "Binding lifecycle-independent SnapshotListeners [$reason] (uid=${uid.take(6)}, admin=$isAdminScope, staff=$cleanStaffId)"
        )

        // 1. Live Products Catalog SnapshotListener (`products`)
        try {
            productsListenerReg = db.collection("products")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val listenerCode = extractFirestoreErrorCode(error) ?: "UNKNOWN"
                        Log.e("VJ_SYNC", "SnapshotListener[products] failed code=$listenerCode (admin=$isAdminScope, staff=$cleanStaffId, route=$cleanRoute): ${error.localizedMessage ?: error.message}")
                        productsListenerError = listenerCode
                        lastListenerErrorCode = listenerCode
                        lastFailedCollection = "products"
                        CloudSyncTelemetryStore.tripAutoRetryBreaker(listenerCode, "[products] ${error.localizedMessage}")
                        CloudSyncTelemetryStore.markListenerError(
                            "[products] ${error.localizedMessage ?: error.message ?: "Products listener error"}",
                            listenerCode
                        )
                        val shouldFlipUnhealthy = !CloudSyncTelemetryStore.isTransientFirestoreError(listenerCode, error.localizedMessage) ||
                            CloudSyncTelemetryStore.snapshot.value.lastListenerError != null
                        updateSyncState(
                            reason = "PRODUCTS_LISTENER_ERROR",
                            pingHealthy = if (shouldFlipUnhealthy) false else isPingHealthy,
                            reconnecting = false,
                            error = if (shouldFlipUnhealthy) error.localizedMessage else null
                        )
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        val fullProducts = mutableListOf<com.example.data.model.ProductEntity>()
                        val partialUpdates = mutableListOf<FirestoreLiveSnapshotRepository.PartialProductUpdate>()
                        val variantsByProduct = mutableMapOf<String, List<com.example.data.model.ProductVariantEntity>>()
                        val removedIds = mutableListOf<String>()

                        for (change in snapshots.documentChanges) {
                            val doc = change.document
                            val productId = doc.getString("productId") ?: doc.id
                            if (productId.startsWith("PROD-ARO-") || productId.startsWith("PROD-HAT-")) continue
                            if (change.type == DocumentChange.Type.REMOVED) {
                                removedIds.add(productId)
                            } else if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                FirestoreLiveSnapshotRepository.parseProductDocument(
                                    doc = doc,
                                    fullProducts = fullProducts,
                                    partialUpdates = partialUpdates,
                                    variantsByProduct = variantsByProduct
                                )
                            }
                        }

                        if (fullProducts.isNotEmpty() || partialUpdates.isNotEmpty() || variantsByProduct.isNotEmpty() || removedIds.isNotEmpty()) {
                            val delta = FirestoreLiveSnapshotRepository.ProductSnapshotDelta(
                                fullProducts = fullProducts,
                                partialUpdates = partialUpdates,
                                variantsByProduct = variantsByProduct,
                                removedProductIds = removedIds,
                                isFromCache = snapshots.metadata.isFromCache,
                                syncedAtMs = System.currentTimeMillis()
                            )
                            serviceScope.launch {
                                applyProductsDeltaToRoom(delta)
                            }
                        }
                        if (!snapshots.metadata.isFromCache) {
                            productsListenerError = null
                            isPingHealthy = true
                            val initialLatency = (System.currentTimeMillis() - lastBindStartedAtMs).coerceIn(15L, 2500L)
                            if (LiveSyncStatusRegistry.SyncStatusStateFlow.value.lastPingLatencyMs == 0L) {
                                LiveSyncStatusRegistry.updateState { it.copy(lastPingLatencyMs = initialLatency) }
                            }
                            CloudSyncTelemetryStore.markServerRead(true)
                            updateSyncState(reason = "PRODUCTS_SNAPSHOT", pingHealthy = true, reconnecting = false)
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Failed attaching products SnapshotListener: ${e.message}")
        }

        // 2. Live Orders SnapshotListener (`orders`)
        if (isAdminScope || cleanStaffId.isNotBlank()) {
            try {
                var isInitialOrdersSnapshot = true
                val ordersQuery = if (isAdminScope) {
                    db.collection("orders")
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(com.example.data.firestore.FirestoreQueryBounds.ADMIN_HISTORY_LIMIT)
                } else {
                    db.collection("orders")
                        .whereEqualTo("staffId", cleanStaffId)
                        .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(com.example.data.firestore.FirestoreQueryBounds.STAFF_HISTORY_LIMIT)
                }
                ordersListenerReg = ordersQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val listenerCode = extractFirestoreErrorCode(error) ?: "UNKNOWN"
                        Log.e("VJ_SYNC", "SnapshotListener[orders] failed code=$listenerCode (admin=$isAdminScope, staff=$cleanStaffId, route=$cleanRoute): ${error.localizedMessage ?: error.message}")
                        ordersListenerError = listenerCode
                        lastListenerErrorCode = listenerCode
                        lastFailedCollection = "orders"
                        CloudSyncTelemetryStore.tripAutoRetryBreaker(listenerCode, "[orders] ${error.localizedMessage}")
                        CloudSyncTelemetryStore.markListenerError(
                            "[orders] ${error.localizedMessage ?: error.message ?: "Orders listener error"}",
                            listenerCode
                        )
                        val shouldFlipUnhealthy = !CloudSyncTelemetryStore.isTransientFirestoreError(listenerCode, error.localizedMessage) ||
                            CloudSyncTelemetryStore.snapshot.value.lastListenerError != null
                        updateSyncState(
                            reason = "ORDERS_LISTENER_ERROR",
                            pingHealthy = if (shouldFlipUnhealthy) false else isPingHealthy,
                            reconnecting = false,
                            error = if (shouldFlipUnhealthy) error.localizedMessage else null
                        )
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        val synced = mutableListOf<Pair<com.example.data.model.OrderEntity, List<com.example.data.model.OrderItemEntity>>>()
                        val remoteInbound = mutableListOf<com.example.data.model.OrderEntity>()
                        for (change in snapshots.documentChanges) {
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                val doc = change.document
                                val isRemoteAddedOrder = !isInitialOrdersSnapshot &&
                                    change.type == DocumentChange.Type.ADDED &&
                                    !doc.metadata.hasPendingWrites()
                                FirestoreLiveSnapshotRepository.parseOrderDocument(doc)?.let { pair ->
                                    synced.add(pair)
                                    if (isRemoteAddedOrder) {
                                        remoteInbound.add(pair.first)
                                    }
                                }
                            }
                        }
                        isInitialOrdersSnapshot = false

                        if (synced.isNotEmpty() || remoteInbound.isNotEmpty()) {
                            val delta = FirestoreLiveSnapshotRepository.OrderSnapshotDelta(
                                syncedOrders = synced,
                                remoteInboundOrders = remoteInbound,
                                isFromCache = snapshots.metadata.isFromCache,
                                syncedAtMs = System.currentTimeMillis()
                            )
                            serviceScope.launch {
                                applyOrdersDeltaToRoom(delta)
                            }
                        }
                        if (!snapshots.metadata.isFromCache) {
                            ordersListenerError = null
                            isPingHealthy = true
                            val initialLatency = (System.currentTimeMillis() - lastBindStartedAtMs).coerceIn(15L, 2500L)
                            if (LiveSyncStatusRegistry.SyncStatusStateFlow.value.lastPingLatencyMs == 0L) {
                                LiveSyncStatusRegistry.updateState { it.copy(lastPingLatencyMs = initialLatency) }
                            }
                            CloudSyncTelemetryStore.markServerRead(true)
                            updateSyncState(reason = "ORDERS_SNAPSHOT", pingHealthy = true, reconnecting = false)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed attaching orders SnapshotListener: ${e.message}")
            }
        }

        // 3. Live Retailers SnapshotListener (`shops` collection)
        if (isAdminScope || cleanRoute.isNotBlank()) {
            try {
                val shopsQuery = if (isAdminScope) {
                    db.collection("shops").limit(com.example.data.firestore.FirestoreQueryBounds.ADMIN_SHOPS_LIMIT)
                } else {
                    db.collection("shops")
                        .whereEqualTo("route", cleanRoute)
                        .limit(com.example.data.firestore.FirestoreQueryBounds.STAFF_SHOPS_LIMIT)
                }
                retailersListenerReg = shopsQuery.addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        val listenerCode = extractFirestoreErrorCode(error) ?: "UNKNOWN"
                        Log.e("VJ_SYNC", "SnapshotListener[shops] failed code=$listenerCode (admin=$isAdminScope, staff=$cleanStaffId, route=$cleanRoute): ${error.localizedMessage ?: error.message}")
                        retailersListenerError = listenerCode
                        lastListenerErrorCode = listenerCode
                        lastFailedCollection = "shops"
                        CloudSyncTelemetryStore.tripAutoRetryBreaker(listenerCode, "[shops] ${error.localizedMessage}")
                        CloudSyncTelemetryStore.markListenerError(
                            "[shops] ${error.localizedMessage ?: error.message ?: "Shops listener error"}",
                            listenerCode
                        )
                        val shouldFlipUnhealthy = !CloudSyncTelemetryStore.isTransientFirestoreError(listenerCode, error.localizedMessage) ||
                            CloudSyncTelemetryStore.snapshot.value.lastListenerError != null
                        updateSyncState(
                            reason = "RETAILERS_LISTENER_ERROR",
                            pingHealthy = if (shouldFlipUnhealthy) false else isPingHealthy,
                            reconnecting = false,
                            error = if (shouldFlipUnhealthy) error.localizedMessage else null
                        )
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        val upserts = mutableListOf<ShopEntity>()
                        val removals = mutableListOf<String>()
                        for (change in snapshots.documentChanges) {
                            val doc = change.document
                            val shopId = doc.getString("shopId") ?: doc.id
                            if (change.type == DocumentChange.Type.REMOVED) {
                                removals.add(shopId)
                            } else if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                parseRetailerDocument(doc)?.let { upserts.add(it) }
                            }
                        }
                        if (upserts.isNotEmpty() || removals.isNotEmpty()) {
                            serviceScope.launch {
                                for (shop in upserts) {
                                    runCatching {
                                        val existing = repository.getShopById(shop.id)
                                        if (existing == null || existing != shop) {
                                            repository.upsertStreamedShop(shop)
                                        }
                                    }
                                }
                                for (removedId in removals) {
                                    runCatching { repository.deleteStreamedShop(removedId) }
                                }
                            }
                        }
                        if (!snapshots.metadata.isFromCache) {
                            retailersListenerError = null
                            isPingHealthy = true
                            val initialLatency = (System.currentTimeMillis() - lastBindStartedAtMs).coerceIn(15L, 2500L)
                            if (LiveSyncStatusRegistry.SyncStatusStateFlow.value.lastPingLatencyMs == 0L) {
                                LiveSyncStatusRegistry.updateState { it.copy(lastPingLatencyMs = initialLatency) }
                            }
                            CloudSyncTelemetryStore.markServerRead(true)
                            updateSyncState(reason = "RETAILERS_SNAPSHOT", pingHealthy = true, reconnecting = false)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed attaching retailers(shops) SnapshotListener: ${e.message}")
            }
        }

        updateSyncState(reason = reason, pingHealthy = isPingHealthy, reconnecting = false)
        if (LiveSyncStatusRegistry.SyncStatusStateFlow.value.lastPingLatencyMs == 0L && networkMonitor.isOnline.value) {
            serviceScope.launch { runHeartbeatCycle() }
        }
    }

    private suspend fun applyProductsDeltaToRoom(delta: FirestoreLiveSnapshotRepository.ProductSnapshotDelta) {
        val snapRepo = FirestoreLiveSnapshotRepository(
            db = getSafeFirestore() ?: return,
            localRepository = repository
        )
        snapRepo.syncProductsDeltaToRoom(
            delta = delta,
            inFlightProductIds = LiveSyncStatusRegistry.inFlightProductIds.toSet(),
            onProductApplied = { updatedProd ->
                LiveSyncStatusRegistry.emitProductSignal(
                    LiveProductSyncSignal(
                        productId = updatedProd.id,
                        productName = updatedProd.name,
                        sellingPrice = updatedProd.sellingPrice,
                        mrp = updatedProd.mrp,
                        purchaseCost = updatedProd.purchaseCost,
                        stockQty = updatedProd.stockQty,
                        updatedAt = updatedProd.updatedAt
                    )
                )
            },
            onVariantsApplied = { pId, parsedVariants ->
                LiveSyncStatusRegistry.emitVariantSignal(pId, parsedVariants)
            },
            onProductDeleted = { removedId ->
                LiveSyncStatusRegistry.emitProductSignal(
                    LiveProductSyncSignal(
                        productId = removedId,
                        productName = removedId,
                        sellingPrice = 0.0,
                        mrp = 0.0,
                        purchaseCost = 0.0,
                        stockQty = 0,
                        updatedAt = System.currentTimeMillis(),
                        deleted = true
                    )
                )
            }
        )
    }

    private suspend fun applyOrdersDeltaToRoom(delta: FirestoreLiveSnapshotRepository.OrderSnapshotDelta) {
        val snapRepo = FirestoreLiveSnapshotRepository(
            db = getSafeFirestore() ?: return,
            localRepository = repository
        )
        snapRepo.syncOrdersDeltaToRoom(delta = delta)
        for (inboundOrder in delta.remoteInboundOrders) {
            if (inboundOrder.id !in LiveSyncStatusRegistry.locallySubmittedOrderIds) {
                LiveSyncStatusRegistry.emitInboundRemoteOrder(inboundOrder)
            }
        }
    }

    @Synchronized
    private fun stopAllListeners() {
        productsListenerReg?.remove()
        productsListenerReg = null
        ordersListenerReg?.remove()
        ordersListenerReg = null
        retailersListenerReg?.remove()
        retailersListenerReg = null
    }

    private fun parseRetailerDocument(doc: DocumentSnapshot): ShopEntity? {
        return try {
            val shopId = doc.getString("shopId") ?: doc.id
            val name = doc.getString("name") ?: ""
            if (name.isBlank()) return null
            val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                ?: (doc.get("createdAtLong") as? Number)?.toLong()
                ?: System.currentTimeMillis()
            ShopEntity(
                id = shopId,
                name = name,
                ownerName = doc.getString("ownerName") ?: "",
                phone = doc.getString("phone") ?: "",
                address = doc.getString("address") ?: "",
                route = doc.getString("route") ?: "",
                status = doc.getString("status") ?: "ACTIVE",
                registeredByStaffId = doc.getString("registeredByStaffId") ?: "SYSTEM",
                registeredByStaffName = doc.getString("registeredByStaffName") ?: "System",
                createdAt = createdAt
            )
        } catch (e: Exception) {
            Log.w(TAG, "Error parsing shop doc ${doc.id}: ${e.message}")
            null
        }
    }

    private fun updateSyncState(
        reason: String,
        pingHealthy: Boolean,
        reconnecting: Boolean,
        error: String? = null
    ) {
        val online = if (::networkMonitor.isInitialized) networkMonitor.isOnline.value else true
        val transport = if (::networkMonitor.isInitialized) networkMonitor.transportLabel.value else "Online"
        val firebaseConfigured = isFirebaseConfigured() &&
            !com.example.data.firestore.isPlaceholderGoogleServices(applicationContext)
        val verifiedAuth = hasVerifiedAuth()
        val hasCore = areAllCoreListenersBound()
        val resolvedStatus = LiveSyncStatusRegistry.resolveStatus(
            isNetworkOnline = online,
            pendingOutboxCount = pendingOutboxCount,
            isPingHealthy = if (firebaseConfigured && verifiedAuth) pingHealthy else false,
            isReconnecting = reconnecting,
            hasActiveListeners = if (firebaseConfigured && verifiedAuth) hasCore else false
        )

        val prodActive = productsListenerReg != null
        val ordersActive = ordersListenerReg != null
        val retailersActive = retailersListenerReg != null
        val prodErr = productsListenerError
        val ordErr = ordersListenerError
        val retErr = retailersListenerError
        val activeErrCode = lastListenerErrorCode
        val activeFailedCol = lastFailedCollection
        val activeHaltCode = if (CloudSyncTelemetryStore.isAutoRetryHalted()) {
            CloudSyncTelemetryStore.autoRetryHaltCode() ?: "HALTED"
        } else {
            null
        }
        val hasServerSnap = CloudSyncTelemetryStore.hasServerConfirmedSnapshot.value
        val prev = LiveSyncStatusRegistry.SyncStatusStateFlow.value
        val hasMaterialChange = prev.status != resolvedStatus ||
            prev.pendingOutboxCount != pendingOutboxCount ||
            !prev.isForegroundServiceRunning ||
            prev.isNetworkOnline != online ||
            prev.networkTransport != transport ||
            prev.isFirebaseConfigured != firebaseConfigured ||
            prev.isFirebaseAuthenticated != verifiedAuth ||
            prev.productsListenerActive != prodActive ||
            prev.ordersListenerActive != ordersActive ||
            prev.retailersListenerActive != retailersActive ||
            prev.productsListenerError != prodErr ||
            prev.ordersListenerError != ordErr ||
            prev.retailersListenerError != retErr ||
            prev.lastErrorCode != activeErrCode ||
            prev.lastFailedCollection != activeFailedCol ||
            prev.hasServerConfirmedSnapshot != hasServerSnap ||
            prev.autoRetryHaltCode != activeHaltCode ||
            prev.lastError != error

        if (stopRequestedExplicitly || isServiceDestroyed) return
        if (!hasMaterialChange) return

        LiveSyncStatusRegistry.updateState { current ->
            current.copy(
                status = resolvedStatus,
                pendingOutboxCount = pendingOutboxCount,
                isForegroundServiceRunning = true,
                isNetworkOnline = online,
                networkTransport = transport,
                isFirebaseConfigured = firebaseConfigured,
                isFirebaseAuthenticated = verifiedAuth,
                productsListenerActive = prodActive,
                ordersListenerActive = ordersActive,
                retailersListenerActive = retailersActive,
                productsListenerError = prodErr,
                ordersListenerError = ordErr,
                retailersListenerError = retErr,
                lastSyncTriggerReason = reason,
                lastError = error,
                lastErrorCode = activeErrCode,
                lastFailedCollection = activeFailedCol,
                hasServerConfirmedSnapshot = hasServerSnap,
                autoRetryHaltCode = activeHaltCode
            )
        }
        refreshForegroundNotification()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "VJ Agency Live Sync",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps stock, orders, and cash synchronized in real time"
                    setShowBadge(false)
                    enableLights(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun promoteToForeground(pendingCount: Int, status: LiveSyncHealthStatus) {
        val notification = buildNotification(pendingCount, status)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            com.example.util.CrashReporter.recordNonFatal(
                throwable = t,
                role = "FGS",
                collection = "foreground_service",
                operation = "startForeground",
                errorCode = t.javaClass.simpleName
            )
            Log.w(TAG, "startForeground failed: ${t.message}")
        }
    }

    private fun refreshForegroundNotification() {
        runCatching {
            val state = LiveSyncStatusRegistry.SyncStatusStateFlow.value
            if (state.status == lastNotifiedStatus && state.pendingOutboxCount == lastNotifiedPendingCount) {
                return
            }
            lastNotifiedStatus = state.status
            lastNotifiedPendingCount = state.pendingOutboxCount
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildNotification(state.pendingOutboxCount, state.status))
        }
    }

    private fun buildNotification(pendingCount: Int, status: LiveSyncHealthStatus): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            101,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusDetail = when {
            pendingCount > 0 && status == LiveSyncHealthStatus.OFFLINE_QUEUE ->
                "Offline Queue ($pendingCount pending) • Local Room safe"
            status == LiveSyncHealthStatus.RECONNECTING ->
                "Reconnecting cloud stream • Outbox ready"
            else ->
                "24/7 real-time stock, orders & cash sync"
        }

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_live_sync_notification)
            .setContentTitle(NOTIFICATION_TITLE)
            .setContentText(statusDetail)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "LiveSyncFgService"
        const val NOTIFICATION_CHANNEL_ID = "vj_live_sync_channel"
        const val NOTIFICATION_ID = 4207
        const val NOTIFICATION_TITLE = "VJ Agency · Live Sync Active"
        const val HEARTBEAT_INTERVAL_MS = 15_000L
        const val PING_TIMEOUT_MS = 4_000L
        private const val HEARTBEAT_TELEMETRY_THROTTLE_MS = 60_000L
        private const val RETRY_STATUS_DEBOUNCE_MS = 15_000L

        const val ACTION_START_LIVE_SYNC = "com.example.action.START_LIVE_SYNC_FGS"
        const val ACTION_FORCE_RECONNECT_AND_FLUSH = "com.example.action.FORCE_RECONNECT_LIVE_SYNC_FGS"
        const val ACTION_STOP_LIVE_SYNC = "com.example.action.STOP_LIVE_SYNC_FGS"
        const val EXTRA_REASON = "extra_live_sync_reason"

        fun start(context: Context, reason: String = "APP_START") {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LiveSyncForegroundService::class.java).apply {
                action = ACTION_START_LIVE_SYNC
                putExtra(EXTRA_REASON, reason)
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to start LiveSyncForegroundService ($reason): ${t.message}")
                LiveSyncRestartWorker.enqueueNow(appCtx, reason)
            }
        }

        fun triggerForceReconnectAndFlush(context: Context, reason: String = "MANUAL_RECONNECT") {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LiveSyncForegroundService::class.java).apply {
                action = ACTION_FORCE_RECONNECT_AND_FLUSH
                putExtra(EXTRA_REASON, reason)
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to signal LiveSyncForegroundService ($reason): ${t.message}")
                BackgroundOutboxSyncWorker.enqueueConnectedFlush(appCtx)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LiveSyncForegroundService::class.java).apply {
                action = ACTION_STOP_LIVE_SYNC
            }
            runCatching { appCtx.stopService(intent) }
        }

        fun scheduleImmediateSelfRestart(context: Context, reason: String) {
            val appCtx = context.applicationContext
            val restartIntent = Intent(appCtx, LiveSyncForegroundService::class.java).apply {
                action = ACTION_START_LIVE_SYNC
                putExtra(EXTRA_REASON, reason)
            }
            runCatching {
                val flags = PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PendingIntent.getForegroundService(appCtx, 9001, restartIntent, flags)
                } else {
                    PendingIntent.getService(appCtx, 9001, restartIntent, flags)
                }
                val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                val triggerAt = SystemClock.elapsedRealtime() + 1_500L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    alarmManager?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }.onFailure { err ->
                Log.w(TAG, "AlarmManager restart scheduling warning: ${err.message}")
            }
            LiveSyncRestartWorker.enqueueNow(appCtx, reason)
        }
    }
}

/**
 * WorkManager recovery worker paired with [LiveSyncForegroundService] and [BootCompletedReceiver]
 * so background outbox flushing and service revival succeed even under Android Doze or FGS limits.
 */
class LiveSyncRestartWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        OutboxReplayProcessor.flushPendingOutbox(applicationContext)
        runCatching {
            val intent = Intent(applicationContext, LiveSyncForegroundService::class.java).apply {
                action = LiveSyncForegroundService.ACTION_START_LIVE_SYNC
                putExtra(LiveSyncForegroundService.EXTRA_REASON, "WORKMANAGER_RESTART")
            }
            ContextCompat.startForegroundService(applicationContext, intent)
        }.onFailure { err ->
            Log.w(TAG, "WorkManager FGS restart deferred: ${err.message}")
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "LiveSyncRestartWorker"
        const val UNIQUE_RESTART_WORK_NAME = "vj_live_sync_restart_worker"

        fun enqueueNow(context: Context, reason: String = "RECOVERY") {
            runCatching {
                val request = OneTimeWorkRequestBuilder<LiveSyncRestartWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                    .addTag("live_sync_restart_$reason")
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        UNIQUE_RESTART_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        request
                    )
            }.onFailure { err ->
                Log.w(TAG, "Unable to enqueue LiveSyncRestartWorker: ${err.message}")
            }
        }
    }
}
