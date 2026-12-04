package com.ai.rankboard.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.ScoreDto
import com.ai.rankboard.data.SnapshotSourceDto
import com.ai.rankboard.data.boardSourceLabel
import com.ai.rankboard.data.sourceHttpUrl
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.CrossBoardNotice
import com.ai.rankboard.ui.common.HeaderIconAction
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.ScoreBar
import com.ai.rankboard.ui.common.SectionHeader
import com.ai.rankboard.ui.common.SourceBadge
import com.ai.rankboard.ui.common.VendorIcon
import com.ai.rankboard.ui.common.boardSourceId
import com.ai.rankboard.ui.common.openUrl
import com.ai.rankboard.ui.common.scoreColor
import com.ai.rankboard.ui.common.sourceVisual
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    slug: String,
    onBack: () -> Unit,
    onOpenModel: (String) -> Unit,
    vm: DetailViewModel = viewModel(
        key = slug,
        factory = DetailViewModel.factory(
            LocalContext.current.applicationContext as RankboardApp,
            slug,
        ),
    ),
) {
    val state by vm.state.collectAsState()
    val favoriteSlugs by vm.favoriteSlugs.collectAsState(initial = emptyList())
    val isFavorite = slug in favoriteSlugs.toSet()
    var inputMillions by remember(slug) { mutableStateOf("1") }
    var outputMillions by remember(slug) { mutableStateOf("1") }
    var calculatorOpen by remember(slug) { mutableStateOf(false) }
    var radarOpen by remember(slug) { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MobilePageHeader(
                eyebrow = "MODEL PROFILE / 模型档案",
                title = "模型档案",
                subtitle = state.model?.vendor?.takeIf { it.isNotBlank() }
                    ?.let { "$it · 成绩、发布日期与来源" }
                    ?: "成绩、发布日期与来源",
                onBack = onBack,
                compact = true,
                trailing = {
                    HeaderIconAction(
                        icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isFavorite) "取消收藏" else "收藏",
                        onClick = vm::toggleFavorite,
                        tint = if (isFavorite) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.onSurface,
                        containerColor = if (isFavorite) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLowest,
                    )
                },
            )
        },
    ) { padding ->
        val model = state.model
        if (model == null) {
            DetailLoadState(
                failed = state.failed,
                onRetry = vm::load,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
            return@Scaffold
        }

        val abilities = abilityScores(state.scores)
        val usageScores = state.scores.filter(::usageScore)
        val primary = primaryDetailScore(state.scores)
        val best = bestAbilityRank(state.scores)
        val pricing = representativePricedScore(state.scores)
        val sourceRows = detailSources(state.scores)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "profile") {
                ModelProfileCard(
                    model = model,
                    scoreCount = abilities.size,
                    sourceCount = sourceRows.size,
                    context = context,
                )
            }
            item(key = "performance") {
                PerformanceOverviewCard(
                    primary = primary,
                    abilityCount = abilities.size,
                    best = best,
                    generatedAt = state.generatedAt,
                )
            }
            if (pricing != null) {
                item(key = "pricing") {
                    PricingCard(
                        pricing = pricing,
                        calculatorOpen = calculatorOpen,
                        inputMillions = inputMillions,
                        outputMillions = outputMillions,
                        onToggleCalculator = { calculatorOpen = !calculatorOpen },
                        onInputChange = { inputMillions = it },
                        onOutputChange = { outputMillions = it },
                    )
                }
            }
            if (abilities.isNotEmpty()) {
                item(key = "scores-heading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "分榜表现",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                "保留每个来源的原始名次和分数尺度",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "${abilities.size} 项",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "cross-board") {
                    CrossBoardNotice()
                }
                abilities
                    .groupBy { it.dimension.ifBlank { "other" } }
                    .forEach { (dimension, scores) ->
                        item(key = "ability-$dimension") {
                            ScoreGroupCard(
                                title = dimensionLabel(dimension),
                                scores = scores,
                                generatedAt = state.generatedAt,
                                context = context,
                            )
                        }
                    }
            }
            if (usageScores.isNotEmpty()) {
                item(key = "usage-heading") {
                    Text(
                        "使用趋势",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                item(key = "usage-note") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    ) {
                        Text(
                            "以下仅为平台调用量趋势，不是模型能力、质量或市场份额。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
                item(key = "usage-scores") {
                    ScoreGroupCard(
                        title = "非能力指标",
                        scores = usageScores,
                        generatedAt = state.generatedAt,
                        context = context,
                    )
                }
            }
            if (selectRadarScores(state.scores).size >= 3) {
                item(key = "radar") {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) { radarOpen = !radarOpen },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "相对位置雷达",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "各榜内归一化，不生成跨来源统一总分",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    if (radarOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (radarOpen) "收起雷达" else "展开雷达",
                                )
                            }
                            if (radarOpen) {
                                ScoreRadarChart(
                                    scores = state.scores,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(280.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (sourceRows.isNotEmpty()) {
                item(key = "source-ledger") {
                    SourceLedgerCard(
                        sources = sourceRows,
                        generatedAt = state.generatedAt,
                        context = context,
                    )
                }
            }
            if (state.relatedModels.isNotEmpty()) {
                item(key = "related-heading") {
                    Text(
                        "同厂商其他模型",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                item(key = "related-models") {
                    RelatedModelsCard(
                        models = state.relatedModels,
                        onOpenModel = onOpenModel,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLoadState(
    failed: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (failed) {
            Text(
                "模型档案加载失败",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "请检查网络后重试，已有榜单快照不会被清空。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            )
            Button(onClick = onRetry) { Text("重新加载") }
        } else {
            CircularProgressIndicator()
            Text(
                "正在整理模型档案",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun ModelProfileCard(
    model: ModelDetailDto,
    scoreCount: Int,
    sourceCount: Int,
    context: android.content.Context,
) {
    val display = modelDisplayParts(model.displayName)
    val dateUrl = sourceHttpUrl(model.releaseDateSourceUrl)
    val modelUrl = sourceHttpUrl(model.sourceUrl)
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VendorIcon(vendor = model.vendor, size = 52.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        display.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            model.vendor?.takeIf { it.isNotBlank() } ?: "厂商未获取",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                                 modifier = Modifier.weight(1f, fill = false),
                        )
                        display.strength?.let {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ModelFact(
                    label = "发布日期",
                    value = model.releaseDate?.takeIf { it.isNotBlank() } ?: "未获取",
                    emphasized = true,
                    modifier = Modifier.weight(1f),
                )
                ModelFact(
                    label = "上下文",
                    value = model.contextWindow?.takeIf { it.isNotBlank() } ?: "未获取",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ModelFact(
                    label = "许可",
                    value = licenseLabel(model.license),
                    modifier = Modifier.weight(1f),
                )
                ModelFact(
                    label = "参数",
                    value = model.paramsB?.takeIf { it.isFinite() && it > 0 }
                        ?.let { "${formatNum(it)} B" } ?: "未获取",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactCount("收录", "$scoreCount 项", Modifier.weight(1f))
                CompactCount("来源", "$sourceCount 个", Modifier.weight(1f))
                dateUrl?.let {
                    TextButton(
                        onClick = { openUrl(context, it) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            "日期出处",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            modelUrl?.let {
                TextButton(
                    onClick = { openUrl(context, it) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "打开模型来源记录",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelFact(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Column(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f),
                RoundedCornerShape(7.dp),
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (emphasized) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactCount(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun PerformanceOverviewCard(
    primary: ScoreDto?,
    abilityCount: Int,
    best: ScoreDto?,
    generatedAt: String?,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            SectionHeader(
                title = "核心成绩",
                trailing = {
                    Text(
                        "快照 ${generatedAt?.take(10)?.ifBlank { null } ?: "未获取"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                },
            )
            if (primary?.score != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            primary.boardName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            formatScore(primary),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = scoreColor(primary.score, primary.scoreMin, primary.scoreMax),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            detailRankLabel(primary.rank),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            maxLines = 1,
                        )
                    }
                }
                ScoreBar(
                    score = primary.score,
                    minScore = primary.scoreMin,
                    maxScore = primary.scoreMax,
                    modifier = Modifier.fillMaxWidth(),
                    height = 8.dp,
                )
            } else {
                Text(
                    "暂无可核验的分数",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "仍可查看模型资料、发布日期和来源记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PerformanceMetric("${abilityCount}", "榜单成绩", Modifier.weight(1f))
                PerformanceMetric(
                    best?.rank?.let { "#$it" } ?: "—",
                    "单榜最高",
                    Modifier.weight(1f),
                )
                PerformanceMetric(
                    primary?.board?.metric?.unit?.takeIf { it.isNotBlank() } ?: "榜内",
                    "计分口径",
                    Modifier.weight(1f),
                )
            }
            Text(
                best?.let { "单榜最高名次来自 ${it.boardName}，不代表跨来源统一排名。" }
                    ?: "名次与分数只在各自榜单和评测版本内有效。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PerformanceMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun PricingCard(
    pricing: ScoreDto,
    calculatorOpen: Boolean,
    inputMillions: String,
    outputMillions: String,
    onToggleCalculator: () -> Unit,
    onInputChange: (String) -> Unit,
    onOutputChange: (String) -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(
                title = "价格",
                trailing = {
                    Text(
                        "每百万 tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PriceMetric(
                    label = "输入",
                    value = formatUnitPrice(pricing.priceIn, pricing.currency),
                    modifier = Modifier.weight(1f),
                )
                PriceMetric(
                    label = "输出",
                    value = formatUnitPrice(pricing.priceOut, pricing.currency),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "记录来源：${pricing.boardName} · ${pricing.fetchedAt.take(10).ifBlank { "时间未获取" }}；非实时账单，未换汇。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggleCalculator),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "价格估算",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "按本次快照单价计算",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (calculatorOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (calculatorOpen) "收起价格估算" else "展开价格估算",
                )
            }
            if (calculatorOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = inputMillions,
                        onValueChange = onInputChange,
                        label = { Text("输入量") },
                        suffix = { Text("M") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = outputMillions,
                        onValueChange = onOutputChange,
                        label = { Text("输出量") },
                        suffix = { Text("M") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    estimatePrice(pricing, inputMillions, outputMillions),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "1M = 100 万 tokens；不含缓存、阶梯折扣、税费或汇率。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PriceMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                RoundedCornerShape(7.dp),
            )
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ScoreGroupCard(
    title: String,
    scores: List<ScoreDto>,
    generatedAt: String?,
    context: android.content.Context,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${scores.size} 个榜",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            scores.forEachIndexed { index, score ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
                    )
                }
                ScoreRow(
                    score = score,
                    generatedAt = generatedAt,
                    context = context,
                )
            }
        }
    }
}

@Composable
private fun ScoreRow(
    score: ScoreDto,
    generatedAt: String?,
    context: android.content.Context,
) {
    val board = score.board
    val sourceId = board?.sourceId?.takeIf { it.isNotBlank() }
        ?: boardSourceId(score.boardSlug)
    val sourceLabel = board?.source?.name?.takeIf { it.isNotBlank() }
        ?: board?.let(::boardSourceLabel)
        ?: sourceVisual(sourceId).label
    val retrieval = board?.retrievalVia?.takeIf { it.isNotBlank() }
        ?: board?.source?.retrievalVia?.takeIf { it.isNotBlank() }
    val evaluation = board?.evaluation?.version?.takeIf { it.isNotBlank() }
        ?: board?.release?.takeIf { it.isNotBlank() }
    val upstream = board?.evaluation?.upstreamUpdatedAt?.takeIf { it.isNotBlank() }
    val url = sourceHttpUrl(board?.url) ?: sourceHttpUrl(board?.source?.url)
    val provenance = listOfNotNull(
        sourceLabel,
        retrieval?.let { "经 $it" },
        evaluation?.let { "版本 $it" },
        upstream?.let { "上游 $it" },
        score.fetchedAt.take(10).takeIf { it.isNotBlank() }?.let { "抓取 $it" },
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(enabled = url != null, role = Role.Button) {
                url?.let { openUrl(context, it) }
            }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    score.boardName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (board?.historical == true) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            "历史",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Text(
                provenance,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!usageScore(score) && score.score != null) {
                ScoreBar(
                    score = score.score,
                    minScore = score.scoreMin,
                    maxScore = score.scoreMax,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 1.dp),
                    height = 4.dp,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                if (usageScore(score)) usageScoreValue(score) else formatScore(score),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (usageScore(score)) MaterialTheme.colorScheme.onSurface
                else scoreColor(score.score, score.scoreMin, score.scoreMax),
                maxLines = 1,
            )
            Text(
                detailRankLabel(score.rank),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (url != null) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "打开 ${score.boardName} 来源",
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private data class DetailSource(
    val id: String,
    val name: String,
    val url: String?,
    val retrievalVia: String?,
    val source: SnapshotSourceDto?,
    val scores: List<ScoreDto>,
)

private fun detailSources(scores: List<ScoreDto>): List<DetailSource> {
    val grouped = linkedMapOf<String, MutableList<ScoreDto>>()
    for (score in scores) {
        val id = score.board?.sourceId?.takeIf { it.isNotBlank() }
            ?: boardSourceId(score.boardSlug)
        grouped.getOrPut(id) { mutableListOf() }.add(score)
    }
    return grouped.map { (id, items) ->
        DetailSource(
            id = id,
            name = items.firstNotNullOfOrNull {
                it.board?.source?.name?.takeIf(String::isNotBlank)
            } ?: items.firstNotNullOfOrNull { it.board?.let(::boardSourceLabel) }
                ?: sourceVisual(id).label,
            url = items.firstNotNullOfOrNull {
                sourceHttpUrl(it.board?.url) ?: sourceHttpUrl(it.board?.source?.url)
            },
            retrievalVia = items.firstNotNullOfOrNull {
                it.board?.retrievalVia?.takeIf(String::isNotBlank)
                    ?: it.board?.source?.retrievalVia?.takeIf(String::isNotBlank)
            },
            source = items.firstNotNullOfOrNull { it.board?.source },
            scores = items,
        )
    }
}

@Composable
private fun SourceLedgerCard(
    sources: List<DetailSource>,
    generatedAt: String?,
    context: android.content.Context,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(
                title = "来源与透明度",
                trailing = {
                    Text(
                        "${sources.size} 个",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            sources.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        SourceBadge(
                            sourceId = item.id,
                            count = item.scores.size,
                            selected = true,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "榜均独立计分",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    item.retrievalVia?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "当前快照经 $it 镜像读取；上游身份仍为 ${item.name}。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item.source?.license?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "许可：$it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item.source?.attribution?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item.source?.commercialUse?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    item.url?.let { url ->
                        TextButton(onClick = { openUrl(context, url) }) {
                            Text(
                                "打开原始来源",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Text(
                "快照 ${generatedAt?.take(19)?.replace("T", " ")?.ifBlank { null } ?: "时间未获取"}；抓取时间不是上游评测发布时间。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RelatedModelsCard(
    models: List<ModelDetailDto>,
    onOpenModel: (String) -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            models.forEachIndexed { index, model ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { onOpenModel(model.slug) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    VendorIcon(vendor = model.vendor, size = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            model.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            model.releaseDate?.takeIf { it.isNotBlank() } ?: "发布日期待核实",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatScore(score: ScoreDto): String {
    val value = score.score?.takeIf { it.isFinite() }?.let {
        String.format(Locale.US, "%.1f", it)
    } ?: return "—"
    val ci = score.scoreCi?.takeIf { it.isFinite() }?.let {
        " ±${String.format(Locale.US, "%.1f", it)}"
    }.orEmpty()
    return value + ci
}

private fun licenseLabel(value: String?): String = when (value?.trim()?.lowercase(Locale.ROOT)) {
    null, "" -> "未获取"
    "proprietary", "closed" -> "专有"
    "open", "open weight", "open weights" -> "开放权重"
    else -> value.trim()
}

private fun dimensionLabel(value: String): String = when (value.lowercase(Locale.ROOT)) {
    "overall" -> "综合能力"
    "agent" -> "Agent 与工具"
    "coding", "code" -> "编程"
    "reasoning" -> "推理"
    "math" -> "数学"
    "knowledge" -> "知识与事实"
    "multimodal" -> "多模态"
    "instruction" -> "指令遵循"
    "analysis" -> "数据分析"
    "writing" -> "写作"
    "search" -> "搜索"
    "speed" -> "生成速度"
    "value" -> "价格价值"
    else -> value.replaceFirstChar { it.uppercase(Locale.ROOT) }
}

private fun formatNum(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.1f", value)
