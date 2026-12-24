package com.example.data.firestore

import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.ShopEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.model.VanInventoryEntity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class RestoreDateRange(
    val label: String,
    val days: Int?
) {
    LAST_30_DAYS("Last 30 Days", 30),
    LAST_90_DAYS("Last 90 Days", 90),
    ALL_TIME("All Time", null);

    fun cutoffMs(nowMs: Long = System.currentTimeMillis()): Long {
        val d = days ?: return 0L
        return (nowMs - d * 24L * 60L * 60L * 1000L).coerceAtLeast(0L)
    }
}

data class RoleScopedRestoreResult(
    val role: UserRole,
    val shopsCount: Int = 0,
    val productsCount: Int = 0,
    val ordersCount: Int = 0,
    val collectionsCount: Int = 0,
    val closingsCount: Int = 0,
    val vanInventoryCount: Int = 0,
    val replacementsCount: Int = 0,
    val categoriesCount: Int = 0,
    val suppliersCount: Int = 0,
    val staffCount: Int = 0,
    val failedCollections: List<String> = emptyList(),
    val dateRange: RestoreDateRange = RestoreDateRange.LAST_30_DAYS,
    val restoredAtMs: Long = System.currentTimeMillis()
) {
    val totalRestored: Int
        get() = shopsCount + productsCount + ordersCount + collectionsCount +
            closingsCount + vanInventoryCount + replacementsCount +
            categoriesCount + suppliersCount + staffCount

    val isPartialFailure: Boolean
        get() = failedCollections.isNotEmpty()
}

data class RoleScopedRestoreStatus(
    val lastRestoredAtMs: Long = 0L,
    val summaryText: String = "Not restored yet",
    val failedCollections: List<String> = emptyList(),
    val selectedDateRange: RestoreDateRange = RestoreDateRange.LAST_30_DAYS
)

object RoleScopedRestorePlanner {

    private val ADMIN_COLLECTIONS = listOf(
        "shops",
        "products",
        "orders",
        "payments",
        "cash_collections",
        "expenses",
        "daily_closings",
        "van_dispatches",
        "van_inventory",
        "return_replacements",
        "customer_orders",
        "supplier_inward_purchases",
        "arokya_categories",
        "arokya_suppliers",
        "staff_directory"
    )

    private val EMPLOYEE_COLLECTIONS = listOf(
        "shops",
        "products",
        "orders",
        "payments",
        "cash_collections",
        "expenses",
        "daily_closings",
        "van_dispatches",
        "van_inventory",
        "return_replacements",
        "customer_orders",
        "arokya_categories",
        "arokya_suppliers"
    )

    fun collectionsForRole(role: UserRole): List<String> {
        return if (role == UserRole.ADMIN) ADMIN_COLLECTIONS else EMPLOYEE_COLLECTIONS
    }

    /**
     * Maps each Employee-accessible collection to the exact equality filter required by firestore.rules
     * (null pair means shared read-only catalog / customer_orders allowed for active employees).
     */
    fun buildEmployeeQuerySpecs(staffId: String, route: String): Map<String, Pair<String, String>?> {
        val cleanStaffId = staffId.trim()
        val cleanRoute = route.trim()
        return mapOf(
            "shops" to ("route" to cleanRoute),
            "orders" to ("staffId" to cleanStaffId),
            "payments" to ("staffId" to cleanStaffId),
            "cash_collections" to ("staffId" to cleanStaffId),
            "expenses" to ("staffId" to cleanStaffId),
            "daily_closings" to ("staffId" to cleanStaffId),
            "van_dispatches" to ("staffId" to cleanStaffId),
            "van_inventory" to ("staffId" to cleanStaffId),
            "return_replacements" to ("requestedByStaffId" to cleanStaffId),
            "products" to null,
            "arokya_categories" to null,
            "arokya_suppliers" to null,
            "customer_orders" to null
        )
    }

    fun mergeOrdersSafely(
        existing: List<OrderEntity>,
        incoming: List<OrderEntity>
    ): List<OrderEntity> {
        val byId = existing.associateBy { it.id }.toMutableMap()
        incoming.forEach { remote ->
            val local = byId[remote.id]
            if (local == null || remote.createdAt > local.createdAt) {
                byId[remote.id] = remote
            }
        }
        return byId.values.toList()
    }

    fun mergeShopsSafely(
        existing: List<ShopEntity>,
        incoming: List<ShopEntity>
    ): List<ShopEntity> {
        val byId = existing.associateBy { it.id }.toMutableMap()
        incoming.forEach { remote ->
            val local = byId[remote.id]
            if (local == null || (remote.createdAt >= local.createdAt && local.name.isBlank())) {
                byId[remote.id] = remote
            } else if (local == null) {
                byId[remote.id] = remote
            } else {
                // Preserve non-blank local phone/name edits if newer; fill missing fields from cloud
                byId[remote.id] = local.copy(
                    phone = local.phone.ifBlank { remote.phone },
                    address = local.address.ifBlank { remote.address },
                    route = local.route.ifBlank { remote.route },
                    ownerName = local.ownerName.ifBlank { remote.ownerName }
                )
            }
        }
        return byId.values.toList()
    }

    fun isWithinDateRange(timestampMs: Long, cutoffMs: Long): Boolean {
        if (cutoffMs <= 0L) return true
        return timestampMs >= cutoffMs
    }

    fun formatCollectionFailure(collection: String, error: Throwable): String {
        val ffe = error as? FirebaseFirestoreException
        return if (ffe?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
            "Missing Firestore index for $collection — create in Firebase Console"
        } else {
            "$collection: ${error.localizedMessage ?: "error"}"
        }
    }

    fun formatRestoreSummary(result: RoleScopedRestoreResult): String {
        val core = "Restored ${result.shopsCount} shops, ${result.productsCount} products, ${result.ordersCount} orders (${result.dateRange.label})"
        return if (result.failedCollections.isEmpty()) {
            core
        } else {
            "$core (partial: ${result.failedCollections.joinToString(", ")} failed)"
        }
    }
}

object RoleScopedRestoreManager {
    private const val TAG = "RoleScopedRestore"

    suspend fun restoreFromFirestore(
        db: FirebaseFirestore,
        database: AppDatabase,
        role: UserRole,
        staffId: String,
        route: String,
        dateRange: RestoreDateRange = RestoreDateRange.LAST_30_DAYS
    ): RoleScopedRestoreResult = withContext(Dispatchers.IO) {
        val isAdmin = role == UserRole.ADMIN
        val failed = mutableListOf<String>()
        val cutoffMs = dateRange.cutoffMs()

        fun queryFor(collection: String): Query {
            val base = db.collection(collection)
            if (isAdmin) return base
            val spec = RoleScopedRestorePlanner.buildEmployeeQuerySpecs(staffId, route)[collection]
            return if (spec != null) base.whereEqualTo(spec.first, spec.second) else base
        }

        val shops = mutableListOf<ShopEntity>()
        val products = mutableListOf<ProductEntity>()
        val orders = mutableListOf<OrderEntity>()
        val orderItems = mutableListOf<OrderItemEntity>()
        val collections = mutableListOf<CashCollectionEntity>()
        val closings = mutableListOf<DailyClosingEntity>()
        val vanInventory = mutableListOf<VanInventoryEntity>()
        val replacements = mutableListOf<ReturnReplacementEntity>()
        val categories = mutableListOf<ArokyaCategoryEntity>()
        val suppliers = mutableListOf<ArokyaSupplierEntity>()
        val staffRecords = mutableListOf<StaffDirectoryRecord>()

        // 1. Shops
        runCatching {
            val snap = queryFor("shops").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("shopId") ?: doc.id
                val name = doc.getString("name").orEmpty()
                if (id.isNotBlank() && name.isNotBlank()) {
                    shops.add(
                        ShopEntity(
                            id = id,
                            name = name,
                            ownerName = doc.getString("ownerName").orEmpty(),
                            phone = doc.getString("phone").orEmpty(),
                            address = doc.getString("address").orEmpty(),
                            route = doc.getString("route").orEmpty().ifBlank { route },
                            creditLimit = doc.getDouble("creditLimit") ?: 0.0,
                            status = doc.getString("status").orEmpty().ifBlank { "ACTIVE" },
                            registeredByStaffId = doc.getString("registeredByStaffId").orEmpty(),
                            registeredByStaffName = doc.getString("registeredByStaffName").orEmpty(),
                            createdAt = doc.getLong("createdAtLong") ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "shops restore failed: ${e.message}")
            failed.add("shops: ${e.localizedMessage ?: "error"}")
        }

        // 2. Products (shared catalog)
        runCatching {
            val snap = queryFor("products").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("productId") ?: doc.id
                val name = doc.getString("name").orEmpty()
                if (id.isNotBlank() && name.isNotBlank()) {
                    products.add(
                        ProductEntity(
                            id = id,
                            sku = doc.getString("sku").orEmpty(),
                            name = name,
                            category = doc.getString("category").orEmpty(),
                            unit = doc.getString("unit").orEmpty().ifBlank { "Crate" },
                            stockQty = (doc.get("stockQty") as? Number)?.toInt() ?: 0,
                            mrp = doc.getDouble("mrp") ?: 0.0,
                            sellingPrice = doc.getDouble("sellingPrice") ?: 0.0,
                            purchaseCost = doc.getDouble("purchaseCost") ?: 0.0,
                            updatedAt = doc.getLong("updatedAtLong") ?: System.currentTimeMillis(),
                            packSize = doc.getString("packSize").orEmpty(),
                            trayCount = (doc.get("trayCount") as? Number)?.toInt() ?: 1,
                            isArchived = doc.getBoolean("isArchived") ?: false
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "products restore failed: ${e.message}")
            failed.add(RoleScopedRestorePlanner.formatCollectionFailure("products", e))
        }

        // 3. Orders + embedded items (filtered by dateRange)
        runCatching {
            val snap = queryFor("orders").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("orderId") ?: doc.id
                val shopId = doc.getString("shopId").orEmpty()
                val createdAtMs = doc.getLong("createdAtLong") ?: System.currentTimeMillis()
                if (id.isNotBlank() && shopId.isNotBlank() && RoleScopedRestorePlanner.isWithinDateRange(createdAtMs, cutoffMs)) {
                    orders.add(
                        OrderEntity(
                            id = id,
                            shopId = shopId,
                            shopName = doc.getString("shopName").orEmpty(),
                            staffId = doc.getString("staffId").orEmpty(),
                            staffName = doc.getString("staffName").orEmpty(),
                            status = doc.getString("status").orEmpty().ifBlank { "CONFIRMED" },
                            totalAmount = doc.getDouble("totalAmount") ?: 0.0,
                            totalRetailerMargin = doc.getDouble("totalRetailerMargin") ?: 0.0,
                            paymentMode = doc.getString("paymentMode").orEmpty().ifBlank { "CASH" },
                            cashReceived = doc.getDouble("cashReceived") ?: 0.0,
                            deliveryStatus = doc.getString("deliveryStatus").orEmpty().ifBlank { "DELIVERED" },
                            isLocked = doc.getBoolean("isLocked") ?: true,
                            idempotencyKey = doc.getString("idempotencyKey").orEmpty().ifBlank { id },
                            createdAt = createdAtMs,
                            customerType = doc.getString("customerType").orEmpty().ifBlank { "Retailer" },
                            totalPurchaseCost = doc.getDouble("totalPurchaseCost") ?: 0.0,
                            netProfit = doc.getDouble("netProfit") ?: 0.0
                        )
                    )
                    @Suppress("UNCHECKED_CAST")
                    val rawItems = doc.get("items") as? List<Map<String, Any?>>
                    rawItems?.forEach { m ->
                        orderItems.add(
                            OrderItemEntity(
                                orderId = id,
                                productId = (m["productId"] as? String).orEmpty(),
                                productName = (m["productName"] as? String).orEmpty(),
                                sku = (m["sku"] as? String).orEmpty(),
                                unit = (m["unit"] as? String).orEmpty().ifBlank { "Crate" },
                                mrp = (m["mrp"] as? Number)?.toDouble() ?: 0.0,
                                sellingPrice = (m["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
                                quantity = (m["quantity"] as? Number)?.toInt() ?: 1,
                                lineTotal = (m["lineTotal"] as? Number)?.toDouble() ?: 0.0,
                                lineRetailerMargin = (m["lineRetailerMargin"] as? Number)?.toDouble() ?: 0.0,
                                variantId = (m["variantId"] as? String)?.takeIf { it.isNotBlank() },
                                variantName = (m["variantName"] as? String)?.takeIf { it.isNotBlank() },
                                category = (m["category"] as? String).orEmpty(),
                                qtyPieces = (m["qtyPieces"] as? Number)?.toInt() ?: 0,
                                unitPurchaseCost = (m["unitPurchaseCost"] as? Number)?.toDouble() ?: 0.0,
                                netProfit = (m["netProfit"] as? Number)?.toDouble() ?: 0.0
                            )
                        )
                    }
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "orders restore failed: ${e.message}")
            failed.add("orders: ${e.localizedMessage ?: "error"}")
        }

        // 4. Cash collections
        runCatching {
            val snap = queryFor("cash_collections").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("collectionId") ?: doc.id
                val shopId = doc.getString("shopId").orEmpty()
                if (id.isNotBlank() && shopId.isNotBlank()) {
                    collections.add(
                        CashCollectionEntity(
                            id = id,
                            receiptNumber = doc.getString("receiptNumber").orEmpty().ifBlank { id },
                            shopId = shopId,
                            shopName = doc.getString("shopName").orEmpty(),
                            route = doc.getString("route").orEmpty().ifBlank { route },
                            staffId = doc.getString("staffId").orEmpty(),
                            staffName = doc.getString("staffName").orEmpty(),
                            amountCollected = doc.getDouble("amountCollected") ?: 0.0,
                            paymentMode = doc.getString("paymentMode").orEmpty().ifBlank { "CASH" },
                            collectedFromPerson = doc.getString("collectedFromPerson").orEmpty(),
                            notes = doc.getString("notes").orEmpty(),
                            count500 = (doc.get("count500") as? Number)?.toInt() ?: 0,
                            count200 = (doc.get("count200") as? Number)?.toInt() ?: 0,
                            count100 = (doc.get("count100") as? Number)?.toInt() ?: 0,
                            count50 = (doc.get("count50") as? Number)?.toInt() ?: 0,
                            count20 = (doc.get("count20") as? Number)?.toInt() ?: 0,
                            count10 = (doc.get("count10") as? Number)?.toInt() ?: 0,
                            countCoins = (doc.get("countCoins") as? Number)?.toInt() ?: 0,
                            collectionDate = doc.getString("collectionDate").orEmpty(),
                            isSyncedToSupabase = true,
                            timestamp = doc.getLong("collectedAtLong") ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "cash_collections restore failed: ${e.message}")
            failed.add("cash_collections: ${e.localizedMessage ?: "error"}")
        }

        // 5. Daily closings
        runCatching {
            val snap = queryFor("daily_closings").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("closingId") ?: doc.id
                val sId = doc.getString("staffId").orEmpty()
                if (id.isNotBlank() && sId.isNotBlank()) {
                    closings.add(
                        DailyClosingEntity(
                            id = id,
                            dateStr = doc.getString("dateStr").orEmpty(),
                            staffId = sId,
                            staffName = doc.getString("staffName").orEmpty(),
                            totalOrders = (doc.get("totalOrders") as? Number)?.toInt() ?: 0,
                            totalExpectedCash = doc.getDouble("totalExpectedCash") ?: 0.0,
                            actualCountedCash = doc.getDouble("actualCountedCash") ?: 0.0,
                            variance = doc.getDouble("variance") ?: 0.0,
                            notes = doc.getString("notes").orEmpty(),
                            count500 = (doc.get("count500") as? Number)?.toInt() ?: 0,
                            count200 = (doc.get("count200") as? Number)?.toInt() ?: 0,
                            count100 = (doc.get("count100") as? Number)?.toInt() ?: 0,
                            count50 = (doc.get("count50") as? Number)?.toInt() ?: 0,
                            count20 = (doc.get("count20") as? Number)?.toInt() ?: 0,
                            count10 = (doc.get("count10") as? Number)?.toInt() ?: 0,
                            countCoins = (doc.get("countCoins") as? Number)?.toInt() ?: 0,
                            isLocked = doc.getBoolean("isLocked") ?: true,
                            closedAt = doc.getLong("closedAtLong") ?: System.currentTimeMillis(),
                            handoverStatus = doc.getString("handoverStatus").orEmpty().ifBlank { "PENDING_ADMIN_HANDOVER" },
                            verifiedByAdminId = doc.getString("verifiedByAdminId").orEmpty(),
                            verifiedByAdminName = doc.getString("verifiedByAdminName").orEmpty(),
                            verifiedAt = doc.getLong("verifiedAt") ?: 0L
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "daily_closings restore failed: ${e.message}")
            failed.add("daily_closings: ${e.localizedMessage ?: "error"}")
        }

        // 6. Van inventory
        runCatching {
            val snap = queryFor("van_inventory").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("entryId") ?: doc.id
                val sId = doc.getString("staffId").orEmpty()
                val pId = doc.getString("productId").orEmpty()
                if (sId.isNotBlank() && pId.isNotBlank()) {
                    vanInventory.add(
                        VanInventoryEntity(
                            staffId = sId,
                            productId = pId,
                            productName = doc.getString("productName").orEmpty(),
                            trayStock = (doc.get("trayStock") as? Number)?.toInt() ?: 0,
                            pieceStock = (doc.get("pieceStock") as? Number)?.toInt() ?: 0,
                            updatedAt = doc.getLong("updatedAtLong") ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "van_inventory restore failed: ${e.message}")
            failed.add("van_inventory: ${e.localizedMessage ?: "error"}")
        }

        // 7. Categories & Suppliers
        runCatching {
            val snap = queryFor("arokya_categories").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("categoryId") ?: doc.id
                val name = doc.getString("name").orEmpty()
                if (id.isNotBlank() && name.isNotBlank()) {
                    categories.add(
                        ArokyaCategoryEntity(
                            id = id,
                            name = name,
                            startingPrice = doc.getDouble("startingPrice") ?: 0.0,
                            priceRange = doc.getString("priceRange").orEmpty(),
                            imageUrl = doc.getString("imageUrl").orEmpty(),
                            description = doc.getString("description").orEmpty(),
                            productCount = (doc.get("productCount") as? Number)?.toInt() ?: 0,
                            displayOrder = (doc.get("displayOrder") as? Number)?.toInt() ?: 0,
                            isAvailable = doc.getBoolean("isAvailable") ?: true
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "arokya_categories restore failed: ${e.message}")
            failed.add("arokya_categories: ${e.localizedMessage ?: "error"}")
        }

        runCatching {
            val snap = queryFor("arokya_suppliers").get().await()
            snap.documents.forEach { doc ->
                val id = doc.getString("supplierId") ?: doc.id
                val name = doc.getString("name").orEmpty()
                if (id.isNotBlank() && name.isNotBlank()) {
                    suppliers.add(
                        ArokyaSupplierEntity(
                            id = id,
                            name = name,
                            supplierCode = doc.getString("supplierCode").orEmpty().ifBlank { id },
                            contactPerson = doc.getString("contactPerson").orEmpty(),
                            phone = doc.getString("phone").orEmpty(),
                            plantLocation = doc.getString("plantLocation").orEmpty(),
                            gstin = doc.getString("gstin").orEmpty(),
                            email = doc.getString("email").orEmpty(),
                            outstandingCreditBalance = doc.getDouble("outstandingCreditBalance") ?: 0.0,
                            paymentTerms = doc.getString("paymentTerms").orEmpty(),
                            isActive = doc.getBoolean("isActive") ?: true
                        )
                    )
                }
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "arokya_suppliers restore failed: ${e.message}")
            failed.add("arokya_suppliers: ${e.localizedMessage ?: "error"}")
        }

        // 8. Admin-only staff_directory (never queried by Employee!)
        if (isAdmin) {
            runCatching {
                val snap = db.collection("staff_directory").get().await()
                snap.documents.forEach { doc ->
                    val sId = doc.getString("staffId") ?: doc.id
                    if (sId.isNotBlank()) {
                        val roleStr = doc.getString("role")?.uppercase().orEmpty()
                        staffRecords.add(
                            StaffDirectoryRecord(
                                staffId = sId,
                                name = doc.getString("name").orEmpty(),
                                phone = doc.getString("phone").orEmpty(),
                                route = doc.getString("route").orEmpty(),
                                role = if (roleStr == "ADMIN") UserRole.ADMIN else UserRole.STAFF,
                                deviceId = doc.getString("deviceId").orEmpty(),
                                googleEmail = doc.getString("googleEmail").orEmpty().trim().lowercase(),
                                isActive = doc.getBoolean("isActive") ?: true,
                                updatedAtLong = doc.getLong("updatedAtLong") ?: 0L
                            )
                        )
                    }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                Log.w(TAG, "staff_directory restore failed: ${e.message}")
                failed.add("staff_directory: ${e.localizedMessage ?: "error"}")
            }
        }

        // Idempotent atomic Room merge
        database.withTransaction {
            if (categories.isNotEmpty()) database.arokyaCategoryDao().insertCategories(categories)
            if (suppliers.isNotEmpty()) database.arokyaSupplierDao().insertSuppliers(suppliers)
            if (products.isNotEmpty()) {
                val existingProducts = database.productDao().getAllProductsList().associateBy { it.id }
                val mergedProducts = products.map { remote ->
                    val local = existingProducts[remote.id]
                    if (local != null && local.stockQty > 0 && remote.stockQty == 0) {
                        remote.copy(stockQty = local.stockQty)
                    } else remote
                }
                database.productDao().upsertProducts(mergedProducts)
            }
            if (shops.isNotEmpty()) {
                val mergedShops = RoleScopedRestorePlanner.mergeShopsSafely(
                    existing = database.shopDao().getAllShopsList(),
                    incoming = shops
                )
                database.shopDao().insertShops(mergedShops)
            }
            if (orders.isNotEmpty()) {
                val mergedOrders = RoleScopedRestorePlanner.mergeOrdersSafely(
                    existing = database.orderDao().getAllOrdersList(),
                    incoming = orders
                )
                mergedOrders.forEach { database.orderDao().upsertOrder(it) }
                val existingOrderIdsWithItems = database.orderDao().getAllOrderItemsList()
                    .map { it.orderId }
                    .toSet()
                val newItems = orderItems.filter { it.orderId !in existingOrderIdsWithItems }
                if (newItems.isNotEmpty()) {
                    database.orderDao().insertOrderItems(newItems)
                }
            }
            collections.forEach { database.cashCollectionDao().insertCollection(it) }
            closings.forEach { database.dailyClosingDao().insertClosing(it) }
            if (vanInventory.isNotEmpty()) database.vanDispatchDao().upsertVanInventory(vanInventory)

            // Merge staff_directory safely while preserving existing PINs and login credentials
            staffRecords.forEach { rec ->
                val existing = database.userDao().getUserById(rec.staffId)
                val mergedEmail = rec.googleEmail.ifBlank { existing?.email.orEmpty() }
                database.userDao().insertUser(
                    UserEntity(
                        id = rec.staffId,
                        name = rec.name.ifBlank { existing?.name ?: rec.staffId },
                        phone = rec.phone.ifBlank { existing?.phone ?: "0000000000" },
                        pin = existing?.pin ?: "",
                        role = rec.role,
                        route = rec.route.ifBlank { existing?.route ?: "Line 1: Central Bazaar & Station Beat" },
                        isActive = if (rec.role == UserRole.ADMIN) true else rec.isActive,
                        deviceId = rec.deviceId.ifBlank { existing?.deviceId ?: "UNBOUND" },
                        email = mergedEmail
                    )
                )
            }
        }

        RoleScopedRestoreResult(
            role = role,
            shopsCount = shops.size,
            productsCount = products.size,
            ordersCount = orders.size,
            collectionsCount = collections.size,
            closingsCount = closings.size,
            vanInventoryCount = vanInventory.size,
            replacementsCount = replacements.size,
            categoriesCount = categories.size,
            suppliersCount = suppliers.size,
            staffCount = staffRecords.size,
            failedCollections = failed,
            dateRange = dateRange
        )
    }
}
