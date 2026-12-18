package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.CustomerOrdersUiState
import com.example.ui.CustomerOrdersViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val QUICK_PRODUCTS = listOf(
    "500ML MILK (Full Cream)",
    "500ML MILK (Standardized Milk)",
    "500ML CURD",
    "200G Paneer",
    "180ML Butter Milk",
    "100ML CURD"
)

@Composable
fun CustomerOrdersScreen(
    onBack: () -> Unit,
    viewModel: CustomerOrdersViewModel = viewModel(),
    currentUser: UserEntity? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CustomerOrdersScreenContent(
        uiState = uiState,
        currentUser = currentUser,
        onBack = onBack,
        onSearchQueryChange = viewModel::setSearchQuery,
        onStatusFilterSelected = viewModel::setStatusFilter,
        onCreateOrder = { customer, product, quantity, orderDate, status, notes, assignedStaffId, assignedStaffName, onSuccess ->
            viewModel.createOrder(
                customerName = customer,
                productName = product,
                productQuantity = quantity,
                orderDate = orderDate,
                status = status,
                notes = notes,
                createdByStaffId = currentUser?.id.orEmpty(),
                assignedStaffId = assignedStaffId,
                assignedStaffName = assignedStaffName,
                onSuccess = { onSuccess() }
            )
        },
        onUpdateStatus = viewModel::updateOrderStatus,
        onAssignOrder = viewModel::assignOrder,
        onDeleteOrder = viewModel::deleteOrder,
        onClearMessages = viewModel::clearMessages
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerOrdersScreenContent(
    uiState: CustomerOrdersUiState,
    currentUser: UserEntity? = null,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onStatusFilterSelected: (CustomerOrderStatus?) -> Unit,
    onCreateOrder: (
        customerName: String,
        productName: String,
        productQuantity: Int,
        orderDate: Long,
        status: CustomerOrderStatus,
        notes: String,
        assignedStaffId: String,
        assignedStaffName: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onUpdateStatus: (Long, CustomerOrderStatus) -> Unit,
    onAssignOrder: (Long, String, String) -> Unit = { _, _, _ -> },
    onDeleteOrder: (Long) -> Unit,
    onClearMessages: () -> Unit
) {
    BackHandler { onBack() }

    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var assigningOrder by remember { mutableStateOf<CustomerOrderEntity?>(null) }
    val isAdmin = currentUser == null || currentUser.role == UserRole.ADMIN
    val activeFirebaseUid = remember { runCatching { Firebase.auth.currentUser?.uid.orEmpty() }.getOrDefault("") }

    LaunchedEffect(uiState.feedbackMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearMessages()
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customer_orders_screen"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = WarmOffWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = ForestGreen,
                contentColor = PureWhite,
                shape = RoundedCornerShape(14.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Create new order"
                    )
                },
                text = {
                    Text(
                        text = "New Order",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag("fab_create_customer_order")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("customer_orders_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header & KPI Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_back_customer_orders")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Back",
                                    tint = PureWhite
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ORDERS REGISTER",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite.copy(alpha = 0.78f)
                                )
                                Text(
                                    text = "Customer Orders",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PureWhite
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OrderKpiBox(
                                label = "Orders",
                                value = "${uiState.totalOrderCount}",
                                accent = PureWhite,
                                modifier = Modifier.weight(1f)
                            )
                            OrderKpiBox(
                                label = "Total Qty",
                                value = "${uiState.totalQuantity}",
                                accent = PureWhite,
                                modifier = Modifier.weight(1f)
                            )
                            OrderKpiBox(
                                label = "Pending",
                                value = "${uiState.pendingCount}",
                                accent = AlertAmberBg,
                                modifier = Modifier.weight(1f)
                            )
                            OrderKpiBox(
                                label = "Delivered",
                                value = "${uiState.deliveredCount}",
                                accent = SoftSage,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. Search Input & Status Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search customer, product, or status...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search orders",
                                tint = SecondaryMuted
                            )
                        },
                        singleLine = true,
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_orders_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val allSelected = uiState.selectedStatusFilter == null
                        FilterChip(
                            selected = allSelected,
                            onClick = { onStatusFilterSelected(null) },
                            label = { Text("All (${uiState.totalOrderCount})", fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = CardSurface,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = allSelected,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_status_ALL")
                        )
                        CustomerOrderStatus.entries.forEach { status ->
                            val isSelected = uiState.selectedStatusFilter == status
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    onStatusFilterSelected(
                                        if (uiState.selectedStatusFilter == status) null else status
                                    )
                                },
                                label = { Text(status.displayLabel, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreen,
                                    selectedLabelColor = PureWhite,
                                    containerColor = CardSurface,
                                    labelColor = PrimaryInk
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = HairlineBorder,
                                    selectedBorderColor = ForestGreen
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("filter_status_${status.name}")
                            )
                        }
                    }
                }
            }

            // 3. Empty State or Order List
            if (uiState.filteredOrders.isEmpty()) {
                item {
                    AppleCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_orders_empty_state"),
                        contentPadding = 24.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AppleIconBadge(
                                icon = Icons.Outlined.Inventory2,
                                badgeSize = 48.dp,
                                iconSize = 24.dp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (uiState.orders.isEmpty()) {
                                    "No customer orders recorded yet"
                                } else {
                                    "No orders match the current filter"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Create an order with customer name, quantity, date, and delivery status.",
                                fontSize = 12.5.sp,
                                color = SecondaryMuted
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            ApplePrimaryButton(
                                text = "Create First Order",
                                leadingIcon = Icons.Outlined.Add,
                                onClick = { showCreateDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("btn_empty_create_order")
                            )
                        }
                    }
                }
            } else {
                items(uiState.filteredOrders, key = { it.effectiveRemoteDocId }) { order ->
                    val canUpdateStatus = isAdmin ||
                        (activeFirebaseUid.isNotBlank() && order.createdByUid == activeFirebaseUid) ||
                        (order.createdByStaffId.isNotBlank() && order.createdByStaffId == currentUser.id) ||
                        (order.assignedStaffId.isNotBlank() && order.assignedStaffId == currentUser.id)
                    CustomerOrderCard(
                        order = order,
                        formattedDate = dateFormatter.format(Date(order.orderDate)),
                        canUpdateStatus = canUpdateStatus,
                        canAssign = isAdmin && uiState.availableStaff.isNotEmpty(),
                        canDelete = isAdmin,
                        onAdvanceStatus = { nextStatus -> onUpdateStatus(order.id, nextStatus) },
                        onAssignClick = { assigningOrder = order },
                        onDelete = { onDeleteOrder(order.id) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateCustomerOrderDialog(
            availableStaff = if (isAdmin) uiState.availableStaff else emptyList(),
            onDismiss = { showCreateDialog = false },
            onSave = { customer, product, qty, orderDate, status, notes, assignedStaffId, assignedStaffName ->
                onCreateOrder(customer, product, qty, orderDate, status, notes, assignedStaffId, assignedStaffName) {
                    showCreateDialog = false
                }
            }
        )
    }

    assigningOrder?.let { targetOrder ->
        AssignCustomerOrderDialog(
            order = targetOrder,
            availableStaff = uiState.availableStaff,
            onDismiss = { assigningOrder = null },
            onAssign = { staff ->
                onAssignOrder(
                    targetOrder.id,
                    staff?.id.orEmpty(),
                    staff?.name.orEmpty()
                )
                assigningOrder = null
            }
        )
    }
}

@Composable
private fun OrderKpiBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = PureWhite.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = PureWhite.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CustomerOrderCard(
    order: CustomerOrderEntity,
    formattedDate: String,
    canUpdateStatus: Boolean,
    canAssign: Boolean,
    canDelete: Boolean,
    onAdvanceStatus: (CustomerOrderStatus) -> Unit,
    onAssignClick: () -> Unit,
    onDelete: () -> Unit
) {
    val status = order.parsedStatus
    val (badgeBg, badgeText) = when (status) {
        CustomerOrderStatus.PENDING -> AlertAmberBg to AlertAmber
        CustomerOrderStatus.CONFIRMED -> SoftSage to ForestGreen
        CustomerOrderStatus.IN_TRANSIT -> AlertAmberBg to AlertAmber
        CustomerOrderStatus.DELIVERED -> SoftSage to ForestGreen
        CustomerOrderStatus.CANCELLED -> CrimsonErrorBg to CrimsonError
    }

    val nextAction: Pair<String, CustomerOrderStatus>? = when (status) {
        CustomerOrderStatus.PENDING -> "Confirm Order" to CustomerOrderStatus.CONFIRMED
        CustomerOrderStatus.CONFIRMED -> "Dispatch" to CustomerOrderStatus.IN_TRANSIT
        CustomerOrderStatus.IN_TRANSIT -> "Mark Delivered" to CustomerOrderStatus.DELIVERED
        CustomerOrderStatus.DELIVERED,
        CustomerOrderStatus.CANCELLED -> null
    }

    AppleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_order_card_${order.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                AppleIconBadge(
                    icon = Icons.Outlined.Person,
                    badgeSize = 36.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = order.customerName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = order.productName,
                        fontSize = 12.5.sp,
                        color = SecondaryMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            AppleStatusPill(
                text = status.displayLabel,
                containerColor = badgeBg,
                contentColor = badgeText
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = WarmOffWhite,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Text(
                    text = "Qty: ${order.productQuantity}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.CalendarToday,
                    contentDescription = null,
                    tint = SecondaryMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = formattedDate,
                    fontSize = 11.5.sp,
                    color = SecondaryMuted
                )
            }
        }

        if (order.assignedStaffName.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = SoftSage.copy(alpha = 0.65f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("order_assigned_staff_${order.id}")
            ) {
                Text(
                    text = "Assigned to: ${order.assignedStaffName}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreen,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (order.notes.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Notes: ${order.notes}",
                fontSize = 12.sp,
                color = PrimaryInk
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = HairlineBorder)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (nextAction != null && canUpdateStatus) {
                Button(
                    onClick = { onAdvanceStatus(nextAction.second) },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_advance_status_${order.id}")
                ) {
                    Icon(
                        imageVector = if (nextAction.second == CustomerOrderStatus.DELIVERED) {
                            Icons.Outlined.CheckCircle
                        } else {
                            Icons.Outlined.LocalShipping
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(nextAction.first, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else if (nextAction != null) {
                Text(
                    text = if (order.assignedStaffName.isNotBlank()) {
                        "Handled by ${order.assignedStaffName}"
                    } else {
                        "Admin / Creator managed"
                    },
                    fontSize = 12.sp,
                    color = SecondaryMuted
                )
            } else {
                Text(
                    text = if (status == CustomerOrderStatus.DELIVERED) "Completed" else "Cancelled",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (status == CustomerOrderStatus.DELIVERED) ForestGreen else CrimsonError
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canAssign) {
                    OutlinedButton(
                        onClick = onAssignClick,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_assign_staff_${order.id}")
                    ) {
                        Text(
                            text = if (order.assignedStaffId.isBlank()) "Assign" else "Reassign",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ForestGreen
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_delete_order_${order.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete order for ${order.customerName}",
                            tint = CrimsonError
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateCustomerOrderDialog(
    availableStaff: List<UserEntity>,
    onDismiss: () -> Unit,
    onSave: (
        customerName: String,
        productName: String,
        productQuantity: Int,
        orderDate: Long,
        status: CustomerOrderStatus,
        notes: String,
        assignedStaffId: String,
        assignedStaffName: String
    ) -> Unit
) {
    var customerName by remember { mutableStateOf("") }
    var productName by remember { mutableStateOf(QUICK_PRODUCTS.first()) }
    var quantityText by remember { mutableStateOf("1") }
    var selectedDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedStatus by remember { mutableStateOf(CustomerOrderStatus.PENDING) }
    var selectedStaff by remember { mutableStateOf<UserEntity?>(null) }
    var notes by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val dateDisplayFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.testTag("dialog_create_customer_order"),
        title = {
            Text(
                text = "Create New Order",
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = customerName,
                    onValueChange = {
                        customerName = it
                        validationError = null
                    },
                    label = { Text("Customer Name *") },
                    placeholder = { Text("e.g. Shree Ganesh Dairy") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_customer_name")
                )

                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text("Product Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_product_name")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUICK_PRODUCTS.forEach { preset ->
                        val isSelected = productName == preset
                        FilterChip(
                            selected = isSelected,
                            onClick = { productName = preset },
                            label = {
                                Text(
                                    text = preset.removePrefix("Arokya "),
                                    fontSize = 11.5.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftSage,
                                selectedLabelColor = ForestGreen
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            val current = quantityText.toIntOrNull() ?: 1
                            quantityText = (current - 1).coerceAtLeast(1).toString()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_qty_decrease")
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Decrease quantity", tint = PrimaryInk)
                    }

                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { raw ->
                            quantityText = raw.filter { it.isDigit() }
                            validationError = null
                        },
                        label = { Text("Quantity *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_product_quantity")
                    )

                    IconButton(
                        onClick = {
                            val current = quantityText.toIntOrNull() ?: 0
                            quantityText = (current + 1).toString()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_qty_increase")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Increase quantity", tint = ForestGreen)
                    }
                }

                // Order Date Picker Row
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_pick_order_date")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = null,
                        tint = ForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Order Date: ${dateDisplayFormat.format(Date(selectedDateMillis))}",
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                }

                Text(
                    text = "Order Status",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PrimaryInk
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        CustomerOrderStatus.PENDING,
                        CustomerOrderStatus.CONFIRMED,
                        CustomerOrderStatus.IN_TRANSIT,
                        CustomerOrderStatus.DELIVERED
                    ).forEach { status ->
                        val isSelected = selectedStatus == status
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedStatus = status },
                            label = { Text(status.displayLabel, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftSage,
                                selectedLabelColor = ForestGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("status_chip_${status.name}")
                        )
                    }
                }

                if (availableStaff.isNotEmpty()) {
                    Text(
                        text = "Assign Delivery Staff (optional)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedStaff == null,
                            onClick = { selectedStaff = null },
                            label = { Text("Unassigned", fontSize = 12.sp) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("assign_staff_chip_none")
                        )
                        availableStaff.forEach { staff ->
                            FilterChip(
                                selected = selectedStaff?.id == staff.id,
                                onClick = { selectedStaff = staff },
                                label = { Text(staff.name, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftSage,
                                    selectedLabelColor = ForestGreen
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("assign_staff_chip_${staff.id}")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    placeholder = { Text("Delivery time or instructions") },
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_order_notes")
                )

                validationError?.takeIf { it.isNotBlank() }?.let { errMsg ->
                    Text(
                        text = errMsg,
                        color = CrimsonError,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("create_order_validation_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = quantityText.toIntOrNull() ?: 0
                    when {
                        customerName.trim().isBlank() -> {
                            validationError = "Please enter customer name."
                        }
                        qty <= 0 -> {
                            validationError = "Quantity must be at least 1."
                        }
                        else -> {
                            onSave(
                                customerName.trim(),
                                productName.trim().ifBlank { QUICK_PRODUCTS.first() },
                                qty,
                                selectedDateMillis,
                                selectedStatus,
                                notes.trim(),
                                selectedStaff?.id.orEmpty(),
                                selectedStaff?.name.orEmpty()
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_save_customer_order")
            ) {
                Text("Save Order", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_cancel_customer_order")
            ) {
                Text("Cancel", color = SecondaryMuted)
            }
        }
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedDateMillis = it }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AssignCustomerOrderDialog(
    order: CustomerOrderEntity,
    availableStaff: List<UserEntity>,
    onDismiss: () -> Unit,
    onAssign: (UserEntity?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.testTag("dialog_assign_customer_order"),
        title = {
            Text(
                text = "Assign Delivery Staff",
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${order.customerName} (${order.productQuantity} × ${order.productName})",
                    fontSize = 13.sp,
                    color = SecondaryMuted
                )
                OutlinedButton(
                    onClick = { onAssign(null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_assign_option_none")
                ) {
                    Text("Unassigned (Admin / Creator Only)", color = PrimaryInk)
                }
                availableStaff.forEach { staff ->
                    val isCurrent = order.assignedStaffId == staff.id
                    OutlinedButton(
                        onClick = { onAssign(staff) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isCurrent) ForestGreen else HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_assign_option_${staff.id}")
                    ) {
                        Text(
                            text = if (isCurrent) "${staff.name} (Assigned)" else staff.name,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) ForestGreen else PrimaryInk
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close", color = SecondaryMuted)
            }
        }
    )
}
