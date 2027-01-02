package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.service.CloudSyncTelemetryStore
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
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
import java.util.TreeMap
import java.util.UUID

data class DailySaleRecord(
    val id: String,
    val orderId: String,
    val dateStr: String,
    val shopName: String,
    val totalAmount: Double,
    val cashCollected: Double,
    val paymentMode: String,
    val staffId: String,
    val source: String,
    val createdAtMillis: Long
)

data class DailyExpenseRecord(
    val id: String,
    val dateStr: String,
    val title: String,
    val category: String,
    val amount: Double,
    val staffId: String,
    val staffName: String,
    val paymentMode: String = "CASH",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val syncedToFirestore: Boolean = true
)

data class DailyCashClosingSummary(
    val dateStr: String,
    val totalSales: Double,
    val cashSales: Double,
    val nonCashSales: Double,
    val orderCount: Int,
    val paymentCount: Int,
    val totalExpenses: Double,
    val expenseCount: Int,
    val netCashPosition: Double,
    val isClosed: Boolean,
    val closedExpectedCash: Double? = null,
    val closedActualCountedCash: Double? = null,
    val closingVariance: Double? = null,
    val closedByName: String? = null,
    val expenses: List<DailyExpenseRecord> = emptyList()
)

sealed class CashClosingSummaryUiState {
    data object Loading : CashClosingSummaryUiState()
    data class Success(
        val summaries: List<DailyCashClosingSummary>,
        val totalAggregateSales: Double,
        val totalAggregateExpenses: Double,
        val totalNetCash: Double,
        val isFirestoreLive: Boolean,
        val isGoogleSignedIn: Boolean,
        val lastSyncedAt: Long
    ) : CashClosingSummaryUiState()

    data class Error(
        val message: String,
        val fallbackSummaries: List<DailyCashClosingSummary>,
        val isGoogleSignedIn: Boolean
    ) : CashClosingSummaryUiState()
}

/**
 * Aggregates daily sales (Firestore orders & payments merged cleanly with local Room orders)
 * and daily expenses (Firestore expenses) by yyyy-MM-dd date for the Daily Cash Closing Summary.
 */
class FirestoreCashClosingRepository(private val context: Context) {

    private val tag = "FirestoreCashClosing"

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance().apply {
            runCatching {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                    .build()
            }
        }
    }

    private val _uiState = MutableStateFlow<CashClosingSummaryUiState>(CashClosingSummaryUiState.Loading)
    val uiState: StateFlow<CashClosingSummaryUiState> = _uiState.asStateFlow()

    private val _liveClosings = MutableStateFlow<List<DailyClosingEntity>>(emptyList())
    val liveClosings: StateFlow<List<DailyClosingEntity>> = _liveClosings.asStateFlow()

    var onRemoteClosingsUpdated: ((List<DailyClosingEntity>) -> Unit)? = null

    private var ordersReg: ListenerRegistration? = null
    private var paymentsReg: ListenerRegistration? = null
    private var expensesReg: ListenerRegistration? = null
    private var closingsReg: ListenerRegistration? = null

    private var remoteOrders: List<DailySaleRecord> = emptyList()
    private var remotePayments: List<DailySaleRecord> = emptyList()
    private var remoteExpenses: List<DailyExpenseRecord> = emptyList()
    private var remoteClosings: List<DailyClosingEntity> = emptyList()

    private var localOrders: List<OrderEntity> = emptyList()
    private var localClosings: List<DailyClosingEntity> = emptyList()
    private val localCachedExpenses = mutableListOf<DailyExpenseRecord>()
    private var lastFirestoreError: String? = null
    private var hasReceivedAnySnapshot: Boolean = false
    private var hasServerConfirmedSnapshot: Boolean = false

    fun updateLocalFallback(
        orders: List<OrderEntity>,
        closings: List<DailyClosingEntity>
    ) {
        localOrders = orders
        localClosings = closings
        recomputeSummaryState()
    }

    private fun isFirebaseInitialized(): Boolean =
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    private fun hasVerifiedAuth(): Boolean = hasVerifiedSignedInUser(context)

    private fun requireVerifiedUid(): String? {
        if (!hasVerifiedAuth()) return null
        return runCatching { Firebase.auth.currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun startObserving() {
        stopObserving()
        if (!isFirebaseInitialized() || !hasVerifiedAuth()) {
            lastFirestoreError = null
            hasReceivedAnySnapshot = false
            hasServerConfirmedSnapshot = false
            remoteOrders = emptyList()
            remotePayments = emptyList()
            remoteExpenses = emptyList()
            remoteClosings = emptyList()
            recomputeSummaryState()
            return
        }

        lastFirestoreError = null

        val cleanStaffId = activeScopedStaffId.trim()
        if (!activeIsAdminScope && cleanStaffId.isBlank()) {
            remoteOrders = emptyList()
            remotePayments = emptyList()
            remoteExpenses = emptyList()
            remoteClosings = emptyList()
            recomputeSummaryState()
            return
        }

        val queryLimit = FirestoreQueryBounds.historyLimitForScope(activeIsAdminScope)
        val ordersQuery = if (activeIsAdminScope) {
            db.collection("orders")
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        } else {
            db.collection("orders")
                .whereEqualTo("staffId", cleanStaffId)
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        }
        val paymentsQuery = if (activeIsAdminScope) {
            db.collection("payments")
                .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        } else {
            db.collection("payments")
                .whereEqualTo("staffId", cleanStaffId)
                .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        }
        val expensesQuery = if (activeIsAdminScope) {
            db.collection("expenses")
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        } else {
            db.collection("expenses")
                .whereEqualTo("staffId", cleanStaffId)
                .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        }
        val closingsQuery = if (activeIsAdminScope) {
            db.collection("daily_closings")
                .orderBy("closedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        } else {
            db.collection("daily_closings")
                .whereEqualTo("staffId", cleanStaffId)
                .orderBy("closedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(queryLimit)
        }

        ordersReg = ordersQuery
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleListenerError(error, "orders")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasReceivedAnySnapshot = true
                    if (!snapshot.metadata.isFromCache) {
                        hasServerConfirmedSnapshot = true
                        CloudSyncTelemetryStore.markServerRead(true)
                    }
                    lastFirestoreError = null
                    remoteOrders = snapshot.documents.mapNotNull { doc -> parseOrderSale(doc) }
                    recomputeSummaryState()
                }
            }

        paymentsReg = paymentsQuery
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleListenerError(error, "payments")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasReceivedAnySnapshot = true
                    if (!snapshot.metadata.isFromCache) {
                        hasServerConfirmedSnapshot = true
                        CloudSyncTelemetryStore.markServerRead(true)
                    }
                    lastFirestoreError = null
                    remotePayments = snapshot.documents.mapNotNull { doc -> parsePaymentSale(doc) }
                    recomputeSummaryState()
                }
            }

        expensesReg = expensesQuery
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleListenerError(error, "expenses")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasReceivedAnySnapshot = true
                    if (!snapshot.metadata.isFromCache) {
                        hasServerConfirmedSnapshot = true
                        CloudSyncTelemetryStore.markServerRead(true)
                    }
                    lastFirestoreError = null
                    remoteExpenses = snapshot.documents.mapNotNull { doc -> parseExpense(doc) }
                    recomputeSummaryState()
                }
            }

        closingsReg = closingsQuery
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleListenerError(error, "daily_closings")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    hasReceivedAnySnapshot = true
                    if (!snapshot.metadata.isFromCache) {
                        hasServerConfirmedSnapshot = true
                        CloudSyncTelemetryStore.markServerRead(true)
                    }
                    lastFirestoreError = null
                    val parsed = snapshot.documents.mapNotNull { doc -> parseClosing(doc) }
                    remoteClosings = parsed
                    _liveClosings.value = parsed
                    onRemoteClosingsUpdated?.invoke(parsed)
                    recomputeSummaryState()
                }
            }
    }

    private var activeIsAdminScope: Boolean = false
    private var activeScopedStaffId: String = ""
    private var activeScopedRoute: String = ""

    fun configureScope(isAdminScope: Boolean, scopedStaffId: String, scopedRoute: String) {
        val cleanStaff = scopedStaffId.trim()
        val cleanRoute = scopedRoute.trim()
        val scopeChanged = activeIsAdminScope != isAdminScope ||
            activeScopedStaffId != cleanStaff ||
            activeScopedRoute != cleanRoute
        activeIsAdminScope = isAdminScope
        activeScopedStaffId = cleanStaff
        activeScopedRoute = cleanRoute
        if (scopeChanged) {
            remoteOrders = emptyList()
            remotePayments = emptyList()
            remoteExpenses = emptyList()
            remoteClosings = emptyList()
            recomputeSummaryState()
        }
    }

    fun stopObserving() {
        ordersReg?.remove()
        ordersReg = null
        paymentsReg?.remove()
        paymentsReg = null
        expensesReg?.remove()
        expensesReg = null
        closingsReg?.remove()
        closingsReg = null
    }

    suspend fun refreshOnce(): Result<List<DailyCashClosingSummary>> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized() || !hasVerifiedAuth()) {
            hasReceivedAnySnapshot = false
            hasServerConfirmedSnapshot = false
            recomputeSummaryState()
            val summaries = buildMergedSummaries()
            return@withContext Result.success(summaries)
        }
        val cleanStaffId = activeScopedStaffId.trim()
        if (!activeIsAdminScope && cleanStaffId.isBlank()) {
            recomputeSummaryState()
            return@withContext Result.success(buildMergedSummaries())
        }
        try {
            val queryLimit = FirestoreQueryBounds.historyLimitForScope(activeIsAdminScope)
            val ordersSnap = if (activeIsAdminScope) {
                db.collection("orders")
                    .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            } else {
                db.collection("orders")
                    .whereEqualTo("staffId", cleanStaffId)
                    .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            }
            val paymentsSnap = if (activeIsAdminScope) {
                db.collection("payments")
                    .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            } else {
                db.collection("payments")
                    .whereEqualTo("staffId", cleanStaffId)
                    .orderBy("collectedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            }
            val expensesSnap = if (activeIsAdminScope) {
                db.collection("expenses")
                    .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            } else {
                db.collection("expenses")
                    .whereEqualTo("staffId", cleanStaffId)
                    .orderBy("createdAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            }
            val closingsSnap = if (activeIsAdminScope) {
                db.collection("daily_closings")
                    .orderBy("closedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            } else {
                db.collection("daily_closings")
                    .whereEqualTo("staffId", cleanStaffId)
                    .orderBy("closedAtLong", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(queryLimit).get().await()
            }

            remoteOrders = ordersSnap.documents.mapNotNull { parseOrderSale(it) }
            remotePayments = paymentsSnap.documents.mapNotNull { parsePaymentSale(it) }
            remoteExpenses = expensesSnap.documents.mapNotNull { parseExpense(it) }
            remoteClosings = closingsSnap.documents.mapNotNull { parseClosing(it) }
            hasReceivedAnySnapshot = true
            if (!ordersSnap.metadata.isFromCache || !closingsSnap.metadata.isFromCache) {
                hasServerConfirmedSnapshot = true
                CloudSyncTelemetryStore.markServerRead(true)
            }
            lastFirestoreError = null
            recomputeSummaryState()
            Result.success(buildMergedSummaries())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "orders,payments,expenses,daily_closings")
            lastFirestoreError = e.localizedMessage ?: "Failed to fetch daily cash closing data"
            recomputeSummaryState()
            Result.failure(e)
        }
    }

    suspend fun addExpense(
        dateStr: String,
        title: String,
        category: String,
        amount: Double,
        staffId: String,
        staffName: String,
        paymentMode: String = "CASH",
        notes: String = "",
        route: String = activeScopedRoute
    ): Result<DailyExpenseRecord> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Expense title is required."))
        }
        if (!amount.isFinite() || amount <= 0.0 || amount > 10_000_000.0) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid positive expense amount."))
        }
        val cleanCategory = category.trim().ifBlank { "Other" }
        val cleanMode = paymentMode.trim().uppercase(Locale.US).let {
            if (it in setOf("CASH", "UPI", "BANK")) it else "CASH"
        }
        val cleanRoute = route.trim()
        val now = System.currentTimeMillis()
        val expenseId = "EXP-${dateStr.replace("-", "")}-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}"
        val path = "expenses/$expenseId"
        val firebaseReady = isFirebaseInitialized()
        val uid = requireVerifiedUid()

        val record = DailyExpenseRecord(
            id = expenseId,
            dateStr = dateStr,
            title = cleanTitle,
            category = cleanCategory,
            amount = amount,
            staffId = staffId,
            staffName = staffName,
            paymentMode = cleanMode,
            notes = notes.trim(),
            createdAtMillis = now,
            syncedToFirestore = false
        )

        // Store locally immediately so UI reflects the expense even offline
        localCachedExpenses.removeAll { it.id == expenseId }
        localCachedExpenses.add(record)
        recomputeSummaryState()

        if (!firebaseReady || uid == null) {
            return@withContext Result.failure(
                IllegalStateException("Google Sign-In required to sync expenses to Cloud Firestore")
            )
        }

        return@withContext try {
            val payload = mutableMapOf<String, Any>(
                "expenseId" to expenseId,
                "dateStr" to dateStr,
                "title" to cleanTitle.take(150),
                "category" to cleanCategory.take(60),
                "amount" to amount,
                "staffId" to staffId.take(128),
                "staffName" to staffName.take(120),
                "employeeId" to staffId.take(128),
                "employeeName" to staffName.take(120),
                "paymentMode" to cleanMode,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtLong" to now,
                "ownerUid" to uid
            )
            if (cleanRoute.isNotBlank()) {
                payload["route"] = cleanRoute.take(160)
            }
            if (notes.isNotBlank()) {
                payload["notes"] = notes.trim().take(400)
            }
            db.document(path).set(payload, SetOptions.merge()).await()
            CloudSyncTelemetryStore.markServerWrite()
            val synced = record.copy(syncedToFirestore = true)
            localCachedExpenses.removeAll { it.id == expenseId }
            localCachedExpenses.add(synced)
            recomputeSummaryState()
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            CloudSyncTelemetryStore.markListenerError(
                e.localizedMessage ?: "Failed writing expense",
                extractFirestoreErrorCode(e)
            )
            Result.failure(e)
        }
    }

    suspend fun syncDailyClosingToFirestore(
        closing: DailyClosingEntity,
        route: String = activeScopedRoute
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = requireVerifiedUid()
            ?: return@withContext Result.failure(
                IllegalStateException("Google Sign-In required to sync daily closing to Cloud Firestore")
            )

        val cleanRoute = route.trim()
        val path = "daily_closings/${closing.id}"
        return@withContext try {
            val docRef = db.document(path)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "employeeId" to closing.staffId.take(128),
                    "employeeName" to closing.staffName.take(120),
                    "actualCountedCash" to closing.actualCountedCash,
                    "variance" to closing.variance,
                    "count500" to closing.count500.coerceAtLeast(0),
                    "count200" to closing.count200.coerceAtLeast(0),
                    "count100" to closing.count100.coerceAtLeast(0),
                    "count50" to closing.count50.coerceAtLeast(0),
                    "count20" to closing.count20.coerceAtLeast(0),
                    "count10" to closing.count10.coerceAtLeast(0),
                    "countCoins" to closing.countCoins.coerceAtLeast(0),
                    "isLocked" to closing.isLocked,
                    "handoverStatus" to closing.handoverStatus,
                    "verifiedByAdminId" to closing.verifiedByAdminId,
                    "verifiedByAdminName" to closing.verifiedByAdminName,
                    "verifiedAt" to closing.verifiedAt
                )
                if (closing.notes.isNotBlank()) {
                    updates["notes"] = closing.notes.trim().take(400)
                }
                docRef.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "closingId" to closing.id,
                    "dateStr" to closing.dateStr,
                    "staffId" to closing.staffId,
                    "staffName" to closing.staffName,
                    "employeeId" to closing.staffId.take(128),
                    "employeeName" to closing.staffName.take(120),
                    "totalOrders" to closing.totalOrders,
                    "totalExpectedCash" to closing.totalExpectedCash,
                    "actualCountedCash" to closing.actualCountedCash,
                    "count500" to closing.count500.coerceAtLeast(0),
                    "count200" to closing.count200.coerceAtLeast(0),
                    "count100" to closing.count100.coerceAtLeast(0),
                    "count50" to closing.count50.coerceAtLeast(0),
                    "count20" to closing.count20.coerceAtLeast(0),
                    "count10" to closing.count10.coerceAtLeast(0),
                    "countCoins" to closing.countCoins.coerceAtLeast(0),
                    "variance" to closing.variance,
                    "isLocked" to closing.isLocked,
                    "handoverStatus" to closing.handoverStatus,
                    "verifiedByAdminId" to closing.verifiedByAdminId,
                    "verifiedByAdminName" to closing.verifiedByAdminName,
                    "verifiedAt" to closing.verifiedAt,
                    "closedAt" to FieldValue.serverTimestamp(),
                    "closedAtLong" to closing.closedAt,
                    "ownerUid" to uid
                )
                if (cleanRoute.isNotBlank()) {
                    payload["route"] = cleanRoute.take(160)
                }
                if (closing.notes.isNotBlank()) {
                    payload["notes"] = closing.notes.trim().take(400)
                }
                docRef.set(payload, SetOptions.merge()).await()
            }
            CloudSyncTelemetryStore.markServerWrite()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            CloudSyncTelemetryStore.markListenerError(
                e.localizedMessage ?: "Failed syncing daily closing",
                extractFirestoreErrorCode(e)
            )
            Result.failure(e)
        }
    }

    private fun handleListenerError(error: FirebaseFirestoreException, collection: String) {
        handleFirestoreError(error, OperationType.LIST, collection)
        Log.w(tag, "Firestore listener error on '$collection': ${error.message}")
        val errCode = extractFirestoreErrorCode(error)
        val formatted = when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "PERMISSION_DENIED on $collection: check Firestore rules and account authorization."
            else -> error.localizedMessage ?: "Firestore sync error on $collection"
        }
        lastFirestoreError = formatted
        CloudSyncTelemetryStore.markListenerError(formatted, errCode)
        recomputeSummaryState()
    }

    private fun buildMergedSummaries(): List<DailyCashClosingSummary> {
        val localOrderSales = localOrders.map { order ->
            DailySaleRecord(
                id = order.id,
                orderId = order.id,
                dateStr = formatDateKey(order.createdAt),
                shopName = order.shopName,
                totalAmount = order.totalAmount,
                cashCollected = order.cashReceived,
                paymentMode = order.paymentMode,
                staffId = order.staffId,
                source = "ROOM_ORDER",
                createdAtMillis = order.createdAt
            )
        }

        val mergedOrdersById = LinkedHashMap<String, DailySaleRecord>()
        for (order in localOrderSales) mergedOrdersById[order.orderId] = order
        for (order in remoteOrders) mergedOrdersById[order.orderId] = order

        val mergedExpensesById = LinkedHashMap<String, DailyExpenseRecord>()
        for (exp in localCachedExpenses) mergedExpensesById[exp.id] = exp
        for (exp in remoteExpenses) mergedExpensesById[exp.id] = exp

        val mergedClosingsById = LinkedHashMap<String, DailyClosingEntity>()
        for (cls in localClosings) mergedClosingsById[cls.id] = cls
        for (cls in remoteClosings) mergedClosingsById[cls.id] = cls

        return aggregateDailyCashSummaries(
            orders = mergedOrdersById.values.toList(),
            payments = remotePayments,
            expenses = mergedExpensesById.values.toList(),
            closings = mergedClosingsById.values.toList()
        )
    }

    private fun recomputeSummaryState() {
        val signedInVerified = isFirebaseInitialized() && hasVerifiedAuth()
        val summaries = buildMergedSummaries()
        val totalSales = summaries.sumOf { it.totalSales }
        val totalExpenses = summaries.sumOf { it.totalExpenses }
        val totalNetCash = totalSales - totalExpenses
        val err = lastFirestoreError

        _uiState.value = if (err != null) {
            CashClosingSummaryUiState.Error(
                message = err,
                fallbackSummaries = summaries,
                isGoogleSignedIn = signedInVerified
            )
        } else {
            CashClosingSummaryUiState.Success(
                summaries = summaries,
                totalAggregateSales = totalSales,
                totalAggregateExpenses = totalExpenses,
                totalNetCash = totalNetCash,
                isFirestoreLive = signedInVerified && hasServerConfirmedSnapshot,
                isGoogleSignedIn = signedInVerified,
                lastSyncedAt = System.currentTimeMillis()
            )
        }
    }

    private fun parseOrderSale(doc: DocumentSnapshot): DailySaleRecord? {
        val orderId = doc.getString("orderId") ?: doc.id
        val createdAtMillis = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
            ?: doc.getLong("createdAtLong")
            ?: return null
        val totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0
        val cashReceived = (doc.get("cashReceived") as? Number)?.toDouble() ?: totalAmount
        return DailySaleRecord(
            id = orderId,
            orderId = orderId,
            dateStr = formatDateKey(createdAtMillis),
            shopName = doc.getString("shopName") ?: "",
            totalAmount = totalAmount,
            cashCollected = cashReceived,
            paymentMode = doc.getString("paymentMode") ?: "CASH",
            staffId = doc.getString("staffId") ?: "",
            source = "FIRESTORE_ORDER",
            createdAtMillis = createdAtMillis
        )
    }

    private fun parsePaymentSale(doc: DocumentSnapshot): DailySaleRecord? {
        val paymentId = doc.getString("paymentId") ?: doc.id
        val orderId = doc.getString("orderId") ?: ""
        val collectedMillis = doc.getTimestamp("collectedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time
            ?: doc.getLong("collectedAtLong")
            ?: return null
        val amountCollected = (doc.get("amountCollected") as? Number)?.toDouble() ?: 0.0
        val changeReturned = (doc.get("changeReturned") as? Number)?.toDouble() ?: 0.0
        val netCollected = (amountCollected - changeReturned).coerceAtLeast(0.0)
        return DailySaleRecord(
            id = paymentId,
            orderId = orderId,
            dateStr = formatDateKey(collectedMillis),
            shopName = doc.getString("shopName") ?: "",
            totalAmount = netCollected,
            cashCollected = netCollected,
            paymentMode = "CASH",
            staffId = doc.getString("staffId") ?: "",
            source = "FIRESTORE_PAYMENT",
            createdAtMillis = collectedMillis
        )
    }

    private fun parseExpense(doc: DocumentSnapshot): DailyExpenseRecord? {
        val expenseId = doc.getString("expenseId") ?: doc.id
        val createdMillis = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time
            ?: doc.getLong("createdAtLong")
            ?: System.currentTimeMillis()
        val dateStr = doc.getString("dateStr")?.takeIf { it.isNotBlank() }
            ?: formatDateKey(createdMillis)
        val amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0
        return DailyExpenseRecord(
            id = expenseId,
            dateStr = dateStr,
            title = doc.getString("title") ?: "Route Expense",
            category = doc.getString("category") ?: "Other",
            amount = amount,
            staffId = doc.getString("staffId") ?: "",
            staffName = doc.getString("staffName") ?: "Staff",
            paymentMode = doc.getString("paymentMode") ?: "CASH",
            notes = doc.getString("notes") ?: "",
            createdAtMillis = createdMillis,
            syncedToFirestore = true
        )
    }

    private fun parseClosing(doc: DocumentSnapshot): DailyClosingEntity? {
        val closingId = doc.getString("closingId") ?: doc.id
        val dateStr = doc.getString("dateStr") ?: return null
        val closedMillis = doc.getTimestamp("closedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time
            ?: doc.getLong("closedAtLong")
            ?: System.currentTimeMillis()
        return DailyClosingEntity(
            id = closingId,
            dateStr = dateStr,
            staffId = doc.getString("staffId") ?: doc.getString("employeeId") ?: "",
            staffName = doc.getString("staffName") ?: doc.getString("employeeName") ?: "Staff",
            totalOrders = (doc.get("totalOrders") as? Number)?.toInt() ?: 0,
            totalExpectedCash = (doc.get("totalExpectedCash") as? Number)?.toDouble() ?: 0.0,
            actualCountedCash = (doc.get("actualCountedCash") as? Number)?.toDouble() ?: 0.0,
            variance = (doc.get("variance") as? Number)?.toDouble() ?: 0.0,
            count500 = (doc.get("count500") as? Number)?.toInt() ?: 0,
            count200 = (doc.get("count200") as? Number)?.toInt() ?: 0,
            count100 = (doc.get("count100") as? Number)?.toInt() ?: 0,
            count50 = (doc.get("count50") as? Number)?.toInt() ?: 0,
            count20 = (doc.get("count20") as? Number)?.toInt() ?: 0,
            count10 = (doc.get("count10") as? Number)?.toInt() ?: 0,
            countCoins = (doc.get("countCoins") as? Number)?.toInt() ?: 0,
            notes = doc.getString("notes") ?: "",
            isLocked = doc.getBoolean("isLocked") ?: true,
            closedAt = closedMillis,
            handoverStatus = doc.getString("handoverStatus") ?: "VERIFIED_LOCKED",
            verifiedByAdminId = doc.getString("verifiedByAdminId") ?: "",
            verifiedByAdminName = doc.getString("verifiedByAdminName") ?: "",
            verifiedAt = (doc.get("verifiedAt") as? Number)?.toLong() ?: 0L
        )
    }

    companion object {
        fun formatDateKey(epochMillis: Long): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
        }

        /**
         * Pure aggregation logic grouping orders, standalone settlements, expenses, and closings
         * by yyyy-MM-dd date descending. Avoids double-counting payments that correspond to orders
         * already present in the orders list.
         */
        fun aggregateDailyCashSummaries(
            orders: List<DailySaleRecord>,
            payments: List<DailySaleRecord>,
            expenses: List<DailyExpenseRecord>,
            closings: List<DailyClosingEntity>
        ): List<DailyCashClosingSummary> {
            val allDates = TreeMap<String, Boolean>(compareByDescending { it })
            orders.forEach { allDates[it.dateStr] = true }
            payments.forEach { allDates[it.dateStr] = true }
            expenses.forEach { allDates[it.dateStr] = true }
            closings.forEach { allDates[it.dateStr] = true }

            val orderIdsPresent = orders.map { it.orderId }.filter { it.isNotBlank() }.toSet()

            return allDates.keys.map { date ->
                val dayOrders = orders.filter { it.dateStr == date }
                val standalonePayments = payments.filter { p ->
                    p.dateStr == date && (p.orderId.isBlank() || p.orderId !in orderIdsPresent)
                }
                val dayExpenses = expenses
                    .filter { it.dateStr == date }
                    .sortedByDescending { it.createdAtMillis }
                val dayClosings = closings.filter { it.dateStr == date }

                val orderSalesTotal = com.example.util.CurrencyMath.sumRupees(dayOrders.map { it.totalAmount })
                val standalonePaymentTotal = com.example.util.CurrencyMath.sumRupees(standalonePayments.map { it.totalAmount })
                val totalSales = com.example.util.CurrencyMath.sumRupees(listOf(orderSalesTotal, standalonePaymentTotal))

                val cashSales = com.example.util.CurrencyMath.sumRupees(
                    dayOrders
                        .filter { it.paymentMode.equals("CASH", ignoreCase = true) }
                        .map { it.cashCollected } +
                        standalonePayments.map { it.cashCollected }
                )
                val nonCashSales = com.example.util.CurrencyMath.subtractRupees(totalSales, cashSales).coerceAtLeast(0.0)

                val totalExpenses = com.example.util.CurrencyMath.sumRupees(dayExpenses.map { it.amount })
                val netCash = com.example.util.CurrencyMath.subtractRupees(totalSales, totalExpenses)

                val lockedClosing = dayClosings.maxByOrNull { it.closedAt }

                DailyCashClosingSummary(
                    dateStr = date,
                    totalSales = totalSales,
                    cashSales = cashSales,
                    nonCashSales = nonCashSales,
                    orderCount = dayOrders.size,
                    paymentCount = standalonePayments.size,
                    totalExpenses = totalExpenses,
                    expenseCount = dayExpenses.size,
                    netCashPosition = netCash,
                    isClosed = lockedClosing?.isLocked == true,
                    closedExpectedCash = lockedClosing?.totalExpectedCash,
                    closedActualCountedCash = lockedClosing?.actualCountedCash,
                    closingVariance = lockedClosing?.variance,
                    closedByName = lockedClosing?.staffName,
                    expenses = dayExpenses
                )
            }
        }
    }
}
