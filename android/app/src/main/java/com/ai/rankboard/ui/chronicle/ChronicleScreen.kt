package com.ai.rankboard.ui.chronicle

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.ModelDirectory
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.SoftTag
import com.ai.rankboard.ui.common.isSafeBrowserUrl
import com.ai.rankboard.ui.common.openUrl
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private const val ALL_SOURCES = "全部来源"
private const val RANKED_SOURCES = "榜单档案"
private const val API_DIRECTORY = "API 目录"

@Composable
fun ChronicleScreen(onOpenModel: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as RankboardApp
    val snapshot by app.snapshotStore.snapshotFlow.collectAsState()
    var directory by remember(app) { mutableStateOf<ModelDirectory?>(null) }
    LaunchedEffect(app) {
        directory = withContext(Dispatchers.IO) {
            runCatching {
                app.assets.open("chronicle-models-dev.json").bufferedReader().use {
                    Gson().fromJson(it, ModelDirectory::class.java)
                }
            }.getOrNull()
        }
    }

    var records by remember { mutableStateOf<List<ChronicleRecord>?>(null) }
    LaunchedEffect(snapshot, directory) {
        records = withContext(Dispatchers.Default) {
            buildChronicle(snapshot, directory)
        }
    }

    var query by rememberSaveable { mutableStateOf("") }
    var sourceScope by rememberSaveable { mutableStateOf(ALL_SOURCES) }
    var selectedFamily by rememberSaveable { mutableStateOf<ModelFamily?>(null) }
    var selectedRegion by rememberSaveable { mutableStateOf(ModelRegion.ALL) }
    var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedMonth by rememberSaveable { mutableStateOf<Int?>(null) }
    var expandedSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var showSources by rememberSaveable { mutableStateOf(false) }

    val groups = remember(records) { groupChronicle(records.orEmpty()) }
    val scopedGroups = remember(groups, sourceScope) {
        groups.filter { group ->
            when (sourceScope) {
                RANKED_SOURCES -> group.members.any { it.directoryEntry == null }
                API_DIRECTORY -> group.members.any { it.directoryEntry != null }
                else -> true
            }
        }
    }
    val filteredGroups = remember(scopedGroups, query, selectedFamily, selectedRegion) {
        val terms = chronicleSearchTerms(query)
        scopedGroups.filter { group ->
            group.matches(terms) &&
                group.matchesFamily(selectedFamily) &&
                group.matchesRegion(selectedRegion)
        }
    }
    val months = remember(filteredGroups) { groupChronicleByMonth(filteredGroups) }
    val years = remember(months) { months.mapNotNull { it.year }.distinct().sortedDescending() }
    val yearBuckets = remember(months) { chronicleYearBuckets(months) }
    val selectedMonthBucket = remember(months, selectedYear, selectedMonth) {
        if (selectedYear == null || selectedMonth == null) {
            null
        } else {
            months.firstOrNull { it.year == selectedYear && it.month == selectedMonth }
        }
    }
    val selectedYearMonths = remember(months, selectedYear) {
        if (selectedYear == null) emptyList() else months.filter { it.year == selectedYear }
    }
    val earliestMonth = remember(months) { months.lastOrNull { it.year != null } }
    val unknownMonth = remember(months) { months.firstOrNull { it.year == null } }
    val globalFamilyCounts = remember(scopedGroups) {
        scopedGroups.asSequence()
            .flatMap { it.familySet() }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedWith(compareByDescending<Pair<ModelFamily, Int>> { it.second }.thenBy { it.first.label })
    }

    LaunchedEffect(selectedFamily, selectedRegion, query, sourceScope, years) {
        if (selectedYear != null && selectedYear !in years) {
            selectedYear = null
            selectedMonth = null
        }
    }
    LaunchedEffect(selectedYear, selectedYearMonths) {
        if (selectedMonth != null && selectedYearMonths.none { it.month == selectedMonth }) {
            selectedMonth = null
        }
    }

    val scroll = rememberLazyListState()
    LaunchedEffect(query, selectedFamily, selectedRegion, sourceScope, selectedYear, selectedMonth) {
        scroll.scrollToItem(0)
    }

    Scaffold(
        topBar = {
            MobilePageHeader(
                eyebrow = "MODEL HISTORY",
                title = "模型总览",
                compact = true,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索模型、厂商或系列",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
            ) {
                item(key = "family-all") {
                    ChronicleFilterChip(
                        label = "全部家族",
                        selected = selectedFamily == null,
                        onClick = { selectedFamily = null },
                    )
                }
                items(ModelFamily.entries, key = { "family-${it.name}" }) { family ->
                    val count = globalFamilyCounts.firstOrNull { it.first == family }?.second ?: 0
                    ChronicleFilterChip(
                        label = if (count > 0) "${family.label} $count" else family.label,
                        selected = selectedFamily == family,
                        enabled = count > 0,
                        onClick = {
                            selectedFamily = if (selectedFamily == family) null else family
                        },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ModelRegion.entries.forEach { region ->
                    ChronicleFilterChip(
                        label = region.label,
                        selected = selectedRegion == region,
                        onClick = { selectedRegion = region },
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    ChronicleMenu(
                        label = sourceScope,
                        options = listOf(ALL_SOURCES, RANKED_SOURCES, API_DIRECTORY),
                        onSelect = { sourceScope = it },
                    )
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
            ) {
                item(key = "year-all") {
                    ChronicleFilterChip(
                        label = "全部年份",
                        selected = selectedYear == null,
                        onClick = {
                            selectedYear = null
                            selectedMonth = null
                        },
                    )
                }
                items(years, key = { "year-$it" }) { year ->
                    ChronicleFilterChip(
                        label = year.toString(),
                        selected = selectedYear == year,
                        onClick = {
                            selectedYear = if (selectedYear == year) null else year
                            selectedMonth = null
                        },
                    )
                }
            }
            if (selectedYear != null) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    item(key = "month-all") {
                        ChronicleFilterChip(
                            label = "全部月份",
                            selected = selectedMonth == null,
                            onClick = { selectedMonth = null },
                        )
                    }
                    items(12, key = { "month-${it + 1}" }) { index ->
                        val month = index + 1
                        val count = selectedYearMonths.firstOrNull { it.month == month }?.modelCount ?: 0
                        ChronicleFilterChip(
                            label = if (count > 0) "${month}月 $count" else "${month}月",
                            selected = selectedMonth == month,
                            enabled = count > 0,
                            onClick = {
                                selectedMonth = if (selectedMonth == month) null else month
                            },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${filteredGroups.size} 个模型",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showSources = !showSources }) {
                    Text(if (showSources) "收起数据说明" else "数据说明")
                }
            }
            if (showSources) {
                Text(
                    text = "榜单 ${snapshot.generatedAt.take(10).ifBlank { "日期未知" }} · " +
                        "Models.dev ${directory?.observedAt?.take(10) ?: "暂无目录"} · " +
                        "同期按发布日期归入月份",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            when {
                records == null -> {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
                }
                filteredGroups.isEmpty() -> {
                    Text(
                        "没有符合当前时间和筛选条件的模型",
                        modifier = Modifier.padding(20.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    LazyColumn(
                        state = scroll,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            selectedMonthBucket != null -> {
                                item(key = "selected-month") {
                                    SelectedMonthHeader(selectedMonthBucket)
                                }
                                items(
                                    selectedMonthBucket.groups,
                                    key = { "model-${it.canonical.model.slug}" },
                                ) { group ->
                                    TimelineModelRow(
                                        group = group,
                                        expanded = expandedSlug == group.canonical.model.slug,
                                        onToggle = {
                                            expandedSlug = if (expandedSlug == group.canonical.model.slug) {
                                                null
                                            } else {
                                                group.canonical.model.slug
                                            }
                                        },
                                        onOpenModel = onOpenModel,
                                    )
                                }
                            }
                            selectedYear != null -> {
                                item(key = "selected-year") {
                                    Text(
                                        text = "${selectedYear}年 · ${selectedYearMonths.sumOf { it.modelCount }} 个模型",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                    )
                                }
                                items(selectedYearMonths, key = { "month-${it.key}" }) { month ->
                                    MonthSummaryCard(
                                        month = month,
                                        onClick = { selectedMonth = month.month },
                                    )
                                }
                            }
                            else -> {
                                earliestMonth?.let { month ->
                                    item(key = "origin") {
                                        OriginCard(
                                            month = month,
                                            onClick = {
                                                selectedYear = month.year
                                                selectedMonth = month.month
                                            },
                                        )
                                    }
                                }
                                items(yearBuckets, key = { "year-${it.year}" }) { year ->
                                    YearSummaryCard(
                                        year = year,
                                        onClick = {
                                            selectedYear = year.year
                                            selectedMonth = null
                                        },
                                    )
                                }
                                unknownMonth?.let { month ->
                                    item(key = "unknown-dates") {
                                        AppCard(Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    "发布日期待核实",
                                                    modifier = Modifier.weight(1f),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text("${month.modelCount} 个模型")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronicleFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun ChronicleMenu(
    label: String,
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Filled.ExpandMore, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun OriginCard(month: ChronicleMonthBucket, onClick: () -> Unit) {
    AppCard(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            MobileEyebrow("最早记录")
            Text(
                text = "${month.label} · 同期 ${month.modelCount} 个模型",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
            )
            SummaryTags(month)
            Text(
                text = "代表模型 ${month.groups.take(4).joinToString(" · ") { it.canonical.model.displayName }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun YearSummaryCard(year: ChronicleYearBucket, onClick: () -> Unit) {
    AppCard(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${year.year}年",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${year.modelCount} 个模型 · ${year.months.size} 个月",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FamilyTagRow(year.familyCounts.take(5))
            Text(
                text = year.months.firstOrNull()?.groups.orEmpty()
                    .take(3)
                    .joinToString(" · ") { it.canonical.model.displayName },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MonthSummaryCard(month: ChronicleMonthBucket, onClick: () -> Unit) {
    AppCard(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${month.month}月",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${month.modelCount} 个模型",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            SummaryTags(month)
            Text(
                text = month.groups.take(3).joinToString(" · ") { it.canonical.model.displayName },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SummaryTags(month: ChronicleMonthBucket) {
    val regionCounts = month.regionCounts.associate { it.first.label to it.second }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${month.familyCounts.size} 个家族",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        regionCounts[ModelRegion.DOMESTIC.label]?.let {
            SoftTag(text = "国内 $it", selected = true)
        }
        regionCounts[ModelRegion.INTERNATIONAL.label]?.let {
            SoftTag(text = "国外 $it", selected = true)
        }
    }
}

@Composable
private fun FamilyTagRow(counts: List<Pair<ModelFamily, Int>>) {
    if (counts.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(counts, key = { "summary-family-${it.first.name}" }) { (family, count) ->
            SoftTag(text = "${family.label} $count", selected = true)
        }
    }
}

@Composable
private fun SelectedMonthHeader(month: ChronicleMonthBucket) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "${month.label} · 同期 ${month.modelCount} 个模型",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
        )
        SummaryTags(month)
        HorizontalDivider()
    }
}

@Composable
private fun TimelineModelRow(
    group: ChronicleGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val context = LocalContext.current
    val record = group.canonical
    val family = group.familySet().firstOrNull()
    val region = group.regionSet().firstOrNull()
    val source = record.model.releaseDateSourceUrl ?: record.model.sourceUrl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = if (expanded) "收起记录" else "展开记录",
                onClick = onToggle,
            )
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = record.model.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        record.date?.toString() ?: UNKNOWN_YEAR,
                        record.model.vendor,
                        if (group.providerCount > 1) "${group.providerCount} 个平台" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    family?.let { SoftTag(text = it.label, selected = true) }
                    region?.let { SoftTag(text = it.label) }
                }
            }
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.rotate(if (expanded) 180f else 0f),
            )
        }
        if (expanded) {
            group.members.forEach { member ->
                val directoryEntry = member.directoryEntry
                if (directoryEntry != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                directoryEntry.providerName,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                "USD / 百万 token",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "输入 ${directoryEntry.input?.let(::formatValue) ?: "未知"} · " +
                                "输出 ${directoryEntry.output?.let(::formatValue) ?: "未知"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    member.results.forEach { result ->
                        Column(
                            modifier = Modifier.padding(top = 4.dp, bottom = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(result.board.name, style = MaterialTheme.typography.labelLarge)
                            Text(
                                listOfNotNull(
                                    result.board.source?.name ?: result.board.sourceId.takeIf { it.isNotBlank() },
                                    result.version?.takeIf { it.isNotBlank() },
                                    result.observedAt.take(10).ifBlank { "采集日期未知" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val score = result.score?.let {
                                "得分 ${formatValue(it)} ${result.board.metric?.unit.orEmpty()}".trimEnd()
                            } ?: "暂无分数"
                            Text(
                                listOfNotNull(
                                    score,
                                    result.rank?.takeIf { it > 0 }?.let { "第 $it 名" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (result.priceIn != null || result.priceOut != null) {
                                Text(
                                    "每百万 token · ${result.currency.orEmpty()} · " +
                                        "输入 ${result.priceIn?.let(::formatValue) ?: "未知"} / " +
                                        "输出 ${result.priceOut?.let(::formatValue) ?: "未知"}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isSafeBrowserUrl(source)) {
                    TextButton(onClick = { openUrl(context, source) }) {
                        Text(
                            when {
                                record.directoryEntry != null -> "Models.dev 目录"
                                source == record.model.releaseDateSourceUrl -> "发布日期出处"
                                else -> "模型来源"
                            },
                        )
                    }
                }
                if (record.directoryEntry == null &&
                    (record.model.hasScores || record.hasPrice || record.model.catalogSource != null)
                ) {
                    TextButton(onClick = { onOpenModel(record.model.slug) }) {
                        Text("模型详情")
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 7.dp))
    }
}

private fun formatValue(value: Double): String =
    String.format(Locale.ROOT, "%.8f", value).trimEnd('0').trimEnd('.')
