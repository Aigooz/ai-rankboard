package com.ai.rankboard.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

data class SourceVisual(
    val label: String,
    val shortLabel: String,
    val color: Color,
)

fun sourceVisual(sourceId: String): SourceVisual {
    val id = sourceId.lowercase(Locale.ROOT)
    return when {
        id == "modelsage" -> SourceVisual("ModelSage", "MS", Color(0xFF6366F1))
        id == "aider" -> SourceVisual("Aider", "AI", Color(0xFF047857))
        id == "hle" -> SourceVisual("CAIS / Scale AI", "HLE", Color(0xFFB45309))
        id == "evalplus" -> SourceVisual("EvalPlus", "EP", Color(0xFF9333EA))
        id == "livebench" -> SourceVisual("LiveBench", "LB", Color(0xFF14B8A6))
        id == "bfcl" -> SourceVisual("BFCL", "FC", Color(0xFFC2410C))
        id == "terminal_bench" -> SourceVisual("Terminal-Bench", "TB", Color(0xFF7C3AED))
        id == "swebench" || id == "swe-bench" -> SourceVisual("SWE-bench", "SB", Color(0xFF2563EB))
        id == "artificialanalysis" || id == "artificial-analysis" ->
            SourceVisual("Artificial Analysis", "AA", Color(0xFF7C3AED))
        id == "benchlm" || id == "benchlm.ai" ->
            SourceVisual("BenchLM.ai", "BM", Color(0xFF2563EB))
        id == "benchleader" || id == "benchleader.ai" ->
            SourceVisual("BenchLeader", "BL", Color(0xFF9D2C67))
        id == "vals" || id == "vals.ai" -> SourceVisual("Vals", "VS", Color(0xFF1B5E20))
        id == "arena" || id == "lmarena" -> SourceVisual("Arena", "AR", Color(0xFF111827))
        id == "openrouter" -> SourceVisual("OpenRouter", "OR", Color(0xFF0EA5E9))
        else -> SourceVisual(sourceId.uppercase(Locale.ROOT), "DS", Color(0xFF64748B))
    }
}

fun boardSourceId(boardSlug: String, fallback: String = "modelsage"): String = when {
    boardSlug.startsWith("hle-") -> "hle"
    boardSlug.startsWith("aider-") -> "aider"
    boardSlug.startsWith("evalplus-") -> "evalplus"
    boardSlug.startsWith("livebench") -> "livebench"
    boardSlug.startsWith("bfcl") -> "bfcl"
    boardSlug.startsWith("terminal-bench") -> "terminal_bench"
    boardSlug.startsWith("swe-bench") -> "swebench"
    boardSlug.startsWith("arena") -> "arena"
    boardSlug.startsWith("benchlm-") -> "benchlm"
    boardSlug == "benchleader-index" -> "benchleader"
    boardSlug == "openrouter-weekly-usage" -> "openrouter"
    else -> fallback
}

@Composable
fun SourceBadge(
    sourceId: String,
    count: Int? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val visual = remember(sourceId) { sourceVisual(sourceId) }
    val container = if (selected) {
        visual.color.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) visual.color.copy(alpha = 0.88f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
        ),
        modifier = modifier
            .heightIn(min = if (onClick != null) 48.dp else 0.dp)
            .clickable(
                enabled = onClick != null,
                role = Role.Button,
                onClick = { onClick?.invoke() },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .heightIn(min = if (onClick != null) 48.dp else 0.dp)
                .padding(horizontal = 7.dp, vertical = 5.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(18.dp)
                    .background(visual.color, CircleShape),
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
                text = buildString {
                    append(visual.label)
                    if (count != null) append(" · $count")
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ScoreBar(
    score: Double?,
    minScore: Double? = 0.0,
    maxScore: Double? = 100.0,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 6.dp,
) {
    val ratio = normalizedScoreRatio(score, minScore, maxScore) ?: 0f
    val color = scoreColor(score, minScore, maxScore)
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                shape,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(ratio)
                .background(color, shape),
        )
    }
}
