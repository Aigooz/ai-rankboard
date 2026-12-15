package com.ai.rankboard.ui.chronicle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.isSafeBrowserUrl
import com.ai.rankboard.ui.common.openUrl
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Year
import java.util.Locale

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
        val currentSnapshot = snapshot
        val currentDirectory = directory
        records = withContext(Dispatchers.Default) { buildChronicle(currentSnapshot, currentDirectory) }
    }
    val groups = remember(records) { groupChronicle(records.orEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }
    var period by rememberSaveable { mutableStateOf(ALL_YEARS) }
    var scope by rememberSaveable { mutableStateOf("全部来源") }
    var expandedSlug by rememberSaveable { mutableStateOf<String?>(null) }
    val catalog = remember(groups, scope) {
        groups.filter { group ->
            when (scope) {
                "榜单档案" -> group.members.any { it.directoryEntry == null }
                "API 目录" -> group.members.any { it.directoryEntry != null }
                else -> true
            }
        }
    }
    val visible = remember(catalog, query, period) {
        val terms = chronicleSearchTerms(query)
        catalog.filter { group ->
            val year = group.date?.year
            val matchesPeriod = when (period) {
                ALL_YEARS -> year == null || year >= 2024
                "2024前" -> year?.let { it < 2024 } == true
                else -> year?.toString() == period
            }
            matchesPeriod && group.matches(terms)
        }
    }
    var showSources by rememberSaveable { mutableStateOf(false) }
    val years = remember(catalog) {
        val lastYear = maxOf(Year.now().value, catalog.maxOfOrNull { it.date?.year ?: 0 } ?: 0)
        listOf(ALL_YEARS) + (lastYear downTo 2024).map(Int::toString) + UNKNOWN_YEAR + "2024前"
    }
    val scroll = rememberLazyListState()
    LaunchedEffect(query, period, scope) { scroll.scrollToItem(0) }

    Scaffold(topBar = { MobilePageHeader(eyebrow = "", title = "AI 纪年", compact = true) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("搜索模型或厂商") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ChronicleMenu(if (period == ALL_YEARS) "全部年份" else period, years) { period = it }
                ChronicleMenu(scope, listOf("全部来源", "榜单档案", "API 目录")) { scope = it }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (records != null) Text("${visible.size} 个模型", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { showSources = !showSources }) { Text(if (showSources) "收起资料" else "数据说明") }
            }
            if (showSources) Text(
                "榜单 ${snapshot.generatedAt.take(10).ifBlank { "日期未知" }} · Models.dev ${directory?.observedAt?.take(10) ?: "暂无目录"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp),
            )
            when {
                records == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(16.dp))
                visible.isEmpty() -> Text("没有符合条件的记录", Modifier.padding(16.dp))
                else -> LazyColumn(state = scroll, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    items(visible.size, key = { visible[it].canonical.model.slug }) { index ->
                        val group = visible[index]
                        val month = group.date?.toString()?.take(7) ?: UNKNOWN_YEAR
                        val previous = visible.getOrNull(index - 1)
                        val previousMonth = previous?.let { it.date?.toString()?.take(7) ?: UNKNOWN_YEAR }
                        if (month != previousMonth) {
                            Text(
                                month, color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            )
                        }
                        ChronicleRow(group, expandedSlug == group.canonical.model.slug,
                            onToggle = { expandedSlug = if (expandedSlug == group.canonical.model.slug) null else group.canonical.model.slug },
                            onOpenModel = onOpenModel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronicleMenu(label: String, options: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(label)
            Icon(Icons.Filled.ExpandMore, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@Composable
private fun ChronicleRow(group: ChronicleGroup, expanded: Boolean, onToggle: () -> Unit, onOpenModel: (String) -> Unit) {
    val context = LocalContext.current
    val record = group.canonical
    val source = record.model.releaseDateSourceUrl ?: record.model.sourceUrl
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "收起记录" else "展开记录", onClick = onToggle)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(record.model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(
                    record.date?.toString() ?: UNKNOWN_YEAR,
                    if (group.providerCount > 1) "${group.providerCount} 个平台" else record.model.vendor,
                )
                    .ifEmpty { listOf(UNKNOWN_YEAR) }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Icon(Icons.Filled.ExpandMore, null, Modifier.rotate(if (expanded) 180f else 0f))
    }
    if (expanded) {
        group.members.forEach { member ->
            val directory = member.directoryEntry
            if (directory != null) {
                Column(Modifier.fillMaxWidth().padding(top = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(directory.providerName, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("USD / 百万 token", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("输入 ${directory.input?.let(::formatValue) ?: "未知"} · 输出 ${directory.output?.let(::formatValue) ?: "未知"}",
                        style = MaterialTheme.typography.bodySmall)
                    Text(directory.id, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                member.results.forEach { result ->
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(result.board.name, style = MaterialTheme.typography.labelLarge)
                        Text(
                            listOfNotNull(result.board.source?.name ?: result.board.sourceId.takeIf { it.isNotBlank() },
                                result.version?.takeIf { it.isNotBlank() },
                                result.observedAt.take(10).ifBlank { "采集日期未知" }).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val score = result.score?.let {
                            "得分 ${formatValue(it)} ${result.board.metric?.unit.orEmpty()}".trimEnd()
                        } ?: "暂无分数"
                        Text(listOfNotNull(score, result.rank?.takeIf { it > 0 }?.let { "第 $it 名" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                        if (result.priceIn != null || result.priceOut != null) {
                            Text("每百万 token · ${result.currency.orEmpty()} · 输入 ${result.priceIn?.let(::formatValue) ?: "未知"} / 输出 ${result.priceOut?.let(::formatValue) ?: "未知"}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (group.members.none { it.directoryEntry == null } && group.members.all { it.results.isEmpty() }) {
            Text("暂无成绩或报价", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isSafeBrowserUrl(source)) TextButton(onClick = { openUrl(context, source) }) {
                Text(when {
                    record.directoryEntry != null -> "Models.dev 目录"
                    source == record.model.releaseDateSourceUrl -> "发布日期出处"
                    else -> "模型来源"
                })
            }
            if (record.directoryEntry == null && (record.model.hasScores || record.hasPrice || record.model.catalogSource != null)) {
                TextButton(onClick = { onOpenModel(record.model.slug) }) { Text("模型详情") }
            }
        }
    }
    HorizontalDivider()
}

private fun formatValue(value: Double): String = String.format(Locale.ROOT, "%.8f", value).trimEnd('0').trimEnd('.')
