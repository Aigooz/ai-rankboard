package com.ai.rankboard.ui.chronicle

import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.EntryDto
import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.Snapshot
import java.time.LocalDate

private val queryWhitespace = Regex("\\s+")

internal data class ChronicleRecord(
    val model: ModelDetailDto,
    val date: LocalDate?,
    val results: List<ChronicleResult>,
    val directoryEntry: DirectoryModel? = null,
) {
    val group: String get() = date?.year?.toString() ?: UNKNOWN_YEAR
    val hasScore: Boolean get() = results.any { it.score != null }
    val hasPrice: Boolean get() = results.any { it.priceIn != null || it.priceOut != null }
}

internal const val DIRECTORY_URL = "https://models.dev/"

internal data class ModelDirectory(val observedAt: String, val models: List<DirectoryModel>)

internal data class DirectoryModel(
    val id: String,
    val provider: String,
    val providerName: String,
    val name: String,
    val date: String?,
    val input: Double?,
    val output: Double?,
)

internal data class ChronicleResult(
    val board: BoardDto,
    val observedAt: String,
    val version: String?,
    val rank: Int?,
    val score: Double?,
    val priceIn: Double? = null,
    val priceOut: Double? = null,
    val currency: String? = null,
)

internal data class ChronicleGroup(
    val canonical: ChronicleRecord,
    val members: List<ChronicleRecord>,
) {
    val date get() = canonical.date
    val providerCount get() = members.count { it.directoryEntry != null }
    val hasPrice get() = members.any { it.hasPrice }
    val hasScore get() = members.any { it.hasScore }
}

internal const val UNKNOWN_YEAR = "日期待核实"
internal const val ALL_YEARS = "全部"

internal fun buildChronicle(snapshot: Snapshot, directory: ModelDirectory? = null): List<ChronicleRecord> {
    val models = snapshot.models.toMutableMap()
    val results = mutableMapOf<String, MutableList<ChronicleResult>>()
    val boards = snapshot.boards.associateBy { it.slug }
    fun collect(slug: String, result: ChronicleResult) {
        results.getOrPut(slug) { mutableListOf() }.add(result)
    }
    snapshot.entriesByBoard.forEach { (boardSlug, entries) ->
        val board = boards[boardSlug] ?: BoardDto(boardSlug, boardSlug, "")
        entries.forEach { entry ->
            models.putIfAbsent(entry.slug, entry.asChronicleModel())
            collect(entry.slug, ChronicleResult(
                board, entry.fetchedAt, board.evaluation?.version ?: board.release,
                entry.rank, entry.score, entry.priceIn, entry.priceOut, entry.currency,
            ))
        }
    }
    snapshot.historyByBoard.orEmpty().forEach { (boardSlug, history) ->
        val board = boards[boardSlug] ?: BoardDto(boardSlug, boardSlug, "")
        history.forEach { capture ->
            capture.entries.orEmpty().filter { it.slug.isNotBlank() }.forEach { entry ->
                models.putIfAbsent(entry.slug, ModelDetailDto(entry.slug, entry.displayName ?: entry.slug))
                collect(entry.slug, ChronicleResult(
                    board, capture.fetchedAt.orEmpty(), capture.evaluationVersion, entry.rank, entry.score,
                    entry.priceIn, entry.priceOut, entry.currency,
                ))
            }
        }
    }
    val ranked = models.values.map { model ->
        val modelResults = results[model.slug].orEmpty()
        // The historical copy of a current entry has no price fields.
        val deduplicated = modelResults.distinctBy {
            listOf(it.board.slug, it.observedAt, it.version, it.rank, it.score)
        }.sortedByDescending { it.observedAt }
        ChronicleRecord(model, releaseDate(model.releaseDate), deduplicated)
    }
    val directoryRecords = directory?.models.orEmpty().map { entry ->
        val model = ModelDetailDto(
            slug = "models.dev:${entry.provider}/${entry.id}", displayName = entry.name,
            vendor = entry.providerName, sourceUrl = DIRECTORY_URL,
        )
        val quotes = if (entry.input != null || entry.output != null) listOf(ChronicleResult(
            board = BoardDto("models.dev", "${entry.providerName} · API 报价", "", sourceId = "Models.dev"),
            observedAt = directory?.observedAt.orEmpty(), version = null, rank = null, score = null,
            priceIn = entry.input, priceOut = entry.output, currency = "USD",
        )) else emptyList()
        ChronicleRecord(model, releaseDate(entry.date), quotes, entry)
    }
    return (ranked + directoryRecords)
        .sortedWith(compareByDescending<ChronicleRecord> { it.date }.thenBy { it.model.displayName }.thenBy { it.model.slug })
}

private fun releaseDate(value: String?): LocalDate? = value?.let {
    runCatching { LocalDate.parse(it.take(10)) }.getOrNull()?.takeIf { date -> date.year >= 2000 }
}

private fun EntryDto.asChronicleModel() = ModelDetailDto(
    slug = slug, displayName = displayName, vendor = vendor, license = license,
    releaseDate = releaseDate, sourceUrl = sourceUrl,
)

internal fun ChronicleRecord.matches(terms: List<String>): Boolean = terms.all { term ->
    model.displayName.contains(term, ignoreCase = true) || model.slug.contains(term, ignoreCase = true) ||
        model.vendor.orEmpty().contains(term, ignoreCase = true)
}

internal fun chronicleSearchTerms(query: String): List<String> = query.trim().split(queryWhitespace).filter(String::isNotEmpty)

internal fun groupChronicle(records: List<ChronicleRecord>): List<ChronicleGroup> =
    records.groupBy { record ->
        val date = record.date?.toString() ?: "unknown"
        val name = record.model.displayName.lowercase().filter(Char::isLetterOrDigit)
        "$date|$name"
    }.values.map { members ->
        val ordered = members.sortedWith(
            compareBy<ChronicleRecord> { it.directoryEntry != null }
                .thenByDescending { it.hasScore }
                .thenBy { it.model.displayName },
        )
        ChronicleGroup(ordered.first(), ordered)
    }.sortedWith(compareByDescending<ChronicleGroup> { it.date }.thenBy { it.canonical.model.displayName })

internal fun ChronicleGroup.matches(terms: List<String>): Boolean = terms.all { term ->
    members.any { record ->
        record.model.displayName.contains(term, ignoreCase = true) ||
            record.model.slug.contains(term, ignoreCase = true) ||
            record.model.vendor.orEmpty().contains(term, ignoreCase = true) ||
            record.directoryEntry?.providerName.orEmpty().contains(term, ignoreCase = true) ||
            record.directoryEntry?.id.orEmpty().contains(term, ignoreCase = true)
    }
}
