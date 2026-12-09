package com.example

import androidx.room.Room
import com.example.data.local.AppDatabase
import com.example.data.model.ProductEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReactiveStockSyncTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: AgencyRepository

    private val adminUser = UserEntity(
        id = "USR-ADMIN-01",
        name = "VJ Admin",
        phone = "9876543210",
        pin = "1234",
        role = UserRole.ADMIN,
        route = "All Lines",
        deviceId = "ADMIN-DEV-1"
    )

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeAllProducts_emitsImmediateUpdateWithoutDuplicateRows() = runBlocking {
        val initial = ProductEntity(
            id = "PROD-TEST-MLK",
            name = "Test Full Cream Milk",
            sku = "VJ-TST-500",
            category = "Milk",
            packSize = "500ML",
            trayCount = 24,
            unit = "Tray (24 x 500ML)",
            mrp = 1200.0,
            sellingPrice = 1140.0,
            purchaseCost = 1090.0,
            stockQty = 50
        )
        db.productDao().insertProducts(listOf(initial))

        val before = db.productDao().observeAllProducts().first()
        assertEquals(1, before.size)
        assertEquals(50, before.first().stockQty)

        // Direct primary-key @Update
        val updatedCount = db.productDao().updateProduct(
            initial.copy(stockQty = 75, sellingPrice = 1160.0)
        )
        assertEquals(1, updatedCount)

        val afterDirect = db.productDao().observeAllProducts().first()
        assertEquals(1, afterDirect.size)
        assertEquals(75, afterDirect.first().stockQty)
        assertEquals(1160.0, afterDirect.first().sellingPrice, 0.01)

        // Repository restock + pricing outbox mutation
        val res = repository.updateProductInventoryAndPricingWithOutbox(
            productId = initial.id,
            mrp = 1210.0,
            sellingPrice = 1175.0,
            purchaseCost = 1100.0,
            addStockQuantity = 10,
            overwriteStockQuantity = null,
            admin = adminUser
        )
        assertTrue(res.isSuccess)

        val afterRepo = repository.observeAllProducts().first()
        assertEquals(1, afterRepo.size)
        assertEquals(85, afterRepo.first().stockQty)
        assertEquals(1175.0, afterRepo.first().sellingPrice, 0.01)
    }

    @Test
    fun restockProductWithOutbox_appliesExactDeltaOnExistingProduct() = runBlocking {
        val initial = ProductEntity(
            id = "PROD-TEST-CRD",
            name = "Test Curd",
            sku = "VJ-CRD-500",
            category = "Curd",
            packSize = "500ML",
            trayCount = 24,
            unit = "Tray (24 x 500ML)",
            mrp = 1080.0,
            sellingPrice = 984.0,
            purchaseCost = 948.0,
            stockQty = 20
        )
        db.productDao().insertProducts(listOf(initial))

        val res = repository.restockProductWithOutbox(initial.id, 15, adminUser)
        assertTrue(res.isSuccess)

        val emitted = db.productDao().observeAllProducts().first()
        assertEquals(1, emitted.size)
        assertEquals(35, emitted.first().stockQty)
    }
}
