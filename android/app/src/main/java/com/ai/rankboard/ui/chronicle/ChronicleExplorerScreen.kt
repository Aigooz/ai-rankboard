package com.ai.rankboard.ui.chronicle

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.data.ModelDirectory
import com.ai.rankboard.data.ModelDirectoryCatalogFilter
import com.ai.rankboard.data.ModelDirectoryCatalogGroup
import com.ai.rankboard.data.ModelDirectoryFamilyCount
import com.ai.rankboard.data.ModelDirectoryMonthVendorCount
import com.ai.rankboard.data.ModelDirectoryRegionCount
import com.ai.rankboard.data.ModelDirectoryVendorCount
import com.ai.rankboard.data.ModelDirectoryYearMonthCount
import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.UNKNOWN_RELEASE_YEAR
import com.ai.rankboard.data.normalizeModelDirectoryCatalogSource
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.SoftTag
import com.ai.rankboard.ui.common.VendorIcon
import com.ai.rankboard.ui.common.isSafeBrowserUrl
import com.ai.rankboard.ui.common.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.util.Locale

private const val EXPLORER_ALL_SOURCES = "全部来源"
private val PREFERRED_VENDORS = listOf("OpenAI", "DeepSeek", "Anthropic", "Google", "阿里巴巴", "字节跳动", "MiniMax", "智谱")

/** Room-backed entry point; the legacy snapshot explorer remains available below for ranked data. */
@Composable
fun ChronicleExplorerScreen(
    onOpenModel: (String) -> Unit,
    initialMode: String = "timeline",
) {
    RoomCatalogExplorerScreen(onOpenModel, initialMode)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomCatalogExplorerScreen(
    onOpenModel: (String) -> Unit,
    initialMode: String,
) {
    val app = LocalContext.current.applicationContext as RankboardApp
    val mode = remember(initialMode) { when (initialMode) {
        "vendors" -> ChronicleMode.VENDORS
        "regions" -> ChronicleMode.REGIONS
        else -> ChronicleMode.TIMELINE
    } }
    val snapshot by app.snapshotStore.snapshotFlow.collectAsState()
    val snapshotIdentity = remember(snapshot) {
        "${snapshot.generatedAt}:${snapshot.revision}:${snapshot.models.size}:${snapshot.entriesByBoard.values.sumOf { it.size }}"
    }
    var filter by remember(mode) { mutableStateOf(OverviewFilter(mode = mode)) }
    var debouncedQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var total by remember { mutableStateOf(0) }
    var facetTotal by remember { mutableStateOf(0) }
    var monthsByYear by remember { mutableStateOf<Map<Int, List<ChronicleMonthBucket>>>(emptyMap()) }
    var unknownDateBucket by remember { mutableStateOf<ChronicleMonthBucket?>(null) }
    var vendors by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var vendorFacets by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var families by remember { mutableStateOf<Map<ModelFamily, Int>>(emptyMap()) }
    var regions by remember { mutableStateOf<Map<ModelRegion, Int>>(emptyMap()) }
    var groups by remember { mutableStateOf<List<ChronicleGroup>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var expandedSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var collapsedSections by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var vendorPickerOpen by rememberSaveable { mutableStateOf(false) }
    var familyPickerOpen by rememberSaveable { mutableStateOf(false) }
    var vendorQuery by rememberSaveable { mutableStateOf("") }
    var sourceMenuOpen by rememberSaveable { mutableStateOf(false) }
    var jumpPickerOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun dbFilter(year: Int? = filter.year, month: Int? = filter.month) = ModelDirectoryCatalogFilter(
        query = debouncedQuery,
        vendors = filter.vendors,
        families = filter.families.map { it.name }.toSet(),
        region = filter.region,
        year = if (filter.unknownDateOnly) UNKNOWN_RELEASE_YEAR else year,
        month = month,
        source = normalizeModelDirectoryCatalogSource(filter.source),
    )

    // Debounce text search so each keystroke doesn't fan out into a dozen
    // aggregate queries; non-text filters still apply immediately.
    LaunchedEffect(filter.query) {
        if (filter.query == debouncedQuery) return@LaunchedEffect
        if (filter.query.isNotEmpty()) delay(220)
        debouncedQuery = filter.query
    }

    LaunchedEffect(snapshotIdentity, filter.mode, debouncedQuery, filter.vendors, filter.families, filter.region, filter.source, filter.year, filter.month, filter.unknownDateOnly) {
        loading = true
        failed = false
        expandedSlug = null
        collapsedSections = emptySet()
        try {
            app.modelDirectoryCatalogStore.ensureRankedSynced(snapshot)
            val facet = dbFilter(null, null)
            val vendorFacet = facet.copy(vendors = emptySet())
            val familyFacet = facet.copy(families = emptySet())
            val regionFacet = facet.copy(region = ModelRegion.ALL)
            val fullFilter = dbFilter()
            val store = app.modelDirectoryCatalogStore
            // These facet aggregates are independent reads; run them together so
            // a filter change costs one round-trip instead of nine sequential scans.
            val aggregates = coroutineScope {
                val yearMonth = async { store.yearMonthCounts(facet) }
                val monthVendor = async { store.monthVendorCounts(facet) }
                val unknownDateDeferred = async { store.unknownDateCount(facet) }
                val unknownVendorsDeferred = async { store.unknownDateVendorCounts(facet) }
                val vendorOptionsDeferred = async { store.vendorCounts(vendorFacet) }
                val familiesDeferred = async { store.familyCounts(familyFacet) }
                val regionsDeferred = async { store.regionCounts(regionFacet) }
                val totalDeferred = async { store.filteredCount(fullFilter) }
                val facetTotalDeferred = async { store.filteredCount(regionFacet) }
                FacetAggregates(
                    yearMonth = yearMonth.await(),
                    monthVendor = monthVendor.await(),
                    unknownDateCount = unknownDateDeferred.await(),
                    unknownVendors = unknownVendorsDeferred.await(),
                    vendorOptions = vendorOptionsDeferred.await(),
                    families = familiesDeferred.await(),
                    regions = regionsDeferred.await(),
                    total = totalDeferred.await(),
                    facetTotal = facetTotalDeferred.await(),
                )
            }
            val yearMonthRows = aggregates.yearMonth
            val monthVendorRows = aggregates.monthVendor
            val unknownDateCount = aggregates.unknownDateCount
            val unknownVendors = aggregates.unknownVendors
            val vendorOptions = aggregates.vendorOptions
            val familyRows = aggregates.families
            val regionRows = aggregates.regions
            total = aggregates.total
            facetTotal = aggregates.facetTotal
            val yearCountMap = yearMonthRows.groupBy { it.year }
                .mapValues { (_, rows) -> rows.sumOf { it.modelCount } }
            val vendorCountsByMonth = monthVendorRows.groupBy { it.year to it.month }
                .mapValues { (_, rows) -> rows.map(ModelDirectoryMonthVendorCount::toPair) }
            val monthBuckets = yearMonthRows.map { row ->
                val year = row.year
                val month = row.month
                ChronicleMonthBucket(
                    year,
                    month,
                    emptyList(),
                    row.modelCount,
                    vendorCountsByMonth[year to month].orEmpty(),
                )
            }.groupBy { it.year ?: 0 }
            monthsByYear = yearCountMap.keys.associateWith { year ->
                monthBuckets[year].orEmpty().sortedBy { it.month }
            }
            unknownDateBucket = if (unknownDateCount > 0) {
                ChronicleMonthBucket(null, null, emptyList(), unknownDateCount, unknownVendors.map(ModelDirectoryVendorCount::toPair))
            } else null
            vendors = vendorOptions.map(ModelDirectoryVendorCount::toPair).sortedWith(
                compareBy<Pair<String, Int>> { PREFERRED_VENDORS.indexOf(it.first).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                    .thenByDescending { it.second },
            )
            vendorFacets = vendorOptions.map(ModelDirectoryVendorCount::toPair).toMap()
                .let { counts ->
                    counts.entries.sortedWith(
                        compareBy<Map.Entry<String, Int>> { PREFERRED_VENDORS.indexOf(it.key).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                            .thenByDescending { it.value },
                    ).map { it.key to it.value }
                }
            families = familyRows.mapNotNull { row -> ModelFamily.entries.firstOrNull { it.name == row.familyKey }?.let { it to row.modelCount } }.toMap()
            regions = regionRows.mapNotNull { row -> runCatching { ModelRegion.valueOf(row.region) }.getOrNull()?.let { it to row.modelCount } }.toMap()
            val firstPage = if (filter.year != null && filter.month != null) {
                app.modelDirectoryCatalogStore.monthModelGroupsPage(filter.year!!, filter.month!!, dbFilter(), ROOM_PAGE_SIZE, 0)
            } else if (filter.mode == ChronicleMode.VENDORS && (filter.families.size == 1 || filter.vendors.size == 1)) {
                app.modelDirectoryCatalogStore.evolutionGroupsPage(dbFilter(), ROOM_PAGE_SIZE, 0)
            } else {
                app.modelDirectoryCatalogStore.modelGroupsPage(dbFilter(), ROOM_PAGE_SIZE, 0)
            }
            groups = firstPage.map(::catalogGroup)
            hasMore = groups.size < total
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (currentCoroutineContext().isActive) {
                failed = true
                facetTotal = 0
                android.util.Log.e("ChronicleExplorer", "Failed to load model catalog", error)
            }
        } finally {
            if (currentCoroutineContext().isActive) loading = false
        }
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        val pageFilter = dbFilter()
        val pageOffset = groups.size
        val isEvolution = filter.mode == ChronicleMode.VENDORS &&
            (filter.families.size == 1 || filter.vendors.size == 1)
        scope.launch {
            loadingMore = true
            val next = runCatching {
                if (pageFilter.year != null && pageFilter.month != null) {
                    app.modelDirectoryCatalogStore.monthModelGroupsPage(pageFilter.year, pageFilter.month, pageFilter, ROOM_PAGE_SIZE, pageOffset)
                } else if (isEvolution) {
                    app.modelDirectoryCatalogStore.evolutionGroupsPage(pageFilter, ROOM_PAGE_SIZE, pageOffset)
                } else {
                    app.modelDirectoryCatalogStore.modelGroupsPage(pageFilter, ROOM_PAGE_SIZE, pageOffset)
                }
            }.getOrDefault(emptyList())
            if (pageFilter == dbFilter()) {
                groups = groups + next.map(::catalogGroup)
                hasMore = groups.size < total
            }
            loadingMore = false
        }
    }

    val selectedMonths = filter.year?.let { monthsByYear[it].orEmpty() }.orEmpty()
    val selectedMonth = selectedMonths.firstOrNull { it.month == filter.month }
    val allTimeMonths = remember(monthsByYear, unknownDateBucket) {
        (monthsByYear.values.flatten() + listOfNotNull(unknownDateBucket)).sortedWith(
            compareByDescending<ChronicleMonthBucket> { it.year ?: Int.MIN_VALUE }
                .thenByDescending { it.month ?: 0 },
        )
    }
    val selectedFamily = filter.families.singleOrNull()
    val selectedVendor = filter.vendors.singleOrNull()
    val sectionCounts = remember(filter.mode, vendorFacets, regions) {
        when (filter.mode) {
            ChronicleMode.VENDORS -> vendorFacets.toMap()
            ChronicleMode.REGIONS -> mapOf(
                "国内" to (regions[ModelRegion.DOMESTIC] ?: 0),
                "国外" to (regions[ModelRegion.INTERNATIONAL] ?: 0),
                "地区未知" to (regions[ModelRegion.ALL] ?: 0),
            )
            else -> emptyMap()
        }
    }
    val hasFilters = filter.query.isNotBlank() || filter.vendors.isNotEmpty() || filter.families.isNotEmpty() ||
        filter.region != ModelRegion.ALL || filter.year != null || filter.month != null || filter.unknownDateOnly ||
        filter.source != EXPLORER_ALL_SOURCES

    Scaffold(topBar = { MobilePageHeader(eyebrow = "MODEL HISTORY", title = "模型总览", compact = true) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ExplorerModeTabs(filter.mode) { filter = filter.copy(mode = it, year = null, month = null, unknownDateOnly = false) }
            SearchField(filter.query, { filter = filter.copy(query = it, year = null, month = null) }, "搜索模型、厂商或系列", Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            if (hasFilters) ActiveFilterChips(filter) { filter = it }
            OverviewFilterBar(vendors, families, regions, facetTotal, filter.vendors, filter.families, { vendorPickerOpen = true }, { familyPickerOpen = true }, filter.region) { filter = filter.copy(region = it, year = null, month = null) }
            val displayedTotal = selectedMonth?.modelCount
                ?: if (filter.year != null) selectedMonths.sumOf { it.modelCount } else total
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = String.format(Locale.ROOT, "%,d 个模型", displayedTotal),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.clickable { sourceMenuOpen = true },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                filter.source,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (filter.mode == ChronicleMode.TIMELINE && filter.year == null && !filter.unknownDateOnly) {
                        TextButton(
                            onClick = { jumpPickerOpen = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("按月跳转", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
                DropdownMenu(sourceMenuOpen, { sourceMenuOpen = false }) {
                    listOf(EXPLORER_ALL_SOURCES, "榜单档案", "API 目录").forEach { source -> DropdownMenuItem({ Text(source) }, { sourceMenuOpen = false; filter = filter.copy(source = source, year = null, month = null) }) }
                }
            }
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
                failed -> EmptyExplorerState { filter = OverviewFilter(mode = filter.mode) }
                total == 0 -> EmptyExplorerState { filter = OverviewFilter(mode = filter.mode) }
                filter.mode == ChronicleMode.TIMELINE && filter.unknownDateOnly -> CatalogUnknownDateList(
                    groups = groups,
                    total = total,
                    vendorCounts = unknownDateBucket?.vendorSummary.orEmpty().toMap(),
                    hasMore = hasMore,
                    loadingMore = loadingMore,
                    onLoadMore = ::loadMore,
                    collapsedSections = collapsedSections,
                    onToggleSection = { collapsedSections = collapsedSections.toggle(it) },
                    expandedSlug = expandedSlug,
                    onToggleModel = { expandedSlug = if (expandedSlug == it) null else it },
                    onOpenModel = onOpenModel,
                )
                filter.mode == ChronicleMode.TIMELINE && filter.year == null && !filter.unknownDateOnly -> LegacyCatalogAllTimeList(groups, allTimeMonths, hasMore, loadingMore, ::loadMore, expandedSlug, { expandedSlug = if (expandedSlug == it) null else it }, onOpenModel)
                filter.mode == ChronicleMode.TIMELINE && filter.month != null -> CatalogMonthList(filter.year!!, filter.month!!, selectedMonth?.modelCount ?: total, selectedMonth?.vendorSummary.orEmpty().toMap(), groups, hasMore, loadingMore, ::loadMore, collapsedSections, { collapsedSections = collapsedSections.toggle(it) }, expandedSlug, { expandedSlug = if (expandedSlug == it) null else it }, onOpenModel)
                filter.mode == ChronicleMode.TIMELINE && filter.year != null -> MonthChooserList(selectedMonths, { filter = filter.copy(month = it) })
                filter.mode == ChronicleMode.VENDORS && (selectedFamily != null || selectedVendor != null) -> FamilyEvolutionList(
                    groups,
                    selectedFamily?.let { "${it.label} 系列演进" } ?: "$selectedVendor 模型演进",
                    selectedFamily?.vendor?.uppercase(Locale.ROOT) ?: selectedVendor.orEmpty().uppercase(Locale.ROOT),
                    total,
                    listState,
                    onOpenModel,
                    hasMore,
                    loadingMore,
                    ::loadMore,
                )
                else -> VendorOrRegionList(
                    groups = groups,
                    mode = filter.mode,
                    sectionCounts = sectionCounts,
                    listState = listState,
                    expandedModelSlug = expandedSlug,
                    collapsedSections = collapsedSections,
                    onToggleModel = { expandedSlug = if (expandedSlug == it) null else it },
                    onToggleSection = { collapsedSections = collapsedSections.toggle(it) },
                    onOpenModel = onOpenModel,
                    hasMore = hasMore,
                    loadingMore = loadingMore,
                    onLoadMore = ::loadMore,
                )
            }
        }
    }

    if (vendorPickerOpen) VendorPickerDialog(vendorFacets, vendorQuery, { vendorQuery = it }, filter.vendors, { filter = filter.copy(vendors = filter.vendors.toggle(it), year = null, month = null, unknownDateOnly = false) }, { vendorPickerOpen = false; vendorQuery = "" })
    if (familyPickerOpen) FamilyPickerDialog(families, filter.families, { filter = filter.copy(families = filter.families.toggle(it), year = null, month = null, unknownDateOnly = false) }, { familyPickerOpen = false })
    if (jumpPickerOpen) {
        YearMonthJumpDialog(monthsByYear, { year, month ->
            jumpPickerOpen = false
            filter = filter.copy(year = year, month = month)
        }, { jumpPickerOpen = false })
    }
}

private const val ROOM_PAGE_SIZE = 50

/** Bundle of the independent facet aggregates loaded together for one filter. */
private data class FacetAggregates(
    val yearMonth: List<ModelDirectoryYearMonthCount>,
    val monthVendor: List<ModelDirectoryMonthVendorCount>,
    val unknownDateCount: Int,
    val unknownVendors: List<ModelDirectoryVendorCount>,
    val vendorOptions: List<ModelDirectoryVendorCount>,
    val families: List<ModelDirectoryFamilyCount>,
    val regions: List<ModelDirectoryRegionCount>,
    val total: Int,
    val facetTotal: Int,
)

private fun ModelDirectoryVendorCount.toPair(): Pair<String, Int> = vendorLabel to modelCount
private fun ModelDirectoryMonthVendorCount.toPair(): Pair<String, Int> = vendorLabel to modelCount

private fun catalogGroup(value: ModelDirectoryCatalogGroup): ChronicleGroup {
    val ranked = value.sourceType == "ranked"
    val model = com.ai.rankboard.data.ModelDetailDto(
        value.slug,
        value.name,
        value.vendorLabel,
        sourceUrl = if (ranked) null else "https://models.dev/",
        releaseDate = value.date,
        catalogSource = if (ranked) "ranked-archive" else "models.dev",
        hasScores = value.score != null,
    )
    val entry = if (ranked) null else com.ai.rankboard.data.DirectoryModel(
        value.slug.substringAfterLast(':'), value.provider, value.providerName, value.name, value.date, value.input, value.output,
    )
    val results = buildList {
        value.score?.let { score ->
            add(ChronicleResult(BoardDto("ranked-archive", "榜单档案", "overall"), value.date.orEmpty(), null, null, score))
        }
        if (ranked && (value.input != null || value.output != null)) {
            add(ChronicleResult(
                BoardDto("models.dev", "API 目录报价", "pricing", sourceId = "models.dev"),
                value.date.orEmpty(), null, null, null, value.input, value.output, "USD",
            ))
        }
    }
    val record = ChronicleRecord(
        model = model,
        date = value.date?.let(::parseChronicleReleaseDate),
        results = results,
        directoryEntry = entry,
        catalogRegion = runCatching { ModelRegion.valueOf(value.region) }.getOrNull(),
    )
    return ChronicleGroup(record, listOf(record))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LegacyCatalogAllTimeList(
    groups: List<ChronicleGroup>,
    monthStats: List<ChronicleMonthBucket>,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    expandedModelSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val months = remember(groups, monthStats) {
        val statsByKey = monthStats.associateBy(ChronicleMonthBucket::key)
        groupChronicleByMonth(groups).map { loaded ->
            val stats = statsByKey[loaded.key] ?: return@map loaded
            loaded.copy(countOverride = stats.modelCount, vendorSummaryOverride = stats.vendorSummary)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
    ) {
        months.forEach { month ->
            stickyHeader(key = "catalog-sticky-${month.key}") { MonthStickyHeader(month) }
            items(month.groups, key = { "catalog-${month.key}-${it.canonical.model.slug}" }) { group ->
                ChronicleModelRow(group, expandedModelSlug, onToggleModel, onOpenModel)
            }
        }
        if (hasMore) {
            item(key = "catalog-load-more") {
                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    if (loadingMore) CircularProgressIndicator(Modifier.size(26.dp)) else TextButton(onClick = onLoadMore) { Text("加载更多") }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LegacyCatalogMonthList(
    year: Int,
    month: Int,
    count: Int,
    groups: List<ChronicleGroup>,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    expandedModelSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val month = remember(year, month, groups, count) {
        groupChronicleByMonth(groups.filter { it.date?.year == year && it.date?.monthValue == month })
            .firstOrNull { it.year == year && it.month == month }
            ?.copy(countOverride = count)
            ?: ChronicleMonthBucket(year, month, emptyList(), count)
    }
    Column(Modifier.fillMaxSize()) {
        MonthModelsList(
            month = month,
            listState = listState,
            expandedModelSlug = expandedModelSlug,
            collapsedSections = collapsedSections,
            onToggleModel = onToggleModel,
            onToggleSection = onToggleSection,
            onOpenModel = onOpenModel,
        )
        if (hasMore) {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                if (loadingMore) CircularProgressIndicator(Modifier.size(26.dp)) else TextButton(onClick = onLoadMore) { Text("加载更多") }
            }
        }
    }
}

@Composable
private fun LegacyVendorPickerDialog(
    vendors: List<Pair<String, Int>>,
    query: String,
    onQueryChange: (String) -> Unit,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDone: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("选择厂商") },
        text = {
            Column {
                SearchField(query, onQueryChange, "搜索厂商")
                LazyColumn(Modifier.height(360.dp)) {
                    items(vendors.filter { it.first.contains(query, ignoreCase = true) }, key = { "picker-vendor-${it.first}" }) { (vendor, count) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggle(vendor) }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VendorIcon(vendor = vendor, size = 23.dp)
                            Text(vendor, Modifier.weight(1f).padding(start = 9.dp))
                            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (vendor in selected) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("完成") } },
    )
}

@Composable
private fun LegacyFamilyPickerDialog(
    families: Map<ModelFamily, Int>,
    selected: Set<ModelFamily>,
    onToggle: (ModelFamily) -> Unit,
    onDone: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("选择系列") },
        text = {
            LazyColumn(Modifier.height(360.dp)) {
                items(families.entries.toList(), key = { "picker-family-${it.key.name}" }) { (family, count) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggle(family) }.padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(family.label, Modifier.weight(1f))
                        Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (family in selected) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("完成") } },
    )
}

@Composable
private fun LegacyYearJumpDialog(
    years: List<Int>,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("跳转到年份") },
        text = {
            LazyColumn(Modifier.height(360.dp)) {
                items(years.sortedDescending(), key = { "jump-year-$it" }) { year ->
                    Text(
                        "$year 年",
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(year) }.padding(vertical = 10.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LegacyChronicleExplorerScreen(
    onOpenModel: (String) -> Unit,
    initialMode: String = "timeline",
) {
    val app = LocalContext.current.applicationContext as RankboardApp
    val snapshot by app.snapshotStore.snapshotFlow.collectAsState()
    var directory by remember(app) { mutableStateOf<ModelDirectory?>(null) }
    LaunchedEffect(app) {
        directory = app.modelDirectoryStore.get()
    }

    var records by remember { mutableStateOf<List<ChronicleRecord>?>(null) }
    LaunchedEffect(snapshot, directory) {
        records = withContext(Dispatchers.Default) { buildChronicle(snapshot, directory) }
    }

    val startMode = remember(initialMode) {
        when (initialMode) {
            "vendors" -> ChronicleMode.VENDORS
            "regions" -> ChronicleMode.REGIONS
            else -> ChronicleMode.TIMELINE
        }
    }
    var filter by remember(startMode) { mutableStateOf(OverviewFilter(mode = startMode)) }
    var expandedModelSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var collapsedSections by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var vendorPickerOpen by rememberSaveable { mutableStateOf(false) }
    var familyPickerOpen by rememberSaveable { mutableStateOf(false) }
    var vendorQuery by rememberSaveable { mutableStateOf("") }
    var sourceMenuOpen by rememberSaveable { mutableStateOf(false) }
    var jumpPickerOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var groups by remember { mutableStateOf<List<ChronicleGroup>?>(null) }
    LaunchedEffect(records) {
        groups = records?.let { withContext(Dispatchers.Default) { groupChronicle(it) } }
    }
    var explorerIndex by remember { mutableStateOf<ChronicleExplorerIndex?>(null) }
    LaunchedEffect(groups, filter) {
        val sourceGroups = groups ?: return@LaunchedEffect
        explorerIndex = null
        explorerIndex = withContext(Dispatchers.Default) { filterChronicle(sourceGroups, filter) }
    }
    val facetGroups = explorerIndex?.facetGroups.orEmpty()
    val vendorCounts = explorerIndex?.vendorCounts.orEmpty()
    val familyCounts = explorerIndex?.familyCounts.orEmpty()
    val regionCounts = explorerIndex?.regionCounts.orEmpty()
    val months = explorerIndex?.months.orEmpty()
    val years = explorerIndex?.yearCounts.orEmpty()
    val earliestMonth = remember(months) { months.lastOrNull { it.year != null } }
    val selectedYearMonths = remember(months, filter.year) {
        if (filter.year == null) emptyList() else months.filter { it.year == filter.year }
    }
    val selectedMonth = remember(selectedYearMonths, filter.month) {
        selectedYearMonths.firstOrNull { it.month == filter.month }
    }
    val hasFacetFilters = filter.query.isNotBlank() || filter.vendors.isNotEmpty() ||
        filter.families.isNotEmpty() || filter.region != ModelRegion.ALL || filter.source != EXPLORER_ALL_SOURCES ||
        filter.year != null || filter.month != null
    val selectedFamily = filter.families.singleOrNull()
    val selectedVendor = filter.vendors.singleOrNull()

    LaunchedEffect(filter) {
        listState.scrollToItem(0)
        expandedModelSlug = null
        collapsedSections = emptySet()
    }

    Scaffold(
        topBar = {
            MobilePageHeader(eyebrow = "MODEL HISTORY", title = "模型总览", compact = true)
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            ExplorerModeTabs(
                selected = filter.mode,
                onSelect = { mode -> filter = filter.copy(mode = mode, year = null, month = null) },
            )
            SearchField(
                value = filter.query,
                onValueChange = { filter = filter.copy(query = it, year = null, month = null) },
                placeholder = "搜索模型、厂商或系列",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (hasFacetFilters) {
                ActiveFilterChips(filter) { filter = it }
            }
            OverviewFilterBar(
                vendors = vendorCounts,
                families = familyCounts,
                regions = regionCounts,
                total = explorerIndex?.regionFacetGroups?.size ?: facetGroups.size,
                selectedVendors = filter.vendors,
                selectedFamilies = filter.families,
                onOpenAllVendors = { vendorPickerOpen = true },
                onOpenFamilies = { familyPickerOpen = true },
                selectedRegion = filter.region,
                onSelectRegion = { region -> filter = filter.copy(region = region, year = null, month = null) },
            )
            when (filter.mode) {
                ChronicleMode.TIMELINE -> {
                    YearRail(years, filter.year) { year ->
                        filter = filter.copy(year = year, month = null)
                    }
                    if (filter.year != null) {
                        MonthGrid(
                            year = filter.year!!,
                            months = selectedYearMonths,
                            selectedMonth = filter.month,
                            onSelectMonth = { month -> filter = filter.copy(month = month) },
                        )
                    }
                }
                ChronicleMode.VENDORS, ChronicleMode.REGIONS -> Unit
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val displayedCount = when {
                    filter.mode == ChronicleMode.TIMELINE && selectedMonth != null -> selectedMonth.modelCount
                    filter.mode == ChronicleMode.TIMELINE && filter.year != null -> months.filter { it.year == filter.year }.sumOf { it.modelCount }
                    else -> facetGroups.size
                }
                Text("$displayedCount 个模型", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Box {
                    TextButton(onClick = { sourceMenuOpen = true }) {
                        Text(filter.source)
                        Icon(Icons.Filled.ExpandMore, contentDescription = null)
                    }
                    DropdownMenu(expanded = sourceMenuOpen, onDismissRequest = { sourceMenuOpen = false }) {
                        listOf(EXPLORER_ALL_SOURCES, "榜单档案", "API 目录").forEach { source ->
                            DropdownMenuItem(
                                text = { Text(source) },
                                onClick = {
                                    sourceMenuOpen = false
                                    filter = filter.copy(source = source, year = null, month = null)
                                },
                            )
                        }
                    }
                }
            }

            when {
                records == null || groups == null || explorerIndex == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
                facetGroups.isEmpty() -> EmptyExplorerState {
                    filter = OverviewFilter(mode = filter.mode)
                }
                filter.mode == ChronicleMode.TIMELINE && filter.year == null -> {
                    AllTimeList(
                        months = months,
                        years = years.keys.sorted(),
                        earliestMonth = earliestMonth,
                        listState = listState,
                        onOpenEarliestMonth = { month -> filter = filter.copy(year = month.year, month = month.month) },
                        onOpenJumpPicker = { jumpPickerOpen = true },
                        onJumpToMonth = { month ->
                            val monthIndex = months.indexOfFirst { it.key == month.key }
                            if (monthIndex >= 0) scope.launch {
                                listState.animateScrollToItem(1 + months.take(monthIndex).sumOf { it.groups.size + 1 })
                            }
                        },
                        expandedModelSlug = expandedModelSlug,
                        onToggleModel = { slug -> expandedModelSlug = if (expandedModelSlug == slug) null else slug },
                        onOpenModel = onOpenModel,
                    )
                }
                filter.mode == ChronicleMode.TIMELINE && filter.month != null && selectedMonth != null -> {
                    MonthModelsList(
                        month = selectedMonth!!,
                        listState = listState,
                        expandedModelSlug = expandedModelSlug,
                        collapsedSections = collapsedSections,
                        onToggleModel = { slug -> expandedModelSlug = if (expandedModelSlug == slug) null else slug },
                        onToggleSection = { section -> collapsedSections = collapsedSections.toggle(section) },
                        onOpenModel = onOpenModel,
                    )
                }
                filter.mode == ChronicleMode.TIMELINE && filter.year != null -> {
                    MonthChooserList(
                        months = selectedYearMonths,
                        onSelect = { month -> filter = filter.copy(month = month) },
                    )
                }
                filter.mode == ChronicleMode.VENDORS && (selectedFamily != null || selectedVendor != null) -> {
                    val evolutionGroups = if (selectedFamily != null) {
                        facetGroups.filter { selectedFamily in it.familySet() }
                    } else {
                        facetGroups.filter { selectedVendor in it.vendorLabels() }
                    }
                    FamilyEvolutionList(
                        groups = evolutionGroups.sortedWith(compareBy<ChronicleGroup> { it.date == null }.thenBy { it.date }.thenBy { it.canonical.model.displayName }),
                        title = selectedFamily?.let { "${it.label} 系列演进" } ?: "$selectedVendor 模型演进",
                        eyebrow = selectedFamily?.vendor?.uppercase(Locale.ROOT) ?: selectedVendor.orEmpty().uppercase(Locale.ROOT),
                        listState = listState,
                        onOpenModel = onOpenModel,
                    )
                }
                else -> {
                    VendorOrRegionList(
                        groups = facetGroups,
                        mode = filter.mode,
                        listState = listState,
                        expandedModelSlug = expandedModelSlug,
                        collapsedSections = collapsedSections,
                        onToggleModel = { slug -> expandedModelSlug = if (expandedModelSlug == slug) null else slug },
                        onToggleSection = { section -> collapsedSections = collapsedSections.toggle(section) },
                        onOpenModel = onOpenModel,
                    )
                }
            }
        }
    }

    if (vendorPickerOpen) {
        AlertDialog(
            onDismissRequest = { vendorPickerOpen = false },
            title = { Text("选择厂商") },
            text = {
                Column {
                    SearchField(
                        value = vendorQuery,
                        onValueChange = { vendorQuery = it },
                        placeholder = "搜索厂商",
                    )
                    LazyColumn(modifier = Modifier.height(360.dp)) {
                        items(
                            vendorCounts.filter { it.first.contains(vendorQuery, ignoreCase = true) },
                            key = { "vendor-dialog-${it.first}" },
                        ) { (vendor, count) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    filter = filter.copy(vendors = filter.vendors.toggle(vendor), year = null, month = null)
                                }.padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VendorIcon(vendor = vendor, size = 23.dp)
                                Text(vendor, modifier = Modifier.weight(1f).padding(start = 9.dp))
                                Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (vendor in filter.vendors) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vendorPickerOpen = false; vendorQuery = "" }) { Text("完成") }
            },
        )
    }
    if (familyPickerOpen) {
        AlertDialog(
            onDismissRequest = { familyPickerOpen = false },
            title = { Text("选择系列") },
            text = {
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(
                        ModelFamily.entries.filter { (familyCounts[it] ?: 0) > 0 },
                        key = { "family-dialog-${it.name}" },
                    ) { family ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                filter = filter.copy(families = filter.families.toggle(family), year = null, month = null)
                            }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(family.label, modifier = Modifier.weight(1f))
                            Text("${familyCounts[family]}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (family in filter.families) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { familyPickerOpen = false }) { Text("完成") } },
        )
    }
    if (jumpPickerOpen) {
        AlertDialog(
            onDismissRequest = { jumpPickerOpen = false },
            title = { Text("跳转到年月") },
            text = {
                LazyColumn(Modifier.height(420.dp)) {
                    months.filter { it.year != null }.groupBy { it.year }.forEach { (year, yearMonths) ->
                        stickyHeader(key = "jump-year-$year") {
                            Surface(color = MaterialTheme.colorScheme.surface) {
                                Text("${year}年", modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), fontWeight = FontWeight.Bold)
                            }
                        }
                        items(yearMonths, key = { "jump-month-${it.key}" }) { month ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    jumpPickerOpen = false
                                    scope.launch {
                                        val monthIndex = months.indexOfFirst { it.key == month.key }
                                        if (monthIndex >= 0) listState.animateScrollToItem(1 + months.take(monthIndex).sumOf { it.groups.size + 1 })
                                    }
                                }.padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${month.month}月", modifier = Modifier.weight(1f))
                                Text("${month.modelCount} 个", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { jumpPickerOpen = false }) { Text("关闭") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExplorerModeTabs(selected: ChronicleMode, onSelect: (ChronicleMode) -> Unit) {
    val modes = ChronicleMode.entries
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        modes.forEachIndexed { index, mode ->
            val label = when (mode) {
                ChronicleMode.TIMELINE -> "时间线"
                ChronicleMode.VENDORS -> "厂商系列"
                ChronicleMode.REGIONS -> "地区"
            }
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                icon = {},
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ActiveFilterChips(filter: OverviewFilter, onChange: (OverviewFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        items(filter.vendors.sorted(), key = { "active-vendor-$it" }) { vendor ->
            FilterChip(true, { onChange(filter.copy(vendors = filter.vendors - vendor)) }, label = { Text(vendor) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        items(filter.families.toList(), key = { "active-family-${it.name}" }) { family ->
            FilterChip(true, { onChange(filter.copy(families = filter.families - family)) }, label = { Text(family.label) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        if (filter.region != ModelRegion.ALL) item(key = "active-region") {
            FilterChip(true, { onChange(filter.copy(region = ModelRegion.ALL)) }, label = { Text(filter.region.label) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        if (filter.query.isNotBlank()) item(key = "active-query") {
            FilterChip(true, { onChange(filter.copy(query = "")) }, label = { Text(filter.query, maxLines = 1, overflow = TextOverflow.Ellipsis) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        if (filter.unknownDateOnly) item(key = "active-unknown-date") {
            FilterChip(true, { onChange(filter.copy(unknownDateOnly = false)) }, label = { Text(UNKNOWN_YEAR) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        if (filter.source != EXPLORER_ALL_SOURCES) item(key = "active-source") {
            FilterChip(true, { onChange(filter.copy(source = EXPLORER_ALL_SOURCES)) }, label = { Text(filter.source) }, trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) })
        }
        if (filter.year != null) item(key = "active-year") {
            FilterChip(
                true,
                { onChange(filter.copy(year = null, month = null)) },
                label = { Text(if (filter.month != null) "${filter.year}年${filter.month}月" else "${filter.year}年") },
                trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(14.dp)) },
            )
        }
    }
}

@Composable
private fun CatalogFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingChevron: Boolean = false,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            selectedLabelColor = MaterialTheme.colorScheme.primary,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedTrailingIconColor = MaterialTheme.colorScheme.primary,
        ),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingIcon = if (trailingChevron) {
            {
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else null,
    )
}

@Composable
private fun OverviewFilterBar(
    vendors: List<Pair<String, Int>>,
    families: Map<ModelFamily, Int>,
    regions: Map<ModelRegion, Int>,
    total: Int,
    selectedVendors: Set<String>,
    selectedFamilies: Set<ModelFamily>,
    onOpenAllVendors: () -> Unit,
    onOpenFamilies: () -> Unit,
    selectedRegion: ModelRegion,
    onSelectRegion: (ModelRegion) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "overview-filter-vendors") {
            CatalogFilterChip(
                label = if (selectedVendors.isEmpty()) "厂商 ${vendors.size}" else "厂商 ${selectedVendors.size}",
                selected = selectedVendors.isNotEmpty(),
                onClick = onOpenAllVendors,
                trailingChevron = true,
            )
        }
        item(key = "overview-filter-families") {
            CatalogFilterChip(
                label = if (selectedFamilies.isEmpty()) "系列 ${families.size}" else "系列 ${selectedFamilies.size}",
                selected = selectedFamilies.isNotEmpty(),
                onClick = onOpenFamilies,
                trailingChevron = true,
            )
        }
        listOf(ModelRegion.ALL, ModelRegion.DOMESTIC, ModelRegion.INTERNATIONAL).forEach { region ->
            item(key = "overview-filter-region-${region.name}") {
                val count = when (region) {
                    ModelRegion.ALL -> total
                    else -> regions[region] ?: 0
                }
                CatalogFilterChip(
                    label = if (region == ModelRegion.ALL) {
                        region.label
                    } else {
                        "${region.label} ${String.format(Locale.ROOT, "%,d", count)}"
                    },
                    selected = selectedRegion == region,
                    onClick = { onSelectRegion(region) },
                )
            }
        }
    }
}

@Composable
private fun YearRail(years: Map<Int, Int>, selectedYear: Int?, onSelect: (Int?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "year-all") {
            CatalogFilterChip(label = "全部时间", selected = selectedYear == null, onClick = { onSelect(null) })
        }
        items(years.entries.toList().sortedBy { it.key }, key = { "year-${it.key}" }) { (year, count) ->
            CatalogFilterChip(
                label = "$year · $count",
                selected = selectedYear == year,
                onClick = { onSelect(if (selectedYear == year) null else year) },
            )
        }
    }
}

@Composable
private fun MonthGrid(
    year: Int,
    months: List<ChronicleMonthBucket>,
    selectedMonth: Int?,
    onSelectMonth: (Int?) -> Unit,
) {
    val counts = remember(months) { months.associate { it.month!! to it.modelCount } }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (1..6).forEach { month ->
                MonthCell(year, month, counts[month] ?: 0, selectedMonth == month, { onSelectMonth(month) }, Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (7..12).forEach { month ->
                MonthCell(year, month, counts[month] ?: 0, selectedMonth == month, { onSelectMonth(month) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MonthCell(year: Int, month: Int, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        modifier = modifier.height(48.dp).clickable(enabled = count > 0, onClick = onClick),
        shape = RoundedCornerShape(7.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 1.dp else 0.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("${month}月", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(if (count == 0) "—" else count.toString(), style = MaterialTheme.typography.labelSmall, color = if (count == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun VendorAndFamilyFilters(
    vendors: List<Pair<String, Int>>,
    families: Map<ModelFamily, Int>,
    selectedVendors: Set<String>,
    selectedFamilies: Set<ModelFamily>,
    onToggleVendor: (String) -> Unit,
    onToggleFamily: (ModelFamily) -> Unit,
    onOpenAllVendors: () -> Unit,
) {
    val vendorMap = vendors.toMap()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(PREFERRED_VENDORS.filter { it in vendorMap }, key = { "preferred-$it" }) { vendor ->
            FilterChip(selectedVendors.contains(vendor), { onToggleVendor(vendor) }, label = { Text("$vendor ${vendorMap[vendor]}") })
        }
        item(key = "all-vendors") { FilterChip(false, onOpenAllVendors, label = { Text("全部厂商 ${vendors.size}") }) }
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(ModelFamily.entries.filter { (families[it] ?: 0) > 0 }, key = { "family-${it.name}" }) { family ->
            FilterChip(
                selectedFamilies.contains(family),
                { onToggleFamily(family) },
                label = { Text("${family.label} ${families[family]}") },
            )
        }
    }
}

@Composable
private fun RegionSummary(
    counts: Map<ModelRegion, Int>,
    total: Int,
    selected: ModelRegion,
    onSelect: (ModelRegion) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        listOf(ModelRegion.ALL, ModelRegion.DOMESTIC, ModelRegion.INTERNATIONAL).forEach { region ->
            val label = if (region == ModelRegion.ALL) "全部 $total" else "${region.label} ${counts[region] ?: 0}"
            FilterChip(selected == region, { onSelect(region) }, label = { Text(label) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AllTimeList(
    months: List<ChronicleMonthBucket>,
    years: List<Int>,
    earliestMonth: ChronicleMonthBucket?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenEarliestMonth: (ChronicleMonthBucket) -> Unit,
    onOpenJumpPicker: () -> Unit,
    onJumpToMonth: (ChronicleMonthBucket) -> Unit,
    expandedModelSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 54.dp, top = 5.dp, bottom = 20.dp),
        ) {
            item(key = "chronology-shortcuts") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    earliestMonth?.let { month ->
                        AppCard(Modifier.fillMaxWidth().clickable { onOpenEarliestMonth(month) }) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                MobileEyebrow("最早可信发布日期")
                                Text("${month.label} · ${month.modelCount} 个模型", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(month.groups.take(3).joinToString(" · ") { it.canonical.model.displayName }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    TextButton(onClick = onOpenJumpPicker) { Text("按年月快速跳转") }
                }
            }
            months.forEach { month ->
                stickyHeader(key = "sticky-${month.key}") {
                    MonthStickyHeader(month)
                }
                items(month.groups, key = { "all-${month.key}-${it.canonical.model.slug}" }) { group ->
                    ChronicleModelRow(
                        group = group,
                        expandedModelSlug = expandedModelSlug,
                        onToggleModel = onToggleModel,
                        onOpenModel = onOpenModel,
                    )
                }
            }
        }
        if (years.isNotEmpty()) {
            Surface(
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 5.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
            ) {
                LazyColumn(
                    modifier = Modifier.height((years.size.coerceAtMost(9) * 27).dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(years, key = { "jump-$it" }) { year ->
                        Text(
                            text = year.toString(),
                            modifier = Modifier.clickable {
                                val month = months.firstOrNull { it.year == year }
                                if (month != null) onJumpToMonth(month)
                            }.padding(horizontal = 7.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthStickyHeader(month: ChronicleMonthBucket) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(month.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "${month.modelCount} 个模型 · ${month.vendorCount} 家厂商",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MonthChooserList(months: List<ChronicleMonthBucket>, onSelect: (Int) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(months, key = { "year-month-${it.key}" }) { month ->
            AppCard(Modifier.fillMaxWidth().clickable { month.month?.let(onSelect) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${month.month}月", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(month.vendorSummary.take(4).joinToString(" · ") { "${it.first} ${it.second}" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${month.modelCount}")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonthModelsList(
    month: ChronicleMonthBucket,
    listState: androidx.compose.foundation.lazy.LazyListState,
    expandedModelSlug: String?,
    collapsedSections: Set<String>,
    onToggleModel: (String) -> Unit,
    onToggleSection: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    ) {
        item(key = "month-summary-${month.key}") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("${month.label} · 同期 ${month.modelCount} 个模型", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(month.vendorGroups.joinToString(" · ") { "${it.first} ${it.second.size}" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        month.vendorGroups.forEach { (vendor, groups) ->
            val sectionKey = "month:$vendor"
            val collapsed = sectionKey in collapsedSections
            stickyHeader(key = "vendor-header-$vendor") {
                VendorGroupHeader(vendor, groups.size, !collapsed) { onToggleSection(sectionKey) }
            }
            if (!collapsed) {
                items(groups, key = { "month-${month.key}-${it.canonical.model.slug}" }) { group ->
                    ChronicleModelRow(group, expandedModelSlug, onToggleModel, onOpenModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VendorOrRegionList(
    groups: List<ChronicleGroup>,
    mode: ChronicleMode,
    sectionCounts: Map<String, Int> = emptyMap(),
    listState: androidx.compose.foundation.lazy.LazyListState,
    expandedModelSlug: String?,
    collapsedSections: Set<String>,
    onToggleModel: (String) -> Unit,
    onToggleSection: (String) -> Unit,
    onOpenModel: (String) -> Unit,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
) {
    val sections = remember(groups, mode) {
        when (mode) {
            ChronicleMode.VENDORS -> groups.groupBy { it.canonical.vendorLabel() }.toSortedMap()
            ChronicleMode.REGIONS -> groups.groupBy { group ->
                when {
                    ModelRegion.DOMESTIC in group.regionSet() -> "国内"
                    ModelRegion.INTERNATIONAL in group.regionSet() -> "国外"
                    else -> "地区未知"
                }
            }.toSortedMap()
            else -> emptyMap()
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
    ) {
        sections.forEach { (section, members) ->
            val collapsed = section in collapsedSections
            stickyHeader(key = "overview-section-$section") {
                VendorGroupHeader(section, sectionCounts[section] ?: members.size, !collapsed) { onToggleSection(section) }
            }
            if (!collapsed) {
                items(members, key = { "overview-$section-${it.canonical.model.slug}" }) { group ->
                    ChronicleModelRow(group, expandedModelSlug, onToggleModel, onOpenModel)
                }
            }
        }
        if (hasMore && onLoadMore != null) item(key = "overview-load-more") {
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                if (loadingMore) CircularProgressIndicator(Modifier.size(26.dp)) else TextButton(onClick = onLoadMore) { Text("加载更多") }
            }
        }
    }
}

@Composable
private fun FamilyEvolutionList(
    groups: List<ChronicleGroup>,
    title: String,
    eyebrow: String,
    total: Int = groups.size,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenModel: (String) -> Unit,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp),
    ) {
        item(key = "evolution-intro") {
            Column(Modifier.padding(bottom = 8.dp)) {
                MobileEyebrow("$eyebrow 演进线")
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("按发布日期排列 · 共 $total 个模型 · 已加载 ${groups.size} 个", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(groups, key = { "evolution-${it.canonical.model.slug}" }) { group ->
            EvolutionNode(group, onOpenModel)
        }
        if (hasMore && onLoadMore != null) item(key = "evolution-load-more") {
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                if (loadingMore) CircularProgressIndicator(Modifier.size(26.dp)) else TextButton(onClick = onLoadMore) { Text("加载更多") }
            }
        }
    }
}

@Composable
private fun EvolutionNode(group: ChronicleGroup, onOpenModel: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(78.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(28.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(Modifier.padding(top = 4.dp).size(10.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {}
            Surface(Modifier.width(2.dp).height(54.dp), color = MaterialTheme.colorScheme.outlineVariant) {}
        }
        Column(
            modifier = Modifier.weight(1f).clickable {
                onOpenModel(group.canonical.model.slug)
            }.padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(group.canonical.model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(group.date?.toString() ?: UNKNOWN_YEAR, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            group.canonical.results.firstNotNullOfOrNull { it.score }?.let { Text("得分 ${formatChronicleNumber(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun VendorGroupHeader(vendor: String, count: Int, expanded: Boolean, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VendorIcon(vendor = vendor, size = 22.dp)
            Text(vendor, modifier = Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Filled.ExpandMore, null, modifier = Modifier.rotate(if (expanded) 180f else 0f))
        }
        HorizontalDivider()
    }
}

@Composable
private fun ChronicleModelRow(
    group: ChronicleGroup,
    expandedModelSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val context = LocalContext.current
    val record = group.canonical
    val vendor = record.vendorLabel()
    val expanded = expandedModelSlug == record.model.slug
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VendorIcon(vendor = vendor, size = 27.dp)
            Column(
                Modifier.weight(1f).clickable(
                    enabled = record.directoryEntry != null || record.model.hasScores || record.model.catalogSource != null,
                    onClick = { onOpenModel(record.model.slug) },
                ).padding(horizontal = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(record.model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(record.date?.toString() ?: UNKNOWN_YEAR, vendor).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val score = record.results.firstNotNullOfOrNull { it.score }
            if (score != null) Text(
                text = formatChronicleNumber(score),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 52.dp),
            )
            IconButton(onClick = { onToggleModel(record.model.slug) }) {
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "收起模型来源" else "展开模型来源",
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            }
        }
        if (expanded) {
            Column(Modifier.padding(start = 36.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                group.members.forEach { member ->
                    val entry = member.directoryEntry
                    if (entry != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.providerName, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "输入 ${entry.input?.let(::formatChronicleNumber) ?: "未知"} · " +
                                    "输出 ${entry.output?.let(::formatChronicleNumber) ?: "未知"} USD / 百万 token",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val source = member.model.sourceUrl
                            if (isSafeBrowserUrl(source)) TextButton(onClick = { openUrl(context, source) }) { Text("打开目录") }
                        }
                    } else {
                        member.results.forEach { result ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(result.board.name, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    listOfNotNull(
                                        result.version?.takeIf(String::isNotBlank),
                                        result.observedAt.take(10).ifBlank { "采集日期未知" },
                                        result.score?.let { "得分 ${formatChronicleNumber(it)}" },
                                        result.rank?.takeIf { it > 0 }?.let { "第 $it 名" },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun EmptyExplorerState(onClear: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("没有符合当前筛选条件的模型", color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClear) { Text("清除筛选") }
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private fun formatChronicleNumber(value: Double): String =
    String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')
