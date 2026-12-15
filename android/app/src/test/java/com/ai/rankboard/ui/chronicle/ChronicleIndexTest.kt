package com.ai.rankboard.ui.chronicle

import com.ai.rankboard.data.ModelDetailDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ChronicleIndexTest {
    private fun directoryRecord(provider: String, price: Double): ChronicleRecord {
        val entry = DirectoryModel(
            id = "deepseek-v4", provider = provider, providerName = provider,
            name = "DeepSeek V4", date = "2026-12-14", input = price, output = price * 2,
        )
        return ChronicleRecord(
            model = ModelDetailDto("models.dev:$provider/deepseek-v4", entry.name, provider),
            date = LocalDate.parse(entry.date), results = emptyList(), directoryEntry = entry,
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
}
