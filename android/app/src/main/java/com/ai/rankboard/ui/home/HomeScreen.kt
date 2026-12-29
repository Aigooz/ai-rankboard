package com.ai.rankboard.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.EntryDto
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.ui.chronicle.ChronicleDirectorySummary
import com.ai.rankboard.data.Periods
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.AppWordmark
import com.ai.rankboard.ui.common.HeaderIconAction
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.RankBadge
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.SectionHeader
import com.ai.rankboard.ui.common.SourceBadge
import com.ai.rankboard.ui.common.SourceCoverageCard
import com.ai.rankboard.ui.common.ScoreBar
import com.ai.rankboard.ui.common.VendorIcon
import com.ai.rankboard.ui.common.openUrl
import com.ai.rankboard.ui.common.scoreColor
import com.ai.rankboard.ui.common.sourceVisual
import java.util.Locale

private val SORT_OPTIONS = listOf(
    "rank" to "按排名",
    "score" to "按得分",
    "updated" to "按抓取时间",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenModel: (String) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenModelHistory: (String) -> Unit,
    defaultTab: String = "overall",
    compactList: Boolean = false,
    showOverview: Boolean = true,
    vm: HomeViewModel = viewModel(
        factory = HomeViewModel.factory(
            LocalContext.current.applicationContext as RankboardApp,
            defaultTab,
        ),
    ),
) {
    val state by vm.state.collectAsState()
    val app = LocalContext.current.applicationContext as RankboardApp
    val snapshot by app.snapshotStore.snapshotFlow.collectAsState()
    var directorySummary by remember(app) { mutableStateOf<ChronicleDirectorySummary?>(null) }
    var directorySummaryLoading by remember(app) { mutableStateOf(true) }
    LaunchedEffect(app, snapshot.revision, snapshot.generatedAt, snapshot.models.size, snapshot.entriesByBoard.values.sumOf { it.size }) {
        directorySummaryLoading = true
        directorySummary = runCatching {
            app.modelDirectoryCatalogStore.syncRankedArchive(snapshot)
        }.getOrNull()?.let { summary ->
            ChronicleDirectorySummary(
                totalEntries = summary.totalEntries,
                mergedModels = summary.mergedModels,
                datedModels = summary.datedModels,
                vendorCount = summary.vendorCount,
                familyCount = summary.familyCount,
                familyModelCount = summary.familyModelCount,
                domesticCount = summary.domesticCount,
                internationalCount = summary.internationalCount,
                unknownRegionCount = summary.unknownRegionCount,
            )
        }
        directorySummaryLoading = false
    }
    var filterSheetOpen by rememberSaveable { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }
    var browseAll by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppWordmark(
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    HeaderIconAction(
                        icon = Icons.Outlined.StarBorder,
                        contentDescription = "打开我的收藏",
                        onClick = onOpenFavorites,
                    )
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { vm.refreshFromUser() },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.loading && state.entries.isEmpty() && state.boardsForTab.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            "正在整理榜单情报",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                return@PullToRefreshBox
            }

            val activeBoard = state.allBoardsForTab.firstOrNull { it.slug == state.selectedBoard }
                ?: state.boardsForTab.firstOrNull { it.slug == state.selectedBoard }
            val hasSearchOrFilters = state.query.isNotBlank() ||
                state.vendorFilter.isNotEmpty() ||
                state.licenseFilter.isNotEmpty() ||
                state.regionFilter != ModelRegion.ALL
            // The leaderboard is the reason people open this app, so always
            // render the ranked list instead of burying it behind an overview.
            val showRankingList = true
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item(key = "discovery-search") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchField(
                            value = state.query,
                            onValueChange = vm::setQuery,
                            placeholder = "搜索模型、厂商",
                            modifier = Modifier.weight(1f),
                        )
                        FilterActionButton(
                            activeCount = state.activeFilterCount(),
                            onClick = { filterSheetOpen = true },
                        )
                    }
                }
                item(key = "dimension-rail") {
                    DimensionRail(
                        selected = state.tab,
                        onSelect = vm::selectTab,
                    )
                }
                item(key = "board-summary") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeBoard?.name.orEmpty().ifBlank { "综合能力" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    activeBoard?.sourceId?.takeIf { it.isNotBlank() }?.let {
                                        append(sourceVisual(it).label)
                                        append(" · ")
                                    }
                                    append("快照 ")
                                    append(
                                        state.snapshotInfo?.generatedAt?.take(10).orEmpty()
                                            .ifBlank { "未获取" }
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { filterSheetOpen = true }) { Text("切换") }
                        TextButton(onClick = { showSources = !showSources }) {
                            Text(if (showSources) "收起" else "详情")
                        }
                    }
                }
                if (state.recentModels.isNotEmpty() && !browseAll && !hasSearchOrFilters) {
                    item(key = "latest-models") {
                        LatestModelsSection(
                            entries = state.recentModels,
                            onOpenModel = onOpenModel,
                        )
                    }
                }
                if (showSources) item(key = "board-spotlight") {
                    BoardSpotlight(
                        state = state,
                        board = activeBoard,
                        onSelectBoard = vm::selectBoard,
                        onSelectPeriod = vm::setPeriod,
                        onSort = vm::setSort,
                        onSwitchBoard = { filterSheetOpen = true },
                    )
                }
                if (showSources) item(key = "source-coverage") {
                    SourceCoverageCard(
                        sources = state.sourceCoverage,
                        activeSourceId = activeBoard?.sourceId,
                    )
                }
                if (showSources) item(key = "board-provenance") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        com.ai.rankboard.ui.common.BoardTrustCard(
                            activeBoard,
                            state.snapshotInfo?.generatedAt,
                        )
                        com.ai.rankboard.ui.common.HleReferenceEntry(activeBoard, state.hleReference)
                    }
                }
                if (state.offline) {
                    item(key = "offline-banner") {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                        ) {
                            Text(
                                "离线数据 · 下拉可刷新",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                if (state.entries.isNotEmpty() && showRankingList) {
                    item(key = "ranking-header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp)
                                .padding(top = 8.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (hasSearchOrFilters) "筛选结果" else "完整榜单",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = loadedProgressLabel(state.entries.size, state.total),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (state.entries.isEmpty() && !state.loading && showRankingList) {
                    item(key = "empty-results") {
                        EmptyDiscovery(
                            message = when {
                                state.offline -> "无网络且无本地缓存，请联网后下拉刷新"
                                state.regionFilter != ModelRegion.ALL ||
                                    state.vendorFilter.isNotEmpty() ||
                                    state.licenseFilter.isNotEmpty() ||
                                    state.query.isNotBlank() -> "没有符合筛选条件的模型"
                                else -> "暂无数据"
                            },
                            hasFilters = state.activeFilterCount() > 0 || state.query.isNotBlank(),
                            onClear = {
                                vm.clearValueFilters()
                                vm.setQuery("")
                            },
                        )
                    }
                }
                if (showRankingList) {
                    items(state.entries, key = { it.slug }) { entry ->
                        ModelRow(
                            entry = entry,
                            scoreMin = state.scoreMin,
                            scoreMax = state.scoreMax,
                            compact = compactList,
                            onClick = { onOpenModel(entry.slug) },
                        )
                    }
                }
                if (state.entries.isNotEmpty() && showRankingList) item(key = "list-footer") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadMoreError != null -> TextButton(onClick = { vm.refresh() }) {
                                Text(
                                    state.loadMoreError.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            state.entries.size < state.total -> Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.width(18.dp), strokeWidth = 2.dp)
                                Text(
                                    "正在加载全部…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            state.entries.isNotEmpty() -> Text(
                                "已显示全部 ${state.total} 个模型",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (filterSheetOpen) {
        ModalBottomSheet(onDismissRequest = { filterSheetOpen = false }) {
                FilterSheet(
                    state = state,
                    sort = state.sort,
                    onSelectSort = vm::setSort,
                    onSelectBoard = vm::selectBoard,
                    onSelectPeriod = vm::setPeriod,
                    onSelectVendor = vm::setVendorFilter,
                    onSelectLicense = vm::setLicenseFilter,
                    onSelectRegion = vm::setRegionFilter,
                    onClear = vm::clearValueFilters,
                )
        }
    }
}

@Composable
private fun DimensionRail(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected) {
        val index = HOME_TABS.indexOfFirst { it.dimension == selected }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    Column {
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 2.dp),
        ) {
            items(HOME_TABS, key = { it.dimension }) { tab ->
                val active = selected == tab.dimension
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer
                    else Color.Transparent,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = active,
                            role = Role.Tab,
                            onClick = { onSelect(tab.dimension) },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 148.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterActionButton(
    activeCount: Int,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
        ),
        modifier = Modifier
            .size(width = 54.dp, height = 56.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = "筛选榜单",
                modifier = Modifier.size(21.dp),
            )
            if (activeCount > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp),
                ) {
                    Text(
                        text = activeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BoardSpotlight(
    state: HomeUiState,
    board: com.ai.rankboard.data.BoardDto?,
    onSelectBoard: (String) -> Unit,
    onSelectPeriod: (String) -> Unit,
    onSort: (String) -> Unit,
    onSwitchBoard: () -> Unit,
) {
    val source = board?.sourceId?.takeIf { it.isNotBlank() } ?: "modelsage"
    val sourceVisual = sourceVisual(source)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(17.dp)
                                .background(sourceVisual.color, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = sourceVisual.shortLabel,
                                color = Color.White,
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                        Text(
                            text = sourceVisual.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "快照 ${state.snapshotInfo?.generatedAt?.take(10).orEmpty().ifBlank { "未获取" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = board?.name ?: "正在选择榜单",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = board?.metric?.name
                            ?: board?.scoreType?.takeIf { it.isNotBlank() }
                            ?: "指标口径以来源说明为准",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = state.total.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                    )
                    Text(
                        text = "个结果",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            QuickChipsRow(
                state = state,
                onPeriod = onSelectPeriod,
                onBoard = onSelectBoard,
                onSort = onSort,
                dark = false,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${state.entries.size}/${state.total} 已加载",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onSwitchBoard),
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "筛选",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDiscovery(
    message: String,
    hasFilters: Boolean,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp).size(22.dp),
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hasFilters) {
                TextButton(onClick = onClear) {
                    Text("清除条件")
                }
            }
        }
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.usageRankingItems(
    board: com.ai.rankboard.data.BoardDto?,
    entries: List<EntryDto>,
    generatedAt: String?,
    onOpenModel: (String) -> Unit,
) {
    val maxTokens = entries.maxOfOrNull { it.score ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
    val source = board?.source
    val upstream = board?.evaluation?.upstreamUpdatedAt
    val sourceUrl = board?.url?.takeIf(String::isNotBlank)
    with(this) {
        item(key = "usage-provenance") {
            val context = LocalContext.current
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SourceBadge(sourceId = "openrouter", selected = true)
                    Column(Modifier.weight(1f)) {
                        Text(
                            "周 token 使用趋势",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "上游 ${upstreamDateLabel(upstream)} · 仅统计聚合网关",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = { sourceUrl?.let { openUrl(context, it) } },
                        enabled = sourceUrl != null,
                    ) {
                        Text("原始榜", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item(key = "usage-trust") {
            com.ai.rankboard.ui.common.BoardTrustCard(board, generatedAt)
        }
        item(key = "usage-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "近期使用榜",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        board?.metric?.name ?: "OpenRouter 周 token 使用量",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${entries.size} 个条目",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (entries.isEmpty()) {
            item(key = "usage-empty") {
                Text(
                    "暂无可用的周 token 使用数据",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        } else {
            items(entries, key = { "usage-${it.slug}" }) { entry ->
                UsageRankRow(
                    entry = entry,
                    maxTokens = maxTokens,
                    onClick = { onOpenModel(entry.slug) },
                )
            }
        }
        item(key = "usage-footer") {
            Text(
                "来源：${source?.name ?: "OpenRouter"} · 指标：万亿 tokens/周",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun UsageRankRow(
    entry: EntryDto,
    maxTokens: Double,
    onClick: () -> Unit,
) {
    val ratio = ((entry.score ?: 0.0) / maxTokens).coerceIn(0.0, 1.0).toFloat()
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                RankBadge(rank = entry.rank, width = 34.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = parseModelStrength(entry.displayName).first,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.vendor?.takeIf(String::isNotBlank) ?: "作者未提供",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = entry.score?.let { String.format(Locale.US, "%.2f", it) } ?: "-",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "万亿 tokens/周",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                            RoundedCornerShape(percent = 50),
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(ratio)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(percent = 50)),
                    )
                }
                Text(
                    text = weeklyChangeLabel(entry.weeklyChange),
                    style = MaterialTheme.typography.labelSmall,
                    color = weeklyChangeColor(entry.weeklyChange),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun upstreamDateLabel(value: String?): String {
    val date = value?.trim()?.takeIf { it.isNotEmpty() } ?: return "未提供"
    val parsed = runCatching { java.time.LocalDate.parse(date.take(10)) }.getOrNull()
        ?: return "$date（日期格式无法解析）"
    val age = java.time.temporal.ChronoUnit.DAYS.between(parsed, java.time.LocalDate.now())
    return when {
        age < 0 -> "$date（日期晚于设备时间）"
        age == 0L -> "$date（今天）"
        else -> "$date（$age 天前）"
    }
}

private fun weeklyChangeLabel(value: String?): String = when {
    value.isNullOrBlank() -> "环比未提供"
    value.equals("new", ignoreCase = true) -> "本周新进"
    else -> "周环比 $value"
}

@Composable
private fun weeklyChangeColor(value: String?): Color = when {
    value.isNullOrBlank() -> MaterialTheme.colorScheme.onSurfaceVariant
    value.equals("new", ignoreCase = true) -> MaterialTheme.colorScheme.primary
    value.startsWith("+") -> MaterialTheme.colorScheme.primary
    value.startsWith("-") -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** 榜单/时间区间与排序的快捷芯片：高频操作不再需要打开筛选弹层。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickChipsRow(
    state: HomeUiState,
    onPeriod: (String) -> Unit,
    onBoard: (String) -> Unit,
    onSort: (String) -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (state.tab in Periods.supported) {
            Text(
                "统计周期",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.periodOptions.forEach { option ->
                    QuickChip(
                        label = "${option.label} · ${option.count}",
                        selected = state.period == option.id,
                        onClick = { onPeriod(option.id) },
                        dark = dark,
                        compact = true,
                    )
                }
            }
        } else {
            Text(
                "切换榜单",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.boardsForTab.forEach { board ->
                    QuickChip(
                        label = board.name,
                        selected = state.selectedBoard == board.slug,
                        onClick = { onBoard(board.slug) },
                        dark = dark,
                        compact = true,
                    )
                }
            }
        }
        Text(
            "排序",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SORT_OPTIONS.forEach { (key, label) ->
                QuickChip(
                    label = when (key) {
                        "rank" -> "排名"
                        "score" -> "得分"
                        "updated" -> "抓取时间"
                        else -> label
                    },
                    selected = state.sort == key,
                    onClick = { onSort(key) },
                    dark = dark,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QuickChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    dark: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = when {
            dark && selected -> MaterialTheme.colorScheme.secondary
            dark -> MaterialTheme.colorScheme.primaryContainer
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f),
        ),
        modifier = modifier
            .heightIn(min = if (compact) 38.dp else 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = if (compact) 38.dp else 48.dp)
                .padding(horizontal = if (compact) 8.dp else 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = if (compact) MaterialTheme.typography.labelSmall
                else MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    dark && selected -> MaterialTheme.colorScheme.onSecondary
                    dark -> MaterialTheme.colorScheme.onPrimaryContainer
                    selected -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = if (compact) 3 else 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 260.dp),
            )
        }
    }
}

@Composable
private fun LatestModelsSection(
    entries: List<EntryDto>,
    onOpenModel: (String) -> Unit,
) {
    val visible = entries.take(10)
    val scoreMin = visible.mapNotNull { it.score }.minOrNull()
    val scoreMax = visible.mapNotNull { it.score }.maxOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "最新模型",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = "近 30 天 · ${visible.size} 个",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 2.dp),
        ) {
            items(visible, key = { "recent-${it.slug}" }) { entry ->
                LatestModelCard(
                    entry = entry,
                    scoreMin = scoreMin,
                    scoreMax = scoreMax,
                    onClick = { onOpenModel(entry.slug) },
                )
            }
        }
    }
}

@Composable
private fun LatestModelCard(
    entry: EntryDto,
    scoreMin: Double?,
    scoreMax: Double?,
    onClick: () -> Unit,
) {
    val (modelName, strength) = parseModelStrength(stripVendorPrefix(entry.displayName, entry.vendor))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
        modifier = Modifier
            .width(212.dp)
            .height(90.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                VendorIcon(vendor = entry.vendor, size = 24.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = modelName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            entry.vendor,
                            strength,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = releaseDateLabel(entry.releaseDate),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = entry.score?.let { String.format(Locale.US, "%.1f", it) } ?: "暂无评分",
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor(entry.score, scoreMin, scoreMax),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ModelOverviewPanel(
    state: HomeUiState,
    directorySummary: ChronicleDirectorySummary?,
    directorySummaryLoading: Boolean,
    onOpenModelHistory: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MobileEyebrow("模型目录")
                Text("模型总览", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            }
            Text(
                text = directorySummary?.let {
                    "${String.format(Locale.ROOT, "%,d", it.totalEntries)} 条记录 · " +
                        "${String.format(Locale.ROOT, "%,d", it.mergedModels)} 个归并模型"
                } ?: if (directorySummaryLoading) "正在统计目录…" else "目录数据暂不可用",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ModelOverviewEntry(
                title = "时间线",
                subtitle = directorySummary?.let { "${String.format(Locale.ROOT, "%,d", it.datedModels)} 条有日期" } ?: "正在统计…",
                icon = Icons.Filled.History,
                onClick = { onOpenModelHistory("timeline") },
                modifier = Modifier.weight(1f),
            )
            ModelOverviewEntry(
                title = "厂商 / 系列",
                subtitle = directorySummary?.let {
                    "${it.vendorCount} 家厂商\n${it.familyCount} 个系列"
                } ?: "正在统计…",
                icon = Icons.Filled.Business,
                onClick = { onOpenModelHistory("vendors") },
                modifier = Modifier.weight(1f),
            )
            ModelOverviewEntry(
                title = "国内 / 国外",
                subtitle = directorySummary?.let {
                    "国内 ${String.format(Locale.ROOT, "%,d", it.domesticCount)}\n" +
                        "国外 ${String.format(Locale.ROOT, "%,d", it.internationalCount)}"
                } ?: "正在统计…",
                icon = Icons.Filled.Public,
                onClick = { onOpenModelHistory("regions") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModelOverviewEntry(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FilterSummaryBar(
    activeCount: Int,
    snapshotDate: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = if (activeCount == 0) "更多筛选" else "已筛选 $activeCount 项",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
            if (snapshotDate.isNotBlank()) {
                Text(
                    text = "快照 $snapshotDate",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    state: HomeUiState,
    sort: String,
    onSelectSort: (String) -> Unit,
    onSelectBoard: (String) -> Unit,
    onSelectPeriod: (String) -> Unit,
    onSelectVendor: (String) -> Unit,
    onSelectLicense: (String) -> Unit,
    onSelectRegion: (ModelRegion) -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val activeCount = state.activeFilterCount()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "筛选",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (activeCount > 0) {
                    Text(
                        text = "已选 $activeCount 项",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TextButton(onClick = onClear) {
                Text("清除筛选")
            }
        }
        FilterSection("排序") {
            SORT_OPTIONS.forEach { (key, label) ->
                RankFilterChip(
                    selected = sort == key,
                    onClick = { onSelectSort(key) },
                    label = label,
                )
            }
        }
        if (state.tab in Periods.supported) {
            FilterSection("时间区间") {
                state.periodOptions.forEach { option ->
                    RankFilterChip(
                        selected = state.period == option.id,
                        onClick = { onSelectPeriod(option.id) },
                        label = "${option.label} · ${option.count}",
                    )
                }
            }
        } else {
            FilterSection("榜单") {
                state.boardsForTab.forEach { board ->
                    RankFilterChip(
                        selected = state.selectedBoard == board.slug,
                        onClick = { onSelectBoard(board.slug) },
                        label = board.name,
                    )
                }
            }
        }
        FilterSection("模型归属") {
            ModelRegion.entries.forEach { region ->
                RankFilterChip(
                    selected = state.regionFilter == region,
                    onClick = { onSelectRegion(region) },
                    label = region.label,
                )
            }
        }
        if (state.vendorOptions.isNotEmpty()) {
            FilterSection("厂商", selectedCount = state.vendorFilter.size) {
                RankFilterChip(
                    selected = state.vendorFilter.isEmpty(),
                    onClick = { state.vendorFilter.forEach(onSelectVendor) },
                    label = "全部",
                )
                state.vendorOptions.forEach { vendor ->
                    RankFilterChip(
                        selected = vendor in state.vendorFilter,
                        onClick = { onSelectVendor(vendor) },
                        label = vendor,
                    )
                }
            }
        }
        FilterSection("许可", selectedCount = state.licenseFilter.size) {
            RankFilterChip(
                selected = state.licenseFilter.isEmpty(),
                onClick = { state.licenseFilter.forEach(onSelectLicense) },
                label = "全部",
            )
            RankFilterChip(
                selected = "open" in state.licenseFilter,
                onClick = { onSelectLicense("open") },
                label = "开源",
            )
            RankFilterChip(
                selected = "proprietary" in state.licenseFilter,
                onClick = { onSelectLicense("proprietary") },
                label = "商业",
            )
        }
    }
}

@Composable
private fun RankFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 3,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 260.dp),
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(
    title: String,
    selectedCount: Int = 0,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (selectedCount > 0) "$title · 已选 $selectedCount" else title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selectedCount > 0) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selectedCount > 0) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

private fun HomeUiState.activeFilterCount(): Int =
    listOfNotNull(sourceFilter).size + vendorFilter.size + licenseFilter.size +
        if (regionFilter == ModelRegion.ALL) 0 else 1

@Composable
private fun ModelRow(
    entry: EntryDto,
    scoreMin: Double?,
    scoreMax: Double?,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    val isTop = entry.rank in 1..3
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isTop) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
                    else Color.Transparent
                )
                .clickable(onClick = onClick)
                .padding(
                    horizontal = if (compact) 8.dp else 10.dp,
                    vertical = if (compact) 8.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RankBadge(
                rank = entry.rank,
                width = if (compact) 30.dp else 34.dp,
            )
            VendorIcon(vendor = entry.vendor, size = if (compact) 24.dp else 28.dp)
            val (modelName, strength) = parseModelStrength(stripVendorPrefix(entry.displayName, entry.vendor))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = modelName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        entry.vendor,
                        strength,
                        entry.paramsB?.let { "${formatParams(it)}B" },
                        releaseDateLabel(entry.releaseDate).takeIf { it != "发布日期待核实" },
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = entry.score?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                    style = if (compact) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = scoreColor(entry.score, scoreMin, scoreMax),
                    maxLines = 1,
                )
                ScoreBar(
                    score = entry.score,
                    minScore = scoreMin,
                    maxScore = scoreMax,
                    height = 3.dp,
                    modifier = Modifier.width(54.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }
}

private fun formatParams(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

private fun parseModelStrength(displayName: String): Pair<String, String?> {
    val match = Regex("\\s*\\((xhigh|high|medium|low|max|non-reasoning|reasoning)( with fallback)?\\)$")
        .find(displayName) ?: return displayName to null
    val strength = match.groupValues[1].replaceFirstChar { it.uppercase() } +
        if (match.groupValues[2].isNotBlank()) " FB" else ""
    return displayName.removeRange(match.range) to strength
}
