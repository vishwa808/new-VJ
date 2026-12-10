package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.ProductEntity
import com.example.data.model.UserRole
import com.example.ui.AgencyViewModel
import com.example.ui.components.AppleIconBadge
import com.example.ui.components.CategoryManagementDialog
import com.example.ui.components.ManageProductVariantsDialog
import com.example.ui.components.ProductPackagingImage
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.util.AppSoundEffectManager
import com.example.util.CoilImageDownscalingPolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProductCatalogScreen(viewModel: AgencyViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val variants by viewModel.variants.collectAsStateWithLifecycle()
    val variantsByProduct = remember(variants) { variants.groupBy { it.productId } }
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val activeAdminSession by viewModel.activeAdminSession.collectAsStateWithLifecycle()
    val roomCategories by viewModel.categories.collectAsStateWithLifecycle()
    val liveSnapshotStatus by viewModel.liveSnapshotStatus.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var restockingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var managingVariantsProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showCategoryManagerDialog by remember { mutableStateOf(false) }

    val isAdmin = (activeAdminSession ?: currentUser).role == UserRole.ADMIN

    // Ensure live catalog SnapshotListener stream is active when opening catalog
    androidx.compose.runtime.LaunchedEffect(liveSnapshotStatus.productsLive) {
        if (!liveSnapshotStatus.productsLive) {
            viewModel.triggerRealtimePoll()
        }
    }

    val categories = remember(roomCategories, products) {
        (listOf("All") + roomCategories.map { it.name } + products.flatMap { it.categoryList }).distinct()
    }

    val filteredProducts = remember(products, selectedCategory, searchQuery) {
        products.filter {
            val matchesCategory = it.matchesCategory(selectedCategory)
            val matchesSearch = it.name.contains(searchQuery, ignoreCase = true) ||
                it.sku.contains(searchQuery, ignoreCase = true) ||
                it.unit.contains(searchQuery, ignoreCase = true) ||
                it.category.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(com.example.ui.theme.WarmOffWhite)
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp)
    ) {
        // VJ Arokya Scope Banner & Strict RBAC Info
        com.example.ui.components.AppleCard(
            containerColor = if (isAdmin) com.example.ui.theme.AlertAmberBg else com.example.ui.theme.SoftSage,
            borderColor = if (isAdmin) com.example.ui.theme.AlertAmber.copy(alpha = 0.35f) else com.example.ui.theme.ForestGreen.copy(alpha = 0.25f),
            contentPadding = 14.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.example.ui.components.AppleIconBadge(
                    icon = if (isAdmin) androidx.compose.material.icons.Icons.Outlined.Lock else androidx.compose.material.icons.Icons.Outlined.VisibilityOff,
                    containerColor = com.example.ui.theme.PureWhite,
                    iconTint = if (isAdmin) com.example.ui.theme.AlertAmber else com.example.ui.theme.ForestGreen,
                    badgeSize = 36.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAdmin) "VJ Admin: Arokya Price & Cost Control" else "VJ Staff: Arokya Catalog (Costs Hidden)",
                        fontWeight = FontWeight.SemiBold,
                        color = com.example.ui.theme.PrimaryInk,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = if (isAdmin) {
                            "Manage pack sizes, crates, MRP, selling rates, and factory purchase costs."
                        } else {
                            "View crate sizes, MRP, and selling prices. Purchase costs remain hidden."
                        },
                        fontSize = 11.5.sp,
                        color = com.example.ui.theme.SecondaryMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search Arokya milk, curd, paneer, ghee...", fontSize = 13.sp, color = com.example.ui.theme.SecondaryMuted) },
            leadingIcon = { Icon(androidx.compose.material.icons.Icons.Outlined.Search, contentDescription = null, tint = com.example.ui.theme.SecondaryMuted) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = AgencyInputDefaults.inputColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("product_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Arokya Product Categories Showcase Cards (Room Database Schema)
        if (roomCategories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                roomCategories.forEach { cat ->
                    val isSelected = selectedCategory.equals(cat.name, ignoreCase = true) ||
                        (selectedCategory != "All" && cat.name.contains(selectedCategory, ignoreCase = true))

                    Surface(
                        color = if (isSelected) com.example.ui.theme.SoftSage else com.example.ui.theme.PureWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) com.example.ui.theme.ForestGreen else com.example.ui.theme.HairlineBorder
                        ),
                        modifier = Modifier
                            .clickable {
                                AppSoundEffectManager.playClick()
                                selectedCategory = if (isSelected) "All" else cat.name
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            val imgContext = androidx.compose.ui.platform.LocalContext.current
                            val chipImageRequest = remember(cat.imageUrl, imgContext) {
                                CoilImageDownscalingPolicy.buildCompactThumbnailRequest(imgContext, cat.imageUrl)
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(com.example.ui.theme.WarmOffWhite, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                SubcomposeAsyncImage(
                                    model = chipImageRequest,
                                    contentDescription = cat.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    error = {
                                        Icon(
                                            androidx.compose.material.icons.Icons.Outlined.Inventory,
                                            contentDescription = null,
                                            tint = com.example.ui.theme.ForestGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(cat.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = com.example.ui.theme.PrimaryInk)
                                Text("From ₹${String.format(Locale.US, "%.0f", cat.startingPrice)}", fontSize = 10.5.sp, color = com.example.ui.theme.ForestGreen, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // Arokya Category Filter Chips & Manage Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium) },
                        shape = RoundedCornerShape(999.dp),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = com.example.ui.theme.HairlineBorder,
                            selectedBorderColor = com.example.ui.theme.ForestGreen
                        ),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = com.example.ui.theme.ForestGreen,
                            selectedLabelColor = com.example.ui.theme.PureWhite,
                            containerColor = com.example.ui.theme.PureWhite,
                            labelColor = com.example.ui.theme.PrimaryInk
                        )
                    )
                }
            }
            if (isAdmin) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        AppSoundEffectManager.playClick()
                        showCategoryManagerDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.ForestGreen),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Categories", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = com.example.ui.theme.PureWhite)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filteredProducts, key = { it.id }) { product ->
                com.example.ui.components.AppleCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductPackagingImage(product = product, size = 60.dp)

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = product.name,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = com.example.ui.theme.PrimaryInk
                                    )
                                    Text(
                                        text = "${product.category} • ${product.displayPackSize} • ${product.safeTrayCount} pcs/tray",
                                        fontSize = 11.5.sp,
                                        color = com.example.ui.theme.SecondaryMuted
                                    )
                                    if (!product.isRateConfigured) {
                                        Text(
                                            text = "Rate Pending (Admin configuration needed)",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = com.example.ui.theme.AlertAmber
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                com.example.ui.components.AppleStatusPill(
                                    text = "${product.stockQty} crt",
                                    containerColor = if (product.stockQty <= 5) com.example.ui.theme.CrimsonErrorBg else com.example.ui.theme.SoftSage,
                                    contentColor = if (product.stockQty <= 5) com.example.ui.theme.CrimsonError else com.example.ui.theme.ForestGreen
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = com.example.ui.theme.HairlineBorder)

                    // Price Grid for Arokya Crate / Unit
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Retail MRP", fontSize = 11.sp, color = com.example.ui.theme.SecondaryMuted)
                            Text(
                                "₹${String.format(Locale.US, "%.2f", product.mrp)}",
                                style = com.example.ui.theme.TabularAmountStyle,
                                fontSize = 14.sp,
                                color = com.example.ui.theme.PrimaryInk
                            )
                        }
                        Column {
                            Text("VJ Selling Rate", fontSize = 11.sp, color = com.example.ui.theme.SecondaryMuted)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "₹${String.format(Locale.US, "%.2f", product.sellingPrice)}",
                                    style = com.example.ui.theme.TabularAmountStyle,
                                    fontSize = 15.sp,
                                    color = com.example.ui.theme.ForestGreen
                                )
                                if (product.updatedAt > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    com.example.ui.components.AppleStatusPill(
                                        text = "Fixed",
                                        containerColor = com.example.ui.theme.SoftSage,
                                        contentColor = com.example.ui.theme.ForestGreen
                                    )
                                }
                            }
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", product.pieceSellingPrice)}/pc (${product.safeTrayCount} pcs/tray)",
                                fontSize = 10.5.sp,
                                color = com.example.ui.theme.SecondaryMuted
                            )
                            if (product.updatedAt > 0) {
                                val updatedDateFormat = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
                                val dateStr = try {
                                    updatedDateFormat.format(Date(product.updatedAt))
                                } catch (_: Exception) { "" }
                                if (dateStr.isNotBlank()) {
                                    Text("Updated: $dateStr", fontSize = 10.sp, color = com.example.ui.theme.ForestGreen, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Retailer Margin", fontSize = 11.sp, color = com.example.ui.theme.SecondaryMuted)
                            Text(
                                "₹${String.format(Locale.US, "%.1f", product.retailerMarginPerUnit)} (${String.format(Locale.US, "%.1f", product.retailerMarginPercentage)}%)",
                                style = com.example.ui.theme.TabularAmountStyle,
                                fontSize = 13.sp,
                                color = com.example.ui.theme.AlertAmber
                            )
                        }
                    }

                    val productVariants = variantsByProduct[product.id].orEmpty()
                    if (productVariants.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            productVariants.forEach { v ->
                                val effRate = v.effectiveSellingPrice(product.sellingPrice)
                                Surface(
                                    color = com.example.ui.theme.SoftSage,
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.HairlineBorder)
                                ) {
                                    Text(
                                        text = "${v.attributeValue} • ${v.sku} • ₹${String.format(Locale.US, "%.0f", effRate)} (${v.stockQty} crt)",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = com.example.ui.theme.ForestGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Admin Confidential Section (Hatsun Dairy Purchase Cost & VJ Margin)
                    Spacer(modifier = Modifier.height(12.dp))
                    if (isAdmin) {
                        Surface(
                            color = com.example.ui.theme.WarmOffWhite,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.HairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(
                                    text = "VJ Dairy Cost: ₹${String.format(Locale.US, "%.2f", product.purchaseCost)} / crate",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = com.example.ui.theme.PrimaryInk
                                )
                                Text(
                                    text = "VJ Margin: ₹${String.format(Locale.US, "%.2f", product.agencyMarginPerUnit)} (${String.format(Locale.US, "%.1f", product.agencyMarginPercentage)}%)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = com.example.ui.theme.ForestGreen
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { managingVariantsProduct = product },
                                        border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.HairlineBorder),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("catalog_manage_variants_${product.id}")
                                    ) {
                                        Text("Variants (${productVariants.size})", fontSize = 11.sp, color = com.example.ui.theme.PrimaryInk, fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedButton(
                                        onClick = { restockingProduct = product },
                                        border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.HairlineBorder),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Text("Stock", fontSize = 11.sp, color = com.example.ui.theme.PrimaryInk, fontWeight = FontWeight.SemiBold)
                                    }
                                    Button(
                                        onClick = { editingProduct = product },
                                        colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.ForestGreen),
                                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("edit_price_btn_${product.id}")
                                    ) {
                                        Icon(androidx.compose.material.icons.Icons.Outlined.Edit, contentDescription = null, tint = com.example.ui.theme.PureWhite, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("VJ Price", fontSize = 11.sp, color = com.example.ui.theme.PureWhite, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            color = com.example.ui.theme.WarmOffWhite,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, com.example.ui.theme.HairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    androidx.compose.material.icons.Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = com.example.ui.theme.SecondaryMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Purchase cost & agency profit hidden (Owner/Admin only)",
                                    fontSize = 11.sp,
                                    color = com.example.ui.theme.SecondaryMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Admin Edit Selling Price Dialog
    editingProduct?.let { product ->
        var newPriceStr by remember { mutableStateOf(product.sellingPrice.toString()) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingProduct = null },
            containerColor = CardSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppleIconBadge(icon = Icons.Outlined.Edit, badgeSize = 36.dp, iconSize = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Update VJ Selling Price", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
                }
            },
            text = {
                Column {
                    Text(
                        text = product.name,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Packing: ${product.unit} | MRP: ₹${product.mrp} | Current VJ Rate: ₹${product.sellingPrice}",
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPriceStr,
                        onValueChange = {
                            newPriceStr = it
                            errorMessage = null
                        },
                        label = { Text("New VJ Selling Price per Crate (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth().testTag("new_price_input")
                    )
                    errorMessage?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(it, color = CrimsonError, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = newPriceStr.toDoubleOrNull()
                        if (parsed == null || parsed <= 0) {
                            errorMessage = "Please enter a valid price greater than 0"
                        } else if (parsed > product.mrp) {
                            errorMessage = "Selling price cannot exceed MRP (₹${product.mrp})"
                        } else {
                            viewModel.updateSellingPrice(product.id, parsed)
                            editingProduct = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_price_btn")
                ) {
                    Text("Save New Price", color = PureWhite, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { editingProduct = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            }
        )
    }

    // Admin Restock / Crate Stock Adjustment Dialog
    restockingProduct?.let { product ->
        var qtyStr by remember { mutableStateOf("20") }

        AlertDialog(
            onDismissRequest = { restockingProduct = null },
            containerColor = CardSurface,
            title = {
                Text("Adjust Arokya Crate Stock", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = PrimaryInk)
            },
            text = {
                Column {
                    Text(text = product.name, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                    Text("Current stock: ${product.stockQty} crates (${product.unit})", fontSize = 12.sp, color = SecondaryMuted)
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = qtyStr,
                        onValueChange = { qtyStr = it },
                        label = { Text("Quantity in Crates to Add") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = qtyStr.toIntOrNull() ?: 0
                        if (qty > 0) {
                            viewModel.restockProduct(product.id, qty)
                            restockingProduct = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Add Crates", color = PureWhite, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { restockingProduct = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            }
        )
    }

    if (showCategoryManagerDialog) {
        CategoryManagementDialog(
            viewModel = viewModel,
            onDismiss = { showCategoryManagerDialog = false }
        )
    }

    managingVariantsProduct?.let { targetProd ->
        val liveProduct = products.find { it.id == targetProd.id } ?: targetProd
        val productVariants = variantsByProduct[liveProduct.id].orEmpty()
        ManageProductVariantsDialog(
            product = liveProduct,
            variants = productVariants,
            viewModel = viewModel,
            onDismiss = { managingVariantsProduct = null }
        )
    }
}
