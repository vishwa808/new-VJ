package com.example.data.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.drive.GoogleDriveApiClient
import com.example.data.drive.GoogleDriveBackupRepository
import com.example.data.firestore.FirestoreSyncManager
import com.example.data.sheets.GoogleSheetsApiClient
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Granular verification outcome reported by the background heartbeat for each cloud service.
 */
enum class CloudServiceProbeStatus(val label: String) {
    ONLINE("Online"),
    DEGRADED("Degraded"),
    OFFLINE("Offline"),
    STANDBY("Standby"),
    UNCONFIGURED("Setup")
}

/**
 * Result of verifying a single cloud backend during a heartbeat cycle.
 */
data class CloudServiceProbeResult(
    val serviceName: String,
    val status: CloudServiceProbeStatus,
    val latencyMs: Long? = null,
    val detail: String = "",
    val checkedAtMs: Long = 0L
) {
    val isHealthy: Boolean get() = status == CloudServiceProbeStatus.ONLINE
}

/**
 * Live observable telemetry snapshot emitted by [CloudHeartbeatService] and [CloudHeartbeatPeriodicWorker].
 */
data class CloudHeartbeatSnapshot(
    val isServiceRunning: Boolean = false,
    val isProbingNow: Boolean = false,
    val beatCount: Long = 0L,
    val intervalSeconds: Int = 45,
    val lastBeatAtMs: Long = 0L,
    val lastTriggerReason: String = "STANDBY",
    val networkOnline: Boolean = true,
    val firebase: CloudServiceProbeResult = CloudServiceProbeResult(
        serviceName = "Firebase",
        status = CloudServiceProbeStatus.STANDBY,
        detail = "Awaiting first heartbeat"
    ),
    val googleSheets: CloudServiceProbeResult = CloudServiceProbeResult(
        serviceName = "Google Sheets",
        status = CloudServiceProbeStatus.UNCONFIGURED,
        detail = "Awaiting first heartbeat"
    ),
    val googleDrive: CloudServiceProbeResult = CloudServiceProbeResult(
        serviceName = "Google Drive",
        status = CloudServiceProbeStatus.UNCONFIGURED,
        detail = "Awaiting first heartbeat"
    )
) {
    val healthyServiceCount: Int
        get() = listOf(firebase, googleSheets, googleDrive).count { it.isHealthy }

    val configuredServiceCount: Int
        get() = listOf(firebase, googleSheets, googleDrive).count {
            it.status != CloudServiceProbeStatus.UNCONFIGURED
        }
}

/**
 * Process-wide reactive registry updated by [CloudHeartbeatService] and [CloudHeartbeatPeriodicWorker]
 * and observed by ViewModels and Compose UI status indicators.
 */
object CloudHeartbeatRegistry {
    private val _snapshot = MutableStateFlow(CloudHeartbeatSnapshot())
    val snapshot: StateFlow<CloudHeartbeatSnapshot> = _snapshot.asStateFlow()

    fun setServiceRunning(running: Boolean, intervalSeconds: Int = 45) {
        _snapshot.update { current ->
            current.copy(
                isServiceRunning = running,
                intervalSeconds = intervalSeconds
            )
        }
    }

    fun setProbingNow(probing: Boolean, reason: String? = null) {
        _snapshot.update { current ->
            current.copy(
                isProbingNow = probing,
                lastTriggerReason = reason ?: current.lastTriggerReason
            )
        }
    }

    fun publishBeatResult(
        networkOnline: Boolean,
        triggerReason: String,
        firebase: CloudServiceProbeResult,
        googleSheets: CloudServiceProbeResult,
        googleDrive: CloudServiceProbeResult,
        completedAtMs: Long = System.currentTimeMillis()
    ): CloudHeartbeatSnapshot {
        var updatedSnapshot = _snapshot.value
        _snapshot.update { current ->
            val next = current.copy(
                isProbingNow = false,
                beatCount = current.beatCount + 1L,
                lastBeatAtMs = completedAtMs,
                lastTriggerReason = triggerReason,
                networkOnline = networkOnline,
                firebase = firebase,
                googleSheets = googleSheets,
                googleDrive = googleDrive
            )
            updatedSnapshot = next
            next
        }
        return updatedSnapshot
    }

    internal fun resetForTest() {
        _snapshot.value = CloudHeartbeatSnapshot()
    }
}

/**
 * Concurrent health-check prober for Firebase Firestore, Google Sheets, and Google Drive.
 * Injectable lambdas allow deterministic JVM/Robolectric unit testing while defaulting
 * to live authenticated network probes on real devices.
 */
class CloudHeartbeatProber(
    private val context: Context,
    private val isNetworkAvailableProvider: () -> Boolean = { checkNetworkOnline(context) },
    private var currentTriggerReason: String = "PERIODIC_HEARTBEAT",
    private val firebaseProbe: suspend () -> CloudServiceProbeResult = { defaultFirebaseProbe(context, currentTriggerReason) },
    private val workspaceTokenProvider: (suspend (Boolean) -> String?)? = null,
    private val sheetsTokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        workspaceTokenProvider?.invoke(forceRefresh)
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentSheetsToken(
                context = context,
                forceRefresh = forceRefresh || GoogleSheetsOAuthHelper.isTokenExpiringSoon()
            )
    },
    private val driveTokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        workspaceTokenProvider?.invoke(forceRefresh)
            ?: GoogleSheetsOAuthHelper.tryGetCachedOrSilentDriveToken(
                context = context,
                forceRefresh = forceRefresh || GoogleSheetsOAuthHelper.isDriveTokenExpiringSoon()
            )
    },
    private val sheetsProbe: suspend (String?) -> CloudServiceProbeResult = { token ->
        defaultGoogleSheetsProbe(context, token)
    },
    private val driveProbe: suspend (String?) -> CloudServiceProbeResult = { token ->
        defaultGoogleDriveProbe(context, token)
    }
) {

    suspend fun runHeartbeat(
        triggerReason: String = "PERIODIC_HEARTBEAT",
        forceTokenRefresh: Boolean = false
    ): CloudHeartbeatSnapshot = withContext(Dispatchers.IO) {
        currentTriggerReason = triggerReason
        CloudHeartbeatRegistry.setProbingNow(probing = true, reason = triggerReason)
        val now = System.currentTimeMillis()
        try {
            val networkOnline = runCatching { isNetworkAvailableProvider() }.getOrDefault(false)
            if (!networkOnline) {
                return@withContext CloudHeartbeatRegistry.publishBeatResult(
                    networkOnline = false,
                    triggerReason = triggerReason,
                    firebase = CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.OFFLINE,
                        detail = "Device offline • Local cache active",
                        checkedAtMs = now
                    ),
                    googleSheets = CloudServiceProbeResult(
                        serviceName = "Google Sheets",
                        status = CloudServiceProbeStatus.OFFLINE,
                        detail = "Waiting for internet connection",
                        checkedAtMs = now
                    ),
                    googleDrive = CloudServiceProbeResult(
                        serviceName = "Google Drive",
                        status = CloudServiceProbeStatus.OFFLINE,
                        detail = "Waiting for internet connection",
                        checkedAtMs = now
                    ),
                    completedAtMs = now
                )
            }

            // Probe Firebase and refresh silent Workspace token concurrently, then verify Sheets + Drive concurrently
            val (firebaseResult, sheetsResult, driveResult) = coroutineScope {
                val firebaseDeferred = async {
                    try {
                        firebaseProbe()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        CloudServiceProbeResult(
                            serviceName = "Firebase",
                            status = CloudServiceProbeStatus.OFFLINE,
                            detail = e.localizedMessage?.take(70) ?: "Firebase probe failed",
                            checkedAtMs = System.currentTimeMillis()
                        )
                    }
                }

                val sheetsTokenDeferred = async {
                    runCatching { sheetsTokenProvider(forceTokenRefresh) }.getOrNull()
                }
                val driveTokenDeferred = async {
                    runCatching { driveTokenProvider(forceTokenRefresh) }.getOrNull()
                }

                val sheetsToken = sheetsTokenDeferred.await()
                val driveToken = driveTokenDeferred.await()

                val sheetsDeferred = async {
                    try {
                        sheetsProbe(sheetsToken)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        CloudServiceProbeResult(
                            serviceName = "Google Sheets",
                            status = CloudServiceProbeStatus.OFFLINE,
                            detail = e.localizedMessage?.take(70) ?: "Sheets probe failed",
                            checkedAtMs = System.currentTimeMillis()
                        )
                    }
                }

                val driveDeferred = async {
                    try {
                        driveProbe(driveToken)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        CloudServiceProbeResult(
                            serviceName = "Google Drive",
                            status = CloudServiceProbeStatus.OFFLINE,
                            detail = e.localizedMessage?.take(70) ?: "Drive probe failed",
                            checkedAtMs = System.currentTimeMillis()
                        )
                    }
                }

                Triple(
                    firebaseDeferred.await(),
                    sheetsDeferred.await(),
                    driveDeferred.await()
                )
            }

            CloudHeartbeatRegistry.publishBeatResult(
                networkOnline = true,
                triggerReason = triggerReason,
                firebase = firebaseResult,
                googleSheets = sheetsResult,
                googleDrive = driveResult,
                completedAtMs = System.currentTimeMillis()
            )
        } catch (ce: CancellationException) {
            CloudHeartbeatRegistry.setProbingNow(probing = false)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Heartbeat execution failed: ${e.message}")
            CloudHeartbeatRegistry.setProbingNow(probing = false)
            CloudHeartbeatRegistry.snapshot.value
        }
    }

    companion object {
        private const val TAG = "CloudHeartbeatProber"

        internal fun checkNetworkOnline(context: Context): Boolean {
            return runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }.getOrDefault(false)
        }

        private suspend fun defaultFirebaseProbe(
            context: Context,
            triggerReason: String = "PERIODIC_HEARTBEAT"
        ): CloudServiceProbeResult {
            val now = System.currentTimeMillis()
            val firebaseConfigured = runCatching {
                com.google.firebase.FirebaseApp.getApps(context.applicationContext).isNotEmpty()
            }.getOrDefault(false)
            if (!firebaseConfigured) {
                return CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.UNCONFIGURED,
                    detail = "Firebase not initialized (local Room active)",
                    checkedAtMs = now
                )
            }
            if (com.example.data.firestore.isPlaceholderGoogleServices(context.applicationContext)) {
                return CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.UNCONFIGURED,
                    detail = "Placeholder google-services detected (${com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID})",
                    checkedAtMs = now
                )
            }
            if (!com.example.data.firestore.hasVerifiedSignedInUser(context.applicationContext)) {
                return CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.STANDBY,
                    detail = "Google Sign-In required for Cloud Firestore sync",
                    checkedAtMs = now
                )
            }

            // Passive mode for periodic heartbeats or when rate-limited / breaker-halted:
            // ZERO Source.SERVER reads and ZERO sync_probes writes!
            if (!SyncProbeRateLimiter.shouldAllowActiveProbe(triggerReason, now)) {
                val telemetry = CloudSyncTelemetryStore.snapshot.value
                val liveState = LiveSyncStatusRegistry.SyncStatusStateFlow.value
                val haltCode = CloudSyncTelemetryStore.autoRetryHaltCode(now)
                val latency = liveState.lastPingLatencyMs.takeIf { it > 0L }
                    ?: telemetry.lastPingLatencyMs.takeIf { it > 0L }
                return when {
                    haltCode != null -> CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.DEGRADED,
                        latencyMs = latency,
                        detail = "Paused ($haltCode) — tap Sync Now to retry",
                        checkedAtMs = now
                    )
                    telemetry.lastListenerError != null -> CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.DEGRADED,
                        latencyMs = latency,
                        detail = listOfNotNull(telemetry.lastListenerErrorCode, telemetry.lastListenerError)
                            .joinToString(": ").take(90),
                        checkedAtMs = now
                    )
                    telemetry.hasServerConfirmedSnapshot || liveState.status == LiveSyncHealthStatus.LIVE_SYNCED -> CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.ONLINE,
                        latencyMs = latency,
                        detail = "Cloud Firestore (default) passive listener stream active",
                        checkedAtMs = now
                    )
                    else -> CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.STANDBY,
                        latencyMs = latency,
                        detail = "Awaiting listener server snapshot",
                        checkedAtMs = now
                    )
                }
            }

            val syncManager = FirestoreSyncManager(context.applicationContext)
            val networkReady = syncManager.ensureNetworkEnabled()
            val start = System.currentTimeMillis()
            val probe = syncManager.runServerReadWriteProbe(triggerReason = triggerReason)
            val latencyMs = probe.latencyMs.coerceAtLeast(1L)

            return when {
                probe.isFullyVerified -> CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.ONLINE,
                    latencyMs = latencyMs,
                    detail = "Cloud Firestore (default) read & write verified (${latencyMs}ms)",
                    checkedAtMs = System.currentTimeMillis()
                )
                probe.readOk && !probe.writeOk -> CloudServiceProbeResult(
                    serviceName = "Firebase",
                    status = CloudServiceProbeStatus.DEGRADED,
                    latencyMs = latencyMs,
                    detail = listOfNotNull(
                        probe.errorCode,
                        probe.errorMessage ?: "Server read OK, probe write denied/cached"
                    ).joinToString(": ").take(90),
                    checkedAtMs = System.currentTimeMillis()
                )
                else -> {
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(latencyMs)
                    val detailMsg = listOfNotNull(
                        probe.errorCode,
                        probe.errorMessage ?: if (networkReady) "Firestore server probe failed" else "Network channel unavailable"
                    ).joinToString(": ").take(90)
                    CloudServiceProbeResult(
                        serviceName = "Firebase",
                        status = CloudServiceProbeStatus.DEGRADED,
                        latencyMs = elapsed,
                        detail = detailMsg,
                        checkedAtMs = System.currentTimeMillis()
                    )
                }
            }
        }

        internal suspend fun defaultGoogleSheetsProbe(
            context: Context,
            accessToken: String?
        ): CloudServiceProbeResult {
            val now = System.currentTimeMillis()
            val sheetsRepo = GoogleSheetsSyncRepository(context.applicationContext)
            val webhookUrl = sheetsRepo.getSheetWebhookUrl().trim()
            val workbook = sheetsRepo.getSavedWorkbook()

            // Direct Sheets REST API v4 metadata-only verification if an actual spreadsheet ID & OAuth token exist
            val hasDirectWorkbook = workbook != null &&
                workbook.spreadsheetId.isNotBlank() &&
                workbook.spreadsheetId != com.example.data.sheets.GoogleSheetsPreferences.WEBHOOK_VIRTUAL_SPREADSHEET_ID

            if (hasDirectWorkbook && !accessToken.isNullOrBlank()) {
                val start = System.currentTimeMillis()
                val apiClient = GoogleSheetsApiClient()
                val pingResult = apiClient.verifySpreadsheetReachable(accessToken, workbook.spreadsheetId)
                val latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)

                return pingResult.fold(
                    onSuccess = { title ->
                        CloudServiceProbeResult(
                            serviceName = "Google Sheets",
                            status = CloudServiceProbeStatus.ONLINE,
                            latencyMs = latencyMs,
                            detail = "'$title' reachable (${latencyMs}ms)",
                            checkedAtMs = System.currentTimeMillis()
                        )
                    },
                    onFailure = { err ->
                        CloudServiceProbeResult(
                            serviceName = "Google Sheets",
                            status = CloudServiceProbeStatus.DEGRADED,
                            latencyMs = latencyMs,
                            detail = err.localizedMessage?.take(90) ?: "Sheets verification failed",
                            checkedAtMs = System.currentTimeMillis()
                        )
                    }
                )
            }

            if (webhookUrl.isNotBlank() && !webhookUrl.equals(com.example.data.sheets.GoogleSheetsConfig.UNSET_VALUE, ignoreCase = true)) {
                // Do not POST test orders or claim ONLINE without a safe read-only verification endpoint.
                return CloudServiceProbeResult(
                    serviceName = "Google Sheets",
                    status = CloudServiceProbeStatus.STANDBY,
                    latencyMs = null,
                    detail = "Webhook configured — use Test & Sync to verify (no data posted automatically)",
                    checkedAtMs = now
                )
            }

            if (workbook == null) {
                return CloudServiceProbeResult(
                    serviceName = "Google Sheets",
                    status = CloudServiceProbeStatus.UNCONFIGURED,
                    detail = "Optional: Set Apps Script Webhook URL in Admin",
                    checkedAtMs = now
                )
            }

            return CloudServiceProbeResult(
                serviceName = "Google Sheets",
                status = CloudServiceProbeStatus.STANDBY,
                detail = "Sheets OAuth reconnect or Webhook verification required",
                checkedAtMs = now
            )
        }

        private suspend fun defaultGoogleDriveProbe(
            context: Context,
            accessToken: String?
        ): CloudServiceProbeResult {
            val now = System.currentTimeMillis()
            val driveRepo = GoogleDriveBackupRepository(context.applicationContext)
            val folder = driveRepo.getSavedFolder()
                ?: return CloudServiceProbeResult(
                    serviceName = "Google Drive",
                    status = CloudServiceProbeStatus.UNCONFIGURED,
                    detail = "Link Drive folder for cloud auto-backups",
                    checkedAtMs = now
                )

            if (accessToken.isNullOrBlank()) {
                return CloudServiceProbeResult(
                    serviceName = "Google Drive",
                    status = CloudServiceProbeStatus.STANDBY,
                    detail = "Workspace OAuth refresh needed for '${folder.folderName}'",
                    checkedAtMs = now
                )
            }

            val start = System.currentTimeMillis()
            val apiClient = GoogleDriveApiClient()
            val accountRes = apiClient.getDriveAccountInfo(accessToken)
            val latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)

            return accountRes.fold(
                onSuccess = { info ->
                    val label = info.emailAddress.ifBlank { folder.folderName }
                    CloudServiceProbeResult(
                        serviceName = "Google Drive",
                        status = CloudServiceProbeStatus.ONLINE,
                        latencyMs = latencyMs,
                        detail = "Drive active ($label • ${latencyMs}ms)",
                        checkedAtMs = System.currentTimeMillis()
                    )
                },
                onFailure = { err ->
                    CloudServiceProbeResult(
                        serviceName = "Google Drive",
                        status = CloudServiceProbeStatus.DEGRADED,
                        latencyMs = latencyMs,
                        detail = err.localizedMessage?.take(70) ?: "Drive verification failed",
                        checkedAtMs = System.currentTimeMillis()
                    )
                }
            )
        }
    }
}
