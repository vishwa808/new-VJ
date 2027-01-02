package com.example

import com.example.data.firestore.FirestoreQueryBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShopsTimestampParityAndBackfillTest {

    @Test
    fun `resolveBackfillUpdatedAtLong skips docs with positive updatedAtLong`() {
        assertNull(
            FirestoreQueryBounds.resolveBackfillUpdatedAtLong(
                existingUpdatedAtLong = 1_750_000_000_123L,
                createdAtLong = 1_740_000_000_000L,
                fallbackNowMs = 1_760_000_000_000L
            )
        )
    }

    @Test
    fun `resolveBackfillUpdatedAtLong uses createdAtLong when updatedAtLong is missing or zero`() {
        assertEquals(
            1_740_000_000_000L,
            FirestoreQueryBounds.resolveBackfillUpdatedAtLong(
                existingUpdatedAtLong = null,
                createdAtLong = 1_740_000_000_000L,
                fallbackNowMs = 1_760_000_000_000L
            )
        )
        assertEquals(
            1_740_000_000_000L,
            FirestoreQueryBounds.resolveBackfillUpdatedAtLong(
                existingUpdatedAtLong = 0L,
                createdAtLong = 1_740_000_000_000L,
                fallbackNowMs = 1_760_000_000_000L
            )
        )
    }

    @Test
    fun `resolveBackfillUpdatedAtLong falls back to nowMs when both timestamps are missing or zero`() {
        assertEquals(
            1_760_000_000_000L,
            FirestoreQueryBounds.resolveBackfillUpdatedAtLong(
                existingUpdatedAtLong = null,
                createdAtLong = 0L,
                fallbackNowMs = 1_760_000_000_000L
            )
        )
    }
}
