package com.ai.rankboard.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp

// Single-hue indigo intensity: low scores read as muted slate-indigo, high
// scores as a bright indigo. Keeps leaderboard data calm and on-brand instead
// of scattering red/amber/blue across every value.
private val LightLowScore = Color(0xFF8A92C4)
private val LightHighScore = Color(0xFF3B49B8)

private val DarkLowScore = Color(0xFF5A6390)
private val DarkHighScore = Color(0xFFAEB9FF)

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
    val high = if (dark) DarkHighScore else LightHighScore
    return lerp(low, high, ratio)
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
