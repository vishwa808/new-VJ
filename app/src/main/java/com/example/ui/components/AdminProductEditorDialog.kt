package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Remove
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProductEntity
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.CardSurface
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.util.Locale
import kotlin.math.roundToLong

private fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0

/**
 * Admin-only Add / Edit Product Dialog supporting flexible quantity/pack sizes,
 * individual per-product tray counts, and live single-piece <-> full-tray rate calculation.
 */
@Composable
fun AdminProductEditorDialog(
    existingProduct: ProductEntity?,
    availableCategories: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        sku: String,
        category: String,
        packSize: String,
        trayCount: Int,
        mrpTray: Double,
        sellingPriceTray: Double,
        purchaseCostTray: Double,
        stockQty: Int
    ) -> Unit
) {
    val isEdit = existingProduct != null
    val initialTrayCount = existingProduct?.safeTrayCount ?: 12

    var nameInput by remember(existingProduct?.id) { mutableStateOf(existingProduct?.name ?: "") }
    var skuInput by remember(existingProduct?.id) { mutableStateOf(existingProduct?.sku ?: "") }
    var categoryInput by remember(existingProduct?.id) {
        mutableStateOf(existingProduct?.category ?: availableCategories.firstOrNull { !it.equals("All", ignoreCase = true) } ?: "Milk")
    }
    var packSizeInput by remember(existingProduct?.id) {
        mutableStateOf(existingProduct?.displayPackSize ?: "500ML")
    }
    var trayCountText by remember(existingProduct?.id) { mutableStateOf(initialTrayCount.toString()) }

    var piecePurchaseText by remember(existingProduct?.id) {
        val initVal = existingProduct?.piecePurchaseCost ?: 0.0
        mutableStateOf(if (initVal > 0.0) String.format(Locale.US, "%.2f", initVal) else "")
    }
    var pieceRetailerText by remember(existingProduct?.id) {
        val initVal = existingProduct?.pieceSellingPrice ?: 0.0
        mutableStateOf(if (initVal > 0.0) String.format(Locale.US, "%.2f", initVal) else "")
    }
    var pieceMrpText by remember(existingProduct?.id) {
        val initVal = existingProduct?.pieceMrp ?: 0.0
        mutableStateOf(if (initVal > 0.0) String.format(Locale.US, "%.2f", initVal) else "")
    }
    var stockQtyText by remember(existingProduct?.id) {
        mutableStateOf((existingProduct?.stockQty ?: 10).toString())
    }
    var validationError by remember(existingProduct?.id) { mutableStateOf<String?>(null) }

    val trayCount = (trayCountText.toIntOrNull() ?: 1).coerceAtLeast(1)
    val piecePurchase = piecePurchaseText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val pieceRetailer = pieceRetailerText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val pieceMrp = pieceMrpText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val stockQty = (stockQtyText.toIntOrNull() ?: 0).coerceAtLeast(0)

    val trayPurchase = roundCurrency(piecePurchase * trayCount)
    val trayRetailer = roundCurrency(pieceRetailer * trayCount)
    val trayMrp = roundCurrency(pieceMrp * trayCount)
    val profitFromRetailer = roundCurrency((trayRetailer - trayPurchase).coerceAtLeast(0.0))
    val profitFromCustomer = roundCurrency((trayMrp - trayPurchase).coerceAtLeast(0.0))

    val categoryOptions = remember(availableCategories, categoryInput) {
        (listOf("Milk", "Curd", "Paneer", "Buttermilk") +
            availableCategories.filter { !it.equals("All", ignoreCase = true) && it.isNotBlank() } +
            listOf(categoryInput).filter { it.isNotBlank() })
            .distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("admin_product_editor_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppleIconBadge(
                    icon = Icons.Outlined.Inventory2,
                    badgeSize = 38.dp,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isEdit) "Edit Product Configuration" else "Add New Dairy Product",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryInk
                    )
                    Text(
                        text = "Admin Only • Product-Specific Pack Size & Tray Count",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Name & SKU
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = {
                        nameInput = it
                        validationError = null
                    },
                    label = { Text("Product Name *") },
                    placeholder = { Text("e.g., 500ML MILK (Full Cream) or 200G Paneer") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_editor_name_input")
                )

                OutlinedTextField(
                    value = skuInput,
                    onValueChange = { skuInput = it },
                    label = { Text("SKU Code (Optional — Auto-generated)") },
                    placeholder = { Text("e.g., VJ-MLK-FC500") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_editor_sku_input")
                )

                // 2. Category chips + custom category entry
                Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryInk)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categoryOptions.forEach { cat ->
                        FilterChip(
                            selected = categoryInput.equals(cat, ignoreCase = true),
                            onClick = {
                                AppSoundEffectManager.playClick()
                                categoryInput = cat
                            },
                            label = { Text(cat, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = categoryInput.equals(cat, ignoreCase = true),
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = categoryInput,
                    onValueChange = { categoryInput = it },
                    label = { Text("Category Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_editor_category_input")
                )

                HorizontalDivider(color = HairlineBorder)

                // 3. Flexible Quantity / Pack Size & Individual Tray Count
                Text("Pack Size & Individual Tray Count", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryInk)
                OutlinedTextField(
                    value = packSizeInput,
                    onValueChange = {
                        packSizeInput = it
                        validationError = null
                    },
                    label = { Text("Quantity / Pack Size * (e.g. 500ML, 200G, 75ML)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_editor_pack_size_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val next = (trayCount - 1).coerceAtLeast(1)
                            trayCountText = next.toString()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("product_editor_tray_dec")
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Decrease tray count", modifier = Modifier.size(16.dp))
                        Text("1", fontWeight = FontWeight.Bold)
                    }

                    OutlinedTextField(
                        value = trayCountText,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }
                            trayCountText = clean
                            validationError = null
                        },
                        label = { Text("Pieces / Tray *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_editor_tray_count_input")
                    )

                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            val next = trayCount + 1
                            trayCountText = next.toString()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("product_editor_tray_inc")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Increase tray count", tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Text("1", fontWeight = FontWeight.Bold, color = ForestGreen)
                    }
                }

                HorizontalDivider(color = HairlineBorder)

                // 4. Single-Piece Rates -> Live Auto-Calculated Tray Rates
                Text("Single-Piece Rates (Auto-calculates Tray × $trayCount)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryInk)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = piecePurchaseText,
                        onValueChange = {
                            piecePurchaseText = it
                            validationError = null
                        },
                        label = { Text("Purchase /pc") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_editor_piece_cost_input")
                    )
                    OutlinedTextField(
                        value = pieceRetailerText,
                        onValueChange = {
                            pieceRetailerText = it
                            validationError = null
                        },
                        label = { Text("Retailer /pc") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_editor_piece_retailer_input")
                    )
                    OutlinedTextField(
                        value = pieceMrpText,
                        onValueChange = {
                            pieceMrpText = it
                            validationError = null
                        },
                        label = { Text("MRP /pc") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_editor_piece_mrp_input")
                    )
                }

                // Live Calculated Tray Summary Box
                Surface(
                    color = WarmOffWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Tray Summary (1 Tray = $trayCount × ${packSizeInput.ifBlank { "Unit" }})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Tray Purchase: ₹${String.format(Locale.US, "%.2f", trayPurchase)}",
                                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
                            )
                            Text(
                                "Tray Retailer: ₹${String.format(Locale.US, "%.2f", trayRetailer)}",
                                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Tray MRP: ₹${String.format(Locale.US, "%.2f", trayMrp)}",
                                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = PrimaryInk)
                            )
                            Text(
                                "Retailer Profit: ₹${String.format(Locale.US, "%.2f", profitFromRetailer)}",
                                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ForestGreen)
                            )
                        }
                        Text(
                            text = "Customer Profit / Tray: ₹${String.format(Locale.US, "%.2f", profitFromCustomer)}",
                            style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AlertAmber)
                        )
                    }
                }

                // 5. Stock Quantity (Manual + Steppers)
                Text("Cold-Store Stock (Trays)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrimaryInk)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            stockQtyText = (stockQty - 1).coerceAtLeast(0).toString()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Decrease stock", modifier = Modifier.size(16.dp))
                        Text("1")
                    }
                    OutlinedTextField(
                        value = stockQtyText,
                        onValueChange = { raw -> stockQtyText = raw.filter { it.isDigit() } },
                        label = { Text("Trays in Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_editor_stock_input")
                    )
                    OutlinedButton(
                        onClick = {
                            AppSoundEffectManager.playClick()
                            stockQtyText = (stockQty + 1).toString()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreen),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Increase stock", tint = ForestGreen, modifier = Modifier.size(16.dp))
                        Text("1", color = ForestGreen)
                    }
                }

                validationError?.let { err ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = err,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CrimsonError
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = nameInput.trim()
                    val cleanPack = packSizeInput.trim()
                    val parsedTray = trayCountText.toIntOrNull()
                    if (cleanName.isBlank()) {
                        validationError = "Please enter a product name."
                        return@Button
                    }
                    if (cleanPack.isBlank()) {
                        validationError = "Please enter a pack/quantity size (e.g., 500ML, 200G)."
                        return@Button
                    }
                    if (parsedTray == null || parsedTray < 1) {
                        validationError = "Tray count must be at least 1 piece per tray."
                        return@Button
                    }
                    if (trayMrp > 0.0 && trayRetailer > trayMrp) {
                        validationError = "Retailer selling rate cannot exceed MRP."
                        return@Button
                    }
                    AppSoundEffectManager.playActionSuccess()
                    onSave(
                        cleanName,
                        skuInput.trim(),
                        categoryInput.trim().ifBlank { "Milk" },
                        cleanPack,
                        parsedTray,
                        trayMrp,
                        trayRetailer,
                        trayPurchase,
                        stockQty
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("product_editor_save_btn")
            ) {
                Text(if (isEdit) "Save Product" else "Add Product", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
