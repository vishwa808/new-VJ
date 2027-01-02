package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.sheets.GoogleSheetsSyncRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CollectionMigrationProgress(
    val collectionName: String,
    val localCount: Int = 0,
    val uploadedCount: Int = 0,
    val skippedRemoteNewerCount: Int = 0,
    val failedCount: Int = 0,
    val status: String = "PENDING", // PENDING, RUNNING, DONE, FAILED, SKIPPED
    val lastError: String? = null
)

data class CollectionMigrationPreview(
    val collectionName: String,
    val localCount: Int = 0,
    val newToUploadCount: Int = 0,
    val matchingUpToDateCount: Int = 0,
    val conflictingCount: Int = 0
)

data class CloudMigrationPreviewSummary(
    val collections: List<CollectionMigrationPreview> = emptyList(),
    val totalLocal: Int = 0,
    val totalNewToUpload: Int = 0,
    val totalMatchingUpToDate: Int = 0,
    val totalConflicting: Int = 0,
    val checkedAtMs: Long = System.currentTimeMillis()
)

data class CloudMigrationState(
    val isRunning: Boolean = false,
    val totalUploaded: Int = 0,
    val totalSkippedRemoteNewer: Int = 0,
    val totalFailed: Int = 0,
    val completedCollections: Int = 0,
    val totalCollections: Int = 0,
    val currentCollection: String = "",
    val collections: List<CollectionMigrationProgress> = emptyList(),
    val errorMessage: String? = null,
    val completedAtMs: Long? = null
)

/**
 * Admin-only one-time (and idempotently re-runnable / retryable) Local Room -> Cloud Firestore
 * migration utility. Uploads existing local Room records that are missing in Cloud Firestore
 * (preserving newer remote documents where timestamps exist) without double-deducting stock.
 */
class CloudMigrationManager(
    private val context: Context,
    private val database: AppDatabase,
    private val firestoreSyncManager: FirestoreSyncManager,
    private val googleSheetsRepository: GoogleSheetsSyncRepository? = null
) {
    private val tag = "CloudMigrationManager"
    private val _state = MutableStateFlow(CloudMigrationState())
    val state: StateFlow<CloudMigrationState> = _state.asStateFlow()

    @androidx.annotation.VisibleForTesting
    internal var previewRemoteTimestampProvider: (suspend (collectionName: String) -> Map<String, Long>)? = null

    @androidx.annotation.VisibleForTesting
    internal var verifiedAdminOverrideForTest: (() -> Result<Boolean>)? = null

    private suspend fun verifyVerifiedAdminAccess(isAdminCaller: Boolean): Result<Unit> {
        verifiedAdminOverrideForTest?.let { override ->
            val res = override()
            if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: SecurityException("Verified Admin access check failed."))
            return if (res.getOrDefault(false)) {
                Result.success(Unit)
            } else {
                Result.failure(SecurityException("Only a verified Admin Google account can run Local-to-Cloud migration."))
            }
        }
        val appContext = context.applicationContext
        val firebaseReady = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)
        if (!firebaseReady || isPlaceholderGoogleServices(appContext)) {
            return Result.failure(
                IllegalStateException("Real Firebase configuration (app/google-services.json) is required before migrating to Cloud Firestore.")
            )
        }
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val uid = currentUser?.uid?.takeIf { it.isNotBlank() }
        if (currentUser == null || uid == null || !currentUser.isEmailVerified) {
            return Result.failure(
                SecurityException("Sign in with a verified Admin Google account before running Local-to-Cloud migration.")
            )
        }
        if (isAdminCaller) return Result.success(Unit)

        val email = currentUser.email.orEmpty().trim().lowercase()
        val claims = runCatching { currentUser.getIdToken(false).await().claims }.getOrDefault(emptyMap())
        val claimRole = claims["role"]?.toString()?.trim()?.lowercase()
        val isClaimAdmin = (claims["admin"] as? Boolean) == true || claimRole == "admin"
        if (isClaimAdmin) return Result.success(Unit)

        val dual = firestoreSyncManager.fetchSelfDirectoryRecordsFromServer(email)
        val merged = com.example.ui.auth.FirebaseAuthRoleResolver.mergeDirectoryRecords(
            dual.authorizedEmail.record,
            dual.userProfile.record
        )
        return if (merged != null && merged.isActive && merged.role == com.example.data.model.UserRole.ADMIN) {
            Result.success(Unit)
        } else {
            Result.failure(SecurityException("Only an active directory Admin can preview or run Local-to-Cloud migration."))
        }
    }

    /**
     * Read-only dry-run inspection comparing all local Room collections against Cloud Firestore
     * without writing any documents.
     */
    suspend fun previewLocalToCloudMigration(
        isAdminCaller: Boolean = false
    ): Result<CloudMigrationPreviewSummary> = withContext(Dispatchers.IO) {
        val gate = verifyVerifiedAdminAccess(isAdminCaller)
        if (gate.isFailure) {
            return@withContext Result.failure(gate.exceptionOrNull() ?: SecurityException("Admin access verification failed."))
        }
        try {
            if (previewRemoteTimestampProvider == null) {
                firestoreSyncManager.ensureNetworkEnabled()
            }
            suspend fun remoteTimestamps(
                collectionName: String,
                tsField: String = "updatedAt",
                longField: String = "updatedAtLong"
            ): Map<String, Long> {
                previewRemoteTimestampProvider?.let { provider ->
                    return provider(collectionName)
                }
                val docs = firestoreSyncManager.db.collection(collectionName).get().await().documents
                return docs.associate { doc ->
                    doc.id to extractTimestampMillis(doc, tsField, longField)
                }
            }

            fun classifySimpleIds(collectionName: String, localIds: List<String>, remoteIds: Set<String>): CollectionMigrationPreview {
                var newCount = 0
                var matchingCount = 0
                for (id in localIds) {
                    if (id in remoteIds) matchingCount++ else newCount++
                }
                return CollectionMigrationPreview(
                    collectionName = collectionName,
                    localCount = localIds.size,
                    newToUploadCount = newCount,
                    matchingUpToDateCount = matchingCount,
                    conflictingCount = 0
                )
            }

            fun classifyWithTimestamps(
                collectionName: String,
                localEntries: List<Pair<String, Long>>,
                remoteTsMap: Map<String, Long>,
                requirePositiveLocalTsForNewer: Boolean = false
            ): CollectionMigrationPreview {
                var newCount = 0
                var matchingCount = 0
                var conflictCount = 0
                for ((id, localTs) in localEntries) {
                    val remoteTs = remoteTsMap[id]
                    if (remoteTs == null) {
                        newCount++
                    } else if (remoteTs >= localTs || (requirePositiveLocalTsForNewer && localTs <= 0L)) {
                        matchingCount++
                    } else {
                        conflictCount++
                    }
                }
                return CollectionMigrationPreview(
                    collectionName = collectionName,
                    localCount = localEntries.size,
                    newToUploadCount = newCount,
                    matchingUpToDateCount = matchingCount,
                    conflictingCount = conflictCount
                )
            }

            val staffIds = database.userDao().getAllUsersList().filter { it.email.isNotBlank() }.map { it.id }
            val catIds = database.arokyaCategoryDao().getAllCategoriesList().map { it.id }
            val products = database.productDao().getAllProductsList()
                .filterNot { it.id.startsWith("PROD-ARO-") || it.id.startsWith("PROD-HAT-") }
            val shops = database.shopDao().getAllShopsList()
            val supplierIds = database.arokyaSupplierDao().getAllSuppliersList().map { it.id }
            val orders = database.orderDao().getAllOrdersList()
            val customerOrders = database.customerOrderDao().getAllOrdersList()
            val dispatches = database.vanDispatchDao().getAllDispatchesList()
            val vanInv = database.vanDispatchDao().getAllVanInventoryList()
            val cashIds = database.cashCollectionDao().getAllCollectionsList().map { it.id }
            val closingIds = database.dailyClosingDao().getAllClosingsList().map { it.id }
            val replacementIds = database.returnReplacementDao().getAllReplacementsList().map { it.id }
            val purchaseIds = database.arokyaPurchaseDao().getAllPurchasesList().map { it.id }

            val previews = listOf(
                classifySimpleIds("staff_directory", staffIds, remoteTimestamps("staff_directory").keys),
                classifySimpleIds("arokya_categories", catIds, remoteTimestamps("arokya_categories").keys),
                classifyWithTimestamps(
                    collectionName = "products",
                    localEntries = products.map { it.id to it.updatedAt },
                    remoteTsMap = remoteTimestamps("products", "updatedAt", "updatedAtMillis"),
                    requirePositiveLocalTsForNewer = true
                ),
                classifyWithTimestamps(
                    collectionName = "shops",
                    localEntries = shops.map { it.id to it.createdAt },
                    remoteTsMap = remoteTimestamps("shops", "createdAt", "createdAtLong")
                ),
                classifySimpleIds("arokya_suppliers", supplierIds, remoteTimestamps("arokya_suppliers").keys),
                classifyWithTimestamps(
                    collectionName = "orders",
                    localEntries = orders.map { it.id to it.createdAt },
                    remoteTsMap = remoteTimestamps("orders", "updatedAt", "createdAtLong")
                ),
                classifyWithTimestamps(
                    collectionName = "customer_orders",
                    localEntries = customerOrders.map { it.effectiveRemoteDocId to it.updatedAt },
                    remoteTsMap = remoteTimestamps("customer_orders", "updatedAt", "updatedAtLong")
                ),
                classifySimpleIds("van_dispatches", dispatches.map { it.id }, remoteTimestamps("van_dispatches").keys),
                classifyWithTimestamps(
                    collectionName = "van_inventory",
                    localEntries = vanInv.map { "${it.staffId}__${it.productId}" to it.updatedAt },
                    remoteTsMap = remoteTimestamps("van_inventory", "updatedAt", "updatedAtLong")
                ),
                classifySimpleIds("cash_collections", cashIds, remoteTimestamps("cash_collections").keys),
                classifySimpleIds("daily_closings", closingIds, remoteTimestamps("daily_closings").keys),
                classifySimpleIds("return_replacements", replacementIds, remoteTimestamps("return_replacements").keys),
                classifySimpleIds("arokya_purchases", purchaseIds, remoteTimestamps("supplier_inward_purchases").keys)
            )

            Result.success(
                CloudMigrationPreviewSummary(
                    collections = previews,
                    totalLocal = previews.sumOf { it.localCount },
                    totalNewToUpload = previews.sumOf { it.newToUploadCount },
                    totalMatchingUpToDate = previews.sumOf { it.matchingUpToDateCount },
                    totalConflicting = previews.sumOf { it.conflictingCount },
                    checkedAtMs = System.currentTimeMillis()
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun migrateAllLocalToCloud(
        retryFailedOnly: Boolean = false,
        actorEmail: String = "",
        isAdminCaller: Boolean = false
    ): CloudMigrationState = withContext(Dispatchers.IO) {
        val gate = verifyVerifiedAdminAccess(isAdminCaller)
        if (gate.isFailure) {
            val blocked = CloudMigrationState(
                isRunning = false,
                errorMessage = gate.exceptionOrNull()?.message
                    ?: "Only a verified Admin Google account can run Local-to-Cloud migration.",
                completedAtMs = System.currentTimeMillis()
            )
            _state.value = blocked
            return@withContext blocked
        }
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty().ifBlank { "ADMIN" }
        val appContext = context.applicationContext

        val allSteps = listOf(
            "staff_directory",
            "arokya_categories",
            "products",
            "shops",
            "arokya_suppliers",
            "orders",
            "customer_orders",
            "van_dispatches",
            "van_inventory",
            "cash_collections",
            "daily_closings",
            "return_replacements",
            "arokya_purchases",
            "google_sheets_orders"
        )

        val previousByCol = _state.value.collections.associateBy { it.collectionName }
        val stepsToRun = if (retryFailedOnly && previousByCol.isNotEmpty()) {
            allSteps.filter { name ->
                val prev = previousByCol[name]
                prev == null || prev.status == "FAILED" || prev.failedCount > 0
            }.ifEmpty { allSteps }
        } else {
            allSteps
        }

        val progressMap = linkedMapOf<String, CollectionMigrationProgress>()
        for (name in allSteps) {
            val prev = previousByCol[name]
            progressMap[name] = if (retryFailedOnly && prev != null && name !in stepsToRun) {
                prev
            } else {
                CollectionMigrationProgress(collectionName = name, status = "PENDING")
            }
        }

        fun publishState(running: Boolean, current: String, errorMsg: String? = null, completedAt: Long? = null): CloudMigrationState {
            val list = allSteps.mapNotNull { progressMap[it] }
            val next = CloudMigrationState(
                isRunning = running,
                totalUploaded = list.sumOf { it.uploadedCount },
                totalSkippedRemoteNewer = list.sumOf { it.skippedRemoteNewerCount },
                totalFailed = list.sumOf { it.failedCount },
                completedCollections = list.count { it.status == "DONE" || it.status == "SKIPPED" || it.status == "FAILED" },
                totalCollections = allSteps.size,
                currentCollection = current,
                collections = list,
                errorMessage = errorMsg,
                completedAtMs = completedAt
            )
            _state.value = next
            return next
        }

        publishState(running = true, current = stepsToRun.firstOrNull().orEmpty())

        firestoreSyncManager.ensureNetworkEnabled()
        val db = firestoreSyncManager.db
        val cashClosingRepo = FirestoreCashClosingRepository(appContext)

        for (step in stepsToRun) {
            val baseProgress = progressMap[step] ?: CollectionMigrationProgress(collectionName = step)
            progressMap[step] = baseProgress.copy(status = "RUNNING", lastError = null)
            publishState(running = true, current = step)

            val stepProgress = try {
                when (step) {
                    "staff_directory" -> migrateStaffDirectory(db)
                    "arokya_categories" -> migrateCategories(db)
                    "products" -> migrateProducts(db)
                    "shops" -> migrateShops(db)
                    "arokya_suppliers" -> migrateSuppliers(db)
                    "orders" -> migrateOrders(db)
                    "customer_orders" -> migrateCustomerOrders(db)
                    "van_dispatches" -> migrateVanDispatches(db)
                    "van_inventory" -> migrateVanInventory(db)
                    "cash_collections" -> migrateCashCollections(db)
                    "daily_closings" -> migrateDailyClosings(db, cashClosingRepo)
                    "return_replacements" -> migrateReturnReplacements(db)
                    "arokya_purchases" -> migratePurchases(db, uid)
                    "google_sheets_orders" -> migrateOrdersToSheets()
                    else -> CollectionMigrationProgress(collectionName = step, status = "SKIPPED")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(tag, "Migration step $step failed: ${e.message}")
                CollectionMigrationProgress(
                    collectionName = step,
                    failedCount = 1,
                    status = "FAILED",
                    lastError = e.localizedMessage ?: e.message ?: "Migration error"
                )
            }
            progressMap[step] = stepProgress
            publishState(running = true, current = step)
        }

        val finalState = publishState(
            running = false,
            current = "",
            errorMsg = null,
            completedAt = System.currentTimeMillis()
        )
        firestoreSyncManager.logSyncEvent(
            eventType = "CLOUD_MIGRATION",
            source = "FIRESTORE_LIVE",
            details = "Local->Cloud migration by ${actorEmail.ifBlank { "Admin" }}: ${finalState.totalUploaded} uploaded, ${finalState.totalSkippedRemoteNewer} newer in cloud, ${finalState.totalFailed} failed",
            latencyMs = 25L,
            isSuccess = finalState.totalFailed == 0
        )
        finalState
    }

    private suspend fun migrateStaffDirectory(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val localUsers = database.userDao().getAllUsersList().filter { it.email.isNotBlank() }
        if (localUsers.isEmpty()) {
            return CollectionMigrationProgress("staff_directory", 0, 0, 0, 0, "SKIPPED")
        }
        val remoteDocs = db.collection("staff_directory").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (user in localUsers) {
            if (user.id in remoteDocs) {
                skipped++
                continue
            }
            val res = firestoreSyncManager.syncStaffProfileAndEmailToFirestore(user)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "staff_directory",
            localCount = localUsers.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateCategories(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.arokyaCategoryDao().getAllCategoriesList()
        if (local.isEmpty()) return CollectionMigrationProgress("arokya_categories", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("arokya_categories").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (cat in local) {
            if (cat.id in remoteDocs) {
                skipped++
                continue
            }
            val res = firestoreSyncManager.pushCategory(cat)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "arokya_categories",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateProducts(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.productDao().getAllProductsList()
            .filterNot { it.id.startsWith("PROD-ARO-") || it.id.startsWith("PROD-HAT-") }
        if (local.isEmpty()) return CollectionMigrationProgress("products", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("products").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (prod in local) {
            val remote = remoteDocs[prod.id]
            val remoteUpdatedAt = extractTimestampMillis(remote, "updatedAt", "updatedAtMillis")
            if (remote != null && remoteUpdatedAt >= prod.updatedAt && prod.updatedAt > 0L) {
                skipped++
                continue
            }
            val variants = database.productVariantDao().getVariantsForProduct(prod.id)
            val ok = if (variants.isNotEmpty()) {
                firestoreSyncManager.pushProductVariants(prod, variants)
            } else {
                firestoreSyncManager.pushFullProduct(prod).isSuccess
            }
            if (ok) uploaded++ else {
                failed++
                lastErr = "Failed uploading product ${prod.name}"
            }
        }
        return CollectionMigrationProgress(
            collectionName = "products",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateShops(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.shopDao().getAllShopsList()
        if (local.isEmpty()) return CollectionMigrationProgress("shops", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("shops").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (shop in local) {
            val remote = remoteDocs[shop.id]
            val remoteCreatedAt = extractTimestampMillis(remote, "createdAt", "createdAtLong")
            if (remote != null && remoteCreatedAt >= shop.createdAt) {
                skipped++
                continue
            }
            if (firestoreSyncManager.pushShop(shop)) uploaded++ else {
                failed++
                lastErr = "Failed uploading shop ${shop.name}"
            }
        }
        return CollectionMigrationProgress(
            collectionName = "shops",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateSuppliers(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.arokyaSupplierDao().getAllSuppliersList()
        if (local.isEmpty()) return CollectionMigrationProgress("arokya_suppliers", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("arokya_suppliers").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (sup in local) {
            if (sup.id in remoteDocs) {
                skipped++
                continue
            }
            val res = firestoreSyncManager.pushSupplier(sup)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "arokya_suppliers",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateOrders(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.orderDao().getAllOrdersList()
        if (local.isEmpty()) return CollectionMigrationProgress("orders", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("orders").get().await().documents.associateBy { it.id }
        val shopsById = database.shopDao().getAllShopsList().associateBy { it.id }
        val usersById = database.userDao().getAllUsersList().associateBy { it.id }

        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (order in local) {
            val remote = remoteDocs[order.id]
            val remoteTs = extractTimestampMillis(remote, "updatedAt", "createdAtLong")
            if (remote != null && remoteTs >= order.createdAt) {
                skipped++
                continue
            }
            val items = database.orderDao().getItemsForOrder(order.id)
            val route = shopsById[order.shopId]?.route.orEmpty()
                .ifBlank { usersById[order.staffId]?.route.orEmpty() }
            // Use non-deducting pushOrder so already-deducted local orders never subtract cloud stock twice
            val ok = firestoreSyncManager.pushOrder(order, items, route)
            if (ok) uploaded++ else {
                failed++
                lastErr = "Failed uploading order ${order.id}"
            }
        }
        return CollectionMigrationProgress(
            collectionName = "orders",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateCustomerOrders(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.customerOrderDao().getAllOrdersList()
        if (local.isEmpty()) return CollectionMigrationProgress("customer_orders", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("customer_orders").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (order in local) {
            val docId = order.effectiveRemoteDocId
            val remote = remoteDocs[docId]
            val remoteUpdated = extractTimestampMillis(remote, "updatedAt", "updatedAtLong")
            if (remote != null && remoteUpdated >= order.updatedAt) {
                skipped++
                continue
            }
            val res = firestoreSyncManager.pushCustomerOrder(order)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "customer_orders",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateVanDispatches(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.vanDispatchDao().getAllDispatchesList()
        if (local.isEmpty()) return CollectionMigrationProgress("van_dispatches", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("van_dispatches").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (dispatch in local) {
            if (dispatch.id in remoteDocs) {
                skipped++
                continue
            }
            val items = database.vanDispatchDao().getItemsForDispatch(dispatch.id)
            if (items.isEmpty()) {
                skipped++
                continue
            }
            val vanEntries = database.vanDispatchDao().getVanInventory(dispatch.staffId)
            val res = firestoreSyncManager.pushVanDispatchAndInventory(dispatch, items, vanEntries)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "van_dispatches",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateVanInventory(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.vanDispatchDao().getAllVanInventoryList()
        if (local.isEmpty()) return CollectionMigrationProgress("van_inventory", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("van_inventory").get().await().documents.associateBy { it.id }
        val usersById = database.userDao().getAllUsersList().associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null

        val grouped = local.filter { entry ->
            val docId = "${entry.staffId}__${entry.productId}"
            val remote = remoteDocs[docId]
            val remoteTs = extractTimestampMillis(remote, "updatedAt", "updatedAtLong")
            if (remote != null && remoteTs >= entry.updatedAt) {
                skipped++
                false
            } else {
                true
            }
        }.groupBy { it.staffId }

        for ((staffId, entries) in grouped) {
            val route = usersById[staffId]?.route.orEmpty()
            val res = firestoreSyncManager.pushVanInventoryEntries(entries, route = route)
            if (res.isSuccess) uploaded += entries.size else {
                failed += entries.size
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "van_inventory",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateCashCollections(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.cashCollectionDao().getAllCollectionsList()
        if (local.isEmpty()) return CollectionMigrationProgress("cash_collections", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("cash_collections").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (col in local) {
            if (col.id in remoteDocs) {
                skipped++
                continue
            }
            val res = firestoreSyncManager.pushCashCollection(col)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "cash_collections",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateDailyClosings(
        db: com.google.firebase.firestore.FirebaseFirestore,
        cashClosingRepo: FirestoreCashClosingRepository
    ): CollectionMigrationProgress {
        val local = database.dailyClosingDao().getAllClosingsList()
        if (local.isEmpty()) return CollectionMigrationProgress("daily_closings", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("daily_closings").get().await().documents.associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (closing in local) {
            if (closing.id in remoteDocs) {
                skipped++
                continue
            }
            val res = cashClosingRepo.syncDailyClosingToFirestore(closing)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "daily_closings",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateReturnReplacements(db: com.google.firebase.firestore.FirebaseFirestore): CollectionMigrationProgress {
        val local = database.returnReplacementDao().getAllReplacementsList()
        if (local.isEmpty()) return CollectionMigrationProgress("return_replacements", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("return_replacements").get().await().documents.associateBy { it.id }
        val shopsById = database.shopDao().getAllShopsList().associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (rep in local) {
            if (rep.id in remoteDocs) {
                skipped++
                continue
            }
            val route = shopsById[rep.shopId]?.route.orEmpty()
            val res = firestoreSyncManager.pushReturnReplacement(rep, route = route)
            if (res.isSuccess) uploaded++ else {
                failed++
                lastErr = res.exceptionOrNull()?.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "return_replacements",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migratePurchases(
        db: com.google.firebase.firestore.FirebaseFirestore,
        uid: String
    ): CollectionMigrationProgress {
        val local = database.arokyaPurchaseDao().getAllPurchasesList()
        if (local.isEmpty()) return CollectionMigrationProgress("arokya_purchases", 0, 0, 0, 0, "SKIPPED")
        val remoteDocs = db.collection("supplier_inward_purchases").get().await().documents.associateBy { it.id }
        val productsById = database.productDao().getAllProductsList().associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null

        for (invoice in local) {
            if (invoice.id in remoteDocs) {
                skipped++
                continue
            }
            val rawItems = database.arokyaPurchaseDao().getItemsForPurchase(invoice.id)
            if (rawItems.isEmpty() || invoice.totalCratesOrUnits <= 0) {
                skipped++
                continue
            }
            try {
                val safeDate = invoice.invoiceDate.takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                    ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(invoice.createdAt))
                val itemsPayload = rawItems.mapIndexed { idx, itm ->
                    val prod = productsById[itm.productId]
                    val batch = itm.batchNumber.trim().ifBlank { "BCH-${safeDate.replace("-", "")}-${idx + 1}" }
                    mapOf(
                        "productId" to itm.productId,
                        "productName" to itm.productName,
                        "sku" to (prod?.sku ?: itm.productId),
                        "packSize" to itm.packSize,
                        "batchNumber" to batch,
                        "quantityReceived" to itm.quantityReceived.coerceAtLeast(1),
                        "unitType" to "Crates",
                        "unitPurchaseCost" to itm.unitPurchaseCost,
                        "lineTotalCost" to itm.lineTotalCost
                    )
                }
                val safeBatches = invoice.batchSummary.trim().ifBlank {
                    itemsPayload.joinToString(", ") { it["batchNumber"].toString() }
                }.take(400)
                val payload = mutableMapOf<String, Any>(
                    "purchaseId" to invoice.id,
                    "invoiceNumber" to invoice.invoiceNumber.take(128),
                    "supplierId" to invoice.supplierId.take(128),
                    "supplierName" to invoice.supplierName.take(150),
                    "invoiceDate" to safeDate,
                    "batchSummary" to safeBatches,
                    "totalCratesOrUnits" to invoice.totalCratesOrUnits.coerceAtLeast(1),
                    "totalPurchaseCost" to invoice.totalPurchaseCost.coerceAtLeast(0.0),
                    "receivedByAdminId" to invoice.receivedByAdminId.take(128),
                    "receivedByAdminName" to invoice.receivedByAdminName.take(120),
                    "status" to if (invoice.status == "VERIFIED") "VERIFIED" else "RECEIVED_AND_STOCKED",
                    "items" to itemsPayload,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "createdAtLong" to invoice.createdAt,
                    "ownerUid" to uid
                )
                if (invoice.notes.isNotBlank()) {
                    payload["notes"] = invoice.notes.trim().take(500)
                }
                db.collection("supplier_inward_purchases")
                    .document(invoice.id)
                    .set(payload, SetOptions.merge())
                    .await()
                firestoreSyncManager.markServerWrite()
                uploaded++
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                failed++
                lastErr = e.localizedMessage ?: e.message
            }
        }
        return CollectionMigrationProgress(
            collectionName = "arokya_purchases",
            localCount = local.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private suspend fun migrateOrdersToSheets(): CollectionMigrationProgress {
        val sheetsRepo = googleSheetsRepository
            ?: return CollectionMigrationProgress("google_sheets_orders", 0, 0, 0, 0, "SKIPPED")
        if (sheetsRepo.getSheetWebhookUrl().isBlank()) {
            return CollectionMigrationProgress("google_sheets_orders", 0, 0, 0, 0, "SKIPPED")
        }
        val localOrders = database.orderDao().getAllOrdersList()
        if (localOrders.isEmpty()) {
            return CollectionMigrationProgress("google_sheets_orders", 0, 0, 0, 0, "SKIPPED")
        }
        val alreadySynced = sheetsRepo.getSyncedOrderIds()
        val shopsById = database.shopDao().getAllShopsList().associateBy { it.id }
        val usersById = database.userDao().getAllUsersList().associateBy { it.id }
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var lastErr: String? = null
        for (order in localOrders) {
            if (order.id in alreadySynced) {
                skipped++
                continue
            }
            val items = database.orderDao().getItemsForOrder(order.id)
            val route = shopsById[order.shopId]?.route.orEmpty()
                .ifBlank { usersById[order.staffId]?.route.orEmpty() }
            val res = sheetsRepo.postOrderToWebhook(order, items, route)
            if (res.isSuccess && res.getOrNull()?.skipped != true) {
                uploaded++
            } else if (res.isFailure) {
                failed++
                lastErr = res.exceptionOrNull()?.message
            } else {
                skipped++
            }
        }
        return CollectionMigrationProgress(
            collectionName = "google_sheets_orders",
            localCount = localOrders.size,
            uploadedCount = uploaded,
            skippedRemoteNewerCount = skipped,
            failedCount = failed,
            status = if (failed > 0 && uploaded == 0) "FAILED" else "DONE",
            lastError = lastErr
        )
    }

    private fun extractTimestampMillis(
        doc: DocumentSnapshot?,
        tsField: String,
        longField: String
    ): Long {
        if (doc == null || !doc.exists()) return 0L
        val longVal = (doc.get(longField) as? Number)?.toLong()
        if (longVal != null && longVal > 0L) return longVal
        return doc.getTimestamp(tsField)?.toDate()?.time ?: 0L
    }
}
