package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.drive.AgencyBackupSerializer
import com.example.data.drive.BackupRestoreReport
import com.example.data.drive.DriveBackupRevision
import com.example.data.drive.DriveFolderInfo
import com.example.data.drive.DriveHttpResponse
import com.example.data.drive.GoogleDriveApiClient
import com.example.data.drive.GoogleDriveBackupRepository
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.drive.GoogleDriveConfig
import com.example.data.drive.GoogleDrivePreferences
import com.example.data.drive.GoogleDriveTransport
import com.example.data.local.AppDatabase
import com.example.data.model.ArokyaSupplierEntity
import com.example.data.model.CashCollectionEntity
import com.example.data.model.DailyClosingEntity
import com.example.data.model.OrderEntity
import com.example.data.model.OrderItemEntity
import com.example.data.model.ProductEntity
import com.example.data.model.ShopEntity
import com.example.data.sheets.GoogleSheetsConfig
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.GoogleSheetsPreferences
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.DualPrimaryOverallState
import com.example.ui.components.DualPrimaryStatusDashboardCard
import com.example.ui.components.GoogleDriveBackupCard
import com.example.ui.components.HeaderDriveStatus
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatusStrip
import com.example.ui.components.HeaderRedundancyStatuses
import com.example.ui.components.resolveHeaderRedundancyStatuses
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleDriveBackupAndWorkspaceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Context
    private lateinit var database: AppDatabase

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        GoogleDrivePreferences(appContext).clear()
        GoogleSheetsPreferences(appContext).clear()
    }

    @After
    fun teardown() {
        GoogleDrivePreferences(appContext).clear()
        GoogleSheetsPreferences(appContext).clear()
        database.close()
    }

    private data class RecordedDriveCall(
        val method: String,
        val url: String,
        val accessToken: String,
        val contentType: String,
        val rawBody: String?
    )

    private class FakeGoogleDriveTransport(
        private val responder: (RecordedDriveCall) -> DriveHttpResponse
    ) : GoogleDriveTransport {
        val calls = mutableListOf<RecordedDriveCall>()

        override suspend fun execute(
            method: String,
            url: String,
            accessToken: String,
            contentType: String,
            rawBody: String?
        ): DriveHttpResponse {
            val call = RecordedDriveCall(method, url, accessToken, contentType, rawBody)
            calls.add(call)
            return responder(call)
        }
    }

    private suspend fun seedSampleAgencyData(db: AppDatabase) {
        db.shopDao().insertShop(
            ShopEntity(
                id = "SHP-TEST-01",
                name = "Sri Balaji Dairy Point",
                ownerName = "Karthik",
                phone = "9876543210",
                address = "12 Market Road",
                route = "Line 1",
                registeredByStaffId = "USR-STAFF-01",
                registeredByStaffName = "Rajesh"
            )
        )
        db.productDao().insertProducts(
            listOf(
                ProductEntity(
                    id = "PROD-ARO-SM500",
                    sku = "ARO-SM-500",
                    name = "Arokya Standardised Milk 500ml",
                    category = "Arokya Milk",
                    unit = "Crate of 20",
                    stockQty = 50,
                    mrp = 600.0,
                    sellingPrice = 550.0,
                    purchaseCost = 510.0
                )
            )
        )
        db.arokyaSupplierDao().insertSuppliers(
            listOf(
                ArokyaSupplierEntity(
                    id = "SUP-ARO-01",
                    name = "Hatsun Agro Product Ltd.",
                    supplierCode = "HAPL-01",
                    contactPerson = "Murugan",
                    phone = "044-24501234",
                    plantLocation = "Chennai Depot",
                    gstin = "33AAACH1234A1Z5"
                )
            )
        )
        db.orderDao().insertOrder(
            OrderEntity(
                id = "VJ-ORD-BACKUP-01",
                shopId = "SHP-TEST-01",
                shopName = "Sri Balaji Dairy Point",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh",
                status = "CONFIRMED",
                totalAmount = 1100.0,
                totalRetailerMargin = 100.0,
                paymentMode = "CASH",
                cashReceived = 1100.0,
                deliveryStatus = "DELIVERED",
                isLocked = true,
                idempotencyKey = "IDEM-BK-01"
            )
        )
        db.orderDao().insertOrderItems(
            listOf(
                OrderItemEntity(
                    orderId = "VJ-ORD-BACKUP-01",
                    productId = "PROD-ARO-SM500",
                    productName = "Arokya Standardised Milk 500ml",
                    sku = "ARO-SM-500",
                    unit = "Crate of 20",
                    mrp = 600.0,
                    sellingPrice = 550.0,
                    quantity = 2,
                    lineTotal = 1100.0,
                    lineRetailerMargin = 100.0
                )
            )
        )
        db.dailyClosingDao().insertClosing(
            DailyClosingEntity(
                id = "VJ-CLS-BK-01",
                dateStr = "2026-11-17",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh",
                totalOrders = 1,
                totalExpectedCash = 1100.0,
                actualCountedCash = 1100.0,
                variance = 0.0,
                notes = "Closed clean"
            )
        )
        db.cashCollectionDao().insertCollection(
            CashCollectionEntity(
                id = "COL-BK-01",
                receiptNumber = "RCPT-001",
                shopId = "SHP-TEST-01",
                shopName = "Sri Balaji Dairy Point",
                route = "Line 1",
                staffId = "USR-STAFF-01",
                staffName = "Rajesh",
                amountCollected = 550.0,
                collectionDate = "2026-11-17"
            )
        )
    }

    @Test
    fun `AgencyBackupSerializer round-trips all business tables and logs restore audit`() = runBlocking {
        seedSampleAgencyData(database)

        val bundle = AgencyBackupSerializer.serializeSnapshot(database, appVersionName = "2.0.0")
        assertTrue(bundle.totalRecords >= 7)
        assertEquals(1, bundle.ordersCount)
        assertEquals(64, bundle.sha256Checksum.length)
        assertTrue(bundle.ordersCsv.contains("VJ-ORD-BACKUP-01"))

        val targetDb = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val report = AgencyBackupSerializer.restoreSnapshotAtomically(
                database = targetDb,
                rawJson = bundle.jsonContent,
                fileId = "drive-file-001",
                fileName = "vj_agency_backup_test.json"
            )

            assertTrue(report.checksumVerified)
            assertEquals(1, report.ordersRestored)
            assertEquals(1, report.productsRestored)
            assertEquals(1, report.shopsRestored)
            assertEquals(1, report.suppliersRestored)
            assertEquals(1, report.closingsRestored)
            assertEquals(bundle.totalRecords, report.restoredRecords)

            assertEquals(1, targetDb.orderDao().getAllOrdersList().size)
            assertEquals(1, targetDb.orderDao().getItemsForOrder("VJ-ORD-BACKUP-01").size)
            assertEquals(1, targetDb.cashCollectionDao().getAllCollectionsList().size)
            assertTrue(
                targetDb.auditLogDao().getAllLogsFlow().first().any { it.action == "DRIVE_BACKUP_RESTORED" }
            )
        } finally {
            targetDb.close()
        }
    }

    @Test
    fun `AgencyBackupSerializer rejects tampered snapshot with SecurityException`() = runBlocking {
        seedSampleAgencyData(database)
        val bundle = AgencyBackupSerializer.serializeSnapshot(database)
        val tampered = JSONObject(bundle.jsonContent).apply {
            getJSONArray("orders").getJSONObject(0).put("totalAmount", 999999.0)
        }.toString()

        val targetDb = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        var threwSecurity = false
        try {
            AgencyBackupSerializer.restoreSnapshotAtomically(
                database = targetDb,
                rawJson = tampered,
                fileId = "tampered-file",
                fileName = "tampered.json"
            )
        } catch (_: SecurityException) {
            threwSecurity = true
        } finally {
            targetDb.close()
        }

        assertTrue(threwSecurity)
    }

    @Test
    fun `GoogleDriveBackupRepository creates folder, uploads JSON and CSV, lists revisions, and restores`() = runBlocking {
        seedSampleAgencyData(database)
        var uploadedJsonContent = ""
        var uploadedCsvContent = ""
        var uploadCounter = 0

        val transport = FakeGoogleDriveTransport { call ->
            when {
                call.method == "GET" && call.url.contains("mimeType") && !call.url.contains("parents") -> {
                    DriveHttpResponse(200, JSONObject().put("files", JSONArray()).toString())
                }
                call.method == "POST" && call.url.startsWith("${GoogleDriveConfig.DRIVE_FILES_URL}?fields=") -> {
                    DriveHttpResponse(
                        200,
                        JSONObject()
                            .put("id", "folder-vj-123")
                            .put("name", GoogleDriveConfig.DEFAULT_BACKUP_FOLDER_NAME)
                            .put("webViewLink", "https://drive.google.com/drive/folders/folder-vj-123")
                            .toString()
                    )
                }
                call.method == "POST" && call.url.startsWith(GoogleDriveConfig.DRIVE_UPLOAD_URL) -> {
                    uploadCounter++
                    val body = call.rawBody.orEmpty()
                    if (!body.contains("text/csv") && body.contains("Content-Type: application/json; charset=UTF-8\r\n\r\n")) {
                        val payloadPart = body.substringAfterLast("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                            .substringBefore("\r\n--vj_drive_boundary_")
                        uploadedJsonContent = payloadPart
                    }
                    if (body.contains("text/csv")) {
                        val csvPart = body.substringAfter("Content-Type: text/csv; charset=UTF-8\r\n\r\n")
                            .substringBefore("\r\n--vj_drive_boundary_")
                        uploadedCsvContent = csvPart
                    }
                    DriveHttpResponse(
                        200,
                        JSONObject()
                            .put("id", "file-rev-$uploadCounter")
                            .put("name", if (uploadCounter == 1) "vj_agency_backup_20261117.json" else "vj_agency_orders_20261117.csv")
                            .put("modifiedTime", "2026-11-17T10:00:00Z")
                            .put("size", "2048")
                            .put(
                                "appProperties",
                                JSONObject()
                                    .put("sha256Checksum", "testchecksum")
                                    .put("recordCount", "7")
                            )
                            .toString()
                    )
                }
                call.method == "GET" && call.url.contains("parents") -> {
                    DriveHttpResponse(
                        200,
                        JSONObject().put(
                            "files",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "file-rev-1")
                                    .put("name", "vj_agency_backup_20261117.json")
                                    .put("modifiedTime", "2026-11-17T10:00:00Z")
                                    .put("size", "2048")
                                    .put(
                                        "appProperties",
                                        JSONObject()
                                            .put("sha256Checksum", "testchecksum")
                                            .put("recordCount", "7")
                                    )
                            )
                        ).toString()
                    )
                }
                call.method == "GET" && call.url.contains("/file-rev-1?alt=media") -> {
                    DriveHttpResponse(200, uploadedJsonContent)
                }
                else -> DriveHttpResponse(404, "{}")
            }
        }

        val prefs = GoogleDrivePreferences(appContext)
        val repo = GoogleDriveBackupRepository(
            context = appContext,
            apiClient = GoogleDriveApiClient(transport),
            preferences = prefs
        )

        repo.markDirty()
        assertTrue(repo.isDirty())

        val backupState = repo.performFullBackup(
            context = appContext,
            database = database,
            connectedEmail = "admin@vjagency.in",
            appVersionName = "2.0.0",
            explicitAccessToken = "workspace-token-001"
        ).getOrThrow()

        assertEquals("folder-vj-123", backupState.folder.folderId)
        assertEquals("vj_agency_backup_20261117.json", backupState.lastFileName)
        assertTrue(backupState.recordCount >= 7)
        assertEquals(64, backupState.lastChecksum.length)
        assertFalse(repo.isDirty())
        assertTrue(uploadedCsvContent.contains("VJ-ORD-BACKUP-01"))

        val revisions = repo.listBackupRevisions(
            context = appContext,
            explicitAccessToken = "workspace-token-001"
        ).getOrThrow()
        assertEquals(1, revisions.size)
        assertEquals("file-rev-1", revisions[0].fileId)
        assertEquals(7, revisions[0].recordCount)

        val restoreDb = Room.inMemoryDatabaseBuilder(appContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val report = repo.restoreFromBackupRevision(
                context = appContext,
                database = restoreDb,
                fileId = "file-rev-1",
                fileName = "vj_agency_backup_20261117.json",
                explicitAccessToken = "workspace-token-001"
            ).getOrThrow()

            assertTrue(report.checksumVerified)
            assertEquals(1, report.ordersRestored)
            assertEquals(1, restoreDb.orderDao().getAllOrdersList().size)
        } finally {
            restoreDb.close()
        }
    }

    @Test
    fun `DatabaseStatusViewModel and HeaderRedundancyStatusStrip reflect 3 unified cloud channels`() {
        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_01",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 12
        )
        val folder = DriveFolderInfo(
            folderId = "drive_01",
            folderName = "VJ Agency Backups",
            folderUrl = "https://drive.google.com/drive/folders/drive_01"
        )
        val driveIdle = GoogleDriveBackupState.IdleBackedUp(
            folder = folder,
            lastBackupAt = 1_760_000_000_000L,
            lastFileName = "vj_agency_backup.json",
            lastChecksum = "a".repeat(64),
            recordCount = 24,
            autoBackupEnabled = true,
            latencyMs = 112L
        )

        val allLive = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_760_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 24L,
            googleSheetsState = GoogleSheetsConnectionState.Connected(workbook, latencyMs = 88L),
            googleDriveState = driveIdle
        )

        assertEquals(DualPrimaryOverallState.ALL_PRIMARIES_SYNCED, allLive.overallState)
        assertEquals("Workspace Live Synced", allLive.statusHeadline)
        assertEquals("Firestore + Sheets + Drive", allLive.activePrimaryRoute)
        assertEquals(3, allLive.healthyPrimaryCount)
        assertEquals(3, allLive.configuredPrimaryCount)
        assertEquals(ConnectionHealthStatus.CONNECTED, allLive.googleDrive.status)

        val liveHeader = resolveHeaderRedundancyStatuses(allLive)
        assertEquals(HeaderNodeStatus.ONLINE, liveHeader.firestore)
        assertEquals(HeaderNodeStatus.ONLINE, liveHeader.googleSheets)
        assertEquals(HeaderDriveStatus.DRIVE_OK, liveHeader.googleDrive)

        val backingUp = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_760_000_000_000L,
            firestoreConnected = true,
            googleDriveState = GoogleDriveBackupState.BackingUp(folder)
        )
        assertEquals(HeaderDriveStatus.BACKING_UP, resolveHeaderRedundancyStatuses(backingUp).googleDrive)

        val driveError = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_760_000_000_000L,
            firestoreConnected = true,
            googleDriveState = GoogleDriveBackupState.Error("Drive quota exceeded", folder)
        )
        assertEquals(DualPrimaryOverallState.FAILOVER_ACTIVE, driveError.overallState)
        assertEquals(HeaderDriveStatus.RETRY, resolveHeaderRedundancyStatuses(driveError).googleDrive)
    }

    @Test
    fun `HeaderRedundancyStatusStrip and DualPrimaryStatusDashboardCard render Google Drive status chip`() {
        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_01",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 10
        )
        val folder = DriveFolderInfo(
            folderId = "drive_01",
            folderName = "VJ Agency Backups"
        )
        val clusterState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_760_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 20L,
            googleSheetsState = GoogleSheetsConnectionState.Connected(workbook, latencyMs = 75L),
            googleDriveState = GoogleDriveBackupState.IdleBackedUp(
                folder = folder,
                lastBackupAt = 1_760_000_000_000L,
                lastFileName = "vj_agency_backup.json",
                lastChecksum = "b".repeat(64),
                recordCount = 18,
                autoBackupEnabled = true,
                latencyMs = 95L
            )
        )
        val clickedBadges = mutableListOf<String>()

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    HeaderRedundancyStatusStrip(
                        statuses = resolveHeaderRedundancyStatuses(clusterState),
                        onBadgeClick = { clickedBadges.add(it) }
                    )
                    DualPrimaryStatusDashboardCard(
                        state = clusterState,
                        onRefresh = {},
                        onOpenDiagnostics = {},
                        onOpenSyncHealth = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("header_badge_google_drive").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Drive").assertIsDisplayed()
        composeRule.onNodeWithText("Drive OK").assertIsDisplayed()
        composeRule.onNodeWithTag("db_node_chip_google_drive").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("google_drive"), clickedBadges)
    }

    @Test
    fun `GoogleDriveBackupCard toggles auto backup, triggers backup, and confirms SHA-256 restore`() {
        val folder = DriveFolderInfo(
            folderId = "drive-folder-1",
            folderName = "VJ Agency Backups",
            folderUrl = "https://drive.google.com/drive/folders/drive-folder-1"
        )
        val revision = DriveBackupRevision(
            fileId = "rev-1",
            fileName = "vj_agency_backup_20261117.json",
            modifiedTimeMs = 1_760_000_000_000L,
            sizeBytes = 4096L,
            sha256Checksum = "c".repeat(64),
            recordCount = 42
        )
        val state = GoogleDriveBackupState.IdleBackedUp(
            folder = folder,
            lastBackupAt = 1_760_000_000_000L,
            lastFileName = revision.fileName,
            lastChecksum = revision.sha256Checksum,
            recordCount = 42,
            autoBackupEnabled = true
        )
        val report = BackupRestoreReport(
            fileId = "rev-1",
            fileName = revision.fileName,
            schemaVersion = 2,
            restoredRecords = 42,
            ordersRestored = 10,
            productsRestored = 12,
            shopsRestored = 8,
            suppliersRestored = 2,
            closingsRestored = 4,
            checksumVerified = true
        )

        var backupClicks = 0
        var toggledValue: Boolean? = null
        var restoredRevId: String? = null

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GoogleDriveBackupCard(
                        driveState = state,
                        revisions = listOf(revision),
                        isWorking = false,
                        autoBackupEnabled = true,
                        lastRestoreReport = report,
                        onConnectWorkspace = {},
                        onBackupNow = { backupClicks++ },
                        onRefreshRevisions = {},
                        onOpenDriveFolder = {},
                        onToggleAutoBackup = { toggledValue = it },
                        onRestoreRevision = { restoredRevId = it.fileId }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("card_google_drive_backup").assertIsDisplayed()
        composeRule.onNodeWithText("App-Scoped Drive Backup (drive.file)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("switch_drive_auto_backup").performScrollTo().performClick()
        assertEquals(false, toggledValue)

        composeRule.onNodeWithTag("btn_drive_connect_or_backup").performScrollTo().performClick()
        assertEquals(1, backupClicks)

        composeRule.onNodeWithTag("btn_restore_drive_revision_rev-1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_confirm_drive_restore").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_confirm_drive_restore").performClick()
        composeRule.waitForIdle()
        assertEquals("rev-1", restoredRevId)
    }

    @Test
    fun `Google Drive OAuth configuration uses least-privilege drive file scope isolated from Sheets`() {
        assertFalse(GoogleDriveConfig.ALL_DRIVE_SCOPES.contains("https://www.googleapis.com/auth/drive"))
        assertTrue(GoogleDriveConfig.ALL_DRIVE_SCOPES.contains("https://www.googleapis.com/auth/drive.file"))

        assertFalse(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.contains("https://www.googleapis.com/auth/drive"))
        assertFalse(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.contains("https://www.googleapis.com/auth/drive.file"))
        assertTrue(GoogleSheetsConfig.ALL_WORKSPACE_SCOPES.contains("https://www.googleapis.com/auth/spreadsheets"))

        val workspaceReq = GoogleSheetsOAuthHelper.buildAuthorizationRequest()
        val workspaceScopes = workspaceReq.requestedScopes.map { it.scopeUri }.toSet()
        assertFalse(workspaceScopes.contains("https://www.googleapis.com/auth/drive"))
        assertFalse(workspaceScopes.contains("https://www.googleapis.com/auth/drive.file"))
        assertTrue(workspaceScopes.contains("https://www.googleapis.com/auth/spreadsheets"))

        val driveReq = GoogleSheetsOAuthHelper.buildDriveAuthorizationRequest()
        val driveScopes = driveReq.requestedScopes.map { it.scopeUri }.toSet()
        assertFalse(driveScopes.contains("https://www.googleapis.com/auth/drive"))
        assertTrue(driveScopes.contains("https://www.googleapis.com/auth/drive.file"))

        GoogleSheetsOAuthHelper.clearAllCachedTokensForTest()
        assertFalse(GoogleSheetsOAuthHelper.hasFullDriveScope())
        GoogleSheetsOAuthHelper.cacheDriveToken("token-drive-only", GoogleDriveConfig.ALL_DRIVE_SCOPES)
        GoogleSheetsOAuthHelper.cacheSheetsToken("token-sheets-only", GoogleSheetsConfig.SHEETS_ONLY_SCOPES)
        assertFalse(GoogleSheetsOAuthHelper.hasFullDriveScope())
        assertEquals("token-drive-only", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertEquals("token-sheets-only", GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
        GoogleSheetsOAuthHelper.clearSheetsCachedToken()
        assertEquals("token-drive-only", GoogleSheetsOAuthHelper.getCachedDriveTokenOrNull())
        assertNull(GoogleSheetsOAuthHelper.getCachedSheetsTokenOrNull())
        GoogleSheetsOAuthHelper.clearAllCachedTokensForTest()
    }

    @Test
    fun `GoogleDriveApiClient and Repository support account verification, multipart PATCH update, and file deletion`() = runBlocking {
        val transport = FakeGoogleDriveTransport { call ->
            when {
                call.method == "GET" && call.url.startsWith(GoogleDriveConfig.DRIVE_ABOUT_URL) -> {
                    DriveHttpResponse(
                        200,
                        JSONObject()
                            .put(
                                "user",
                                JSONObject()
                                    .put("emailAddress", "owner@vjagency.in")
                                    .put("displayName", "VJ Agency Admin")
                            )
                            .put(
                                "storageQuota",
                                JSONObject()
                                    .put("usage", "1048576")
                                    .put("limit", "16106127360")
                            )
                            .toString()
                    )
                }
                call.method == "PATCH" && call.url.startsWith("${GoogleDriveConfig.DRIVE_UPLOAD_URL}/file-123") -> {
                    DriveHttpResponse(
                        200,
                        JSONObject()
                            .put("id", "file-123")
                            .put("name", "vj_agency_backup_updated.json")
                            .put("modifiedTime", "2026-11-17T12:00:00Z")
                            .put("size", "4096")
                            .put(
                                "appProperties",
                                JSONObject()
                                    .put("sha256Checksum", "updatedchecksum")
                                    .put("recordCount", "19")
                            )
                            .toString()
                    )
                }
                call.method == "PATCH" && call.url.startsWith("${GoogleDriveConfig.DRIVE_FILES_URL}/file-123") -> {
                    val reqJson = JSONObject(call.rawBody.orEmpty())
                    assertTrue(reqJson.optBoolean("trashed", false))
                    DriveHttpResponse(200, JSONObject().put("id", "file-123").put("trashed", true).toString())
                }
                call.method == "DELETE" && call.url.startsWith("${GoogleDriveConfig.DRIVE_FILES_URL}/file-999") -> {
                    DriveHttpResponse(204, "")
                }
                else -> DriveHttpResponse(404, "{}")
            }
        }

        val apiClient = GoogleDriveApiClient(transport)
        val prefs = GoogleDrivePreferences(appContext)
        prefs.saveFolderInfo(
            DriveFolderInfo(
                folderId = "folder-abc",
                folderName = "VJ Agency Backups"
            )
        )
        val repo = GoogleDriveBackupRepository(
            context = appContext,
            apiClient = apiClient,
            preferences = prefs
        )

        val account = repo.verifyDriveAccount(
            context = appContext,
            explicitAccessToken = "token-drive-mgmt"
        ).getOrThrow()
        assertEquals("owner@vjagency.in", account.emailAddress)
        assertEquals("VJ Agency Admin", account.displayName)
        assertEquals(1048576L, account.storageUsedBytes)
        assertEquals("owner@vjagency.in", prefs.getFolderInfo()?.connectedEmail)

        val updated = apiClient.updateMultipartFile(
            accessToken = "token-drive-mgmt",
            fileId = "file-123",
            fileName = "vj_agency_backup_updated.json",
            mimeType = GoogleDriveConfig.JSON_MIME_TYPE,
            content = """{"ok":true}""",
            appProperties = mapOf("sha256Checksum" to "updatedchecksum", "recordCount" to "19")
        ).getOrThrow()
        assertEquals("file-123", updated.fileId)
        assertEquals("vj_agency_backup_updated.json", updated.fileName)
        assertEquals(19, updated.recordCount)

        val trashRes = repo.deleteBackupRevision(
            context = appContext,
            fileId = "file-123",
            permanentDelete = false,
            explicitAccessToken = "token-drive-mgmt"
        )
        assertTrue(trashRes.isSuccess)

        val permRes = repo.deleteBackupRevision(
            context = appContext,
            fileId = "file-999",
            permanentDelete = true,
            explicitAccessToken = "token-drive-mgmt"
        )
        assertTrue(permRes.isSuccess)
    }

    @Test
    fun `GoogleDriveBackupCard confirms revision move-to-trash deletion and shows connected email`() {
        val folder = DriveFolderInfo(
            folderId = "drive-folder-1",
            folderName = "VJ Agency Backups",
            folderUrl = "https://drive.google.com/drive/folders/drive-folder-1",
            connectedEmail = "owner@vjagency.in"
        )
        val revision = DriveBackupRevision(
            fileId = "rev-del-1",
            fileName = "vj_agency_backup_old.json",
            modifiedTimeMs = 1_760_000_000_000L,
            sizeBytes = 2048L,
            recordCount = 15
        )
        val state = GoogleDriveBackupState.IdleBackedUp(
            folder = folder,
            lastBackupAt = 1_760_000_000_000L,
            lastFileName = revision.fileName,
            lastChecksum = "d".repeat(64),
            recordCount = 15,
            autoBackupEnabled = true
        )
        var deletedFileId: String? = null

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GoogleDriveBackupCard(
                        driveState = state,
                        revisions = listOf(revision),
                        isWorking = false,
                        autoBackupEnabled = true,
                        lastRestoreReport = null,
                        onConnectWorkspace = {},
                        onBackupNow = {},
                        onRefreshRevisions = {},
                        onOpenDriveFolder = {},
                        onToggleAutoBackup = {},
                        onRestoreRevision = {},
                        onDeleteRevision = { deletedFileId = it.fileId }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("owner@vjagency.in").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_delete_drive_revision_rev-del-1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_confirm_drive_delete").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_confirm_drive_delete").performClick()
        composeRule.waitForIdle()
        assertEquals("rev-del-1", deletedFileId)
    }
}
