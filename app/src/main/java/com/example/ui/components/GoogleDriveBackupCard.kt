package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.drive.BackupRestoreReport
import com.example.data.drive.DriveBackupRevision
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.drive.GoogleDriveConfig
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDriveBackupCard(
    driveState: GoogleDriveBackupState,
    revisions: List<DriveBackupRevision>,
    isWorking: Boolean,
    autoBackupEnabled: Boolean,
    lastRestoreReport: BackupRestoreReport?,
    onConnectWorkspace: () -> Unit,
    onBackupNow: () -> Unit,
    onRefreshRevisions: () -> Unit,
    onOpenDriveFolder: (String) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onRestoreRevision: (DriveBackupRevision) -> Unit,
    onDeleteRevision: (DriveBackupRevision) -> Unit = {},
    onExportLocalBackup: () -> Unit = {},
    isOAuthDisabledInPinMode: Boolean = false,
    isAdminDevice: Boolean = true,
    modifier: Modifier = Modifier
) {
    var pendingRestoreRevision by remember { mutableStateOf<DriveBackupRevision?>(null) }
    var pendingDeleteRevision by remember { mutableStateOf<DriveBackupRevision?>(null) }
    var showOAuthNoticeDialog by remember { mutableStateOf(false) }
    val dateFormatter = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    val folder = when (driveState) {
        is GoogleDriveBackupState.IdleBackedUp -> driveState.folder
        is GoogleDriveBackupState.BackingUp -> driveState.folder
        is GoogleDriveBackupState.Error -> driveState.folder
        else -> null
    }
    val isConnected = driveState is GoogleDriveBackupState.IdleBackedUp
    val isBusy = isWorking ||
        driveState is GoogleDriveBackupState.Connecting ||
        driveState is GoogleDriveBackupState.BackingUp ||
        driveState is GoogleDriveBackupState.Restoring
    val isError = driveState is GoogleDriveBackupState.Error

    val pillBg = when {
        isBusy -> SoftSage
        isConnected -> SoftSage
        isError -> CrimsonErrorBg
        else -> AlertAmberBg
    }
    val pillText = when {
        isBusy -> ForestGreen
        isConnected -> ForestGreen
        isError -> CrimsonError
        else -> AlertAmber
    }
    val pillLabel = when {
        driveState is GoogleDriveBackupState.Restoring -> "RESTORING"
        isBusy -> "BACKING UP"
        isConnected -> "BACKED UP"
        isError -> "RETRY NEEDED"
        else -> "SETUP REQUIRED"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_google_drive_backup"),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (isConnected) ForestGreen.copy(alpha = 0.35f) else HairlineBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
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
                    AppleIconBadge(icon = Icons.Outlined.CloudUpload)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Google Drive Auto-Backup",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk,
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

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = HairlineBorder)
            Spacer(modifier = Modifier.height(12.dp))

            DriveInfoRow(
                label = "Drive Folder",
                value = folder?.folderName ?: GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME
            )
            Spacer(modifier = Modifier.height(6.dp))
            DriveInfoRow(
                label = "OAuth Access",
                value = "Full Drive File Management (drive + drive.file)"
            )
            if (folder != null && folder.connectedEmail.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                DriveInfoRow(
                    label = "Drive Account",
                    value = folder.connectedEmail
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            DriveInfoRow(
                label = "Backup Scope",
                value = "Orders, Stock, Cash & Suppliers (14 tables)"
            )

            if (driveState is GoogleDriveBackupState.IdleBackedUp) {
                if (driveState.lastBackupAt > 0L) {
                    Spacer(modifier = Modifier.height(6.dp))
                    DriveInfoRow(
                        label = "Last Cloud Snapshot",
                        value = "${dateFormatter.format(Date(driveState.lastBackupAt))} • ${driveState.recordCount} records",
                        valueColor = ForestGreen
                    )
                }
                if (driveState.lastChecksum.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    DriveInfoRow(
                        label = "SHA-256 Digest",
                        value = "${driveState.lastChecksum.take(16)}...",
                        isMono = true
                    )
                }
            }

            if (driveState is GoogleDriveBackupState.Error) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = CrimsonErrorBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = driveState.message,
                        fontSize = 11.5.sp,
                        color = CrimsonError,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (lastRestoreReport != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Restored '${lastRestoreReport.fileName}': ${lastRestoreReport.ordersRestored} orders, ${lastRestoreReport.productsRestored} SKUs, ${lastRestoreReport.shopsRestored} shops (SHA-256 verified)",
                        fontSize = 11.5.sp,
                        color = ForestGreen,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!isAdminDevice) {
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Admin Console manages Google Drive auto-backups & restores. Field employee phones sync orders via Firestore.",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Backup on Changes & Every 6h",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "15s debounced upload + 6-hour background schedule",
                            fontSize = 10.5.sp,
                            color = SecondaryMuted
                        )
                    }
                    Switch(
                        checked = autoBackupEnabled,
                        onCheckedChange = onToggleAutoBackup,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PureWhite,
                            checkedTrackColor = ForestGreen
                        ),
                        modifier = Modifier.testTag("switch_drive_auto_backup")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (folder == null) {
                                if (isOAuthDisabledInPinMode) {
                                    showOAuthNoticeDialog = true
                                } else {
                                    try {
                                        onConnectWorkspace()
                                    } catch (e: Exception) {
                                        showOAuthNoticeDialog = true
                                    }
                                }
                            } else {
                                onBackupNow()
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_drive_connect_or_backup")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = PureWhite,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (driveState is GoogleDriveBackupState.Restoring) "Restoring..." else "Uploading...",
                                color = PureWhite,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = if (folder == null) Icons.Outlined.Key else Icons.Outlined.CloudUpload,
                                contentDescription = null,
                                tint = PureWhite,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (folder == null) "Connect Drive & Sheets" else "Back Up Now",
                                color = PureWhite,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (folder != null && folder.folderUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenDriveFolder(folder.folderUrl) },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_drive_folder")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "Open Google Drive Backup Folder",
                                tint = ForestGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Folder", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }

                        IconButton(
                            onClick = onRefreshRevisions,
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_refresh_drive_revisions")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh Drive Backup Revisions",
                                tint = ForestGreen
                            )
                        }
                    }
                }
            }

            if (revisions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Available Drive Restore Points (${revisions.size})",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Spacer(modifier = Modifier.height(8.dp))

                revisions.take(5).forEach { rev ->
                    val sizeKb = (rev.sizeBytes / 1024L).coerceAtLeast(1L)
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rev.fileName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${dateFormatter.format(Date(rev.modifiedTimeMs))} • ${sizeKb}KB" +
                                        if (rev.recordCount > 0) " • ${rev.recordCount} records" else "",
                                    fontSize = 10.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { pendingRestoreRevision = rev },
                                    enabled = !isBusy,
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = CardSurface,
                                        contentColor = ForestGreen
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_restore_drive_revision_${rev.fileId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Restore,
                                        contentDescription = "Restore backup ${rev.fileName}",
                                        tint = ForestGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Restore", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                }
                                IconButton(
                                    onClick = { pendingDeleteRevision = rev },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("btn_delete_drive_revision_${rev.fileId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete backup ${rev.fileName}",
                                        tint = CrimsonError,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRestoreRevision?.let { rev ->
        AlertDialog(
            onDismissRequest = { pendingRestoreRevision = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            icon = {
                AppleIconBadge(
                    icon = Icons.Outlined.WarningAmber,
                    containerColor = CrimsonErrorBg,
                    iconTint = CrimsonError
                )
            },
            title = {
                Text(
                    text = "Restore Agency Data from Drive?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Text(
                    text = "This verifies the SHA-256 checksum of '${rev.fileName}' and atomically restores all Orders, Stock, Cash Closings & Suppliers on this device.",
                    fontSize = 12.5.sp,
                    color = SecondaryMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreRevision = null
                        onRestoreRevision(rev)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_drive_restore")
                ) {
                    Text("Verify & Restore", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingRestoreRevision = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            },
            modifier = Modifier.testTag("dialog_confirm_drive_restore")
        )
    }

    pendingDeleteRevision?.let { rev ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRevision = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            icon = {
                AppleIconBadge(
                    icon = Icons.Outlined.DeleteOutline,
                    containerColor = CrimsonErrorBg,
                    iconTint = CrimsonError
                )
            },
            title = {
                Text(
                    text = "Move Drive Backup to Trash?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Text(
                    text = "This moves '${rev.fileName}' in your Google Drive folder to Trash. Local device records will not be altered.",
                    fontSize = 12.5.sp,
                    color = SecondaryMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteRevision = null
                        onDeleteRevision(rev)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_drive_delete")
                ) {
                    Text("Move to Trash", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeleteRevision = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            },
            modifier = Modifier.testTag("dialog_confirm_drive_delete")
        )
    }

    if (showOAuthNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showOAuthNoticeDialog = false },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            icon = {
                AppleIconBadge(
                    icon = Icons.Outlined.Key,
                    containerColor = AlertAmberBg,
                    iconTint = AlertAmber
                )
            },
            title = {
                Text(
                    text = "Google Drive OAuth Disabled",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Text(
                    text = "Google Sign-In OAuth is disabled in PIN-only mode (requires SHA-1 registration in Google Cloud Console). Cloud Firestore (default), Google Sheets Webhook, and Local JSON Backup are active and ready.",
                    fontSize = 12.5.sp,
                    color = SecondaryMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOAuthNoticeDialog = false
                        onExportLocalBackup()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_local_json_backup")
                ) {
                    Text("Export Local JSON Backup", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showOAuthNoticeDialog = false },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = PrimaryInk)
                }
            },
            modifier = Modifier.testTag("dialog_oauth_notice")
        )
    }
}

@Composable
private fun DriveInfoRow(
    label: String,
    value: String,
    valueColor: Color = PrimaryInk,
    isMono: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = SecondaryMuted,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.42f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
            modifier = Modifier.weight(0.58f)
        )
    }
}
