package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.auth.FirebaseAuthenticatedRole
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleSegmentedPillSwitcher
import com.example.ui.components.LegalPrivacyNoticeDialog
import com.example.ui.theme.AgencyInputDefaults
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
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager

/**
 * Role Selection & Authentication Entry Screen (01 / ROLE SELECTION).
 * Starts the app and cleanly routes into either EmployeeMainScaffold or AdminMainScaffold.
 */
@Composable
fun RoleSelectionScreen(
    viewModel: AgencyViewModel,
    initialRole: UserRole = UserRole.STAFF,
    onActivateCloudSignIn: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onLoginSuccess: (UserRole) -> Unit,
    onBackToHome: () -> Unit
) {
    SecureRoleLoginScreen(
        viewModel = viewModel,
        initialRole = initialRole,
        onActivateCloudSignIn = onActivateCloudSignIn,
        onSwitchGoogleAccount = onSwitchGoogleAccount,
        onLoginSuccess = onLoginSuccess,
        onBackToHome = onBackToHome
    )
}

/**
 * Secure Role Login Screen with Apple HIG Calm Dairy aesthetic and separate role portals
 * for 'Delivery Employee' and 'Admin'.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecureRoleLoginScreen(
    viewModel: AgencyViewModel,
    initialRole: UserRole = UserRole.STAFF,
    onActivateCloudSignIn: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onLoginSuccess: (UserRole) -> Unit,
    onBackToHome: () -> Unit
) {
    BackHandler { onBackToHome() }

    // 0 = Delivery Employee, 1 = Admin
    var selectedRoleIndex by remember(initialRole) {
        mutableIntStateOf(if (initialRole == UserRole.ADMIN) 1 else 0)
    }
    var identifierInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val authLoading by viewModel.authLoading.collectAsStateWithLifecycle()
    val isFirebaseCloudSignedIn by viewModel.isFirebaseCloudSignedIn.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val matchedEmployee by viewModel.matchedEmployeeForCloudEmail.collectAsStateWithLifecycle()
    val lastRememberedStaffId by viewModel.lastRememberedStaffId.collectAsStateWithLifecycle()
    val isCloudSignInInProgress by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
    val keyboardController = LocalSoftwareKeyboardController.current
    var showDeviceRecoveryDialog by remember { mutableStateOf(false) }
    var showLegalPrivacyDialog by remember { mutableStateOf(false) }

    val currentSelectedRole = if (selectedRoleIndex == 0) UserRole.STAFF else UserRole.ADMIN

    LaunchedEffect(selectedRoleIndex, matchedEmployee?.id, firebaseAuthRoleState.role, lastRememberedStaffId) {
        if (selectedRoleIndex == 0 && matchedEmployee != null &&
            (firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN ||
                firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE)
        ) {
            if (identifierInput.isBlank() || identifierInput != matchedEmployee?.id) {
                identifierInput = matchedEmployee?.id.orEmpty()
            }
        } else if (selectedRoleIndex == 0 && identifierInput.isBlank() && lastRememberedStaffId.isNotBlank()) {
            identifierInput = lastRememberedStaffId
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("secure_role_login_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal Top Navigation + Cloud Status Pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            IconButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onBackToHome()
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("login_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Store",
                    tint = PrimaryInk
                )
            }

            Surface(
                color = if (isFirebaseCloudSignedIn) SoftSage else AlertAmberBg,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("login_cloud_status_badge")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (isFirebaseCloudSignedIn) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync,
                        contentDescription = null,
                        tint = if (isFirebaseCloudSignedIn) ForestGreen else AlertAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isFirebaseCloudSignedIn) "Cloud Live" else "Cloud Standby",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isFirebaseCloudSignedIn) ForestGreen else AlertAmber,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            color = SoftSage,
            border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.2f)),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag("role_selection_eyebrow")
        ) {
            Text(
                text = "01 / ROLE SELECTION",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = ForestGreen,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Centered VJ Agency Brand Logo (18.dp radius, 72.dp size) + Calm Header Copy
        Image(
            painter = painterResource(R.drawable.vj_agency_logo),
            contentDescription = "VJ Agency Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("login_brand_logo")
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "VJ Agency",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = PrimaryInk,
            letterSpacing = (-0.4).sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Fresh dairy. Clearer days.",
            fontSize = 14.sp,
            color = SecondaryMuted,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Main Pure White Card (#FFFFFF, 16.dp radius, 1.dp #E5E3DC border)
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            contentPadding = 20.dp
        ) {
            // Apple-style Segmented Pill Switcher (#ECEAE3 track, #1D5B37 active pill)
            AppleSegmentedPillSwitcher(
                options = listOf("Delivery Employee", "Admin"),
                selectedIndex = selectedRoleIndex,
                onSelect = { index ->
                    selectedRoleIndex = index
                    errorMessage = null
                    identifierInput = ""
                    passwordInput = ""
                },
                optionTestTags = listOf("tab_delivery_employee", "tab_admin"),
                leadingIcons = listOf(Icons.Outlined.AccountCircle, Icons.Outlined.Shield)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Role Context Pill Banner
            Surface(
                color = if (selectedRoleIndex == 0) SoftSage else AlertAmberBg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = if (selectedRoleIndex == 0) Icons.Outlined.Lock else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (selectedRoleIndex == 0) ForestGreen else AlertAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (selectedRoleIndex == 0) "Route-Locked Employee Portal" else "Admin Executive Console",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = if (selectedRoleIndex == 0) ForestGreen else AlertAmber
                        )
                        Text(
                            text = if (selectedRoleIndex == 0) {
                                "Access is scoped to your assigned delivery beat."
                            } else {
                                "Full oversight across cold storage, all 4 delivery lines, and cash closings."
                            },
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            }

            // Verified Worker Gmail Auto-Match Banner
            if (selectedRoleIndex == 0 && isFirebaseCloudSignedIn && matchedEmployee != null &&
                (firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN ||
                    firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE)
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SoftSage,
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("verified_worker_gmail_match_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = ForestGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Verified Staff Match: ${matchedEmployee?.name}",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = ForestGreen
                            )
                            Text(
                                text = "Route: ${matchedEmployee?.route}. Enter your 4-digit Staff PIN below.",
                                fontSize = 11.sp,
                                color = PrimaryInk
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Error Message Banner
            if (errorMessage != null) {
                Surface(
                    color = CrimsonErrorBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("login_error_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = CrimsonError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage ?: "",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = CrimsonError
                        )
                    }
                }
            }

            // Input 1: Identifier
            OutlinedTextField(
                value = identifierInput,
                onValueChange = {
                    identifierInput = it
                    errorMessage = null
                },
                label = {
                    Text(if (selectedRoleIndex == 0) "Employee ID / Mobile / Email" else "Admin ID / Registered Mobile")
                },
                placeholder = {
                    Text(if (selectedRoleIndex == 0) "e.g. USR-STAFF-01 or 9826022222" else "e.g. USR-ADMIN-01 or 9826011111")
                },
                leadingIcon = {
                    Icon(
                        if (selectedRoleIndex == 0) Icons.Outlined.Phone else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = SecondaryMuted
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_identifier_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Input 2: Security PIN
            OutlinedTextField(
                value = passwordInput,
                onValueChange = {
                    passwordInput = it
                    errorMessage = null
                },
                label = { Text("Security PIN / Password") },
                placeholder = {
                    Text(if (selectedRoleIndex == 0) "Enter 4-digit PIN (e.g. 1111)" else "Enter Admin PIN (e.g. 1234)")
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = SecondaryMuted)
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                            tint = SecondaryMuted
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }),
                shape = RoundedCornerShape(12.dp),
                colors = AgencyInputDefaults.inputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_password_input")
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Primary 52.dp Forest Green Thumb-Zone CTA
            Button(
                onClick = {
                    keyboardController?.hide()
                    if (passwordInput.isBlank()) {
                        AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                        errorMessage = "Please enter your Security PIN / Password."
                        return@Button
                    }
                    errorMessage = null

                    viewModel.loginWithRoleAuth(
                        identifier = identifierInput,
                        pinOrPassword = passwordInput,
                        role = currentSelectedRole,
                        onSuccess = { user ->
                            AppSoundEffectManager.playActionSuccess()
                            onLoginSuccess(user.role)
                        },
                        onError = { err ->
                            AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                            errorMessage = err
                        }
                    )
                },
                enabled = !authLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("login_submit_btn")
            ) {
                if (authLoading) {
                    CircularProgressIndicator(
                        color = PureWhite,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verifying...", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = PureWhite)
                } else {
                    Text(
                        text = "Open workspace",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = PureWhite
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Cloud Sync & Account Card
        val isAccountDeactivated = isFirebaseCloudSignedIn && firebaseAuthRoleState.isDeactivated
        val isUnregisteredStaffEmail = isFirebaseCloudSignedIn &&
            !isAccountDeactivated &&
            firebaseAuthRoleState.role == FirebaseAuthenticatedRole.UNREGISTERED_EMAIL &&
            selectedRoleIndex == 0

        val syncCardBg = when {
            isAccountDeactivated || isUnregisteredStaffEmail -> CrimsonErrorBg
            isFirebaseCloudSignedIn -> SoftSage
            else -> PureWhite
        }
        val syncCardBorder = when {
            isAccountDeactivated || isUnregisteredStaffEmail -> CrimsonError.copy(alpha = 0.35f)
            isFirebaseCloudSignedIn -> ForestGreen.copy(alpha = 0.25f)
            else -> HairlineBorder
        }

        AppleCard(
            containerColor = syncCardBg,
            borderColor = syncCardBorder,
            contentPadding = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag(if (isAccountDeactivated) "login_account_deactivated_banner" else "login_cloud_sync_card")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when {
                        isAccountDeactivated || isUnregisteredStaffEmail -> Icons.Outlined.WarningAmber
                        isFirebaseCloudSignedIn -> Icons.Outlined.CloudDone
                        else -> Icons.Outlined.CloudSync
                    },
                    contentDescription = null,
                    tint = when {
                        isAccountDeactivated || isUnregisteredStaffEmail -> CrimsonError
                        isFirebaseCloudSignedIn -> ForestGreen
                        else -> AlertAmber
                    },
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val roleSuffix = when {
                        isAccountDeactivated -> " • Account Blocked"
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.ADMIN -> " • Admin Gmail Verified"
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE -> " • Staff Route Verified"
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.EMPLOYEE_VERIFIED_AWAITING_PIN -> " • Matched Route"
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.UNREGISTERED_EMAIL -> " • Awaiting Approval"
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.RESOLVING -> " • Checking Directory..."
                        firebaseAuthRoleState.role == FirebaseAuthenticatedRole.ROLE_UNASSIGNED -> " • Verify PIN Above"
                        else -> ""
                    }
                    Text(
                        text = when {
                            isAccountDeactivated -> "Account Deactivated by Admin"
                            isUnregisteredStaffEmail -> "Gmail Not Authorized Yet"
                            isFirebaseCloudSignedIn -> "Live Sync Connected$roleSuffix"
                            selectedRoleIndex == 0 -> "Sign in with Personal Gmail"
                            else -> "Admin Google Sign-In"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isAccountDeactivated || isUnregisteredStaffEmail -> CrimsonError
                            isFirebaseCloudSignedIn -> ForestGreen
                            else -> PrimaryInk
                        }
                    )
                    Text(
                        text = when {
                            isAccountDeactivated ->
                                "Employee profile (${firebaseUserEmail.ifBlank { "this account" }}) is marked inactive by Admin."
                            isUnregisteredStaffEmail ->
                                "Signed in as ${firebaseUserEmail.ifBlank { "this Gmail" }}. Ask Admin to link your Gmail in Staff Management."
                            isFirebaseCloudSignedIn ->
                                firebaseUserEmail.ifBlank { "Firestore live channel active across devices" }
                            selectedRoleIndex == 0 ->
                                "Link your personal Gmail for automatic route matching and real-time sync."
                            else ->
                                "Connect your Agency Admin Google account for multi-device sync and Drive backups."
                        },
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!isFirebaseCloudSignedIn) {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onActivateCloudSignIn()
                    },
                    enabled = !isCloudSignInInProgress,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = PureWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_login_google_cloud_sync")
                ) {
                    if (isCloudSignInInProgress) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ForestGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting Google Account...", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    } else {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedRoleIndex == 0) "Sign in with Your Gmail for Live Sync" else "Sign in with Admin Google Account",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                }
            } else if (isUnregisteredStaffEmail) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            viewModel.retryCloudEmailVerification()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = PureWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_retry_gmail_verification")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry Check", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onSwitchGoogleAccount()
                        },
                        enabled = !isCloudSignInInProgress,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = PureWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_switch_google_account")
                    ) {
                        Icon(Icons.Outlined.SwitchAccount, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Switch Gmail", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        onSwitchGoogleAccount()
                    },
                    enabled = !isCloudSignInInProgress,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = PureWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_switch_google_account")
                ) {
                    Icon(Icons.Outlined.SwitchAccount, contentDescription = null, modifier = Modifier.size(16.dp), tint = ForestGreen)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Switch Google Account", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Quick Fleet Profiles + Device Recovery & Legal Card
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            contentPadding = 16.dp
        ) {
            Text(
                text = "Quick Fleet Profiles",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk
            )
            Text(
                text = "Tap a profile to pre-fill credentials",
                fontSize = 11.5.sp,
                color = SecondaryMuted
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedRoleIndex == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickProfileChip(
                        title = "Line 1: Rajesh Kumar (Central Bazaar)",
                        subtitle = "ID: USR-STAFF-01 • PIN: 1111 • Van: VJ-LINE-01",
                        onClick = {
                            identifierInput = "USR-STAFF-01"
                            passwordInput = "1111"
                            errorMessage = null
                        }
                    )
                    QuickProfileChip(
                        title = "Line 2: Suresh Murugan (North Main Road)",
                        subtitle = "ID: USR-STAFF-02 • PIN: 2222 • Van: VJ-LINE-02",
                        onClick = {
                            identifierInput = "USR-STAFF-02"
                            passwordInput = "2222"
                            errorMessage = null
                        }
                    )
                    QuickProfileChip(
                        title = "Line 3: Vijay Anand (South Bypass)",
                        subtitle = "ID: USR-STAFF-03 • PIN: 3333 • Van: VJ-LINE-03",
                        onClick = {
                            identifierInput = "USR-STAFF-03"
                            passwordInput = "3333"
                            errorMessage = null
                        }
                    )
                    QuickProfileChip(
                        title = "Line 4: Karthik Raja (West Ring Road)",
                        subtitle = "ID: USR-STAFF-04 • PIN: 4444 • Van: VJ-LINE-04",
                        onClick = {
                            identifierInput = "USR-STAFF-04"
                            passwordInput = "4444"
                            errorMessage = null
                        }
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickProfileChip(
                        title = "Admin 1: Vijay Sharma (Admin Console 1)",
                        subtitle = "ID: USR-ADMIN-01 • PIN: 1234 • Console: VJ-ADMIN-01",
                        onClick = {
                            identifierInput = "USR-ADMIN-01"
                            passwordInput = "1234"
                            errorMessage = null
                        }
                    )
                    QuickProfileChip(
                        title = "Admin 2: Brother Sharma (Co-Admin / Admin Console 2)",
                        subtitle = "ID: USR-ADMIN-02 • PIN: 1234 • Console: VJ-ADMIN-02",
                        onClick = {
                            identifierInput = "USR-ADMIN-02"
                            passwordInput = "1234"
                            errorMessage = null
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = HairlineBorder)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showDeviceRecoveryDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_device_switch_guide")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Devices,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Phone Recovery",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showLegalPrivacyDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_privacy_legal_notice")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GppGood,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Privacy & Legal",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "VJ Agency · Arokya dealership",
            fontSize = 12.sp,
            color = SecondaryMuted,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showDeviceRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showDeviceRecoveryDialog = false },
            containerColor = PureWhite,
            shape = RoundedCornerShape(16.dp),
            icon = {
                AppleIconBadge(icon = Icons.Outlined.Devices)
            },
            title = {
                Text(
                    text = "Switched or Backup Phone Recovery",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = PrimaryInk
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1. Sign in with your Admin-registered personal Gmail using the Cloud Sign-In button.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "2. Your delivery route and Employee ID auto-match automatically. Enter your 4-digit Staff PIN to unlock.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "3. Using a different Gmail on a backup phone? Ask Admin to update your Gmail in Staff Management, then tap 'Retry Check'.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "4. All previously synced orders, shops, and cash records restore automatically from the cloud.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showDeviceRecoveryDialog = false },
                    modifier = Modifier.testTag("btn_close_device_recovery_guide")
                ) {
                    Text("Got It", fontWeight = FontWeight.SemiBold, color = ForestGreen)
                }
            }
        )
    }

    if (showLegalPrivacyDialog) {
        LegalPrivacyNoticeDialog(
            onDismiss = { showLegalPrivacyDialog = false }
        )
    }
}

@Composable
private fun QuickProfileChip(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = WarmOffWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                AppSoundEffectManager.playClick()
                onClick()
            }
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(text = title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = subtitle, fontSize = 11.sp, color = SecondaryMuted)
        }
    }
}
