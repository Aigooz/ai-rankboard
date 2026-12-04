package com.ai.rankboard.ui.more

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.rankboard.BuildConfig
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.ui.common.MobileEyebrow
import com.ai.rankboard.ui.common.MobilePageHeader
import com.ai.rankboard.ui.common.SourceBadge

private data class MoreTool(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit,
)

@Composable
fun MoreScreen(
    onOpenCompare: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRelay: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as RankboardApp
    val snapshot by app.snapshotStore.snapshotFlow.collectAsState()
    val favorites by app.repository.favorites().collectAsState(initial = emptyList())
    val settings by app.settingsStore.settings.collectAsState()
    val compareCount = settings.compareModels.size
    val sourceIds = snapshot.sources.map { it.id }.filter { it.isNotBlank() }.distinct()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MobilePageHeader(
                eyebrow = "WORKSPACE / 工具",
                title = "模型工具箱",
                subtitle = "收藏、对比、中转站与系统设置集中管理。",
                trailing = {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "toolbox-hero") {
                ToolboxHero(
                    boardCount = snapshot.boards.size,
                    modelCount = snapshot.models.size,
                    favorites = favorites.size,
                    compareCount = compareCount,
                    generatedAt = snapshot.generatedAt,
                )
            }
            item(key = "toolbox-label") {
                MobileEyebrow("常用工具")
            }
            item(key = "toolbox-grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MoreToolCard(
                            tool = MoreTool(
                                title = "模型对比",
                                subtitle = if (compareCount > 0) "$compareCount 个模型待对比" else "选择 2–4 个模型",
                                icon = Icons.AutoMirrored.Filled.CompareArrows,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = onOpenCompare,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        MoreToolCard(
                            tool = MoreTool(
                                title = "我的收藏",
                                subtitle = if (favorites.isNotEmpty()) "${favorites.size} 个模型" else "收藏会保存在本机",
                                icon = if (favorites.isNotEmpty()) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                accent = MaterialTheme.colorScheme.secondary,
                                onClick = onOpenFavorites,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MoreToolCard(
                            tool = MoreTool(
                                title = "中转站排名",
                                subtitle = "公开模型广场比价",
                                icon = Icons.Filled.Hub,
                                accent = MaterialTheme.colorScheme.tertiary,
                                onClick = onOpenRelay,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        MoreToolCard(
                            tool = MoreTool(
                                title = "设置",
                                subtitle = "外观、数据与更新",
                                icon = Icons.Filled.Settings,
                                accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = onOpenSettings,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (sourceIds.isNotEmpty()) {
                item(key = "sources-label") {
                    MobileEyebrow("当前快照来源")
                }
                item(key = "sources") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "同一模型在不同榜单中的分数不可直接相加。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                sourceIds.take(3).forEach { sourceId ->
                                    SourceBadge(sourceId = sourceId, selected = true)
                                }
                            }
                            if (sourceIds.size > 3) {
                                Text(
                                    "另有 ${sourceIds.size - 3} 个来源，可在各榜单的口径详情中查看。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            item(key = "about") {
                MoreToolCard(
                    tool = MoreTool(
                        title = "关于与数据说明",
                        subtitle = "版本、来源边界与开源信息",
                        icon = Icons.Filled.Info,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onOpenAbout,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    horizontal = true,
                )
            }
        }
    }
}

@Composable
private fun ToolboxHero(
    boardCount: Int,
    modelCount: Int,
    favorites: Int,
    compareCount: Int,
    generatedAt: String,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MobileEyebrow(
                        text = "本机工作台",
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "你的模型情报库",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Text(
                        text = generatedAt.take(10).ifBlank { "离线可用" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                HeroMetric(modelCount.toString(), "模型")
                HeroMetric(boardCount.toString(), "榜单")
                HeroMetric(favorites.toString(), "收藏")
                HeroMetric(compareCount.toString(), "待对比")
            }
            if (generatedAt.isNotBlank()) {
                MobileEyebrow(
                    text = "快照 ${generatedAt.take(10)} · 回到前台自动检查更新",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HeroMetric(value: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoreToolCard(
    tool: MoreTool,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
        ),
        modifier = modifier.clickable(onClick = tool.onClick),
    ) {
        if (horizontal) {
            Row(
                modifier = Modifier.padding(13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                ToolIcon(tool)
                Column(Modifier.weight(1f)) {
                    Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        tool.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolIcon(tool)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        tool.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolIcon(tool: MoreTool) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(tool.accent.copy(alpha = 0.12f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = tool.icon,
            contentDescription = null,
            tint = tool.accent,
            modifier = Modifier.size(19.dp),
        )
    }
}

