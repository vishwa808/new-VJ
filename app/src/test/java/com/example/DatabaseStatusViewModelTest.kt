package com.example

import android.app.Application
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
import androidx.test.core.app.ApplicationProvider
import com.example.data.sheets.GoogleSheetsConnectionState
import com.example.data.sheets.GoogleSheetsWorkbookConfig
import com.example.ui.ConnectionHealthStatus
import com.example.ui.DatabaseStatusViewModel
import com.example.ui.DualPrimaryOverallState
import com.example.ui.components.DualPrimaryStatusDashboardCard
import com.example.ui.components.HeaderNodeStatus
import com.example.ui.components.HeaderRedundancyStatusStrip
import com.example.ui.components.resolveHeaderRedundancyStatuses
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseStatusViewModelTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `computeClusterStatus reports ALL_PRIMARIES_SYNCED when Firestore and Google Sheets are connected`() {
        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_abc",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 5
        )
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 28L,
            networkTransport = "Wi-Fi",
            isDeviceOnline = true,
            googleSheetsState = GoogleSheetsConnectionState.Connected(workbook, latencyMs = 95L)
        )

        assertEquals(DualPrimaryOverallState.ALL_PRIMARIES_SYNCED, state.overallState)
        assertEquals("Sheets + Firestore Live", state.statusHeadline)
        assertEquals("Firestore + Google Sheets", state.activePrimaryRoute)
        assertEquals(2, state.healthyPrimaryCount)
        assertEquals(2, state.configuredPrimaryCount)
        assertEquals(ConnectionHealthStatus.CONNECTED, state.firestore.status)
        assertEquals(ConnectionHealthStatus.CONNECTED, state.googleSheets.status)
        assertEquals(28L, state.firestore.latencyMs)
        assertEquals(95L, state.googleSheets.latencyMs)
    }

    @Test
    fun `computeClusterStatus reports FAILOVER_ACTIVE when Google Sheets errors while Firestore is online`() {
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 2,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 24L,
            networkTransport = "Mobile 4G/5G",
            isDeviceOnline = true,
            googleSheetsState = GoogleSheetsConnectionState.Error("OAuth token refresh failed")
        )

        assertEquals(DualPrimaryOverallState.FAILOVER_ACTIVE, state.overallState)
        assertEquals("Sync Reconnecting", state.statusHeadline)
        assertEquals("Firestore Live (Always-Online)", state.activePrimaryRoute)
        assertEquals(ConnectionHealthStatus.CONNECTED, state.firestore.status)
        assertEquals(ConnectionHealthStatus.OFFLINE, state.googleSheets.status)
        assertEquals(2, state.pendingOutboxCount)
        assertEquals("Mobile 4G/5G", state.networkTransport)
    }

    @Test
    fun `computeClusterStatus reports SYNCING_RETRY_QUEUED when channels healthy and outbox pending`() {
        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_123",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 12
        )
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 3,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 20L,
            googleSheetsState = GoogleSheetsConnectionState.Connected(workbook, latencyMs = 80L)
        )

        assertEquals(DualPrimaryOverallState.SYNCING_RETRY_QUEUED, state.overallState)
        assertEquals("Outbox Sync Queued", state.statusHeadline)
        assertEquals(2, state.healthyPrimaryCount)
        assertEquals(2, state.configuredPrimaryCount)
    }

    @Test
    fun `computeClusterStatus reports OFFLINE_LOCAL_ONLY when no cloud channel is healthy`() {
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 5,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = false,
            isDeviceOnline = false,
            googleSheetsState = GoogleSheetsConnectionState.Error("No network")
        )

        assertEquals(DualPrimaryOverallState.OFFLINE_LOCAL_ONLY, state.overallState)
        assertEquals("Offline Local Mode", state.statusHeadline)
        assertEquals("Local Room Cache", state.activePrimaryRoute)
        assertEquals(0, state.healthyPrimaryCount)
    }

    @Test
    fun `DatabaseStatusViewModel refreshConnectionsNow updates timestamp and Firestore plus Sheets state`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DatabaseStatusViewModel(app)
        val workbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_live",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 8
        )

        vm.setOverridesForTest(
            pendingOutboxCount = 0,
            firestoreConnected = true,
            firestoreLatencyMs = 18L,
            googleSheets = GoogleSheetsConnectionState.Connected(workbook, latencyMs = 64L),
            isDeviceOnline = true
        )

        vm.refreshConnectionsNow()
        ShadowLooper.idleMainLooper()

        assertFalse(vm.uiState.value.isRefreshing)
        assertTrue(vm.uiState.value.lastRefreshTimestamp > 0L)
        assertEquals(DualPrimaryOverallState.ALL_PRIMARIES_SYNCED, vm.uiState.value.overallState)
        assertEquals("Sheets + Firestore Live", vm.uiState.value.statusHeadline)
    }

    @Test
    fun `DualPrimaryStatusDashboardCard renders Firestore and Google Sheets nodes and handles button actions`() {
        val failoverState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 2,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 18L,
            googleSheetsState = GoogleSheetsConnectionState.Error("Rate limit (429)")
        )

        var refreshClicks = 0
        var diagnosticsClicks = 0
        var syncHealthClicks = 0

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DualPrimaryStatusDashboardCard(
                        state = failoverState,
                        onRefresh = { refreshClicks++ },
                        onOpenDiagnostics = { diagnosticsClicks++ },
                        onOpenSyncHealth = { syncHealthClicks++ }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dual_primary_status_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("db_node_chip_firestore").assertIsDisplayed()
        composeRule.onNodeWithTag("db_node_chip_google_sheets").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_primary_diagnostic_callout").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sync Reconnecting").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("18ms").performScrollTo().assertIsDisplayed()

        // Legacy Supabase / Cloudflare / Neon tiles are completely removed
        composeRule.onNodeWithTag("db_node_chip_supabase").assertDoesNotExist()
        composeRule.onNodeWithTag("db_node_chip_cloudflare").assertDoesNotExist()
        composeRule.onNodeWithTag("db_node_chip_neon").assertDoesNotExist()

        composeRule.onNodeWithTag("btn_refresh_db_status").performScrollTo().performClick()
        composeRule.onNodeWithTag("btn_open_db_diagnostics").performScrollTo().performClick()
        composeRule.onNodeWithTag("btn_open_sync_health").performScrollTo().performClick()

        assertEquals(1, refreshClicks)
        assertEquals(1, diagnosticsClicks)
        assertEquals(1, syncHealthClicks)
    }

    @Test
    fun `resolveHeaderRedundancyStatuses maps Firestore and Google Sheets Online, Offline, Syncing, and Setup accurately`() {
        val mixedState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 19L,
            googleSheetsState = GoogleSheetsConnectionState.Error("Token expired")
        )

        val resolved = resolveHeaderRedundancyStatuses(mixedState, isOutboxSyncing = false)
        assertEquals(HeaderNodeStatus.ONLINE, resolved.firestore)
        assertEquals(HeaderNodeStatus.OFFLINE, resolved.googleSheets)

        val syncingWorkbook = GoogleSheetsWorkbookConfig(
            spreadsheetId = "sheet_123",
            spreadsheetTitle = "VJ Agency Live Orders",
            syncedOrderCount = 12
        )
        val outboxDrainingState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 3,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 22L,
            googleSheetsState = GoogleSheetsConnectionState.Connected(syncingWorkbook, latencyMs = 110L)
        )

        val syncingResolved = resolveHeaderRedundancyStatuses(outboxDrainingState, isOutboxSyncing = true)
        assertEquals(HeaderNodeStatus.SYNCING, syncingResolved.firestore)
        assertEquals(HeaderNodeStatus.SYNCING, syncingResolved.googleSheets)

        val setupState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            googleSheetsState = GoogleSheetsConnectionState.NeedsSetup
        )
        val setupResolved = resolveHeaderRedundancyStatuses(setupState, isOutboxSyncing = false)
        assertEquals(HeaderNodeStatus.ONLINE, setupResolved.firestore)
        assertEquals(HeaderNodeStatus.SETUP, setupResolved.googleSheets)
    }

    @Test
    fun `HeaderRedundancyStatusStrip displays only Firestore and Google Sheets status badges`() {
        val clusterState = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 24L,
            googleSheetsState = GoogleSheetsConnectionState.NeedsSetup
        )

        val statuses = resolveHeaderRedundancyStatuses(clusterState)

        composeRule.setContent {
            MyApplicationTheme {
                HeaderRedundancyStatusStrip(statuses = statuses)
            }
        }

        composeRule.onNodeWithTag("header_redundancy_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("header_badge_firestore").assertIsDisplayed()
        composeRule.onNodeWithTag("header_badge_google_sheets").assertIsDisplayed()
        composeRule.onNodeWithText("Firestore").assertIsDisplayed()
        composeRule.onNodeWithText("Google Sheets").assertIsDisplayed()
        composeRule.onNodeWithText("Online").assertIsDisplayed()
        composeRule.onNodeWithText("Setup").assertIsDisplayed()

        // Verify legacy 3 offline SQL badges are no longer rendered in header
        composeRule.onNodeWithTag("header_badge_supabase").assertDoesNotExist()
        composeRule.onNodeWithTag("header_badge_neon").assertDoesNotExist()
        composeRule.onNodeWithTag("header_badge_cloudflare").assertDoesNotExist()
    }

    @Test
    fun `computeClusterStatus reports ALL_PRIMARIES_SYNCED via Firestore Live when Google Sheets needs setup`() {
        val state = DatabaseStatusViewModel.computeClusterStatus(
            pendingOutboxCount = 0,
            isRefreshing = false,
            lastRefreshTimestamp = 1_700_000_000_000L,
            firestoreConnected = true,
            firestoreLatencyMs = 32L,
            networkTransport = "Wi-Fi",
            isDeviceOnline = true
        )

        assertEquals(DualPrimaryOverallState.ALL_PRIMARIES_SYNCED, state.overallState)
        assertEquals("Firestore Live Synced", state.statusHeadline)
        assertEquals("Firestore Live (Always-Online)", state.activePrimaryRoute)
        assertEquals(1, state.healthyPrimaryCount)
        assertEquals(1, state.configuredPrimaryCount)
        assertEquals(ConnectionHealthStatus.CONNECTED, state.firestore.status)
        assertEquals(ConnectionHealthStatus.UNCONFIGURED, state.googleSheets.status)

        val header = resolveHeaderRedundancyStatuses(state)
        assertEquals(HeaderNodeStatus.ONLINE, header.firestore)
        assertEquals(HeaderNodeStatus.SETUP, header.googleSheets)
    }
}
