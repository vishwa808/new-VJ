package com.example

import com.example.data.firestore.OutboxReplayProcessor
import com.example.util.CrashReporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxPruneAndPiiLogTest {

    @Test
    fun `outbox pruning cutoff is exactly 14 days and throttles to 24h`() {
        val nowMs = 1_750_000_000_000L
        val fourteenDaysMs = 14L * 24L * 60L * 60L * 1000L
        val cutoff = OutboxReplayProcessor.computeSyncedPruneCutoffMs(nowMs)

        assertEquals(nowMs - fourteenDaysMs, cutoff)
        // Row synced 10 days ago must survive (syncedAt >= cutoff)
        val tenDaysAgo = nowMs - (10L * 24L * 60L * 60L * 1000L)
        assertFalse(tenDaysAgo < cutoff)
        // Row synced 15 days ago is eligible (syncedAt < cutoff)
        val fifteenDaysAgo = nowMs - (15L * 24L * 60L * 60L * 1000L)
        assertTrue(fifteenDaysAgo < cutoff)

        // Throttle: runs on first call (last=0) and after >=24h, skips within 24h
        assertTrue(OutboxReplayProcessor.shouldRunSyncedPrune(0L, nowMs))
        assertFalse(OutboxReplayProcessor.shouldRunSyncedPrune(nowMs - 60_000L, nowMs))
        assertTrue(OutboxReplayProcessor.shouldRunSyncedPrune(nowMs - (24L * 60L * 60L * 1000L), nowMs))
    }

    @Test
    fun `CrashReporter redactPii masks raw emails in log messages`() {
        val raw = "registerAndObserveCloudAdminSession failed for mlsrivijay65@gmail.com: PERMISSION_DENIED"
        val redacted = CrashReporter.redactPii(raw)

        assertFalse(redacted.contains("mlsrivijay65@gmail.com"))
        assertTrue(redacted.contains("[REDACTED_EMAIL]"))
        assertTrue(redacted.contains("PERMISSION_DENIED"))
    }
}
