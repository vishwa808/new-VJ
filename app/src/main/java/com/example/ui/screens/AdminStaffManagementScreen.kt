package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.AppleStatusPill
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
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager

/**
 * Admin Delivery Staff & Credentials Management Screen
 *
 * Requirements:
 * - Admin can add new delivery employees (Name, Phone, PIN, Delivery Route, Device ID).
 * - Admin can permanently delete an employee's profile and credentials when relieved from company.
 * - Route-locked employee management ensuring 4 interconnected delivery vehicles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminStaffManagementScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit,
    onOpenAdminSessions: () -> Unit = {}
) {
    BackHandler { onBack() }

    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val deliveryStaff = remember(allUsers) { allUsers.filter { it.role == UserRole.STAFF } }
    val pendingAccessRequests by viewModel.pendingAccessRequests.collectAsStateWithLifecycle()
    val firebaseUserEmail by viewModel.firebaseUserEmail.collectAsStateWithLifecycle()
    val isPrimaryAdmin = firebaseUserEmail.trim().lowercase() == "capvishwavs360d@gmail.com"

    val activeAdmin by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val adminActor = activeAdmin ?: currentUser

    var showAddEmployeeDialog by remember { mutableStateOf(false) }
    var employeeToDelete by remember { mutableStateOf<UserEntity?>(null) }
    var employeeToEditEmail by remember { mutableStateOf<UserEntity?>(null) }
    var requestToApprove by remember { mutableStateOf<com.example.data.firestore.AccessRequestRecord?>(null) }
    var staffBlockTarget by remember { mutableStateOf<UserEntity?>(null) }
    var staffPinTarget by remember { mutableStateOf<UserEntity?>(null) }
    var newStaffPinInput by remember { mutableStateOf("") }
    var staffPinError by remember { mutableStateOf<String?>(null) }
    var showAuthorizeAdminDialog by remember { mutableStateOf(false) }
    var newAdminEmailInput by remember { mutableStateOf("") }
    var newAdminNameInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmOffWhite)
            .testTag("admin_staff_management_screen"),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // Top Header
        item {
            Surface(
                color = ForestGreen,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 18.dp, start = 12.dp, end = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                onBack()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("staff_mgmt_back_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = PureWhite
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Delivery Staff Credentials",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AppleStatusPill(
                                    text = "ADMIN",
                                    containerColor = AlertAmberBg,
                                    contentColor = AlertAmber
                                )
                            }
                            Text(
                                text = "Profiles • Security PINs • Line Beats • Relieve Staff",
                                fontSize = 11.5.sp,
                                color = PureWhite.copy(alpha = 0.82f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Summary Card
                    Surface(
                        color = PureWhite.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.DirectionsCar,
                                containerColor = SoftSage,
                                iconTint = ForestGreen,
                                badgeSize = 38.dp,
                                iconSize = 20.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val activeCount = deliveryStaff.count { it.isActive }
                                val blockedCount = deliveryStaff.count { !it.isActive }
                                Text(
                                    text = "$activeCount Active • $blockedCount Blocked (${deliveryStaff.size} Total)",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite
                                )
                                Text(
                                    text = "Toggle active status below to allow or block access.",
                                    fontSize = 11.sp,
                                    color = PureWhite.copy(alpha = 0.82f)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    showAddEmployeeDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PureWhite,
                                    contentColor = ForestGreen
                                ),
                                shape = RoundedCornerShape(10.dp),
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("add_employee_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (isPrimaryAdmin) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { showAuthorizeAdminDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = PureWhite.copy(alpha = 0.15f),
                                contentColor = PureWhite
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_authorize_admin_dialog")
                        ) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Authorize Another Admin Gmail", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenAdminSessions,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = PureWhite.copy(alpha = 0.12f),
                            contentColor = PureWhite
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("btn_open_active_admin_sessions")
                    ) {
                        Text("Manage Active Admin Sessions", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (pendingAccessRequests.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(12.dp))
                AppleCard(
                    containerColor = AlertAmberBg,
                    borderColor = AlertAmber.copy(alpha = 0.45f),
                    contentPadding = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("pending_access_requests_card")
                ) {
                    Text(
                        text = "Pending Access Requests (${pendingAccessRequests.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    pendingAccessRequests.forEach { req ->
                        Surface(
                            color = PureWhite,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${req.displayName.ifBlank { req.email }} (${req.requestedRole})",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = PrimaryInk
                                )
                                Text(
                                    text = req.email,
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                                if (req.note.isNotBlank()) {
                                    Text(
                                        text = "Note: ${req.note}",
                                        fontSize = 11.5.sp,
                                        color = PrimaryInk
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Button(
                                        onClick = { requestToApprove = req },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                    ) {
                                        Text("Approve", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.rejectAccessRequest(req.email) },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Text("Reject", fontSize = 11.5.sp, color = CrimsonError)
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteAccessRequest(req.email) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete Request", tint = SecondaryMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Delivery Executives (${deliveryStaff.size})",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SecondaryMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Employee Cards List
        items(deliveryStaff, key = { it.id }) { staff ->
            var pinVisible by remember { mutableStateOf(false) }

            AppleCard(
                contentPadding = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("staff_card_${staff.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppleIconBadge(
                        icon = Icons.Outlined.Person,
                        badgeSize = 42.dp,
                        iconSize = 22.dp
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = staff.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.5.sp,
                                color = PrimaryInk
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AppleStatusPill(
                                text = staff.id,
                                containerColor = SoftSage,
                                contentColor = ForestGreen
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Phone: ${staff.phone} • Device: ${staff.deviceId}",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }

                    // Relieve & Delete Button
                    IconButton(
                        onClick = {
                            AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                            employeeToDelete = staff
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("delete_staff_${staff.id}")
                    ) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "Relieve and Delete Employee Profile",
                            tint = CrimsonError
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                // Route Line Info
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.DirectionsCar, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = staff.route,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen,
                        modifier = Modifier.weight(1f)
                    )

                    // PIN Display with Toggle
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp)
                        ) {
                            Text(
                                text = if (pinVisible) "PIN: ${staff.pin}" else "PIN: ••••",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            IconButton(
                                onClick = { pinVisible = !pinVisible },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    if (pinVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle PIN",
                                    tint = SecondaryMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Worker Personal Gmail Live Sync Verification Row
                val hasLinkedGmail = staff.email.isNotBlank()
                Surface(
                    color = if (hasLinkedGmail) SoftSage else AlertAmberBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (hasLinkedGmail) Icons.Outlined.CheckCircle else Icons.Outlined.Email,
                            contentDescription = null,
                            tint = if (hasLinkedGmail) ForestGreen else AlertAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasLinkedGmail) "Sync Gmail Verified" else "Gmail Not Linked — Live Sync Pending",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasLinkedGmail) ForestGreen else AlertAmber
                            )
                            Text(
                                text = if (hasLinkedGmail) staff.email else "Link worker's personal Gmail to authorize live sync",
                                fontSize = 11.5.sp,
                                color = PrimaryInk
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                employeeToEditEmail = staff
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("link_gmail_btn_${staff.id}")
                        ) {
                            Icon(
                                imageVector = if (hasLinkedGmail) Icons.Outlined.Edit else Icons.Outlined.Email,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (hasLinkedGmail) "Edit" else "Link Gmail",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Real-Time Active / Blocked Access Toggle Row
                Surface(
                    color = if (staff.isActive) SoftSage else CrimsonErrorBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (staff.isActive) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                            contentDescription = null,
                            tint = if (staff.isActive) ForestGreen else CrimsonError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (staff.isActive) "Access Active" else "Access Blocked",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (staff.isActive) ForestGreen else CrimsonError
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                AppleStatusPill(
                                    text = if (staff.isActive) "ACTIVE" else "BLOCKED",
                                    containerColor = if (staff.isActive) ForestGreen else CrimsonError,
                                    contentColor = PureWhite
                                )
                            }
                            Text(
                                text = if (staff.isActive) {
                                    "Employee can access assigned route, billing & cash closing"
                                } else {
                                    "Immediately blocked from login, billing & Firestore sync"
                                },
                                fontSize = 10.5.sp,
                                color = if (staff.isActive) PrimaryInk else CrimsonError
                            )
                        }
                        Switch(
                            checked = staff.isActive,
                            onCheckedChange = { nextActive ->
                                AppSoundEffectManager.playClick()
                                if (!nextActive) {
                                    staffBlockTarget = staff
                                } else {
                                    viewModel.toggleEmployeeActiveStatus(staff.id, true)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreen,
                                uncheckedThumbColor = PureWhite,
                                uncheckedTrackColor = CrimsonError
                            ),
                            modifier = Modifier.testTag("toggle_active_${staff.id}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        viewModel.resetEmployeeBoundDevice(staff.id)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .testTag("btn_reset_device_${staff.id}")
                ) {
                    Text(
                        text = "Reset Bound Device (${staff.deviceId.ifBlank { "UNBOUND" }})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SecondaryMuted
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        staffPinTarget = staff
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ForestGreen.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .testTag("btn_change_staff_pin_${staff.id}")
                ) {
                    Text(
                        text = "Change Employee PIN (Device-Local)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestGreen
                    )
                }
            }
        }
    }

    // Modal: Register New Delivery Employee
    if (showAddEmployeeDialog) {
        var nameInput by remember { mutableStateOf("") }
        var phoneInput by remember { mutableStateOf("") }
        var pinInput by remember { mutableStateOf("") }
        var emailInput by remember { mutableStateOf("") }
        var selectedRoute by remember { mutableStateOf("Line 4: West Ring Road & Suburbs Beat") }
        var deviceIdInput by remember { mutableStateOf("VJ-LINE-04") }
        var dialogError by remember { mutableStateOf<String?>(null) }

        val routeOptions = listOf(
            "Line 1: Central Bazaar & Station Beat",
            "Line 2: North Main Road & High School Beat",
            "Line 3: South Bypass & Industrial Area Beat",
            "Line 4: West Ring Road & Suburbs Beat"
        )

        AlertDialog(
            onDismissRequest = { showAddEmployeeDialog = false },
            containerColor = CardSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.PersonAdd, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Register New Employee", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (dialogError != null) {
                        Surface(
                            color = CrimsonErrorBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = dialogError ?: "",
                                fontSize = 11.5.sp,
                                color = CrimsonError,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it; dialogError = null },
                        label = { Text("Employee Full Name *") },
                        placeholder = { Text("e.g. Ramesh Kumar") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("add_staff_name_input")
                    )

                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it; dialogError = null },
                        label = { Text("Registered Mobile Number *") },
                        placeholder = { Text("10-digit mobile number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("add_staff_phone_input")
                    )

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4) pinInput = it; dialogError = null },
                        label = { Text("4-Digit Security PIN *") },
                        placeholder = { Text("e.g. 5555") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("add_staff_pin_input")
                    )

                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it; dialogError = null },
                        label = { Text("Worker Personal Gmail (for Live Sync)") },
                        placeholder = { Text("e.g. worker.line4@gmail.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("add_staff_email_input")
                    )

                    OutlinedTextField(
                        value = selectedRoute,
                        onValueChange = { selectedRoute = it },
                        label = { Text("Assigned Delivery Route *") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        routeOptions.forEachIndexed { idx, option ->
                            val shortLabel = option.substringBefore(":")
                            FilterChip(
                                selected = selectedRoute.equals(option, ignoreCase = true),
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    selectedRoute = option
                                    deviceIdInput = "VJ-LINE-0${idx + 1}"
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftSage,
                                    selectedLabelColor = ForestGreen
                                ),
                                label = { Text(shortLabel, fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = deviceIdInput,
                        onValueChange = { deviceIdInput = it },
                        label = { Text("Assigned Device ID") },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nameInput.isBlank() || phoneInput.isBlank() || pinInput.length < 4) {
                            dialogError = "Please enter valid employee name, phone, and 4-digit PIN."
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.addEmployee(
                            name = nameInput,
                            phone = phoneInput,
                            pin = pinInput,
                            route = selectedRoute,
                            deviceId = deviceIdInput,
                            email = emailInput,
                            onSuccess = { showAddEmployeeDialog = false },
                            onError = { err -> dialogError = err }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_add_staff_btn")
                ) {
                    Text("Register Employee", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddEmployeeDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    // Modal: Link / Edit Worker Personal Gmail for Live Sync
    employeeToEditEmail?.let { staff ->
        var gmailInput by remember(staff.id) { mutableStateOf(staff.email) }
        var emailError by remember(staff.id) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { employeeToEditEmail = null },
            containerColor = CardSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Email, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Worker Live Sync Gmail", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(staff.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = PrimaryInk)
                            Text("${staff.id} • ${staff.route}", fontSize = 11.5.sp, color = SecondaryMuted)
                        }
                    }

                    Text(
                        text = "Enter this worker's own personal Gmail address. When they sign in with Google on their phone, their delivery line will auto-match and live sync will unlock (Staff PIN still required).",
                        fontSize = 11.5.sp,
                        color = SecondaryMuted
                    )

                    if (emailError != null) {
                        Surface(
                            color = CrimsonErrorBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = emailError.orEmpty(),
                                fontSize = 11.5.sp,
                                color = CrimsonError,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = gmailInput,
                        onValueChange = {
                            gmailInput = it
                            emailError = null
                        },
                        label = { Text("Worker Personal Gmail ID") },
                        placeholder = { Text("e.g. rajesh.delivery@gmail.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_staff_gmail_input")
                    )

                    if (staff.email.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                AppSoundEffectManager.play(AppSoundEffectManager.SoundType.ALERT)
                                viewModel.updateEmployeeEmail(
                                    userId = staff.id,
                                    newEmail = "",
                                    onSuccess = { employeeToEditEmail = null },
                                    onError = { err -> emailError = err }
                                )
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CrimsonError),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("revoke_staff_gmail_btn")
                        ) {
                            Text("Revoke Cloud Gmail Access", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = gmailInput.trim()
                        if (trimmed.isBlank()) {
                            emailError = "Enter a valid Gmail address or tap Revoke to remove access."
                            return@Button
                        }
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.updateEmployeeEmail(
                            userId = staff.id,
                            newEmail = trimmed,
                            onSuccess = { employeeToEditEmail = null },
                            onError = { err -> emailError = err }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_staff_gmail_btn")
                ) {
                    Text("Save & Authorize", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { employeeToEditEmail = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    // Modal: Confirm Relieve & Delete Employee Profile
    employeeToDelete?.let { staff ->
        AlertDialog(
            onDismissRequest = { employeeToDelete = null },
            containerColor = CardSurface,
            icon = {
                AppleIconBadge(
                    icon = Icons.Outlined.Warning,
                    containerColor = CrimsonErrorBg,
                    iconTint = CrimsonError,
                    badgeSize = 44.dp,
                    iconSize = 24.dp
                )
            },
            title = {
                Text(
                    text = "Relieve & Delete Employee Profile?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = CrimsonError
                )
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete credentials for:",
                        fontSize = 13.sp,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(text = staff.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PrimaryInk)
                            Text(text = "ID: ${staff.id} • Phone: ${staff.phone}", fontSize = 11.5.sp, color = SecondaryMuted)
                            Text(text = "Assigned Route: ${staff.route}", fontSize = 11.5.sp, color = ForestGreen)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "This person will be relieved from the company and their profile and credentials permanently deleted. They will no longer be able to log in or access customer data.",
                        fontSize = 11.5.sp,
                        color = CrimsonError,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.deleteEmployee(
                            userId = staff.id,
                            onSuccess = { employeeToDelete = null }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_staff_btn")
                ) {
                    Text("Permanently Delete Profile", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { employeeToDelete = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    if (showAuthorizeAdminDialog) {
        AlertDialog(
            onDismissRequest = { showAuthorizeAdminDialog = false },
            containerColor = CardSurface,
            title = { Text("Authorize New Admin Gmail", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrimaryInk) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Grant full multi-admin access to another device signed into Google Cloud.", fontSize = 12.sp, color = SecondaryMuted)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = newAdminEmailInput,
                        onValueChange = { newAdminEmailInput = it },
                        label = { Text("Admin Gmail Address") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newAdminNameInput,
                        onValueChange = { newAdminNameInput = it },
                        label = { Text("Admin Name / Title") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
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
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Authorize Admin")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAuthorizeAdminDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    requestToApprove?.let { req ->
        var approveAsAdmin by remember(req) { mutableStateOf(req.requestedRole == "ADMIN" && isPrimaryAdmin) }
        var assignedRoute by remember(req) { mutableStateOf("Line 1: Central Bazaar & Station Beat") }
        var assignedPin by remember(req) { mutableStateOf("1111") }
        val routeOptions = listOf(
            "Line 1: Central Bazaar & Station Beat",
            "Line 2: North Main Road & High School Beat",
            "Line 3: South Bypass & Industrial Area Beat",
            "Line 4: West Ring Road & Suburbs Beat"
        )
        AlertDialog(
            onDismissRequest = { requestToApprove = null },
            containerColor = CardSurface,
            title = { Text("Approve Access Request", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrimaryInk) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${req.displayName.ifBlank { req.email }} (${req.email})", fontSize = 12.5.sp, color = PrimaryInk)
                    if (isPrimaryAdmin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !approveAsAdmin,
                                onClick = { approveAsAdmin = false },
                                label = { Text("Approve as Employee", fontSize = 11.5.sp) }
                            )
                            FilterChip(
                                selected = approveAsAdmin,
                                onClick = { approveAsAdmin = true },
                                label = { Text("Approve as Admin", fontSize = 11.5.sp) }
                            )
                        }
                    }
                    if (!approveAsAdmin) {
                        OutlinedTextField(
                            value = assignedRoute,
                            onValueChange = { assignedRoute = it },
                            label = { Text("Assigned Route") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            routeOptions.forEach { r ->
                                FilterChip(
                                    selected = assignedRoute == r,
                                    onClick = { assignedRoute = r },
                                    label = { Text(r.substringBefore(":"), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = assignedPin,
                        onValueChange = { assignedPin = it },
                        label = { Text("Initial PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.approveAccessRequest(
                            request = req,
                            asAdmin = approveAsAdmin,
                            route = assignedRoute,
                            pin = assignedPin,
                            onSuccess = { requestToApprove = null }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Confirm Approval", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { requestToApprove = null }) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }

    val blockTarget = staffBlockTarget
    if (blockTarget != null) {
        com.example.ui.components.AdminPinReconfirmDialog(
            title = "Block ${blockTarget.name}?",
            message = "Enter your Admin PIN to immediately deactivate ${blockTarget.name} (${blockTarget.email.ifBlank { blockTarget.id }}) across all devices.",
            confirmLabel = "Block Employee",
            storedAdminPin = adminActor.pin,
            onDismiss = { staffBlockTarget = null },
            onConfirmed = {
                val targetId = blockTarget.id
                val targetName = blockTarget.name
                staffBlockTarget = null
                viewModel.toggleEmployeeActiveStatus(targetId, false)
                viewModel.logAdminCriticalActivity(
                    action = "EMPLOYEE_BLOCKED",
                    targetType = "staff",
                    targetId = targetId,
                    summary = "Blocked employee $targetName ($targetId)"
                )
            }
        )
    }

    val pinTarget = staffPinTarget
    if (pinTarget != null) {
        AlertDialog(
            onDismissRequest = {
                newStaffPinInput = ""
                staffPinError = null
                staffPinTarget = null
            },
            title = { Text("Change PIN: ${pinTarget.name}", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newStaffPinInput,
                        onValueChange = {
                            newStaffPinInput = it
                            staffPinError = null
                        },
                        label = { Text("New Employee PIN (min 4 chars)") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!staffPinError.isNullOrBlank()) {
                        Text(staffPinError.orEmpty(), color = CrimsonError, fontSize = 12.sp)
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
                        val trimmed = newStaffPinInput.trim()
                        if (trimmed.length < 4) {
                            staffPinError = "PIN must be at least 4 characters."
                        } else {
                            newStaffPinInput = ""
                            staffPinError = null
                            val id = pinTarget.id
                            staffPinTarget = null
                            viewModel.changeUserPin(id, trimmed)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite)
                ) {
                    Text("Save PIN", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newStaffPinInput = ""
                        staffPinError = null
                        staffPinTarget = null
                    }
                ) {
                    Text("Cancel", color = SecondaryMuted)
                }
            }
        )
    }
}
