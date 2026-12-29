package com.ai.rankboard.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp

// Three-stop red -> amber -> green scale: low scores read as a warning red,
// mid scores as amber, and top scores as a confident green. A direct red-to-
// green interpolation drifts through muddy brown, so amber anchors the middle.
private val LightLowScore = Color(0xFFC52828)
private val LightMidScore = Color(0xFFB45309)
private val LightHighScore = Color(0xFF15803D)

private val DarkLowScore = Color(0xFFFF6B6B)
private val DarkMidScore = Color(0xFFFACC15)
private val DarkHighScore = Color(0xFF4ADE80)

internal fun scoreGradientColor(ratio: Float, dark: Boolean): Color {
    val r = ratio.coerceIn(0f, 1f)
    val low = if (dark) DarkLowScore else LightLowScore
    val mid = if (dark) DarkMidScore else LightMidScore
    val high = if (dark) DarkHighScore else LightHighScore
    return if (r <= 0.5f) {
        lerp(low, mid, r * 2f)
    } else {
        lerp(mid, high, (r - 0.5f) * 2f)
    }
}

@Composable
fun scoreColor(
    score: Double?,
    minScore: Double? = 0.0,
    maxScore: Double? = 100.0,
): Color {
    if (score == null || score.isNaN()) return MaterialTheme.colorScheme.onSurfaceVariant
    val ratio = normalizedScoreRatio(score, minScore, maxScore) ?: return MaterialTheme.colorScheme.onSurfaceVariant
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return scoreGradientColor(ratio, dark)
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
