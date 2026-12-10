package com.example

import com.example.data.local.getArokyaDairyProducts
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.BillingTier
import com.example.data.repository.CartItem
import com.example.util.AdminSalesAnalyticsEngine
import com.example.util.SalesAnalyticsPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AdminSalesAnalyticsEngineTest {

    @Test
    fun csvCatalogContainsExact12ProductsAndRates() {
        val products = getArokyaDairyProducts()
        assertEquals(12, products.size)

        val fullCream500 = products.first { it.name == "500ML MILK (Full Cream)" }
        assertEquals("Milk", fullCream500.category)
        assertEquals(28, fullCream500.trayCount)
        assertEquals(43.0, fullCream500.pieceMrp, 0.01)
        assertEquals(41.0, fullCream500.retailerPricePerPiece, 0.01)
        assertEquals(39.50, fullCream500.purchaseRateSingle, 0.01)
        assertEquals(1106.00, fullCream500.purchaseRateTray, 0.01)
        assertEquals(1148.00, fullCream500.retailerPriceTray, 0.01)
        assertEquals(1204.00, fullCream500.mrpPriceTray, 0.01)
        assertEquals(42.00, fullCream500.profitFromRetailerPerTray, 0.01)
        assertEquals(98.00, fullCream500.profitFromCustomerPerTray, 0.01)

        val paneer200 = products.first { it.name == "200G Paneer" }
        assertEquals("Paneer", paneer200.category)
        assertEquals(12, paneer200.trayCount)
        assertEquals(140.0, paneer200.pieceMrp, 0.01)
        assertEquals(110.0, paneer200.retailerPricePerPiece, 0.01)
        assertEquals(97.66, paneer200.purchaseRateSingle, 0.01)

        val butterMilk180 = products.first { it.name == "180ML Butter Milk" }
        assertEquals("Buttermilk", butterMilk180.category)
        assertEquals(61, butterMilk180.trayCount)
    }

    @Test
    fun billingTierComputesExactRetailerAndCustomerProfit() {
        val fullCream500 = getArokyaDairyProducts().first { it.name == "500ML MILK (Full Cream)" }

        val retailerTray = CartItem(
            product = fullCream500,
            quantity = 1,
            unitType = "Tray",
            billingTier = BillingTier.RETAILER
        )
        assertEquals(28, retailerTray.qtyPieces)
        assertEquals(1148.0, retailerTray.lineTotal, 0.01)
        assertEquals(1106.0, retailerTray.linePurchaseCost, 0.01)
        assertEquals(42.0, retailerTray.lineNetProfit, 0.01)

        val customerTray = retailerTray.copy(billingTier = BillingTier.CUSTOMER_MRP)
        assertEquals(28, customerTray.qtyPieces)
        assertEquals(1204.0, customerTray.lineTotal, 0.01)
        assertEquals(1106.0, customerTray.linePurchaseCost, 0.01)
        assertEquals(98.0, customerTray.lineNetProfit, 0.01)
    }

    @Test
    fun analyticsEngineFiltersDailyWeeklyMonthlyAndAllTimeAccurately() {
        val products = getArokyaDairyProducts()
        val milk = products.first { it.name == "500ML MILK (Full Cream)" }
        val paneer = products.first { it.name == "200G Paneer" }
        val vijay = UserEntity(
            id = "USR-STAFF-01",
            name = "Vijay",
            phone = "9840100001",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Line 1",
            deviceId = "VJ-01"
        )

        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayMs = baseCal.timeInMillis
        val threeDaysAgoMs = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -3) }.timeInMillis
        val prevMonthMs = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 15, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val orders = listOf(
            OrderEntity(
                id = "ORD-TODAY",
                shopId = "S1",
                shopName = "Shop 1",
                staffId = vijay.id,
                staffName = vijay.name,
                totalAmount = 1148.0,
                totalRetailerMargin = 56.0,
                cashReceived = 1148.0,
                idempotencyKey = "k1",
                createdAt = todayMs,
                customerType = "Retailer",
                totalPurchaseCost = 1106.0,
                netProfit = 42.0
            ),
            OrderEntity(
                id = "ORD-3D",
                shopId = "S2",
                shopName = "Shop 2",
                staffId = vijay.id,
                staffName = vijay.name,
                totalAmount = 1680.0,
                totalRetailerMargin = 0.0,
                cashReceived = 1680.0,
                idempotencyKey = "k2",
                createdAt = threeDaysAgoMs,
                customerType = "Customer",
                totalPurchaseCost = 1171.92,
                netProfit = 508.08
            ),
            OrderEntity(
                id = "ORD-NOV",
                shopId = "S1",
                shopName = "Shop 1",
                staffId = vijay.id,
                staffName = vijay.name,
                totalAmount = 1148.0,
                totalRetailerMargin = 56.0,
                cashReceived = 1148.0,
                idempotencyKey = "k3",
                createdAt = prevMonthMs,
                customerType = "Retailer",
                totalPurchaseCost = 1106.0,
                netProfit = 42.0
            )
        )

        val orderItems = listOf(
            OrderItemEntity(
                id = 1,
                orderId = "ORD-TODAY",
                productId = milk.id,
                productName = milk.name,
                sku = milk.sku,
                unit = "Tray",
                mrp = milk.mrp,
                sellingPrice = milk.sellingPrice,
                quantity = 1,
                lineTotal = 1148.0,
                lineRetailerMargin = 56.0,
                category = "Milk",
                qtyPieces = 28,
                unitPurchaseCost = 39.50,
                netProfit = 42.0
            ),
            OrderItemEntity(
                id = 2,
                orderId = "ORD-3D",
                productId = paneer.id,
                productName = paneer.name,
                sku = paneer.sku,
                unit = "Tray",
                mrp = paneer.mrp,
                sellingPrice = paneer.mrp,
                quantity = 1,
                lineTotal = 1680.0,
                lineRetailerMargin = 0.0,
                category = "Paneer",
                qtyPieces = 12,
                unitPurchaseCost = 97.66,
                netProfit = 508.08
            ),
            OrderItemEntity(
                id = 3,
                orderId = "ORD-NOV",
                productId = milk.id,
                productName = milk.name,
                sku = milk.sku,
                unit = "Tray",
                mrp = milk.mrp,
                sellingPrice = milk.sellingPrice,
                quantity = 1,
                lineTotal = 1148.0,
                lineRetailerMargin = 56.0,
                category = "Milk",
                qtyPieces = 28,
                unitPurchaseCost = 39.50,
                netProfit = 42.0
            )
        )

        val daily = AdminSalesAnalyticsEngine.compute(
            orders = orders,
            orderItems = orderItems,
            products = products,
            users = listOf(vijay),
            period = SalesAnalyticsPeriod.DAILY,
            selectedDayEpochMs = todayMs,
            nowEpochMs = todayMs
        )
        assertEquals(1, daily.totalBillsCount)
        assertEquals(1148.0, daily.totalRevenue, 0.01)
        assertEquals(1106.0, daily.totalPurchaseCost, 0.01)
        assertEquals(42.0, daily.netProfit, 0.01)
        assertEquals(28, daily.totalPiecesSold)
        assertEquals(1.0, daily.totalTraysSold, 0.01)

        val weekly = AdminSalesAnalyticsEngine.compute(
            orders = orders,
            orderItems = orderItems,
            products = products,
            users = listOf(vijay),
            period = SalesAnalyticsPeriod.WEEKLY,
            nowEpochMs = todayMs
        )
        assertEquals(2, weekly.totalBillsCount)
        assertEquals(2828.0, weekly.totalRevenue, 0.01)
        assertEquals(550.08, weekly.netProfit, 0.01)
        assertEquals(1, weekly.retailerBillsCount)
        assertEquals(1, weekly.customerMrpBillsCount)
        assertTrue(weekly.employeePerformance.first().employeeName == "Vijay")

        val novMonthly = AdminSalesAnalyticsEngine.compute(
            orders = orders,
            orderItems = orderItems,
            products = products,
            users = listOf(vijay),
            period = SalesAnalyticsPeriod.MONTHLY,
            selectedYear = 2026,
            selectedMonthZeroBased = Calendar.NOVEMBER,
            nowEpochMs = todayMs
        )
        assertEquals(1, novMonthly.totalBillsCount)
        assertEquals(1148.0, novMonthly.totalRevenue, 0.01)

        val allTime = AdminSalesAnalyticsEngine.compute(
            orders = orders,
            orderItems = orderItems,
            products = products,
            users = listOf(vijay),
            period = SalesAnalyticsPeriod.ALL_TIME,
            nowEpochMs = todayMs
        )
        assertEquals(3, allTime.totalBillsCount)
        assertEquals(3976.0, allTime.totalRevenue, 0.01)
        assertEquals(592.08, allTime.netProfit, 0.01)
    }
}
