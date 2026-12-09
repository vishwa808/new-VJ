package com.example.ui.components

import com.example.data.model.OrderEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StaffFilterTab(
    val staffId: String?,
    val label: String,
    val orderCount: Int
)

fun formatShortStaffLabel(fullName: String, staffId: String): String {
    val clean = fullName.trim()
    if (clean.isEmpty()) return staffId.takeLast(8)
    return clean.split(Regex("\\s+")).firstOrNull()?.take(14) ?: clean.take(14)
}

/**
 * Builds dynamic filter tabs combining active delivery employees with any remote staff IDs
 * present in incoming Firestore orders so newly added or remote phones appear automatically.
 */
fun buildDynamicStaffFilterTabs(
    staffUsers: List<UserEntity>,
    orders: List<OrderEntity>,
    allLabelPrefix: String = "All Staff"
): List<StaffFilterTab> {
    val countsByStaffId = orders.groupingBy { it.staffId.trim() }.eachCount()
    val orderedStaff = linkedMapOf<String, String>()

    staffUsers
        .filter { it.role == UserRole.STAFF }
        .forEach { user ->
            val id = user.id.trim()
            if (id.isNotEmpty()) {
                orderedStaff[id] = user.name
            }
        }

    orders.forEach { order ->
        val id = order.staffId.trim()
        if (id.isNotEmpty() && id !in orderedStaff) {
            orderedStaff[id] = order.staffName.ifBlank { id }
        }
    }

    val tabs = mutableListOf(
        StaffFilterTab(
            staffId = null,
            label = "$allLabelPrefix (${orders.size})",
            orderCount = orders.size
        )
    )

    orderedStaff.forEach { (id, name) ->
        val count = countsByStaffId[id] ?: 0
        val shortName = formatShortStaffLabel(name, id)
        tabs.add(
            StaffFilterTab(
                staffId = id,
                label = if (count > 0) "$shortName ($count)" else shortName,
                orderCount = count
            )
        )
    }

    return tabs
}

fun isOrderOnDate(createdAtMs: Long, targetDateStr: String): Boolean {
    return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(createdAtMs)) == targetDateStr
}
