package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.repository.CartItem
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
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.AppSoundEffectManager
import java.util.Locale

/**
 * ProductQuantityTypeSelectionDialog
 *
 * Explicit Unit & Quantity Entry Dialog for VJ Arokya Distribution ERP.
 * Mandatory business rule: When an order item is selected, the application MUST ask
 * for the explicit Quantity Type (Tray vs. Piece) and Quantity, performing independent
 * stock validation without silent conversions.
 */
@Composable
fun ProductQuantityTypeSelectionDialog(
    isOpen: Boolean,
    product: ProductEntity?,
    currentCartItem: CartItem? = null,
    variants: List<ProductVariantEntity> = emptyList(),
    initialVariant: ProductVariantEntity? = currentCartItem?.variant,
    billingTier: com.example.data.repository.BillingTier = currentCartItem?.billingTier ?: com.example.data.repository.BillingTier.RETAILER,
    onDismiss: () -> Unit,
    onConfirm: (unitType: String, quantity: Int, customUnitPrice: Double?, selectedVariant: ProductVariantEntity?) -> Unit
) {
    if (!isOpen || product == null) return

    val piecesPerTray = product.safeTrayCount
    var selectedVariant by remember(product.id, currentCartItem, variants) {
        mutableStateOf(
            initialVariant?.let { init -> variants.find { it.id == init.id } ?: init }
                ?: variants.firstOrNull { it.stockQty > 0 }
                ?: variants.firstOrNull()
        )
    }
    var selectedUnitType by remember(product.id, currentCartItem) {
        mutableStateOf(currentCartItem?.unitType ?: "Tray")
    }
    var quantityText by remember(product.id, currentCartItem) {
        mutableStateOf((currentCartItem?.quantity ?: 1).toString())
    }

    val quantity = quantityText.toIntOrNull() ?: 0
    val isTray = selectedUnitType.equals("Tray", ignoreCase = true)
    val isCustomerMrp = billingTier == com.example.data.repository.BillingTier.CUSTOMER_MRP

    val activeSku = selectedVariant?.sku ?: product.sku
    val activeTrayStock = selectedVariant?.stockQty ?: product.stockQty
    val activeCrateRetailerPrice = selectedVariant?.effectiveSellingPrice(product.sellingPrice) ?: product.sellingPrice
    val activeCrateMrp = selectedVariant?.effectiveMrp(product.mrp) ?: product.mrp
    val activeCrateSellingPrice = if (isCustomerMrp) activeCrateMrp else activeCrateRetailerPrice

    val availableStock = if (isTray) activeTrayStock else (activeTrayStock * piecesPerTray)
    val unitPrice = if (isTray) activeCrateSellingPrice else (activeCrateSellingPrice / piecesPerTray.toDouble())
    val unitMrp = if (isTray) activeCrateMrp else (activeCrateMrp / piecesPerTray.toDouble())
    val totalPiecesOrdered = if (isTray) quantity * piecesPerTray else quantity

    val subtotal = unitPrice * quantity
    val retailerMarginPerUnit = (unitMrp - unitPrice).coerceAtLeast(0.0)
    val totalRetailerMargin = retailerMarginPerUnit * quantity
    val marginPercent = if (unitMrp > 0) ((unitMrp - unitPrice) / unitMrp) * 100 else 0.0

    val isRateMissing = activeCrateSellingPrice <= 0.0
    val isStockExceeded = quantity > availableStock
    val isQuantityZero = quantity <= 0
    val isValid = !isRateMissing && !isStockExceeded && !isQuantityZero && (variants.isEmpty() || selectedVariant != null)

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
                Column {
                    Text(
                        text = "Select Quantity & Unit",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = PrimaryInk
                    )
                    Text(
                        text = "VJ Arokya Order Entry",
                        fontSize = 11.sp,
                        color = SecondaryMuted
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = SecondaryMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Product Summary Header Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = WarmOffWhite),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductPackagingImage(
                            product = product,
                            size = 60.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedVariant?.let { "${product.name} (${it.variantName})" } ?: product.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "${product.displayPackSize} • 1 Tray = $piecesPerTray pcs • SKU: $activeSku",
                                fontSize = 11.sp,
                                color = SecondaryMuted
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = if (isCustomerMrp) AlertAmberBg else SoftSage,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "${product.category} • ${billingTier.displayLabel}",
                                        color = if (isCustomerMrp) AlertAmber else ForestGreen,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", activeCrateSellingPrice)}/T • $totalPiecesOrdered pcs",
                                    style = TabularAmountStyle.copy(
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ForestGreen
                                    )
                                )
                            }
                        }
                    }
                }

                // 0. Optional Variant Selection Section
                if (variants.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "0. Select Product Variant:",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = PrimaryInk
                        )
                        variants.forEach { variant ->
                            val isSelected = selectedVariant?.id == variant.id
                            val varRate = variant.effectiveSellingPrice(product.sellingPrice)
                            val adjText = when {
                                variant.priceAdjustment > 0 -> "+₹${String.format(Locale.US, "%.0f", variant.priceAdjustment)}"
                                variant.priceAdjustment < 0 -> "-₹${String.format(Locale.US, "%.0f", kotlin.math.abs(variant.priceAdjustment))}"
                                else -> "Base"
                            }
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) SoftSage.copy(alpha = 0.6f) else PureWhite
                                ),
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) ForestGreen else HairlineBorder
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        AppSoundEffectManager.playClick()
                                        selectedVariant = variant
                                    }
                                    .testTag("select_variant_${variant.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = variant.variantName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (isSelected) ForestGreen else PrimaryInk
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                color = AlertAmberBg,
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = adjText,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AlertAmber,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "SKU: ${variant.sku} • ₹${String.format(Locale.US, "%.2f", varRate)}/tray",
                                            fontSize = 10.sp,
                                            color = SecondaryMuted
                                        )
                                    }
                                    AppleStatusPill(
                                        text = if (variant.stockQty > 0) "${variant.stockQty} Trays" else "Out of Stock",
                                        containerColor = if (variant.stockQty > 0) SoftSage else CrimsonErrorBg,
                                        contentColor = if (variant.stockQty > 0) ForestGreen else CrimsonError
                                    )
                                }
                            }
                        }
                    }
                }

                // Available Stock Status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = if (isTray) SoftSage.copy(alpha = 0.6f) else PureWhite),
                        border = BorderStroke(1.dp, if (isTray) ForestGreen else HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Available Tray Stock", fontSize = 10.sp, color = SecondaryMuted)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$activeTrayStock Trays",
                                style = TabularAmountStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (activeTrayStock > 0) ForestGreen else CrimsonError
                                )
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = if (!isTray) SoftSage.copy(alpha = 0.6f) else PureWhite),
                        border = BorderStroke(1.dp, if (!isTray) ForestGreen else HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.LocalDrink, contentDescription = null, tint = SecondaryMuted, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Available Piece Stock", fontSize = 10.sp, color = SecondaryMuted)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${activeTrayStock * piecesPerTray} Pieces",
                                style = TabularAmountStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (activeTrayStock > 0) ForestGreen else CrimsonError
                                )
                            )
                        }
                    }
                }

                // 1. Mandatory Quantity Type Selection
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "1. Choose Quantity Type / Unit:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = PrimaryInk
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Tray Option Card
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isTray) ForestGreen else PureWhite
                            ),
                            border = BorderStroke(1.5.dp, if (isTray) ForestGreen else HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable {
                                    AppSoundEffectManager.playClick()
                                    selectedUnitType = "Tray"
                                }
                                .testTag("select_unit_tray")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inventory2,
                                    contentDescription = null,
                                    tint = if (isTray) PureWhite else ForestGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tray ($piecesPerTray pcs)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isTray) PureWhite else PrimaryInk
                                )
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", activeCrateSellingPrice)} / tray",
                                    fontSize = 10.sp,
                                    color = if (isTray) PureWhite.copy(alpha = 0.9f) else SecondaryMuted
                                )
                            }
                        }

                        // Piece Option Card
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (!isTray) ForestGreen else PureWhite
                            ),
                            border = BorderStroke(1.5.dp, if (!isTray) ForestGreen else HairlineBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable {
                                    AppSoundEffectManager.playClick()
                                    selectedUnitType = "Piece"
                                }
                                .testTag("select_unit_piece")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocalDrink,
                                    contentDescription = null,
                                    tint = if (!isTray) PureWhite else ForestGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Single Piece",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (!isTray) PureWhite else PrimaryInk
                                )
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", activeCrateSellingPrice / piecesPerTray.toDouble())} / pc",
                                    fontSize = 10.sp,
                                    color = if (!isTray) PureWhite.copy(alpha = 0.9f) else SecondaryMuted
                                )
                            }
                        }
                    }
                }

                // 2. Quantity Input Field with Stepper
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "2. Enter ${if (isTray) "Tray" else "Piece"} Quantity:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = PrimaryInk
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val next = (quantity - 1).coerceAtLeast(1)
                                quantityText = next.toString()
                            },
                            enabled = quantity > 1,
                            modifier = Modifier
                                .size(48.dp)
                                .background(CardSurface, CircleShape)
                                .border(1.dp, HairlineBorder, CircleShape)
                        ) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Decrease", tint = ForestGreen)
                        }

                        OutlinedTextField(
                            value = quantityText,
                            onValueChange = { input ->
                                if (input.all { it.isDigit() }) {
                                    quantityText = input
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryInk
                            ),
                            colors = AgencyInputDefaults.inputColors(textColor = PrimaryInk),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quantity_input_field")
                        )

                        IconButton(
                            onClick = {
                                AppSoundEffectManager.playClick()
                                val next = quantity + 1
                                quantityText = next.toString()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(ForestGreen, CircleShape)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Increase", tint = PureWhite)
                        }
                    }

                    // Quick Increment Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1, 2, 5, 10, 20).forEach { inc ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (quantity == inc) SoftSage else WarmOffWhite,
                                border = BorderStroke(1.dp, if (quantity == inc) ForestGreen else HairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        AppSoundEffectManager.playClick()
                                        quantityText = inc.toString()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$inc",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        color = if (quantity == inc) ForestGreen else PrimaryInk
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Rate & Stock Validation Warning
                if (isRateMissing) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AlertAmberBg),
                        border = BorderStroke(1.dp, AlertAmber.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Warning, contentDescription = null, tint = AlertAmber, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Rate pending for this product. Ask Admin to configure MRP & Retailer rate in Admin Inventory before billing.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = AlertAmber
                            )
                        }
                    }
                } else if (isStockExceeded) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CrimsonErrorBg),
                        border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Warning, contentDescription = null, tint = CrimsonError, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Insufficient $selectedUnitType Stock! Available: $availableStock, Requested: $quantity",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CrimsonError
                            )
                        }
                    }
                } else if (isQuantityZero) {
                    Text(
                        text = "Quantity must be at least 1 $selectedUnitType",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CrimsonError
                    )
                }

                // Financial Calculation & Subtotal Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = WarmOffWhite),
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Rate per $selectedUnitType:", fontSize = 11.sp, color = SecondaryMuted)
                            Text(
                                "₹${String.format(Locale.US, "%.2f", unitPrice)}",
                                style = TabularAmountStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Retailer MRP:", fontSize = 11.sp, color = SecondaryMuted)
                            Text(
                                "₹${String.format(Locale.US, "%.2f", unitMrp)}",
                                style = TabularAmountStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PrimaryInk)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Retailer Margin (${String.format(Locale.US, "%.1f", marginPercent)}%):", fontSize = 11.sp, color = AlertAmber, fontWeight = FontWeight.SemiBold)
                            Text(
                                "+₹${String.format(Locale.US, "%.2f", totalRetailerMargin)}",
                                style = TabularAmountStyle.copy(fontSize = 11.5.sp, color = AlertAmber, fontWeight = FontWeight.Bold)
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = HairlineBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Line Subtotal:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = PrimaryInk
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", subtotal)}",
                                style = TabularAmountStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = ForestGreen
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    AppSoundEffectManager.playOrderConfirm()
                    onConfirm(selectedUnitType, quantity, unitPrice, selectedVariant)
                },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreen,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_confirm_add_to_order")
            ) {
                Text(
                    text = "Add to Order • ₹${String.format(Locale.US, "%.0f", subtotal)}",
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    AppSoundEffectManager.playClick()
                    onDismiss()
                },
                border = BorderStroke(1.dp, HairlineBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_cancel_quantity_dialog")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
