package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationSafetyTest {

    private val createdDbNames = mutableListOf<String>()

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppDatabase.clearMigrationFailureForTest()
        createdDbNames.forEach { context.deleteDatabase(it) }
        createdDbNames.clear()
    }

    private fun newTestDbName(prefix: String): String =
        "${prefix}_${System.nanoTime()}.db".also { createdDbNames += it }

    private fun captureRoomTableDdls(context: Context): Map<String, String> {
        val schemaDbName = newTestDbName("vj_schema_ref")
        val schemaDb = AppDatabase.buildDatabase(
            context = context,
            dbName = schemaDbName,
            allowMainThreadQueries = true,
            attachCallback = false
        )
        return try {
            val readable = schemaDb.openHelper.readableDatabase
            val ddls = linkedMapOf<String, String>()
            readable.query(
                "SELECT name, sql FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'room_master_table' AND name != 'android_metadata'"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    val sql = cursor.getString(1)
                    if (!name.isNullOrBlank() && !sql.isNullOrBlank()) {
                        ddls[name] = sql
                    }
                }
            }
            ddls
        } finally {
            schemaDb.close()
        }
    }

    private fun createRawSqliteDb(
        context: Context,
        dbName: String,
        version: Int,
        setup: (SupportSQLiteDatabase) -> Unit
    ) {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        setup(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()
    }

    @Test
    fun `AppDatabase registers contiguous migrations 1 through 17 with zero missing steps`() {
        assertEquals(17, AppDatabase.CURRENT_DB_VERSION)
        val migrations = AppDatabase.ALL_MIGRATIONS
        assertEquals(16, migrations.size)
        for (expectedStart in 1 until AppDatabase.CURRENT_DB_VERSION) {
            val step = migrations[expectedStart - 1]
            assertEquals(expectedStart, step.startVersion)
            assertEquals(expectedStart + 1, step.endVersion)
        }
    }

    @Test
    fun `MIGRATION_12_13 adds packSize and trayCount while preserving existing products variants van inventory and categories`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = newTestDbName("vj_mig12_13")
        createRawSqliteDb(context, dbName, version = 12) { db ->
            db.execSQL(
                """
                CREATE TABLE products (
                    id TEXT PRIMARY KEY NOT NULL,
                    sku TEXT NOT NULL,
                    name TEXT NOT NULL,
                    category TEXT NOT NULL,
                    unit TEXT NOT NULL,
                    stockQty INTEGER NOT NULL,
                    mrp REAL NOT NULL,
                    sellingPrice REAL NOT NULL,
                    purchaseCost REAL NOT NULL,
                    updatedAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE product_variants (
                    id TEXT PRIMARY KEY NOT NULL,
                    productId TEXT NOT NULL,
                    attributeType TEXT NOT NULL,
                    attributeValue TEXT NOT NULL,
                    variantName TEXT NOT NULL,
                    sku TEXT NOT NULL,
                    stockQty INTEGER NOT NULL,
                    priceAdjustment REAL NOT NULL,
                    mrpAdjustment REAL NOT NULL,
                    isActive INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE van_inventory (
                    staffId TEXT NOT NULL,
                    productId TEXT NOT NULL,
                    productName TEXT NOT NULL,
                    trayStock INTEGER NOT NULL,
                    pieceStock INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    PRIMARY KEY (staffId, productId)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE arokya_categories (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    startingPrice REAL NOT NULL,
                    priceRange TEXT NOT NULL,
                    imageUrl TEXT NOT NULL,
                    description TEXT NOT NULL,
                    productCount INTEGER NOT NULL,
                    displayOrder INTEGER NOT NULL,
                    isAvailable INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO products VALUES ('PROD-KEEP', 'SKU-KEEP', 'Custom Curd', 'Curd', 'Tray', 25, 650.0, 600.0, 560.0, 1700000000)")
            db.execSQL("INSERT INTO product_variants VALUES ('VAR-1', 'PROD-KEEP', 'Size', '500g', '500g', 'SKU-KEEP-500', 10, 0.0, 0.0, 1, 1700000000)")
            db.execSQL("INSERT INTO van_inventory VALUES ('USR-STAFF-01', 'PROD-KEEP', 'Custom Curd', 4, 24, 1700000000)")
            db.execSQL("INSERT INTO arokya_categories VALUES ('CAT-1', 'Curd', 300.0, '300-700', '', 'Fresh Curd', 1, 1, 1)")
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        AppDatabase.MIGRATION_12_13.migrate(db)
                    }
                })
                .build()
        )
        val upgraded = helper.writableDatabase
        upgraded.query("SELECT id, stockQty, packSize, trayCount FROM products WHERE id = 'PROD-KEEP'").use {
            assertTrue(it.moveToFirst())
            assertEquals(25, it.getInt(1))
            assertEquals("", it.getString(2))
            assertEquals(1, it.getInt(3))
        }
        upgraded.query("SELECT COUNT(*) FROM product_variants").use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
        }
        upgraded.query("SELECT trayStock FROM van_inventory WHERE staffId = 'USR-STAFF-01'").use {
            assertTrue(it.moveToFirst())
            assertEquals(4, it.getInt(0))
        }
        upgraded.query("SELECT COUNT(*) FROM arokya_categories").use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
        }
        upgraded.close()
        helper.close()
    }

    @Test
    fun `Real Room upgrade from v14 and v15 to v16 preserves orders, inventory, closings, relationships, and outbox events`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ddls = captureRoomTableDdls(context)

        // 1) Test v15 -> v16 full Room schema validation + business data survival
        val v15DbName = newTestDbName("vj_real_v15_to_16")
        createRawSqliteDb(context, v15DbName, version = 15) { db ->
            ddls.forEach { (tableName, sql) ->
                if (tableName == "customer_orders") {
                    db.execSQL(
                        """
                        CREATE TABLE customer_orders (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            customerName TEXT NOT NULL,
                            productName TEXT NOT NULL,
                            productQuantity INTEGER NOT NULL,
                            orderDate INTEGER NOT NULL,
                            status TEXT NOT NULL,
                            notes TEXT NOT NULL DEFAULT ''
                        )
                        """.trimIndent()
                    )
                } else if (tableName == "products") {
                    db.execSQL(
                        sql.replace(Regex(",\\s*[`\"]?isArchived[`\"]?\\s+INTEGER\\s+NOT\\s+NULL(?:\\s+DEFAULT\\s+0)?", RegexOption.IGNORE_CASE), "")
                    )
                } else {
                    db.execSQL(sql)
                }
            }
            db.execSQL("INSERT INTO users (id, name, phone, pin, role, route, isActive, deviceId, email) VALUES ('USR-STAFF-01', 'Vijay', '9876543210', '1111', 'STAFF', 'Line 1', 1, 'DEV-1', 'vijay@example.com')")
            db.execSQL("INSERT INTO shops (id, name, ownerName, phone, address, route, creditLimit, status, registeredByStaffId, registeredByStaffName, createdAt) VALUES ('SHP-101', 'Sri Murugan Stores', 'Murugan', '9893011111', 'Main Bazaar', 'Line 1', 0.0, 'ACTIVE', 'USR-STAFF-01', 'Vijay', 1763000000000)")
            db.execSQL("INSERT INTO products (id, sku, name, category, unit, stockQty, mrp, sellingPrice, purchaseCost, updatedAt, packSize, trayCount) VALUES ('PROD-101', 'ARO-500', 'Full Cream Milk', 'Milk', 'Tray of 24', 42, 720.0, 660.0, 620.0, 1763000000000, '500ML', 24)")
            db.execSQL("INSERT INTO orders (id, shopId, shopName, staffId, staffName, status, totalAmount, totalRetailerMargin, paymentMode, cashReceived, deliveryStatus, isLocked, idempotencyKey, createdAt, customerType, totalPurchaseCost, netProfit) VALUES ('ORD-101', 'SHP-101', 'Sri Murugan Stores', 'USR-STAFF-01', 'Vijay', 'CONFIRMED', 1320.0, 120.0, 'CASH', 1320.0, 'DELIVERED', 1, 'idem-ord-101', 1763000100000, 'Retailer', 1240.0, 80.0)")
            db.execSQL("INSERT INTO order_items (id, orderId, productId, productName, sku, unit, mrp, sellingPrice, quantity, lineTotal, lineRetailerMargin, variantId, variantName, category, qtyPieces, unitPurchaseCost, netProfit) VALUES (1, 'ORD-101', 'PROD-101', 'Full Cream Milk', 'ARO-500', 'Tray of 24', 720.0, 660.0, 2, 1320.0, 120.0, NULL, NULL, 'Milk', 48, 620.0, 80.0)")
            db.execSQL("INSERT INTO daily_closings (id, dateStr, staffId, staffName, totalOrders, totalExpectedCash, actualCountedCash, variance, notes, count500, count200, count100, count50, count20, count10, countCoins, isLocked, closedAt, handoverStatus, verifiedByAdminId, verifiedByAdminName, verifiedAt) VALUES ('DC-101', '2026-12-18', 'USR-STAFF-01', 'Vijay', 1, 1320.0, 1320.0, 0.0, 'All settled', 2, 1, 1, 0, 1, 0, 0, 1, 1763000200000, 'PENDING_ADMIN_HANDOVER', '', '', 0)")
            db.execSQL("INSERT INTO cash_collections (id, receiptNumber, shopId, shopName, route, staffId, staffName, amountCollected, paymentMode, collectedFromPerson, notes, count500, count200, count100, count50, count20, count10, countCoins, collectionDate, isSyncedToSupabase, timestamp) VALUES ('CC-101', 'RCP-101', 'SHP-101', 'Sri Murugan Stores', 'Line 1', 'USR-STAFF-01', 'Vijay', 1320.0, 'CASH', 'Murugan', 'Cash OK', 2, 1, 1, 0, 1, 0, 0, '2026-12-18', 0, 1763000300000)")
            db.execSQL("INSERT INTO sync_outbox (id, eventType, entityId, payloadJson, status, idempotencyKey, retryCount, createdAt, syncedAt, firestoreStatus, sheetsStatus, lastError, lastAttemptAt) VALUES ('OUT-101', 'ORDER_CONFIRMED', 'ORD-101', '{\"orderId\":\"ORD-101\"}', 'PENDING', 'idem-ord-101', 1, 1763000100000, NULL, 'PENDING', 'NOT_APPLICABLE', NULL, NULL)")
            db.execSQL("INSERT INTO customer_orders (id, customerName, productName, productQuantity, orderDate, status, notes) VALUES (11, 'Kaveri Sweets', '500ML CURD', 8, 1763000400000, 'CONFIRMED', 'Deliver morning')")
        }

        val upgraded15to16 = AppDatabase.buildDatabase(
            context = context,
            dbName = v15DbName,
            allowMainThreadQueries = true,
            attachCallback = false
        )
        try {
            val orders = upgraded15to16.orderDao().getAllOrdersList()
            assertEquals(1, orders.size)
            assertEquals("ORD-101", orders.single().id)
            assertEquals(1320.0, orders.single().totalAmount, 0.01)

            val orderItems = upgraded15to16.orderDao().getItemsForOrder("ORD-101")
            assertEquals(1, orderItems.size)
            assertEquals("PROD-101", orderItems.single().productId)
            assertEquals(2, orderItems.single().quantity)

            val product = upgraded15to16.productDao().getProductById("PROD-101")
            assertEquals(42, product?.stockQty)

            val closings = upgraded15to16.dailyClosingDao().getAllClosingsList()
            assertEquals(1, closings.size)
            assertEquals("DC-101", closings.single().id)

            val collections = upgraded15to16.cashCollectionDao().getAllCollectionsList()
            assertEquals(1, collections.size)
            assertEquals("CC-101", collections.single().id)

            val pendingOutbox = upgraded15to16.syncOutboxDao().getPendingEvents()
            assertEquals(1, pendingOutbox.size)
            assertEquals("OUT-101", pendingOutbox.single().id)
            assertEquals("PENDING", pendingOutbox.single().firestoreStatus)

            val customerOrder = upgraded15to16.customerOrderDao().getOrderById(11L)
            assertNotNull(customerOrder)
            assertEquals("CO-11", customerOrder!!.remoteDocId)
            assertEquals(1763000400000L, customerOrder.updatedAt)
            assertEquals("Deliver morning", customerOrder.notes)
        } finally {
            upgraded15to16.close()
        }

        // 2) Test multi-hop v14 -> v16 upgrade (MIGRATION_14_15 + MIGRATION_15_16)
        val v14DbName = newTestDbName("vj_real_v14_to_16")
        createRawSqliteDb(context, v14DbName, version = 14) { db ->
            ddls.forEach { (tableName, sql) ->
                when (tableName) {
                    "customer_orders" -> db.execSQL(
                        """
                        CREATE TABLE customer_orders (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            customerName TEXT NOT NULL,
                            productName TEXT NOT NULL,
                            productQuantity INTEGER NOT NULL,
                            orderDate INTEGER NOT NULL,
                            status TEXT NOT NULL,
                            notes TEXT NOT NULL DEFAULT ''
                        )
                        """.trimIndent()
                    )
                    "sync_outbox" -> db.execSQL(
                        """
                        CREATE TABLE sync_outbox (
                            id TEXT PRIMARY KEY NOT NULL,
                            eventType TEXT NOT NULL,
                            entityId TEXT NOT NULL,
                            payloadJson TEXT NOT NULL,
                            status TEXT NOT NULL,
                            idempotencyKey TEXT NOT NULL,
                            retryCount INTEGER NOT NULL,
                            createdAt INTEGER NOT NULL,
                            syncedAt INTEGER
                        )
                        """.trimIndent()
                    )
                    "products" -> db.execSQL(
                        sql.replace(Regex(",\\s*[`\"]?isArchived[`\"]?\\s+INTEGER\\s+NOT\\s+NULL(?:\\s+DEFAULT\\s+0)?", RegexOption.IGNORE_CASE), "")
                    )
                    else -> db.execSQL(sql)
                }
            }
            db.execSQL("INSERT INTO sync_outbox (id, eventType, entityId, payloadJson, status, idempotencyKey, retryCount, createdAt, syncedAt) VALUES ('OUT-V14', 'DAILY_CLOSING', 'DC-14', '{}', 'PENDING', 'idem-v14', 0, 1762000000000, NULL)")
            db.execSQL("INSERT INTO customer_orders (id, customerName, productName, productQuantity, orderDate, status, notes) VALUES (3, 'Anand Bakery', '500ML MILK', 4, 1762000500000, 'PENDING', 'Multi-hop preserve')")
        }

        val upgraded14to16 = AppDatabase.buildDatabase(
            context = context,
            dbName = v14DbName,
            allowMainThreadQueries = true,
            attachCallback = false
        )
        try {
            val outbox = upgraded14to16.syncOutboxDao().getPendingEvents()
            assertEquals(1, outbox.size)
            assertEquals("OUT-V14", outbox.single().id)
            assertEquals("PENDING", outbox.single().firestoreStatus)
            assertEquals("NOT_APPLICABLE", outbox.single().sheetsStatus)

            val co = upgraded14to16.customerOrderDao().getOrderByRemoteDocId("CO-3")
            assertNotNull(co)
            assertEquals("Anand Bakery", co!!.customerName)
        } finally {
            upgraded14to16.close()
        }
    }

    @Test
    fun `Unsupported downgrade or invalid migration fails safely with actionable error and preserves original database files and rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val downgradeDbName = newTestDbName("vj_downgrade_preserve")
        val dbFile: File = context.getDatabasePath(downgradeDbName)

        // Seed a realistic newer database (v18) containing critical business records
        createRawSqliteDb(context, downgradeDbName, version = 18) { db ->
            db.execSQL("CREATE TABLE orders (id TEXT PRIMARY KEY NOT NULL, totalAmount REAL NOT NULL)")
            db.execSQL("INSERT INTO orders (id, totalAmount) VALUES ('ORD-CRITICAL-1', 9850.50)")
            db.execSQL("CREATE TABLE sync_outbox (id TEXT PRIMARY KEY NOT NULL, entityId TEXT NOT NULL)")
            db.execSQL("INSERT INTO sync_outbox (id, entityId) VALUES ('OUT-CRITICAL-1', 'ORD-CRITICAL-1')")
        }
        assertTrue(dbFile.exists())
        val initialSize = dbFile.length()

        AppDatabase.clearMigrationFailureForTest()
        val openingDb = AppDatabase.buildDatabase(
            context = context,
            dbName = downgradeDbName,
            allowMainThreadQueries = true,
            attachCallback = false
        )
        try {
            try {
                openingDb.openHelper.writableDatabase
                fail("Expected UnsupportedDatabaseMigrationException on downgrade 18 -> 17")
            } catch (ex: AppDatabase.UnsupportedDatabaseMigrationException) {
                assertEquals(downgradeDbName, ex.databaseName)
                assertEquals(18, ex.oldVersion)
                assertEquals(17, ex.newVersion)
                assertTrue(ex.message!!.contains("downgrade blocked", ignoreCase = true))
                assertTrue(ex.message!!.contains("preserved untouched", ignoreCase = true))

                val recorded = AppDatabase.migrationFailureState.value
                assertNotNull(recorded)
                assertTrue(recorded!!.isDowngrade)
                assertEquals(18, recorded.oldVersion)
                assertEquals(17, recorded.newVersion)
            }
        } finally {
            openingDb.close()
        }

        // Verify original DB file still exists and every row & schema version is untouched
        assertTrue(dbFile.exists())
        assertTrue(dbFile.length() >= initialSize)
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            assertEquals(18, raw.version)
            raw.rawQuery("SELECT id, totalAmount FROM orders WHERE id = 'ORD-CRITICAL-1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(9850.50, c.getDouble(1), 0.001)
            }
            raw.rawQuery("SELECT id, entityId FROM sync_outbox WHERE id = 'OUT-CRITICAL-1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ORD-CRITICAL-1", c.getString(1))
            }
        }

        // Also test an unsupported upgrade failure (schema mismatch on v15 -> v16) preserves DB file & rows
        val brokenUpgradeDbName = newTestDbName("vj_upgrade_fail_preserve")
        val brokenFile = context.getDatabasePath(brokenUpgradeDbName)
        createRawSqliteDb(context, brokenUpgradeDbName, version = 15) { db ->
            db.execSQL("CREATE TABLE customer_orders (id INTEGER PRIMARY KEY NOT NULL, customerName TEXT NOT NULL)")
            db.execSQL("INSERT INTO customer_orders (id, customerName) VALUES (99, 'Preserved Customer')")
        }
        AppDatabase.clearMigrationFailureForTest()
        val brokenDb = AppDatabase.buildDatabase(
            context = context,
            dbName = brokenUpgradeDbName,
            allowMainThreadQueries = true,
            attachCallback = false
        )
        try {
            try {
                brokenDb.openHelper.writableDatabase
                fail("Expected UnsupportedDatabaseMigrationException when incompatible v15 schema fails upgrade")
            } catch (ex: AppDatabase.UnsupportedDatabaseMigrationException) {
                assertEquals(brokenUpgradeDbName, ex.databaseName)
                assertEquals(15, ex.oldVersion)
                assertEquals(17, ex.newVersion)
                assertTrue(ex.message!!.contains("preserved untouched", ignoreCase = true))
            }
        } finally {
            brokenDb.close()
        }

        assertTrue(brokenFile.exists())
        SQLiteDatabase.openDatabase(brokenFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            assertEquals(15, raw.version)
            raw.rawQuery("SELECT customerName FROM customer_orders WHERE id = 99", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Preserved Customer", c.getString(0))
            }
        }
    }
}
