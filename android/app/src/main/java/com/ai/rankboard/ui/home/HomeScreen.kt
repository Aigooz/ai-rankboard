package com.ai.rankboard.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.automirrored.filled.CompareArrows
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
import com.ai.rankboard.data.Periods
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.AppWordmark
import com.ai.rankboard.ui.common.HeaderIconAction
import com.ai.rankboard.ui.common.MetricTile
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.MobileStatPill
import com.ai.rankboard.ui.common.RankBadge
import com.ai.rankboard.ui.common.ScoreBar
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.SectionHeader
import com.ai.rankboard.ui.common.SourceBadge
import com.ai.rankboard.ui.common.SourceCoverageCard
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
    onOpenCompare: () -> Unit,
    onOpenFavorites: () -> Unit,
    compareSelection: List<String> = emptyList(),
    onToggleCompare: (String) -> Unit = {},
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
    var filterSheetOpen by rememberSaveable { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }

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
        bottomBar = {
            if (compareSelection.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    TextButton(onClick = onOpenCompare, modifier = Modifier.fillMaxWidth()) {
                        Text("已选 ${compareSelection.size} 个 · 查看对比")
                    }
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
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = activeBoard?.name.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { filterSheetOpen = true }) { Text("切换榜单") }
                        TextButton(onClick = { showSources = !showSources }) {
                            Text(if (showSources) "收起详情" else "榜单详情")
                        }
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
                if (state.entries.isNotEmpty() && showOverview && showSources) {
                    item(key = "leaderboard-overview") {
                        LeaderboardOverview(
                            state = state,
                            onOpenModel = onOpenModel,
                            scoreMin = state.scoreMin,
                            scoreMax = state.scoreMax,
                        )
                    }
                }
                if (state.entries.isNotEmpty()) {
                    item(key = "ranking-header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "完整榜单",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                            Text(
                                text = "${state.total} 个模型",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (state.entries.isEmpty() && !state.loading) {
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
                items(state.entries, key = { it.slug }) { entry ->
                    ModelRow(
                        entry = entry,
                        scoreMin = state.scoreMin,
                        scoreMax = state.scoreMax,
                        compact = compactList,
                        onClick = { onOpenModel(entry.slug) },
                        inCompare = entry.slug in compareSelection,
                        onToggleCompare = { onToggleCompare(entry.slug) },
                    )
                }
                item(key = "list-footer") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadingMore -> CircularProgressIndicator(Modifier.width(28.dp))
                            state.loadMoreError != null -> TextButton(onClick = vm::loadMore) {
                                Text(
                                    state.loadMoreError.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            state.entries.size < state.total -> {
                                LaunchedEffect(
                                    state.entries.size,
                                    state.selectedBoard,
                                    state.query,
                                    state.sort,
                                    state.regionFilter,
                                    state.vendorFilter,
                                    state.licenseFilter,
                                    state.total,
                                ) {
                                    vm.loadMore()
                                }
                            }
                            state.entries.isNotEmpty() -> Text(
                                "已加载全部 ${state.total} 个模型",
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
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f),
                    ),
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
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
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
private fun LeaderboardOverview(
    state: HomeUiState,
    onOpenModel: (String) -> Unit,
    scoreMin: Double?,
    scoreMax: Double?,
) {
    val topModels = state.entries.take(3)
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(
                title = "TOP 3",
                trailing = {
                    Text(
                        text = if (state.offline) "离线快照" else "当前榜单前三",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.offline) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            if (topModels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    topModels.forEach { entry ->
                        TopModelCard(
                            entry = entry,
                            onClick = { onOpenModel(entry.slug) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            scoreMin = scoreMin,
                            scoreMax = scoreMax,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentModelChip(entry: EntryDto, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 9.dp),
        ) {
            VendorIcon(vendor = entry.vendor, size = 20.dp)
            Column {
                Text(
                    text = parseModelStrength(entry.displayName).first,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 132.dp),
                )
                Text(
                    text = listOfNotNull(
                        releaseDateLabel(entry.releaseDate),
                        entry.score?.let { String.format(Locale.US, "%.1f", it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopModelCard(
    entry: EntryDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    scoreMin: Double?,
    scoreMax: Double?,
) {
    val display = parseModelStrength(entry.displayName)
    val accent = when (entry.rank) {
        1 -> Color(0xFFB7791F)
        2 -> Color(0xFF62758A)
        3 -> Color(0xFF9A6546)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val isFirst = entry.rank == 1
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isFirst) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isFirst) MaterialTheme.colorScheme.secondary.copy(alpha = 0.34f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
        ),
        modifier = modifier
            .fillMaxHeight()
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = overviewRankLabel(entry.rank),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            VendorIcon(vendor = entry.vendor, size = 26.dp)
            Text(
                text = display.first,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            display.second?.let { strength ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                ) {
                    Text(
                        strength,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = releaseDateLabel(entry.releaseDate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
            Text(
                text = entry.score?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                color = scoreColor(entry.score, scoreMin, scoreMax),
            )
            ScoreBar(
                score = entry.score,
                minScore = scoreMin,
                maxScore = scoreMax,
                modifier = Modifier.fillMaxWidth(),
                height = 4.dp,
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
    inCompare: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(
                    horizontal = if (compact) 10.dp else 12.dp,
                    vertical = if (compact) 8.dp else 11.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            RankBadge(
                rank = entry.rank,
                width = if (compact) 30.dp else 34.dp,
            )
            VendorIcon(vendor = entry.vendor, size = if (compact) 23.dp else 26.dp)
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = parseModelStrength(entry.displayName).first,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    parseModelStrength(entry.displayName).second?.let { strength ->
                        Spacer(Modifier.width(5.dp))
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        ) {
                            Text(
                                text = strength,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = listOfNotNull(
                            entry.vendor,
                            entry.paramsB?.let { "${formatParams(it)}B" },
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = releaseDateLabel(entry.releaseDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = entry.score?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
                    style = if (compact) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontFamily = FontFamily.Monospace,
                    color = scoreColor(entry.score, scoreMin, scoreMax),
                )
            }
            if (onToggleCompare != null) HeaderIconAction(
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                contentDescription = if (inCompare) "移出对比 ${entry.displayName}" else "加入对比 ${entry.displayName}",
                onClick = onToggleCompare,
                containerColor = if (inCompare) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
