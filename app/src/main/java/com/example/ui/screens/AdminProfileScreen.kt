package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firestore.AdminSessionRecord
import com.example.ui.AgencyViewModel
import com.example.ui.auth.FirebaseAuthenticatedRole
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.components.ThemeModeAppearanceCard
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightCrimsonError
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.agencyColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminProfileScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onSignInGoogle: () -> Unit = {},
    onDisconnectGoogle: () -> Unit = {},
    onNavigateToStaffManagement: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val adminUser = activeAdmin ?: currentUser
    val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()
    val isFirebaseCloudSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()
    val isCloudSignInInProgress by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val isCloudEmailVerifiedForSync by viewModel.isCloudEmailVerifiedForSync.collectAsStateWithLifecycle()
    val activeAdminSessions by viewModel.activeAdminSessions.collectAsStateWithLifecycle()
    val currentAdminSessionId by viewModel.currentAdminSessionId.collectAsStateWithLifecycle()
    val pendingAccessRequests by viewModel.pendingAccessRequests.collectAsStateWithLifecycle()
    val profileDetailsVersion by viewModel.profileDetailsVersion.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingOtaUpdate.collectAsStateWithLifecycle()
    val restoreStatus by viewModel.restoreStatus.collectAsStateWithLifecycle()
    val isRestoringFromCloud by viewModel.isRestoringFromCloud.collectAsStateWithLifecycle()
    val showFreshInstallRestorePrompt by viewModel.showFreshInstallRestorePrompt.collectAsStateWithLifecycle()
    val driveBackupRevisions by viewModel.driveBackupRevisions.collectAsStateWithLifecycle()
    val unsyncedPendingCount by viewModel.unsyncedPendingCount.collectAsStateWithLifecycle()
    val selectedRestoreDateRange by viewModel.selectedRestoreDateRange.collectAsStateWithLifecycle()
    val appVersionPolicy by viewModel.appVersionPolicy.collectAsStateWithLifecycle()
    val activityLogs by viewModel.activityLogs.collectAsStateWithLifecycle()
    val isLoadingActivityLogs by viewModel.isLoadingActivityLogs.collectAsStateWithLifecycle()

    val savedDetails = remember(adminUser.id, profileDetailsVersion) {
        viewModel.getLocalProfileDetails(adminUser)
    }
    var displayNameInput by remember(adminUser.id, savedDetails.displayName) { mutableStateOf(savedDetails.displayName) }
    var phoneInput by remember(adminUser.id, savedDetails.phone) { mutableStateOf(savedDetails.phone) }
    var designationInput by remember(adminUser.id, savedDetails.designationOrNote) { mutableStateOf(savedDetails.designationOrNote) }

    val cleanSignedEmail = firebaseUserEmail.trim().lowercase()
    val isPrimaryAdmin = cleanSignedEmail == "capvishwavs360d@gmail.com"
    val isAuthorizedAdminCloud = isFirebaseCloudSignedIn &&
        isCloudEmailVerifiedForSync &&
        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.ADMIN

    var sessionToRemove by remember { mutableStateOf<AdminSessionRecord?>(null) }
    var showAuthorizeAdminDialog by remember { mutableStateOf(false) }
    var newAdminEmailInput by remember { mutableStateOf("") }
    var newAdminNameInput by remember { mutableStateOf("") }
    var showLogoutUnsyncedDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinChangeError by remember { mutableStateOf<String?>(null) }
    var pendingPinReconfirmTitle by remember { mutableStateOf<String?>(null) }
    var pendingPinReconfirmMessage by remember { mutableStateOf("") }
    var pendingPinReconfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var pendingJsonImportRaw by remember { mutableStateOf<String?>(null) }
    var pendingJsonImportPreview by remember { mutableStateOf<com.example.data.drive.LocalJsonBackupPreview?>(null) }
    var minVersionInput by remember(appVersionPolicy.minSupportedVersionCode) {
        mutableStateOf(appVersionPolicy.minSupportedVersionCode.toString())
    }
    var latestVersionInput by remember(appVersionPolicy.latestVersionCode) {
        mutableStateOf(appVersionPolicy.latestVersionCode.toString())
    }
    var updateMessageInput by remember(appVersionPolicy.updateMessage) {
        mutableStateOf(appVersionPolicy.updateMessage)
    }
    var updateUrlInput by remember(appVersionPolicy.updateUrl) {
        mutableStateOf(appVersionPolicy.updateUrl)
    }
    var showActivityLogSection by remember { mutableStateOf(false) }

    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val exportJsonLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val jsonRes = viewModel.exportLocalBackupJsonString()
                jsonRes.onSuccess { json ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }.onSuccess {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            android.widget.Toast.makeText(context, "Emergency backup JSON exported.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
    val importJsonLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrNull().orEmpty()
                val previewRes = viewModel.inspectLocalBackupJson(raw)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    previewRes.onSuccess { preview ->
                        pendingJsonImportRaw = raw
                        pendingJsonImportPreview = preview
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "Invalid backup JSON", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("admin_profile_screen"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Role Header Card
        item {
            AppleCard(
                containerColor = MaterialTheme.agencyColors.topBarContainer,
                borderColor = MaterialTheme.agencyColors.topBarContainer,
                contentPadding = 18.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = PureWhite
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Admin Profile",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )
                }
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
                                contentDescription = "Admin Profile Avatar",
                                tint = PureWhite,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = adminUser.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PureWhite
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    AppleStatusPill(
                        text = if (isPrimaryAdmin) "PRIMARY ADMIN • ${adminUser.id}" else "EXECUTIVE ADMIN • ${adminUser.id}",
                        containerColor = PureWhite.copy(alpha = 0.16f),
                        contentColor = PureWhite
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "All 4 Delivery Lines • Executive Console",
                        fontSize = 12.5.sp,
                        color = PureWhite.copy(alpha = 0.9f)
                    )
                }
            }
        }

        // Editable My Details Card
        item {
            AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_my_details_card")) {
                Text(
                    text = "My Details",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = displayNameInput,
                    onValueChange = { displayNameInput = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(10.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = designationInput,
                    onValueChange = { designationInput = it },
                    label = { Text("Designation / Business Note") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Email: ${adminUser.email.ifBlank { "Not linked" }} • Role: ADMIN • Active",
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.updateProfileDetails(
                            displayName = displayNameInput,
                            phone = phoneInput,
                            designationOrNote = designationInput
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Save My Details", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        pendingPinReconfirmTitle = "Confirm Current Admin PIN"
                        pendingPinReconfirmMessage = "Enter your current Admin PIN before changing it."
                        pendingPinReconfirmAction = { showChangePinDialog = true }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("admin_change_pin_btn")
                ) {
                    Text("Change Device PIN", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Note: Device-local custom PINs reset to default on fresh reinstall.",
                    fontSize = 11.sp,
                    color = SecondaryMuted
                )
            }
        }

        // Cloud Sync Account Card
        item {
            AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_cloud_sync_account_card")) {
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
                                !isFirebaseCloudSignedIn || !isAuthorizedAdminCloud ->
                                    "Not connected - sign in with Google for live sync"
                                else -> "Connected: $cleanSignedEmail"
                            },
                            fontSize = 12.sp,
                            color = if (isAuthorizedAdminCloud) ForestGreen else SecondaryMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (!isAuthorizedAdminCloud) {
                    Button(
                        onClick = onSignInGoogle,
                        enabled = !isCloudSignInInProgress,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_admin_profile_google_signin")
                    ) {
                        Text(
                            text = if (isCloudSignInInProgress) "Signing in..." else "Sign in with Google",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDisconnectGoogle,
                        border = BorderStroke(1.dp, LightCrimsonError.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_admin_profile_disconnect_google")
                    ) {
                        Text("Disconnect", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LightCrimsonError)
                    }
                }
            }
        }

        // Active Admin Sessions Card
        item {
            AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_active_sessions_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Devices, badgeSize = 34.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Active Admin Sessions",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Remote session removal tracks Google-connected Admin sessions (PIN-only logins rely on cold-start login & inactivity auto-lock).",
                            fontSize = 11.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!isAuthorizedAdminCloud) {
                    Text(
                        text = "Sign in with your Admin Google account above to view and manage cloud Admin sessions.",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                } else if (activeAdminSessions.isEmpty()) {
                    Text(
                        text = "No active cloud Admin sessions recorded yet.",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                } else {
                    activeAdminSessions.forEach { sess ->
                        val isThisDevice = sess.sessionId == currentAdminSessionId
                        Surface(
                            color = if (isThisDevice) SoftSage else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = sess.deviceName.ifBlank { "Android Device" },
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = PrimaryInk
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (isThisDevice) {
                                            AppleStatusPill(
                                                text = "This Device",
                                                containerColor = ForestGreen,
                                                contentColor = PureWhite
                                            )
                                        }
                                        AppleStatusPill(
                                            text = sess.role,
                                            containerColor = AlertAmberBg,
                                            contentColor = AlertAmber
                                        )
                                    }
                                }
                                Text(
                                    text = "${sess.adminEmail} • ${sess.status}",
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                                if (sess.loginAtLong > 0L) {
                                    Text(
                                        text = "Logged in: ${dateFmt.format(Date(sess.loginAtLong))}",
                                        fontSize = 11.sp,
                                        color = SecondaryMuted
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = { sessionToRemove = sess },
                                    border = BorderStroke(1.dp, LightCrimsonError.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
                                ) {
                                    Text("Remove Session", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LightCrimsonError)
                                }
                            }
                        }
                    }

                    val otherCount = activeAdminSessions.count { it.sessionId != currentAdminSessionId }
                    if (otherCount > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                pendingPinReconfirmTitle = "Sign Out All Other Devices?"
                                pendingPinReconfirmMessage = "Enter your Admin PIN to revoke all $otherCount other active Admin sessions."
                                pendingPinReconfirmAction = {
                                    viewModel.signOutAllOtherAdminSessions()
                                    viewModel.logAdminCriticalActivity(
                                        action = "ADMIN_SIGN_OUT_OTHERS",
                                        targetType = "admin_sessions",
                                        targetId = "all_others",
                                        summary = "Revoked $otherCount other Admin sessions"
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text("Sign Out All Other Devices ($otherCount)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Primary Admin Governance (hidden for Co-Admin)
        if (isPrimaryAdmin) {
            item {
                AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_primary_governance_card")) {
                    Text(
                        text = "Primary Admin Governance",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (pendingAccessRequests.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onNavigateToStaffManagement,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = "Pending Access Requests (${pendingAccessRequests.size})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AlertAmber
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    OutlinedButton(
                        onClick = { showAuthorizeAdminDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Authorize Another Admin Gmail", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }
            }
        }

        // Data Backup & Restore (Admin-Only Full Agency + Drive)
        item {
            AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_data_backup_restore_card")) {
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
                        val restoreLabel = when {
                            isRestoringFromCloud -> "Restoring agency data from cloud..."
                            restoreStatus.lastRestoredAtMs > 0L ->
                                "${restoreStatus.summaryText} (${dateFmt.format(Date(restoreStatus.lastRestoredAtMs))})"
                            else -> "Not restored yet"
                        }
                        Text(
                            text = restoreLabel,
                            fontSize = 12.sp,
                            color = if (restoreStatus.lastRestoredAtMs > 0L) ForestGreen else SecondaryMuted
                        )
                    }
                }

                if (showFreshInstallRestorePrompt && isAuthorizedAdminCloud) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Previous cloud data found — Restore your shops, numbers & history now?",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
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
                        color = CrimsonError
                    )
                }

                if (unsyncedPendingCount > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = AlertAmberBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().testTag("admin_unsynced_warning_banner")
                    ) {
                        Text(
                            text = "$unsyncedPendingCount unsynced bills/records pending — upload before logging out or uninstalling.",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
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
                        onClick = {
                            pendingPinReconfirmTitle = "Restore All Agency Data?"
                            pendingPinReconfirmMessage = "Enter your Admin PIN to merge cloud records (${selectedRestoreDateRange.label}) into local storage."
                            pendingPinReconfirmAction = { viewModel.restoreRoleScopedDataNow() }
                        },
                        enabled = isAuthorizedAdminCloud && !isRestoringFromCloud,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text(
                            text = if (isRestoringFromCloud) "Restoring..." else "Restore All Agency Data",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.backupPendingDataNow() },
                        enabled = isAuthorizedAdminCloud && !isRestoringFromCloud,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text("Backup Pending Data Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (!isAuthorizedAdminCloud) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect an authorized Admin Google account above to enable cloud backup & restore.",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Google Drive Backup (Admin Only)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.backupToGoogleDriveNow() },
                        enabled = isAuthorizedAdminCloud,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Text("Backup Now to Drive", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    val latestDriveRevision = driveBackupRevisions.firstOrNull()
                    OutlinedButton(
                        onClick = {
                            if (latestDriveRevision != null) {
                                pendingPinReconfirmTitle = "Restore from Google Drive?"
                                pendingPinReconfirmMessage = "Enter your Admin PIN to restore snapshot ${latestDriveRevision.fileName}."
                                pendingPinReconfirmAction = {
                                    viewModel.restoreBackupFromGoogleDrive(latestDriveRevision)
                                    viewModel.logAdminCriticalActivity(
                                        action = "DRIVE_RESTORE",
                                        targetType = "drive_backup",
                                        targetId = latestDriveRevision.fileId,
                                        summary = "Restored Drive backup ${latestDriveRevision.fileName}"
                                    )
                                }
                            }
                        },
                        enabled = isAuthorizedAdminCloud && latestDriveRevision != null,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Text(
                            text = if (latestDriveRevision != null) "Restore Drive Backup" else "No Drive Snapshots",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Emergency Local JSON Backup (Admin Only)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            exportJsonLauncher.launch("vj_agency_backup_$stamp.json")
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("admin_export_json_btn")
                    ) {
                        Text("Export Backup JSON", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("admin_import_json_btn")
                    ) {
                        Text("Import Backup JSON", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Primary Admin: App Version Policy & Activity Log
        if (isPrimaryAdmin) {
            item {
                AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_version_policy_card")) {
                    Text(
                        text = "App Version Policy (Primary Admin)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Installed: v${com.example.BuildConfig.VERSION_NAME} (Code ${com.example.BuildConfig.VERSION_CODE})",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minVersionInput,
                            onValueChange = { minVersionInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Min Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = latestVersionInput,
                            onValueChange = { latestVersionInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Latest Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = updateMessageInput,
                        onValueChange = { updateMessageInput = it },
                        label = { Text("Update Message") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = updateUrlInput,
                        onValueChange = { updateUrlInput = it },
                        label = { Text("Download URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val minV = minVersionInput.toIntOrNull() ?: 1
                            val latV = latestVersionInput.toIntOrNull() ?: minV
                            pendingPinReconfirmTitle = "Save App Version Policy?"
                            pendingPinReconfirmMessage = "Enter your Admin PIN to publish minSupportedVersionCode=$minV."
                            pendingPinReconfirmAction = {
                                viewModel.saveAppVersionPolicy(
                                    minSupportedVersionCode = minV,
                                    latestVersionCode = latV,
                                    updateMessage = updateMessageInput,
                                    updateUrl = updateUrlInput
                                )
                            }
                        },
                        enabled = isAuthorizedAdminCloud,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text("Save Version Policy", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            item {
                AppleCard(modifier = Modifier.fillMaxWidth().testTag("admin_activity_log_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Activity Log (Primary Admin)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(
                            onClick = {
                                showActivityLogSection = !showActivityLogSection
                                if (showActivityLogSection && activityLogs.isEmpty()) {
                                    viewModel.loadActivityLogs()
                                }
                            }
                        ) {
                            Text(if (showActivityLogSection) "Hide" else "View Logs")
                        }
                    }
                    if (showActivityLogSection) {
                        OutlinedButton(
                            onClick = { viewModel.loadActivityLogs() },
                            enabled = !isLoadingActivityLogs && isAuthorizedAdminCloud,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isLoadingActivityLogs) "Loading..." else "Refresh Latest 50 Logs", fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (activityLogs.isEmpty()) {
                            Text("No activity logs loaded.", fontSize = 12.sp, color = SecondaryMuted)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                activityLogs.take(25).forEach { log ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                text = "${log.action} • ${log.actorEmail}",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(log.summary, fontSize = 11.5.sp, color = SecondaryMuted)
                                            if (log.createdAtLong > 0L) {
                                                Text(
                                                    text = "${dateFmt.format(Date(log.createdAtLong))} • ${log.deviceName}",
                                                    fontSize = 10.5.sp,
                                                    color = SecondaryMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Appearance
        item {
            ThemeModeAppearanceCard(
                selectedMode = currentThemeMode,
                onModeSelected = { mode -> ThemePreferenceManager.setThemeMode(context, mode) }
            )
        }

        // Updates
        item {
            AppleCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { viewModel.checkForAppUpdate(force = true) },
                    enabled = !isCheckingUpdate,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCheckingUpdate) "Checking for Updates..." else "Check for Updates (v${com.example.BuildConfig.VERSION_NAME})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Logout
        item {
            ApplePrimaryButton(
                text = "Log Out of Admin Session",
                onClick = {
                    if (unsyncedPendingCount > 0) {
                        showLogoutUnsyncedDialog = true
                    } else {
                        onLogout()
                    }
                },
                containerColor = LightCrimsonError,
                leadingIcon = Icons.AutoMirrored.Outlined.ExitToApp,
                modifier = Modifier.fillMaxWidth().testTag("admin_logout_btn")
            )
        }
    }

    if (showLogoutUnsyncedDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutUnsyncedDialog = false },
            title = { Text("Unsynced Bills Pending", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    "You have $unsyncedPendingCount unsynced bills/records. Upload them before logging out or uninstalling.\n\nIf you still log out now, your local offline bills will NOT be wiped."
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
                    Text("Upload Now")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            showLogoutUnsyncedDialog = false
                            onLogout()
                        }
                    ) {
                        Text("Log Out Anyway", color = LightCrimsonError)
                    }
                    TextButton(onClick = { showLogoutUnsyncedDialog = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    sessionToRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToRemove = null },
            title = { Text("Remove Admin Session?", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text("This will immediately sign out ${target.deviceName} (${target.adminEmail}) from Admin access.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetSid = target.sessionId
                        val targetLabel = "${target.deviceName} (${target.adminEmail})"
                        sessionToRemove = null
                        pendingPinReconfirmTitle = "Confirm Session Removal"
                        pendingPinReconfirmMessage = "Enter your Admin PIN to revoke $targetLabel."
                        pendingPinReconfirmAction = {
                            viewModel.revokeAdminSessionById(targetSid)
                            viewModel.logAdminCriticalActivity(
                                action = "ADMIN_SESSION_REVOKED",
                                targetType = "admin_sessions",
                                targetId = targetSid,
                                summary = "Revoked Admin session $targetLabel"
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = PureWhite)
                ) {
                    Text("Remove Session")
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToRemove = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showChangePinDialog) {
        AlertDialog(
            onDismissRequest = {
                newPinInput = ""
                confirmPinInput = ""
                pinChangeError = null
                showChangePinDialog = false
            },
            title = { Text("Set New Device PIN", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = {
                            newPinInput = it
                            pinChangeError = null
                        },
                        label = { Text("New PIN / Password (min 4 chars)") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = {
                            confirmPinInput = it
                            pinChangeError = null
                        },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!pinChangeError.isNullOrBlank()) {
                        Text(pinChangeError.orEmpty(), color = CrimsonError, fontSize = 12.sp)
                    }
                    Text(
                        text = "Stored with salted hashing on this device. Resets to default on fresh reinstall.",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            newPinInput.trim().length < 4 -> pinChangeError = "PIN must be at least 4 characters."
                            newPinInput.trim() != confirmPinInput.trim() -> pinChangeError = "PINs do not match."
                            else -> {
                                val pinToSave = newPinInput.trim()
                                newPinInput = ""
                                confirmPinInput = ""
                                pinChangeError = null
                                showChangePinDialog = false
                                viewModel.changeUserPin(adminUser.id, pinToSave)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newPinInput = ""
                        confirmPinInput = ""
                        pinChangeError = null
                        showChangePinDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val jsonPreview = pendingJsonImportPreview
    val jsonRaw = pendingJsonImportRaw
    if (jsonPreview != null && jsonRaw != null) {
        AlertDialog(
            onDismissRequest = {
                pendingJsonImportPreview = null
                pendingJsonImportRaw = null
            },
            title = { Text("Import Emergency JSON Backup?", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    "Verified SHA-256 checksum (Schema v${jsonPreview.schemaVersion}).\n\n" +
                        "Preview: ${jsonPreview.shopsCount} shops, ${jsonPreview.productsCount} products, ${jsonPreview.ordersCount} orders (${jsonPreview.totalRecords} total records).\n\n" +
                        "Merges safely into Room without wiping newer unsynced local bills."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val rawToImport = jsonRaw
                        pendingJsonImportPreview = null
                        pendingJsonImportRaw = null
                        pendingPinReconfirmTitle = "Confirm JSON Backup Import"
                        pendingPinReconfirmMessage = "Enter your Admin PIN to merge this verified JSON backup."
                        pendingPinReconfirmAction = { viewModel.importLocalBackupJson(rawToImport) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Verify & Import")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingJsonImportPreview = null
                        pendingJsonImportRaw = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val reconfirmTitle = pendingPinReconfirmTitle
    val reconfirmAction = pendingPinReconfirmAction
    if (reconfirmTitle != null && reconfirmAction != null) {
        com.example.ui.components.AdminPinReconfirmDialog(
            title = reconfirmTitle,
            message = pendingPinReconfirmMessage,
            storedAdminPin = adminUser.pin,
            onDismiss = {
                pendingPinReconfirmTitle = null
                pendingPinReconfirmMessage = ""
                pendingPinReconfirmAction = null
            },
            onConfirmed = {
                val actionToRun = reconfirmAction
                pendingPinReconfirmTitle = null
                pendingPinReconfirmMessage = ""
                pendingPinReconfirmAction = null
                actionToRun()
            }
        )
    }

    if (showAuthorizeAdminDialog) {
        AlertDialog(
            onDismissRequest = { showAuthorizeAdminDialog = false },
            title = { Text("Authorize Another Admin Gmail", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newAdminNameInput,
                        onValueChange = { newAdminNameInput = it },
                        label = { Text("Admin Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newAdminEmailInput,
                        onValueChange = { newAdminEmailInput = it },
                        label = { Text("Admin Gmail") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.authorizeAdminEmail(
                            adminEmail = newAdminEmailInput,
                            adminName = newAdminNameInput,
                            onSuccess = {
                                newAdminEmailInput = ""
                                newAdminNameInput = ""
                                showAuthorizeAdminDialog = false
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Authorize Admin")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAuthorizeAdminDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
