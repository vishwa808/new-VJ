package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.firestore.CloudDiagnosticState
import com.example.data.firestore.CloudSyncHealthSnapshot
import com.example.data.service.CloudHeartbeatSnapshot
import com.example.data.service.CloudServiceProbeStatus
import com.example.data.service.LiveSyncHealthStatus
import com.example.data.service.LiveSyncTelemetryState
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseClusterStatusUiState
import com.example.ui.DatabaseConnectionHealth
import com.example.ui.DualPrimaryOverallState
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightAlertAmberBg
import com.example.ui.theme.LightCrimsonErrorBg
import com.example.ui.theme.LightSoftSage
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.ui.theme.agencyColors
import com.example.util.BatteryOptimizationHelper

/**
 * Status states rendered inside the subtle application header redundancy badges.
 */
enum class HeaderNodeStatus(val label: String) {
    ONLINE("Online"),
    ADMIN_SYNCED("Admin-Synced"),
    OFFLINE("Offline"),
    SYNCING("Syncing"),
    SETUP("Setup")
}

/**
 * Distinct Google Drive cloud backup status labels so UI tests and users can scan Drive state at a glance.
 */
enum class HeaderDriveStatus(val label: String) {
    DRIVE_OK("Drive OK"),
    ADMIN_SYNCED("Admin-Synced"),
    BACKING_UP("Backing Up"),
    RETRY("Drive Retry"),
    LINK_DRIVE("Link Drive")
}

/**
 * Resolved header sync status strip for Firestore Live, Google Sheets, and Google Drive.
 */
data class HeaderRedundancyStatuses(
    val firestore: HeaderNodeStatus = HeaderNodeStatus.ONLINE,
    val googleSheets: HeaderNodeStatus = HeaderNodeStatus.SETUP,
    val googleDrive: HeaderDriveStatus = HeaderDriveStatus.LINK_DRIVE
)

/**
 * Maps [DatabaseClusterStatusUiState] and outbox processing state into subtle
 * status badge states for Firestore, Google Sheets, and Google Drive.
 */
fun resolveHeaderRedundancyStatuses(
    clusterState: DatabaseClusterStatusUiState,
    isOutboxSyncing: Boolean = false
): HeaderRedundancyStatuses {
    val activeOutboxDrain = isOutboxSyncing ||
        (clusterState.overallState == DualPrimaryOverallState.SYNCING_RETRY_QUEUED && clusterState.pendingOutboxCount > 0)

    return HeaderRedundancyStatuses(
        firestore = mapNodeToHeaderStatus(clusterState.firestore, clusterState.isRefreshing, activeOutboxDrain),
        googleSheets = mapNodeToHeaderStatus(clusterState.googleSheets, isClusterRefreshing = false, isOutboxSyncing = activeOutboxDrain),
        googleDrive = mapDriveNodeToHeaderStatus(clusterState.googleDrive)
    )
}

private fun mapNodeToHeaderStatus(
    node: DatabaseConnectionHealth,
    isClusterRefreshing: Boolean,
    isOutboxSyncing: Boolean
): HeaderNodeStatus {
    return when (node.status) {
        ConnectionHealthStatus.UNCONFIGURED -> HeaderNodeStatus.SETUP
        ConnectionHealthStatus.OFFLINE,
        ConnectionHealthStatus.DEGRADED_FAILOVER -> HeaderNodeStatus.OFFLINE
        ConnectionHealthStatus.CONNECTING -> HeaderNodeStatus.SYNCING
        ConnectionHealthStatus.CONNECTED -> when {
            node.isAdminManagedBridge -> HeaderNodeStatus.ADMIN_SYNCED
            isClusterRefreshing || isOutboxSyncing -> HeaderNodeStatus.SYNCING
            else -> HeaderNodeStatus.ONLINE
        }
    }
}

private fun mapDriveNodeToHeaderStatus(node: DatabaseConnectionHealth): HeaderDriveStatus {
    return when (node.status) {
        ConnectionHealthStatus.CONNECTED ->
            if (node.isAdminManagedBridge) HeaderDriveStatus.ADMIN_SYNCED else HeaderDriveStatus.DRIVE_OK
        ConnectionHealthStatus.CONNECTING -> HeaderDriveStatus.BACKING_UP
        ConnectionHealthStatus.OFFLINE,
        ConnectionHealthStatus.DEGRADED_FAILOVER -> HeaderDriveStatus.RETRY
        ConnectionHealthStatus.UNCONFIGURED -> HeaderDriveStatus.LINK_DRIVE
    }
}

/**
 * Header status strip showing live badges for Firestore, Google Sheets, and Google Drive.
 */
@Composable
fun HeaderRedundancyStatusStrip(
    statuses: HeaderRedundancyStatuses,
    modifier: Modifier = Modifier,
    heartbeatSnapshot: CloudHeartbeatSnapshot? = null,
    onBadgeClick: (String) -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ForestGreen)
            .testTag("header_redundancy_strip")
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = PureWhite.copy(alpha = 0.14f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HeaderStatusBadge(
                name = "Firestore",
                statusLabel = statuses.firestore.label,
                paletteKind = statuses.firestore,
                onClick = { onBadgeClick("firestore") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("header_badge_firestore")
            )
            HeaderStatusBadge(
                name = "Google Sheets",
                statusLabel = statuses.googleSheets.label,
                paletteKind = statuses.googleSheets,
                onClick = { onBadgeClick("google_sheets") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("header_badge_google_sheets")
            )
            val drivePaletteKind = when (statuses.googleDrive) {
                HeaderDriveStatus.DRIVE_OK -> HeaderNodeStatus.ONLINE
                HeaderDriveStatus.ADMIN_SYNCED -> HeaderNodeStatus.ADMIN_SYNCED
                HeaderDriveStatus.BACKING_UP -> HeaderNodeStatus.SYNCING
                HeaderDriveStatus.RETRY -> HeaderNodeStatus.OFFLINE
                HeaderDriveStatus.LINK_DRIVE -> HeaderNodeStatus.SETUP
            }
            HeaderStatusBadge(
                name = "Drive",
                statusLabel = statuses.googleDrive.label,
                paletteKind = drivePaletteKind,
                onClick = { onBadgeClick("google_drive") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("header_badge_google_drive")
            )
        }

        if (heartbeatSnapshot != null) {
            HeaderHeartbeatStatusBar(
                snapshot = heartbeatSnapshot,
                onClick = { onBadgeClick("heartbeat") }
            )
        }
    }
}

@Composable
private fun HeaderHeartbeatStatusBar(
    snapshot: CloudHeartbeatSnapshot,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "heartbeat_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heartbeat_pulse_alpha"
    )

    val dotColor = when {
        snapshot.isProbingNow -> LightSoftSage
        !snapshot.networkOnline -> LightCrimsonErrorBg
        snapshot.isServiceRunning && snapshot.firebase.status == CloudServiceProbeStatus.ONLINE -> LightSoftSage
        snapshot.isServiceRunning -> LightAlertAmberBg
        else -> PureWhite.copy(alpha = 0.7f)
    }

    val statusText = when {
        snapshot.isProbingNow -> "Heartbeat #${snapshot.beatCount + 1} • Verifying Firebase, Sheets & Drive..."
        !snapshot.networkOnline -> "Heartbeat • Offline Standby (Local Queue Armed)"
        snapshot.beatCount > 0L -> {
            val fbPart = snapshot.firebase.latencyMs?.let { "FB ${it}ms" } ?: "FB ${snapshot.firebase.status.label}"
            val shPart = "Sheets ${snapshot.googleSheets.status.label}"
            val drPart = "Drive ${snapshot.googleDrive.status.label}"
            "Heartbeat #${snapshot.beatCount} (${snapshot.intervalSeconds}s) • $fbPart • $shPart • $drPart"
        }
        snapshot.isServiceRunning -> "Heartbeat Service Active • Every ${snapshot.intervalSeconds}s"
        else -> "Heartbeat Service Standby"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Cloud heartbeat service indicator: $statusText"
            }
            .testTag("header_heartbeat_indicator")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (snapshot.isProbingNow) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(8.dp),
                        strokeWidth = 1.5.dp,
                        color = dotColor
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                            .alpha(if (snapshot.isServiceRunning) pulseAlpha else 0.7f)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PureWhite.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (snapshot.isServiceRunning) "BG LIVE" else "IDLE",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = dotColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun HeaderStatusBadge(
    name: String,
    statusLabel: String,
    paletteKind: HeaderNodeStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (dotColor, statusTextColor, borderColor, bgColor) = when (paletteKind) {
        HeaderNodeStatus.ONLINE -> HeaderBadgeColors(
            dot = LightSoftSage,
            text = LightSoftSage,
            border = PureWhite.copy(alpha = 0.25f),
            bg = ForestGreenDark.copy(alpha = 0.55f)
        )
        HeaderNodeStatus.ADMIN_SYNCED -> HeaderBadgeColors(
            dot = LightSoftSage,
            text = PureWhite,
            border = PureWhite.copy(alpha = 0.28f),
            bg = ForestGreenDark.copy(alpha = 0.65f)
        )
        HeaderNodeStatus.SYNCING -> HeaderBadgeColors(
            dot = PureWhite,
            text = PureWhite,
            border = PureWhite.copy(alpha = 0.35f),
            bg = ForestGreenDark.copy(alpha = 0.45f)
        )
        HeaderNodeStatus.OFFLINE -> HeaderBadgeColors(
            dot = LightCrimsonErrorBg,
            text = LightCrimsonErrorBg,
            border = LightCrimsonErrorBg.copy(alpha = 0.45f),
            bg = Color(0xFFB91C1C).copy(alpha = 0.55f)
        )
        HeaderNodeStatus.SETUP -> HeaderBadgeColors(
            dot = LightAlertAmberBg,
            text = LightAlertAmberBg,
            border = LightAlertAmberBg.copy(alpha = 0.35f),
            bg = ForestGreenDark.copy(alpha = 0.35f)
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "$name sync status: $statusLabel"
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(0.75.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (paletteKind == HeaderNodeStatus.SYNCING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(8.dp),
                            strokeWidth = 1.5.dp,
                            color = dotColor
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = name,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite.copy(alpha = 0.92f),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = statusLabel,
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusTextColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 11.dp)
                )
            }
        }
    }
}

private data class HeaderBadgeColors(
    val dot: Color,
    val text: Color,
    val border: Color,
    val bg: Color
)

/**
 * Compact 48dp touch-target sync status indicator dot for the single-line mobile top bar.
 * Opens the collapsible [SyncStatusModalSheet] when tapped so status cards never crowd the header.
 */
@Composable
fun CompactTopBarSyncDot(
    statuses: HeaderRedundancyStatuses,
    pendingSyncCount: Int,
    lowStockAlertCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    liveSyncState: LiveSyncTelemetryState = LiveSyncTelemetryState()
) {
    val effectivePending = maxOf(pendingSyncCount, liveSyncState.pendingOutboxCount)
    val dotColor = when {
        liveSyncState.isForegroundServiceRunning -> when {
            effectivePending > 0 || lowStockAlertCount > 0 -> LightAlertAmberBg
            liveSyncState.status == LiveSyncHealthStatus.LIVE_SYNCED -> Color(0xFF86EFAC)
            liveSyncState.status == LiveSyncHealthStatus.OFFLINE_QUEUE ||
                liveSyncState.status == LiveSyncHealthStatus.RECONNECTING -> LightAlertAmberBg
            else -> Color(0xFF86EFAC)
        }
        statuses.firestore == HeaderNodeStatus.OFFLINE -> LightCrimsonErrorBg
        effectivePending > 0 || lowStockAlertCount > 0 || statuses.firestore == HeaderNodeStatus.SYNCING -> LightAlertAmberBg
        else -> Color(0xFF86EFAC)
    }
    val totalAlerts = effectivePending + lowStockAlertCount
    val statusDesc = if (liveSyncState.isForegroundServiceRunning) {
        liveSyncState.statusDisplayLabel
    } else {
        statuses.firestore.label
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Cloud sync status: $statusDesc. Tap to view live sync, battery exemption, Sheets and Drive."
            }
            .testTag("topbar_sync_btn"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = PureWhite.copy(alpha = 0.14f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, dotColor.copy(alpha = 0.6f))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = if (totalAlerts > 0) "$totalAlerts" else "Sync",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PureWhite,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Collapsible mobile status sheet holding the Firestore, Google Sheets, Google Drive,
 * Heartbeat, Offline Queue, and Low-Stock Alert cards so they never take up permanent top-header space.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncStatusModalSheet(
    statuses: HeaderRedundancyStatuses,
    heartbeatSnapshot: CloudHeartbeatSnapshot?,
    pendingSyncCount: Int,
    isOutboxSyncing: Boolean,
    lowStockAlertCount: Int,
    onSyncNow: () -> Unit,
    onOpenStockAlerts: () -> Unit,
    onOpenFullSyncHealth: () -> Unit,
    onDismiss: () -> Unit,
    liveSyncState: LiveSyncTelemetryState? = null,
    cloudSyncHealth: CloudSyncHealthSnapshot? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("sync_status_modal_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isHealthLive = cloudSyncHealth?.diagnosticState == CloudDiagnosticState.LIVE
            val isServiceLive = liveSyncState?.status == LiveSyncHealthStatus.LIVE_SYNCED &&
                (cloudSyncHealth == null || (cloudSyncHealth.isGoogleSignedIn && cloudSyncHealth.isEmailVerified && cloudSyncHealth.isRoleAuthorized))
            val isLiveSynced = isHealthLive || isServiceLive
            val unifiedLatencyMs = (liveSyncState?.lastPingLatencyMs ?: 0L).takeIf { it > 0L }
                ?: heartbeatSnapshot?.firebase?.latencyMs?.takeIf { it > 0L }
            val effectiveStatuses = if (isLiveSynced && statuses.firestore == HeaderNodeStatus.OFFLINE) {
                statuses.copy(firestore = HeaderNodeStatus.ONLINE)
            } else {
                statuses
            }
            val effectiveHeartbeat = if (heartbeatSnapshot != null && isLiveSynced &&
                heartbeatSnapshot.firebase.status != CloudServiceProbeStatus.ONLINE
            ) {
                heartbeatSnapshot.copy(
                    networkOnline = true,
                    firebase = heartbeatSnapshot.firebase.copy(
                        status = CloudServiceProbeStatus.ONLINE,
                        latencyMs = unifiedLatencyMs ?: heartbeatSnapshot.firebase.latencyMs
                    )
                )
            } else {
                heartbeatSnapshot
            }
            val haltCode = liveSyncState?.autoRetryHaltCode?.takeIf { it.isNotBlank() }
            val pillLabel = when {
                isLiveSynced -> "LIVE_SYNCED"
                haltCode != null -> "PAUSED ($haltCode)"
                cloudSyncHealth?.diagnosticState == CloudDiagnosticState.DEGRADED ->
                    cloudSyncHealth.errorCode?.let { "ERROR ($it)" } ?: "SYNC ISSUE"
                cloudSyncHealth?.diagnosticState == CloudDiagnosticState.SIGN_IN_REQUIRED ||
                    cloudSyncHealth?.diagnosticState == CloudDiagnosticState.NOT_AUTHORIZED -> "SYNC PAUSED"
                liveSyncState?.isForegroundServiceRunning == true -> liveSyncState.statusDisplayLabel
                else -> effectiveStatuses.firestore.label
            }
            val pillBg = when {
                isLiveSynced -> SoftSage
                haltCode != null -> CrimsonErrorBg
                effectiveStatuses.firestore == HeaderNodeStatus.OFFLINE && liveSyncState?.isForegroundServiceRunning != true -> CrimsonErrorBg
                else -> AlertAmberBg
            }
            val pillText = when {
                isLiveSynced -> ForestGreen
                haltCode != null -> CrimsonError
                effectiveStatuses.firestore == HeaderNodeStatus.OFFLINE && liveSyncState?.isForegroundServiceRunning != true -> CrimsonError
                else -> AlertAmber
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cloud Sync & System Status",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "24/7 Live Service • Firestore • Google Sheets • Drive",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                AppleStatusPill(
                    text = pillLabel,
                    containerColor = pillBg,
                    contentColor = pillText
                )
            }

            val diagCode = haltCode
                ?: liveSyncState?.lastErrorCode?.takeIf { it.isNotBlank() }
                ?: cloudSyncHealth?.errorCode?.takeIf { it.isNotBlank() }
            val diagCollection = liveSyncState?.lastFailedCollection?.takeIf { it.isNotBlank() }
            val rawDiagDetail = liveSyncState?.lastError?.takeIf { it.isNotBlank() }
                ?: cloudSyncHealth?.lastFailureReason?.takeIf { it.isNotBlank() }
            val diagDetail = com.example.data.firestore.deduplicateFirestoreErrorPrefix(rawDiagDetail)
                .takeIf { it.isNotBlank() }
            if (!isLiveSynced && (diagCode != null || diagDetail != null)) {
                val colLabel = diagCollection?.let { " on $it" }.orEmpty()
                val header = if (diagCode != null) "Sync Error: $diagCode$colLabel" else "Sync Issue$colLabel"
                val signedInLower = cloudSyncHealth?.signedInEmail?.trim()?.lowercase().orEmpty()
                val authHint = if (diagCode == "PERMISSION_DENIED" && signedInLower.isNotBlank()) {
                    "Ask Admin to authorize '$signedInLower' in authorized_emails, then tap Sync Now."
                } else null
                Surface(
                    color = CrimsonErrorBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = header,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CrimsonError
                        )
                        if (!diagDetail.isNullOrBlank()) {
                            Text(
                                text = diagDetail,
                                fontSize = 11.sp,
                                color = PrimaryInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!authHint.isNullOrBlank()) {
                            Text(
                                text = authHint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = CrimsonError
                            )
                        }
                    }
                }
            }

            if (liveSyncState != null) {
                LiveSyncHeartbeatStatusCard(
                    liveSyncState = liveSyncState,
                    fallbackLatencyMs = unifiedLatencyMs ?: 0L
                )
            }

            KeepLiveSyncAlwaysActiveCard()

            Surface(
                color = ForestGreen,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                HeaderRedundancyStatusStrip(
                    statuses = effectiveStatuses,
                    heartbeatSnapshot = effectiveHeartbeat,
                    onBadgeClick = {
                        onDismiss()
                        onOpenFullSyncHealth()
                    },
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }

            if (pendingSyncCount > 0) {
                Surface(
                    color = AlertAmberBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$pendingSyncCount Offline Record${if (pendingSyncCount > 1) "s" else ""} Queued",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Auto-syncs when online or tap Sync Now",
                                fontSize = 11.sp,
                                color = AlertAmber
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onSyncNow,
                            enabled = !isOutboxSyncing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (isOutboxSyncing) "Syncing..." else "Sync Now",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            SyncDiagnosticsUtilityRow(onRefresh = onSyncNow)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenStockAlerts()
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sheet_btn_stock_alerts")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (lowStockAlertCount > 0) CrimsonError else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (lowStockAlertCount > 0) "Stock ($lowStockAlertCount)" else "Stock Alerts",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (lowStockAlertCount > 0) CrimsonError else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        onDismiss()
                        onOpenFullSyncHealth()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sheet_btn_open_sync_health")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Diagnostics",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Compact 24/7 Foreground Live Sync telemetry card showing 15-second heartbeat state
 * (`LIVE_SYNCED`, `RECONNECTING`, `OFFLINE_QUEUE(n)`), transport, and active core listeners.
 */
@Composable
fun LiveSyncHeartbeatStatusCard(
    liveSyncState: LiveSyncTelemetryState,
    modifier: Modifier = Modifier,
    fallbackLatencyMs: Long = 0L
) {
    val isLive = liveSyncState.status == LiveSyncHealthStatus.LIVE_SYNCED &&
        liveSyncState.autoRetryHaltCode.isNullOrBlank()
    val isHalted = !liveSyncState.autoRetryHaltCode.isNullOrBlank()
    val accentColor = when {
        isLive -> ForestGreen
        isHalted -> CrimsonError
        else -> AlertAmber
    }
    val containerColor = when {
        isLive -> SoftSage
        isHalted -> CrimsonErrorBg
        else -> AlertAmberBg
    }
    val displayLatencyMs = liveSyncState.lastPingLatencyMs.takeIf { it > 0L }
        ?: fallbackLatencyMs.takeIf { it > 0L }
    val latencyLabel = when {
        displayLatencyMs != null -> "${displayLatencyMs}ms"
        isLive -> "Live"
        else -> "--"
    }
    fun compactStreamErrorTag(err: String): String = when (err.trim().uppercase()) {
        "PERMISSION_DENIED" -> "PERM"
        "RESOURCE_EXHAUSTED" -> "QUOTA"
        "UNAVAILABLE" -> "NET"
        "FAILED_PRECONDITION" -> "IDX"
        "UNAUTHENTICATED" -> "AUTH"
        else -> err.trim().take(8)
    }
    fun streamLabel(active: Boolean, err: String?): String = when {
        !err.isNullOrBlank() -> "ERR(${compactStreamErrorTag(err)})"
        active && liveSyncState.hasServerConfirmedSnapshot -> "LIVE"
        active -> "SYNCING"
        else -> "OFF"
    }

    Surface(
        color = WarmOffWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isLive) 0.28f else 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_sync_telemetry_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "24/7 Foreground Live Sync",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "15s Heartbeat #${liveSyncState.heartbeatCount} • ${liveSyncState.networkTransport} • $latencyLabel",
                            fontSize = 11.sp,
                            color = SecondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                AppleStatusPill(
                    text = liveSyncState.compactStatusLabel,
                    containerColor = containerColor,
                    contentColor = accentColor
                )
            }

            Text(
                text = "Streams: products (${streamLabel(liveSyncState.productsListenerActive, liveSyncState.productsListenerError)}) • orders (${streamLabel(liveSyncState.ordersListenerActive, liveSyncState.ordersListenerError)}) • shops (${streamLabel(liveSyncState.retailersListenerActive, liveSyncState.retailersListenerError)})",
                fontSize = 10.5.sp,
                color = SecondaryMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Layer 4: One-tap "Keep Live Sync Always Active" card prompting Android Battery Optimization exemption
 * (`PowerManager.isIgnoringBatteryOptimizations`) so the 24/7 Foreground Live Sync service is never
 * throttled in Doze mode or with the screen off.
 */
@Composable
fun KeepLiveSyncAlwaysActiveCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isExempt by remember(context) {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Surface(
        color = if (isExempt) SoftSage.copy(alpha = 0.55f) else AlertAmberBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (isExempt) ForestGreen.copy(alpha = 0.35f) else AlertAmber.copy(alpha = 0.4f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_keep_live_sync_always_active")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isExempt) Icons.Outlined.CheckCircle else Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (isExempt) ForestGreen else AlertAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Keep Live Sync Always Active",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = if (isExempt) {
                                "Battery optimization disabled • 24/7 sync survives screen-off & Doze"
                            } else {
                                "Exempt VJ Agency from battery saver so live stock & orders never disconnect"
                            },
                            fontSize = 11.sp,
                            color = SecondaryMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                AppleStatusPill(
                    text = if (isExempt) "UNRESTRICTED" else "ACTION",
                    containerColor = if (isExempt) SoftSage else MaterialTheme.colorScheme.surface,
                    contentColor = if (isExempt) MaterialTheme.colorScheme.primary else AlertAmber,
                    modifier = Modifier.testTag(if (isExempt) "badge_battery_unrestricted" else "badge_battery_restricted")
                )
            }

            if (!isExempt) {
                Button(
                    onClick = {
                        BatteryOptimizationHelper.openBatteryOptimizationExemptionSettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_keep_live_sync_always_active")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Keep Live Sync Always Active",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
