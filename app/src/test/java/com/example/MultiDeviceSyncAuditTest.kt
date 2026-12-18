package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CustomerOrderEntity
import com.example.data.model.CustomerOrderStatus
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.repository.CustomerOrderRepository
import com.example.ui.auth.AuthorizedEmailRecord
import com.example.ui.auth.FirebaseAuthRoleResolver
import com.example.ui.auth.FirebaseAuthenticatedRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiDeviceSyncAuditTest {

    @Test
    fun `customer orders from two devices with identical local PKs merge without collision and delete cleanly by remoteDocId`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbDeviceB = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val localRepoB = CustomerOrderRepository(dbDeviceB.customerOrderDao(), dbDeviceB.syncOutboxDao())
            val agencyRepoB = AgencyRepository(dbDeviceB)

            // Device B creates its own local order with id = 1
            val localOrderB = localRepoB.createOrder(
                customerName = "Phone B Shop",
                productName = "500ML MILK (Full Cream)",
                productQuantity = 5,
                orderDate = 1_763_600_000_000L
            ).getOrThrow()
            assertEquals(1L, localOrderB.id)
            assertTrue(localOrderB.remoteDocId.startsWith("CO-"))

            // Phone A independently created an order whose local PK was ALSO id = 1, but distinct UUID remoteDocId
            val incomingFromPhoneA = CustomerOrderEntity(
                id = 1L,
                remoteDocId = "CO-11111111-2222-4333-8444-555555555555",
                customerName = "Phone A Shop",
                productName = "500ML CURD",
                productQuantity = 12,
                orderDate = 1_763_600_500_000L,
                status = CustomerOrderStatus.CONFIRMED.name,
                notes = "Morning route",
                createdByUid = "uid-staff-a",
                createdByStaffId = "USR-STAFF-01",
                assignedStaffId = "USR-STAFF-01",
                assignedStaffName = "Vijay",
                updatedAt = 1_763_600_600_000L
            )

            agencyRepoB.upsertStreamedCustomerOrder(incomingFromPhoneA)

            val allOrders = dbDeviceB.customerOrderDao().getAllOrders().first()
            assertEquals(2, allOrders.size)
            val storedB = dbDeviceB.customerOrderDao().getOrderByRemoteDocId(localOrderB.remoteDocId)
            val storedA = dbDeviceB.customerOrderDao().getOrderByRemoteDocId(incomingFromPhoneA.remoteDocId)
            assertEquals("Phone B Shop", storedB?.customerName)
            assertEquals("Phone A Shop", storedA?.customerName)
            assertNotEquals(storedB?.id, storedA?.id)

            // Updating Phone A's order preserves its generated local id on Phone B and skips stale snapshots
            agencyRepoB.upsertStreamedCustomerOrder(
                incomingFromPhoneA.copy(
                    status = CustomerOrderStatus.DELIVERED.name,
                    updatedAt = 1_763_600_900_000L
                )
            )
            assertEquals(
                CustomerOrderStatus.DELIVERED.name,
                dbDeviceB.customerOrderDao().getOrderByRemoteDocId(incomingFromPhoneA.remoteDocId)?.status
            )

            agencyRepoB.upsertStreamedCustomerOrder(
                incomingFromPhoneA.copy(
                    status = CustomerOrderStatus.PENDING.name,
                    updatedAt = 1_763_600_100_000L
                )
            )
            assertEquals(
                CustomerOrderStatus.DELIVERED.name,
                dbDeviceB.customerOrderDao().getOrderByRemoteDocId(incomingFromPhoneA.remoteDocId)?.status
            )

            // Remote deletion by CO-... UUID removes only Phone A's order and keeps Phone B's id = 1 intact
            agencyRepoB.deleteStreamedCustomerOrderByRemoteId(incomingFromPhoneA.remoteDocId)
            assertNull(dbDeviceB.customerOrderDao().getOrderByRemoteDocId(incomingFromPhoneA.remoteDocId))
            assertEquals("Phone B Shop", dbDeviceB.customerOrderDao().getOrderById(1L)?.customerName)
        } finally {
            dbDeviceB.close()
        }
    }

    @Test
    fun `customer order delete preserves remoteDocId in outbox and blocks zombie resurrection from stale snapshot listener`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val localRepo = CustomerOrderRepository(db.customerOrderDao(), db.syncOutboxDao())
            val agencyRepo = AgencyRepository(db)

            val created = localRepo.createOrder(
                customerName = "Temporary Order Customer",
                productName = "200G Paneer",
                productQuantity = 3
            ).getOrThrow()

            localRepo.deleteOrder(created.id)
            assertNull(localRepo.getOrderById(created.id))

            val pendingDeletes = db.syncOutboxDao().getPendingEvents().filter { it.eventType == "CUSTOMER_ORDER_DELETED" }
            assertEquals(1, pendingDeletes.size)
            assertEquals(created.remoteDocId, pendingDeletes.single().entityId)

            // While delete is pending in outbox, stale cloud snapshot MUST NOT resurrect the deleted order
            agencyRepo.upsertStreamedCustomerOrder(created)
            assertNull(localRepo.getOrderByRemoteDocId(created.remoteDocId))
        } finally {
            db.close()
        }
    }

    @Test
    fun `Room MIGRATION_15_16 preserves existing customer_orders, backfills CO-id remoteDocId, and adds unique index`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vj_mig15_16_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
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
                        db.execSQL(
                            """
                            INSERT INTO customer_orders (id, customerName, productName, productQuantity, orderDate, status, notes)
                            VALUES (7, 'Legacy Dairy Shop', '500ML MILK (Full Cream)', 10, 1763500000000, 'CONFIRMED', 'Keep me')
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_15_16.migrate(rawDb)

        rawDb.query(
            "SELECT id, remoteDocId, customerName, updatedAt, assignedStaffId FROM customer_orders WHERE id = 7"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(7L, cursor.getLong(0))
            assertEquals("CO-7", cursor.getString(1))
            assertEquals("Legacy Dairy Shop", cursor.getString(2))
            assertEquals(1_763_500_000_000L, cursor.getLong(3))
            assertEquals("", cursor.getString(4))
        }
        rawDb.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_customer_orders_remoteDocId'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
        }
        rawDb.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `FirebaseAuthRoleResolver blocks deactivated workspaceAdminEmail and rejects unregistered checked cloud Gmail`() {
        val deactivatedState = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-deactivated",
            email = "deactivated@vjagency.com",
            displayName = "Old Staff",
            workspaceAdminEmail = "deactivated@vjagency.com",
            authorizedEmailRecord = AuthorizedEmailRecord(
                email = "deactivated@vjagency.com",
                staffId = "USR-STAFF-99",
                displayName = "Old Staff",
                role = UserRole.STAFF,
                route = "Line 1",
                isActive = false
            ),
            cloudDirectoryChecked = true
        )
        assertEquals(FirebaseAuthenticatedRole.UNREGISTERED_EMAIL, deactivatedState.role)
        assertTrue(deactivatedState.isDeactivated)
        assertEquals("ACCOUNT_DEACTIVATED_BY_ADMIN", deactivatedState.resolutionSource)

        val uncheckedSheetEmailWhileDirectoryEmpty = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-random",
            email = "random@gmail.com",
            displayName = "Random User",
            workspaceAdminEmail = "random@gmail.com",
            authorizedEmailRecord = null,
            cloudDirectoryChecked = true
        )
        assertEquals(FirebaseAuthenticatedRole.UNREGISTERED_EMAIL, uncheckedSheetEmailWhileDirectoryEmpty.role)
        assertEquals("UNREGISTERED_CLOUD_GMAIL", uncheckedSheetEmailWhileDirectoryEmpty.resolutionSource)

        val bootstrapAdmin = FirebaseAuthRoleResolver.resolveRole(
            uid = "uid-bootstrap",
            email = "capvishwavs360d@gmail.com",
            displayName = "Vishwa",
            cloudDirectoryChecked = true
        )
        assertEquals(FirebaseAuthenticatedRole.ADMIN, bootstrapAdmin.role)
        assertEquals("BOOTSTRAP_ADMIN_EMAIL", bootstrapAdmin.resolutionSource)
    }
}
