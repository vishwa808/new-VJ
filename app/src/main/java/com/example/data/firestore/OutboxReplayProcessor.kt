package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.model.ProductVariantEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.repository.AgencyRepository
import com.example.data.repository.PurchaseCartItem
import com.example.data.repository.SyncResult
import com.example.data.service.LiveSyncStatusRegistry
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Process-wide, mutex-serialized Room outbox replay engine shared by
 * [com.example.data.service.LiveSyncForegroundService], [BackgroundOutboxSyncWorker],
 * and [com.example.ui.AgencyViewModel].
 *
 * Room (`Dispatchers.IO`) stays the instant local-first source of truth, while this processor
 * drains queued mutations (`SyncOutboxEntity`) reliably to Firebase Firestore whenever authenticated
 * and online.
 */
object OutboxReplayProcessor {

    private const val TAG = "OutboxReplayProcessor"
    private val flushMutex = Mutex()

    suspend fun flushPendingOutbox(
        context: Context,
        onProductStockReconciled: suspend (productId: String, authoritativeStock: Int) -> Unit = { _, _ -> }
    ): SyncResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val firebaseReady = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        val isPlaceholder = firebaseReady && isPlaceholderGoogleServices(appContext)
        val hasFirebaseUser = firebaseReady && !isPlaceholder && isFirebaseCloudUserSignedIn(appContext)
        val sheetsRepo = GoogleSheetsSyncRepository(appContext)
        val webhookConfigured = sheetsRepo.getSheetWebhookUrl().isNotBlank()

        val database = AppDatabase.getDatabase(appContext)
        val repository = AgencyRepository(database)

        if (!hasFirebaseUser && !webhookConfigured) {
            val pendingCount = runCatching { database.syncOutboxDao().getPendingEvents().size }.getOrDefault(0)
            val statusMessage = when {
                isPlaceholder ->
                    "Placeholder google-services detected ($PLACEHOLDER_FIREBASE_PROJECT_ID). Working offline with local Room ($pendingCount pending)."
                firebaseReady ->
                    if (pendingCount > 0) {
                        "Cloud sync paused: Google sign-in required ($pendingCount record(s) saved locally in Room)"
                    } else {
                        "Cloud sync paused: Google sign-in required"
                    }
                else ->
                    if (pendingCount > 0) {
                        "$pendingCount record(s) queued locally in Room until cloud or Sheet webhook is active"
                    } else {
                        "All VJ local records ready (local-first mode)"
                    }
            }
            return@withContext SyncResult(
                totalProcessed = pendingCount,
                successCount = 0,
                failedCount = pendingCount,
                message = statusMessage
            )
        }

        flushMutex.withLock {
            val syncManager = if (hasFirebaseUser) {
                FirestoreSyncManager(appContext).also { it.ensureNetworkEnabled() }
            } else {
                null
            }
            val cashClosingRepo = if (hasFirebaseUser) {
                FirestoreCashClosingRepository(appContext)
            } else {
                null
            }

            var sawPermissionDenied = false
            var sawHtmlWebhookResponse = false

            val result = repository.syncPendingOutbox { event ->
                var firestoreFailure: Throwable? = null
                if (syncManager != null && cashClosingRepo != null) {
                    val fsRes = replayEvent(
                        event = event,
                        repository = repository,
                        syncManager = syncManager,
                        cashClosingRepo = cashClosingRepo,
                        onProductStockReconciled = onProductStockReconciled
                    )
                    if (fsRes.isFailure) {
                        val err = fsRes.exceptionOrNull()
                        val isPermissionDenied = isPermissionDeniedError(err)
                        if (isPermissionDenied) {
                            sawPermissionDenied = true
                            Log.w(TAG, "Firestore PERMISSION_DENIED on ${event.eventType}: ${err?.message}")
                        }
                        if (isPermissionDenied && webhookConfigured) {
                            Log.w(TAG, "Firestore PERMISSION_DENIED on ${event.eventType}; continuing with Apps Script webhook")
                        } else {
                            firestoreFailure = err ?: IllegalStateException("Firestore sync failed")
                        }
                    }
                }

                val webhookRes = sheetsRepo.postOutboxEventToWebhook(event, repository)
                if (webhookRes.isFailure) {
                    val webhookErr = webhookRes.exceptionOrNull()
                    if (webhookErr is com.example.data.sheets.AppsScriptHtmlResponseException) {
                        sawHtmlWebhookResponse = true
                    }
                    return@syncPendingOutbox Result.failure(
                        webhookErr ?: IllegalStateException("Apps Script webhook sync failed")
                    )
                }

                if (firestoreFailure != null) {
                    Result.failure(firestoreFailure)
                } else {
                    Result.success(Unit)
                }
            }

            val enrichedResult = when {
                sawPermissionDenied -> result.copy(
                    message = "Cloud Firestore PERMISSION_DENIED: verify authorized Google account and deployed firestore.rules."
                )
                sawHtmlWebhookResponse -> result.copy(
                    message = com.example.data.sheets.AppsScriptHtmlResponseException.HTML_RESPONSE_ERROR_MESSAGE
                )
                else -> result
            }

            // Do not schedule background retry loops on deterministic auth/config failures
            if (enrichedResult.failedCount > 0 && !sawPermissionDenied && !sawHtmlWebhookResponse) {
                BackgroundOutboxSyncWorker.enqueueConnectedFlush(appContext)
            }
            enrichedResult
        }
    }

    internal suspend fun replayEvent(
        event: SyncOutboxEntity,
        repository: AgencyRepository,
        syncManager: FirestoreSyncManager,
        cashClosingRepo: FirestoreCashClosingRepository,
        onProductStockReconciled: suspend (productId: String, authoritativeStock: Int) -> Unit = { _, _ -> }
    ): Result<Unit> {
        return try {
            val json = runCatching { JSONObject(event.payloadJson) }.getOrNull() ?: JSONObject()
            when (event.eventType) {
                "PRICE_UPDATED" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    val prod = repository.getProductById(prodId) ?: return Result.success(Unit)
                    val newPrice = json.optDouble("newPrice", prod.sellingPrice)
                    val newMrp = if (json.has("mrp")) json.optDouble("mrp", prod.mrp) else null
                    val newCost = if (json.has("purchaseCost")) json.optDouble("purchaseCost", prod.purchaseCost) else null
                    syncManager.commitPriceUpdateTransaction(
                        product = prod,
                        newSellingPrice = newPrice,
                        newMrp = newMrp,
                        newPurchaseCost = newCost,
                        idempotencyKey = event.idempotencyKey
                    ).map { authStock ->
                        repository.reconcileProductStockFromCloud(prodId, authStock, System.currentTimeMillis())
                        onProductStockReconciled(prodId, authStock)
                    }
                }
                "RESTOCK_INVENTORY" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    val prod = repository.getProductById(prodId) ?: return Result.success(Unit)
                    val deltaQty = json.optInt("deltaQty", 0)
                    val newPrice = if (json.has("newPrice")) json.optDouble("newPrice") else null
                    val newMrp = if (json.has("mrp")) json.optDouble("mrp") else null
                    val newCost = if (json.has("purchaseCost")) json.optDouble("purchaseCost") else null
                    LiveSyncStatusRegistry.inFlightProductIds.add(prodId)
                    try {
                        syncManager.commitStockDeltaTransaction(
                            product = prod,
                            deltaCrates = deltaQty,
                            newSellingPrice = newPrice,
                            newMrp = newMrp,
                            newPurchaseCost = newCost,
                            idempotencyKey = event.idempotencyKey
                        ).map { authStock ->
                            repository.reconcileProductStockFromCloud(prodId, authStock, System.currentTimeMillis())
                            onProductStockReconciled(prodId, authStock)
                        }
                    } finally {
                        LiveSyncStatusRegistry.inFlightProductIds.remove(prodId)
                    }
                }
                "STOCK_OVERWRITE" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    val prod = repository.getProductById(prodId) ?: return Result.success(Unit)
                    val newStock = json.optInt("newStock", prod.stockQty)
                    val newPrice = if (json.has("newPrice")) json.optDouble("newPrice") else null
                    val newMrp = if (json.has("mrp")) json.optDouble("mrp") else null
                    val newCost = if (json.has("purchaseCost")) json.optDouble("purchaseCost") else null
                    LiveSyncStatusRegistry.inFlightProductIds.add(prodId)
                    try {
                        syncManager.commitAbsoluteStockOverrideTransaction(
                            product = prod,
                            absoluteStockQty = newStock,
                            newSellingPrice = newPrice,
                            newMrp = newMrp,
                            newPurchaseCost = newCost,
                            idempotencyKey = event.idempotencyKey
                        ).map { authStock ->
                            repository.reconcileProductStockFromCloud(prodId, authStock, System.currentTimeMillis())
                            onProductStockReconciled(prodId, authStock)
                        }
                    } finally {
                        LiveSyncStatusRegistry.inFlightProductIds.remove(prodId)
                    }
                }
                "VARIANT_SAVED", "VARIANT_STOCK_ADJUSTED", "VARIANT_DELETED" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    val variantId = json.optString("variantId")
                    val parent = repository.getProductById(prodId) ?: return Result.success(Unit)
                    val allForProduct = repository.getVariantsForProduct(prodId)
                    LiveSyncStatusRegistry.inFlightProductIds.add(prodId)
                    try {
                        val txRes = when (event.eventType) {
                            "VARIANT_SAVED" -> {
                                val variant = repository.getVariantById(variantId)
                                    ?: ProductVariantEntity(
                                        id = variantId,
                                        productId = prodId,
                                        attributeType = json.optString("attributeType", "Size"),
                                        attributeValue = json.optString("attributeValue", ""),
                                        variantName = json.optString("variantName", ""),
                                        sku = json.optString("sku", ""),
                                        stockQty = json.optInt("stockQty", 0),
                                        priceAdjustment = json.optDouble("priceAdjustment", 0.0),
                                        mrpAdjustment = json.optDouble("mrpAdjustment", 0.0),
                                        isActive = json.optBoolean("isActive", true),
                                        updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
                                    )
                                syncManager.commitVariantMutationTransaction(
                                    product = parent,
                                    mutationType = VariantMutationType.UPSERT,
                                    variant = variant,
                                    localFallbackVariants = allForProduct,
                                    idempotencyKey = event.idempotencyKey
                                )
                            }
                            "VARIANT_STOCK_ADJUSTED" -> {
                                val deltaQty = json.optInt("deltaQty", 0)
                                val variant = repository.getVariantById(variantId)
                                syncManager.commitVariantMutationTransaction(
                                    product = parent,
                                    mutationType = VariantMutationType.ADJUST_DELTA,
                                    variant = variant,
                                    variantId = variantId,
                                    deltaQty = deltaQty,
                                    localFallbackVariants = allForProduct,
                                    idempotencyKey = event.idempotencyKey
                                )
                            }
                            else -> syncManager.commitVariantMutationTransaction(
                                product = parent,
                                mutationType = VariantMutationType.DELETE,
                                variantId = variantId,
                                localFallbackVariants = allForProduct,
                                idempotencyKey = event.idempotencyKey
                            )
                        }
                        txRes.map { (totalStock, mergedVariants) ->
                            repository.reconcileVariantsFromCloud(prodId, totalStock, mergedVariants)
                            onProductStockReconciled(prodId, totalStock)
                        }
                    } finally {
                        LiveSyncStatusRegistry.inFlightProductIds.remove(prodId)
                    }
                }
                "AROKYA_PURCHASE_RECEIVED" -> {
                    val purchaseId = json.optString("purchaseId").ifBlank { event.entityId }
                    val invoice = repository.getPurchaseById(purchaseId) ?: return Result.success(Unit)
                    val rawItems = repository.getPurchaseItems(purchaseId)
                    val cartItems = rawItems.mapNotNull { itm ->
                        val prod = repository.getProductById(itm.productId) ?: return@mapNotNull null
                        PurchaseCartItem(
                            product = prod,
                            quantityCrates = itm.quantityReceived,
                            unitPurchaseCost = itm.unitPurchaseCost,
                            batchNumber = itm.batchNumber
                        )
                    }
                    if (cartItems.isEmpty()) return Result.success(Unit)
                    val distinctIds = cartItems.map { it.product.id }.toSet()
                    LiveSyncStatusRegistry.inFlightProductIds.addAll(distinctIds)
                    try {
                        syncManager.commitSupplierInwardPurchaseAndInventory(invoice, cartItems)
                            .map { stocks ->
                                val now = System.currentTimeMillis()
                                for ((pId, authStock) in stocks) {
                                    repository.reconcileProductStockFromCloud(pId, authStock, now)
                                    onProductStockReconciled(pId, authStock)
                                }
                            }
                    } finally {
                        LiveSyncStatusRegistry.inFlightProductIds.removeAll(distinctIds)
                    }
                }
                "ORDER_CONFIRMED", "ORDER_CREATED" -> {
                    val orderId = json.optString("orderId").ifBlank { event.entityId }
                    val order = repository.getOrderById(orderId) ?: return Result.success(Unit)
                    val orderItems = repository.getOrderItems(orderId)
                    if (orderItems.isEmpty()) return Result.success(Unit)
                    val resolvedRoute = json.optString("route")
                        .ifBlank { repository.getShopById(order.shopId)?.route.orEmpty() }
                        .ifBlank { repository.getUserById(order.staffId)?.route.orEmpty() }
                    val distinctIds = orderItems.map { it.productId }.distinct()
                    val fallbackProducts = distinctIds.mapNotNull { pId ->
                        repository.getProductById(pId)?.let { pId to it }
                    }.toMap()
                    val fallbackVariants = distinctIds.associateWith { pId ->
                        repository.getVariantsForProduct(pId)
                    }
                    LiveSyncStatusRegistry.inFlightProductIds.addAll(distinctIds)
                    try {
                        syncManager.commitConfirmedOrderWithStockDeduction(
                            order = order,
                            items = orderItems,
                            fallbackProducts = fallbackProducts,
                            fallbackVariants = fallbackVariants,
                            route = resolvedRoute
                        ).map { stocks ->
                            val now = System.currentTimeMillis()
                            for ((pId, authStock) in stocks) {
                                repository.reconcileProductStockFromCloud(pId, authStock, now)
                                onProductStockReconciled(pId, authStock)
                            }
                        }
                    } finally {
                        LiveSyncStatusRegistry.inFlightProductIds.removeAll(distinctIds.toSet())
                    }
                }
                "SHOP_REGISTERED", "SHOP_UPDATED" -> {
                    val shopId = json.optString("shopId").ifBlank { event.entityId }
                    val shop = repository.getShopById(shopId) ?: return Result.success(Unit)
                    if (syncManager.pushShop(shop)) Result.success(Unit)
                    else Result.failure(IllegalStateException("Shop push deferred"))
                }
                "SHOP_DELETED" -> {
                    val shopId = json.optString("shopId").ifBlank { event.entityId }
                    if (shopId.isBlank()) return Result.success(Unit)
                    syncManager.deleteShopInFirestore(shopId)
                }
                "CASH_COLLECTION", "CASH_COLLECTION_CREATED" -> {
                    val collectionId = event.entityId.ifBlank { json.optString("collectionId") }
                    val collection = repository.getCashCollectionById(collectionId) ?: return Result.success(Unit)
                    syncManager.pushCashCollection(collection).onSuccess {
                        repository.markCashCollectionSynced(collection.id)
                    }
                }
                "DAILY_CLOSING_LOCKED", "DAILY_CLOSING_VERIFIED" -> {
                    val closing = repository.getClosingById(event.entityId) ?: return Result.success(Unit)
                    cashClosingRepo.syncDailyClosingToFirestore(closing)
                }
                "VAN_DISPATCH" -> {
                    val dispatchId = json.optString("dispatchId").ifBlank { event.entityId }
                    val dispatch = repository.getDispatchById(dispatchId) ?: return Result.success(Unit)
                    val items = repository.getItemsForDispatch(dispatchId)
                    val vanEntries = repository.getVanInventoryForStaff(dispatch.staffId)
                    syncManager.pushVanDispatchAndInventory(dispatch, items, vanEntries)
                }
                "VAN_INVENTORY_SYNC" -> {
                    val staffId = json.optString("staffId").ifBlank { event.entityId }
                    if (staffId.isBlank()) return Result.success(Unit)
                    val route = json.optString("route")
                    val allEntries = repository.getVanInventoryForStaff(staffId)
                    val prodArr = json.optJSONArray("productIds")
                    val targetIds = buildSet {
                        if (prodArr != null) {
                            for (i in 0 until prodArr.length()) {
                                add(prodArr.optString(i))
                            }
                        }
                    }
                    val filtered = if (targetIds.isEmpty()) allEntries else allEntries.filter { it.productId in targetIds }
                    syncManager.pushVanInventoryEntries(filtered, route = route)
                }
                "REPLACEMENT_REQUESTED" -> {
                    val repId = json.optString("replacementId").ifBlank { event.entityId }
                    val rep = repository.getReplacementById(repId) ?: return Result.success(Unit)
                    val route = json.optString("route").ifBlank {
                        repository.getShopById(rep.shopId)?.route.orEmpty()
                    }
                    syncManager.pushReturnReplacement(rep, route = route)
                }
                "REPLACEMENT_APPROVED" -> {
                    val repId = json.optString("replacementId").ifBlank { event.entityId }
                    val prodId = json.optString("productId")
                    val stockDeducted = json.optInt("stockDeducted", 0)
                    val approvedBy = json.optString("approvedBy", "Admin")
                    val rep = if (repId.isNotBlank()) repository.getReplacementById(repId) else null
                    val route = rep?.let { repository.getShopById(it.shopId)?.route.orEmpty() }.orEmpty()
                    if (prodId.isNotBlank() && stockDeducted > 0) {
                        val prod = repository.getProductById(prodId)
                        if (prod != null) {
                            LiveSyncStatusRegistry.inFlightProductIds.add(prodId)
                            try {
                                val res = syncManager.commitStockDeltaTransaction(
                                    product = prod,
                                    deltaCrates = -stockDeducted,
                                    idempotencyKey = event.idempotencyKey
                                )
                                if (res.isFailure) return res.map { Unit }
                                val authStock = res.getOrThrow()
                                repository.reconcileProductStockFromCloud(prodId, authStock, System.currentTimeMillis())
                                onProductStockReconciled(prodId, authStock)
                            } finally {
                                LiveSyncStatusRegistry.inFlightProductIds.remove(prodId)
                            }
                        }
                    }
                    if (repId.isNotBlank()) {
                        syncManager.updateReturnReplacementDecision(
                            replacementId = repId,
                            status = "APPROVED",
                            approvedBy = approvedBy,
                            stockAdjusted = true,
                            replacementFallback = rep,
                            route = route
                        )
                    } else {
                        Result.success(Unit)
                    }
                }
                "REPLACEMENT_DECISION" -> {
                    val repId = json.optString("replacementId").ifBlank { event.entityId }
                    if (repId.isBlank()) return Result.success(Unit)
                    val rep = repository.getReplacementById(repId)
                    val route = rep?.let { repository.getShopById(it.shopId)?.route.orEmpty() }.orEmpty()
                    syncManager.updateReturnReplacementDecision(
                        replacementId = repId,
                        status = json.optString("status", "REJECTED"),
                        approvedBy = json.optString("approvedBy", "Admin"),
                        stockAdjusted = json.optBoolean("stockAdjusted", false),
                        replacementFallback = rep,
                        route = route
                    )
                }
                "CATEGORY_UPSERT" -> {
                    val catId = json.optString("categoryId").ifBlank { event.entityId }
                    val cat = repository.getCategoryById(catId) ?: return Result.success(Unit)
                    syncManager.pushCategory(cat)
                }
                "CATEGORY_DELETED" -> {
                    val catId = json.optString("categoryId").ifBlank { event.entityId }
                    if (catId.isBlank()) return Result.success(Unit)
                    syncManager.deleteCategoryInFirestore(catId)
                }
                "PRODUCT_CREATED", "PRODUCT_UPDATED", "STOCK_CONVERSION" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    val prod = repository.getProductById(prodId) ?: return Result.success(Unit)
                    syncManager.pushFullProduct(prod)
                }
                "PRODUCT_DELETED" -> {
                    val prodId = json.optString("productId").ifBlank { event.entityId }
                    if (prodId.isBlank()) return Result.success(Unit)
                    syncManager.deleteProductInFirestore(prodId)
                }
                else -> Result.success(Unit)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Outbox event ${event.eventType}/${event.entityId} replay error: ${e.message}")
            Result.failure(e)
        }
    }
}
