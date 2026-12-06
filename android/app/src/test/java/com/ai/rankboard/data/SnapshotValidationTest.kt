package com.ai.rankboard.data

import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotValidationTest {
    private val board = BoardDto(slug = "overall", name = "综合", dimension = "overall")
    private val entry = EntryDto(slug = "model", displayName = "Model")
    private val model = ModelDetailDto(slug = "model", displayName = "Model")

    private fun snapshot(
        boards: List<BoardDto> = listOf(board),
        entries: Map<String, List<EntryDto>> = mapOf("overall" to listOf(entry)),
        models: Map<String, ModelDetailDto> = mapOf("model" to model),
    ) = Snapshot(
        schemaVersion = 3,
        generatedAt = "2026-12-06T00:00:00Z",
        boards = boards,
        entriesByBoard = entries,
        models = models,
    )

    @Test
    fun validSnapshotPasses() {
        assertNull(snapshotValidationError(snapshot()))
    }

    @Test
    fun duplicateBoardAndEntrySlugsAreRejected() {
        assertNotNull(snapshotValidationError(snapshot(boards = listOf(board, board))))
        assertNotNull(snapshotValidationError(snapshot(
            entries = mapOf("overall" to listOf(entry, entry)),
        )))
    }

    @Test
    fun emptyRequiredFieldsAndUnknownBoardsAreRejected() {
        assertNotNull(snapshotValidationError(snapshot(
            models = mapOf("model" to ModelDetailDto(slug = "model", displayName = "")),
        )))
        assertNotNull(snapshotValidationError(snapshot(
            entries = mapOf("missing" to listOf(entry)),
        )))
        assertNotNull(snapshotValidationError(snapshot().copy(generatedAt = "")))
    }

    @Test
    fun bundledSnapshotPassesStructuralValidation() {
        val asset = File("src/main/assets/leaderboards.json").takeIf { it.isFile }
            ?: File("app/src/main/assets/leaderboards.json")
        val parsed = Gson().fromJson(asset.readText(), Snapshot::class.java)

        assertNull(snapshotValidationError(parsed))
    }
}
