package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ProductEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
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
 * Category Management Dialog for VJ AGENCY Admins.
 * Allows creating, editing, and deleting product categories,
 * as well as assigning one or more categories to products.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryManagementDialog(
    viewModel: AgencyViewModel,
    onDismiss: () -> Unit
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Categories List, 1: Assign to Products
    var editingCategory by remember { mutableStateOf<ArokyaCategoryEntity?>(null) }
    var isCreatingCategory by remember { mutableStateOf(false) }
    var categoryToDelete by remember { mutableStateOf<ArokyaCategoryEntity?>(null) }
    var productForAssignment by remember { mutableStateOf<ProductEntity?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    AppleIconBadge(icon = Icons.Outlined.Category)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Category Manager",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = SecondaryMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .imePadding()
            ) {
                // Tab Selection
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = CardSurface,
                    contentColor = ForestGreen,
                    indicator = {
                        TabRowDefaults.PrimaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(selectedTab, matchContentSize = false),
                            color = ForestGreen
                        )
                    }
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        selectedContentColor = ForestGreen,
                        unselectedContentColor = SecondaryMuted,
                        text = {
                            Text(
                                "Categories (${categories.size})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tab_manage_categories")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        selectedContentColor = ForestGreen,
                        unselectedContentColor = SecondaryMuted,
                        text = {
                            Text(
                                "Assign Products",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tab_assign_categories")
                    )
                }

                if (statusMessage != null) {
                    Surface(
                        color = SoftSage,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = statusMessage ?: "",
                            color = ForestGreen,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (selectedTab) {
                    0 -> {
                        // TAB 0: CATEGORY LIST & CREATE
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Active Categories",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryInk
                            )
                            Button(
                                onClick = {
                                    AppSoundEffectManager.playClick()
                                    isCreatingCategory = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreen,
                                    contentColor = PureWhite
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_add_category")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (categories.isEmpty()) {
                            Surface(
                                color = WarmOffWhite,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp)
                            ) {
                                Text(
                                    text = "No categories found. Tap 'Add Category' to create one.",
                                    fontSize = 12.5.sp,
                                    color = SecondaryMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(categories, key = { it.id }) { cat ->
                                    val assignedCount = products.count { it.matchesCategory(cat.name) }
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                                        border = BorderStroke(1.dp, HairlineBorder),
                                        shape = RoundedCornerShape(14.dp),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("category_item_${cat.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = cat.name,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PrimaryInk
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        color = WarmOffWhite,
                                                        shape = RoundedCornerShape(6.dp),
                                                        border = BorderStroke(1.dp, HairlineBorder)
                                                    ) {
                                                        Text(
                                                            text = "$assignedCount items",
                                                            fontSize = 10.sp,
                                                            color = SecondaryMuted,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                if (cat.description.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = cat.description,
                                                        fontSize = 11.5.sp,
                                                        color = SecondaryMuted,
                                                        maxLines = 2
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "Starting Price: ₹${cat.startingPrice.toInt()} | Range: ${cat.priceRange}",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = ForestGreen
                                                )
                                            }

                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        AppSoundEffectManager.playClick()
                                                        editingCategory = cat
                                                    },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Edit,
                                                        contentDescription = "Edit Category",
                                                        tint = ForestGreen,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        AppSoundEffectManager.playClick()
                                                        categoryToDelete = cat
                                                    },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Delete,
                                                        contentDescription = "Delete Category",
                                                        tint = CrimsonError,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // TAB 1: PRODUCT MULTI-CATEGORY ASSIGNMENT
                        Text(
                            text = "Assign Products to One or More Categories",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "Tap any product to check/uncheck multiple categories.",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(products, key = { it.id }) { product ->
                                val assignedCategories = product.categoryList
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            AppSoundEffectManager.playClick()
                                            productForAssignment = product
                                        }
                                        .testTag("assign_prod_${product.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = product.name,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PrimaryInk
                                            )
                                            Text(
                                                text = "SKU: ${product.sku} | Unit: ${product.unit}",
                                                fontSize = 10.5.sp,
                                                color = SecondaryMuted
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                            ) {
                                                if (assignedCategories.isEmpty()) {
                                                    Surface(
                                                        color = CrimsonErrorBg,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "No category assigned",
                                                            fontSize = 10.sp,
                                                            color = CrimsonError,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                } else {
                                                    assignedCategories.forEach { cName ->
                                                        Surface(
                                                            color = SoftSage,
                                                            shape = RoundedCornerShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = cName,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = ForestGreen,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        OutlinedButton(
                                            onClick = {
                                                AppSoundEffectManager.playClick()
                                                productForAssignment = product
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, HairlineBorder),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = WarmOffWhite,
                                                contentColor = ForestGreen
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Assign", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    )

    // DIALOG: CREATE CATEGORY
    if (isCreatingCategory) {
        CreateOrEditCategoryDialog(
            category = null,
            onDismiss = { isCreatingCategory = false },
            onSave = { name, desc, startPrice, imgUrl ->
                viewModel.createCategory(
                    name = name,
                    description = desc,
                    startingPrice = startPrice,
                    imageUrl = imgUrl,
                    onSuccess = { created ->
                        statusMessage = "Created category '${created.name}' successfully."
                        isCreatingCategory = false
                    },
                    onError = { err ->
                        statusMessage = "Error: $err"
                    }
                )
            }
        )
    }

    // DIALOG: EDIT CATEGORY
    editingCategory?.let { currentEditingCategory ->
        CreateOrEditCategoryDialog(
            category = currentEditingCategory,
            onDismiss = { editingCategory = null },
            onSave = { name, desc, startPrice, imgUrl ->
                val updated = currentEditingCategory.copy(
                    name = name,
                    description = desc,
                    startingPrice = startPrice,
                    imageUrl = imgUrl
                )
                viewModel.updateCategory(
                    category = updated,
                    onSuccess = {
                        statusMessage = "Updated category '${it.name}' successfully."
                        editingCategory = null
                    },
                    onError = { err ->
                        statusMessage = "Error: $err"
                    }
                )
            }
        )
    }

    // DIALOG: CONFIRM DELETE CATEGORY
    categoryToDelete?.let { cat ->
        AlertDialog(
            onDismissRequest = { categoryToDelete = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Delete Category?", fontWeight = FontWeight.SemiBold, color = CrimsonError)
            },
            text = {
                Text(
                    text = "Are you sure you want to delete category '${cat.name}'? Existing products will retain their other categories.",
                    color = PrimaryInk
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.deleteCategory(
                            categoryId = cat.id,
                            onSuccess = {
                                statusMessage = "Category '${cat.name}' deleted."
                                categoryToDelete = null
                            },
                            onError = { err ->
                                statusMessage = "Error: $err"
                                categoryToDelete = null
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonError,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Delete Permanently", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { categoryToDelete = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            }
        )
    }

    // DIALOG: ASSIGN MULTIPLE CATEGORIES TO A PRODUCT
    productForAssignment?.let { product ->
        val selectedCategories = remember(product.id) {
            mutableStateListOf<String>().apply {
                addAll(product.categoryList)
            }
        }

        AlertDialog(
            onDismissRequest = { productForAssignment = null },
            containerColor = CardSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Column {
                    Text(
                        text = "Assign Categories",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = product.name,
                        fontSize = 12.sp,
                        color = SecondaryMuted
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Select all categories that apply to this product:",
                        fontSize = 12.sp,
                        color = SecondaryMuted,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        items(categories, key = { it.id }) { cat ->
                            val isChecked = selectedCategories.any { it.equals(cat.name, ignoreCase = true) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        if (isChecked) {
                                            selectedCategories.removeAll { it.equals(cat.name, ignoreCase = true) }
                                        } else {
                                            selectedCategories.add(cat.name)
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (!selectedCategories.any { it.equals(cat.name, ignoreCase = true) }) {
                                                selectedCategories.add(cat.name)
                                            }
                                        } else {
                                            selectedCategories.removeAll { it.equals(cat.name, ignoreCase = true) }
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = ForestGreen)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = cat.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isChecked) ForestGreen else PrimaryInk
                                    )
                                    if (cat.description.isNotBlank()) {
                                        Text(
                                            text = cat.description,
                                            fontSize = 10.5.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = HairlineBorder)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppSoundEffectManager.playActionSuccess()
                        viewModel.assignProductCategories(
                            productId = product.id,
                            categoryList = selectedCategories.toList(),
                            onSuccess = {
                                statusMessage = "Updated categories for '${product.name}'."
                                productForAssignment = null
                            },
                            onError = { err ->
                                statusMessage = "Error: $err"
                                productForAssignment = null
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Save Categories", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { productForAssignment = null },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = PrimaryInk)
                }
            }
        )
    }
}

/**
 * Inner modal for Creating or Editing a single Category.
 */
@Composable
private fun CreateOrEditCategoryDialog(
    category: ArokyaCategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, desc: String, startPrice: Double, imgUrl: String) -> Unit
) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var description by remember { mutableStateOf(category?.description ?: "") }
    var startingPriceText by remember { mutableStateOf(category?.startingPrice?.toString() ?: "30.0") }
    var imageUrl by remember { mutableStateOf(category?.imageUrl ?: "") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (category == null) "Create Product Category" else "Edit Category",
                fontWeight = FontWeight.SemiBold,
                color = PrimaryInk,
                fontSize = 17.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (errorMessage != null) {
                    Surface(
                        color = CrimsonErrorBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            color = CrimsonError,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Category Name (e.g. Flavoured Milk)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_category_name")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_category_desc")
                )

                OutlinedTextField(
                    value = startingPriceText,
                    onValueChange = { startingPriceText = it },
                    label = { Text("Starting Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_category_price")
                )

                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = { imageUrl = it },
                    label = { Text("Image / Asset URL (Optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        errorMessage = "Category name is required."
                        return@Button
                    }
                    val price = startingPriceText.toDoubleOrNull() ?: 0.0
                    AppSoundEffectManager.playActionSuccess()
                    onSave(name.trim(), description.trim(), price, imageUrl.trim())
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_save_category")
            ) {
                Text(
                    text = if (category == null) "Create Category" else "Save Changes",
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", color = PrimaryInk)
            }
        }
    )
}
