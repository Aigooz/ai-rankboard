package com.ai.rankboard.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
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
import com.ai.rankboard.ui.common.MobileEyebrow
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
    compareSelection: List<String> = emptyList(),
    onToggleCompare: (String) -> Unit = {},
    onOpenCompare: () -> Unit = {},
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
            Column {
                MobilePageHeader(
                eyebrow = "",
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
                if (state.model?.slug == slug) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onToggleCompare(slug) }) {
                            Text(if (slug in compareSelection) "移出对比" else "加入对比")
                        }
                        if (compareSelection.isNotEmpty()) TextButton(onClick = onOpenCompare) {
                            Text("查看对比 (${compareSelection.size})")
                        }
                    }
                }
            }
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
                    primary = primary,
                    best = best,
                    abilityCount = abilities.size,
                    sources = sourceRows,
                    generatedAt = state.generatedAt,
                    context = context,
                )
            }
            if (abilities.isNotEmpty()) {
                item(key = "ability-map") {
                    AbilityOverviewCard(scores = abilities)
                }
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
                item(key = "ability-scores") {
                    ScoreCollectionCard(
                        groups = abilities.groupBy { it.dimension.ifBlank { "other" } },
                        generatedAt = state.generatedAt,
                        context = context,
                    )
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
                    ScoreCollectionCard(
                        groups = mapOf("usage" to usageScores),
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
private fun AbilityOverviewCard(scores: List<ScoreDto>) {
    val overview = remember(scores) { selectRadarScores(scores).take(5) }
    if (overview.isEmpty()) return

    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "能力地图",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "每条横条按本榜名次定位，不跨来源相加",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
                    ),
                ) {
                    Text(
                        "${overview.size} 个维度",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            overview.forEach { score ->
                val sourceId = score.board?.sourceId?.takeIf(String::isNotBlank)
                    ?: boardSourceId(score.boardSlug)
                val source = sourceVisual(sourceId)
                val ratio = rankPositionRatio(score) ?: radarRatio(score) ?: 0f
                val barColor = scoreColor(score.score, score.scoreMin, score.scoreMax)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.width(104.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            dimensionLabel(score.dimension),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .background(source.color, RoundedCornerShape(2.dp)),
                            )
                            Text(
                                source.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                scoreValueLabel(score),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = barColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                rankPercentBandLabel(score),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest,
                                    RoundedCornerShape(5.dp),
                                )
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                    RoundedCornerShape(5.dp),
                                ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                                    .background(barColor, RoundedCornerShape(5.dp)),
                            )
                        }
                        Text(
                            rankSampleLabel(score),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelProfileCard(
    model: ModelDetailDto,
    primary: ScoreDto?,
    best: ScoreDto?,
    abilityCount: Int,
    sources: List<DetailSource>,
    generatedAt: String?,
    context: android.content.Context,
) {
    val display = modelDisplayParts(model.displayName)
    val dateUrl = sourceHttpUrl(model.releaseDateSourceUrl)
    val modelUrl = sourceHttpUrl(model.sourceUrl)
    val primarySource = primary?.board?.source?.name?.takeIf { it.isNotBlank() }
        ?: primary?.board?.sourceId?.takeIf { it.isNotBlank() }?.let { sourceVisual(it).label }
    val primaryVersion = primary?.board?.evaluation?.version?.takeIf { it.isNotBlank() }
        ?: primary?.board?.release?.takeIf { it.isNotBlank() }
    val primaryContext = listOfNotNull(
        primarySource,
        metricLabel(primary),
        primaryVersion?.let { "版本 $it" },
    ).joinToString(" · ")
    val snapshotDate = generatedAt?.take(10)?.takeIf { it.isNotBlank() } ?: "未获取"

    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                VendorIcon(vendor = model.vendor, size = 56.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        display.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            model.vendor?.takeIf { it.isNotBlank() } ?: "厂商未获取",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                        display.strength?.let {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            if (primary?.score != null) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MobileEyebrow(
                            "PRIMARY SCORE",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "快照 $snapshotDate",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Text(
                        primary.boardName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                scoreValueLabel(primary),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = scoreColor(primary.score, primary.scoreMin, primary.scoreMax),
                                maxLines = 2,
                            )
                            primaryContext.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    if (primary.rank > 0) "#${primary.rank}" else "未上榜",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    maxLines = 1,
                                )
                            }
                            Text(
                                rankSampleLabel(primary),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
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
                    if (primary.rank > 0) {
                        RankPositionGauge(primary)
                    }
                }
            } else {
                Text(
                    "暂无可核验的分数",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "模型资料与来源记录仍可查看，未获取的字段不会补零。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProfileStat("$abilityCount", "收录榜", Modifier.weight(1f))
                ProfileStat("${sources.size}", "来源", Modifier.weight(1f))
                ProfileStat(best?.rank?.takeIf { it > 0 }?.let { "#$it" } ?: "—", "最佳名次", Modifier.weight(1f))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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

            if (sources.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                Text(
                    "来源覆盖",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    sources.forEach { source ->
                        SourceBadge(
                            sourceId = source.id,
                            count = source.scores.size,
                            selected = source.id == primary?.board?.sourceId,
                        )
                    }
                }
            }

            if (modelUrl != null || dateUrl != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    modelUrl?.let { url ->
                        ProfileLink("模型来源记录", url, context)
                    }
                    dateUrl?.let { url ->
                        ProfileLink("日期出处", url, context)
                    }
                }
            }

            best?.let {
                Text(
                    "最佳名次来自 ${it.boardName}；它是本榜名次，不是跨来源统一排名。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProfileStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.82f),
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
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
}

@Composable
private fun RankPositionGauge(
    score: ScoreDto,
    modifier: Modifier = Modifier,
) {
    val ratio = rankPositionRatio(score) ?: return
    val markerSize = 14.dp
    val markerColor = scoreColor(score.score, score.scoreMin, score.scoreMax)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "本榜位置",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                rankPercentBandLabel(score),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.error.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f),
                                MaterialTheme.colorScheme.primary,
                            ),
                        ),
                        RoundedCornerShape(4.dp),
                    ),
            )
            listOf(0.25f, 0.5f, 0.75f).forEach { tick ->
                Box(
                    modifier = Modifier
                        .offset(x = maxWidth * tick - 1.dp)
                        .size(width = 2.dp, height = 10.dp)
                        .background(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                            RoundedCornerShape(1.dp),
                        ),
                )
            }
            Box(
                modifier = Modifier
                    .offset(x = (maxWidth - markerSize) * ratio)
                    .size(markerSize)
                    .background(markerColor, CircleShape)
                    .border(
                        2.dp,
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        CircleShape,
                    ),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "后段",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                rankSampleLabel(score),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "榜首",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    val container = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = container,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (emphasized) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.82f)
            },
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileLink(
    label: String,
    url: String,
    context: android.content.Context,
) {
    TextButton(onClick = { openUrl(context, url) }) {
        Icon(
            Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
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
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.64f),
                RoundedCornerShape(7.dp),
            )
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f),
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun ScoreCollectionCard(
    groups: Map<String, List<ScoreDto>>,
    generatedAt: String?,
    context: android.content.Context,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column {
            groups.entries.forEachIndexed { groupIndex, (dimension, scores) ->
                val sourceCount = scores
                    .map {
                        it.board?.sourceId?.takeIf(String::isNotBlank)
                            ?: boardSourceId(it.boardSlug)
                    }
                    .distinct()
                    .size
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            dimensionLabel(dimension),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${scores.size} 个榜 · $sourceCount 源",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    scores.forEachIndexed { index, score ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            )
                        }
                        ScoreRow(
                            score = score,
                            generatedAt = generatedAt,
                            context = context,
                        )
                    }
                }
                if (groupIndex < groups.size - 1) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f),
                    )
                }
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
                Box(
                    Modifier
                        .size(7.dp)
                        .background(sourceVisual(sourceId).color, RoundedCornerShape(2.dp)),
                )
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
                    height = 6.dp,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                if (usageScore(score)) usageScoreValue(score) else scoreValueLabel(score),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (usageScore(score)) MaterialTheme.colorScheme.onSurface
                else scoreColor(score.score, score.scoreMin, score.scoreMax),
                maxLines = 2,
                textAlign = TextAlign.End,
            )
            Text(
                rankSampleLabel(score),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.End,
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
