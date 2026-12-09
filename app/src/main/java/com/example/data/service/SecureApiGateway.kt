package com.example.data.service

import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.AuditLogEntity
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Result wrapper from Gateway execution.
 */
sealed class GatewayResult<out T> {
    data class Success<out T>(val data: T, val message: String, val auditId: Long? = null) : GatewayResult<T>()
    data class Rejected(val reason: String, val errorCode: String) : GatewayResult<Nothing>()
    data class Error(val cause: Throwable, val message: String) : GatewayResult<Nothing>()
}

/**
 * Result metadata returned for authoritative mutations processed through the gateway.
 */
data class GatewayWriteResult(
    val isFullySynchronized: Boolean,
    val eventId: String,
    val message: String
)

/**
 * VJ AGENCY Secure API Gateway & Unified Service Layer.
 *
 * Responsibilities:
 * 1. Authentication & RBAC Enforcement: Strict boundary between ADMIN and DELIVERY_STAFF.
 * 2. Payload Validation & Invariant Checking.
 * 3. Idempotency Tracking to prevent duplicate writes.
 * 4. Audit Logging in Room SQLite.
 */
class SecureApiGateway(
    private val database: AppDatabase,
    private val repository: AgencyRepository
) {
    private val TAG = "SecureApiGateway"

    // In-memory idempotency cache for fast-path deduplication
    private val processedIdempotencyKeys = ConcurrentHashMap<String, Long>()

    suspend fun executePriceUpdate(
        actor: UserEntity,
        productId: String,
        newMrp: Double,
        newSellingPrice: Double,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): GatewayResult<GatewayWriteResult> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            Log.e(TAG, "RBAC VIOLATION: User ${actor.id} (${actor.name}) attempted to alter price without ADMIN role.")
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only VJ AGENCY administrators can modify product pricing.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }

        if (newSellingPrice <= 0.0) {
            return@withContext GatewayResult.Rejected(
                reason = "Invalid price: Selling price must be greater than zero.",
                errorCode = "ERR_INVALID_PRICE"
            )
        }
        if (newMrp < newSellingPrice) {
            return@withContext GatewayResult.Rejected(
                reason = "Invalid price: MRP (Rs.$newMrp) cannot be lower than Selling Price (Rs.$newSellingPrice).",
                errorCode = "ERR_MRP_BELOW_SELLING"
            )
        }

        if (processedIdempotencyKeys.containsKey(idempotencyKey)) {
            Log.w(TAG, "Idempotent duplicate request intercepted for key: $idempotencyKey")
            return@withContext GatewayResult.Success(
                data = GatewayWriteResult(
                    isFullySynchronized = true,
                    eventId = idempotencyKey,
                    message = "Duplicate request acknowledged (Idempotent)"
                ),
                message = "Price update already committed (Idempotent)"
            )
        }
        processedIdempotencyKeys[idempotencyKey] = System.currentTimeMillis()

        val timestamp = System.currentTimeMillis()
        repository.updateSellingPrice(productId, newSellingPrice, actor)

        val auditLog = AuditLogEntity(
            userId = actor.id,
            userName = actor.name,
            action = "PRICE_UPDATE_AUTHORITATIVE",
            details = "Product: $productId | New Selling Price: Rs.$newSellingPrice | MRP: Rs.$newMrp",
            timestamp = timestamp
        )
        database.auditLogDao().insertLog(auditLog)

        Log.i(TAG, "Authoritative Price Update committed for $productId -> Rs.$newSellingPrice by ${actor.name}")
        GatewayResult.Success(
            data = GatewayWriteResult(
                isFullySynchronized = true,
                eventId = idempotencyKey,
                message = "Price updated in Room & synced to Firestore"
            ),
            message = "Price updated successfully."
        )
    }

    suspend fun executeStockConversion(
        actor: UserEntity,
        productId: String,
        traysToConvert: Int,
        reason: String
    ): GatewayResult<Boolean> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only administrators may authorize stock unit conversion.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }

        if (traysToConvert <= 0) {
            return@withContext GatewayResult.Rejected(
                reason = "Invalid quantity: Trays to convert must be greater than zero.",
                errorCode = "ERR_INVALID_CONVERSION_QTY"
            )
        }

        val res = repository.convertTrayToPieces(productId, traysToConvert, actor, reason)
        if (res.isFailure) {
            return@withContext GatewayResult.Rejected(
                reason = res.exceptionOrNull()?.message ?: "Insufficient tray stock for conversion.",
                errorCode = "ERR_INSUFFICIENT_STOCK"
            )
        }

        val auditLog = AuditLogEntity(
            userId = actor.id,
            userName = actor.name,
            action = "STOCK_UNIT_CONVERSION",
            details = "Product: $productId | Converted: $traysToConvert Trays -> Loose Pieces | Reason: $reason",
            timestamp = System.currentTimeMillis()
        )
        database.auditLogDao().insertLog(auditLog)

        GatewayResult.Success(
            data = true,
            message = "Successfully converted $traysToConvert Trays into loose pieces."
        )
    }

    suspend fun executeCategoryCreate(
        actor: UserEntity,
        category: ArokyaCategoryEntity
    ): GatewayResult<ArokyaCategoryEntity> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            Log.e(TAG, "RBAC VIOLATION: User ${actor.id} attempted to create category without ADMIN role.")
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only VJ AGENCY administrators can create product categories.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }
        if (category.name.isBlank()) {
            return@withContext GatewayResult.Rejected(
                reason = "Category name cannot be blank.",
                errorCode = "ERR_INVALID_INPUT"
            )
        }
        repository.insertCategory(category)
        database.auditLogDao().insertLog(
            AuditLogEntity(
                userId = actor.id,
                userName = actor.name,
                action = "CATEGORY_CREATED",
                details = "Admin '${actor.name}' created category '${category.name}' (ID: ${category.id}, Start: ₹${category.startingPrice})."
            )
        )
        GatewayResult.Success(category, "Category '${category.name}' successfully created.")
    }

    suspend fun executeCategoryUpdate(
        actor: UserEntity,
        category: ArokyaCategoryEntity
    ): GatewayResult<ArokyaCategoryEntity> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            Log.e(TAG, "RBAC VIOLATION: User ${actor.id} attempted to edit category without ADMIN role.")
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only VJ AGENCY administrators can modify product categories.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }
        if (category.name.isBlank()) {
            return@withContext GatewayResult.Rejected(
                reason = "Category name cannot be blank.",
                errorCode = "ERR_INVALID_INPUT"
            )
        }
        repository.updateCategory(category)
        database.auditLogDao().insertLog(
            AuditLogEntity(
                userId = actor.id,
                userName = actor.name,
                action = "CATEGORY_UPDATED",
                details = "Admin '${actor.name}' updated category '${category.name}' (ID: ${category.id}, Start: ₹${category.startingPrice})."
            )
        )
        GatewayResult.Success(category, "Category '${category.name}' successfully updated.")
    }

    suspend fun executeCategoryDelete(
        actor: UserEntity,
        categoryId: String
    ): GatewayResult<String> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            Log.e(TAG, "RBAC VIOLATION: User ${actor.id} attempted to delete category without ADMIN role.")
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only VJ AGENCY administrators can delete product categories.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }
        val existing = repository.getCategoryById(categoryId)
        repository.deleteCategory(categoryId)
        database.auditLogDao().insertLog(
            AuditLogEntity(
                userId = actor.id,
                userName = actor.name,
                action = "CATEGORY_DELETED",
                details = "Admin '${actor.name}' deleted category '${existing?.name ?: categoryId}' (ID: $categoryId)."
            )
        )
        GatewayResult.Success(categoryId, "Category '${existing?.name ?: categoryId}' successfully removed.")
    }

    suspend fun executeAssignProductCategories(
        actor: UserEntity,
        productId: String,
        categories: List<String>
    ): GatewayResult<ProductEntity> = withContext(Dispatchers.IO) {
        if (actor.role != UserRole.ADMIN) {
            Log.e(TAG, "RBAC VIOLATION: User ${actor.id} attempted to assign product categories without ADMIN role.")
            return@withContext GatewayResult.Rejected(
                reason = "Unauthorized: Only VJ AGENCY administrators can assign product categories.",
                errorCode = "ERR_RBAC_FORBIDDEN"
            )
        }
        val product = repository.getProductById(productId)
            ?: return@withContext GatewayResult.Rejected(
                reason = "Product with ID $productId not found.",
                errorCode = "ERR_PRODUCT_NOT_FOUND"
            )
        val formattedCategories = categories.filter { it.isNotBlank() }.distinct().joinToString(", ")
        repository.updateProductCategory(productId, formattedCategories)
        database.auditLogDao().insertLog(
            AuditLogEntity(
                userId = actor.id,
                userName = actor.name,
                action = "PRODUCT_CATEGORIES_ASSIGNED",
                details = "Admin '${actor.name}' assigned categories [$formattedCategories] to product '${product.name}'."
            )
        )
        val updated = product.copy(category = formattedCategories)
        GatewayResult.Success(updated, "Categories updated for product '${product.name}'.")
    }
}
