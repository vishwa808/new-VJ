package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.R
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.firestore.CloudDiagnosticState
import com.example.data.firestore.CloudMigrationPreviewSummary
import com.example.data.firestore.CloudMigrationState
import com.example.data.firestore.CloudSyncHealthLevel
import com.example.data.firestore.FinanceSyncStatus
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.firestore.SyncDiagnosticKind
import com.example.data.firestore.SyncLogItem
import com.example.data.firestore.buildSyncDiagnosticBanners
import com.example.data.model.SyncOutboxEntity
import com.example.data.service.CloudHeartbeatRegistry
import com.example.data.service.CloudHeartbeatService
import com.example.data.service.CloudServiceProbeResult
import com.example.data.service.CloudServiceProbeStatus
import com.example.data.service.LiveSyncForegroundService
import com.example.data.service.LiveSyncStatusRegistry
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.ui.AgencyViewModel
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.GoogleDriveBackupCard
import com.example.ui.components.KeepLiveSyncAlwaysActiveCard
import com.example.ui.components.LiveSyncHeartbeatStatusCard
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.ForestGreenDark
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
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
    val context = LocalContext.current
    val syncLogs by viewModel.syncHealthLogs.collectAsStateWithLifecycle()
    val pingLatency by viewModel.firestorePingLatency.collectAsStateWithLifecycle()
    val isTestingPing by viewModel.isTestingPing.collectAsStateWithLifecycle()
    val isFirestoreLive by viewModel.isFirestoreConnected.collectAsStateWithLifecycle()
    val isFirebaseSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()
    val isPlaceholderGoogleServices by viewModel.isPlaceholderGoogleServices.collectAsStateWithLifecycle()
    val lastFirestoreSyncError by viewModel.lastFirestoreSyncError.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val networkTransport by viewModel.networkTransportLabel.collectAsStateWithLifecycle()
    val googleSheetsState by viewModel.googleSheetsState.collectAsStateWithLifecycle()
    val googleSheetsWorkbook by viewModel.googleSheetsWorkbook.collectAsStateWithLifecycle()
    val sheetWebhookUrl by viewModel.sheetWebhookUrl.collectAsStateWithLifecycle()
    val isSheetSyncing by viewModel.isSheetSyncing.collectAsStateWithLifecycle()
    val syncedSheetOrderIds by viewModel.syncedSheetOrderIds.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val googleDriveState by viewModel.googleDriveState.collectAsStateWithLifecycle()
    val driveBackupRevisions by viewModel.driveBackupRevisions.collectAsStateWithLifecycle()
    val isDriveWorking by viewModel.isDriveWorking.collectAsStateWithLifecycle()
    val autoBackupEnabled by viewModel.autoBackupEnabled.collectAsStateWithLifecycle()
    val lastRestoreReport by viewModel.lastRestoreReport.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val cloudWatchdogState by viewModel.cloudWatchdogState.collectAsStateWithLifecycle()
    val cloudSyncHealth by viewModel.cloudSyncHealth.collectAsStateWithLifecycle()
    val cloudMigrationState by viewModel.cloudMigrationState.collectAsStateWithLifecycle()
    val cloudMigrationPreview by viewModel.cloudMigrationPreview.collectAsStateWithLifecycle()
    val isPreviewingMigration by viewModel.isPreviewingMigration.collectAsStateWithLifecycle()
    val failedOutboxEvents by viewModel.failedOutboxEvents.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val selfDirectoryRecord by viewModel.selfAuthorizedEmailRecord.collectAsStateWithLifecycle()
    val heartbeatSnapshot by CloudHeartbeatRegistry.snapshot.collectAsStateWithLifecycle()
    val liveSyncState by LiveSyncStatusRegistry.SyncStatusStateFlow.collectAsStateWithLifecycle()
    val isAdminDevice = activeAdminSession != null ||
        firebaseAuthRoleState.role == com.example.ui.auth.FirebaseAuthenticatedRole.ADMIN

    var showFailedEventsDialog by remember { mutableStateOf(false) }
    var showConfirmMigrationDialog by remember { mutableStateOf(false) }

    val lastWebhookError = (googleSheetsState as? GoogleSheetsConnectionState.Error)?.message
    val googleSignInUnavailableReason = remember(cloudSyncHealth, context) {
        if (!cloudSyncHealth.isGoogleSignInAvailable) {
            com.example.util.GoogleSignInHelper.getGoogleSignInAvailabilityReason(context)
        } else {
            null
        }
    }
    val diagnosticBanners = remember(
        cloudSyncHealth,
        lastFirestoreSyncError,
        lastWebhookError,
        googleSignInUnavailableReason
    ) {
        buildSyncDiagnosticBanners(
            isPlaceholderConfig = cloudSyncHealth.isPlaceholderConfig,
            isFirebaseSignedIn = cloudSyncHealth.isGoogleSignedIn,
            lastFirestoreError = lastFirestoreSyncError ?: cloudSyncHealth.lastFailureReason,
            lastWebhookError = lastWebhookError,
            isEmailVerified = cloudSyncHealth.isEmailVerified,
            isRoleAuthorized = cloudSyncHealth.isRoleAuthorized,
            isGoogleSignInAvailable = cloudSyncHealth.isGoogleSignInAvailable,
            googleSignInUnavailableReason = googleSignInUnavailableReason
        )
    }

    LaunchedEffect(isAdminDevice) {
        if (isAdminDevice && googleDriveState !is GoogleDriveBackupState.NeedsSetup) {
            viewModel.refreshDriveBackupsList()
        }
    }

    val isFirestoreConnected = cloudSyncHealth.diagnosticState == CloudDiagnosticState.LIVE
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    // Pulsing animation for live status badge
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("sync_health_screen"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header with back button & non-wrapping live status pill
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ForestGreen,
                shape = RoundedCornerShape(16.dp)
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
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "VJ AGENCY • SYNC HEALTH",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SoftSage,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Multi-Device Live Sync Diagnostic",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Live connected pulse badge across all 9 explicit diagnostic states
                        val isErrorBadge = cloudSyncHealth.diagnosticState == CloudDiagnosticState.NOT_CONFIGURED ||
                            cloudSyncHealth.diagnosticState == CloudDiagnosticState.EMAIL_NOT_VERIFIED ||
                            cloudSyncHealth.diagnosticState == CloudDiagnosticState.NOT_AUTHORIZED ||
                            cloudSyncHealth.diagnosticState == CloudDiagnosticState.DEGRADED
                        val headerBadgeBg = when {
                            isFirestoreConnected -> ForestGreenDark
                            isErrorBadge -> CrimsonErrorBg
                            else -> AlertAmberBg
                        }
                        val headerBadgeTextColor = when {
                            isFirestoreConnected -> PureWhite
                            isErrorBadge -> CrimsonError
                            else -> AlertAmber
                        }
                        val headerBadgeDotColor = when {
                            isFirestoreConnected -> SoftSage
                            isErrorBadge -> CrimsonError
                            else -> AlertAmber
                        }
                        val headerBadgeLabel = when (cloudSyncHealth.diagnosticState) {
                            CloudDiagnosticState.NOT_CONFIGURED -> "NOT CONFIGURED"
                            CloudDiagnosticState.SIGN_IN_REQUIRED -> "SIGN-IN REQUIRED"
                            CloudDiagnosticState.EMAIL_NOT_VERIFIED -> "VERIFY EMAIL"
                            CloudDiagnosticState.NOT_AUTHORIZED -> "NOT AUTHORIZED"
                            CloudDiagnosticState.CONNECTING -> "CONNECTING"
                            CloudDiagnosticState.CACHE_ONLY -> "CACHE ONLY"
                            CloudDiagnosticState.DEGRADED -> "DEGRADED"
                            CloudDiagnosticState.LIVE -> "LIVE"
                            CloudDiagnosticState.OFFLINE -> "OFFLINE"
                        }
                        Surface(
                            color = headerBadgeBg,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, headerBadgeDotColor.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("badge_live_duplex")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(headerBadgeDotColor)
                                        .alpha(pulseAlpha)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = headerBadgeLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = headerBadgeTextColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "12-channel Firebase Firestore Duplex (orders, products, shops, cash_collections, payments, van_dispatches, van_inventory, return_replacements, arokya_categories, supplier_inward_purchases, arokya_suppliers, customer_orders) + Google Sheets Order Ledger across Admin & Employee devices.",
                        fontSize = 12.sp,
                        color = PureWhite.copy(alpha = 0.85f),
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.testCloudPing()
                                databaseStatusViewModel.refreshConnections()
                            },
                            enabled = !isTestingPing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PureWhite,
                                contentColor = ForestGreen
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_test_ping_diagnostic")
                        ) {
                            if (isTestingPing) {
                                CircularProgressIndicator(color = ForestGreen, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Testing Ping...", color = ForestGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Outlined.Speed, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test Connection Ping", color = ForestGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.triggerCloudSync()
                                databaseStatusViewModel.refreshConnections()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_force_sync_all")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Force Sync All", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 1.0A Distinct Diagnostic Status Banners (Placeholder Config / Google Sign-In Required / Role Denied / PERMISSION_DENIED / Apps Script HTML)
        items(diagnosticBanners, key = { it.kind.name }) { banner ->
            val isCritical = banner.kind == SyncDiagnosticKind.FIRESTORE_PERMISSION_DENIED ||
                banner.kind == SyncDiagnosticKind.APPS_SCRIPT_HTML_RESPONSE ||
                banner.kind == SyncDiagnosticKind.CLOUD_ROLE_UNAUTHORIZED ||
                banner.kind == SyncDiagnosticKind.EMAIL_VERIFICATION_REQUIRED
            AppleCard(
                containerColor = if (isCritical) CrimsonErrorBg else AlertAmberBg,
                borderColor = if (isCritical) CrimsonError.copy(alpha = 0.4f) else AlertAmber.copy(alpha = 0.45f),
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_diagnostic_banner_${banner.kind.name.lowercase()}")
            ) {
                Text(
                    text = banner.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCritical) CrimsonError else AlertAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = banner.detail,
                    fontSize = 12.sp,
                    color = PrimaryInk,
                    lineHeight = 17.sp
                )
                if (banner.kind == SyncDiagnosticKind.GOOGLE_SIGN_IN_REQUIRED) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onSignInGoogle()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_sync_health_google_signin")
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign in with Google", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (isFirebaseSignedIn && firebaseUserEmail.isNotBlank() && !isPlaceholderGoogleServices) {
            item {
                AppleCard(
                    containerColor = if (cloudSyncHealth.isRoleAuthorized && cloudSyncHealth.isEmailVerified) SoftSage else CrimsonErrorBg,
                    borderColor = if (cloudSyncHealth.isRoleAuthorized && cloudSyncHealth.isEmailVerified) ForestGreen.copy(alpha = 0.25f) else CrimsonError.copy(alpha = 0.35f),
                    contentPadding = 12.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (cloudSyncHealth.isRoleAuthorized && cloudSyncHealth.isEmailVerified) {
                            "Cloud Auth Active: $firebaseUserEmail (${cloudSyncHealth.roleLabel})"
                        } else {
                            "Cloud Auth Restricted: $firebaseUserEmail (${cloudSyncHealth.roleLabel})"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (cloudSyncHealth.isRoleAuthorized && cloudSyncHealth.isEmailVerified) ForestGreen else CrimsonError
                    )
                }
            }
        }

        // 1.0B Honest Cloud Sync Health, 17-Field Telemetry & Interactive Recovery Controls
        item {
            val statusAccent = when (cloudSyncHealth.diagnosticState) {
                CloudDiagnosticState.LIVE -> ForestGreen
                CloudDiagnosticState.NOT_CONFIGURED,
                CloudDiagnosticState.EMAIL_NOT_VERIFIED,
                CloudDiagnosticState.NOT_AUTHORIZED,
                CloudDiagnosticState.DEGRADED -> CrimsonError
                CloudDiagnosticState.SIGN_IN_REQUIRED,
                CloudDiagnosticState.CONNECTING,
                CloudDiagnosticState.CACHE_ONLY,
                CloudDiagnosticState.OFFLINE -> AlertAmber
            }
            val statusBg = when (cloudSyncHealth.diagnosticState) {
                CloudDiagnosticState.LIVE -> SoftSage
                CloudDiagnosticState.NOT_CONFIGURED,
                CloudDiagnosticState.EMAIL_NOT_VERIFIED,
                CloudDiagnosticState.NOT_AUTHORIZED,
                CloudDiagnosticState.DEGRADED -> CrimsonErrorBg
                CloudDiagnosticState.SIGN_IN_REQUIRED,
                CloudDiagnosticState.CONNECTING,
                CloudDiagnosticState.CACHE_ONLY,
                CloudDiagnosticState.OFFLINE -> AlertAmberBg
            }
            val lastReadLabel = if (cloudSyncHealth.lastServerReadAtMs > 0L) {
                timeFormatter.format(Date(cloudSyncHealth.lastServerReadAtMs))
            } else {
                "Not yet confirmed"
            }
            val lastWriteLabel = if (cloudSyncHealth.lastServerWriteAtMs > 0L) {
                timeFormatter.format(Date(cloudSyncHealth.lastServerWriteAtMs))
            } else {
                "None this session"
            }
            val directoryActiveLabel = when {
                !cloudSyncHealth.isGoogleSignedIn -> "N/A"
                selfDirectoryRecord == null ->
                    if (cloudSyncHealth.isRoleAuthorized) "Active (claims/profile)" else "Not found"
                selfDirectoryRecord?.isActive == true -> "Active (true)"
                else -> "Deactivated (false)"
            }
            val errorWithCodeLabel = listOfNotNull(
                cloudSyncHealth.errorCode?.takeIf { it.isNotBlank() },
                cloudSyncHealth.lastFailureReason?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(": ").ifBlank { "None" }

            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_cloud_sync_health_summary"),
                borderColor = statusAccent.copy(alpha = 0.35f),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cloudSyncHealth.headline,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusAccent
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = cloudSyncHealth.detail,
                            fontSize = 12.sp,
                            color = PrimaryInk,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AppleStatusPill(
                        text = cloudSyncHealth.diagnosticState.name,
                        containerColor = statusBg,
                        contentColor = statusAccent
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = statusBg.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Next action: ${cloudSyncHealth.recommendedAction}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = PrimaryInk,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                // All 17 diagnostic telemetry fields
                DiagnosticInfoRow(
                    label = "1. Firebase Project ID",
                    value = cloudSyncHealth.projectId.ifBlank { "Unconfigured" },
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "2. Firestore Database",
                    value = "(default)",
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "3. Signed-in Email",
                    value = cloudSyncHealth.signedInEmail.ifBlank { "Signed out" },
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "4. Email Verified",
                    value = when {
                        !cloudSyncHealth.isGoogleSignedIn -> "N/A"
                        cloudSyncHealth.isEmailVerified -> "Verified"
                        else -> "Unverified"
                    },
                    valueColor = if (cloudSyncHealth.isEmailVerified) ForestGreen else CrimsonError
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "5. Firebase Auth UID",
                    value = firebaseAuthRoleState.uid?.ifBlank { "—" } ?: "—",
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "6. Resolved Role",
                    value = cloudSyncHealth.roleLabel,
                    valueColor = if (cloudSyncHealth.isRoleAuthorized) ForestGreen else AlertAmber
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "7. Directory Active Flag",
                    value = directoryActiveLabel,
                    valueColor = if (selfDirectoryRecord?.isActive == false) CrimsonError else PrimaryInk
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "8. Network & Transport",
                    value = "${if (cloudSyncHealth.isNetworkOnline) "Online" else "Offline"} • $networkTransport",
                    valueColor = if (cloudSyncHealth.isNetworkOnline) ForestGreen else AlertAmber
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "9. Active Listeners",
                    value = "${cloudSyncHealth.activeListenerCount}/12 active"
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "10. Snapshot Mode",
                    value = when {
                        cloudSyncHealth.hasServerConfirmedSnapshot && !cloudSyncHealth.isCacheOnlySnapshot -> "Server Confirmed"
                        cloudSyncHealth.activeListenerCount > 0 -> "Cache-Only (Awaiting Server)"
                        else -> "Inactive"
                    },
                    valueColor = if (cloudSyncHealth.hasServerConfirmedSnapshot) ForestGreen else AlertAmber
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "11. Last Server Read",
                    value = lastReadLabel,
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "12. Last Server Write",
                    value = lastWriteLabel,
                    isMono = true
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "13. Pending Outbox",
                    value = "${cloudSyncHealth.firestorePendingCount} pending",
                    valueColor = if (cloudSyncHealth.firestorePendingCount > 0) AlertAmber else ForestGreen
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "14. Failed Outbox",
                    value = "${cloudSyncHealth.firestoreFailedCount} failed",
                    valueColor = if (cloudSyncHealth.firestoreFailedCount > 0) CrimsonError else ForestGreen
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "15. Last Error & Code",
                    value = errorWithCodeLabel,
                    valueColor = if (errorWithCodeLabel != "None") CrimsonError else SecondaryMuted
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "16. Finance Sync Status",
                    value = "${cloudSyncHealth.financeSyncStatus.name} • ${cloudSyncHealth.financeDetail}",
                    valueColor = when (cloudSyncHealth.financeSyncStatus) {
                        FinanceSyncStatus.LIVE -> ForestGreen
                        FinanceSyncStatus.QUEUED -> AlertAmber
                        FinanceSyncStatus.FAILED -> CrimsonError
                    }
                )
                Spacer(modifier = Modifier.height(5.dp))
                DiagnosticInfoRow(
                    label = "17. Optional Drive / Sheets",
                    value = "Drive: ${cloudSyncHealth.driveIntegrationStatus.name} | Sheets: ${cloudSyncHealth.sheetsIntegrationStatus.name}",
                    valueColor = when {
                        cloudSyncHealth.driveIntegrationStatus == OptionalIntegrationStatus.CONFIGURED_ERROR ||
                            cloudSyncHealth.sheetsIntegrationStatus == OptionalIntegrationStatus.CONFIGURED_ERROR -> AlertAmber
                        else -> SecondaryMuted
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))

                // Interactive recovery actions (all >= 48.dp touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.recheckCloudConnection()
                            databaseStatusViewModel.refreshConnections()
                        },
                        enabled = !isTestingPing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreen,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_recheck_cloud_connection")
                    ) {
                        Text(
                            text = stringResource(R.string.sync_recheck_connection),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.refreshCloudAuthorizationStatus()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSurface,
                            contentColor = ForestGreen
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_refresh_cloud_authorization")
                    ) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.sync_refresh_authorization),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.retryFailedOutboxEvents()
                        },
                        enabled = failedOutboxEvents.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (failedOutboxEvents.isNotEmpty()) CrimsonError.copy(alpha = 0.45f) else HairlineBorder
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSurface,
                            contentColor = if (failedOutboxEvents.isNotEmpty()) CrimsonError else SecondaryMuted
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_retry_failed_outbox_events")
                    ) {
                        Text(
                            text = "${stringResource(R.string.sync_retry_failed_events)} (${failedOutboxEvents.size})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            showFailedEventsDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardSurface,
                            contentColor = PrimaryInk
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_view_failed_outbox_details")
                    ) {
                        Text(
                            text = stringResource(R.string.sync_view_failed_details),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 1.0C Admin-only One-Time Local-to-Cloud Migration Card with Read-Only Preview & Confirmation
        if (isAdminDevice) {
            item {
                CloudMigrationCard(
                    migrationState = cloudMigrationState,
                    isPreviewing = isPreviewingMigration,
                    canRunMigration = cloudSyncHealth.firebaseConfigured &&
                        !cloudSyncHealth.isPlaceholderConfig &&
                        cloudSyncHealth.isGoogleSignedIn &&
                        cloudSyncHealth.isEmailVerified &&
                        cloudSyncHealth.isRoleAuthorized,
                    onPreviewMigration = { viewModel.previewLocalToCloudMigration() },
                    onRequestStartMigration = { showConfirmMigrationDialog = true },
                    onRetryFailed = { viewModel.triggerOneTimeCloudMigration(retryFailedOnly = true) }
                )
            }
        }

        // 1.0 Persistent 24/7 Foreground Live Sync + Battery Exemption Card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LiveSyncHeartbeatStatusCard(liveSyncState = liveSyncState)
                KeepLiveSyncAlwaysActiveCard()
            }
        }

        // 1A. Always-Online Background Heartbeat Service & Watchdog Card (Firebase + Sheets + Drive)
        item {
            val isServiceActive = heartbeatSnapshot.isServiceRunning || cloudWatchdogState.isHeartbeatActive
            val heartbeatText = if (isServiceActive) {
                "Beat #${heartbeatSnapshot.beatCount} • ${heartbeatSnapshot.intervalSeconds}s"
            } else {
                "Standby"
            }
            val effectiveLastBeatMs = maxOf(heartbeatSnapshot.lastBeatAtMs, cloudWatchdogState.lastHeartbeatAtMs)
            val lastVerifiedLabel = if (effectiveLastBeatMs > 0L) {
                timeFormatter.format(Date(effectiveLastBeatMs))
            } else {
                "Pending"
            }
            val totalStreams = maxOf(cloudWatchdogState.totalListenerCount, 12)
            val activeStreams = maxOf(cloudWatchdogState.activeListenerCount, cloudSyncHealth.activeListenerCount)
            val streamsLabel = "$activeStreams/$totalStreams Live"
            val allStreamsHealthy = isFirestoreConnected &&
                activeStreams >= totalStreams &&
                heartbeatSnapshot.firebase.status == CloudServiceProbeStatus.ONLINE
            val isBusy = cloudWatchdogState.isRecovering || heartbeatSnapshot.isProbingNow

            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("always_online_watchdog_card"),
                borderColor = if (allStreamsHealthy) ForestGreen.copy(alpha = 0.35f) else HairlineBorder,
                contentPadding = 16.dp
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
                        AppleIconBadge(
                            icon = Icons.Outlined.CloudDone,
                            containerColor = if (allStreamsHealthy) SoftSage else AlertAmberBg,
                            iconTint = if (allStreamsHealthy) ForestGreen else AlertAmber,
                            badgeSize = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Cloud Heartbeat Background Service",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            Text(
                                text = "Periodic ${heartbeatSnapshot.intervalSeconds}s service + 15m WorkManager probe for Firebase, Sheets & Drive",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    AppleStatusPill(
                        text = when {
                            isBusy -> "PROBING"
                            heartbeatSnapshot.isServiceRunning -> "SERVICE LIVE"
                            allStreamsHealthy -> "ALWAYS ON"
                            else -> "STANDBY"
                        },
                        containerColor = if (isBusy || allStreamsHealthy) SoftSage else AlertAmberBg,
                        contentColor = if (isBusy || allStreamsHealthy) ForestGreen else AlertAmber,
                        modifier = Modifier.testTag("badge_heartbeat_service_state")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))

                // Per-service verified heartbeat probes (Firebase, Google Sheets, Google Drive)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeartbeatProbePill(
                        probe = heartbeatSnapshot.firebase,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("heartbeat_probe_firebase")
                    )
                    HeartbeatProbePill(
                        probe = heartbeatSnapshot.googleSheets,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("heartbeat_probe_sheets")
                    )
                    HeartbeatProbePill(
                        probe = heartbeatSnapshot.googleDrive,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("heartbeat_probe_drive")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Heartbeat", fontSize = 10.sp, color = SecondaryMuted)
                            Text(
                                text = heartbeatText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("12 Live Channels", fontSize = 10.sp, color = SecondaryMuted)
                            Text(
                                text = streamsLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (allStreamsHealthy) ForestGreen else PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Last Verified", fontSize = 10.sp, color = SecondaryMuted)
                            Text(
                                text = "$lastVerifiedLabel (${heartbeatSnapshot.firebase.latencyMs ?: pingLatency}ms)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Network: $networkTransport • Last Trigger: ${heartbeatSnapshot.lastTriggerReason} • Recoveries: ${cloudWatchdogState.consecutiveReconnectCount}",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        LiveSyncForegroundService.triggerForceReconnectAndFlush(
                            context = context,
                            reason = "SYNC_HEALTH_MANUAL_UI"
                        )
                        CloudHeartbeatService.triggerImmediateBeat(
                            context = context,
                            reason = "MANUAL_UI",
                            forceTokenRefresh = true
                        )
                        viewModel.ensureAllCloudServersOnline(
                            reason = "MANUAL",
                            forcePing = true,
                            forceTokenRefresh = true,
                            showFeedback = true
                        )
                        databaseStatusViewModel.refreshConnections()
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("btn_reconnect_all_cloud_servers")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = PureWhite,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Running Cloud Heartbeat...",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PureWhite
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CloudSync,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Run Heartbeat & Reconnect All Servers",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PureWhite
                        )
                    }
                }
            }
        }

        // 1B. Card: Google Sheets Apps Script Webhook (Zero OAuth)
        item {
            val hasWebhook = sheetWebhookUrl.isNotBlank()
            val wb = googleSheetsWorkbook
            val sheetsUi = remember(googleSheetsState, hasWebhook, isSheetSyncing) {
                resolveSheetsWebhookCardState(
                    sheetsState = googleSheetsState,
                    hasWebhook = hasWebhook,
                    isSheetSyncing = isSheetSyncing
                )
            }
            val isSheetsConnected = sheetsUi.isConnected
            val isSheetsWorking = sheetsUi.isWorking
            val isSheetsError = sheetsUi.isError

            var webhookDraft by remember(sheetWebhookUrl) { mutableStateOf(sheetWebhookUrl) }
            LaunchedEffect(sheetWebhookUrl) {
                if (sheetWebhookUrl.isNotBlank() && webhookDraft.isBlank()) {
                    webhookDraft = sheetWebhookUrl
                }
            }

            val sheetPillBg = when {
                isSheetsWorking -> SoftSage
                isSheetsError -> CrimsonErrorBg
                isSheetsConnected -> SoftSage
                else -> WarmOffWhite
            }
            val sheetPillText = when {
                isSheetsWorking -> ForestGreen
                isSheetsError -> CrimsonError
                isSheetsConnected -> ForestGreen
                else -> SecondaryMuted
            }
            val sheetPillLabel = sheetsUi.label

            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_google_sheets_ledger"),
                borderColor = when {
                    isSheetsError -> CrimsonError.copy(alpha = 0.45f)
                    isSheetsConnected -> ForestGreen.copy(alpha = 0.35f)
                    else -> HairlineBorder
                },
                contentPadding = 16.dp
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
                        AppleIconBadge(
                            icon = Icons.Outlined.TableChart,
                            containerColor = when {
                                isSheetsError -> CrimsonErrorBg
                                isSheetsConnected -> SoftSage
                                else -> WarmOffWhite
                            },
                            iconTint = when {
                                isSheetsError -> CrimsonError
                                isSheetsConnected -> ForestGreen
                                else -> SecondaryMuted
                            },
                            badgeSize = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Google Sheets Webhook (Zero OAuth)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    AppleStatusPill(
                        text = sheetPillLabel,
                        containerColor = sheetPillBg,
                        contentColor = sheetPillText,
                        modifier = Modifier.testTag("pill_google_sheets_status")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))

                DiagnosticInfoRow(
                    label = "Mode",
                    value = "Direct Apps Script JSON POST (No OAuth / No Blocked Error)"
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Sync Pipeline",
                    value = "Orders, Cash & Stock Outbox -> Webhook -> Sheet"
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Synced Orders",
                    value = "${syncedSheetOrderIds.size} of ${orders.size} mirrored",
                    valueColor = if (isSheetsConnected) ForestGreen else PrimaryInk
                )

                if (isSheetsError && !sheetsUi.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = sheetsUi.errorMessage,
                        fontSize = 11.5.sp,
                        color = CrimsonError,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("txt_google_sheets_error")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (!isAdminDevice) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (hasWebhook) {
                                "Apps Script Webhook configured • Orders and cash collections mirror automatically without Google OAuth."
                            } else {
                                "Optional Webhook not set • Live Firestore sync stays active across all devices with zero login barriers."
                            },
                            fontSize = 11.5.sp,
                            color = SecondaryMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = webhookDraft,
                        onValueChange = { webhookDraft = it },
                        label = { Text("Google Apps Script Web App URL (sheetWebhookUrl)") },
                        placeholder = { Text("https://script.google.com/macros/s/.../exec", color = SecondaryMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_sheet_webhook_url")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Leave blank to skip Google Sheets sync silently without any popup or error.",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                viewModel.saveSheetWebhookUrl(webhookDraft)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardSurface,
                                contentColor = ForestGreen
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_save_sheet_webhook")
                        ) {
                            Text("Save URL", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                if (webhookDraft.isNotBlank()) {
                                    viewModel.testAndSyncSheetWebhookNow(webhookDraft)
                                }
                            },
                            enabled = !isSheetsWorking && webhookDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(if (hasWebhook) "btn_sync_google_sheets" else "btn_connect_google_sheets")
                        ) {
                            if (isSheetsWorking) {
                                CircularProgressIndicator(
                                    color = PureWhite,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Syncing...", color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.CloudSync,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Test & Sync",
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (wb != null && wb.spreadsheetUrl.isNotBlank() && wb.spreadsheetUrl.contains("docs.google.com")) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(wb.spreadsheetUrl))
                                    context.startActivity(intent)
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardSurface,
                                contentColor = ForestGreen
                            ),
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_google_sheet_url")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open Google Sheet", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open Sheet", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 1C. Card: Google Drive Cloud Auto-Backup & In-App Restore
        item {
            GoogleDriveBackupCard(
                driveState = googleDriveState,
                revisions = driveBackupRevisions,
                isWorking = isDriveWorking,
                autoBackupEnabled = autoBackupEnabled,
                lastRestoreReport = lastRestoreReport,
                onConnectWorkspace = onConnectGoogleDrive,
                onBackupNow = { viewModel.backupToGoogleDriveNow() },
                onRefreshRevisions = { viewModel.refreshDriveBackupsList() },
                onOpenDriveFolder = { url ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        context.startActivity(intent)
                    }
                },
                onToggleAutoBackup = { enabled -> viewModel.setAutoBackupEnabled(enabled) },
                onRestoreRevision = { revision -> viewModel.restoreBackupFromGoogleDrive(revision) },
                onDeleteRevision = { revision -> viewModel.deleteDriveBackupRevision(revision) },
                onExportLocalBackup = { viewModel.triggerBackupExport(context) },
                isOAuthDisabledInPinMode = !isFirebaseSignedIn,
                isAdminDevice = isAdminDevice
            )
        }

        // 2. Card: Firebase Firestore Live Engine
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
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
                        AppleIconBadge(
                            icon = Icons.Outlined.CloudDone,
                            containerColor = if (isFirestoreConnected) SoftSage else AlertAmberBg,
                            iconTint = if (isFirestoreConnected) ForestGreen else AlertAmber,
                            badgeSize = 36.dp,
                            iconSize = 19.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Firebase Firestore Realtime Channel",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    AppleStatusPill(
                        text = when (cloudSyncHealth.diagnosticState) {
                            CloudDiagnosticState.NOT_CONFIGURED -> "NOT CONFIGURED"
                            CloudDiagnosticState.SIGN_IN_REQUIRED -> "SIGN-IN REQ"
                            CloudDiagnosticState.EMAIL_NOT_VERIFIED -> "VERIFY EMAIL"
                            CloudDiagnosticState.NOT_AUTHORIZED -> "NOT AUTHORIZED"
                            CloudDiagnosticState.CONNECTING -> "CONNECTING"
                            CloudDiagnosticState.CACHE_ONLY -> "CACHE ONLY"
                            CloudDiagnosticState.DEGRADED -> "DEGRADED"
                            CloudDiagnosticState.OFFLINE -> "OFFLINE"
                            CloudDiagnosticState.LIVE ->
                                if (pingLatency in 1L..999L) "HEALTHY" else "LIVE"
                        },
                        containerColor = if (isFirestoreConnected) SoftSage else AlertAmberBg,
                        contentColor = if (isFirestoreConnected) ForestGreen else AlertAmber,
                        modifier = Modifier.testTag("pill_firestore_channel_state")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(12.dp))

                DiagnosticInfoRow(
                    label = "Firestore Database",
                    value = "Cloud Firestore (default)",
                    isMono = true
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Round-Trip Duplex Ping",
                    value = "$pingLatency ms (Optimal < 100ms)",
                    valueColor = if (pingLatency < 1000L) ForestGreen else AlertAmber
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Active Duplex Listeners",
                    value = "${cloudSyncHealth.activeListenerCount}/12 Active (all operational streams)"
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Network Auto-Reconnect",
                    value = "$networkTransport • 4G/Wi-Fi Instant",
                    valueColor = if (networkTransport == "Offline") AlertAmber else ForestGreen
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Multi-Device Delivery",
                    value = "Instant silent updates without interruption"
                )
                Spacer(modifier = Modifier.height(6.dp))
                DiagnosticInfoRow(
                    label = "Security Rules",
                    value = "Zero-trust role & verified email rules enforced"
                )
            }
        }

        // 3. Card: Multi-Device Consistency Health
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(
                        icon = Icons.Outlined.Devices,
                        containerColor = SoftSage,
                        iconTint = ForestGreen,
                        badgeSize = 36.dp,
                        iconSize = 19.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Multi-Device Data Consistency Guarantee",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "• Idempotent Deduplication: Prevents double-billing even if two devices submit at the exact same second.\n" +
                        "• Automatic Background Ingestion: New orders and price adjustments update local tables without freezing ongoing cart entries.\n" +
                        "• 4G / Wi-Fi Auto-Reconnect: Immediately re-establishes sockets and flushes pending Room outbox mutations during route handoffs.",
                    fontSize = 12.sp,
                    color = SecondaryMuted,
                    lineHeight = 18.sp
                )
            }
        }

        // 5B. Diagnostic Health State Transitions (LIVE <-> DEGRADED <-> OFFLINE)
        item {
            val transitions by com.example.data.service.CloudSyncTelemetryStore.healthTransitions.collectAsStateWithLifecycle()
            if (transitions.isNotEmpty()) {
                AppleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_health_transitions"),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Health State Transitions",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "${transitions.size} logged",
                            fontSize = 11.sp,
                            color = SecondaryMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    transitions.take(8).forEachIndexed { idx, ev ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = HairlineBorder,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                        val tsText = remember(ev.timestampMs) { timeFormatter.format(Date(ev.timestampMs)) }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${ev.previousState} → ${ev.newState}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (ev.newState) {
                                        "LIVE" -> ForestGreen
                                        "OFFLINE" -> AlertAmber
                                        else -> CrimsonError
                                    }
                                )
                                Text(
                                    text = tsText,
                                    fontSize = 10.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                            Text(
                                text = ev.reason,
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOfNotNull(
                                ev.errorCode?.let { "Code: $it" },
                                ev.recoveryResult?.let { "Result: $it" }
                            ).joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    fontSize = 10.5.sp,
                                    color = PrimaryInk.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Header for Recent Latency & Sync Event Logs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Sync Latency & Event Logs",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Text(
                    text = "${syncLogs.size} recent events",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        // 7. List of sync log events
        if (syncLogs.isEmpty()) {
            item {
                AppleCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 16.dp
                ) {
                    Text(
                        text = "No sync events recorded yet. Perform an action (e.g. submit order, change product rate) or tap 'Test Connection Ping'.",
                        fontSize = 12.5.sp,
                        color = SecondaryMuted
                    )
                }
            }
        } else {
            items(syncLogs, key = { it.id }) { logItem ->
                SyncLogCard(logItem = logItem, timeFormatter = timeFormatter)
            }
        }

        item {
            Text(
                text = "VJ Agency v${BuildConfig.VERSION_NAME} • Firestore Live + Google Sheets + Drive Auto-Backup",
                fontSize = 11.sp,
                color = SecondaryMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag("text_app_version_footer")
            )
        }
    }

    if (showFailedEventsDialog) {
        FailedOutboxEventsDialog(
            failedEvents = failedOutboxEvents,
            onDismiss = { showFailedEventsDialog = false },
            onRetryAll = {
                showFailedEventsDialog = false
                viewModel.retryFailedOutboxEvents()
            }
        )
    }

    cloudMigrationPreview?.let { previewSummary ->
        MigrationPreviewDialog(
            summary = previewSummary,
            onDismiss = { viewModel.clearMigrationPreview() },
            onProceedToMigrate = {
                viewModel.clearMigrationPreview()
                showConfirmMigrationDialog = true
            }
        )
    }

    if (showConfirmMigrationDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmMigrationDialog = false },
            title = { Text(stringResource(R.string.sync_confirm_migration_title)) },
            text = { Text(stringResource(R.string.sync_confirm_migration_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmMigrationDialog = false
                        viewModel.triggerOneTimeCloudMigration(retryFailedOnly = false)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_confirm_migration_start")
                ) {
                    Text(stringResource(R.string.sync_start_migration))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmMigrationDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            modifier = Modifier.testTag("dialog_confirm_cloud_migration")
        )
    }
}

@Composable
fun DiagnosticInfoRow(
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
            textAlign = TextAlign.End,
            fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
fun SyncLogCard(
    logItem: SyncLogItem,
    timeFormatter: SimpleDateFormat
) {
    val isOutbound = logItem.eventType.startsWith("OUTBOUND")
    val isInbound = logItem.eventType.startsWith("INBOUND")
    val isPing = logItem.eventType == "PING_TEST"

    val badgeColor = when {
        isOutbound || isInbound -> ForestGreen
        isPing -> AlertAmber
        else -> PrimaryInk
    }

    val badgeBg = when {
        isOutbound || isInbound -> SoftSage
        isPing -> AlertAmberBg
        else -> WarmOffWhite
    }

    AppleCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 12.dp,
        contentPadding = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = logItem.eventType,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = timeFormatter.format(Date(logItem.timestamp)),
                        fontSize = 10.sp,
                        color = SecondaryMuted,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "• ${logItem.source}",
                        fontSize = 10.sp,
                        color = SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = logItem.details,
                    fontSize = 12.sp,
                    color = PrimaryInk,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = if (logItem.latencyMs < 100) SoftSage else AlertAmberBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Text(
                    text = "${logItem.latencyMs}ms",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (logItem.latencyMs < 100) ForestGreen else AlertAmber,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun HeartbeatProbePill(
    probe: CloudServiceProbeResult,
    modifier: Modifier = Modifier
) {
    val (bgColor, borderColor, accentColor) = when (probe.status) {
        CloudServiceProbeStatus.ONLINE -> Triple(SoftSage, ForestGreen.copy(alpha = 0.25f), ForestGreen)
        CloudServiceProbeStatus.DEGRADED -> Triple(AlertAmberBg, AlertAmber.copy(alpha = 0.25f), AlertAmber)
        CloudServiceProbeStatus.OFFLINE -> Triple(CrimsonErrorBg, CrimsonError.copy(alpha = 0.25f), CrimsonError)
        CloudServiceProbeStatus.STANDBY -> Triple(SoftSage, HairlineBorder, ForestGreen)
        CloudServiceProbeStatus.UNCONFIGURED -> Triple(WarmOffWhite, HairlineBorder, SecondaryMuted)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = probe.serviceName,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = probe.latencyMs?.let { "${probe.status.label} • ${it}ms" } ?: probe.status.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CloudMigrationCard(
    migrationState: CloudMigrationState,
    isPreviewing: Boolean,
    canRunMigration: Boolean,
    onPreviewMigration: () -> Unit,
    onRequestStartMigration: () -> Unit,
    onRetryFailed: () -> Unit
) {
    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_cloud_migration"),
        contentPadding = 16.dp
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
                AppleIconBadge(
                    icon = Icons.Outlined.CloudUpload,
                    containerColor = SoftSage,
                    iconTint = ForestGreen,
                    badgeSize = 36.dp,
                    iconSize = 19.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "One-Time Local -> Cloud Migration",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Preview or upload missing local Room records to Cloud Firestore safely (preserves newer cloud docs & stock).",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            }
        }

        if (migrationState.totalCollections > 0 || migrationState.errorMessage != null) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = HairlineBorder)
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (migrationState.isRunning && migrationState.totalCollections > 0) {
            val fraction = migrationState.completedCollections.toFloat() / migrationState.totalCollections.coerceAtLeast(1)
            LinearProgressIndicator(
                progress = { fraction },
                color = ForestGreen,
                trackColor = SoftSage,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Migrating ${migrationState.currentCollection} (${migrationState.completedCollections}/${migrationState.totalCollections})...",
                fontSize = 11.5.sp,
                color = ForestGreen,
                fontWeight = FontWeight.Medium
            )
        } else if (migrationState.completedAtMs != null) {
            Text(
                text = "Uploaded: ${migrationState.totalUploaded} • Skipped newer: ${migrationState.totalSkippedRemoteNewer} • Failed: ${migrationState.totalFailed}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (migrationState.totalFailed > 0) CrimsonError else ForestGreen
            )
        }

        if (!migrationState.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = migrationState.errorMessage,
                fontSize = 11.5.sp,
                color = CrimsonError
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                AppSoundEffectManager.playClick()
                onPreviewMigration()
            },
            enabled = canRunMigration && !isPreviewing && !migrationState.isRunning,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, HairlineBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CardSurface,
                contentColor = ForestGreen
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("btn_preview_cloud_migration")
        ) {
            if (isPreviewing) {
                CircularProgressIndicator(
                    color = ForestGreen,
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Scanning local & cloud records...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Text(
                    text = stringResource(R.string.sync_preview_migration),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onRequestStartMigration()
                },
                enabled = canRunMigration && !migrationState.isRunning,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("btn_run_cloud_migration")
            ) {
                if (migrationState.isRunning) {
                    CircularProgressIndicator(
                        color = PureWhite,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Migrating...", color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (canRunMigration) stringResource(R.string.sync_start_migration) else "Sign in Admin Google First",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (migrationState.totalFailed > 0 && !migrationState.isRunning) {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onRetryFailed()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_retry_cloud_migration")
                ) {
                    Text("Retry Failed", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FailedOutboxEventsDialog(
    failedEvents: List<SyncOutboxEntity>,
    onDismiss: () -> Unit,
    onRetryAll: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Failed Outbox Events (${failedEvents.size})") },
        text = {
            if (failedEvents.isEmpty()) {
                Text(
                    text = "No failed outbox events currently recorded.",
                    fontSize = 13.sp,
                    color = SecondaryMuted
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(failedEvents, key = { it.id }) { event ->
                        Surface(
                            color = CrimsonErrorBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${event.eventType} • ${event.entityId}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PrimaryInk
                                )
                                Text(
                                    text = "Retries: ${event.retryCount} • Channel: ${event.firestoreStatus}",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )
                                if (!event.lastError.isNullOrBlank()) {
                                    Text(
                                        text = event.lastError,
                                        fontSize = 11.sp,
                                        color = CrimsonError
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (failedEvents.isNotEmpty()) {
                Button(
                    onClick = onRetryAll,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.sync_retry_failed_events))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close")
            }
        },
        modifier = Modifier.testTag("dialog_failed_outbox_events")
    )
}

@Composable
private fun MigrationPreviewDialog(
    summary: CloudMigrationPreviewSummary,
    onDismiss: () -> Unit,
    onProceedToMigrate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Local-to-Cloud Migration Preview") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Text(
                        text = "Total Local: ${summary.totalLocal} • New to Upload: ${summary.totalNewToUpload} • Matching: ${summary.totalMatchingUpToDate} • Conflicts: ${summary.totalConflicting}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = HairlineBorder)
                }
                items(summary.collections, key = { it.collectionName }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.collectionName,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = PrimaryInk,
                            modifier = Modifier.weight(0.52f)
                        )
                        Text(
                            text = "L:${item.localCount} +${item.newToUploadCount} =${item.matchingUpToDateCount} !${item.conflictingCount}",
                            fontSize = 11.sp,
                            color = if (item.conflictingCount > 0) AlertAmber else SecondaryMuted,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.48f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onProceedToMigrate,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.sync_start_migration))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close")
            }
        },
        modifier = Modifier.testTag("dialog_migration_preview")
    )
}



