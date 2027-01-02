package com.example

import com.example.util.OwnerAlertCategory
import com.example.util.OwnerProfitRiskEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyHygieneTest {

    @Test
    fun `OwnerProfitRiskEngine handles empty shops orders closings and users safely`() {
        val snapshot = OwnerProfitRiskEngine.evaluate(
            products = emptyList(),
            orders = emptyList(),
            orderItems = emptyList(),
            shops = emptyList(),
            closings = emptyList(),
            users = emptyList(),
            lastBackupTimestampMs = 1_000_000L,
            nowMs = 1_000_000L
        )
        assertTrue(snapshot.alerts.none { it.category == OwnerAlertCategory.SILENT_SHOP })
        assertTrue(snapshot.silentShops.isEmpty())
        assertEquals(4, snapshot.routeScorecards.size)
        assertTrue(snapshot.routeScorecards.all { it.weeklyOrders == 0 })
    }
}
