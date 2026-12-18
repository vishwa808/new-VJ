package com.example.data.repository

import com.example.data.local.CustomerOrderDao
import com.example.data.local.SyncOutboxDao
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.newCustomerOrderRemoteDocId
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.util.UUID

/**
 * Repository abstracting Room persistence for [CustomerOrderEntity] away from ViewModels and UI.
 */
class CustomerOrderRepository(
    private val customerOrderDao: CustomerOrderDao,
    private val syncOutboxDao: SyncOutboxDao? = null
) {
    val allOrders: Flow<List<CustomerOrderEntity>> = customerOrderDao.getAllOrders()

    fun getOrdersByStatus(status: CustomerOrderStatus): Flow<List<CustomerOrderEntity>> =
        customerOrderDao.getOrdersByStatus(status.name)

    suspend fun getOrderById(orderId: Long): CustomerOrderEntity? =
        customerOrderDao.getOrderById(orderId)

    suspend fun getOrderByRemoteDocId(remoteDocId: String): CustomerOrderEntity? =
        customerOrderDao.getOrderByRemoteDocId(remoteDocId)

    suspend fun createOrder(
        customerName: String,
        productName: String,
        productQuantity: Int,
        orderDate: Long = System.currentTimeMillis(),
        status: CustomerOrderStatus = CustomerOrderStatus.PENDING,
        notes: String = "",
        createdByUid: String = "",
        createdByStaffId: String = "",
        assignedStaffId: String = "",
        assignedStaffName: String = ""
    ): Result<CustomerOrderEntity> {
        val cleanCustomer = customerName.trim()
        val cleanProduct = productName.trim().ifBlank { "500ML MILK (Full Cream)" }
        if (cleanCustomer.isBlank()) {
            return Result.failure(IllegalArgumentException("Customer name is required."))
        }
        if (productQuantity <= 0) {
            return Result.failure(IllegalArgumentException("Product quantity must be at least 1."))
        }

        val now = System.currentTimeMillis()
        val stableRemoteDocId = newCustomerOrderRemoteDocId()
        val entity = CustomerOrderEntity(
            remoteDocId = stableRemoteDocId,
            customerName = cleanCustomer,
            productName = cleanProduct,
            productQuantity = productQuantity,
            orderDate = orderDate,
            status = status.name,
            notes = notes.trim(),
            createdByUid = createdByUid.trim(),
            createdByStaffId = createdByStaffId.trim(),
            assignedStaffId = assignedStaffId.trim(),
            assignedStaffName = assignedStaffName.trim(),
            updatedAt = now
        )
        val insertedId = customerOrderDao.insertOrder(entity)
        val saved = entity.copy(id = insertedId)
        enqueueCustomerOrderUpsert(
            order = saved,
            idempotencyKey = "CO-CREATE-$stableRemoteDocId"
        )
        return Result.success(saved)
    }

    suspend fun updateOrderStatus(orderId: Long, newStatus: CustomerOrderStatus) {
        val now = System.currentTimeMillis()
        customerOrderDao.updateOrderStatusAndTimestamp(
            orderId = orderId,
            status = newStatus.name,
            updatedAt = now
        )
        customerOrderDao.getOrderById(orderId)?.let { updated ->
            enqueueCustomerOrderUpsert(
                order = updated,
                idempotencyKey = "CO-STATUS-${updated.effectiveRemoteDocId}-${newStatus.name}-$now"
            )
        }
    }

    suspend fun assignOrderToStaff(
        orderId: Long,
        assignedStaffId: String,
        assignedStaffName: String
    ) {
        val now = System.currentTimeMillis()
        customerOrderDao.assignOrderToStaff(
            orderId = orderId,
            assignedStaffId = assignedStaffId.trim(),
            assignedStaffName = assignedStaffName.trim(),
            updatedAt = now
        )
        customerOrderDao.getOrderById(orderId)?.let { updated ->
            enqueueCustomerOrderUpsert(
                order = updated,
                idempotencyKey = "CO-ASSIGN-${updated.effectiveRemoteDocId}-${updated.assignedStaffId}-$now"
            )
        }
    }

    suspend fun updateOrder(order: CustomerOrderEntity) {
        val now = System.currentTimeMillis()
        val normalized = order.copy(
            remoteDocId = order.effectiveRemoteDocId,
            updatedAt = now
        )
        customerOrderDao.updateOrder(normalized)
        enqueueCustomerOrderUpsert(
            order = normalized,
            idempotencyKey = "CO-UPSERT-${normalized.effectiveRemoteDocId}-$now"
        )
    }

    suspend fun deleteOrder(orderId: Long) {
        val existing = customerOrderDao.getOrderById(orderId)
        val remoteDocId = existing?.effectiveRemoteDocId ?: "CO-$orderId"
        customerOrderDao.deleteOrderById(orderId)
        val now = System.currentTimeMillis()
        syncOutboxDao?.insertEvent(
            SyncOutboxEntity(
                id = UUID.randomUUID().toString(),
                eventType = "CUSTOMER_ORDER_DELETED",
                entityId = remoteDocId,
                payloadJson = JSONObject().apply {
                    put("remoteDocId", remoteDocId)
                    put("localId", orderId)
                    put("updatedAt", now)
                }.toString(),
                status = "PENDING",
                idempotencyKey = "CO-DEL-$remoteDocId"
            )
        )
    }

    private suspend fun enqueueCustomerOrderUpsert(
        order: CustomerOrderEntity,
        idempotencyKey: String
    ) {
        val remoteDocId = order.effectiveRemoteDocId
        syncOutboxDao?.insertEvent(
            SyncOutboxEntity(
                id = UUID.randomUUID().toString(),
                eventType = "CUSTOMER_ORDER_UPSERT",
                entityId = remoteDocId,
                payloadJson = JSONObject().apply {
                    put("remoteDocId", remoteDocId)
                    put("localId", order.id)
                    put("customerName", order.customerName)
                    put("productName", order.productName)
                    put("productQuantity", order.productQuantity)
                    put("status", order.status)
                    put("createdByUid", order.createdByUid)
                    put("createdByStaffId", order.createdByStaffId)
                    put("assignedStaffId", order.assignedStaffId)
                    put("assignedStaffName", order.assignedStaffName)
                    put("updatedAt", order.updatedAt)
                }.toString(),
                status = "PENDING",
                idempotencyKey = idempotencyKey
            )
        )
    }
}
