package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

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
 * product quantity, order date (epoch millis), status, and optional delivery notes.
 */
@Entity(tableName = "customer_orders")
data class CustomerOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val customerName: String,
    val productName: String = "500ML MILK (Full Cream)",
    val productQuantity: Int,
    val orderDate: Long = System.currentTimeMillis(),
    val status: String = CustomerOrderStatus.PENDING.name,
    val notes: String = ""
) {
    val parsedStatus: CustomerOrderStatus
        get() = CustomerOrderStatus.fromStoredValue(status)
}
