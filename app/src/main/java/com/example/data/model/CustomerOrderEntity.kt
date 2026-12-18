package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

fun newCustomerOrderRemoteDocId(): String = "CO-${UUID.randomUUID()}"

/**
 * Lifecycle status options for customer orders stored in Room.
 */
enum class CustomerOrderStatus(val displayLabel: String) {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    IN_TRANSIT("In Transit"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    companion object {
        fun fromStoredValue(raw: String): CustomerOrderStatus {
            return entries.firstOrNull {
                it.name.equals(raw.trim(), ignoreCase = true) ||
                    it.displayLabel.equals(raw.trim(), ignoreCase = true)
            } ?: PENDING
        }
    }
}

/**
 * Room database entity representing a customer order with customer name, product name,
 * product quantity, order date (epoch millis), status, assignment metadata, and stable UUID-backed remoteDocId.
 */
@Entity(
    tableName = "customer_orders",
    indices = [Index(value = ["remoteDocId"], unique = true)]
)
data class CustomerOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val remoteDocId: String = newCustomerOrderRemoteDocId(),
    val customerName: String,
    val productName: String = "500ML MILK (Full Cream)",
    val productQuantity: Int,
    val orderDate: Long = System.currentTimeMillis(),
    val status: String = CustomerOrderStatus.PENDING.name,
    val notes: String = "",
    val createdByUid: String = "",
    val createdByStaffId: String = "",
    val assignedStaffId: String = "",
    val assignedStaffName: String = "",
    val updatedAt: Long = orderDate
) {
    val parsedStatus: CustomerOrderStatus
        get() = CustomerOrderStatus.fromStoredValue(status)

    val effectiveRemoteDocId: String
        get() = remoteDocId.ifBlank { "CO-$id" }
}
