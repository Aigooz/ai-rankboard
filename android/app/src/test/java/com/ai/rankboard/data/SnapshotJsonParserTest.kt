package com.ai.rankboard.data

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SnapshotJsonParserTest {
    private val gson = Gson()

    private fun assetBytes(): ByteArray {
        val candidates = listOf(
            "src/main/assets/leaderboards.json",
            "app/src/main/assets/leaderboards.json",
        )
        val file = candidates.map(::File).firstOrNull { it.exists() }
            ?: error("leaderboards.json asset not found from ${File(".").absolutePath}")
        return file.readBytes()
    }

    @Test
    fun streamingCoreMatchesFullParseButOmitsHistory() {
        val bytes = assetBytes()
        val text = bytes.decodeToString()

        val fullStart = System.nanoTime()
        val full = gson.fromJson(text, Snapshot::class.java)
        val fullMs = (System.nanoTime() - fullStart) / 1_000_000

        val coreStart = System.nanoTime()
        val core = parseSnapshotCore(gson, bytes)
        val coreMs = (System.nanoTime() - coreStart) / 1_000_000
        println("parseTiming full=${fullMs}ms core=${coreMs}ms")

        assertNotNull(core)
        core!!
        assertNull(core.historyByBoard)
        assertNull(snapshotValidationError(core))

        assertEquals(full.schemaVersion, core.schemaVersion)
        assertEquals(full.generatedAt, core.generatedAt)
        assertEquals(full.revision, core.revision)
        assertEquals(full.source?.id, core.source?.id)
        assertEquals(full.sources.size, core.sources.size)
        assertEquals(full.boards.size, core.boards.size)
        assertEquals(full.models.size, core.models.size)
        assertEquals(
            full.entriesByBoard.values.sumOf { it.size },
            core.entriesByBoard.values.sumOf { it.size },
        )
        assertEquals(full.usageRanking?.entries?.size ?: 0, core.usageRanking?.entries?.size ?: 0)
        assertEquals(full.news?.articles?.size ?: 0, core.news?.articles?.size ?: 0)
        assertEquals(full.benchmarkReferences?.size ?: 0, core.benchmarkReferences?.size ?: 0)
    }

    @Test
    fun historyParseMatchesFullParse() {
        val bytes = assetBytes()
        val full = gson.fromJson(bytes.decodeToString(), Snapshot::class.java)
        val history = parseSnapshotHistory(gson, bytes)

        assertNotNull(history)
        history!!
        val expected = full.historyByBoard.orEmpty()
        assertEquals(expected.keys, history.keys)
        expected.forEach { (slug, captures) ->
            assertEquals(slug, captures.size, history[slug]?.size ?: 0)
        }
    }
}
