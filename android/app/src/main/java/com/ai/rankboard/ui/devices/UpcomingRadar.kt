package com.ai.rankboard.ui.devices

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.rankboard.data.HardwareUpcomingDto
import com.ai.rankboard.data.HardwareUpcomingSignalDto
import com.ai.rankboard.ui.common.SoftTag
import com.ai.rankboard.ui.common.openUrl
import java.time.Instant
import java.util.Locale

@Composable
internal fun UpcomingRadarHeader(upcoming: HardwareUpcomingDto) {
    val healthySources = upcoming.sources.count { it.status.equals("ok", ignoreCase = true) }
    val sourceSummary = if (upcoming.sources.isEmpty()) {
        "来源状态未提供"
    } else {
        "$healthySources/${upcoming.sources.size} 个来源正常"
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(
                        Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "新品雷达",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${upcoming.signals.size} 条公开信号 · $sourceSummary",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                SoftTag(
                    upcomingRadarStatusLabel(upcoming.status),
                    selected = true,
                    tint = when (upcoming.status.lowercase(Locale.ROOT)) {
                        "live" -> MaterialTheme.colorScheme.secondary
                        "degraded", "stale" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                SoftTag("与核验规格分栏")
            }
            Text(
                "仅保留来源标题、证据等级与原文时间窗口；传闻、报道、官方预热和官宣都不并入已核验参数、价格或发布日期。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun UpcomingSourceHealth(upcoming: HardwareUpcomingDto) {
    val failures = upcomingSourceFailures(upcoming)
    val stale = upcoming.status.equals("stale", ignoreCase = true)
    val tint = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
    Surface(
        color = tint.copy(alpha = 0.09f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "来源健康",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                SoftTag(
                    upcomingRadarStatusLabel(upcoming.status),
                    selected = true,
                    tint = tint,
                )
            }
            if (failures.isEmpty()) {
                Text(
                    if (stale) {
                        "当前来源不可用，快照中仅保留仍在有效期内的缓存信号。"
                    } else {
                        "来源健康记录不完整，当前信号按快照状态展示。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                failures.forEachIndexed { index, source ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            source.name.ifBlank { source.id },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            listOfNotNull(
                                source.tier?.takeIf { it.isNotBlank() },
                                upcomingSourceStatusLabel(source.status),
                                source.lastSuccessAt?.let {
                                    "上次成功 ${upcomingPublicationDateLabel(it)}"
                                },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        source.error?.trim()?.takeIf { it.isNotBlank() }?.let { error ->
                            Text(
                                error,
                                style = MaterialTheme.typography.bodySmall,
                                color = tint,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpcomingSignalCard(
    signal: HardwareUpcomingSignalDto,
    upcoming: HardwareUpcomingDto,
    now: Instant,
) {
    val context = LocalContext.current
    val source = upcomingSignalSource(signal, upcoming)
    val sourceStatus = source?.status.orEmpty()
    val cached = signal.freshness.equals("stale", ignoreCase = true) ||
        (sourceStatus.isNotBlank() && !sourceStatus.equals("ok", ignoreCase = true))
    val evidenceTint = when (signal.evidenceLevel.lowercase(Locale.ROOT)) {
        "announced" -> MaterialTheme.colorScheme.secondary
        "teased" -> MaterialTheme.colorScheme.primary
        "reported" -> MaterialTheme.colorScheme.tertiary
        "rumor" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val sourceName = signal.sourceName.ifBlank {
        source?.name.orEmpty().ifBlank { signal.sourceId.ifBlank { "来源未标注" } }
    }
    val identity = listOfNotNull(
        signal.brand?.trim()?.takeIf { it.isNotBlank() },
        signal.productHint?.trim()?.takeIf { it.isNotBlank() },
    ).distinct().joinToString(" · ")

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                SoftTag(
                    upcomingEvidenceLabel(signal.evidenceLevel),
                    selected = true,
                    tint = evidenceTint,
                )
                SoftTag(upcomingFreshnessLabel(signal.freshness))
                if (cached) {
                    SoftTag(
                        "来源异常 · 缓存",
                        selected = true,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                SoftTag(upcomingCategoryLabel(signal.category))
            }
            Text(
                signal.title.ifBlank { "公开信号未提供标题" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (identity.isNotBlank()) {
                Text(
                    identity,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            UpcomingFact(
                label = "预期窗口",
                value = upcomingExpectedWindowText(signal.expectedWindow),
                emphasized = !signal.expectedWindow.isNullOrBlank(),
            )
            Text(
                "${upcomingPublicationAgeLabel(signal.publishedAt, now)} · " +
                    upcomingPublicationDateLabel(signal.publishedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            Text(
                listOfNotNull(
                    sourceName,
                    source?.tier?.takeIf { it.isNotBlank() },
                    sourceStatus.takeIf { it.isNotBlank() }?.let(::upcomingSourceStatusLabel),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = if (cached) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            UpcomingLinks(
                context = context,
                originalUrl = signal.url,
                sourceUrl = signal.sourceUrl ?: source?.url,
            )
        }
    }
}

@Composable
private fun UpcomingFact(
    label: String,
    value: String,
    emphasized: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UpcomingLinks(
    context: Context,
    originalUrl: String?,
    sourceUrl: String?,
) {
    val safeOriginal = safeUpcomingUrl(originalUrl)
    val safeSource = safeUpcomingUrl(sourceUrl)
    if (safeOriginal == null && safeSource == null) {
        Text(
            "原文链接未通过 HTTPS 校验",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        safeOriginal?.let { url ->
            TextButton(
                onClick = { openUpcomingUrl(context, url) },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
            ) {
                Text("打开原文", style = MaterialTheme.typography.labelMedium)
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 3.dp).size(14.dp),
                )
            }
        }
        safeSource?.takeIf { it != safeOriginal }?.let { url ->
            TextButton(
                onClick = { openUpcomingUrl(context, url) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("来源主页", style = MaterialTheme.typography.labelMedium)
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 3.dp).size(14.dp),
                )
            }
        }
    }
}

@Composable
internal fun UpcomingEmptyState(upcoming: HardwareUpcomingDto) {
    val description = when (upcoming.status.lowercase(Locale.ROOT)) {
        "empty" -> "来源连接正常，当前没有仍在证据时效内的公开信号。"
        "stale" -> "来源暂时不可用，且没有仍在保留期内的缓存信号。"
        "unavailable" -> "当前快照未提供升级信号，或采集来源尚不可用。"
        else -> "当前没有可展示的升级信号。"
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "暂无可展示的升级信号",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                SoftTag(
                    upcomingRadarStatusLabel(upcoming.status),
                    selected = true,
                    tint = if (upcoming.status.equals("unavailable", ignoreCase = true)) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                )
            }
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val dates = listOfNotNull(
                upcoming.observedAt?.takeIf { it.isNotBlank() }?.let {
                    "最近采集 ${upcomingPublicationDateLabel(it)}"
                },
                upcoming.generatedAt?.takeIf { it.isNotBlank() }?.let {
                    "快照生成 ${upcomingPublicationDateLabel(it)}"
                },
            )
            if (dates.isNotEmpty()) {
                Text(
                    dates.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun openUpcomingUrl(context: Context, raw: String?) {
    safeUpcomingUrl(raw)?.let { openUrl(context, it) }
}
