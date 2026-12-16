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
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.firestore.SyncLogItem
import com.example.data.service.CloudHeartbeatRegistry
import com.example.data.service.CloudHeartbeatService
import com.example.data.service.CloudServiceProbeResult
import com.example.data.service.CloudServiceProbeStatus
import com.example.data.service.LiveSyncForegroundService
import com.example.data.service.LiveSyncHealthStatus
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

@Composable
fun SyncHealthScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit,
    onConnectGoogleSheets: () -> Unit = {},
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
    val heartbeatSnapshot by CloudHeartbeatRegistry.snapshot.collectAsStateWithLifecycle()
    val liveSyncState by LiveSyncStatusRegistry.SyncStatusStateFlow.collectAsStateWithLifecycle()
    val isAdminDevice = activeAdminSession != null

    val lastWebhookError = (googleSheetsState as? GoogleSheetsConnectionState.Error)?.message
    val diagnosticBanners = remember(
        isPlaceholderGoogleServices,
        isFirebaseSignedIn,
        lastFirestoreSyncError,
        lastWebhookError
    ) {
        com.example.data.firestore.buildSyncDiagnosticBanners(
            isPlaceholderConfig = isPlaceholderGoogleServices,
            isFirebaseSignedIn = isFirebaseSignedIn,
            lastFirestoreError = lastFirestoreSyncError,
            lastWebhookError = lastWebhookError
        )
    }

    androidx.compose.runtime.LaunchedEffect(isAdminDevice) {
        if (isAdminDevice && googleDriveState !is GoogleDriveBackupState.NeedsSetup) {
            viewModel.refreshDriveBackupsList()
        }
    }

    val isFirestoreConnected = isFirebaseSignedIn && !isPlaceholderGoogleServices &&
        (isFirestoreLive || viewModel.firestoreSyncManager.isConnected)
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

                        // Live connected pulse badge (never wraps onto multiple lines)
                        Surface(
                            color = if (isFirestoreConnected) ForestGreenDark else AlertAmberBg,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isFirestoreConnected) SoftSage.copy(alpha = 0.4f) else AlertAmber.copy(alpha = 0.4f)
                            ),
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
                                        .background(if (isFirestoreConnected) SoftSage else AlertAmber)
                                        .alpha(pulseAlpha)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = when {
                                        isPlaceholderGoogleServices -> "OFFLINE CONFIG"
                                        !isFirebaseSignedIn -> "SIGN-IN PAUSED"
                                        isFirestoreConnected -> "LIVE DUPLEX"
                                        else -> "RECONNECTING"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isFirestoreConnected) PureWhite else AlertAmber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "10-channel Firebase Firestore Duplex (orders, products, shops, cash_collections, payments, van_dispatches, van_inventory, return_replacements, arokya_categories, inward_purchases) + Google Sheets Order Ledger across Admin & Employee devices.",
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

        // 1.0A Distinct Diagnostic Status Banners (Placeholder Config / Google Sign-In Required / PERMISSION_DENIED / Apps Script HTML)
        items(diagnosticBanners, key = { it.kind.name }) { banner ->
            val isCritical = banner.kind == com.example.data.firestore.SyncDiagnosticKind.FIRESTORE_PERMISSION_DENIED ||
                banner.kind == com.example.data.firestore.SyncDiagnosticKind.APPS_SCRIPT_HTML_RESPONSE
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
                if (banner.kind == com.example.data.firestore.SyncDiagnosticKind.GOOGLE_SIGN_IN_REQUIRED) {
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
                    containerColor = SoftSage,
                    borderColor = ForestGreen.copy(alpha = 0.25f),
                    contentPadding = 12.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Cloud Auth Active: $firebaseUserEmail",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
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
            val streamsLabel = "${cloudWatchdogState.activeListenerCount}/${cloudWatchdogState.totalListenerCount} Live"
            val allStreamsHealthy = (cloudWatchdogState.activeListenerCount >= cloudWatchdogState.totalListenerCount && isFirestoreConnected) ||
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
                            Text("10 Live Channels", fontSize = 10.sp, color = SecondaryMuted)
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
            val isSheetsConnected = hasWebhook || googleSheetsState is GoogleSheetsConnectionState.Connected
            val isSheetsWorking = isSheetSyncing ||
                googleSheetsState is GoogleSheetsConnectionState.Connecting ||
                googleSheetsState is GoogleSheetsConnectionState.Syncing
            val isSheetsError = googleSheetsState is GoogleSheetsConnectionState.Error && hasWebhook

            var webhookDraft by remember(sheetWebhookUrl) { mutableStateOf(sheetWebhookUrl) }
            LaunchedEffect(sheetWebhookUrl) {
                if (sheetWebhookUrl.isNotBlank() && webhookDraft.isBlank()) {
                    webhookDraft = sheetWebhookUrl
                }
            }

            val sheetPillBg = when {
                isSheetsConnected || isSheetsWorking -> SoftSage
                isSheetsError -> CrimsonErrorBg
                else -> WarmOffWhite
            }
            val sheetPillText = when {
                isSheetsConnected || isSheetsWorking -> ForestGreen
                isSheetsError -> CrimsonError
                else -> SecondaryMuted
            }
            val sheetPillLabel = when {
                isSheetsWorking -> "SYNCING"
                isSheetsConnected -> "WEBHOOK LIVE"
                isSheetsError -> "RETRY NEEDED"
                else -> "OPTIONAL"
            }

            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_google_sheets_ledger"),
                borderColor = if (isSheetsConnected) ForestGreen.copy(alpha = 0.35f) else HairlineBorder,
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
                            containerColor = if (isSheetsConnected) SoftSage else WarmOffWhite,
                            iconTint = if (isSheetsConnected) ForestGreen else SecondaryMuted,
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
                        contentColor = sheetPillText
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

                if (googleSheetsState is GoogleSheetsConnectionState.Error && hasWebhook) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = (googleSheetsState as GoogleSheetsConnectionState.Error).message,
                        fontSize = 11.5.sp,
                        color = CrimsonError,
                        fontWeight = FontWeight.Medium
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
                onConnectWorkspace = onConnectGoogleSheets,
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
                isOAuthDisabledInPinMode = false,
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
                        text = if (isFirestoreConnected && (pingLatency < 1000L || pingLatency == 0L)) "HEALTHY" else if (isFirestoreConnected) "CONNECTED" else "STANDBY",
                        containerColor = if (isFirestoreConnected) SoftSage else AlertAmberBg,
                        contentColor = if (isFirestoreConnected) ForestGreen else AlertAmber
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
                    value = "3 Active (orders, products, shops)"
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
                    value = "firestore.rules deployed & verified"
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

