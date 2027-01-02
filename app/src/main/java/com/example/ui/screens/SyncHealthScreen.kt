package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firestore.CloudDiagnosticState
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DatabaseStatusViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class SheetsCardPillUi(
    val status: OptionalIntegrationStatus,
    val label: String,
    val isWorking: Boolean,
    val isConnected: Boolean,
    val isError: Boolean,
    val errorMessage: String?
)

internal fun resolveSheetsWebhookCardState(
    sheetsState: GoogleSheetsConnectionState,
    hasWebhook: Boolean,
    isSheetSyncing: Boolean
): SheetsCardPillUi {
    val isWorking = isSheetSyncing ||
        sheetsState is GoogleSheetsConnectionState.Connecting ||
        sheetsState is GoogleSheetsConnectionState.Syncing
    val isError = sheetsState is GoogleSheetsConnectionState.Error
    val isConnected = sheetsState is GoogleSheetsConnectionState.Connected && !isError
    return when {
        isWorking -> SheetsCardPillUi(
            status = if (isConnected) OptionalIntegrationStatus.CONFIGURED_CONNECTED else OptionalIntegrationStatus.OPTIONAL_STANDBY,
            label = "SYNCING",
            isWorking = true,
            isConnected = false,
            isError = false,
            errorMessage = null
        )
        isError -> SheetsCardPillUi(
            status = OptionalIntegrationStatus.CONFIGURED_ERROR,
            label = "CONFIGURED ERROR",
            isWorking = false,
            isConnected = false,
            isError = true,
            errorMessage = (sheetsState as GoogleSheetsConnectionState.Error).message
        )
        isConnected -> SheetsCardPillUi(
            status = OptionalIntegrationStatus.CONFIGURED_CONNECTED,
            label = if (hasWebhook) "WEBHOOK LIVE" else "CONNECTED",
            isWorking = false,
            isConnected = true,
            isError = false,
            errorMessage = null
        )
        else -> SheetsCardPillUi(
            status = OptionalIntegrationStatus.OPTIONAL_STANDBY,
            label = "OPTIONAL STANDBY",
            isWorking = false,
            isConnected = false,
            isError = false,
            errorMessage = null
        )
    }
}

@Composable
fun SyncHealthScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit,
    onConnectGoogleSheets: () -> Unit = {},
    onConnectGoogleDrive: () -> Unit = onConnectGoogleSheets,
    onSignInGoogle: () -> Unit = {},
    databaseStatusViewModel: DatabaseStatusViewModel = viewModel()
) {
    val cloudSyncHealth by viewModel.cloudSyncHealth.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val failedOutboxEvents by viewModel.failedOutboxEvents.collectAsStateWithLifecycle()
    val outboxEvents by viewModel.outboxEvents.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val syncInProgress by viewModel.syncInProgress.collectAsStateWithLifecycle()
    val sheetWebhookUrl by viewModel.sheetWebhookUrl.collectAsStateWithLifecycle()
    val driveBackupRevisions by viewModel.driveBackupRevisions.collectAsStateWithLifecycle()
    val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()

    val isAdminSession = activeAdminSession != null
    val pendingOutboxCount = remember(outboxEvents) {
        outboxEvents.count {
            it.firestoreStatus == "PENDING" || it.firestoreStatus == "RETRY" || it.firestoreStatus == "FAILED"
        }
    }
    val isFirestoreConnected = cloudSyncHealth.diagnosticState == CloudDiagnosticState.LIVE
    val statusBadgeText = when (cloudSyncHealth.diagnosticState) {
        CloudDiagnosticState.LIVE -> "Live Connected"
        CloudDiagnosticState.OFFLINE -> "Offline"
        CloudDiagnosticState.CONNECTING,
        CloudDiagnosticState.CACHE_ONLY -> "Reconnecting"
        CloudDiagnosticState.DEGRADED -> "Sync Issue"
        CloudDiagnosticState.SIGN_IN_REQUIRED,
        CloudDiagnosticState.EMAIL_NOT_VERIFIED,
        CloudDiagnosticState.NOT_AUTHORIZED -> "Sync Paused"
        CloudDiagnosticState.NOT_CONFIGURED -> "Local Only"
    }

    var webhookInputOpen by remember { mutableStateOf(false) }
    var backupsListOpen by remember { mutableStateOf(false) }
    var webhookDraft by remember(sheetWebhookUrl) { mutableStateOf(sheetWebhookUrl) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("sync_health_screen"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ForestGreen,
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onBack()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_back_sync_health")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "VJ AGENCY",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SoftSage
                            )
                            Text(
                                text = "Sync & Backup",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                        }
                    }

                    Surface(
                        color = if (isFirestoreConnected) ForestGreenDark else AlertAmberBg,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isFirestoreConnected) SoftSage else AlertAmber)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusBadgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isFirestoreConnected) PureWhite else AlertAmber
                            )
                        }
                    }
                }
            }
        }

        // Card 1: Sync Status Card
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_sync_status_simple"),
                contentPadding = 16.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.CloudSync)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cloud Sync Status",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = firebaseUserEmail.ifBlank { "Google Account: Not Signed In" },
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                        if (pendingOutboxCount > 0) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$pendingOutboxCount pending offline record(s)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AlertAmber
                            )
                        }
                        val errCode = cloudSyncHealth.errorCode?.takeIf { it.isNotBlank() }
                        val syncIssueDetail = failedOutboxEvents.firstOrNull()?.lastError?.takeIf { it.isNotBlank() }
                            ?: cloudSyncHealth.lastFailureReason?.takeIf { it.isNotBlank() }
                        val formattedErr = com.example.data.firestore.deduplicateFirestoreErrorPrefix(
                            listOfNotNull(errCode, syncIssueDetail).distinct().joinToString(": ")
                        )
                        if (formattedErr.isNotBlank() && !isFirestoreConnected) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = formattedErr,
                                fontSize = 11.sp,
                                color = SecondaryMuted,
                                maxLines = 2
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        viewModel.triggerCloudSync()
                    },
                    enabled = !syncInProgress,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (syncInProgress) "Syncing..." else "Sync Now",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                val screenContext = androidx.compose.ui.platform.LocalContext.current
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        val report = viewModel.buildFullSyncReport()
                        clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(report))
                        android.widget.Toast.makeText(
                            screenContext,
                            "Full Sync Report copied to clipboard",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("btn_copy_full_sync_report")
                ) {
                    Text(
                        text = "Copy Full Sync Report",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
                if (isAdminSession) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.runAdminLegacyTimestampBackfill()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("btn_admin_backfill_legacy_timestamps")
                    ) {
                        Text(
                            text = "Backfill Legacy Timestamps (Admin)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                    }
                }
            }
        }

        // Card 2: Google Sheets & Drive Backup Card (Admin-only)
        if (isAdminSession) {
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_sheets_drive_backup_simple"),
                contentPadding = 16.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.TableChart)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Sheets & Drive Backup",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val lastRevTime = driveBackupRevisions.firstOrNull()?.modifiedTimeMs
                        val lastBackupStr = if (lastRevTime != null && lastRevTime > 0L) {
                            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(lastRevTime))
                        } else {
                            "No recent backups"
                        }
                        Text(
                            text = "Last Backup: $lastBackupStr",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Auto-Backup",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = PrimaryInk
                    )
                    Switch(
                        checked = autoBackupEnabled,
                        onCheckedChange = { enabled ->
                            AppSoundEffectManager.playClick()
                            viewModel.setAutoBackupEnabled(enabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PureWhite,
                            checkedTrackColor = ForestGreen
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.syncOrdersWithGoogleSheetNow()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Sheet", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.backupToGoogleDriveNow()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Backup Now", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = { webhookInputOpen = !webhookInputOpen },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (webhookInputOpen) "Hide Webhook URL" else "Sheets Webhook URL",
                            fontSize = 12.sp,
                            color = ForestGreen
                        )
                    }
                    if (driveBackupRevisions.isNotEmpty()) {
                        TextButton(
                            onClick = { backupsListOpen = !backupsListOpen },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (backupsListOpen) "Hide Backups" else "View Backups (${driveBackupRevisions.size})",
                                fontSize = 12.sp,
                                color = ForestGreen
                            )
                        }
                    }
                }

                val latestBackup = driveBackupRevisions.firstOrNull()
                if (backupsListOpen && latestBackup != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.restoreBackupFromGoogleDrive(latestBackup)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text("Restore Latest Backup", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }

                if (webhookInputOpen) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = webhookDraft,
                        onValueChange = { webhookDraft = it },
                        label = { Text("Sheets Webhook URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.saveSheetWebhookUrl(webhookDraft.trim())
                            webhookInputOpen = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Save Webhook URL", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        }

        // Card 3: Battery Status Card
        item {
            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_battery_status_simple"),
                contentPadding = 14.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.VerifiedUser)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background Execution",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            color = SoftSage,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Background Sync Unrestricted",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
