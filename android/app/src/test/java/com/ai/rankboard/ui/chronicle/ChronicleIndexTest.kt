package com.ai.rankboard.ui.chronicle

import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.DirectoryModel
import com.ai.rankboard.data.ModelDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ChronicleIndexTest {
    private fun directoryRecord(
        provider: String,
        price: Double,
        name: String = "DeepSeek V4",
        date: String = "2026-12-14",
    ): ChronicleRecord {
        val id = name.lowercase().replace(" ", "-")
        val entry = DirectoryModel(
            id = id, provider = provider, providerName = provider,
            name = name, date = date, input = price, output = price * 2,
        )
        return ChronicleRecord(
            model = ModelDetailDto("models.dev:$provider/$id", entry.name, provider),
            date = LocalDate.parse(entry.date), results = emptyList(), directoryEntry = entry,
        )
    }

    private fun rankedRecord(name: String, vendor: String, date: String): ChronicleRecord {
        val model = ModelDetailDto(
            slug = name.lowercase().replace(" ", "-"),
            displayName = name,
            vendor = vendor,
            releaseDate = date,
            hasScores = true,
        )
        return ChronicleRecord(
            model = model,
            date = parseChronicleReleaseDate(date),
            results = listOf(
                ChronicleResult(
                    board = BoardDto("overall", "综合榜", "overall"),
                    observedAt = date,
                    version = null,
                    rank = 1,
                    score = 80.0,
                ),
            ),
        )
    }

    @Test
    fun duplicateProviderEntriesGroupWithoutLosingMembers() {
        val groups = groupChronicle(listOf(directoryRecord("OpenRouter", 1.0), directoryRecord("MiniMax", 0.5)))

        assertEquals(1, groups.size)
        assertEquals(2, groups.single().members.size)
        assertEquals(2, groups.single().providerCount)
    }

    @Test
    fun providerNameRemainsSearchable() {
        val group = groupChronicle(listOf(directoryRecord("OpenRouter", 1.0))).single()

        assertTrue(group.matches(chronicleSearchTerms("openrouter")))
    }

    @Test
    fun directorySummaryCountsMergedModelsWithoutLosingVendorOrRegionFacets() {
        val summary = summarizeDirectory(
            ModelDirectory(
                models = listOf(
                    DirectoryModel("gpt-4o", "openai", "OpenAI", "GPT-4o", "2024-05-13"),
                    DirectoryModel("gpt-4o-alt", "openrouter", "OpenRouter", "GPT-4o", "2024-05-13"),
                    DirectoryModel("deepseek-v3", "deepseek", "DeepSeek", "DeepSeek V3", "2025-03-24"),
                    DirectoryModel("unknown", "new-lab", "New Lab", "Unknown Model", null),
                ),
            ),
        )

        assertEquals(4, summary.totalEntries)
        assertEquals(3, summary.mergedModels)
        assertEquals(2, summary.datedModels)
        assertEquals(3, summary.vendorCount)
        assertEquals(2, summary.familyCount)
        assertEquals(2, summary.familyModelCount)
        assertEquals(1, summary.domesticCount)
        assertEquals(1, summary.internationalCount)
        assertEquals(1, summary.unknownRegionCount)
    }

    @Test
    fun vendorNormalizationMatchesPreferredFilterLabels() {
        assertEquals("阿里巴巴", canonicalVendorName("Alibaba Qwen"))
        assertEquals("字节跳动", canonicalVendorName("Volcengine"))
        assertEquals("MiniMax", canonicalVendorName("MiniMax"))
    }

    @Test
    fun modelOriginFollowsFamilyInsteadOfForeignHostingGateway() {
        val hostedDeepSeek = directoryRecord("Azure", 1.0)
        val hostedGpt = directoryRecord("OpenRouter", 1.0, name = "GPT-5.4", date = "2026-03-05")

        assertEquals(ModelRegion.DOMESTIC, hostedDeepSeek.detectedRegion())
        assertEquals(ModelRegion.INTERNATIONAL, hostedGpt.detectedRegion())
    }

    @Test
    fun familyFilterFindsRelatedModelLines() {
        val group = groupChronicle(
            listOf(
                directoryRecord("Azure", 1.0, name = "DeepSeek V4.1 Flash"),
                directoryRecord("OpenRouter", 1.0, name = "GPT-5.4"),
            ),
        )

        assertTrue(group.first { it.canonical.model.displayName.startsWith("DeepSeek") }
            .matchesFamily(ModelFamily.DEEPSEEK))
        assertTrue(group.first { it.canonical.model.displayName.startsWith("GPT") }
            .matchesFamily(ModelFamily.GPT))
    }

    @Test
    fun sameMonthRecordsShareOneTimelineBucket() {
        val groups = groupChronicle(
            listOf(
                directoryRecord("Azure", 1.0, name = "DeepSeek V2", date = "2024-05-06"),
                directoryRecord("OpenRouter", 1.0, name = "GPT-4o", date = "2024-05-13"),
                directoryRecord("Azure", 1.0, name = "DeepSeek V2.5", date = "2024-06-17"),
            ),
        )
        val months = groupChronicleByMonth(groups)

        assertEquals(listOf("2024-06", "2024-05"), months.map { it.key })
        assertEquals(2, months.first { it.key == "2024-05" }.modelCount)
        assertEquals(3, chronicleYearBuckets(months).single().modelCount)
    }

    @Test
    fun overviewFilterUpdatesYearMonthVendorAndFamilyCountsTogether() {
        val groups = groupChronicle(
            listOf(
                rankedRecord("GPT-4o", "OpenAI", "2024-05-13"),
                rankedRecord("GPT-4.1", "OpenAI", "2025-04-14"),
                rankedRecord("DeepSeek V3", "DeepSeek", "2025-03-24"),
            ),
        )

        val filtered = filterChronicle(
            groups,
            OverviewFilter(vendors = setOf("OpenAI"), families = setOf(ModelFamily.GPT)),
        )

        assertEquals(2, filtered.facetGroups.size)
        assertEquals(mapOf(2024 to 1, 2025 to 1), filtered.yearCounts)
        assertEquals(listOf("2025-04", "2024-05"), filtered.months.map { it.key })
        assertEquals(2, filtered.familyCounts[ModelFamily.GPT])
        assertTrue(filtered.vendorCounts.any { it.first == "OpenAI" && it.second == 2 })
    }

    @Test
    fun sourceFilterRetainsAGroupWhenItContainsBothArchiveAndDirectoryRows() {
        val ranked = rankedRecord("GPT-4o", "OpenAI", "2024-05-13")
        val directory = directoryRecord("OpenRouter", 1.0, name = "GPT-4o", date = "2024-05-13")
        val groups = groupChronicle(listOf(ranked, directory))

        val rankedOnly = filterChronicle(groups, OverviewFilter(source = "榜单档案"))
        val directoryOnly = filterChronicle(groups, OverviewFilter(source = "API 目录"))

        assertEquals(1, rankedOnly.facetGroups.size)
        assertEquals(1, directoryOnly.facetGroups.size)
        assertTrue(rankedOnly.facetGroups.single().members.all { it.directoryEntry == null })
        assertTrue(directoryOnly.facetGroups.single().members.all { it.directoryEntry != null })
    }

    @Test
    fun epochDateIsUnknownButEarlyValidModelDateRemainsInTimeline() {
        assertEquals(LocalDate.of(2021, 6, 4), parseChronicleReleaseDate("2021-06-04"))
        assertEquals(null, parseChronicleReleaseDate("1970-01-01"))
        assertEquals(null, parseChronicleReleaseDate("not-a-date"))

        val unknown = directoryRecord("Kilo", 1.0, name = "DeepSeek Gateway", date = "1970-01-01")
            .copy(date = parseChronicleReleaseDate("1970-01-01"))
        assertEquals(UNKNOWN_YEAR, groupChronicleByMonth(groupChronicle(listOf(unknown))).single().key)
    }

    @Test
    fun unknownDateOnlyIsAnIndependentClearableOverviewFilter() {
        val filter = OverviewFilter(unknownDateOnly = true)
        assertFalse(filter.isClear)
        assertTrue(filter.copy(unknownDateOnly = false).isClear)

        val dated = rankedRecord("GPT-4o", "OpenAI", "2024-05-13")
        val unknown = directoryRecord("DeepSeek", 1.0, name = "DeepSeek Gateway", date = "1970-01-01")
            .copy(date = null)
        assertTrue(groupChronicle(listOf(unknown)).single().matches(filter))
        assertFalse(groupChronicle(listOf(dated)).single().matches(filter))
    }

    @Test
    fun regionCountsExposeDomesticAndInternationalSeparately() {
        val groups = groupChronicle(
            listOf(
                rankedRecord("DeepSeek V3", "DeepSeek", "2025-03-24"),
                rankedRecord("GPT-4o", "OpenAI", "2024-05-13"),
                rankedRecord("Unknown Model", "New Lab", "2025-01-01"),
            ),
        )
        val filtered = filterChronicle(groups, OverviewFilter())

        assertEquals(1, filtered.regionCounts[ModelRegion.DOMESTIC])
        assertEquals(1, filtered.regionCounts[ModelRegion.INTERNATIONAL])
        assertEquals(3, filtered.regionFacetGroups.size)
        assertEquals(null, filtered.regionFacetGroups.first { it.canonical.model.displayName == "Unknown Model" }.primaryRegion())
    }

    @Test
    fun catalogRegionOverridesHostingProviderWhenGroupingModels() {
        val hostedDomesticModel = ChronicleRecord(
            model = ModelDetailDto("hosted-model", "Hosted Model", "OpenRouter"),
            date = LocalDate.parse("2025-01-01"),
            results = emptyList(),
            catalogRegion = ModelRegion.DOMESTIC,
        )
        val group = groupChronicle(listOf(hostedDomesticModel)).single()

        assertEquals(ModelRegion.DOMESTIC, group.primaryRegion())
        assertTrue(group.matches(OverviewFilter(region = ModelRegion.DOMESTIC)))
    }

    @Test
    fun unknownCatalogRegionDoesNotGetReclassifiedByModelName() {
        val unknownModel = ChronicleRecord(
            model = ModelDetailDto("gpt-unclassified", "GPT-like Research Model", "OpenRouter"),
            date = LocalDate.parse("2025-01-01"),
            results = emptyList(),
            catalogRegion = ModelRegion.ALL,
        )
        val group = groupChronicle(listOf(unknownModel)).single()

        assertEquals(null, group.primaryRegion())
        assertFalse(group.matches(OverviewFilter(region = ModelRegion.INTERNATIONAL)))
    }
}
