package com.ai.rankboard.ui.trend

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.NewsArticleDto
import com.ai.rankboard.data.PriceDistributionRow
import com.ai.rankboard.data.UsageEntryDto
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.HeaderIconAction
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.RankboardSegmentedTab
import com.ai.rankboard.ui.common.VendorIcon
import com.ai.rankboard.ui.compare.parseModelStrength
import com.ai.rankboard.ui.home.usageRankingItems

private enum class TrendSection(val label: String) {
    USAGE("使用"),
    INSIGHTS("资讯"),
    PRICING("价格"),
    HISTORY("历史"),
}

@Composable
private fun TrendHero(state: TrendUiState) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MobileEyebrow("SIGNAL DESK", color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                Text(
                    "采集 ${state.generatedAt.orEmpty().take(10).ifBlank { "待同步" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                trendHeroMetric("${state.usageEntries.size}", "用量条目")
                trendHeroMetric("${state.news?.articles?.size ?: 0}", "资讯")
                trendHeroMetric("${state.boardChanges.size}", "有历史")
            }
            Text(
                "网关用量 ≠ 模型能力；资讯与价格迁移按来源分别呈现。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun trendHeroMetric(value: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendSectionTabs(
    selected: TrendSection,
    onSelect: (TrendSection) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TrendSection.entries.forEach { item ->
            val active = selected == item
            RankboardSegmentedTab(
                selected = active,
                onClick = { onSelect(item) },
                modifier = Modifier.weight(1f),
                minHeight = 48.dp,
            ) {
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TrendEmpty(message: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 28.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendScreen(
    onOpenModel: (String) -> Unit,
    onBack: () -> Unit,
    isRoot: Boolean = false,
    vm: TrendViewModel = viewModel(
        factory = TrendViewModel.factory(
            LocalContext.current.applicationContext as RankboardApp,
        ),
    ),
) {
    val state by vm.state.collectAsState()
    var selectedArticle by remember { mutableStateOf<NewsArticleDto?>(null) }
    var archiveOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf(TrendSection.USAGE) }
    selectedArticle?.let { ArticleReaderSheet(it, onDismiss = { selectedArticle = null }) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MobilePageHeader(
                eyebrow = "SIGNALS / 趋势",
                title = "热度、资讯与价格迁移",
                subtitle = "Usage 只代表 OpenRouter 网关调用量，不等同于模型能力。",
                onBack = if (isRoot) null else onBack,
                trailing = {
                    HeaderIconAction(
                        icon = Icons.Default.Refresh,
                        contentDescription = "刷新趋势",
                        onClick = vm::refresh,
                        enabled = !state.refreshing,
                    )
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            else -> {
                val usage = state.usage
                PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "trend-hero") {
                            TrendHero(state)
                        }
                        item(key = "trend-tabs") {
                            TrendSectionTabs(
                                selected = section,
                                onSelect = { section = it },
                            )
                        }
                        if (state.refreshMessage.isNotBlank()) {
                            item(key = "refresh-message") {
                                Text(
                                    state.refreshMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        when (section) {
                            TrendSection.USAGE -> {
                                item(key = "usage-search") {
                                    com.ai.rankboard.ui.common.SearchField(
                                        value = query,
                                        onValueChange = { query = it },
                                        placeholder = "搜索用量榜模型或作者",
                                    )
                                }
                                usageRankingItems(
                                    board = state.usageBoard,
                                    entries = state.usageEntries.filter {
                                        com.ai.rankboard.data.matchesModelQuery(
                                            query,
                                            it.displayName,
                                            it.vendor,
                                            it.slug,
                                        )
                                    },
                                    generatedAt = state.generatedAt,
                                    onOpenModel = onOpenModel,
                                )
                                if (usage != null) {
                                    item(key = "usage-archive-toggle") {
                                        TextButton(onClick = { archiveOpen = !archiveOpen }) {
                                            Text("ModelSage 周度用量归档 · ${usage.weekLabel}")
                                        }
                                    }
                                    if (archiveOpen) {
                                        item(key = "usage-archive") {
                                            AppCard(Modifier.fillMaxWidth()) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    MobileEyebrow("网关用量归档")
                                                    Text(
                                                        "本周共消耗 ${usage.totalTokens} token · 平台总量环比 ${usage.platformWow}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                    )
                                                    Text(
                                                        "仅统计 OpenRouter 聚合网关；数据来源 ModelSage。",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        "采集时间：${usage.generatedAt}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                        val maxShare = usage.entries.maxOfOrNull { it.share } ?: 1.0
                                        items(
                                            count = usage.entries.size,
                                            key = { "archive-${usage.entries[it].position}" },
                                        ) { index ->
                                            UsageRow(
                                                entry = usage.entries[index],
                                                maxShare = maxShare,
                                                onClick = {
                                                    vm.slugFor(usage.entries[index].name)?.let(onOpenModel)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            TrendSection.INSIGHTS -> {
                                val articles = state.news?.articles.orEmpty()
                                item(key = "news-title") {
                                    MobileEyebrow("行业资讯 / Artificial Analysis")
                                }
                                if (articles.isEmpty()) {
                                    item(key = "news-empty") {
                                        TrendEmpty("当前快照暂无行业资讯")
                                    }
                                } else {
                                    items(articles.size, key = { "news-$it" }) { index ->
                                        NewsRow(
                                            article = articles[index],
                                            onClick = { selectedArticle = articles[index] },
                                        )
                                    }
                                    item(key = "news-note") {
                                        Text(
                                            "英文原文可在应用内阅读 · 采集：${state.news?.generatedAt ?: "未提供"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            TrendSection.PRICING -> {
                                item(key = "dist-title") {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        MobileEyebrow("价格分布")
                                        Text(
                                            "混合价口径 · 快照 ${state.snapshotDate}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (state.distribution.isEmpty()) {
                                    item(key = "dist-empty") {
                                        TrendEmpty("当前快照暂无价格分布")
                                    }
                                } else {
                                    val maxCount = state.distribution.maxOf { it.count }
                                    items(state.distribution.size, key = { "dist-$it" }) { index ->
                                        DistributionRow(
                                            row = state.distribution[index],
                                            maxCount = maxCount,
                                        )
                                    }
                                    item(key = "dist-note") {
                                        Text(
                                            "按混合价（3×输入 + 输出）统计，基于综合榜 ${state.distributionTotal} 个模型。",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            TrendSection.HISTORY -> {
                                item(key = "history-title") {
                                    MobileEyebrow("榜单历史观测")
                                }
                                if (state.boardChanges.isEmpty()) {
                                    item(key = "history-empty") {
                                        TrendEmpty("还没有可比较的同口径历史记录")
                                    }
                                } else {
                                    state.boardChanges.forEach { (name, lines) ->
                                        item(key = "history-$name") {
                                            AppCard(Modifier.fillMaxWidth()) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Text(
                                                        name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    lines.forEach {
                                                        Text(it, style = MaterialTheme.typography.bodySmall)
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
}
}

@Composable
private fun UsageRow(
    entry: UsageEntryDto,
    maxShare: Double,
    onClick: () -> Unit,
) {
    val wowColor = when {
        entry.wow == null -> MaterialTheme.colorScheme.onSurfaceVariant
        entry.wow.startsWith("+") -> MaterialTheme.colorScheme.primary
        entry.wow.startsWith("-") -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AppCard(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = "${entry.position}",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(18.dp),
            )
            VendorIcon(vendor = vendorFor(entry.name), size = 22.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = parseModelStrength(entry.name).first,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .height(4.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                                RoundedCornerShape(2.dp),
                            ),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth((entry.share / maxOf(maxShare, 0.1)).toFloat().coerceIn(0.03f, 1f))
                            .fillMaxHeight()
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                RoundedCornerShape(2.dp),
                            ),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = entry.tokens,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = "占比 ${entry.share}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = entry.wow.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = wowColor,
                modifier = Modifier.width(52.dp),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun NewsRow(article: NewsArticleDto, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = article.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull("Artificial Analysis", article.publishedAt).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun DistributionRow(row: PriceDistributionRow, maxCount: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(14.dp),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f), RoundedCornerShape(4.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth(row.count.toFloat() / maxOf(maxCount, 1))
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(4.dp)),
            )
        }
        Text(
            text = "${row.count}",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(36.dp),
            textAlign = TextAlign.End,
        )
    }
}

/** 用量榜的模型名与快照厂商粗略归组，便于显示图标。 */
internal fun vendorFor(name: String): String? = when {
    name.contains("DeepSeek", true) -> "DeepSeek"
    name.contains("GLM", true) -> "智谱AI"
    name.contains("GPT", true) -> "OpenAI"
    name.contains("Gemini", true) -> "Google"
    name.contains("MiMo", true) -> "小米"
    name.contains("Claude", true) -> "Anthropic"
    name.contains("Kimi", true) || name.contains("Moonshot", true) -> "Moonshot/Kimi"
    name.contains("Hy3", true) || name.contains("Hunyuan", true) -> "腾讯混元"
    name.contains("Qwen", true) || name.contains("QwQ", true) -> "阿里百炼"
    else -> null
}
