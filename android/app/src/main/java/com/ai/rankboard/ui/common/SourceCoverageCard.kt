package com.ai.rankboard.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.rankboard.data.SourceCoverage
import com.ai.rankboard.data.SourceCoverageRole
import com.ai.rankboard.data.sourceCoverageLabel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceCoverageCard(
    sources: List<SourceCoverage>,
    activeSourceId: String? = null,
    modifier: Modifier = Modifier,
) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    val benchmarkCount = sources.count { it.role == SourceCoverageRole.BENCHMARK }
    val boardCount = sources.sumOf { it.boardCount }
    val failedSources = sources.count { it.failedBoardCount > 0 || it.staleBoardCount > 0 }
    val failedBoards = sources.sumOf { it.failedBoardCount }
    val mirrored = sources.filter { !it.retrievalVia.isNullOrBlank() }
    val aggregators = sources.filter { it.role == SourceCoverageRole.AGGREGATOR }
    val usage = sources.filter { it.role == SourceCoverageRole.USAGE }
    val references = sources.filter { it.role == SourceCoverageRole.REFERENCE }

    AppCard(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MobileEyebrow("MULTI-SOURCE")
                    Text(
                        "$benchmarkCount 个评测来源 · $boardCount 张榜",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "各站保留原始名次与分数尺度，跨站不拼总分。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        "${sources.size} 源",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sources.forEach { source ->
                    SourceCoverageChip(
                        source = source,
                        active = source.id == activeSourceId,
                        onClick = source.url?.let { url -> { openUrl(context, url) } },
                    )
                }
            }

            val notes = buildList {
                if (mirrored.isNotEmpty()) {
                    add(
                        mirrored.joinToString("、") { it.name } +
                            " 经 ${mirrored.mapNotNull { it.retrievalVia }.distinct().joinToString(" / ")} 读取",
                    )
                }
                if (aggregators.isNotEmpty()) {
                    add("${aggregators.joinToString("、") { it.name }} 为聚合读取来源")
                }
                if (usage.isNotEmpty()) add("${usage.joinToString("、") { it.name }} 仅表示平台调用量")
                if (references.isNotEmpty()) add("${references.joinToString("、") { it.name }} 为参考资料，不计入能力榜")
            }
            if (notes.isNotEmpty()) {
                Text(
                    notes.joinToString("；") + "。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (failedBoards > 0) {
                Text(
                    "$failedSources 个来源有抓取告警，$failedBoards 张榜沿用最近成功数据。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SourceCoverageChip(
    source: SourceCoverage,
    active: Boolean,
    onClick: (() -> Unit)?,
) {
    val visual = sourceVisual(source.id)
    val warning = source.failedBoardCount > 0 || source.staleBoardCount > 0
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) visual.color.copy(alpha = 0.2f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (active) visual.color.copy(alpha = 0.9f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
        ),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clickable(
                enabled = onClick != null,
                role = Role.Button,
                onClick = { onClick?.invoke() },
            ),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(start = 6.dp, end = if (onClick != null) 7.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(visual.color, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    visual.shortLabel,
                    color = Color.White,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Text(
                sourceCoverageLabel(source),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )
            if (warning) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.error, CircleShape),
                )
            } else if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "打开 ${source.name}",
                    modifier = Modifier.size(11.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
