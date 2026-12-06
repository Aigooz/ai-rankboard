package com.ai.rankboard.ui.favorites

import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.ModelDetailResponse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteDetailCacheTest {
    private val generationOne = FavoriteSnapshotGeneration(1L, "2026-12-01")
    private val generationTwo = FavoriteSnapshotGeneration(2L, "2026-12-02")

    @Test
    fun `missing cache is always reloadable`() {
        assertTrue(favoriteDetailNeedsReload(null, generationOne))
    }

    @Test
    fun `null detail can be retried without a generation change`() {
        val cached = FavoriteDetailCacheEntry(generationOne, detail = null)

        assertTrue(favoriteDetailNeedsReload(cached, generationOne))
    }

    @Test
    fun `successful detail is reused until snapshot generation changes`() {
        val cached = FavoriteDetailCacheEntry(
            generationOne,
            ModelDetailResponse(ModelDetailDto("model-a", "Model A")),
        )

        assertFalse(favoriteDetailNeedsReload(cached, generationOne))
        assertTrue(favoriteDetailNeedsReload(cached, generationTwo))
    }
}
