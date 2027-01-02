package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.firestore.OperationType
import com.example.data.firestore.extractMapList
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.hasVerifiedSignedInUser
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.VanInventoryEntity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/**
 * Repository-layer Firestore real-time SnapshotListener streams using Kotlin callbackFlow.
 *
 * Bridges Firestore `addSnapshotListener` directly to Room persistence (`AgencyRepository`)
 * so Admin Dashboard and Employee workspace screens update immediately when orders are placed
 * or product/van stock changes across any connected device.
 */
class FirestoreLiveSnapshotRepository(
    private val db: FirebaseFirestore,
    private val localRepository: AgencyRepository
) {
    constructor(context: Context, localRepository: AgencyRepository) : this(
        db = FirebaseFirestore.getInstance().apply {
            runCatching {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
            }
        },
        localRepository = localRepository
    )

    private val tag = "FirestoreLiveSnapshot"

    sealed interface LiveSnapshotState<out T> {
        data object Standby : LiveSnapshotState<Nothing>
        data class Live<T>(
            val data: T,
            val isFromCache: Boolean,
            val hasPendingWrites: Boolean,
            val lastSnapshotAtMs: Long
        ) : LiveSnapshotState<T>
        data class Error(val message: String, val path: String) : LiveSnapshotState<Nothing>
    }

    data class OrderSnapshotDelta(
        val syncedOrders: List<Pair<OrderEntity, List<OrderItemEntity>>>,
        val remoteInboundOrders: List<OrderEntity>,
        val isFromCache: Boolean,
        val syncedAtMs: Long
    )

    data class PartialProductUpdate(
        val productId: String,
        val sellingPrice: Double,
        val mrp: Double,
        val purchaseCost: Double?,
        val stockQty: Int?,
        val category: String,
        val updatedAt: Long
    )

    data class ProductSnapshotDelta(
        val fullProducts: List<ProductEntity>,
        val partialUpdates: List<PartialProductUpdate>,
        val variantsByProduct: Map<String, List<ProductVariantEntity>>,
        val removedProductIds: List<String>,
        val isFromCache: Boolean,
        val syncedAtMs: Long
    )

    data class VanInventorySnapshotDelta(
        val entries: List<VanInventoryEntity>,
        val isFromCache: Boolean,
        val syncedAtMs: Long
    )

    private fun isLegacyProductId(productId: String): Boolean =
        productId.startsWith("PROD-ARO-") || productId.startsWith("PROD-HAT-")

    private fun isFirebaseInitialized(): Boolean =
        runCatching {
            val ctx = db.app.applicationContext
            FirebaseApp.getApps(ctx).isNotEmpty() && hasVerifiedSignedInUser(ctx)
        }.getOrDefault(false)

    /**
     * Real-time Firestore SnapshotListener for the `orders` collection.
     * Admin receives all routes; Employees receive orders scoped to their `staffId`.
     */
    fun observeLiveOrdersSnapshot(
        isAdminScope: Boolean,
        scopedStaffId: String
    ): Flow<LiveSnapshotState<OrderSnapshotDelta>> {
        val cleanStaffId = scopedStaffId.trim()
        if (!isFirebaseInitialized() || (!isAdminScope && cleanStaffId.isBlank())) {
            return flowOf(LiveSnapshotState.Standby)
        }

        val limitCount = com.example.data.firestore.FirestoreQueryBounds.historyLimitForScope(isAdminScope)
        val query = if (isAdminScope) {
            db.collection("orders")
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limitCount)
        } else {
            db.collection("orders")
                .whereEqualTo("staffId", cleanStaffId)
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(limitCount)
        }

        return callbackFlow {
            var isInitialSnapshot = true
            val registration = query.addSnapshotListener { snapshots, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, "orders")
                    trySend(
                        LiveSnapshotState.Error(
                            message = error.localizedMessage ?: "Unable to observe live orders",
                            path = "orders"
                        )
                    )
                    return@addSnapshotListener
                }
                if (snapshots != null) {
                    val synced = mutableListOf<Pair<OrderEntity, List<OrderItemEntity>>>()
                    val remoteInbound = mutableListOf<OrderEntity>()
                    for (change in snapshots.documentChanges) {
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            val doc = change.document
                            val isRemoteAddedOrder = !isInitialSnapshot &&
                                change.type == DocumentChange.Type.ADDED &&
                                !doc.metadata.hasPendingWrites()
                            parseOrderDocument(doc)?.let { pair ->
                                synced.add(pair)
                                if (isRemoteAddedOrder) {
                                    remoteInbound.add(pair.first)
                                }
                            }
                        }
                    }
                    isInitialSnapshot = false
                    val now = System.currentTimeMillis()
                    trySend(
                        LiveSnapshotState.Live(
                            data = OrderSnapshotDelta(
                                syncedOrders = synced,
                                remoteInboundOrders = remoteInbound,
                                isFromCache = snapshots.metadata.isFromCache,
                                syncedAtMs = now
                            ),
                            isFromCache = snapshots.metadata.isFromCache,
                            hasPendingWrites = snapshots.metadata.hasPendingWrites(),
                            lastSnapshotAtMs = now
                        )
                    )
                }
            }
            awaitClose {
                registration.remove()
            }
        }
    }

    /**
     * Real-time Firestore SnapshotListener for the shared `products` catalog (stock + rates + variants).
     */
    fun observeLiveProductsSnapshot(): Flow<LiveSnapshotState<ProductSnapshotDelta>> {
        if (!isFirebaseInitialized()) {
            return flowOf(LiveSnapshotState.Standby)
        }

        return callbackFlow {
            val registration = db.collection("products")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) {
                        handleFirestoreError(error, OperationType.LIST, "products")
                        trySend(
                            LiveSnapshotState.Error(
                                message = error.localizedMessage ?: "Unable to observe live products",
                                path = "products"
                            )
                        )
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        val fullProducts = mutableListOf<ProductEntity>()
                        val partialUpdates = mutableListOf<PartialProductUpdate>()
                        val variantsByProduct = mutableMapOf<String, List<ProductVariantEntity>>()
                        val removedIds = mutableListOf<String>()

                        for (change in snapshots.documentChanges) {
                            val doc = change.document
                            val productId = doc.getString("productId") ?: doc.id
                            if (isLegacyProductId(productId)) continue

                            if (change.type == DocumentChange.Type.REMOVED) {
                                removedIds.add(productId)
                                continue
                            }
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                parseProductDocument(doc, fullProducts, partialUpdates, variantsByProduct)
                            }
                        }
                        val now = System.currentTimeMillis()
                        trySend(
                            LiveSnapshotState.Live(
                                data = ProductSnapshotDelta(
                                    fullProducts = fullProducts,
                                    partialUpdates = partialUpdates,
                                    variantsByProduct = variantsByProduct,
                                    removedProductIds = removedIds,
                                    isFromCache = snapshots.metadata.isFromCache,
                                    syncedAtMs = now
                                ),
                                isFromCache = snapshots.metadata.isFromCache,
                                hasPendingWrites = snapshots.metadata.hasPendingWrites(),
                                lastSnapshotAtMs = now
                            )
                        )
                    }
                }
            awaitClose {
                registration.remove()
            }
        }
    }

    /**
     * Real-time Firestore SnapshotListener for per-van `van_inventory` stock updates.
     */
    fun observeLiveVanInventorySnapshot(
        isAdminScope: Boolean,
        scopedStaffId: String
    ): Flow<LiveSnapshotState<VanInventorySnapshotDelta>> {
        val cleanStaffId = scopedStaffId.trim()
        if (!isFirebaseInitialized() || (!isAdminScope && cleanStaffId.isBlank())) {
            return flowOf(LiveSnapshotState.Standby)
        }

        val query = if (isAdminScope) {
            db.collection("van_inventory")
        } else {
            db.collection("van_inventory").whereEqualTo("staffId", cleanStaffId)
        }

        return callbackFlow {
            val registration = query.addSnapshotListener { snapshots, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, "van_inventory")
                    trySend(
                        LiveSnapshotState.Error(
                            message = error.localizedMessage ?: "Unable to observe van inventory",
                            path = "van_inventory"
                        )
                    )
                    return@addSnapshotListener
                }
                if (snapshots != null) {
                    val entries = mutableListOf<VanInventoryEntity>()
                    for (change in snapshots.documentChanges) {
                        if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                            parseVanInventoryDocument(change.document)?.let { entries.add(it) }
                        }
                    }
                    val now = System.currentTimeMillis()
                    trySend(
                        LiveSnapshotState.Live(
                            data = VanInventorySnapshotDelta(
                                entries = entries,
                                isFromCache = snapshots.metadata.isFromCache,
                                syncedAtMs = now
                            ),
                            isFromCache = snapshots.metadata.isFromCache,
                            hasPendingWrites = snapshots.metadata.hasPendingWrites(),
                            lastSnapshotAtMs = now
                        )
                    )
                }
            }
            awaitClose {
                registration.remove()
            }
        }
    }

    /**
     * Persists an incoming `orders` SnapshotListener delta into local Room storage on Dispatchers.IO.
     */
    suspend fun syncOrdersDeltaToRoom(
        delta: OrderSnapshotDelta,
        onNewOrderIngested: suspend (OrderEntity, List<OrderItemEntity>) -> Unit = { _, _ -> },
        onOrderUpdatedIngested: suspend (OrderEntity, List<OrderItemEntity>) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        for ((remoteOrder, remoteItems) in delta.syncedOrders) {
            try {
                val existing = localRepository.getOrderById(remoteOrder.id)
                if (existing == null) {
                    localRepository.upsertStreamedOrder(remoteOrder, remoteItems)
                    onNewOrderIngested(remoteOrder, remoteItems)
                } else if (
                    existing.status != remoteOrder.status ||
                    existing.deliveryStatus != remoteOrder.deliveryStatus ||
                    kotlin.math.abs(existing.cashReceived - remoteOrder.cashReceived) > 0.01
                ) {
                    localRepository.updateOrderStatusAndCash(
                        orderId = remoteOrder.id,
                        status = remoteOrder.status,
                        deliveryStatus = remoteOrder.deliveryStatus,
                        cashReceived = remoteOrder.cashReceived
                    )
                    onOrderUpdatedIngested(remoteOrder, remoteItems)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed syncing streamed order ${remoteOrder.id}: ${e.message}")
            }
        }
    }

    /**
     * Persists an incoming `products` SnapshotListener delta into local Room storage on Dispatchers.IO.
     * Queries Room directly rather than relying on UI-subscribed StateFlows so updates never drop.
     */
    suspend fun syncProductsDeltaToRoom(
        delta: ProductSnapshotDelta,
        inFlightProductIds: Set<String> = emptySet(),
        onProductApplied: suspend (ProductEntity) -> Unit = {},
        onVariantsApplied: suspend (String, List<ProductVariantEntity>) -> Unit = { _, _ -> },
        onProductDeleted: suspend (String) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        for (removedId in delta.removedProductIds) {
            if (removedId in inFlightProductIds) continue
            try {
                localRepository.deleteStreamedProduct(removedId)
                onProductDeleted(removedId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed deleting streamed product $removedId: ${e.message}")
            }
        }

        for (remoteProduct in delta.fullProducts) {
            if (remoteProduct.id in inFlightProductIds) continue
            try {
                val localProd = localRepository.getProductById(remoteProduct.id)
                val shouldApply = localProd == null ||
                    remoteProduct.updatedAt >= localProd.updatedAt ||
                    (localProd.stockQty != remoteProduct.stockQty &&
                        remoteProduct.updatedAt + 10_000L >= localProd.updatedAt)
                if (shouldApply && localProd != remoteProduct) {
                    localRepository.upsertStreamedProduct(remoteProduct)
                    onProductApplied(remoteProduct)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed syncing streamed product ${remoteProduct.id}: ${e.message}")
            }
        }

        for (partial in delta.partialUpdates) {
            if (partial.productId in inFlightProductIds) continue
            try {
                val localProd = localRepository.getProductById(partial.productId) ?: continue
                val hasChanged = localProd.sellingPrice != partial.sellingPrice ||
                    localProd.mrp != partial.mrp ||
                    (partial.purchaseCost != null && localProd.purchaseCost != partial.purchaseCost) ||
                    (partial.stockQty != null && localProd.stockQty != partial.stockQty)
                if (hasChanged) {
                    val isNewerTimestamp = partial.updatedAt >= localProd.updatedAt
                    val isLiveStockDelta = partial.stockQty != null &&
                        localProd.stockQty != partial.stockQty &&
                        (partial.updatedAt + 10_000L >= localProd.updatedAt)
                    if (isNewerTimestamp || isLiveStockDelta) {
                        val effectiveUpdatedAt = maxOf(partial.updatedAt, localProd.updatedAt)
                        val effectiveCost = partial.purchaseCost ?: localProd.purchaseCost
                        val effectiveStock = partial.stockQty ?: localProd.stockQty
                        localRepository.updateProductPricingAndStock(
                            productId = partial.productId,
                            mrp = partial.mrp,
                            sellingPrice = partial.sellingPrice,
                            purchaseCost = effectiveCost,
                            newStock = effectiveStock,
                            updatedAt = effectiveUpdatedAt
                        )
                        if (partial.category.isNotBlank() && localProd.category != partial.category) {
                            localRepository.updateProductCategory(partial.productId, partial.category)
                        }
                        onProductApplied(
                            localProd.copy(
                                sellingPrice = partial.sellingPrice,
                                mrp = partial.mrp,
                                purchaseCost = effectiveCost,
                                stockQty = effectiveStock,
                                category = partial.category.ifBlank { localProd.category },
                                updatedAt = effectiveUpdatedAt
                            )
                        )
                    }
                } else if (partial.category.isNotBlank() && localProd.category != partial.category) {
                    localRepository.updateProductCategory(partial.productId, partial.category)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed applying partial product update ${partial.productId}: ${e.message}")
            }
        }

        for ((productId, parsedVariants) in delta.variantsByProduct) {
            if (productId in inFlightProductIds || parsedVariants.isEmpty()) continue
            try {
                localRepository.upsertStreamedVariants(productId, parsedVariants)
                onVariantsApplied(productId, parsedVariants)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed syncing streamed variants for $productId: ${e.message}")
            }
        }
    }

    /**
     * Persists an incoming `van_inventory` SnapshotListener delta into local Room storage on Dispatchers.IO.
     */
    suspend fun syncVanInventoryDeltaToRoom(delta: VanInventorySnapshotDelta) = withContext(Dispatchers.IO) {
        for (entry in delta.entries) {
            try {
                localRepository.upsertStreamedVanInventory(entry)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Failed syncing van inventory ${entry.staffId}/${entry.productId}: ${e.message}")
            }
        }
    }

    companion object {
        fun isConfigured(context: Context): Boolean =
            runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

        fun parseOrderDocument(doc: DocumentSnapshot): Pair<OrderEntity, List<OrderItemEntity>>? {
            return try {
                val orderId = doc.getString("orderId") ?: doc.id
                val shopId = doc.getString("shopId") ?: ""
                val shopName = doc.getString("shopName") ?: ""
                val staffId = doc.getString("staffId") ?: ""
                val staffName = doc.getString("staffName") ?: ""
                val customerType = doc.getString("customerType") ?: "RETAILER"
                val totalPurchaseCost = (doc.get("totalPurchaseCost") as? Number)?.toDouble() ?: 0.0
                val netProfit = (doc.get("netProfit") as? Number)?.toDouble() ?: 0.0
                val totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0
                val totalRetailerMargin = (doc.get("totalRetailerMargin") as? Number)?.toDouble() ?: 0.0
                val paymentMode = doc.getString("paymentMode") ?: "CASH"
                val cashReceived = (doc.get("cashReceived") as? Number)?.toDouble() ?: totalAmount
                val deliveryStatus = doc.getString("deliveryStatus") ?: "DELIVERED"
                val status = doc.getString("status") ?: "CONFIRMED"
                val isLocked = doc.getBoolean("isLocked") ?: true
                val idempotencyKey = doc.getString("idempotencyKey") ?: orderId
                val createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                    ?: (doc.get("createdAtLong") as? Number)?.toLong()
                    ?: System.currentTimeMillis()

                val orderEntity = OrderEntity(
                    id = orderId,
                    shopId = shopId,
                    shopName = shopName,
                    staffId = staffId,
                    staffName = staffName,
                    customerType = customerType,
                    status = status,
                    totalAmount = totalAmount,
                    totalRetailerMargin = totalRetailerMargin,
                    totalPurchaseCost = totalPurchaseCost,
                    netProfit = netProfit,
                    paymentMode = paymentMode,
                    cashReceived = cashReceived,
                    deliveryStatus = deliveryStatus,
                    isLocked = isLocked,
                    idempotencyKey = idempotencyKey,
                    createdAt = createdAt
                )

                val itemsRaw = extractMapList(doc.get("items"))
                val itemEntities = itemsRaw.map { itm ->
                    OrderItemEntity(
                        orderId = orderId,
                        productId = itm["productId"] as? String ?: "",
                        productName = itm["productName"] as? String ?: "",
                        category = itm["category"] as? String ?: "Milk",
                        sku = itm["sku"] as? String ?: "",
                        unit = itm["unit"] as? String ?: "Tray",
                        mrp = (itm["mrp"] as? Number)?.toDouble() ?: 0.0,
                        sellingPrice = (itm["sellingPrice"] as? Number)?.toDouble() ?: 0.0,
                        quantity = (itm["quantity"] as? Number)?.toInt() ?: 1,
                        qtyPieces = (itm["qtyPieces"] as? Number)?.toInt() ?: 0,
                        lineTotal = (itm["lineTotal"] as? Number)?.toDouble() ?: 0.0,
                        lineRetailerMargin = (itm["lineRetailerMargin"] as? Number)?.toDouble() ?: 0.0,
                        unitPurchaseCost = (itm["unitPurchaseCost"] as? Number)?.toDouble() ?: 0.0,
                        netProfit = (itm["netProfit"] as? Number)?.toDouble() ?: 0.0,
                        variantId = itm["variantId"] as? String,
                        variantName = itm["variantName"] as? String
                    )
                }
                orderEntity to itemEntities
            } catch (e: Exception) {
                Log.e("FirestoreLiveSnapshot", "Error parsing order doc ${doc.id}: ${e.message}")
                null
            }
        }

        fun parseProductDocument(
            doc: DocumentSnapshot,
            fullProducts: MutableList<ProductEntity>,
            partialUpdates: MutableList<PartialProductUpdate>,
            variantsByProduct: MutableMap<String, List<ProductVariantEntity>>
        ) {
            try {
                val productId = doc.getString("productId") ?: doc.id
                val sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble()
                    ?: (doc.get("price") as? Number)?.toDouble()
                    ?: return
                val mrp = (doc.get("mrp") as? Number)?.toDouble() ?: sellingPrice
                val purchaseCost = (doc.get("purchaseCost") as? Number)?.toDouble()
                val stockQty = (doc.get("stockQty") as? Number)?.toInt()
                    ?: (doc.get("stockCount") as? Number)?.toInt()
                val updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                    ?: (doc.get("updatedAtMillis") as? Number)?.toLong()
                    ?: System.currentTimeMillis()

                val incomingName = doc.getString("name")?.trim().orEmpty()
                val incomingCategory = doc.getString("category")?.trim().orEmpty()
                val incomingPackSize = doc.getString("packSize")?.trim().orEmpty()
                val incomingTrayCount = (doc.get("trayCount") as? Number)?.toInt()?.coerceAtLeast(1)
                val incomingSku = doc.getString("sku")?.trim().orEmpty()
                val incomingUnit = doc.getString("unit")?.trim().orEmpty()

                if (incomingName.isNotBlank() && incomingTrayCount != null) {
                    fullProducts.add(
                        ProductEntity(
                            id = productId,
                            name = incomingName,
                            sku = incomingSku.ifBlank { productId },
                            category = incomingCategory.ifBlank { "Milk" },
                            packSize = incomingPackSize,
                            trayCount = incomingTrayCount,
                            unit = incomingUnit.ifBlank {
                                if (incomingPackSize.isNotBlank()) "Tray ($incomingTrayCount x $incomingPackSize)"
                                else "Tray ($incomingTrayCount pcs)"
                            },
                            mrp = mrp,
                            sellingPrice = sellingPrice,
                            purchaseCost = purchaseCost ?: 0.0,
                            stockQty = (stockQty ?: 0).coerceAtLeast(0),
                            updatedAt = updatedAt
                        )
                    )
                } else {
                    partialUpdates.add(
                        PartialProductUpdate(
                            productId = productId,
                            sellingPrice = sellingPrice,
                            mrp = mrp,
                            purchaseCost = purchaseCost,
                            stockQty = stockQty,
                            category = incomingCategory,
                            updatedAt = updatedAt
                        )
                    )
                }

                val variantsRaw = extractMapList(doc.get("variants"))
                if (variantsRaw.isNotEmpty()) {
                    val parsedVariants = variantsRaw.mapNotNull { v ->
                        val vId = v["id"] as? String ?: return@mapNotNull null
                        val vSku = v["sku"] as? String ?: ""
                        val vAttrVal = v["attributeValue"] as? String ?: ""
                        ProductVariantEntity(
                            id = vId,
                            productId = productId,
                            attributeType = v["attributeType"] as? String ?: "Size",
                            attributeValue = vAttrVal,
                            variantName = v["variantName"] as? String ?: vAttrVal,
                            sku = vSku,
                            stockQty = (v["stockQty"] as? Number)?.toInt() ?: 0,
                            priceAdjustment = (v["priceAdjustment"] as? Number)?.toDouble() ?: 0.0,
                            mrpAdjustment = (v["mrpAdjustment"] as? Number)?.toDouble() ?: 0.0,
                            isActive = v["isActive"] as? Boolean ?: true,
                            updatedAt = (v["updatedAt"] as? Number)?.toLong() ?: updatedAt
                        )
                    }
                    if (parsedVariants.isNotEmpty()) {
                        variantsByProduct[productId] = parsedVariants
                    }
                }
            } catch (e: Exception) {
                Log.e("FirestoreLiveSnapshot", "Error parsing product doc ${doc.id}: ${e.message}")
            }
        }

        fun parseVanInventoryDocument(doc: DocumentSnapshot): VanInventoryEntity? {
            return try {
                val staffId = doc.getString("staffId").orEmpty()
                val productId = doc.getString("productId").orEmpty()
                if (staffId.isBlank() || productId.isBlank()) return null
                VanInventoryEntity(
                    staffId = staffId,
                    productId = productId,
                    productName = doc.getString("productName") ?: productId,
                    trayStock = (doc.get("trayStock") as? Number)?.toInt() ?: 0,
                    pieceStock = (doc.get("pieceStock") as? Number)?.toInt() ?: 0,
                    updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                        ?: (doc.get("updatedAtLong") as? Number)?.toLong()
                        ?: System.currentTimeMillis()
                )
            } catch (e: Exception) {
                Log.e("FirestoreLiveSnapshot", "Error parsing van_inventory doc ${doc.id}: ${e.message}")
                null
            }
        }
    }
}
