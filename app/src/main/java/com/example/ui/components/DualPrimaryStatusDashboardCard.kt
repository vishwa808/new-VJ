package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseClusterStatusUiState
import com.example.ui.DatabaseConnectionHealth
import com.example.ui.DualPrimaryOverallState
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite

/**
 * Dashboard card displaying live connection health, latency, and sync status
 * for Firebase Firestore Live and Google Sheets Live Orders Ledger.
 */
@Composable
fun DualPrimaryStatusDashboardCard(
    state: DatabaseClusterStatusUiState,
    onRefresh: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSyncHealth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = when (state.overallState) {
        DualPrimaryOverallState.ALL_PRIMARIES_SYNCED -> StatusPalette(
            container = PureWhite,
            border = ForestGreen.copy(alpha = 0.25f),
            accent = ForestGreen,
            badgeBg = SoftSage,
            badgeText = ForestGreen,
            icon = Icons.Outlined.CloudDone
        )
        DualPrimaryOverallState.FAILOVER_ACTIVE -> StatusPalette(
            container = PureWhite,
            border = AlertAmber.copy(alpha = 0.35f),
            accent = AlertAmber,
            badgeBg = AlertAmberBg,
            badgeText = AlertAmber,
            icon = Icons.Outlined.WarningAmber
        )
        DualPrimaryOverallState.SYNCING_RETRY_QUEUED -> StatusPalette(
            container = PureWhite,
            border = ForestGreen.copy(alpha = 0.28f),
            accent = ForestGreen,
            badgeBg = SoftSage,
            badgeText = ForestGreen,
            icon = Icons.Outlined.CloudSync
        )
        DualPrimaryOverallState.OFFLINE_LOCAL_ONLY -> StatusPalette(
            container = PureWhite,
            border = CrimsonError.copy(alpha = 0.35f),
            accent = CrimsonError,
            badgeBg = CrimsonErrorBg,
            badgeText = CrimsonError,
            icon = Icons.Outlined.CloudOff
        )
    }

    val effectiveOutboxCount = state.pendingOutboxCount
    val failingNodes = listOf(state.firestore, state.googleSheets, state.googleDrive).filter {
        it.status == ConnectionHealthStatus.OFFLINE || it.status == ConnectionHealthStatus.DEGRADED_FAILOVER
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = palette.container),
        border = BorderStroke(1.dp, palette.border),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dual_primary_status_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    AppleIconBadge(
                        icon = palette.icon,
                        containerColor = palette.badgeBg,
                        iconTint = palette.accent,
                        badgeSize = 40.dp,
                        iconSize = 20.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = state.statusHeadline,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                            )
                        }
                        Text(
                            text = state.statusSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                AppleStatusPill(
                    text = if (effectiveOutboxCount > 0) {
                        "${state.healthyPrimaryCount}/${state.configuredPrimaryCount.coerceAtLeast(1)} LIVE • $effectiveOutboxCount QUEUED"
                    } else {
                        "${state.healthyPrimaryCount}/${state.configuredPrimaryCount.coerceAtLeast(1)} LIVE"
                    },
                    containerColor = palette.badgeBg,
                    contentColor = palette.badgeText,
                    modifier = Modifier.testTag("sync_status_badge")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = WarmOffWhite,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Route,
                            contentDescription = "Active sync route",
                            tint = ForestGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Route: ${state.activePrimaryRoute}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AppleStatusPill(
                        text = if (state.firestore.isOnline) {
                            "Firestore Live • ${state.networkTransport}"
                        } else {
                            state.networkTransport
                        },
                        containerColor = if (state.firestore.isOnline) SoftSage else AlertAmberBg,
                        contentColor = if (state.firestore.isOnline) ForestGreen else AlertAmber,
                        modifier = Modifier.testTag("firestore_live_chip")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Active Cloud Channels: Firestore + Google Sheets + Google Drive
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DatabaseNodeTile(
                    health = state.firestore,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("db_node_chip_firestore")
                )
                DatabaseNodeTile(
                    health = state.googleSheets,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("db_node_chip_google_sheets")
                )
                DatabaseNodeTile(
                    health = state.googleDrive,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("db_node_chip_google_drive")
                )
            }

            if (failingNodes.isNotEmpty() || effectiveOutboxCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                val issueText = if (failingNodes.isNotEmpty()) {
                    val primaryIssue = failingNodes.first()
                    "${primaryIssue.displayName}: ${primaryIssue.detailMessage}"
                } else {
                    "$effectiveOutboxCount mutation(s) waiting in local Room outbox for auto-replay."
                }
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dual_primary_diagnostic_callout")
                ) {
                    Text(
                        text = issueText,
                        style = MaterialTheme.typography.labelSmall,
                        color = PrimaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !state.isRefreshing,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_refresh_db_status")
                ) {
                    if (state.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ForestGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh cloud sync health",
                            tint = ForestGreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.isRefreshing) "Checking..." else "Refresh",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onOpenDiagnostics,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_open_db_diagnostics")
                ) {
                    Text(
                        text = "Diagnostics",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = onOpenSyncHealth,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_open_sync_health")
                ) {
                    Text(
                        text = "Sync Logs",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun DatabaseNodeTile(
    health: DatabaseConnectionHealth,
    modifier: Modifier = Modifier
) {
    val (dotColor, statusText, tileBg, tileBorder) = when (health.status) {
        ConnectionHealthStatus.CONNECTED -> NodeVisuals(
            dot = ForestGreen,
            label = "ONLINE",
            bg = SoftSage.copy(alpha = 0.6f),
            border = ForestGreen.copy(alpha = 0.25f)
        )
        ConnectionHealthStatus.CONNECTING -> NodeVisuals(
            dot = ForestGreen,
            label = "SYNCING",
            bg = WarmOffWhite,
            border = HairlineBorder
        )
        ConnectionHealthStatus.DEGRADED_FAILOVER -> NodeVisuals(
            dot = AlertAmber,
            label = "RECONNECTING",
            bg = AlertAmberBg,
            border = AlertAmber.copy(alpha = 0.3f)
        )
        ConnectionHealthStatus.OFFLINE -> NodeVisuals(
            dot = CrimsonError,
            label = "OFFLINE",
            bg = CrimsonErrorBg,
            border = CrimsonError.copy(alpha = 0.3f)
        )
        ConnectionHealthStatus.UNCONFIGURED -> NodeVisuals(
            dot = SecondaryMuted,
            label = "SETUP",
            bg = WarmOffWhite,
            border = HairlineBorder
        )
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tileBg)
            .border(1.dp, tileBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = statusText,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = dotColor,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = health.displayName,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = PrimaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = health.roleLabel,
            fontSize = 10.sp,
            color = SecondaryMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = health.latencyMs?.let { "${it}ms" } ?: "--",
            style = TabularAmountStyle.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (health.isOnline) PrimaryInk else SecondaryMuted
            ),
            maxLines = 1
        )
    }
}

private data class StatusPalette(
    val container: Color,
    val border: Color,
    val accent: Color,
    val badgeBg: Color,
    val badgeText: Color,
    val icon: ImageVector
)

private data class NodeVisuals(
    val dot: Color,
    val label: String,
    val bg: Color,
    val border: Color
)
