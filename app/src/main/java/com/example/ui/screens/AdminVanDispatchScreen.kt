package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserRole
import com.example.data.model.VanDispatchItemEntity
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleCard
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.ApplePrimaryButton
import com.example.ui.components.AppleStatusPill
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminVanDispatchScreen(
    viewModel: AgencyViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val users by viewModel.allUsers.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val vanInventories by viewModel.vanInventories.collectAsStateWithLifecycle()
    val dispatches by viewModel.dispatches.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val dispatchTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    // 4 Delivery Staff lines (Line 1 to Line 4)
    val deliveryStaff = users.filter { it.role == UserRole.STAFF }
    var selectedStaffId by remember(deliveryStaff) {
        mutableStateOf(deliveryStaff.firstOrNull()?.id ?: "USR-STAFF-01")
    }

    val selectedStaff = deliveryStaff.find { it.id == selectedStaffId }
        ?: deliveryStaff.firstOrNull()

    // Quantities to dispatch: productId -> (trayQuantity, pieceQuantity)
    val trayQuantities = remember { mutableStateMapOf<String, Int>() }
    val pieceQuantities = remember { mutableStateMapOf<String, Int>() }
    var notes by remember { mutableStateOf("") }

    val currentStaffVanStock = vanInventories.filter { it.staffId == selectedStaffId }
        .associateBy { it.productId }

    val totalTraysToDispatch = trayQuantities.values.sum()
    val totalPiecesToDispatch = pieceQuantities.values.sum()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = WarmOffWhite,
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Column {
                        Text(
                            text = "Dispatch Stock to Vehicle",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PureWhite,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Assign daily stock • Updates cloud stock ledger",
                            fontSize = 11.5.sp,
                            color = PureWhite.copy(alpha = 0.82f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            onBack()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("van_dispatch_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = PureWhite)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ForestGreen)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(WarmOffWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Info Card
            item {
                AppleCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AppleIconBadge(
                            icon = Icons.Outlined.LocalShipping,
                            badgeSize = 40.dp,
                            iconSize = 22.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Warehouse Dispatch Dock",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = PrimaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Authorized: ${activeAdminSession?.name ?: currentUser.name} (Admin)",
                                fontSize = 11.5.sp,
                                color = SecondaryMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        AppleStatusPill(
                            text = "Arokya Cold Chain",
                            containerColor = SoftSage,
                            contentColor = ForestGreen
                        )
                    }
                }
            }

            // Step 1: Select Delivery Line / Staff Van
            item {
                AppleCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "1. Select Delivery Line & Staff Vehicle",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    deliveryStaff.forEach { staff ->
                        val isSelected = staff.id == selectedStaffId
                        Surface(
                            color = if (isSelected) SoftSage else WarmOffWhite,
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) ForestGreen else HairlineBorder
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable {
                                    AppSoundEffectManager.playClick()
                                    selectedStaffId = staff.id
                                }
                                .testTag("select_line_${staff.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Outlined.DirectionsCar,
                                        contentDescription = null,
                                        tint = if (isSelected) ForestGreen else SecondaryMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            staff.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = if (isSelected) ForestGreen else PrimaryInk
                                        )
                                        Text(
                                            staff.route,
                                            fontSize = 12.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = ForestGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Step 2: Product Allocation (Trays & Individual Pouches)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "2. Allocate Arokya Stock to Van",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    AppleStatusPill(
                        text = "Line Total: ${totalTraysToDispatch}T | ${totalPiecesToDispatch}P",
                        containerColor = SoftSage,
                        contentColor = ForestGreen
                    )
                }
            }

            items(products, key = { it.id }) { product ->
                val existingStock = currentStaffVanStock[product.id]
                val currentTrays = trayQuantities[product.id] ?: 0
                val currentPieces = pieceQuantities[product.id] ?: 0

                AppleCard(
                    contentPadding = 14.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                product.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = PrimaryInk
                            )
                            Text(
                                "${product.category} • MRP ₹${product.mrp} • Rate ₹${product.sellingPrice}",
                                fontSize = 12.sp,
                                color = SecondaryMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "Warehouse: ${product.stockQty} Trays",
                                fontSize = 11.5.sp,
                                color = if (product.stockQty > 5) ForestGreen else CrimsonError,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Van Now: ${existingStock?.trayStock ?: 0}T / ${existingStock?.pieceStock ?: 0}P",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = if (currentTrays > 0) currentTrays.toString() else "",
                            onValueChange = { input ->
                                val qty = input.filter { it.isDigit() }.toIntOrNull() ?: 0
                                trayQuantities[product.id] = qty.coerceAtMost(product.stockQty)
                            },
                            label = { Text("Trays / Crates", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("dispatch_trays_${product.id}"),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = if (currentPieces > 0) currentPieces.toString() else "",
                            onValueChange = { input ->
                                val qty = input.filter { it.isDigit() }.toIntOrNull() ?: 0
                                pieceQuantities[product.id] = qty
                            },
                            label = { Text("Loose Pouches", fontSize = 11.5.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = AgencyInputDefaults.inputColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("dispatch_pieces_${product.id}"),
                            singleLine = true
                        )
                    }
                }
            }

            // Step 3: Dispatch Execution
            item {
                AppleCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "3. Dispatch Confirmation",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Gate Pass & Dispatch Notes") },
                        placeholder = { Text("e.g. Morning 5:30 AM dispatch, 4°C chilled", color = SecondaryMuted) },
                        colors = AgencyInputDefaults.inputColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    ApplePrimaryButton(
                        text = "Confirm Dispatch ($totalTraysToDispatch Trays / $totalPiecesToDispatch Pcs)",
                        leadingIcon = Icons.AutoMirrored.Outlined.Send,
                        enabled = selectedStaff != null && (totalTraysToDispatch > 0 || totalPiecesToDispatch > 0),
                        onClick = {
                            if (selectedStaff != null && (totalTraysToDispatch > 0 || totalPiecesToDispatch > 0)) {
                                AppSoundEffectManager.playActionSuccess()
                                val dispatchItems = products.mapNotNull { prod ->
                                    val trays = trayQuantities[prod.id] ?: 0
                                    val pieces = pieceQuantities[prod.id] ?: 0
                                    if (trays > 0 || pieces > 0) {
                                        VanDispatchItemEntity(
                                            dispatchId = "",
                                            productId = prod.id,
                                            productName = prod.name,
                                            trayQuantity = trays,
                                            pieceQuantity = pieces
                                        )
                                    } else null
                                }
                                viewModel.dispatchStockToVan(
                                    staff = selectedStaff,
                                    items = dispatchItems,
                                    notes = notes
                                ) {
                                    trayQuantities.clear()
                                    pieceQuantities.clear()
                                    notes = ""
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_van_dispatch_button")
                    )
                }
            }

            // Step 4: Today's Dispatch Log
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, tint = ForestGreen, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "Today's Van Dispatches (${dispatches.size})",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = PrimaryInk
                    )
                }
            }

            if (dispatches.isEmpty()) {
                item {
                    AppleCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No dispatches recorded today yet. Select a line above to dispatch stock.",
                            fontSize = 12.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
            } else {
                items(dispatches, key = { it.id }) { disp ->
                    val timeStr = dispatchTimeFormat.format(Date(disp.timestamp))
                    AppleCard(
                        contentPadding = 14.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${disp.staffName} (${disp.route})",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = PrimaryInk
                                )
                                Text(
                                    "Dispatched by ${disp.dispatchedByAdminName} at $timeStr",
                                    fontSize = 11.5.sp,
                                    color = SecondaryMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AppleStatusPill(
                                text = "${disp.totalTrays} Trays / ${disp.totalPieces} Pcs",
                                containerColor = SoftSage,
                                contentColor = ForestGreen
                            )
                        }
                    }
                }
            }
        }
    }
}
