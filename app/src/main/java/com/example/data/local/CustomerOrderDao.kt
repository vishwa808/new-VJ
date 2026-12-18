package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.CustomerOrderEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object for reactive listing and CRUD operations on [CustomerOrderEntity].
 */
@Dao
interface CustomerOrderDao {
    @Query("SELECT * FROM customer_orders ORDER BY orderDate DESC, id DESC")
    fun getAllOrders(): Flow<List<CustomerOrderEntity>>

    @Query("SELECT * FROM customer_orders ORDER BY orderDate DESC, id DESC")
    suspend fun getAllOrdersList(): List<CustomerOrderEntity>

    @Query("SELECT * FROM customer_orders WHERE status = :status ORDER BY orderDate DESC, id DESC")
    fun getOrdersByStatus(status: String): Flow<List<CustomerOrderEntity>>

    @Query("SELECT * FROM customer_orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: Long): CustomerOrderEntity?

    @Query("SELECT * FROM customer_orders WHERE remoteDocId = :remoteDocId LIMIT 1")
    suspend fun getOrderByRemoteDocId(remoteDocId: String): CustomerOrderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrder(order: CustomerOrderEntity): Long

    @Update
    suspend fun updateOrder(order: CustomerOrderEntity)

    @Query("UPDATE customer_orders SET status = :status WHERE id = :orderId")
    suspend fun updateOrderStatus(orderId: Long, status: String)

    @Query("UPDATE customer_orders SET status = :status, updatedAt = :updatedAt WHERE id = :orderId")
    suspend fun updateOrderStatusAndTimestamp(orderId: Long, status: String, updatedAt: Long)

    @Query("UPDATE customer_orders SET assignedStaffId = :assignedStaffId, assignedStaffName = :assignedStaffName, updatedAt = :updatedAt WHERE id = :orderId")
    suspend fun assignOrderToStaff(orderId: Long, assignedStaffId: String, assignedStaffName: String, updatedAt: Long)

    @Query("DELETE FROM customer_orders WHERE id = :orderId")
    suspend fun deleteOrderById(orderId: Long)

    @Query("DELETE FROM customer_orders WHERE remoteDocId = :remoteDocId")
    suspend fun deleteOrderByRemoteDocId(remoteDocId: String)
}
