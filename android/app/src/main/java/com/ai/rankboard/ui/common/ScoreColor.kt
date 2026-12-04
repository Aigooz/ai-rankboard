package com.ai.rankboard.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp

private val LightLowScore = Color(0xFFC43D57)
private val LightMidScore = Color(0xFFA96000)
private val LightHighScore = Color(0xFF007F6B)

private val DarkLowScore = Color(0xFFFF8297)
private val DarkMidScore = Color(0xFFFFC857)
private val DarkHighScore = Color(0xFF5BE8C2)

@Composable
fun scoreColor(
    score: Double?,
    minScore: Double? = 0.0,
    maxScore: Double? = 100.0,
): Color {
    if (score == null || score.isNaN()) return MaterialTheme.colorScheme.onSurfaceVariant
    val ratio = normalizedScoreRatio(score, minScore, maxScore) ?: return MaterialTheme.colorScheme.onSurfaceVariant
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val low = if (dark) DarkLowScore else LightLowScore
    val mid = if (dark) DarkMidScore else LightMidScore
    val high = if (dark) DarkHighScore else LightHighScore
    return if (ratio < 0.5f) {
        lerp(low, mid, ratio * 2f)
    } else {
        lerp(mid, high, (ratio - 0.5f) * 2f)
    }
}

fun normalizedScoreRatio(
    score: Double?,
    minScore: Double?,
    maxScore: Double?,
): Float? {
    if (score == null || score.isNaN() || minScore == null || maxScore == null) return null
    if (maxScore <= minScore) return 0.5f
    return ((score - minScore) / (maxScore - minScore)).coerceIn(0.0, 1.0).toFloat()
}
