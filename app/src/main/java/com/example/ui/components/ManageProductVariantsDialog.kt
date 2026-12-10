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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.data.model.ProductVariantEntity
import com.example.ui.AgencyViewModel
import com.example.ui.theme.AgencyInputDefaults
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

private val VARIANT_ATTRIBUTE_TYPES = listOf("Size", "Color", "Pack", "Fat %", "Edition")

@Composable
fun ManageProductVariantsDialog(
    product: ProductEntity,
    variants: List<ProductVariantEntity>,
    viewModel: AgencyViewModel,
    onDismiss: () -> Unit
) {
    var editingVariantId by remember { mutableStateOf<String?>(null) }
    var attributeType by remember { mutableStateOf("Size") }
    var attributeValue by remember { mutableStateOf("") }
    var skuInput by remember { mutableStateOf("") }
    var stockInput by remember { mutableStateOf("10") }
    var priceAdjInput by remember { mutableStateOf("0") }
    var mrpAdjInput by remember { mutableStateOf("0") }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun resetForm() {
        editingVariantId = null
        attributeType = "Size"
        attributeValue = ""
        skuInput = ""
        stockInput = "10"
        priceAdjInput = "0"
        mrpAdjInput = "0"
        validationError = null
    }

    fun startEditing(v: ProductVariantEntity) {
        editingVariantId = v.id
        attributeType = v.attributeType
        attributeValue = v.attributeValue
        skuInput = v.sku
        stockInput = v.stockQty.toString()
        priceAdjInput = if (v.priceAdjustment == v.priceAdjustment.toInt().toDouble()) {
            v.priceAdjustment.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", v.priceAdjustment)
        }
        mrpAdjInput = if (v.mrpAdjustment == v.mrpAdjustment.toInt().toDouble()) {
            v.mrpAdjustment.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", v.mrpAdjustment)
        }
        validationError = null
    }

    val priceAdjPreview = priceAdjInput.toDoubleOrNull() ?: 0.0
    val mrpAdjPreview = mrpAdjInput.toDoubleOrNull() ?: 0.0
    val effectiveSellingPreview = (product.sellingPrice + priceAdjPreview).coerceAtLeast(1.0)
    val effectiveMrpPreview = (product.mrp + mrpAdjPreview).coerceAtLeast(1.0)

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
                    AppleIconBadge(icon = Icons.Outlined.Inventory2)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Product Variants",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = PrimaryInk
                        )
                        Text(
                            text = product.name,
                            fontSize = 11.5.sp,
                            color = SecondaryMuted
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_close_variants_dialog")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close Variants Dialog", tint = SecondaryMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Parent Product Summary Banner
                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Base SKU: ${product.sku} • Unit: ${product.unit}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PrimaryInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val totalVarStock = if (variants.isNotEmpty()) variants.sumOf { it.stockQty } else product.stockQty
                        Text(
                            text = "Base Rate: ₹${String.format(Locale.US, "%.2f", product.sellingPrice)} | Base MRP: ₹${String.format(Locale.US, "%.2f", product.mrp)} | Total Stock: $totalVarStock Crates",
                            fontSize = 11.sp,
                            color = SecondaryMuted
                        )
                    }
                }

                // Existing Variants List
                Text(
                    text = "Configured Variants (${variants.size})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = PrimaryInk
                )

                if (variants.isEmpty()) {
                    Surface(
                        color = WarmOffWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No variants defined yet. Add a size, color, or pack variant below — each variant tracks its own SKU, independent stock, and price adjustment.",
                            fontSize = 11.5.sp,
                            color = SecondaryMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    variants.forEach { v ->
                        val effPrice = v.effectiveSellingPrice(product.sellingPrice)
                        val effMrp = v.effectiveMrp(product.mrp)
                        val adjLabel = when {
                            v.priceAdjustment > 0 -> "+₹${String.format(Locale.US, "%.0f", v.priceAdjustment)}"
                            v.priceAdjustment < 0 -> "-₹${String.format(Locale.US, "%.0f", kotlin.math.abs(v.priceAdjustment))}"
                            else -> "Base Rate"
                        }

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (editingVariantId == v.id) SoftSage else PureWhite
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (editingVariantId == v.id) ForestGreen else HairlineBorder
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("variant_card_${v.id}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                color = SoftSage,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = v.attributeType.uppercase(Locale.US),
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = ForestGreen,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = v.attributeValue,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                color = PrimaryInk
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "SKU: ${v.sku} • $adjLabel",
                                            fontSize = 11.sp,
                                            color = SecondaryMuted
                                        )
                                        Text(
                                            text = "Effective: ₹${String.format(Locale.US, "%.2f", effPrice)} / crate (MRP ₹${String.format(Locale.US, "%.2f", effMrp)})",
                                            style = TabularAmountStyle.copy(
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ForestGreen
                                            )
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                AppSoundEffectManager.playClick()
                                                startEditing(v)
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("edit_variant_${v.id}")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = "Edit Variant ${v.variantName}",
                                                tint = ForestGreen,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                AppSoundEffectManager.playClick()
                                                if (editingVariantId == v.id) resetForm()
                                                viewModel.deleteProductVariant(v.id, product.id)
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("delete_variant_${v.id}")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = "Delete Variant ${v.variantName}",
                                                tint = CrimsonError,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(color = HairlineBorder)
                                Spacer(modifier = Modifier.height(8.dp))

                                // Manual Stock Adjustment for Variant (-1, +1, and manual number increment)
                                var manualVariantDelta by remember(v.id) { mutableStateOf("") }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Stock: ${v.stockQty} Crates",
                                            style = TabularAmountStyle.copy(
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (v.stockQty <= 5) CrimsonError else ForestGreen
                                            )
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(
                                                onClick = { viewModel.adjustVariantStock(v.id, -1) },
                                                enabled = v.stockQty > 0,
                                                border = BorderStroke(1.dp, HairlineBorder),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("variant_stock_dec_${v.id}")
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Remove,
                                                    contentDescription = "Decrease variant stock by 1",
                                                    tint = PrimaryInk,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("1", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.adjustVariantStock(v.id, 1) },
                                                border = BorderStroke(1.dp, HairlineBorder),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("variant_stock_inc_${v.id}")
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Add,
                                                    contentDescription = "Increase variant stock by 1",
                                                    modifier = Modifier.size(14.dp),
                                                    tint = ForestGreen
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("1", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ForestGreen)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = manualVariantDelta,
                                            onValueChange = { raw ->
                                                manualVariantDelta = raw.filterIndexed { idx, ch ->
                                                    ch.isDigit() || (ch == '-' && idx == 0)
                                                }
                                            },
                                            placeholder = { Text("Manual qty (e.g. 3 or -2)", fontSize = 11.5.sp, color = SecondaryMuted) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = AgencyInputDefaults.inputColors(),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("variant_manual_inc_input_${v.id}")
                                        )
                                        Button(
                                            onClick = {
                                                val delta = manualVariantDelta.toIntOrNull() ?: 0
                                                if (delta != 0) {
                                                    AppSoundEffectManager.playClick()
                                                    viewModel.adjustVariantStock(v.id, delta)
                                                    manualVariantDelta = ""
                                                }
                                            },
                                            enabled = (manualVariantDelta.toIntOrNull() ?: 0) != 0,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ForestGreen,
                                                contentColor = PureWhite
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("variant_manual_inc_apply_${v.id}")
                                        ) {
                                            Text("Apply", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = HairlineBorder)

                // Add / Edit Variant Form
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingVariantId != null) "Edit Variant" else "Add New Variant",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = PrimaryInk
                    )
                    if (editingVariantId != null) {
                        TextButton(
                            onClick = { resetForm() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cancel Edit", fontSize = 12.sp, color = ForestGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Attribute Type Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VARIANT_ATTRIBUTE_TYPES.forEach { type ->
                        FilterChip(
                            selected = attributeType == type,
                            onClick = {
                                AppSoundEffectManager.playClick()
                                attributeType = type
                            },
                            label = { Text(type, fontSize = 11.5.sp, fontWeight = FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ForestGreen,
                                selectedLabelColor = PureWhite,
                                containerColor = WarmOffWhite,
                                labelColor = PrimaryInk
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = attributeType == type,
                                borderColor = HairlineBorder,
                                selectedBorderColor = ForestGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("variant_type_chip_$type")
                        )
                    }
                }

                OutlinedTextField(
                    value = attributeValue,
                    onValueChange = { newVal ->
                        attributeValue = newVal
                        validationError = null
                        if (editingVariantId == null && skuInput.isBlank() && newVal.isNotBlank()) {
                            val suffix = newVal.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "").take(6)
                            if (suffix.isNotEmpty()) {
                                skuInput = "${product.sku}-$suffix"
                            }
                        }
                    },
                    label = { Text("Variant Value * (e.g. 500ml, Blue Pack)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = AgencyInputDefaults.inputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("variant_value_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = skuInput,
                        onValueChange = {
                            skuInput = it
                            validationError = null
                        },
                        label = { Text("Variant SKU *") },
                        placeholder = { Text("${product.sku}-VAR", color = SecondaryMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("variant_sku_input")
                    )

                    OutlinedTextField(
                        value = stockInput,
                        onValueChange = { input ->
                            if (input.all { it.isDigit() }) {
                                stockInput = input
                                validationError = null
                            }
                        },
                        label = { Text("Stock *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("variant_stock_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = priceAdjInput,
                        onValueChange = {
                            priceAdjInput = it
                            validationError = null
                        },
                        label = { Text("Rate Adj (₹)") },
                        supportingText = { Text("e.g. +20 or -15", fontSize = 9.5.sp, color = SecondaryMuted) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("variant_price_adj_input")
                    )

                    OutlinedTextField(
                        value = mrpAdjInput,
                        onValueChange = {
                            mrpAdjInput = it
                            validationError = null
                        },
                        label = { Text("MRP Adj (₹)") },
                        supportingText = { Text("Delta on MRP", fontSize = 9.5.sp, color = SecondaryMuted) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = AgencyInputDefaults.inputColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("variant_mrp_adj_input")
                    )
                }

                // Live Preview of Effective Rate
                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ForestGreen.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Preview Effective Price:",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = PrimaryInk
                        )
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", effectiveSellingPreview)} (MRP ₹${String.format(Locale.US, "%.2f", effectiveMrpPreview)})",
                            style = TabularAmountStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ForestGreen
                            )
                        )
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        color = CrimsonError,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = {
                        val valClean = attributeValue.trim()
                        val skuClean = skuInput.trim()
                        val stockVal = stockInput.toIntOrNull()
                        val priceAdjVal = priceAdjInput.toDoubleOrNull() ?: 0.0
                        val mrpAdjVal = mrpAdjInput.toDoubleOrNull() ?: 0.0

                        when {
                            valClean.isBlank() -> validationError = "Please enter a variant value (e.g. 500ml, Blue Pack)."
                            skuClean.isBlank() -> validationError = "Please enter a unique SKU for this variant."
                            stockVal == null || stockVal < 0 -> validationError = "Stock count must be 0 or greater."
                            (product.sellingPrice + priceAdjVal) <= 0 -> validationError = "Effective selling price must be greater than ₹0."
                            (product.sellingPrice + priceAdjVal) > (product.mrp + mrpAdjVal) -> validationError = "Adjusted selling price cannot exceed adjusted MRP."
                            else -> {
                                viewModel.saveProductVariant(
                                    productId = product.id,
                                    existingVariantId = editingVariantId,
                                    attributeType = attributeType,
                                    attributeValue = valClean,
                                    sku = skuClean,
                                    stockQty = stockVal,
                                    priceAdjustment = priceAdjVal,
                                    mrpAdjustment = mrpAdjVal,
                                    onSuccess = { resetForm() },
                                    onError = { err -> validationError = err }
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreen,
                        contentColor = PureWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_variant")
                ) {
                    Icon(
                        imageVector = if (editingVariantId != null) Icons.Outlined.Edit else Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (editingVariantId != null) "Update Variant" else "Save Variant",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, HairlineBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_done_variants_dialog")
            ) {
                Text("Done", color = PrimaryInk, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
