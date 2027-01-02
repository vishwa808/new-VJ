package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.AuditLogEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.ShopEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users")
    fun getAllUsersFlow(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users")
    suspend fun getAllUsersList(): List<UserEntity>

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE pin = :pin AND isActive = 1 LIMIT 1")
    suspend fun getUserByPin(pin: String): UserEntity?

    @Query("SELECT * FROM users WHERE pin = :pin LIMIT 1")
    suspend fun getUserByPinAnyStatus(pin: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(TRIM(name)) = LOWER(TRIM(:username)) AND pin = :password AND isActive = 1 LIMIT 1")
    suspend fun authenticateUser(username: String, password: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(TRIM(name)) = LOWER(TRIM(:username)) AND pin = :password LIMIT 1")
    suspend fun authenticateUserAnyStatus(username: String, password: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(TRIM(name)) = LOWER(TRIM(:username)) OR LOWER(TRIM(id)) = LOWER(TRIM(:username)) OR (email != '' AND LOWER(TRIM(email)) = LOWER(TRIM(:username))) LIMIT 1")
    suspend fun getUserByUsernameAnyStatus(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE (LOWER(id) = LOWER(:identifier) OR phone = :identifier OR (email != '' AND LOWER(email) = LOWER(:identifier))) AND isActive = 1 LIMIT 1")
    suspend fun getUserByIdOrPhone(identifier: String): UserEntity?

    @Query("SELECT * FROM users WHERE email != '' AND LOWER(email) = LOWER(:email) AND isActive = 1 LIMIT 1")
    suspend fun getUserByEmail(email: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsers(users: List<UserEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteUser(userId: String)

    @Query("DELETE FROM users WHERE id IN (:userIds)")
    suspend fun deleteUsersByIds(userIds: List<String>)

    @Query("UPDATE users SET name = :name, phone = :phone, pin = :pin, route = :route, deviceId = :deviceId WHERE id = :id")
    suspend fun updateUser(id: String, name: String, phone: String, pin: String, route: String, deviceId: String)

    @Query("UPDATE users SET pin = :pinHash WHERE id = :id")
    suspend fun updateUserPin(id: String, pinHash: String)

    @Query("UPDATE users SET email = :email WHERE id = :id")
    suspend fun updateUserEmail(id: String, email: String)

    @Query("UPDATE users SET isActive = :isActive WHERE id = :id")
    suspend fun updateUserActiveStatus(id: String, isActive: Boolean)
}

@Dao
interface ShopDao {
    @Query("SELECT * FROM shops ORDER BY createdAt DESC")
    fun getAllShopsFlow(): Flow<List<ShopEntity>>

    @Query("SELECT * FROM shops ORDER BY createdAt DESC")
    suspend fun getAllShopsList(): List<ShopEntity>

    @Query("SELECT * FROM shops WHERE id = :id LIMIT 1")
    suspend fun getShopById(id: String): ShopEntity?

    @Query("SELECT * FROM shops WHERE phone = :phone LIMIT 1")
    suspend fun findShopByPhone(phone: String): ShopEntity?

    @Query("SELECT * FROM shops WHERE LOWER(name) = LOWER(:name) AND LOWER(route) = LOWER(:route) LIMIT 1")
    suspend fun findShopByNameAndRoute(name: String, route: String): ShopEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShop(shop: ShopEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShops(shops: List<ShopEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShop(shop: ShopEntity)

    @Query("UPDATE shops SET name = :name, ownerName = :ownerName, phone = :phone, address = :address, route = :route WHERE id = :id")
    suspend fun updateShopDetails(id: String, name: String, ownerName: String, phone: String, address: String, route: String)

    @Query("UPDATE shops SET status = :status WHERE id = :id")
    suspend fun updateShopStatus(id: String, status: String)

    @Query("DELETE FROM shops WHERE id = :id")
    suspend fun deleteShop(id: String)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProductsFlow(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY name ASC")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllProductsList(): List<ProductEntity>

    @Query("SELECT COUNT(*) FROM products")
    suspend fun getProductCount(): Int

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProducts(products: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity)

    @Update
    suspend fun updateProduct(product: ProductEntity): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(products: List<ProductEntity>)

    @Query("UPDATE products SET sellingPrice = :newPrice, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateSellingPrice(productId: String, newPrice: Double, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET mrp = :mrp, sellingPrice = :sellingPrice, purchaseCost = :purchaseCost, stockQty = stockQty + :addStock, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateProductPricingAndAddStock(productId: String, mrp: Double, sellingPrice: Double, purchaseCost: Double, addStock: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET mrp = :mrp, sellingPrice = :sellingPrice, purchaseCost = :purchaseCost, stockQty = :newStock, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateProductPricingAndStock(productId: String, mrp: Double, sellingPrice: Double, purchaseCost: Double, newStock: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET stockQty = stockQty - :quantity, updatedAt = :updatedAt WHERE id = :productId AND stockQty >= :quantity")
    suspend fun deductStock(productId: String, quantity: Int, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("UPDATE products SET stockQty = stockQty + :quantity, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun restockProduct(productId: String, quantity: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET stockQty = :newStock, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateProductStock(productId: String, newStock: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET category = :category, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateProductCategory(productId: String, category: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE products SET isArchived = :isArchived, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun setProductArchived(productId: String, isArchived: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE products
        SET name = :name,
            sku = :sku,
            category = :category,
            packSize = :packSize,
            unit = :unit,
            trayCount = :trayCount,
            mrp = :mrp,
            sellingPrice = :sellingPrice,
            purchaseCost = :purchaseCost,
            stockQty = :stockQty,
            updatedAt = :updatedAt
        WHERE id = :productId
        """
    )
    suspend fun updateFullProductDetails(
        productId: String,
        name: String,
        sku: String,
        category: String,
        packSize: String,
        unit: String,
        trayCount: Int,
        mrp: Double,
        sellingPrice: Double,
        purchaseCost: Double,
        stockQty: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM products WHERE id = :productId")
    suspend fun deleteProductById(productId: String)

    @Query("DELETE FROM products")
    suspend fun deleteAllProducts()

    @Query("DELETE FROM products WHERE id LIKE 'PROD-ARO-%' OR id LIKE 'PROD-HAT-%'")
    suspend fun deleteLegacyProducts()

    @Query("SELECT COUNT(*) FROM products WHERE id LIKE 'PROD-ARO-%' OR id LIKE 'PROD-HAT-%'")
    suspend fun countLegacyProducts(): Int
}

@Dao
interface ProductVariantDao {
    @Query("SELECT * FROM product_variants WHERE isActive = 1 ORDER BY productId ASC, variantName ASC")
    fun getAllVariantsFlow(): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants WHERE isActive = 1")
    suspend fun getAllVariantsList(): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE productId = :productId AND isActive = 1 ORDER BY variantName ASC")
    fun getVariantsForProductFlow(productId: String): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants WHERE productId = :productId AND isActive = 1 ORDER BY variantName ASC")
    suspend fun getVariantsForProduct(productId: String): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE id = :variantId LIMIT 1")
    suspend fun getVariantById(variantId: String): ProductVariantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariant(variant: ProductVariantEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariants(variants: List<ProductVariantEntity>)

    @Query("DELETE FROM product_variants WHERE id = :variantId")
    suspend fun deleteVariantById(variantId: String)

    @Query("DELETE FROM product_variants WHERE productId = :productId")
    suspend fun deleteVariantsForProduct(productId: String)

    @Query("UPDATE product_variants SET stockQty = stockQty - :quantity, updatedAt = :updatedAt WHERE id = :variantId AND stockQty >= :quantity")
    suspend fun deductVariantStock(variantId: String, quantity: Int, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("UPDATE product_variants SET stockQty = stockQty + :quantity, updatedAt = :updatedAt WHERE id = :variantId")
    suspend fun restockVariant(variantId: String, quantity: Int, updatedAt: Long = System.currentTimeMillis())
}

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    fun getAllOrdersFlow(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    suspend fun getAllOrdersList(): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE shopId = :shopId ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestOrderForShop(shopId: String): OrderEntity?

    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    suspend fun getItemsForOrder(orderId: String): List<OrderItemEntity>

    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    fun getItemsForOrderFlow(orderId: String): Flow<List<OrderItemEntity>>

    @Query("SELECT * FROM order_items ORDER BY id DESC")
    fun getAllOrderItemsFlow(): Flow<List<OrderItemEntity>>

    @Query("SELECT * FROM order_items ORDER BY id ASC")
    suspend fun getAllOrderItemsList(): List<OrderItemEntity>

    @Query("SELECT * FROM orders WHERE staffId = :staffId ORDER BY createdAt DESC")
    fun getOrdersByStaffFlow(staffId: String): Flow<List<OrderEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrder(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderItems(items: List<OrderItemEntity>)

    @Query("UPDATE orders SET cashReceived = :cashReceived WHERE id = :orderId")
    suspend fun updateCashReceived(orderId: String, cashReceived: Double)

    @Query("UPDATE orders SET status = :status, deliveryStatus = :deliveryStatus, cashReceived = :cashReceived WHERE id = :orderId")
    suspend fun updateOrderStatusAndCash(orderId: String, status: String, deliveryStatus: String, cashReceived: Double)
}

@Dao
interface DailyClosingDao {
    @Query("SELECT * FROM daily_closings ORDER BY closedAt DESC")
    fun getAllClosingsFlow(): Flow<List<DailyClosingEntity>>

    @Query("SELECT * FROM daily_closings ORDER BY closedAt DESC")
    suspend fun getAllClosingsList(): List<DailyClosingEntity>

    @Query("SELECT * FROM daily_closings WHERE dateStr = :dateStr AND staffId = :staffId LIMIT 1")
    suspend fun getClosing(dateStr: String, staffId: String): DailyClosingEntity?

    @Query("SELECT * FROM daily_closings WHERE id = :id LIMIT 1")
    suspend fun getClosingById(id: String): DailyClosingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClosing(closing: DailyClosingEntity)
}

@Dao
interface ReturnReplacementDao {
    @Query("SELECT * FROM return_replacements ORDER BY createdAt DESC")
    fun getAllReplacementsFlow(): Flow<List<ReturnReplacementEntity>>

    @Query("SELECT * FROM return_replacements ORDER BY createdAt DESC")
    suspend fun getAllReplacementsList(): List<ReturnReplacementEntity>

    @Query("SELECT * FROM return_replacements WHERE id = :id LIMIT 1")
    suspend fun getReplacementById(id: String): ReturnReplacementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplacement(replacement: ReturnReplacementEntity)

    @Query("UPDATE return_replacements SET status = :status, approvedByAdmin = :adminName, stockAdjusted = :stockAdjusted WHERE id = :id")
    suspend fun updateApproval(id: String, status: String, adminName: String, stockAdjusted: Boolean)
}

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM sync_outbox ORDER BY createdAt DESC")
    fun getAllOutboxEventsFlow(): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE status = 'PENDING' OR status = 'RETRY' ORDER BY createdAt ASC")
    suspend fun getPendingEvents(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE entityId = :entityId AND (firestoreStatus IN ('PENDING', 'RETRY', 'FAILED') OR status IN ('PENDING', 'RETRY'))")
    suspend fun countPendingForEntity(entityId: String): Int

    @Query("SELECT * FROM sync_outbox WHERE sheetsStatus = 'PENDING' OR sheetsStatus = 'RETRY' ORDER BY createdAt ASC")
    suspend fun getPendingSheetsEvents(): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE status = 'FAILED' OR firestoreStatus = 'FAILED' ORDER BY createdAt DESC")
    suspend fun getFailedEvents(): List<SyncOutboxEntity>

    @Query(
        """
        UPDATE sync_outbox
        SET status = 'PENDING',
            firestoreStatus = CASE WHEN firestoreStatus = 'FAILED' THEN 'PENDING' ELSE firestoreStatus END,
            lastError = NULL,
            retryCount = 0
        WHERE status = 'FAILED' OR firestoreStatus = 'FAILED'
        """
    )
    suspend fun resetFailedFirestoreEventsToPending(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'PENDING'")
    suspend fun getPendingCount(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'RETRY'")
    suspend fun getRetryCount(): Int

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'SYNCED'")
    suspend fun getSyncedTodayCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: SyncOutboxEntity)

    @Query("UPDATE sync_outbox SET status = :status, syncedAt = :syncedAt, retryCount = retryCount + :retryIncrement WHERE id = :id")
    suspend fun updateEventStatus(id: String, status: String, syncedAt: Long?, retryIncrement: Int = 0)

    @Query(
        """
        UPDATE sync_outbox
        SET status = :status,
            firestoreStatus = :firestoreStatus,
            sheetsStatus = :sheetsStatus,
            lastError = :lastError,
            lastAttemptAt = :lastAttemptAt,
            syncedAt = :syncedAt,
            retryCount = retryCount + :retryIncrement
        WHERE id = :id
        """
    )
    suspend fun updateChannelStatuses(
        id: String,
        status: String,
        firestoreStatus: String,
        sheetsStatus: String,
        lastError: String?,
        lastAttemptAt: Long?,
        syncedAt: Long?,
        retryIncrement: Int = 0
    )

    @Query("UPDATE sync_outbox SET sheetsStatus = :sheetsStatus WHERE id = :id")
    suspend fun updateSheetsStatusOnly(id: String, sheetsStatus: String)

    @Query("UPDATE sync_outbox SET status = 'SYNCED', firestoreStatus = 'SYNCED', lastError = NULL, syncedAt = :syncedAt WHERE id = :id")
    suspend fun markAsSynced(id: String, syncedAt: Long)

    @Query("UPDATE sync_outbox SET status = 'SYNCED', firestoreStatus = 'SYNCED', lastError = NULL, syncedAt = :syncedAt WHERE idempotencyKey = :idempotencyKey")
    suspend fun markAsSyncedByKey(idempotencyKey: String, syncedAt: Long)

    @Query("UPDATE sync_outbox SET status = 'RETRY', firestoreStatus = 'RETRY', retryCount = :retryCount WHERE id = :id")
    suspend fun markForRetry(id: String, retryCount: Int)

    @Query("UPDATE sync_outbox SET status = 'RETRY', firestoreStatus = 'RETRY', retryCount = retryCount + 1 WHERE idempotencyKey = :idempotencyKey AND status != 'SYNCED'")
    suspend fun markForRetryByKey(idempotencyKey: String)

    @Query("DELETE FROM sync_outbox WHERE status = 'SYNCED' AND COALESCE(syncedAt, createdAt) < :cutoffMs")
    suspend fun pruneOldSyncedEvents(cutoffMs: Long): Int
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    fun getAllLogsFlow(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insertLog(log: AuditLogEntity)
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM arokya_suppliers ORDER BY name ASC")
    fun getAllSuppliersFlow(): Flow<List<ArokyaSupplierEntity>>

    @Query("SELECT * FROM arokya_suppliers WHERE isActive = 1 ORDER BY name ASC")
    suspend fun getAllActiveSuppliers(): List<ArokyaSupplierEntity>

    @Query("SELECT * FROM arokya_suppliers ORDER BY name ASC")
    suspend fun getAllSuppliersList(): List<ArokyaSupplierEntity>

    @Query("SELECT * FROM arokya_suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: String): ArokyaSupplierEntity?

    @Query("SELECT * FROM arokya_suppliers WHERE supplierCode = :code LIMIT 1")
    suspend fun getSupplierByCode(code: String): ArokyaSupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuppliers(suppliers: List<ArokyaSupplierEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: ArokyaSupplierEntity)

    @Query("UPDATE arokya_suppliers SET outstandingCreditBalance = :newBalance WHERE id = :supplierId")
    suspend fun updateCreditBalance(supplierId: String, newBalance: Double)

    @Query("UPDATE arokya_suppliers SET outstandingCreditBalance = outstandingCreditBalance + :delta WHERE id = :supplierId")
    suspend fun adjustCreditBalance(supplierId: String, delta: Double)

    @Query("UPDATE arokya_suppliers SET phone = :phone, email = :email, contactPerson = :contactPerson WHERE id = :id")
    suspend fun updateContactDetails(id: String, phone: String, email: String, contactPerson: String)

    @Query("DELETE FROM arokya_suppliers WHERE id = :supplierId")
    suspend fun deleteSupplier(supplierId: String)
}

typealias ArokyaSupplierDao = SupplierDao

@Dao
interface ArokyaPurchaseDao {
    @Query("SELECT * FROM arokya_purchases ORDER BY createdAt DESC")
    fun getAllPurchasesFlow(): Flow<List<ArokyaPurchaseInvoiceEntity>>

    @Query("SELECT * FROM arokya_purchases ORDER BY createdAt DESC")
    suspend fun getAllPurchasesList(): List<ArokyaPurchaseInvoiceEntity>

    @Query("SELECT * FROM arokya_purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: String): ArokyaPurchaseInvoiceEntity?

    @Query("SELECT * FROM arokya_purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getItemsForPurchase(purchaseId: String): List<ArokyaPurchaseItemEntity>

    @Query("SELECT * FROM arokya_purchase_items ORDER BY id DESC")
    fun getAllPurchaseItemsFlow(): Flow<List<ArokyaPurchaseItemEntity>>

    @Query("SELECT * FROM arokya_purchase_items ORDER BY id ASC")
    suspend fun getAllPurchaseItemsList(): List<ArokyaPurchaseItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchase(purchase: ArokyaPurchaseInvoiceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseItems(items: List<ArokyaPurchaseItemEntity>)
}

@Dao
interface ArokyaCategoryDao {
    @Query("SELECT * FROM arokya_categories WHERE isAvailable = 1 ORDER BY displayOrder ASC, name ASC")
    fun getAllCategoriesFlow(): Flow<List<ArokyaCategoryEntity>>

    @Query("SELECT * FROM arokya_categories ORDER BY displayOrder ASC, name ASC")
    suspend fun getAllCategoriesList(): List<ArokyaCategoryEntity>

    @Query("SELECT * FROM arokya_categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: String): ArokyaCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<ArokyaCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: ArokyaCategoryEntity)

    @androidx.room.Update
    suspend fun updateCategory(category: ArokyaCategoryEntity)

    @Query("UPDATE arokya_categories SET startingPrice = :newPrice WHERE id = :categoryId")
    suspend fun updateStartingPrice(categoryId: String, newPrice: Double)

    @Query("DELETE FROM arokya_categories WHERE id = :id")
    suspend fun deleteCategory(id: String)
}

@Dao
interface VanDispatchDao {
    @Query("SELECT * FROM van_dispatches ORDER BY timestamp DESC")
    fun getAllDispatchesFlow(): Flow<List<com.example.data.model.VanDispatchEntity>>

    @Query("SELECT * FROM van_dispatches ORDER BY timestamp DESC")
    suspend fun getAllDispatchesList(): List<com.example.data.model.VanDispatchEntity>

    @Query("SELECT * FROM van_dispatches WHERE staffId = :staffId ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestDispatchForStaff(staffId: String): com.example.data.model.VanDispatchEntity?

    @Query("SELECT * FROM van_dispatches WHERE id = :dispatchId LIMIT 1")
    suspend fun getDispatchById(dispatchId: String): com.example.data.model.VanDispatchEntity?

    @Query("SELECT * FROM van_dispatch_items WHERE dispatchId = :dispatchId")
    suspend fun getItemsForDispatch(dispatchId: String): List<com.example.data.model.VanDispatchItemEntity>

    @Query("SELECT * FROM van_dispatch_items ORDER BY id ASC")
    suspend fun getAllDispatchItemsList(): List<com.example.data.model.VanDispatchItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDispatch(dispatch: com.example.data.model.VanDispatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDispatchItems(items: List<com.example.data.model.VanDispatchItemEntity>)

    @Query("SELECT * FROM van_inventory WHERE staffId = :staffId")
    fun getVanInventoryFlow(staffId: String): Flow<List<com.example.data.model.VanInventoryEntity>>

    @Query("SELECT * FROM van_inventory WHERE staffId = :staffId")
    suspend fun getVanInventory(staffId: String): List<com.example.data.model.VanInventoryEntity>

    @Query("SELECT * FROM van_inventory")
    fun getAllVanInventoryFlow(): Flow<List<com.example.data.model.VanInventoryEntity>>

    @Query("SELECT * FROM van_inventory")
    suspend fun getAllVanInventoryList(): List<com.example.data.model.VanInventoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVanInventory(items: List<com.example.data.model.VanInventoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSingleVanInventory(item: com.example.data.model.VanInventoryEntity)

    @Query("UPDATE van_inventory SET trayStock = trayStock - :trays, pieceStock = pieceStock - :pieces, updatedAt = :timestamp WHERE staffId = :staffId AND productId = :productId")
    suspend fun deductVanStock(staffId: String, productId: String, trays: Int, pieces: Int, timestamp: Long = System.currentTimeMillis()): Int

    @Query("UPDATE van_inventory SET trayStock = 0, pieceStock = 0, updatedAt = :timestamp WHERE staffId = :staffId")
    suspend fun clearVanInventory(staffId: String, timestamp: Long = System.currentTimeMillis())
}

@Dao
interface CashCollectionDao {
    @Query("SELECT * FROM cash_collections ORDER BY timestamp DESC")
    fun getAllCollectionsFlow(): Flow<List<com.example.data.model.CashCollectionEntity>>

    @Query("SELECT * FROM cash_collections ORDER BY timestamp DESC")
    suspend fun getAllCollectionsList(): List<com.example.data.model.CashCollectionEntity>

    @Query("SELECT * FROM cash_collections WHERE staffId = :staffId ORDER BY timestamp DESC")
    fun getCollectionsForStaffFlow(staffId: String): Flow<List<com.example.data.model.CashCollectionEntity>>

    @Query("SELECT * FROM cash_collections WHERE collectionDate = :date ORDER BY timestamp DESC")
    fun getCollectionsByDateFlow(date: String): Flow<List<com.example.data.model.CashCollectionEntity>>

    @Query("SELECT * FROM cash_collections WHERE id = :id LIMIT 1")
    suspend fun getCollectionById(id: String): com.example.data.model.CashCollectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: com.example.data.model.CashCollectionEntity)

    @Query("UPDATE cash_collections SET isSyncedToSupabase = 1 WHERE id = :id")
    suspend fun markSynced(id: String)
}


