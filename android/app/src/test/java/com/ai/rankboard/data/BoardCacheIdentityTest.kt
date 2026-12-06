package com.ai.rankboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BoardCacheIdentityTest {
    @Test
    fun cacheIdentityTracksSnapshotGenerationAndInstance() {
        val firstSnapshot = Snapshot(generatedAt = "first")
        val secondSnapshot = Snapshot(generatedAt = "second")

        assertEquals(
            BoardCacheIdentity(1L, firstSnapshot),
            BoardCacheIdentity(1L, firstSnapshot),
        )
        assertNotEquals(
            BoardCacheIdentity(1L, firstSnapshot),
            BoardCacheIdentity(2L, firstSnapshot),
        )
        assertNotEquals(
            BoardCacheIdentity(1L, firstSnapshot),
            BoardCacheIdentity(1L, secondSnapshot),
        )
    }
}
