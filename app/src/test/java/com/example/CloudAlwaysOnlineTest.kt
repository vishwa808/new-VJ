package com.example

import androidx.work.NetworkType
import com.example.data.drive.DriveFolderInfo
import com.example.data.drive.GoogleDriveBackupState
import com.example.data.firestore.BackgroundOutboxSyncWorker
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.data.sheets.GoogleSheetsOAuthHelper
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.DualPrimaryOverallState
import com.example.ui.components.HeaderDriveStatus
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.resolveHeaderRedundancyStatuses
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CloudAlwaysOnlineTest {

    @After
    fun tearDown() {
        GoogleSheetsOAuthHelper.clearCachedToken()
    }

    @Test
    fun `delivery staff phone shows Firestore Online plus Sheets and Drive Admin-Synced when Firestore is live`() {
        val cluster = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 28L,
            networkTransport = "4G/5G",
            isDeviceOnline = true,
            googleSheetsState = GoogleSheetsConnectionState.NeedsSetup,
            googleDriveState = GoogleDriveBackupState.NeedsSetup,
            isAdminSession = false
        )

        assertEquals(DualPrimaryOverallState.ALL_PRIMARIES_SYNCED, cluster.overallState)
        assertEquals("Cloud Live (Admin-Synced)", cluster.statusHeadline)
        assertTrue(cluster.googleSheets.isAdminManagedBridge)
        assertTrue(cluster.googleDrive.isAdminManagedBridge)
        assertEquals(ConnectionHealthStatus.CONNECTED, cluster.googleSheets.status)
        assertEquals(ConnectionHealthStatus.CONNECTED, cluster.googleDrive.status)

        val badges = resolveHeaderRedundancyStatuses(cluster, isOutboxSyncing = false)
        assertEquals(HeaderNodeStatus.ONLINE, badges.firestore)
        assertEquals(HeaderNodeStatus.ADMIN_SYNCED, badges.googleSheets)
        assertEquals(HeaderDriveStatus.ADMIN_SYNCED, badges.googleDrive)
        assertEquals("Admin-Synced", badges.googleSheets.label)
        assertEquals("Admin-Synced", badges.googleDrive.label)
    }

    @Test
    fun `delivery staff phone honestly reports offline when device loses connectivity`() {
        val offlineCluster = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 2,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = false,
            firestoreLatencyMs = null,
            networkTransport = "Offline",
            isDeviceOnline = false,
            googleSheetsState = GoogleSheetsConnectionState.NeedsSetup,
            googleDriveState = GoogleDriveBackupState.NeedsSetup,
            isAdminSession = false
        )

        assertEquals(DualPrimaryOverallState.OFFLINE_LOCAL_ONLY, offlineCluster.overallState)
        assertFalse(offlineCluster.firestore.isOnline)
        assertFalse(offlineCluster.googleSheets.isOnline)
        assertFalse(offlineCluster.googleDrive.isOnline)

        val badges = resolveHeaderRedundancyStatuses(offlineCluster, isOutboxSyncing = false)
        assertEquals(HeaderNodeStatus.OFFLINE, badges.firestore)
        assertEquals(HeaderNodeStatus.OFFLINE, badges.googleSheets)
        assertEquals(HeaderDriveStatus.RETRY, badges.googleDrive)
    }

    @Test
    fun `admin console shows direct Workspace Online or Setup badges accurately`() {
        val unconfiguredAdmin = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 22L,
            networkTransport = "Wi-Fi",
            isDeviceOnline = true,
            googleSheetsState = GoogleSheetsConnectionState.NeedsSetup,
            googleDriveState = GoogleDriveBackupState.NeedsSetup,
            isAdminSession = true
        )
        val unconfiguredBadges = resolveHeaderRedundancyStatuses(unconfiguredAdmin)
        assertEquals(HeaderNodeStatus.ONLINE, unconfiguredBadges.firestore)
        assertEquals(HeaderNodeStatus.SETUP, unconfiguredBadges.googleSheets)
        assertEquals(HeaderDriveStatus.LINK_DRIVE, unconfiguredBadges.googleDrive)

        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet-123",
            spreadsheetUrl = "https://docs.google.com/spreadsheets/d/sheet-123",
            spreadsheetTitle = "VJ Agency Live Orders",
            connectedEmail = "owner@vjagency.com",
            syncedOrderCount = 12
        )
        val folder = DriveFolderInfo(
            folderId = "drive-folder-1",
            folderName = "VJ Agency Backups",
            folderUrl = "https://drive.google.com/drive/folders/drive-folder-1",
            connectedEmail = "owner@vjagency.com"
        )
        val connectedAdmin = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 19L,
            networkTransport = "Wi-Fi",
            isDeviceOnline = true,
            googleSheetsState = GoogleSheetsConnectionState.Connected(workbook),
            googleDriveState = GoogleDriveBackupState.IdleBackedUp(
                folder = folder,
                lastBackupAt = 1_700_000_000_000L,
                lastFileName = "vj_backup.json",
                lastChecksum = "sha256-abc123",
                recordCount = 45,
                autoBackupEnabled = true
            ),
            isAdminSession = true
        )
        val connectedBadges = resolveHeaderRedundancyStatuses(connectedAdmin)
        assertEquals(HeaderNodeStatus.ONLINE, connectedBadges.firestore)
        assertEquals(HeaderNodeStatus.ONLINE, connectedBadges.googleSheets)
        assertEquals(HeaderDriveStatus.DRIVE_OK, connectedBadges.googleDrive)
    }

    @Test
    fun `GoogleSheetsOAuthHelper detects proactive token renewal window before expiry`() {
        GoogleSheetsOAuthHelper.clearCachedToken()
        assertTrue(GoogleSheetsOAuthHelper.isTokenExpiringSoon(nowMs = 1_000_000L))

        val baseNow = 10_000_000L
        GoogleSheetsOAuthHelper.cacheToken("test-access-token", nowMs = baseNow)

        // Fresh token (10 minutes in): not expiring soon
        val tenMinutesLater = baseNow + TimeUnit.MINUTES.toMillis(10)
        assertFalse(GoogleSheetsOAuthHelper.isTokenExpiringSoon(nowMs = tenMinutesLater))
        assertEquals("test-access-token", GoogleSheetsOAuthHelper.getCachedTokenOrNull(nowMs = tenMinutesLater))

        // Inside 8-minute proactive renewal margin (43 minutes into 50-minute TTL): expiring soon!
        val fortyThreeMinutesLater = baseNow + TimeUnit.MINUTES.toMillis(43)
        assertTrue(GoogleSheetsOAuthHelper.isTokenExpiringSoon(nowMs = fortyThreeMinutesLater))
        // Still valid as a fallback if offline
        assertEquals("test-access-token", GoogleSheetsOAuthHelper.getCachedTokenOrNull(nowMs = fortyThreeMinutesLater))

        // Past 50-minute TTL: expired
        val fiftyOneMinutesLater = baseNow + TimeUnit.MINUTES.toMillis(51)
        assertTrue(GoogleSheetsOAuthHelper.isTokenExpiringSoon(nowMs = fiftyOneMinutesLater))
        assertEquals(null, GoogleSheetsOAuthHelper.getCachedTokenOrNull(nowMs = fiftyOneMinutesLater))
    }

    @Test
    fun `periodic cloud keepalive WorkManager request requires connected network and 15 minute interval`() {
        val request = BackgroundOutboxSyncWorker.buildPeriodicConnectedSyncRequest()
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
        assertTrue(request.workSpec.intervalDuration >= TimeUnit.MINUTES.toMillis(15))
    }
}
