package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.CashAndRoutePdfExportDialog
import com.example.ui.components.ReportExportDialog
import com.example.ui.components.ResponsiveThreeItemStrip
import com.example.ui.components.ResponsiveTwoPaneRow
import com.example.ui.components.ThemeModeAppearanceCard
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.KpiNumberMediumStyle
import com.example.ui.theme.LightCrimsonError
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.WarmOffWhite
import com.example.ui.theme.agencyColors
import com.example.util.CashAndRouteReportScope
import com.example.util.ReportGeneratorEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StaffProfileScreen(
    viewModel: AgencyViewModel,
    onLogout: () -> Unit,
    onSignInGoogle: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onDisconnectGoogle: () -> Unit = {}
) {
    val context = LocalContext.current
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()
    val isFirebaseCloudSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()
    val isCloudSignInInProgress by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val isCloudEmailVerifiedForSync by viewModel.isCloudEmailVerifiedForSync.collectAsStateWithLifecycle()
    val selfAccessRequest by viewModel.selfAccessRequest.collectAsStateWithLifecycle()
    val restoreStatus by viewModel.restoreStatus.collectAsStateWithLifecycle()
    val isRestoringFromCloud by viewModel.isRestoringFromCloud.collectAsStateWithLifecycle()
    val showFreshInstallRestorePrompt by viewModel.showFreshInstallRestorePrompt.collectAsStateWithLifecycle()
    val unsyncedPendingCount by viewModel.unsyncedPendingCount.collectAsStateWithLifecycle()
    val otherStaffUnsyncedCount by viewModel.otherStaffUnsyncedCount.collectAsStateWithLifecycle()
    val selectedRestoreDateRange by viewModel.selectedRestoreDateRange.collectAsStateWithLifecycle()

    var showSwitchPinDialog by remember { mutableStateOf(false) }
    var showLogoutUnsyncedDialog by remember { mutableStateOf(false) }
    var switchPinInput by remember { mutableStateOf("") }
    var switchPinError by remember { mutableStateOf<String?>(null) }
    var requestRoleInput by remember { mutableStateOf("STAFF") }
    var requestNoteInput by remember { mutableStateOf("") }

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val todayStr = remember(dateFormatter) { dateFormatter.format(Date()) }
    val myTodayOrders = remember(orders, currentUser.id, todayStr, dateFormatter) {
        orders.filter {
            it.staffId == currentUser.id &&
                dateFormatter.format(Date(it.createdAt)) == todayStr
        }
    }
    val myTodayCash = remember(myTodayOrders) { myTodayOrders.sumOf { it.totalAmount } }
    var showUniversalExportDialog by remember { mutableStateOf(false) }
    var activeUniversalReportPayload by remember { mutableStateOf<ReportGeneratorEngine.ReportPayload?>(null) }
    var showCashRoutePdfDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Executive Header Card
        item {
            AppleCard(
                containerColor = MaterialTheme.agencyColors.topBarContainer,
                borderColor = MaterialTheme.agencyColors.topBarContainer,
                contentPadding = 20.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = PureWhite.copy(alpha = 0.16f),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.AccountCircle,
                                contentDescription = "Staff Profile Avatar",
                                tint = PureWhite,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = currentUser.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    AppleStatusPill(
                        text = "DELIVERY EXECUTIVE • ${currentUser.role.name}",
                        containerColor = PureWhite.copy(alpha = 0.16f),
                        contentColor = PureWhite
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Route, contentDescription = null, tint = PureWhite.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentUser.route,
                            fontSize = 13.sp,
                            color = PureWhite.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // Editable My Details Card
        item {
            val profileDetailsVersion by viewModel.profileDetailsVersion.collectAsStateWithLifecycle()
            val savedDetails = remember(currentUser.id, profileDetailsVersion) {
                viewModel.getLocalProfileDetails(currentUser)
            }
            var fullNameInput by remember(currentUser.id, savedDetails.displayName) { mutableStateOf(savedDetails.displayName) }
            var phoneInput by remember(currentUser.id, savedDetails.phone) { mutableStateOf(savedDetails.phone) }
            var emergencyInput by remember(currentUser.id, savedDetails.emergencyContact) { mutableStateOf(savedDetails.emergencyContact) }
            var addressNoteInput by remember(currentUser.id, savedDetails.addressNote) { mutableStateOf(savedDetails.addressNote) }

            AppleCard(modifier = Modifier.fillMaxWidth().testTag("staff_my_details_card")) {
                Text(
                    text = "My Details",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = fullNameInput,
                    onValueChange = { fullNameInput = it },
                    label = { Text("Full Name / Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = emergencyInput,
                    onValueChange = { emergencyInput = it },
                    label = { Text("Alternate / Emergency Contact") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = addressNoteInput,
                    onValueChange = { addressNoteInput = it },
                    label = { Text("Address / Note") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Route: ${currentUser.route} • Role: ${currentUser.role.name} • ${if (currentUser.isActive) "Active" else "Blocked"}",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.updateProfileDetails(
                            displayName = fullNameInput,
                            phone = phoneInput,
                            emergencyContact = emergencyInput,
                            addressNote = addressNoteInput
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Save My Details", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }

        // Cloud Sync Account Card
        item {
            val expectedEmail = currentUser.email.trim().lowercase()
            val signedEmail = firebaseUserEmail.trim().lowercase()
            val isMatched = isFirebaseCloudSignedIn && expectedEmail.isNotBlank() && signedEmail == expectedEmail
            val isUnregistered = isFirebaseCloudSignedIn &&
                firebaseAuthRoleState.role == com.example.ui.auth.FirebaseAuthenticatedRole.UNREGISTERED_EMAIL

            AppleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("staff_cloud_sync_account_card")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Shield, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cloud Sync Account",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                !isFirebaseCloudSignedIn -> "Not connected — sign in with Google for live sync"
                                isUnregistered -> "Unregistered Gmail: $signedEmail"
                                expectedEmail.isNotBlank() && !isMatched -> "Mismatch: signed in as $signedEmail (expected $expectedEmail)"
                                else -> "Connected: ${firebaseUserEmail.ifBlank { expectedEmail }}"
                            },
                            fontSize = 12.sp,
                            color = if (isMatched) ForestGreen else SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!isFirebaseCloudSignedIn) {
                    Button(
                        onClick = onSignInGoogle,
                        enabled = !isCloudSignInInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_staff_profile_google_signin")
                    ) {
                        Text(
                            text = if (isCloudSignInInProgress) "Signing in..." else "Sign in with Google",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                switchPinInput = ""
                                switchPinError = null
                                showSwitchPinDialog = true
                            },
                            enabled = !isCloudSignInInProgress,
                            border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_staff_profile_switch_google")
                        ) {
                            Text("Switch Account", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                        OutlinedButton(
                            onClick = onDisconnectGoogle,
                            border = BorderStroke(1.dp, LightCrimsonError.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_staff_profile_disconnect_google")
                        ) {
                            Text("Disconnect", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = LightCrimsonError)
                        }
                    }

                    if (isUnregistered) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = when (selfAccessRequest?.status) {
                                "PENDING" -> "Access Request Pending Admin Approval"
                                "REJECTED" -> "Access Request Rejected — You may re-submit"
                                else -> "Request Access from Admin"
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("STAFF", "ADMIN").forEach { roleOpt ->
                                androidx.compose.material3.FilterChip(
                                    selected = requestRoleInput == roleOpt,
                                    onClick = { requestRoleInput = roleOpt },
                                    label = { Text(roleOpt, fontSize = 12.sp) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        androidx.compose.material3.OutlinedTextField(
                            value = requestNoteInput,
                            onValueChange = { requestNoteInput = it },
                            label = { Text("Optional Note (Route / Phone)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.submitAccessRequest(requestRoleInput, requestNoteInput)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (selfAccessRequest?.status == "PENDING") "Update Request" else "Request Access",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Data Backup & Restore (Employee Route-Scoped)
        item {
            val isVerifiedEmployeeCloud = isFirebaseCloudSignedIn && isCloudEmailVerifiedForSync
            val restoreDateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

            AppleCard(modifier = Modifier.fillMaxWidth().testTag("staff_data_backup_restore_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Shield, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Data Backup & Restore",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val statusText = when {
                            isRestoringFromCloud -> "Restoring route data from cloud..."
                            restoreStatus.lastRestoredAtMs > 0L ->
                                "${restoreStatus.summaryText} (${restoreDateFmt.format(Date(restoreStatus.lastRestoredAtMs))})"
                            else -> "Not restored yet"
                        }
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            color = if (restoreStatus.lastRestoredAtMs > 0L) ForestGreen else SecondaryMuted
                        )
                    }
                }

                if (showFreshInstallRestorePrompt && isVerifiedEmployeeCloud) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = SoftSage.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Previous cloud data found — Restore your shops, numbers & history now?",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.restoreRoleScopedDataNow() },
                                    enabled = !isRestoringFromCloud,
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                ) {
                                    Text("Restore Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.dismissFreshInstallRestorePrompt() },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                ) {
                                    Text("Dismiss", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (restoreStatus.failedCollections.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Partial warning: ${restoreStatus.failedCollections.joinToString(", ")}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (unsyncedPendingCount > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = com.example.ui.theme.AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, com.example.ui.theme.AlertAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().testTag("staff_unsynced_warning_banner")
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "$unsyncedPendingCount unsynced bills/records pending — upload before logging out or uninstalling.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            if (otherStaffUnsyncedCount > 0) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "$otherStaffUnsyncedCount pending offline records belong to another employee on this shared van phone and are preserved safely.",
                                    fontSize = 11.sp,
                                    color = SecondaryMuted
                                )
                            }
                        }
                    }
                } else if (otherStaffUnsyncedCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "$otherStaffUnsyncedCount offline records from another employee are preserved safely in local storage.",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "History Restore Range",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.example.data.firestore.RestoreDateRange.entries.forEach { range ->
                        val selected = selectedRestoreDateRange == range
                        OutlinedButton(
                            onClick = { viewModel.setRestoreDateRange(range) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (selected) ForestGreen else HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) SoftSage.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                                contentColor = if (selected) ForestGreen else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = range.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (selectedRestoreDateRange == com.example.data.firestore.RestoreDateRange.ALL_TIME) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Note: All Time uses more daily Firestore reads on Spark plan.",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.restoreRoleScopedDataNow() },
                        enabled = isVerifiedEmployeeCloud && !isRestoringFromCloud,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text(
                            text = if (isRestoringFromCloud) "Restoring..." else "Restore My Route Data",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.backupPendingDataNow() },
                        enabled = isVerifiedEmployeeCloud && !isRestoringFromCloud,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text("Backup / Push Unsynced Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (!isVerifiedEmployeeCloud) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect your assigned Google account above to restore your route data.",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            }
        }

        // Appearance / Theme Mode Switcher
        item {
            ThemeModeAppearanceCard(
                selectedMode = currentThemeMode,
                onModeSelected = { mode -> ThemePreferenceManager.setThemeMode(context, mode) }
            )
        }

        // Today's Performance Summary
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Today's Delivery Activity",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                ResponsiveTwoPaneRow(
                    spacing = 12.dp,
                    first = { mod ->
                        Column(modifier = mod) {
                            Text(
                                text = "Bills Completed",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${myTodayOrders.size} Orders",
                                style = KpiNumberMediumStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    second = { mod ->
                        Column(modifier = mod) {
                            Text(
                                text = "Cash Collected",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%,.2f", myTodayCash)}",
                                style = KpiNumberMediumStyle,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        }

        // Route Reports & Official Downloads Card
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth().testTag("staff_reports_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(icon = Icons.Outlined.Description)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "My Route Reports & Downloads",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Export official PDF or Excel summaries",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = { showCashRoutePdfDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_staff_export_cash_route_pdf")
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Daily Cash Closing & Route PDF",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                ResponsiveThreeItemStrip(
                    spacing = 8.dp,
                    first = { mod ->
                        Button(
                            onClick = {
                                activeUniversalReportPayload = ReportGeneratorEngine.buildOrdersReportPayload(orders, currentUser)
                                showUniversalExportDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_orders")
                        ) {
                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sales", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    second = { mod ->
                        Button(
                            onClick = {
                                val collections = viewModel.cashCollections.value
                                activeUniversalReportPayload = ReportGeneratorEngine.buildCollectionsReportPayload(collections, currentUser)
                                showUniversalExportDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_collections")
                        ) {
                            Icon(Icons.Outlined.Payments, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cash", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PureWhite, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    third = { mod ->
                        OutlinedButton(
                            onClick = {
                                val products = viewModel.products.value
                                activeUniversalReportPayload = ReportGeneratorEngine.buildProductCatalogReportPayload(products, currentUser)
                                showUniversalExportDialog = true
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = mod.heightIn(min = 48.dp).testTag("btn_staff_export_prices")
                        ) {
                            Icon(Icons.Outlined.Sell, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rates", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                )
            }
        }

        // Security Status Notice
        item {
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Shield, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Security & Authorization Status",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = HairlineBorder)

                Text(
                    text = "• Authorized for beat routes and retailer deliveries.\n• Cash collections must be closed daily under Cash Closing.\n• Agency purchase costs and profit reports are restricted to Owner/Admin.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = SecondaryMuted
                )
            }
        }

        // App Version & In-App OTA Update Check
        item {
            val isCheckingUpdate by viewModel.isCheckingOtaUpdate.collectAsStateWithLifecycle()
            AppleCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.SystemUpdate, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Updates",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Installed: v${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.checkForAppUpdate(force = true) },
                    enabled = !isCheckingUpdate,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("staff_settings_check_updates_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCheckingUpdate) "Checking for Updates..." else "Check for Updates",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Log out button
        item {
            ApplePrimaryButton(
                text = "Log Out of Staff Session",
                onClick = {
                    if (unsyncedPendingCount > 0) {
                        showLogoutUnsyncedDialog = true
                    } else {
                        viewModel.logout()
                        onLogout()
                    }
                },
                containerColor = LightCrimsonError,
                leadingIcon = Icons.AutoMirrored.Outlined.ExitToApp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("staff_logout_btn")
            )
        }
    }

    if (showLogoutUnsyncedDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showLogoutUnsyncedDialog = false },
            containerColor = PureWhite,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text("Unsynced Bills Pending", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrimaryInk)
            },
            text = {
                Text(
                    text = "You have $unsyncedPendingCount unsynced bills/records. Upload them before logging out or uninstalling.\n\nIf you still log out now, your local offline bills will NOT be wiped.",
                    fontSize = 13.sp,
                    color = SecondaryMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutUnsyncedDialog = false
                        viewModel.backupPendingDataNow()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Upload Now", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            showLogoutUnsyncedDialog = false
                            viewModel.logout()
                            onLogout()
                        }
                    ) {
                        Text("Log Out Anyway", color = LightCrimsonError)
                    }
                    androidx.compose.material3.TextButton(onClick = { showLogoutUnsyncedDialog = false }) {
                        Text("Cancel", color = SecondaryMuted)
                    }
                }
            }
        )
    }

    val universalPayload = activeUniversalReportPayload
    if (showUniversalExportDialog && universalPayload != null) {
        ReportExportDialog(
            payload = universalPayload,
            currentUser = currentUser,
            onDismiss = {
                showUniversalExportDialog = false
                activeUniversalReportPayload = null
            }
        )
    }

    if (showCashRoutePdfDialog) {
        CashAndRoutePdfExportDialog(
            viewModel = viewModel,
            initialScope = CashAndRouteReportScope.TODAY,
            initialRouteFilter = currentUser.route,
            onDismiss = { showCashRoutePdfDialog = false }
        )
    }

    if (showSwitchPinDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSwitchPinDialog = false },
            containerColor = PureWhite,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Confirm Employee PIN", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your Employee PIN to switch your Google Cloud Sync account.",
                        fontSize = 12.5.sp,
                        color = SecondaryMuted
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = switchPinInput,
                        onValueChange = {
                            switchPinInput = it
                            switchPinError = null
                        },
                        label = { Text("Employee PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        isError = switchPinError != null,
                        supportingText = switchPinError?.let { err -> { Text(err, color = LightCrimsonError) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.verifyCurrentStaffPin(switchPinInput)) {
                            showSwitchPinDialog = false
                            onSwitchGoogleAccount()
                        } else {
                            switchPinError = "Incorrect PIN."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Verify & Switch", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showSwitchPinDialog = false }) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }
}
