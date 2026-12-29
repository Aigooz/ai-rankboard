package com.ai.rankboard.ui.chronicle

import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.EntryDto
import com.ai.rankboard.data.DirectoryModel
import com.ai.rankboard.data.ModelDirectory
import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.data.Snapshot
import java.time.LocalDate
import java.time.YearMonth

private val queryWhitespace = Regex("\\s+")

internal data class ChronicleRecord(
    val model: ModelDetailDto,
    val date: LocalDate?,
    val results: List<ChronicleResult>,
    val directoryEntry: DirectoryModel? = null,
    val catalogRegion: ModelRegion? = null,
) {
    val group: String get() = date?.year?.toString() ?: UNKNOWN_YEAR
    val hasScore: Boolean get() = results.any { it.score != null }
    val hasPrice: Boolean get() = results.any { it.priceIn != null || it.priceOut != null }
}

internal const val DIRECTORY_URL = "https://models.dev/"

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

internal enum class ChronicleMode { TIMELINE, VENDORS, REGIONS }

internal data class OverviewFilter(
    val query: String = "",
    val vendors: Set<String> = emptySet(),
    val families: Set<ModelFamily> = emptySet(),
    val region: ModelRegion = ModelRegion.ALL,
    val source: String = "全部来源",
    val year: Int? = null,
    val month: Int? = null,
    val unknownDateOnly: Boolean = false,
    val mode: ChronicleMode = ChronicleMode.TIMELINE,
) {
    val isClear: Boolean
        get() = query.isBlank() && vendors.isEmpty() && families.isEmpty() &&
            region == ModelRegion.ALL && source == "全部来源" && year == null && month == null && !unknownDateOnly
}

internal data class ChronicleExplorerIndex(
    val groups: List<ChronicleGroup>,
    val facetGroups: List<ChronicleGroup>,
    val vendorFacetGroups: List<ChronicleGroup>,
    val familyFacetGroups: List<ChronicleGroup>,
    val regionFacetGroups: List<ChronicleGroup>,
    val months: List<ChronicleMonthBucket>,
    val vendorCounts: List<Pair<String, Int>>,
    val familyCounts: Map<ModelFamily, Int>,
    val regionCounts: Map<ModelRegion, Int>,
    val yearCounts: Map<Int, Int>,
)

internal data class ChronicleDirectorySummary(
    val totalEntries: Int,
    val mergedModels: Int,
    val datedModels: Int,
    val vendorCount: Int,
    val familyCount: Int,
    val familyModelCount: Int,
    val domesticCount: Int,
    val internationalCount: Int,
    val unknownRegionCount: Int,
)

internal fun summarizeDirectory(directory: ModelDirectory): ChronicleDirectorySummary {
    val merged = mutableMapOf<String, MutableList<DirectoryModel>>()
    directory.models.forEach { entry ->
        val date = parseChronicleReleaseDate(entry.date)?.toString() ?: "unknown"
        val name = entry.name.lowercase().filter(Char::isLetterOrDigit)
        merged.getOrPut("$date|$name", ::mutableListOf).add(entry)
    }
    val vendorLabels = mutableSetOf<String>()
    val familyLabels = mutableSetOf<ModelFamily>()
    var datedModels = 0
    var familyModelCount = 0
    var domesticCount = 0
    var internationalCount = 0
    var unknownRegionCount = 0
    merged.values.forEach { entries ->
        val representatives = entries.map { entry ->
            ChronicleRecord(
                model = ModelDetailDto(
                    slug = "models.dev:${entry.provider}/${entry.id}",
                    displayName = entry.name,
                    vendor = entry.providerName,
                    sourceUrl = DIRECTORY_URL,
                ),
                date = parseChronicleReleaseDate(entry.date),
                results = emptyList(),
                directoryEntry = entry,
            )
        }
        val familySet = representatives.mapNotNull(ChronicleRecord::detectedFamily).toSet()
        val regionSet = representatives.map(ChronicleRecord::detectedRegion).toSet()
        familyLabels += familySet
        if (familySet.isNotEmpty()) familyModelCount++
        if (representatives.first().date != null) datedModels++
        vendorLabels += representatives.map(ChronicleRecord::vendorLabel)
        when {
            com.ai.rankboard.data.ModelRegion.DOMESTIC in regionSet -> domesticCount++
            com.ai.rankboard.data.ModelRegion.INTERNATIONAL in regionSet -> internationalCount++
            else -> unknownRegionCount++
        }
    }
    return ChronicleDirectorySummary(
        totalEntries = directory.models.size,
        mergedModels = merged.size,
        datedModels = datedModels,
        vendorCount = vendorLabels.size,
        familyCount = familyLabels.size,
        familyModelCount = familyModelCount,
        domesticCount = domesticCount,
        internationalCount = internationalCount,
        unknownRegionCount = unknownRegionCount,
    )
}

internal fun filterChronicle(
    groups: List<ChronicleGroup>,
    filter: OverviewFilter,
): ChronicleExplorerIndex {
    val sourceGroups = groups.mapNotNull { group ->
        val sourceMembers = when (filter.source) {
            "榜单档案" -> group.members.filter { it.directoryEntry == null }
            "API 目录" -> group.members.filter { it.directoryEntry != null }
            else -> group.members
        }
        if (sourceMembers.isEmpty()) null else {
            val canonical = sourceMembers.firstOrNull { it.directoryEntry == null } ?: sourceMembers.first()
            group.copy(canonical = canonical, members = sourceMembers)
        }
    }
    val base = filter.copy(year = null, month = null, source = "全部来源")
    val facetGroups = sourceGroups.filter { it.matches(base) }
    val vendorFacetGroups = sourceGroups.filter { it.matches(base.copy(vendors = emptySet())) }
    val familyFacetGroups = sourceGroups.filter { it.matches(base.copy(families = emptySet())) }
    val regionFacetGroups = sourceGroups.filter { it.matches(base.copy(region = ModelRegion.ALL)) }
    val months = groupChronicleByMonth(facetGroups)
    return ChronicleExplorerIndex(
        groups = sourceGroups,
        facetGroups = facetGroups,
        vendorFacetGroups = vendorFacetGroups,
        familyFacetGroups = familyFacetGroups,
        regionFacetGroups = regionFacetGroups,
        months = months,
        vendorCounts = chronicleVendorCounts(vendorFacetGroups),
        familyCounts = familyFacetGroups.asSequence().flatMap(ChronicleGroup::familySet)
            .groupingBy { it }.eachCount(),
        regionCounts = chronicleRegionCounts(regionFacetGroups),
        yearCounts = months.filter { it.year != null }.groupingBy { it.year!! }
            .fold(0) { count, month -> count + month.modelCount },
    )
}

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
        ChronicleRecord(model, parseChronicleReleaseDate(model.releaseDate), deduplicated)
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
        ChronicleRecord(model, parseChronicleReleaseDate(entry.date), quotes, entry)
    }
    return (ranked + directoryRecords)
        .sortedWith(compareByDescending<ChronicleRecord> { it.date }.thenBy { it.model.displayName }.thenBy { it.model.slug })
}

internal fun parseChronicleReleaseDate(value: String?): LocalDate? = value?.let {
    runCatching { LocalDate.parse(it.trim().take(10)) }.getOrNull()
        ?.takeIf { date -> date.year >= 1950 && date != LocalDate.of(1970, 1, 1) }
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

internal fun ChronicleGroup.matches(filter: OverviewFilter): Boolean {
    if (!matches(chronicleSearchTerms(filter.query))) return false
    if (filter.vendors.isNotEmpty() && vendorLabels().none { it in filter.vendors }) return false
    if (filter.families.isNotEmpty() && familySet().none { it in filter.families }) return false
    if (!matchesRegion(filter.region)) return false
    if (filter.unknownDateOnly && date != null) return false
    if (filter.year != null && date?.year != filter.year) return false
    if (filter.month != null && date?.monthValue != filter.month) return false
    return when (filter.source) {
        "榜单档案" -> members.any { it.directoryEntry == null }
        "API 目录" -> members.any { it.directoryEntry != null }
        else -> true
    }
}

internal fun chronicleVendorCounts(groups: List<ChronicleGroup>): List<Pair<String, Int>> =
    groups.groupingBy { group -> group.canonical.vendorLabel() }
        .eachCount()
        .toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })

internal fun chronicleRegionCounts(groups: List<ChronicleGroup>): Map<ModelRegion, Int> =
    groups.mapNotNull(ChronicleGroup::primaryRegion)
        .groupingBy { it }
        .eachCount()

internal fun ChronicleGroup.primaryRegion(): ModelRegion? = when {
    ModelRegion.DOMESTIC in regionSet() -> ModelRegion.DOMESTIC
    ModelRegion.INTERNATIONAL in regionSet() -> ModelRegion.INTERNATIONAL
    else -> null
}

internal data class ChronicleMonthBucket(
    val year: Int?,
    val month: Int?,
    val groups: List<ChronicleGroup>,
    val countOverride: Int? = null,
    val vendorSummaryOverride: List<Pair<String, Int>>? = null,
) {
    val key: String
        get() = if (year != null && month != null) {
            YearMonth.of(year, month).toString()
        } else {
            UNKNOWN_YEAR
        }

    val label: String
        get() = if (year != null && month != null) "${year}年${month}月" else UNKNOWN_YEAR

    val modelCount: Int get() = countOverride ?: groups.size

    val vendorGroups: List<Pair<String, List<ChronicleGroup>>>
        get() = groups.groupBy { it.canonical.vendorLabel() }
            .toList()
            .sortedWith(compareByDescending<Pair<String, List<ChronicleGroup>>> { it.second.size }.thenBy { it.first })

    val vendorSummary: List<Pair<String, Int>>
        get() = vendorSummaryOverride ?: vendorGroups.map { (vendor, models) -> vendor to models.size }

    val vendorCount: Int
        get() = vendorSummaryOverride?.size ?: vendorGroups.size

    val familyCounts: List<Pair<ModelFamily, Int>>
        get() = groups.asSequence()
            .flatMap { it.familySet() }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedWith(compareByDescending<Pair<ModelFamily, Int>> { it.second }.thenBy { it.first.label })

    val regionCounts: List<Pair<com.ai.rankboard.data.ModelRegion, Int>>
        get() = groups.asSequence()
            .flatMap { it.regionSet() }
            .groupingBy { it }
            .eachCount()
            .toList()
    }

internal data class ChronicleYearBucket(
    val year: Int,
    val months: List<ChronicleMonthBucket>,
) {
    val modelCount: Int get() = months.sumOf(ChronicleMonthBucket::modelCount)

    val familyCounts: List<Pair<ModelFamily, Int>>
        get() = months.asSequence()
            .flatMap { it.groups }
            .flatMap { it.familySet() }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedWith(compareByDescending<Pair<ModelFamily, Int>> { it.second }.thenBy { it.first.label })
}

internal fun groupChronicleByMonth(groups: List<ChronicleGroup>): List<ChronicleMonthBucket> =
    groups.groupBy { group ->
        group.date?.let(YearMonth::from)
    }.map { (yearMonth, bucketGroups) ->
        if (yearMonth == null) {
            ChronicleMonthBucket(null, null, bucketGroups)
        } else {
            ChronicleMonthBucket(yearMonth.year, yearMonth.monthValue, bucketGroups)
        }
    }.sortedWith(
        compareByDescending<ChronicleMonthBucket> { it.year ?: Int.MIN_VALUE }
            .thenByDescending { it.month ?: 0 },
    )

internal fun chronicleYearBuckets(months: List<ChronicleMonthBucket>): List<ChronicleYearBucket> =
    months.filter { it.year != null }
        .groupBy { it.year ?: 0 }
        .map { (year, yearMonths) ->
            ChronicleYearBucket(
                year = year,
                months = yearMonths.sortedByDescending { it.month ?: 0 },
            )
        }
        .sortedByDescending { it.year }
