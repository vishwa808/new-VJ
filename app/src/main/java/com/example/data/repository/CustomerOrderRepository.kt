package com.example.data.repository

import com.example.data.local.CustomerOrderDao
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import kotlinx.coroutines.flow.Flow

/**
 * Repository abstracting Room persistence for [CustomerOrderEntity] away from ViewModels and UI.
 */
class CustomerOrderRepository(
    private val customerOrderDao: CustomerOrderDao
) {
    val allOrders: Flow<List<CustomerOrderEntity>> = customerOrderDao.getAllOrders()

    fun getOrdersByStatus(status: CustomerOrderStatus): Flow<List<CustomerOrderEntity>> =
        customerOrderDao.getOrdersByStatus(status.name)

    suspend fun getOrderById(orderId: Long): CustomerOrderEntity? =
        customerOrderDao.getOrderById(orderId)

    suspend fun createOrder(
        customerName: String,
        productName: String,
        productQuantity: Int,
        orderDate: Long = System.currentTimeMillis(),
        status: CustomerOrderStatus = CustomerOrderStatus.PENDING,
        notes: String = ""
    ): Result<CustomerOrderEntity> {
        val cleanCustomer = customerName.trim()
        val cleanProduct = productName.trim().ifBlank { "500ML MILK (Full Cream)" }
        if (cleanCustomer.isBlank()) {
            return Result.failure(IllegalArgumentException("Customer name is required."))
        }
        if (productQuantity <= 0) {
            return Result.failure(IllegalArgumentException("Product quantity must be at least 1."))
        }

        val entity = CustomerOrderEntity(
            customerName = cleanCustomer,
            productName = cleanProduct,
            productQuantity = productQuantity,
            orderDate = orderDate,
            status = status.name,
            notes = notes.trim()
        )
        val insertedId = customerOrderDao.insertOrder(entity)
        return Result.success(entity.copy(id = insertedId))
    }

    suspend fun updateOrderStatus(orderId: Long, newStatus: CustomerOrderStatus) {
        customerOrderDao.updateOrderStatus(orderId = orderId, status = newStatus.name)
    }

    suspend fun updateOrder(order: CustomerOrderEntity) {
        customerOrderDao.updateOrder(order)
    }

    suspend fun deleteOrder(orderId: Long) {
        customerOrderDao.deleteOrderById(orderId)
    }
}
