package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.DatabaseClusterStatusUiState
import com.example.ui.DatabaseConnectionHealth
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import kotlinx.coroutines.launch

/**
 * Diagnostic & Sync Trigger Dialog for VJ Agency Cloud Sync
 * (Firebase Firestore Live + Google Sheets Live Orders Ledger + Room Cache).
 */
@Composable
fun DualPrimaryDiagnosticsDialog(
    isOpen: Boolean,
    clusterState: DatabaseClusterStatusUiState,
    onSyncNow: suspend () -> String,
    onDismiss: () -> Unit
) {
    if (!isOpen) return

    val scope = rememberCoroutineScope()
    var isSyncing by remember { mutableStateOf(false) }
    var syncResultMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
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
                        icon = Icons.Outlined.CloudDone,
                        badgeSize = 38.dp,
                        iconSize = 20.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Cloud Sync Diagnostics",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Firebase Firestore • Google Sheets • Google Drive",
                            fontSize = 11.sp,
                            color = SecondaryMuted
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = SecondaryMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (clusterState.pendingOutboxCount == 0 && clusterState.firestore.isOnline) {
                            SoftSage
                        } else {
                            AlertAmberBg
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (clusterState.pendingOutboxCount == 0 && clusterState.firestore.isOnline) {
                            ForestGreen.copy(alpha = 0.25f)
                        } else {
                            AlertAmber.copy(alpha = 0.25f)
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (clusterState.firestore.isOnline) ForestGreen else CrimsonError)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = clusterState.statusHeadline,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Active Route: ${clusterState.activePrimaryRoute} • Outbox: ${clusterState.pendingOutboxCount}",
                                fontSize = 10.sp,
                                color = SecondaryMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                ChannelDiagnosticCard(
                    health = clusterState.firestore,
                    badgeBg = SoftSage,
                    badgeColor = ForestGreen,
                    badgeText = "LIVE BACKBONE"
                )

                Spacer(modifier = Modifier.height(10.dp))

                ChannelDiagnosticCard(
                    health = clusterState.googleSheets,
                    badgeBg = SoftSage,
                    badgeColor = ForestGreen,
                    badgeText = "ORDER LEDGER"
                )

                Spacer(modifier = Modifier.height(10.dp))

                ChannelDiagnosticCard(
                    health = clusterState.googleDrive,
                    badgeBg = SoftSage,
                    badgeColor = ForestGreen,
                    badgeText = "AUTO-BACKUP"
                )

                Spacer(modifier = Modifier.height(14.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = WarmOffWhite),
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Bi-Directional Order Sync",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Staff Orders -> Google Sheet + Firestore -> Admin Dashboard",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = SecondaryMuted
                        )
                    }
                }

                if (syncResultMsg != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = syncResultMsg.orEmpty(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = ForestGreen
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        isSyncing = true
                        syncResultMsg = null
                        syncResultMsg = runCatching { onSyncNow() }
                            .getOrElse { err -> "Sync warning: ${err.message}" }
                        isSyncing = false
                    }
                },
                enabled = !isSyncing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_sync_cloud_diagnostics")
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = PureWhite,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Syncing...")
                } else {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync Cloud Now", fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close", color = PrimaryInk, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun ChannelDiagnosticCard(
    health: DatabaseConnectionHealth,
    badgeBg: Color,
    badgeColor: Color,
    badgeText: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (health.isOnline) ForestGreen else CrimsonError)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = health.displayName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = PrimaryInk
                    )
                }
                AppleStatusPill(
                    text = badgeText,
                    containerColor = badgeBg,
                    contentColor = badgeColor
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "Endpoint:", fontSize = 10.sp, color = SecondaryMuted)
                Text(
                    text = health.endpoint,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = PrimaryInk
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "Status:", fontSize = 10.sp, color = SecondaryMuted)
                Text(
                    text = if (health.latencyMs != null) "${health.latencyMs} ms • ${health.detailMessage}" else health.detailMessage,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (health.isOnline) ForestGreen else PrimaryInk
                )
            }
        }
    }
}
