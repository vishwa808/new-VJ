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
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.ThemeModeSegmentedControl
import com.example.ui.theme.ThemePreferenceManager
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
    val isCloudSignInInProgress by viewModel.isCloudSignInInProgress.collectAsStateWithLifecycle()
    val isPlaceholderGoogleServices by viewModel.isPlaceholderGoogleServices.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val firebaseAuthRoleState by viewModel.firebaseAuthRoleState.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val activeStaffSession by viewModel.activeStaffSession.collectAsStateWithLifecycle()
    val keyboardController = LocalSoftwareKeyboardController.current
    var showDeviceRecoveryDialog by remember { mutableStateOf(false) }
    var showLegalPrivacyDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val currentThemeMode by ThemePreferenceManager.themeMode.collectAsStateWithLifecycle()
    val currentSelectedRole = if (selectedRoleIndex == 0) UserRole.STAFF else UserRole.ADMIN
    val hasActiveSession = activeAdminSession != null || activeStaffSession != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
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
            if (hasActiveSession) {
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
                        contentDescription = "Back to Workspace",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("login_cloud_status_badge")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isPlaceholderGoogleServices -> "Offline Config"
                            isFirebaseCloudSignedIn -> "Cloud Live"
                            else -> "Offline · Sign-In Paused"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        ThemeModeSegmentedControl(
            selectedMode = currentThemeMode,
            onModeSelected = { mode -> ThemePreferenceManager.setThemeMode(context, mode) },
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag("role_selection_eyebrow")
        ) {
            Text(
                text = "01 / ROLE SELECTION",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.primary,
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
                                "Full oversight across cold storage, delivery routes, and cash closings."
                            },
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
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

            // Input 1: Username
            OutlinedTextField(
                value = identifierInput,
                onValueChange = {
                    identifierInput = it
                    errorMessage = null
                },
                label = {
                    Text(if (selectedRoleIndex == 0) "Employee Username" else "Admin Username")
                },
                placeholder = {
                    Text("Enter your username")
                },
                leadingIcon = {
                    Icon(
                        if (selectedRoleIndex == 0) Icons.Outlined.AccountCircle else Icons.Outlined.Shield,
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

            // Input 2: Password / PIN
            OutlinedTextField(
                value = passwordInput,
                onValueChange = {
                    passwordInput = it
                    errorMessage = null
                },
                label = { Text("Password / PIN") },
                placeholder = {
                    Text("Enter your password")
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
                    if (identifierInput.trim().isBlank()) {
                        AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                        errorMessage = "Please enter your Username."
                        return@Button
                    }
                    if (passwordInput.isEmpty()) {
                        AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                        errorMessage = "Please enter your Password / PIN."
                        return@Button
                    }
                    errorMessage = null

                    viewModel.loginWithRoleAuth(
                        identifier = identifierInput.trim(),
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
            isPlaceholderGoogleServices -> AlertAmberBg
            isFirebaseCloudSignedIn -> SoftSage
            else -> PureWhite
        }
        val syncCardBorder = when {
            isAccountDeactivated || isUnregisteredStaffEmail -> CrimsonError.copy(alpha = 0.35f)
            isPlaceholderGoogleServices -> AlertAmber.copy(alpha = 0.4f)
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
                        isAccountDeactivated || isPlaceholderGoogleServices -> Icons.Outlined.WarningAmber
                        isFirebaseCloudSignedIn -> Icons.Outlined.CloudDone
                        else -> Icons.Outlined.CloudSync
                    },
                    contentDescription = null,
                    tint = when {
                        isAccountDeactivated -> CrimsonError
                        isPlaceholderGoogleServices -> AlertAmber
                        isFirebaseCloudSignedIn -> ForestGreen
                        else -> PrimaryInk
                    },
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isAccountDeactivated -> "Account Deactivated by Admin"
                            isPlaceholderGoogleServices -> "Placeholder google-services detected"
                            isFirebaseCloudSignedIn -> "Cloud Sync Active (${firebaseUserEmail.ifBlank { "Google Account" }})"
                            else -> "PIN-Only Cloud & Local Mode Ready"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isAccountDeactivated -> CrimsonError
                            isPlaceholderGoogleServices -> AlertAmber
                            isFirebaseCloudSignedIn -> ForestGreen
                            else -> PrimaryInk
                        }
                    )
                    Text(
                        text = when {
                            isAccountDeactivated -> "Employee profile (${firebaseUserEmail.ifBlank { "this account" }}) is marked inactive by Admin."
                            isPlaceholderGoogleServices -> "Offline build detected (vj-agency-offline). PIN login and local Room storage work fully offline."
                            isFirebaseCloudSignedIn -> "Signed in for real-time Cloud Firestore sync across Admin and Employee devices."
                            else -> "Log in directly with your username and PIN. Cloud Firestore (default) & Google Sheets Webhook sync automatically."
                        },
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )
                }
            }

            if (!isPlaceholderGoogleServices) {
                Spacer(modifier = Modifier.height(10.dp))
                if (isFirebaseCloudSignedIn) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onSwitchGoogleAccount()
                        },
                        enabled = !isCloudSignInInProgress,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_login_switch_google_account")
                    ) {
                        Icon(Icons.Outlined.SwitchAccount, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Switch Google Account", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onActivateCloudSignIn()
                        },
                        enabled = !isCloudSignInInProgress,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_login_google_signin")
                    ) {
                        if (isCloudSignInInProgress) {
                            CircularProgressIndicator(color = ForestGreen, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Signing in...", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        } else {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign in with Google for Cloud Sync", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Help & Legal Card (no quick-access or demo login shortcuts)
        AppleCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            contentPadding = 16.dp
        ) {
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
            containerColor = CardSurface,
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
                        text = "1. Select your Delivery Employee or Admin role and enter your exact Username and Password.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "2. Your assigned delivery route, product prices, and retailer list sync automatically via Firestore.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "3. Forgot your Username or Password? Contact your VJ Agency Admin to verify or update your credentials.",
                        fontSize = 12.5.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "4. All orders, stock counts, and cash collections sync live across Admin and Employee devices.",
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
