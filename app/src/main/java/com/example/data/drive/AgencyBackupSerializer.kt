package com.example.data.drive

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.AuditLogEntity
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ShopEntity
import com.example.data.model.VanDispatchEntity
import com.example.data.model.VanDispatchItemEntity
import com.example.data.model.VanInventoryEntity
import com.example.util.GoogleDriveExportManager
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class AgencyBackupSnapshotBundle(
    val jsonContent: String,
    val sha256Checksum: String,
    val totalRecords: Int,
    val ordersCsv: String,
    val ordersCount: Int
)

data class LocalJsonBackupPreview(
    val schemaVersion: Int,
    val exportedAtMs: Long,
    val shopsCount: Int,
    val productsCount: Int,
    val ordersCount: Int,
    val totalRecords: Int
)

/**
 * Full-fidelity JSON backup serializer & verified atomic Room restore engine
 * covering all 14 operational VJ Agency business tables.
 */
object AgencyBackupSerializer {

    const val SCHEMA_VERSION = 2

    suspend fun serializeSnapshot(
        database: AppDatabase,
        appVersionName: String = "2.0.0",
        createdAtMs: Long = System.currentTimeMillis()
    ): AgencyBackupSnapshotBundle {
        val orders = database.orderDao().getAllOrdersList()
        val orderItems = database.orderDao().getAllOrderItemsList()
        val products = database.productDao().getAllProductsList()
        val variants = database.productVariantDao().getAllVariantsList()
        val shops = database.shopDao().getAllShopsList()
        val categories = database.arokyaCategoryDao().getAllCategoriesList()
        val collections = database.cashCollectionDao().getAllCollectionsList()
        val closings = database.dailyClosingDao().getAllClosingsList()
        val suppliers = database.arokyaSupplierDao().getAllSuppliersList()
        val purchases = database.arokyaPurchaseDao().getAllPurchasesList()
        val purchaseItems = database.arokyaPurchaseDao().getAllPurchaseItemsList()
        val vanInventories = database.vanDispatchDao().getAllVanInventoryList()
        val dispatches = database.vanDispatchDao().getAllDispatchesList()
        val dispatchItems = database.vanDispatchDao().getAllDispatchItemsList()

        val totalRecords = orders.size + orderItems.size + products.size + variants.size +
            shops.size + categories.size + collections.size + closings.size +
            suppliers.size + purchases.size + purchaseItems.size +
            vanInventories.size + dispatches.size + dispatchItems.size

        val root = JSONObject().apply {
            put("app", "VJ Agency Distribution Management")
            put("schemaVersion", SCHEMA_VERSION)
            put("appVersion", appVersionName)
            put("createdAtMs", createdAtMs)
            put("totalRecords", totalRecords)

            put("orders", JSONArray().apply {
                orders.forEach { o ->
                    put(JSONObject().apply {
                        put("id", o.id)
                        put("shopId", o.shopId)
                        put("shopName", o.shopName)
                        put("staffId", o.staffId)
                        put("staffName", o.staffName)
                        put("status", o.status)
                        put("totalAmount", o.totalAmount)
                        put("totalRetailerMargin", o.totalRetailerMargin)
                        put("paymentMode", o.paymentMode)
                        put("cashReceived", o.cashReceived)
                        put("deliveryStatus", o.deliveryStatus)
                        put("isLocked", o.isLocked)
                        put("idempotencyKey", o.idempotencyKey)
                        put("createdAt", o.createdAt)
                    })
                }
            })

            put("orderItems", JSONArray().apply {
                orderItems.forEach { itm ->
                    put(JSONObject().apply {
                        put("id", itm.id)
                        put("orderId", itm.orderId)
                        put("productId", itm.productId)
                        put("productName", itm.productName)
                        put("sku", itm.sku)
                        put("unit", itm.unit)
                        put("mrp", itm.mrp)
                        put("sellingPrice", itm.sellingPrice)
                        put("quantity", itm.quantity)
                        put("lineTotal", itm.lineTotal)
                        put("lineRetailerMargin", itm.lineRetailerMargin)
                        put("variantId", itm.variantId ?: JSONObject.NULL)
                        put("variantName", itm.variantName ?: JSONObject.NULL)
                    })
                }
            })

            put("products", JSONArray().apply {
                products.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("sku", p.sku)
                        put("name", p.name)
                        put("category", p.category)
                        put("unit", p.unit)
                        put("stockQty", p.stockQty)
                        put("mrp", p.mrp)
                        put("sellingPrice", p.sellingPrice)
                        put("purchaseCost", p.purchaseCost)
                        put("updatedAt", p.updatedAt)
                        put("packSize", p.packSize)
                        put("trayCount", p.trayCount)
                        put("isArchived", p.isArchived)
                    })
                }
            })

            put("productVariants", JSONArray().apply {
                variants.forEach { v ->
                    put(JSONObject().apply {
                        put("id", v.id)
                        put("productId", v.productId)
                        put("attributeType", v.attributeType)
                        put("attributeValue", v.attributeValue)
                        put("variantName", v.variantName)
                        put("sku", v.sku)
                        put("stockQty", v.stockQty)
                        put("priceAdjustment", v.priceAdjustment)
                        put("mrpAdjustment", v.mrpAdjustment)
                        put("isActive", v.isActive)
                        put("updatedAt", v.updatedAt)
                    })
                }
            })

            put("shops", JSONArray().apply {
                shops.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("ownerName", s.ownerName)
                        put("phone", s.phone)
                        put("address", s.address)
                        put("route", s.route)
                        put("creditLimit", s.creditLimit)
                        put("status", s.status)
                        put("registeredByStaffId", s.registeredByStaffId)
                        put("registeredByStaffName", s.registeredByStaffName)
                        put("createdAt", s.createdAt)
                    })
                }
            })

            put("categories", JSONArray().apply {
                categories.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("startingPrice", c.startingPrice)
                        put("priceRange", c.priceRange)
                        put("imageUrl", c.imageUrl)
                        put("description", c.description)
                        put("productCount", c.productCount)
                        put("displayOrder", c.displayOrder)
                        put("isAvailable", c.isAvailable)
                    })
                }
            })

            put("cashCollections", JSONArray().apply {
                collections.forEach { col ->
                    put(JSONObject().apply {
                        put("id", col.id)
                        put("receiptNumber", col.receiptNumber)
                        put("shopId", col.shopId)
                        put("shopName", col.shopName)
                        put("route", col.route)
                        put("staffId", col.staffId)
                        put("staffName", col.staffName)
                        put("amountCollected", col.amountCollected)
                        put("paymentMode", col.paymentMode)
                        put("collectedFromPerson", col.collectedFromPerson)
                        put("notes", col.notes)
                        put("count500", col.count500)
                        put("count200", col.count200)
                        put("count100", col.count100)
                        put("count50", col.count50)
                        put("count20", col.count20)
                        put("count10", col.count10)
                        put("countCoins", col.countCoins)
                        put("collectionDate", col.collectionDate)
                        put("isSyncedToSupabase", col.isSyncedToSupabase)
                        put("timestamp", col.timestamp)
                    })
                }
            })

            put("dailyClosings", JSONArray().apply {
                closings.forEach { dc ->
                    put(JSONObject().apply {
                        put("id", dc.id)
                        put("dateStr", dc.dateStr)
                        put("staffId", dc.staffId)
                        put("staffName", dc.staffName)
                        put("totalOrders", dc.totalOrders)
                        put("totalExpectedCash", dc.totalExpectedCash)
                        put("actualCountedCash", dc.actualCountedCash)
                        put("variance", dc.variance)
                        put("notes", dc.notes)
                        put("count500", dc.count500)
                        put("count200", dc.count200)
                        put("count100", dc.count100)
                        put("count50", dc.count50)
                        put("count20", dc.count20)
                        put("count10", dc.count10)
                        put("countCoins", dc.countCoins)
                        put("isLocked", dc.isLocked)
                        put("closedAt", dc.closedAt)
                    })
                }
            })

            put("suppliers", JSONArray().apply {
                suppliers.forEach { sup ->
                    put(JSONObject().apply {
                        put("id", sup.id)
                        put("name", sup.name)
                        put("supplierCode", sup.supplierCode)
                        put("contactPerson", sup.contactPerson)
                        put("phone", sup.phone)
                        put("plantLocation", sup.plantLocation)
                        put("gstin", sup.gstin)
                        put("email", sup.email)
                        put("outstandingCreditBalance", sup.outstandingCreditBalance)
                        put("paymentTerms", sup.paymentTerms)
                        put("isActive", sup.isActive)
                    })
                }
            })

            put("purchases", JSONArray().apply {
                purchases.forEach { pur ->
                    put(JSONObject().apply {
                        put("id", pur.id)
                        put("invoiceNumber", pur.invoiceNumber)
                        put("supplierId", pur.supplierId)
                        put("supplierName", pur.supplierName)
                        put("invoiceDate", pur.invoiceDate)
                        put("totalCratesOrUnits", pur.totalCratesOrUnits)
                        put("totalPurchaseCost", pur.totalPurchaseCost)
                        put("status", pur.status)
                        put("receivedByAdminId", pur.receivedByAdminId)
                        put("receivedByAdminName", pur.receivedByAdminName)
                        put("notes", pur.notes)
                        put("batchSummary", pur.batchSummary)
                        put("createdAt", pur.createdAt)
                    })
                }
            })

            put("purchaseItems", JSONArray().apply {
                purchaseItems.forEach { pi ->
                    put(JSONObject().apply {
                        put("id", pi.id)
                        put("purchaseId", pi.purchaseId)
                        put("productId", pi.productId)
                        put("productName", pi.productName)
                        put("packSize", pi.packSize)
                        put("quantityReceived", pi.quantityReceived)
                        put("unitPurchaseCost", pi.unitPurchaseCost)
                        put("lineTotalCost", pi.lineTotalCost)
                        put("batchNumber", pi.batchNumber)
                    })
                }
            })

            put("vanInventory", JSONArray().apply {
                vanInventories.forEach { vi ->
                    put(JSONObject().apply {
                        put("staffId", vi.staffId)
                        put("productId", vi.productId)
                        put("productName", vi.productName)
                        put("trayStock", vi.trayStock)
                        put("pieceStock", vi.pieceStock)
                        put("updatedAt", vi.updatedAt)
                    })
                }
            })

            put("vanDispatches", JSONArray().apply {
                dispatches.forEach { vd ->
                    put(JSONObject().apply {
                        put("id", vd.id)
                        put("dispatchDate", vd.dispatchDate)
                        put("staffId", vd.staffId)
                        put("staffName", vd.staffName)
                        put("route", vd.route)
                        put("totalTrays", vd.totalTrays)
                        put("totalPieces", vd.totalPieces)
                        put("dispatchedByAdminId", vd.dispatchedByAdminId)
                        put("dispatchedByAdminName", vd.dispatchedByAdminName)
                        put("status", vd.status)
                        put("notes", vd.notes)
                        put("timestamp", vd.timestamp)
                    })
                }
            })

            put("vanDispatchItems", JSONArray().apply {
                dispatchItems.forEach { vdi ->
                    put(JSONObject().apply {
                        put("id", vdi.id)
                        put("dispatchId", vdi.dispatchId)
                        put("productId", vdi.productId)
                        put("productName", vdi.productName)
                        put("trayQuantity", vdi.trayQuantity)
                        put("pieceQuantity", vdi.pieceQuantity)
                    })
                }
            })
        }

        val normalized = JSONObject(root.toString())
        val sha256 = computeCanonicalSha256(normalized)
        root.put("sha256Checksum", sha256)

        return AgencyBackupSnapshotBundle(
            jsonContent = root.toString(),
            sha256Checksum = sha256,
            totalRecords = totalRecords,
            ordersCsv = GoogleDriveExportManager.formatSalesCsv(orders),
            ordersCount = orders.size
        )
    }

    fun verifyChecksum(root: JSONObject): Boolean {
        val claimed = root.optString("sha256Checksum", "").trim()
        if (claimed.isEmpty()) return false
        val copy = JSONObject(root.toString())
        copy.remove("sha256Checksum")
        val computed = computeCanonicalSha256(copy)
        return claimed.equals(computed, ignoreCase = true)
    }

    suspend fun restoreSnapshotAtomically(
        database: AppDatabase,
        rawJson: String,
        fileId: String = "",
        fileName: String = "",
        actorId: String = "USR-ADMIN-01",
        actorName: String = "Drive Restore"
    ): BackupRestoreReport {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion >= 1) { "Unsupported or missing backup schemaVersion ($schemaVersion)" }
        if (!verifyChecksum(root)) {
            throw SecurityException("Backup SHA-256 checksum verification failed! Restore aborted cleanly.")
        }

        val shops = parseShops(root.optJSONArray("shops"))
        val categories = parseCategories(root.optJSONArray("categories"))
        val suppliers = parseSuppliers(root.optJSONArray("suppliers"))
        val products = parseProducts(root.optJSONArray("products"))
        val variants = parseVariants(root.optJSONArray("productVariants"))
        val orders = parseOrders(root.optJSONArray("orders"))
        val orderItems = parseOrderItems(root.optJSONArray("orderItems"))
        val collections = parseCashCollections(root.optJSONArray("cashCollections"))
        val closings = parseDailyClosings(root.optJSONArray("dailyClosings"))
        val purchases = parsePurchases(root.optJSONArray("purchases"))
        val purchaseItems = parsePurchaseItems(root.optJSONArray("purchaseItems"))
        val vanInventory = parseVanInventory(root.optJSONArray("vanInventory"))
        val dispatches = parseVanDispatches(root.optJSONArray("vanDispatches"))
        val dispatchItems = parseVanDispatchItems(root.optJSONArray("vanDispatchItems"))

        database.withTransaction {
            if (shops.isNotEmpty()) database.shopDao().insertShops(shops)
            if (categories.isNotEmpty()) database.arokyaCategoryDao().insertCategories(categories)
            if (suppliers.isNotEmpty()) database.arokyaSupplierDao().insertSuppliers(suppliers)
            if (products.isNotEmpty()) database.productDao().upsertProducts(products)
            if (variants.isNotEmpty()) database.productVariantDao().upsertVariants(variants)

            val existingOrdersById = database.orderDao().getAllOrdersList().associateBy { it.id }
            orders.forEach { backupOrder ->
                val existing = existingOrdersById[backupOrder.id]
                val shouldUpsert = existing == null || backupOrder.createdAt > existing.createdAt
                if (shouldUpsert) {
                    database.orderDao().upsertOrder(backupOrder)
                }
            }
            val existingOrderIdsWithItems = database.orderDao().getAllOrderItemsList()
                .map { it.orderId }
                .toSet()
            val newOrderItems = orderItems.filter { it.orderId !in existingOrderIdsWithItems }
            if (newOrderItems.isNotEmpty()) {
                database.orderDao().insertOrderItems(newOrderItems)
            }

            collections.forEach { database.cashCollectionDao().insertCollection(it) }
            closings.forEach { database.dailyClosingDao().insertClosing(it) }

            purchases.forEach { database.arokyaPurchaseDao().insertPurchase(it) }
            val existingPurchaseIdsWithItems = database.arokyaPurchaseDao().getAllPurchaseItemsList()
                .map { it.purchaseId }
                .toSet()
            val newPurchaseItems = purchaseItems.filter { it.purchaseId !in existingPurchaseIdsWithItems }
            if (newPurchaseItems.isNotEmpty()) {
                database.arokyaPurchaseDao().insertPurchaseItems(newPurchaseItems)
            }

            if (vanInventory.isNotEmpty()) database.vanDispatchDao().upsertVanInventory(vanInventory)
            dispatches.forEach { database.vanDispatchDao().insertDispatch(it) }
            val existingDispatchIdsWithItems = database.vanDispatchDao().getAllDispatchItemsList()
                .map { it.dispatchId }
                .toSet()
            val newDispatchItems = dispatchItems.filter { it.dispatchId !in existingDispatchIdsWithItems }
            if (newDispatchItems.isNotEmpty()) {
                database.vanDispatchDao().insertDispatchItems(newDispatchItems)
            }

            val restoredCount = shops.size + categories.size + suppliers.size + products.size +
                variants.size + orders.size + orderItems.size + collections.size + closings.size +
                purchases.size + purchaseItems.size + vanInventory.size + dispatches.size + dispatchItems.size

            database.auditLogDao().insertLog(
                AuditLogEntity(
                    userId = actorId,
                    userName = actorName,
                    action = "DRIVE_BACKUP_RESTORED",
                    details = "Restored $restoredCount verified records from Drive backup '$fileName' (${orders.size} orders, ${products.size} products, ${shops.size} shops)"
                )
            )
        }

        val restoredTotal = shops.size + categories.size + suppliers.size + products.size +
            variants.size + orders.size + orderItems.size + collections.size + closings.size +
            purchases.size + purchaseItems.size + vanInventory.size + dispatches.size + dispatchItems.size

        return BackupRestoreReport(
            fileId = fileId,
            fileName = fileName,
            schemaVersion = schemaVersion,
            restoredRecords = restoredTotal,
            ordersRestored = orders.size,
            productsRestored = products.size,
            shopsRestored = shops.size,
            suppliersRestored = suppliers.size,
            closingsRestored = closings.size,
            checksumVerified = true
        )
    }

    fun computeCanonicalSha256(jsonWithoutChecksum: JSONObject): String {
        val canonical = canonicalizeValue(jsonWithoutChecksum)
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun canonicalizeValue(value: Any?): String {
        return when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> {
                val sortedKeys = value.keys().asSequence().toList().sorted()
                sortedKeys.joinToString(prefix = "{", postfix = "}", separator = ",") { key ->
                    val v = value.opt(key)
                    "${JSONObject.quote(key)}:${canonicalizeValue(v)}"
                }
            }
            is JSONArray -> {
                val items = (0 until value.length()).map { idx ->
                    canonicalizeValue(value.opt(idx))
                }
                items.joinToString(prefix = "[", postfix = "]", separator = ",")
            }
            is String -> JSONObject.quote(value)
            is Number -> JSONObject.numberToString(value)
            is Boolean -> value.toString()
            else -> JSONObject.quote(value.toString())
        }
    }

    private fun parseShops(arr: JSONArray?): List<ShopEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ShopEntity(
                    id = o.getString("id"),
                    name = o.optString("name", ""),
                    ownerName = o.optString("ownerName", ""),
                    phone = o.optString("phone", ""),
                    address = o.optString("address", ""),
                    route = o.optString("route", ""),
                    creditLimit = o.optDouble("creditLimit", 0.0),
                    status = o.optString("status", "ACTIVE"),
                    registeredByStaffId = o.optString("registeredByStaffId", ""),
                    registeredByStaffName = o.optString("registeredByStaffName", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseCategories(arr: JSONArray?): List<ArokyaCategoryEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ArokyaCategoryEntity(
                    id = o.getString("id"),
                    name = o.optString("name", ""),
                    startingPrice = o.optDouble("startingPrice", 0.0),
                    priceRange = o.optString("priceRange", ""),
                    imageUrl = o.optString("imageUrl", ""),
                    description = o.optString("description", ""),
                    productCount = o.optInt("productCount", 0),
                    displayOrder = o.optInt("displayOrder", 0),
                    isAvailable = o.optBoolean("isAvailable", true)
                )
            )
        }
    }

    private fun parseSuppliers(arr: JSONArray?): List<ArokyaSupplierEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ArokyaSupplierEntity(
                    id = o.getString("id"),
                    name = o.optString("name", ""),
                    supplierCode = o.optString("supplierCode", ""),
                    contactPerson = o.optString("contactPerson", ""),
                    phone = o.optString("phone", ""),
                    plantLocation = o.optString("plantLocation", ""),
                    gstin = o.optString("gstin", ""),
                    email = o.optString("email", ""),
                    outstandingCreditBalance = o.optDouble("outstandingCreditBalance", 0.0),
                    paymentTerms = o.optString("paymentTerms", "15 Days Net Credit"),
                    isActive = o.optBoolean("isActive", true)
                )
            )
        }
    }

    private fun parseProducts(arr: JSONArray?): List<ProductEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ProductEntity(
                    id = o.getString("id"),
                    sku = o.optString("sku", ""),
                    name = o.optString("name", ""),
                    category = o.optString("category", ""),
                    unit = o.optString("unit", ""),
                    stockQty = o.optInt("stockQty", 0),
                    mrp = o.optDouble("mrp", 0.0),
                    sellingPrice = o.optDouble("sellingPrice", 0.0),
                    purchaseCost = o.optDouble("purchaseCost", 0.0),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    packSize = o.optString("packSize", ""),
                    trayCount = o.optInt("trayCount", 1).coerceAtLeast(1),
                    isArchived = o.optBoolean("isArchived", false)
                )
            )
        }
    }

    private fun parseVariants(arr: JSONArray?): List<ProductVariantEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ProductVariantEntity(
                    id = o.getString("id"),
                    productId = o.getString("productId"),
                    attributeType = o.optString("attributeType", "Size"),
                    attributeValue = o.optString("attributeValue", ""),
                    variantName = o.optString("variantName", ""),
                    sku = o.optString("sku", ""),
                    stockQty = o.optInt("stockQty", 0),
                    priceAdjustment = o.optDouble("priceAdjustment", 0.0),
                    mrpAdjustment = o.optDouble("mrpAdjustment", 0.0),
                    isActive = o.optBoolean("isActive", true),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseOrders(arr: JSONArray?): List<OrderEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                OrderEntity(
                    id = o.getString("id"),
                    shopId = o.optString("shopId", ""),
                    shopName = o.optString("shopName", ""),
                    staffId = o.optString("staffId", ""),
                    staffName = o.optString("staffName", ""),
                    status = o.optString("status", "CONFIRMED"),
                    totalAmount = o.optDouble("totalAmount", 0.0),
                    totalRetailerMargin = o.optDouble("totalRetailerMargin", 0.0),
                    paymentMode = o.optString("paymentMode", "CASH"),
                    cashReceived = o.optDouble("cashReceived", 0.0),
                    deliveryStatus = o.optString("deliveryStatus", "DELIVERED"),
                    isLocked = o.optBoolean("isLocked", true),
                    idempotencyKey = o.optString("idempotencyKey", o.getString("id")),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseOrderItems(arr: JSONArray?): List<OrderItemEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val variantId = if (o.isNull("variantId")) null else o.optString("variantId", "").takeIf { it.isNotBlank() }
            val variantName = if (o.isNull("variantName")) null else o.optString("variantName", "").takeIf { it.isNotBlank() }
            add(
                OrderItemEntity(
                    id = 0,
                    orderId = o.getString("orderId"),
                    productId = o.getString("productId"),
                    productName = o.optString("productName", ""),
                    sku = o.optString("sku", ""),
                    unit = o.optString("unit", ""),
                    mrp = o.optDouble("mrp", 0.0),
                    sellingPrice = o.optDouble("sellingPrice", 0.0),
                    quantity = o.optInt("quantity", 0),
                    lineTotal = o.optDouble("lineTotal", 0.0),
                    lineRetailerMargin = o.optDouble("lineRetailerMargin", 0.0),
                    variantId = variantId,
                    variantName = variantName
                )
            )
        }
    }

    private fun parseCashCollections(arr: JSONArray?): List<CashCollectionEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                CashCollectionEntity(
                    id = o.getString("id"),
                    receiptNumber = o.optString("receiptNumber", ""),
                    shopId = o.optString("shopId", ""),
                    shopName = o.optString("shopName", ""),
                    route = o.optString("route", ""),
                    staffId = o.optString("staffId", ""),
                    staffName = o.optString("staffName", ""),
                    amountCollected = o.optDouble("amountCollected", 0.0),
                    paymentMode = o.optString("paymentMode", "CASH"),
                    collectedFromPerson = o.optString("collectedFromPerson", ""),
                    notes = o.optString("notes", ""),
                    count500 = o.optInt("count500", 0),
                    count200 = o.optInt("count200", 0),
                    count100 = o.optInt("count100", 0),
                    count50 = o.optInt("count50", 0),
                    count20 = o.optInt("count20", 0),
                    count10 = o.optInt("count10", 0),
                    countCoins = o.optInt("countCoins", 0),
                    collectionDate = o.optString("collectionDate", ""),
                    isSyncedToSupabase = o.optBoolean("isSyncedToSupabase", true),
                    timestamp = o.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseDailyClosings(arr: JSONArray?): List<DailyClosingEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                DailyClosingEntity(
                    id = o.getString("id"),
                    dateStr = o.optString("dateStr", ""),
                    staffId = o.optString("staffId", ""),
                    staffName = o.optString("staffName", ""),
                    totalOrders = o.optInt("totalOrders", 0),
                    totalExpectedCash = o.optDouble("totalExpectedCash", 0.0),
                    actualCountedCash = o.optDouble("actualCountedCash", 0.0),
                    variance = o.optDouble("variance", 0.0),
                    notes = o.optString("notes", ""),
                    count500 = o.optInt("count500", 0),
                    count200 = o.optInt("count200", 0),
                    count100 = o.optInt("count100", 0),
                    count50 = o.optInt("count50", 0),
                    count20 = o.optInt("count20", 0),
                    count10 = o.optInt("count10", 0),
                    countCoins = o.optInt("countCoins", 0),
                    isLocked = o.optBoolean("isLocked", true),
                    closedAt = o.optLong("closedAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parsePurchases(arr: JSONArray?): List<ArokyaPurchaseInvoiceEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ArokyaPurchaseInvoiceEntity(
                    id = o.getString("id"),
                    invoiceNumber = o.optString("invoiceNumber", ""),
                    supplierId = o.optString("supplierId", ""),
                    supplierName = o.optString("supplierName", ""),
                    invoiceDate = o.optString("invoiceDate", ""),
                    totalCratesOrUnits = o.optInt("totalCratesOrUnits", 0),
                    totalPurchaseCost = o.optDouble("totalPurchaseCost", 0.0),
                    status = o.optString("status", "RECEIVED_AND_STOCKED"),
                    receivedByAdminId = o.optString("receivedByAdminId", ""),
                    receivedByAdminName = o.optString("receivedByAdminName", ""),
                    notes = o.optString("notes", ""),
                    batchSummary = o.optString("batchSummary", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parsePurchaseItems(arr: JSONArray?): List<ArokyaPurchaseItemEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                ArokyaPurchaseItemEntity(
                    id = 0,
                    purchaseId = o.getString("purchaseId"),
                    productId = o.getString("productId"),
                    productName = o.optString("productName", ""),
                    packSize = o.optString("packSize", ""),
                    quantityReceived = o.optInt("quantityReceived", 0),
                    unitPurchaseCost = o.optDouble("unitPurchaseCost", 0.0),
                    lineTotalCost = o.optDouble("lineTotalCost", 0.0),
                    batchNumber = o.optString("batchNumber", "")
                )
            )
        }
    }

    private fun parseVanInventory(arr: JSONArray?): List<VanInventoryEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                VanInventoryEntity(
                    staffId = o.getString("staffId"),
                    productId = o.getString("productId"),
                    productName = o.optString("productName", ""),
                    trayStock = o.optInt("trayStock", 0),
                    pieceStock = o.optInt("pieceStock", 0),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseVanDispatches(arr: JSONArray?): List<VanDispatchEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                VanDispatchEntity(
                    id = o.getString("id"),
                    dispatchDate = o.optString("dispatchDate", ""),
                    staffId = o.optString("staffId", ""),
                    staffName = o.optString("staffName", ""),
                    route = o.optString("route", ""),
                    totalTrays = o.optInt("totalTrays", 0),
                    totalPieces = o.optInt("totalPieces", 0),
                    dispatchedByAdminId = o.optString("dispatchedByAdminId", ""),
                    dispatchedByAdminName = o.optString("dispatchedByAdminName", ""),
                    status = o.optString("status", "ACTIVE_ROUTE"),
                    notes = o.optString("notes", ""),
                    timestamp = o.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }
    }

    private fun parseVanDispatchItems(arr: JSONArray?): List<VanDispatchItemEntity> = buildList {
        if (arr == null) return@buildList
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                VanDispatchItemEntity(
                    id = 0,
                    dispatchId = o.getString("dispatchId"),
                    productId = o.getString("productId"),
                    productName = o.optString("productName", ""),
                    trayQuantity = o.optInt("trayQuantity", 0),
                    pieceQuantity = o.optInt("pieceQuantity", 0)
                )
            )
        }
    }

    fun inspectLocalBackupJson(rawJson: String): Result<LocalJsonBackupPreview> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Selected backup file is empty." }
        val root = JSONObject(trimmed)
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion >= 1) { "Unsupported or missing backup schemaVersion ($schemaVersion)." }
        require(verifyChecksum(root)) { "Backup SHA-256 checksum verification failed. File may be corrupted or modified." }
        LocalJsonBackupPreview(
            schemaVersion = schemaVersion,
            exportedAtMs = root.optLong("createdAtMs", 0L),
            shopsCount = root.optJSONArray("shops")?.length() ?: 0,
            productsCount = root.optJSONArray("products")?.length() ?: 0,
            ordersCount = root.optJSONArray("orders")?.length() ?: 0,
            totalRecords = root.optInt("totalRecords", 0)
        )
    }

    suspend fun importLocalBackupJsonSafely(
        database: AppDatabase,
        rawJson: String,
        actorId: String = "USR-ADMIN-01",
        actorName: String = "Local JSON Import"
    ): Result<BackupRestoreReport> = runCatching {
        inspectLocalBackupJson(rawJson).getOrThrow()
        restoreSnapshotAtomically(
            database = database,
            rawJson = rawJson,
            fileId = "local_saf_import",
            fileName = "local_backup.json",
            actorId = actorId,
            actorName = actorName
        )
    }
}
