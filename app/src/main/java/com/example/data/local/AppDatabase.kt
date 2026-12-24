package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.example.data.model.ArokyaCategoryEntity
import com.example.data.model.ArokyaPurchaseInvoiceEntity
import com.example.data.model.ArokyaPurchaseItemEntity
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.AuditLogEntity
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ProductVariantEntity
import com.example.data.model.ReturnReplacementEntity
import com.example.data.model.ShopEntity
import com.example.data.model.SyncOutboxEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Database(
    entities = [
        UserEntity::class,
        ShopEntity::class,
        ProductEntity::class,
        OrderEntity::class,
        OrderItemEntity::class,
        DailyClosingEntity::class,
        ReturnReplacementEntity::class,
        SyncOutboxEntity::class,
        AuditLogEntity::class,
        ArokyaSupplierEntity::class,
        ArokyaPurchaseInvoiceEntity::class,
        ArokyaPurchaseItemEntity::class,
        ArokyaCategoryEntity::class,
        com.example.data.model.VanInventoryEntity::class,
        com.example.data.model.VanDispatchEntity::class,
        com.example.data.model.VanDispatchItemEntity::class,
        com.example.data.model.CashCollectionEntity::class,
        ProductVariantEntity::class,
        CustomerOrderEntity::class
    ],
    version = 17,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun shopDao(): ShopDao
    abstract fun productDao(): ProductDao
    abstract fun productVariantDao(): ProductVariantDao
    abstract fun orderDao(): OrderDao
    abstract fun customerOrderDao(): CustomerOrderDao
    abstract fun dailyClosingDao(): DailyClosingDao
    abstract fun returnReplacementDao(): ReturnReplacementDao
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun arokyaSupplierDao(): SupplierDao
    fun supplierDao(): SupplierDao = arokyaSupplierDao()
    abstract fun arokyaPurchaseDao(): ArokyaPurchaseDao
    abstract fun arokyaCategoryDao(): ArokyaCategoryDao
    abstract fun vanDispatchDao(): VanDispatchDao
    abstract fun cashCollectionDao(): CashCollectionDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        // Non-destructive migration preserving existing orders, shops, cash closings, and logs
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS arokya_suppliers (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        supplierCode TEXT NOT NULL,
                        contactPerson TEXT NOT NULL,
                        phone TEXT NOT NULL,
                        plantLocation TEXT NOT NULL,
                        gstin TEXT NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS arokya_purchases (
                        id TEXT PRIMARY KEY NOT NULL,
                        invoiceNumber TEXT NOT NULL,
                        supplierId TEXT NOT NULL,
                        supplierName TEXT NOT NULL,
                        invoiceDate TEXT NOT NULL,
                        totalCratesOrUnits INTEGER NOT NULL,
                        totalPurchaseCost REAL NOT NULL,
                        status TEXT NOT NULL,
                        receivedByAdminId TEXT NOT NULL,
                        receivedByAdminName TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS arokya_purchase_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        purchaseId TEXT NOT NULL,
                        productId TEXT NOT NULL,
                        productName TEXT NOT NULL,
                        packSize TEXT NOT NULL,
                        quantityReceived INTEGER NOT NULL,
                        unitPurchaseCost REAL NOT NULL,
                        lineTotalCost REAL NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE arokya_suppliers ADD COLUMN email TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE arokya_suppliers ADD COLUMN outstandingCreditBalance REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE arokya_suppliers ADD COLUMN paymentTerms TEXT NOT NULL DEFAULT '15 Days Net Credit'")
                db.execSQL("ALTER TABLE arokya_suppliers ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS arokya_categories (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        startingPrice REAL NOT NULL,
                        priceRange TEXT NOT NULL,
                        imageUrl TEXT NOT NULL,
                        description TEXT NOT NULL,
                        productCount INTEGER NOT NULL,
                        displayOrder INTEGER NOT NULL DEFAULT 0,
                        isAvailable INTEGER NOT NULL DEFAULT 1
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS van_inventory (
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
                    CREATE TABLE IF NOT EXISTS van_dispatches (
                        id TEXT PRIMARY KEY NOT NULL,
                        dispatchDate TEXT NOT NULL,
                        staffId TEXT NOT NULL,
                        staffName TEXT NOT NULL,
                        route TEXT NOT NULL,
                        totalTrays INTEGER NOT NULL,
                        totalPieces INTEGER NOT NULL,
                        dispatchedByAdminId TEXT NOT NULL,
                        dispatchedByAdminName TEXT NOT NULL,
                        status TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS van_dispatch_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dispatchId TEXT NOT NULL,
                        productId TEXT NOT NULL,
                        productName TEXT NOT NULL,
                        trayQuantity INTEGER NOT NULL,
                        pieceQuantity INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cash_collections (
                        id TEXT PRIMARY KEY NOT NULL,
                        receiptNumber TEXT NOT NULL,
                        shopId TEXT NOT NULL,
                        shopName TEXT NOT NULL,
                        route TEXT NOT NULL,
                        staffId TEXT NOT NULL,
                        staffName TEXT NOT NULL,
                        amountCollected REAL NOT NULL,
                        paymentMode TEXT NOT NULL DEFAULT 'CASH',
                        collectedFromPerson TEXT NOT NULL DEFAULT '',
                        notes TEXT NOT NULL DEFAULT '',
                        count500 INTEGER NOT NULL DEFAULT 0,
                        count200 INTEGER NOT NULL DEFAULT 0,
                        count100 INTEGER NOT NULL DEFAULT 0,
                        count50 INTEGER NOT NULL DEFAULT 0,
                        count20 INTEGER NOT NULL DEFAULT 0,
                        count10 INTEGER NOT NULL DEFAULT 0,
                        countCoins INTEGER NOT NULL DEFAULT 0,
                        collectionDate TEXT NOT NULL,
                        isSyncedToSupabase INTEGER NOT NULL DEFAULT 0,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS product_variants (
                        id TEXT PRIMARY KEY NOT NULL,
                        productId TEXT NOT NULL,
                        attributeType TEXT NOT NULL DEFAULT 'Size',
                        attributeValue TEXT NOT NULL,
                        variantName TEXT NOT NULL,
                        sku TEXT NOT NULL,
                        stockQty INTEGER NOT NULL DEFAULT 0,
                        priceAdjustment REAL NOT NULL DEFAULT 0.0,
                        mrpAdjustment REAL NOT NULL DEFAULT 0.0,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE order_items ADD COLUMN variantId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE order_items ADD COLUMN variantName TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE arokya_purchases ADD COLUMN batchSummary TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE arokya_purchase_items ADD COLUMN batchNumber TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN email TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_closings ADD COLUMN handoverStatus TEXT NOT NULL DEFAULT 'VERIFIED_LOCKED'")
                db.execSQL("ALTER TABLE daily_closings ADD COLUMN verifiedByAdminId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE daily_closings ADD COLUMN verifiedByAdminName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE daily_closings ADD COLUMN verifiedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS customer_orders (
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
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN packSize TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN trayCount INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN customerType TEXT NOT NULL DEFAULT 'Retailer'")
                db.execSQL("ALTER TABLE orders ADD COLUMN totalPurchaseCost REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE orders ADD COLUMN netProfit REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE order_items ADD COLUMN category TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE order_items ADD COLUMN qtyPieces INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE order_items ADD COLUMN unitPurchaseCost REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE order_items ADD COLUMN netProfit REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sync_outbox ADD COLUMN firestoreStatus TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE sync_outbox ADD COLUMN sheetsStatus TEXT NOT NULL DEFAULT 'NOT_APPLICABLE'")
                db.execSQL("ALTER TABLE sync_outbox ADD COLUMN lastError TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE sync_outbox ADD COLUMN lastAttemptAt INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN remoteDocId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN createdByUid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN createdByStaffId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN assignedStaffId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN assignedStaffName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customer_orders ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE customer_orders SET remoteDocId = 'CO-' || id WHERE remoteDocId = ''")
                db.execSQL("UPDATE customer_orders SET updatedAt = orderDate WHERE updatedAt = 0")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_customer_orders_remoteDocId ON customer_orders(remoteDocId)")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
            }
        }

        const val DATABASE_NAME = "ganonora_vijay_agency.db"
        const val CURRENT_DB_VERSION = 17
        private const val TAG = "AppDatabase"

        private val _migrationFailureState = MutableStateFlow<DatabaseMigrationErrorState?>(null)
        val migrationFailureState: StateFlow<DatabaseMigrationErrorState?> =
            _migrationFailureState.asStateFlow()

        internal fun clearMigrationFailureForTest() {
            _migrationFailureState.value = null
        }

        val ALL_MIGRATIONS: Array<Migration>
            get() = arrayOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17
            )

        internal fun buildDatabase(
            context: Context,
            dbName: String = DATABASE_NAME,
            allowMainThreadQueries: Boolean = false,
            attachCallback: Boolean = true,
            extraMigrations: Array<Migration> = emptyArray()
        ): AppDatabase {
            val builder = Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                dbName
            )
                .openHelperFactory(SafeMigrationOpenHelperFactory())
                .addMigrations(*ALL_MIGRATIONS, *extraMigrations)

            if (attachCallback) {
                builder.addCallback(DatabaseCallback())
            }
            if (allowMainThreadQueries) {
                builder.allowMainThreadQueries()
            }
            return builder.build()
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = buildDatabase(context = context)
                INSTANCE = instance
                instance
            }
        }
    }

    data class DatabaseMigrationErrorState(
        val databaseName: String,
        val oldVersion: Int?,
        val newVersion: Int,
        val isDowngrade: Boolean,
        val message: String,
        val timestampMs: Long = System.currentTimeMillis()
    )

    class UnsupportedDatabaseMigrationException(
        val databaseName: String,
        val oldVersion: Int?,
        val newVersion: Int,
        message: String,
        cause: Throwable? = null
    ) : IllegalStateException(message, cause)

    private class SafeMigrationOpenHelperFactory(
        private val delegate: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory()
    ) : SupportSQLiteOpenHelper.Factory {

        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val delegateCallback = configuration.callback
            val dbName = configuration.name ?: DATABASE_NAME
            val wrappedCallback = object : SupportSQLiteOpenHelper.Callback(delegateCallback.version) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    delegateCallback.onConfigure(db)
                }

                override fun onCreate(db: SupportSQLiteDatabase) {
                    delegateCallback.onCreate(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    try {
                        delegateCallback.onUpgrade(db, oldVersion, newVersion)
                        _migrationFailureState.value = null
                    } catch (t: Throwable) {
                        val actionMessage =
                            "Safe Room upgrade stopped for $dbName (v$oldVersion -> v$newVersion): " +
                                "${t.message ?: "unsupported migration path"}. Original database files " +
                                "were preserved untouched without dropping tables. Install a compatible app version."
                        _migrationFailureState.value = DatabaseMigrationErrorState(
                            databaseName = dbName,
                            oldVersion = oldVersion,
                            newVersion = newVersion,
                            isDowngrade = false,
                            message = actionMessage
                        )
                        Log.e(TAG, actionMessage, t)
                        throw UnsupportedDatabaseMigrationException(
                            databaseName = dbName,
                            oldVersion = oldVersion,
                            newVersion = newVersion,
                            message = actionMessage,
                            cause = t
                        )
                    }
                }

                override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    try {
                        delegateCallback.onDowngrade(db, oldVersion, newVersion)
                    } catch (t: Throwable) {
                        val actionMessage =
                            "Database downgrade blocked for $dbName (v$oldVersion -> v$newVersion) to " +
                                "prevent destructive table reset. Original database files were preserved " +
                                "untouched. Reinstall app version supporting schema v$oldVersion or newer."
                        _migrationFailureState.value = DatabaseMigrationErrorState(
                            databaseName = dbName,
                            oldVersion = oldVersion,
                            newVersion = newVersion,
                            isDowngrade = true,
                            message = actionMessage
                        )
                        Log.e(TAG, actionMessage, t)
                        throw UnsupportedDatabaseMigrationException(
                            databaseName = dbName,
                            oldVersion = oldVersion,
                            newVersion = newVersion,
                            message = actionMessage,
                            cause = t
                        )
                    }
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    delegateCallback.onOpen(db)
                }

                override fun onCorruption(db: SupportSQLiteDatabase) {
                    delegateCallback.onCorruption(db)
                }
            }

            val safeConfig = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name)
                .callback(wrappedCallback)
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(false)
                .build()

            return delegate.create(safeConfig)
        }
    }

    private class DatabaseCallback : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            INSTANCE?.let { database ->
                CoroutineScope(Dispatchers.IO).launch {
                    populateInitialData(database)
                }
            }
        }

        override fun onOpen(db: SupportSQLiteDatabase) {
            super.onOpen(db)
            db.enableWriteAheadLogging()
            db.execSQL("PRAGMA synchronous = NORMAL;")
            INSTANCE?.let { database ->
                CoroutineScope(Dispatchers.IO).launch {
                    ensureCsvCatalogComplete(database)
                }
            }
        }
    }
}

/**
 * Ensures all 12 CSV products exist locally (using OnConflictStrategy.IGNORE so Admin-edited prices
 * and live stock counts are preserved) and purges any legacy PROD-ARO / PROD-HAT IDs.
 */
suspend fun ensureCsvCatalogComplete(database: AppDatabase) {
    reconcileProductionUsers(database)

    if (database.productDao().countLegacyProducts() > 0) {
        database.productDao().deleteLegacyProducts()
    }
    if (database.productDao().getProductCount() == 0) {
        seedArokyaCatalogIfEmpty(database)
        return
    }
    // Insert any missing CSV products (IGNORE keeps existing edited stock/rates intact)
    database.productDao().insertProducts(getArokyaDairyProducts())

    val existingCatIds = database.arokyaCategoryDao().getAllCategoriesList().map { it.id }.toSet()
    val missingCats = getArokyaCategories().filter { it.id !in existingCatIds }
    if (missingCats.isNotEmpty()) {
        database.arokyaCategoryDao().insertCategories(missingCats)
    }

    val existingSupIds = database.arokyaSupplierDao().getAllSuppliersList().map { it.id }.toSet()
    val missingSuppliers = getArokyaSuppliers().filter { it.id !in existingSupIds }
    if (missingSuppliers.isNotEmpty()) {
        database.arokyaSupplierDao().insertSuppliers(missingSuppliers)
    }
}

private val LEGACY_DEMO_USER_IDS = setOf("USR-STAFF-02", "USR-STAFF-03", "USR-STAFF-04")
private val LEGACY_DEMO_USER_NAMES = setOf(
    "vijay sharma (admin 1)",
    "vijay sharma",
    "brother sharma (co-admin)",
    "brother sharma",
    "rajesh kumar",
    "suresh murugan",
    "vijay anand",
    "karthik raja",
    "employee 2"
)

/**
 * Ensures ONLY the exact production Admin and Employee accounts exist as defaults,
 * purging any legacy demo/placeholder accounts from earlier builds while preserving
 * any custom staff accounts dynamically created by Admin.
 */
suspend fun reconcileProductionUsers(database: AppDatabase) {
    val userDao = database.userDao()
    val existingUsers = userDao.getAllUsersList()
    val canonicalUsers = getFranchiseUsers()
    val canonicalIds = canonicalUsers.map { it.id }.toSet()

    val legacyIdsToDelete = existingUsers
        .filter { user ->
            val lowerName = user.name.trim().lowercase()
            user.id in LEGACY_DEMO_USER_IDS ||
                (lowerName in LEGACY_DEMO_USER_NAMES && user.id !in canonicalIds)
        }
        .map { it.id }

    if (legacyIdsToDelete.isNotEmpty()) {
        userDao.deleteUsersByIds(legacyIdsToDelete)
    }

    for (canonical in canonicalUsers) {
        val existing = existingUsers.firstOrNull { it.id == canonical.id }
        if (existing == null) {
            userDao.insertUser(canonical)
        } else if (
            existing.name != canonical.name ||
            existing.role != canonical.role ||
            existing.pin.isBlank() ||
            (existing.email.isBlank() && canonical.email.isNotBlank()) ||
            (existing.phone.isBlank() && canonical.phone.isNotBlank())
        ) {
            userDao.insertUser(
                existing.copy(
                    name = canonical.name,
                    role = canonical.role,
                    phone = if (existing.phone.isNotBlank()) existing.phone else canonical.phone,
                    pin = if (existing.pin.isBlank()) canonical.pin else existing.pin,
                    isActive = if (canonical.role == UserRole.ADMIN) true else existing.isActive,
                    email = if (existing.email.isNotBlank()) existing.email else canonical.email
                )
            )
        }
    }
}

suspend fun seedArokyaCatalogIfEmpty(database: AppDatabase) {
    // Purge any legacy PROD-ARO-* / PROD-HAT-* items if they ever remain
    if (database.productDao().countLegacyProducts() > 0) {
        database.productDao().deleteLegacyProducts()
    }

    val existingCount = database.productDao().getProductCount()
    if (existingCount > 0) {
        // Backfill missing CSV SKUs without overwriting Admin edits
        database.productDao().insertProducts(getArokyaDairyProducts())
        val existingCatIds = database.arokyaCategoryDao().getAllCategoriesList().map { it.id }.toSet()
        val missingCats = getArokyaCategories().filter { it.id !in existingCatIds }
        if (missingCats.isNotEmpty()) {
            database.arokyaCategoryDao().insertCategories(missingCats)
        }
        val existingSupIds = database.arokyaSupplierDao().getAllSuppliersList().map { it.id }.toSet()
        val missingSuppliers = getArokyaSuppliers().filter { it.id !in existingSupIds }
        if (missingSuppliers.isNotEmpty()) {
            database.arokyaSupplierDao().insertSuppliers(missingSuppliers)
        }
        return
    }

    // Seed the exact 12 VJ Agency products with product-specific pack sizes & individual tray counts
    val catalogProducts = getArokyaDairyProducts()
    database.productDao().insertProducts(catalogProducts)

    // Seed matching product categories
    val categories = getArokyaCategories()
    database.arokyaCategoryDao().insertCategories(categories)

    // Ensure suppliers exist
    val suppliers = getArokyaSuppliers()
    database.arokyaSupplierDao().insertSuppliers(suppliers)

    // Ensure initial Arokya purchase invoice is logged
    val initialPurchase = ArokyaPurchaseInvoiceEntity(
        id = "PUR-ARO-20261101-01",
        invoiceNumber = "HAPL/DEP/2026/8941",
        supplierId = "SUP-ARO-PLANT-01",
        supplierName = "Hatsun Agro Product Ltd. - Arokya Dairy Plant",
        invoiceDate = "2026-11-01",
        totalCratesOrUnits = 310,
        totalPurchaseCost = 186350.00,
        status = "RECEIVED_AND_STOCKED",
        receivedByAdminId = "USR-ADMIN-01",
        receivedByAdminName = "Vijay Antony07",
        notes = "Morning milk van delivery received at cold store (4°C maintained). Crates verified.",
        createdAt = System.currentTimeMillis() - 3600000
    )
    database.arokyaPurchaseDao().insertPurchase(initialPurchase)

    // Ensure exact production Admin and Employee accounts exist
    reconcileProductionUsers(database)

    // Ensure Retailer shops exist
    val franchiseShops = getFranchiseShops()
    database.shopDao().insertShops(franchiseShops)

    // Ensure initial Van Inventory exists for primary delivery route
    seedInitialVanInventoryIfEmpty(database)
}

fun getFranchiseUsers(): List<UserEntity> {
    return listOf(
        UserEntity(
            id = "USR-ADMIN-01",
            name = "Vishwa Muthulingam",
            phone = "7708259562",
            pin = "7777",
            role = UserRole.ADMIN,
            route = "ALL",
            deviceId = "VJ-ADMIN-01",
            email = "capvishwavs360d@gmail.com"
        ),
        UserEntity(
            id = "USR-ADMIN-02",
            name = "Vijay Antony07",
            phone = "7708701466",
            pin = "7707",
            role = UserRole.ADMIN,
            route = "ALL",
            deviceId = "VJ-ADMIN-02",
            email = "mlsrivijay65@gmail.com"
        ),
        UserEntity(
            id = "USR-STAFF-01",
            name = "Vijay",
            phone = "9000000001",
            pin = "1111",
            role = UserRole.STAFF,
            route = "Line 1: Central Bazaar & Station Beat",
            deviceId = "VJ-LINE-01",
            email = "vjagencywork@gmail.com"
        )
    )
}

fun getFranchiseShops(): List<ShopEntity> {
    return listOf(
        ShopEntity(
            id = "SHP-001",
            name = "Shree Ganesh Kirana & Dairy",
            ownerName = "Ramesh Bhai Patel",
            phone = "9893012345",
            address = "Shop 14, Main Bazaar, Near Old Bus Stand",
            route = "Line 1: Central Bazaar & Station Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-002",
            name = "Balaji Super Daily Needs & Milk Point",
            ownerName = "Sunil Verma",
            phone = "9893023456",
            address = "Shop 5, Gandhi Chowk",
            route = "Line 1: Central Bazaar & Station Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-003",
            name = "Jai Maa Provision & Tea Stall",
            ownerName = "Mohan Lal Sahu",
            phone = "9893034567",
            address = "82 Ring Road, South Extension",
            route = "Line 2: North Main Road & High School Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-004",
            name = "Kalyan Traders & Dairy Booth",
            ownerName = "Deepankar Roy",
            phone = "9893045678",
            address = "Plot 11, Transport Nagar Market",
            route = "Line 2: North Main Road & High School Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-005",
            name = "Annapurna Dairy Corner & Milk Parlour",
            ownerName = "K. Venkatesh",
            phone = "9893056789",
            address = "Plot 24, Industrial Estate Main Gate",
            route = "Line 3: South Bypass & Industrial Area Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-006",
            name = "Sai Ram Refreshment & Daily Needs",
            ownerName = "R. Selvam",
            phone = "9893067890",
            address = "Shop 9, Toll Plaza Junction, South Bypass",
            route = "Line 3: South Bypass & Industrial Area Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-007",
            name = "Maruthi Dairy & General Store",
            ownerName = "T. Murugesan",
            phone = "9893078901",
            address = "45 West Ring Road, Bypass Corner",
            route = "Line 4: West Ring Road & Suburbs Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        ),
        ShopEntity(
            id = "SHP-008",
            name = "Sri Lakshmi Milk Center & Sweets",
            ownerName = "P. Arumugam",
            phone = "9893089012",
            address = "12 Suburb Junction, West Extension",
            route = "Line 4: West Ring Road & Suburbs Beat",
            registeredByStaffId = "USR-STAFF-01",
            registeredByStaffName = "Vijay"
        )
    )
}

suspend fun seedInitialVanInventoryIfEmpty(database: AppDatabase) {
    val existingInventory = database.vanDispatchDao().getVanInventory("USR-STAFF-01")
    if (existingInventory.isEmpty()) {
        val arokyaProducts = getArokyaDairyProducts()
        val initialVanStocks = mutableListOf<com.example.data.model.VanInventoryEntity>()
        val staffList = listOf("USR-STAFF-01")
        for (staffId in staffList) {
            for (product in arokyaProducts.take(6)) {
                initialVanStocks.add(
                    com.example.data.model.VanInventoryEntity(
                        staffId = staffId,
                        productId = product.id,
                        productName = product.name,
                        trayStock = 10,
                        pieceStock = product.safeTrayCount,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        database.vanDispatchDao().upsertVanInventory(initialVanStocks)
    }
}

suspend fun populateInitialData(database: AppDatabase) {
    // 1. Initial Production Accounts
    reconcileProductionUsers(database)

    // 2. Initial Retailer Shops
    val shops = getFranchiseShops()
    database.shopDao().insertShops(shops)

    // 3. Arokya Dairy Catalog & Suppliers
    seedArokyaCatalogIfEmpty(database)

    // 4. Audit Log
    database.auditLogDao().insertLog(
        AuditLogEntity(
            userId = "USR-ADMIN-01",
            userName = "Vijay Antony07",
            action = "VJ_AROKYA_SYSTEM_INIT",
            details = "VJ Agency Distribution Management System initialized with production Admin and Delivery Employee accounts."
        )
    )
}

fun getArokyaSuppliers(): List<ArokyaSupplierEntity> {
    return listOf(
        ArokyaSupplierEntity(
            id = "SUP-ARO-PLANT-01",
            name = "Hatsun Agro Product Ltd. - Arokya Dairy Plant",
            supplierCode = "HAPL-ARO-01",
            contactPerson = "Murugan K. (Logistics Officer)",
            phone = "044-24501234",
            email = "dispatch.arokya@hatsun.com",
            plantLocation = "Central Processing Dairy Plant & Cold Chain Depot",
            gstin = "33AAACH1234A1Z5",
            outstandingCreditBalance = 186350.00,
            paymentTerms = "15 Days Net Credit"
        ),
        ArokyaSupplierEntity(
            id = "SUP-ARO-COLD-02",
            name = "Arokya Chilling Center & Regional Depot",
            supplierCode = "HAPL-ARO-02",
            contactPerson = "S. Ramanathan (Cold Chain In-Charge)",
            phone = "044-24505678",
            email = "depot.coldhub@hatsun.com",
            plantLocation = "District Cold Hub (Chilled Vans Logistics)",
            gstin = "33AAACH1234A1Z5",
            outstandingCreditBalance = 42500.00,
            paymentTerms = "Weekly Settlement"
        )
    )
}

/**
 * Authoritative VJ Agency 12-product catalog loaded from the user's attached VJ Agency.csv.
 * Every product carries its own packSize and individual trayCount (pieces per tray):
 * - Tray MRP = Single Piece MRP × trayCount
 * - Tray Retailer Price (sellingPrice) = Single Piece Retailer Price × trayCount
 * - Tray Purchase Rate (purchaseCost) = Single Piece Purchase Rate × trayCount
 * - Agency Profit / Tray = sellingPrice - purchaseCost (CSV "Profit from retailer")
 * - Customer Profit / Tray = mrp - purchaseCost (CSV "Profit from customer")
 */
fun getArokyaDairyProducts(): List<ProductEntity> {
    return listOf(
        ProductEntity(
            id = "PROD-VJ-MLK-FC500",
            sku = "VJ-MLK-FC500",
            name = "500ML MILK (Full Cream)",
            category = "Milk",
            packSize = "500ML",
            trayCount = 28,
            unit = "Tray of 28 (500ML)",
            stockQty = 40,
            mrp = 1204.00,          // ₹43.00 × 28
            sellingPrice = 1148.00, // ₹41.00 × 28 (Retailer profit: ₹42.00)
            purchaseCost = 1106.00  // ₹39.50 × 28 (Customer profit: ₹98.00)
        ),
        ProductEntity(
            id = "PROD-VJ-MLK-TM500",
            sku = "VJ-MLK-TM500",
            name = "500ML MILK (Toned Milk)",
            category = "Milk",
            packSize = "500ML",
            trayCount = 28,
            unit = "Tray of 28 (500ML)",
            stockQty = 30,
            mrp = 0.00,             // Blank/0 in CSV — editable anytime by Admin
            sellingPrice = 0.00,
            purchaseCost = 0.00
        ),
        ProductEntity(
            id = "PROD-VJ-MLK-SM500",
            sku = "VJ-MLK-SM500",
            name = "500ML MILK (Standardized Milk)",
            category = "Milk",
            packSize = "500ML",
            trayCount = 28,
            unit = "Tray of 28 (500ML)",
            stockQty = 50,
            mrp = 1064.00,          // ₹38.00 × 28
            sellingPrice = 1008.00, // ₹36.00 × 28 (Retailer profit: ₹35.00)
            purchaseCost = 973.00   // ₹34.75 × 28 (Customer profit: ₹91.00)
        ),
        ProductEntity(
            id = "PROD-VJ-CRD-500",
            sku = "VJ-CRD-500",
            name = "500ML CURD",
            category = "Curd",
            packSize = "500ML",
            trayCount = 24,
            unit = "Tray of 24 (500ML)",
            stockQty = 35,
            mrp = 1080.00,          // ₹45.00 × 24
            sellingPrice = 984.00,  // ₹41.00 × 24 (Retailer profit: ₹36.00)
            purchaseCost = 948.00   // ₹39.50 × 24 (Customer profit: ₹132.00)
        ),
        ProductEntity(
            id = "PROD-VJ-PNR-200",
            sku = "VJ-PNR-200",
            name = "200G Paneer",
            category = "Paneer",
            packSize = "200G",
            trayCount = 12,
            unit = "Tray of 12 (200G)",
            stockQty = 25,
            mrp = 1680.00,          // ₹140.00 × 12
            sellingPrice = 1320.00, // ₹110.00 × 12 (Retailer profit: ₹148.08)
            purchaseCost = 1171.92  // ₹97.66 × 12 (Customer profit: ₹508.08)
        ),
        ProductEntity(
            id = "PROD-VJ-BML-140",
            sku = "VJ-BML-140",
            name = "140ML Jeera Butter Milk",
            category = "Buttermilk",
            packSize = "140ML",
            trayCount = 12,
            unit = "Tray of 12 (140ML)",
            stockQty = 40,
            mrp = 120.00,           // ₹10.00 × 12
            sellingPrice = 108.00,  // ₹9.00 × 12 (Retailer profit: ₹6.96)
            purchaseCost = 101.04   // ₹8.42 × 12 (Customer profit: ₹18.96)
        ),
        ProductEntity(
            id = "PROD-VJ-BML-180",
            sku = "VJ-BML-180",
            name = "180ML Butter Milk",
            category = "Buttermilk",
            packSize = "180ML",
            trayCount = 61,
            unit = "Tray of 61 (180ML)",
            stockQty = 35,
            mrp = 610.00,           // ₹10.00 × 61
            sellingPrice = 488.00,  // ₹8.00 × 61 (Retailer profit: ₹38.43)
            purchaseCost = 449.57   // ₹7.37 × 61 (Customer profit: ₹160.43)
        ),
        ProductEntity(
            id = "PROD-VJ-CRD-75C",
            sku = "VJ-CRD-75C",
            name = "75ML CURD (Cup)",
            category = "Curd",
            packSize = "75ML",
            trayCount = 12,
            unit = "Tray of 12 (75ML Cup)",
            stockQty = 45,
            mrp = 120.00,           // ₹10.00 × 12
            sellingPrice = 108.00,  // ₹9.00 × 12 (Retailer profit: ₹6.96)
            purchaseCost = 101.04   // ₹8.42 × 12 (Customer profit: ₹18.96)
        ),
        ProductEntity(
            id = "PROD-VJ-CRD-200C",
            sku = "VJ-CRD-200C",
            name = "200ML CURD (Cup)",
            category = "Curd",
            packSize = "200ML",
            trayCount = 12,
            unit = "Tray of 12 (200ML Cup)",
            stockQty = 40,
            mrp = 360.00,           // ₹30.00 × 12
            sellingPrice = 300.00,  // ₹25.00 × 12 (Retailer profit: ₹42.84)
            purchaseCost = 257.16   // ₹21.43 × 12 (Customer profit: ₹102.84)
        ),
        ProductEntity(
            id = "PROD-VJ-CRD-400C",
            sku = "VJ-CRD-400C",
            name = "400ML CURD (Cup)",
            category = "Curd",
            packSize = "400ML",
            trayCount = 6,
            unit = "Tray of 6 (400ML Cup)",
            stockQty = 35,
            mrp = 360.00,           // ₹60.00 × 6
            sellingPrice = 300.00,  // ₹50.00 × 6 (Retailer profit: ₹42.84)
            purchaseCost = 257.16   // ₹42.86 × 6 (Customer profit: ₹102.84)
        ),
        ProductEntity(
            id = "PROD-VJ-MLK-FC100",
            sku = "VJ-MLK-FC100",
            name = "100ML MILK (Full Cream)",
            category = "Milk",
            packSize = "100ML",
            trayCount = 108,
            unit = "Tray of 108 (100ML)",
            stockQty = 30,
            mrp = 1080.00,          // ₹10.00 × 108
            sellingPrice = 972.00,  // ₹9.00 × 108 (Retailer profit: ₹32.40)
            purchaseCost = 939.60   // ₹8.70 × 108 (Customer profit: ₹140.40)
        ),
        ProductEntity(
            id = "PROD-VJ-CRD-100",
            sku = "VJ-CRD-100",
            name = "100ML CURD",
            category = "Curd",
            packSize = "100ML",
            trayCount = 108,
            unit = "Tray of 108 (100ML)",
            stockQty = 30,
            mrp = 1080.00,          // ₹10.00 × 108
            sellingPrice = 972.00,  // ₹9.00 × 108 (Retailer profit: ₹97.20)
            purchaseCost = 874.80   // ₹8.10 × 108 (Customer profit: ₹205.20)
        )
    )
}

fun getArokyaCategories(): List<ArokyaCategoryEntity> {
    return listOf(
        ArokyaCategoryEntity(
            id = "CAT-VJ-MILK",
            name = "Milk",
            startingPrice = 972.00,
            priceRange = "₹972 - ₹1,148 / tray",
            imageUrl = "https://images.unsplash.com/photo-1550583724-b2692b85b150",
            description = "500ML Full Cream, Toned & Standardized Milk (28 pcs/tray) and 100ML Full Cream Milk (108 pcs/tray).",
            productCount = 4,
            displayOrder = 1,
            isAvailable = true
        ),
        ArokyaCategoryEntity(
            id = "CAT-VJ-CURD",
            name = "Curd",
            startingPrice = 108.00,
            priceRange = "₹108 - ₹984 / tray",
            imageUrl = "https://images.unsplash.com/photo-1571212515416-fef01fc43637",
            description = "500ML Curd (24/tray), 100ML Curd (108/tray), and 75ML, 200ML & 400ML Curd Cups (6-12/tray).",
            productCount = 5,
            displayOrder = 2,
            isAvailable = true
        ),
        ArokyaCategoryEntity(
            id = "CAT-VJ-BUTTERMILK",
            name = "Buttermilk",
            startingPrice = 108.00,
            priceRange = "₹108 - ₹488 / tray",
            imageUrl = "https://images.unsplash.com/photo-1628088062854-d1870b4553da",
            description = "140ML Jeera Butter Milk (12/tray) and 180ML Butter Milk (61/tray).",
            productCount = 2,
            displayOrder = 3,
            isAvailable = true
        ),
        ArokyaCategoryEntity(
            id = "CAT-VJ-PANEER",
            name = "Paneer",
            startingPrice = 1320.00,
            priceRange = "₹1,320 / tray",
            imageUrl = "https://images.unsplash.com/photo-1631452180519-c014fe946bc7",
            description = "Fresh 200G Paneer blocks packed 12 pieces per tray.",
            productCount = 1,
            displayOrder = 4,
            isAvailable = true
        )
    )
}

