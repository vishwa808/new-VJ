package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.OptionalIntegrationStatus
import com.example.data.local.AppDatabase
import com.example.data.local.getFranchiseUsers
import com.example.data.local.reconcileProductionUsers
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.data.repository.AgencyRepository
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.ui.screens.resolveSheetsWebhookCardState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase8AuthSyncAndRulesTest {

    private lateinit var app: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: AgencyRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AgencyRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `finalized authorized accounts match exact IDs emails and exclude old email`() {
        val users = getFranchiseUsers()
        val admin1 = users.first { it.id == "USR-ADMIN-01" }
        val admin2 = users.first { it.id == "USR-ADMIN-02" }
        val staff1 = users.first { it.id == "USR-STAFF-01" }

        assertEquals("Vishwa Muthulingam", admin1.name)
        assertEquals("capvishwavs360d@gmail.com", admin1.email)
        assertEquals("7708259562", admin1.phone)
        assertEquals("ALL", admin1.route)

        assertEquals("Vijay Antony07", admin2.name)
        assertEquals("mlsrivijay65@gmail.com", admin2.email)
        assertEquals("7708701466", admin2.phone)
        assertEquals("ALL", admin2.route)

        assertEquals("Vijay", staff1.name)
        assertEquals("vjagencywork@gmail.com", staff1.email)
        assertTrue(users.none { it.email.equals("vijayantony2000@gmail.com", ignoreCase = true) })
    }

    @Test
    fun `reconcileProductionUsers and upsertStaffFromCloud preserve non-blank linked googleEmail`() = runBlocking {
        val customStaff = UserEntity(
            id = "USR-STAFF-99",
            name = "Ravi",
            phone = "9876543210",
            pin = "2222",
            role = UserRole.STAFF,
            route = "Line 2: North Main Road & High School Beat",
            isActive = true,
            deviceId = "DEV-99",
            email = "ravi.vj@gmail.com"
        )
        database.userDao().insertUser(customStaff)

        // Incoming cloud update with blank googleEmail must NOT wipe local non-blank email
        repository.upsertStaffFromCloud(
            staffId = "USR-STAFF-99",
            name = "Ravi",
            phone = "9876543210",
            route = "Line 2: North Main Road & High School Beat",
            role = UserRole.STAFF,
            deviceId = "DEV-99",
            googleEmail = "",
            isActive = true
        )
        reconcileProductionUsers(database)

        val loaded = repository.getUserById("USR-STAFF-99")
        assertEquals("ravi.vj@gmail.com", loaded?.email)
    }

    @Test
    fun `resolveSheetsWebhookCardState handles standby syncing connected and error states`() {
        val workbook = com.example.data.sheets.GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet-1",
            spreadsheetTitle = "VJ Agency Live Orders",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-1",
            connectedEmail = "capvishwavs360d@gmail.com"
        )
        val standby = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.NeedsSetup,
            hasWebhook = false,
            isSheetSyncing = false
        )
        assertEquals(OptionalIntegrationStatus.OPTIONAL_STANDBY, standby.status)
        assertFalse(standby.isConnected)

        val syncing = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Syncing(workbook),
            hasWebhook = true,
            isSheetSyncing = true
        )
        assertEquals("SYNCING", syncing.label)
        assertTrue(syncing.isWorking)

        val connected = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Connected(workbook),
            hasWebhook = true,
            isSheetSyncing = false
        )
        assertEquals("WEBHOOK LIVE", connected.label)
        assertTrue(connected.isConnected)

        val error = resolveSheetsWebhookCardState(
            sheetsState = GoogleSheetsConnectionState.Error("Timeout"),
            hasWebhook = true,
            isSheetSyncing = false
        )
        assertEquals(OptionalIntegrationStatus.CONFIGURED_ERROR, error.status)
        assertTrue(error.isError)
        assertEquals("Timeout", error.errorMessage)
    }
}
