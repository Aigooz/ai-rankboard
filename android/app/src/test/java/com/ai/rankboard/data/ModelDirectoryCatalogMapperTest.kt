package com.ai.rankboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelDirectoryCatalogMapperTest {
    @Test
    fun `family mapping wins over hosting provider for region and vendor`() {
        val row = DirectoryModel(
            id = "hosted-deepseek-v3",
            provider = "azure",
            providerName = "Azure",
            name = "DeepSeek V3",
            date = "2024-12-26",
        ).toCatalogEntity("2026-12-14")

        assertEquals("DeepSeek", row.vendorLabel)
        assertEquals("DEEPSEEK", row.familyKey)
        assertEquals(ModelRegion.DOMESTIC.name, row.region)
        assertEquals(2024, row.year)
        assertEquals(12, row.month)
    }

    @Test
    fun `unknown or invalid dates stay in unknown bucket`() {
        val missing = DirectoryModel("missing", "lab", "Lab", "Unreleased", null)
            .toCatalogEntity("2026-12-14")
        val invalid = DirectoryModel("epoch", "lab", "Lab", "Epoch", "1970-01-01")
            .toCatalogEntity("2026-12-14")

        assertNull(missing.date)
        assertNull(missing.year)
        assertNull(missing.month)
        assertEquals("unknown|unreleased", missing.mergeKey)
        assertNull(invalid.date)
        assertNull(invalid.year)
        assertNull(invalid.month)
    }

    @Test
    fun `provider aliases normalize into a stable vendor label`() {
        val row = DirectoryModel(
            id = "qwen3",
            provider = "alibaba-qwen",
            providerName = "Alibaba Qwen",
            name = "Qwen3",
            date = "2025-04-28",
        ).toCatalogEntity("2026-12-14")

        assertEquals("阿里巴巴", row.vendorLabel)
        assertEquals("QWEN", row.familyKey)
        assertEquals(ModelRegion.DOMESTIC.name, row.region)
    }

    @Test
    fun `ranked snapshot records map into the shared catalog`() {
        val snapshot = Snapshot(
            generatedAt = "2026-12-18T00:00:00Z",
            revision = 17,
            models = mapOf(
                "deepseek-v3" to ModelDetailDto(
                    slug = "deepseek-v3",
                    displayName = "DeepSeek V3",
                    vendor = "DeepSeek",
                    releaseDate = "2024-12-26",
                ),
            ),
            entriesByBoard = mapOf(
                "chat" to listOf(
                    EntryDto(
                        slug = "deepseek-v3",
                        displayName = "DeepSeek V3",
                        vendor = "DeepSeek",
                        score = 92.4,
                    ),
                ),
            ),
        )

        val row = snapshotCatalogEntities(snapshot).single()

        assertEquals("ranked", row.sourceType)
        assertEquals("DEEPSEEK", row.familyKey)
        assertEquals(ModelRegion.DOMESTIC.name, row.region)
        assertEquals(2024, row.year)
        assertEquals(12, row.month)
        assertEquals(92.4, row.score!!, 0.0)
    }

    @Test
    fun `source labels map to database values`() {
        assertEquals("ALL", normalizeModelDirectoryCatalogSource("全部来源"))
        assertEquals("ranked", normalizeModelDirectoryCatalogSource("榜单档案"))
        assertEquals("directory", normalizeModelDirectoryCatalogSource("API 目录"))
    }
}
