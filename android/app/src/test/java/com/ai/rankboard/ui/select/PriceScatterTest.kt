package com.ai.rankboard.ui.select

import org.junit.Assert.assertTrue
import org.junit.Test

class PriceScatterTest {
    @Test
    fun `models without the selected metric produce no points`() {
        val models = listOf(
            ScatterModel(
                slug = "model-a",
                displayName = "Model A",
                vendor = "Vendor",
                priceCny = 12.0,
                scores = mapOf("coding" to 88.0, "speed" to 40.0),
            ),
            ScatterModel(
                slug = "model-b",
                displayName = "Model B",
                vendor = "Vendor",
                priceCny = null,
                scores = mapOf("agent" to 75.0),
            ),
        )

        assertTrue(computeScatterPoints(models, "agent").isEmpty())
    }
}
