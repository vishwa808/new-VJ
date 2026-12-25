package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class UserRole {
    ADMIN,
    STAFF
}

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String,
    val pin: String,
    val role: UserRole,
    val route: String,
    val isActive: Boolean = true,
    val deviceId: String = "DEV-TEST-01",
    val email: String = ""
)

@Entity(tableName = "shops")
data class ShopEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ownerName: String,
    val phone: String,
    val address: String,
    val route: String,
    val creditLimit: Double = 0.0, // Strictly 0: No normal credit sales
    val status: String = "ACTIVE",
    val registeredByStaffId: String,
    val registeredByStaffName: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    val sku: String,
    val name: String,
    val category: String, // Milk, Curd, Paneer, Buttermilk, or custom Admin-defined category
    val unit: String, // e.g. Tray of 28 (500ML), Tray of 61 (180ML), Tray of 6 (400ML)
    val stockQty: Int, // Live cold-store stock in Trays / Crates
    val mrp: Double, // Tray MRP (₹ per full tray)
    val sellingPrice: Double, // Tray Retailer Price (₹ per full tray, Admin editable only)
    val purchaseCost: Double, // Tray Purchase Rate from supplier (₹ per full tray, Hidden from Staff!)
    val updatedAt: Long = System.currentTimeMillis(),
    val packSize: String = "", // Product-specific quantity size e.g. "500ML", "200G", "75ML", "100ML"
    val trayCount: Int = 1, // Product-specific pieces/units per tray e.g. 28, 24, 12, 61, 6, 108
    val isArchived: Boolean = false
) {
    /** Safe positive pieces-per-tray divisor for all piece/tray conversions. */
    val safeTrayCount: Int
        get() = trayCount.coerceAtLeast(1)

    /** Clean pack size label falling back to unit if legacy record had empty packSize. */
    val displayPackSize: String
        get() = packSize.trim().ifBlank { unit.trim().ifBlank { "Standard" } }

    /** Single-piece MRP derived dynamically from this product's own trayCount. */
    val pieceMrp: Double
        get() = mrp / safeTrayCount.toDouble()

    /** Single-piece Retailer selling rate derived dynamically from this product's own trayCount. */
    val pieceSellingPrice: Double
        get() = sellingPrice / safeTrayCount.toDouble()

    /** Single-piece supplier purchase rate derived dynamically from this product's own trayCount. */
    val piecePurchaseCost: Double
        get() = purchaseCost / safeTrayCount.toDouble()

    /** True when Admin has configured positive pricing for this product. */
    val isRateConfigured: Boolean
        get() = sellingPrice > 0.0 && mrp > 0.0

    // Multi-category support: parses comma-separated categories (e.g. "Milk, Best Sellers")
    val categoryList: List<String>
        get() = if (category.isBlank()) emptyList() else category.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun matchesCategory(filterCat: String): Boolean {
        if (filterCat.isBlank() || filterCat.equals("All", ignoreCase = true) || filterCat.equals("All Products", ignoreCase = true)) {
            return true
        }
        val cleanFilter = filterCat.trim().removePrefix("Arokya ").removePrefix("Hatsun ").trim()
        return categoryList.any { cat ->
            val cleanCat = cat.removePrefix("Arokya ").removePrefix("Hatsun ").trim()
            cat.equals(filterCat, ignoreCase = true) ||
            cleanCat.equals(cleanFilter, ignoreCase = true) ||
            cat.contains(filterCat, ignoreCase = true) ||
            (cleanFilter.isNotEmpty() && cat.contains(cleanFilter, ignoreCase = true))
        } || category.contains(filterCat, ignoreCase = true) || (cleanFilter.isNotEmpty() && category.contains(cleanFilter, ignoreCase = true))
    }

    // Retailer margin per tray (MRP - Retailer Rate)
    val retailerMarginPerUnit: Double get() = (mrp - sellingPrice).coerceAtLeast(0.0)
    val retailerMarginPercentage: Double get() = if (mrp > 0) ((mrp - sellingPrice) / mrp) * 100 else 0.0

    // Profit from Retailer per tray (Retailer Rate - Purchase Rate)
    val agencyMarginPerUnit: Double get() = (sellingPrice - purchaseCost).coerceAtLeast(0.0)
    val agencyMarginPercentage: Double get() = if (sellingPrice > 0) ((sellingPrice - purchaseCost) / sellingPrice) * 100 else 0.0

    // Direct Customer Profit per tray (MRP - Purchase Rate, matching CSV "Profit from customer")
    val customerProfitPerTray: Double get() = (mrp - purchaseCost).coerceAtLeast(0.0)

    // Explicit CSV master-catalog aliases for consistent reporting and billing
    val purchaseRateSingle: Double get() = piecePurchaseCost
    val retailerPricePerPiece: Double get() = pieceSellingPrice
    val purchaseRateTray: Double get() = purchaseCost
    val retailerPriceTray: Double get() = sellingPrice
    val mrpPriceTray: Double get() = mrp
    val profitFromRetailerPerTray: Double get() = agencyMarginPerUnit
    val profitFromCustomerPerTray: Double get() = customerProfitPerTray
}

/**
 * Represents a configurable variant (e.g., Size, Color, Pack Type) of a product.
 * Each variant maintains its own SKU, independent stock count, and price/MRP adjustments
 * relative to the parent product's base selling price and MRP.
 */
@Entity(tableName = "product_variants")
data class ProductVariantEntity(
    @PrimaryKey val id: String,
    val productId: String,
    val attributeType: String = "Size", // e.g., "Size", "Color", "Pack", "Fat %"
    val attributeValue: String,         // e.g., "500ml", "Blue Pack", "Family Crate"
    val variantName: String = attributeValue,
    val sku: String,
    val stockQty: Int = 0,              // Variant-specific stock count in crates/trays
    val priceAdjustment: Double = 0.0,  // Delta added to parent sellingPrice (+, 0, or -)
    val mrpAdjustment: Double = 0.0,    // Delta added to parent mrp (+, 0, or -)
    val isActive: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun effectiveSellingPrice(baseSellingPrice: Double): Double =
        (baseSellingPrice + priceAdjustment).coerceAtLeast(1.0)

    fun effectiveMrp(baseMrp: Double): Double =
        (baseMrp + mrpAdjustment).coerceAtLeast(1.0)
}

@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val shopName: String,
    val staffId: String,
    val staffName: String,
    val status: String = "CONFIRMED", // DRAFT, CONFIRMED, DELIVERED_PAID
    val totalAmount: Double,
    val totalRetailerMargin: Double,
    val paymentMode: String = "CASH", // Cash-only normal sales
    val cashReceived: Double,
    val deliveryStatus: String = "DELIVERED", // Immediate delivery
    val isLocked: Boolean = true, // Final confirmation locks order permanently
    val idempotencyKey: String,
    val createdAt: Long = System.currentTimeMillis(),
    val customerType: String = "Retailer", // "Retailer" or "Customer"
    val totalPurchaseCost: Double = 0.0,
    val netProfit: Double = 0.0
)

@Entity(tableName = "order_items")
data class OrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: String,
    val productId: String,
    val productName: String,
    val sku: String,
    val unit: String,
    val mrp: Double,
    val sellingPrice: Double,
    val quantity: Int,
    val lineTotal: Double,
    val lineRetailerMargin: Double,
    val variantId: String? = null,
    val variantName: String? = null,
    val category: String = "",
    val qtyPieces: Int = 0,
    val unitPurchaseCost: Double = 0.0,
    val netProfit: Double = 0.0
)

@Entity(tableName = "daily_closings")
data class DailyClosingEntity(
    @PrimaryKey val id: String,
    val dateStr: String,
    val staffId: String,
    val staffName: String,
    val totalOrders: Int,
    val totalExpectedCash: Double,
    val actualCountedCash: Double,
    val variance: Double,
    val notes: String = "",
    val count500: Int = 0,
    val count200: Int = 0,
    val count100: Int = 0,
    val count50: Int = 0,
    val count20: Int = 0,
    val count10: Int = 0,
    val countCoins: Int = 0,
    val isLocked: Boolean = true,
    val closedAt: Long = System.currentTimeMillis(),
    val handoverStatus: String = "VERIFIED_LOCKED", // PENDING_ADMIN_HANDOVER | VERIFIED_LOCKED
    val verifiedByAdminId: String = "",
    val verifiedByAdminName: String = "",
    val verifiedAt: Long = 0L
)

@Entity(tableName = "return_replacements")
data class ReturnReplacementEntity(
    @PrimaryKey val id: String,
    val originalOrderId: String,
    val shopId: String,
    val shopName: String,
    val productId: String,
    val productName: String,
    val quantity: Int, // Crates / Pouches with leaks or cold chain issues
    val reason: String,
    val status: String = "PENDING_APPROVAL", // PENDING_APPROVAL, APPROVED, REJECTED
    val requestedByStaffId: String,
    val requestedByStaffName: String,
    val approvedByAdmin: String? = null,
    val additionalCashGenerated: Double = 0.0, // Strictly 0.0: Replacement must NOT generate cash
    val stockAdjusted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey val id: String,
    val eventType: String, // ORDER_CONFIRMED, SHOP_REGISTERED, DAILY_CLOSING, REPLACEMENT_APPROVED, AROKYA_PURCHASE_RECEIVED
    val entityId: String,
    val payloadJson: String,
    val status: String = "PENDING", // PENDING, SYNCED, RETRY, FAILED
    val idempotencyKey: String,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
    val firestoreStatus: String = "PENDING", // PENDING, SYNCED, RETRY, FAILED, NOT_APPLICABLE
    val sheetsStatus: String = "NOT_APPLICABLE", // NOT_APPLICABLE, PENDING, SYNCED, RETRY, FAILED
    val lastError: String? = null,
    val lastAttemptAt: Long? = null
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val userName: String,
    val action: String,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

// Arokya Supplier & Inward Purchase Entities
@Entity(tableName = "arokya_suppliers")
data class ArokyaSupplierEntity(
    @PrimaryKey val id: String,
    val name: String,
    val supplierCode: String,
    val contactPerson: String,
    val phone: String,
    val plantLocation: String,
    val gstin: String,
    val email: String = "",
    val outstandingCreditBalance: Double = 0.0, // Outstanding credit balance for Arokya products supplied to VJ Agency
    val paymentTerms: String = "15 Days Net Credit",
    val isActive: Boolean = true
)

@Entity(tableName = "arokya_purchases")
data class ArokyaPurchaseInvoiceEntity(
    @PrimaryKey val id: String,
    val invoiceNumber: String,
    val supplierId: String,
    val supplierName: String,
    val invoiceDate: String,
    val totalCratesOrUnits: Int,
    val totalPurchaseCost: Double,
    val status: String = "RECEIVED_AND_STOCKED",
    val receivedByAdminId: String,
    val receivedByAdminName: String,
    val notes: String = "",
    val batchSummary: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "arokya_purchase_items")
data class ArokyaPurchaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: String,
    val productId: String,
    val productName: String,
    val packSize: String,
    val quantityReceived: Int,
    val unitPurchaseCost: Double,
    val lineTotalCost: Double,
    val batchNumber: String = ""
)

// Arokya Category Entity
@Entity(tableName = "arokya_categories")
data class ArokyaCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val startingPrice: Double,
    val priceRange: String,
    val imageUrl: String,
    val description: String,
    val productCount: Int,
    val displayOrder: Int = 0,
    val isAvailable: Boolean = true
)

// Morning Van Stock Dispatch & Multi-Line Fleet Entities
@Entity(tableName = "van_inventory", primaryKeys = ["staffId", "productId"])
data class VanInventoryEntity(
    val staffId: String,
    val productId: String,
    val productName: String,
    val trayStock: Int = 0,
    val pieceStock: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "van_dispatches")
data class VanDispatchEntity(
    @PrimaryKey val id: String,
    val dispatchDate: String, // e.g. "2026-11-03"
    val staffId: String,
    val staffName: String,
    val route: String,
    val totalTrays: Int,
    val totalPieces: Int,
    val dispatchedByAdminId: String,
    val dispatchedByAdminName: String,
    val status: String = "ACTIVE_ROUTE", // "ACTIVE_ROUTE", "RETURNED_CLOSED"
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "van_dispatch_items")
data class VanDispatchItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dispatchId: String,
    val productId: String,
    val productName: String,
    val trayQuantity: Int,
    val pieceQuantity: Int
)

@Entity(tableName = "cash_collections")
data class CashCollectionEntity(
    @PrimaryKey val id: String,
    val receiptNumber: String,
    val shopId: String,
    val shopName: String,
    val route: String,
    val staffId: String,
    val staffName: String,
    val amountCollected: Double,
    val paymentMode: String = "CASH",
    val collectedFromPerson: String = "",
    val notes: String = "",
    val count500: Int = 0,
    val count200: Int = 0,
    val count100: Int = 0,
    val count50: Int = 0,
    val count20: Int = 0,
    val count10: Int = 0,
    val countCoins: Int = 0,
    val collectionDate: String,
    val isSyncedToSupabase: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)


