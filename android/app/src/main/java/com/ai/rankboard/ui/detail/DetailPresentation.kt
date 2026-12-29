package com.ai.rankboard.ui.detail

import com.ai.rankboard.data.ModelDetailDto
import com.ai.rankboard.data.ScoreDto
import java.util.Locale
import kotlin.math.roundToInt

internal fun detailRankLabel(rank: Int): String = if (rank > 0) "#$rank · 仅本榜" else "名次未获取"

internal fun rankSampleLabel(score: ScoreDto): String = when {
    score.rank <= 0 -> "名次未获取"
    score.entryCount > 0 -> "#${score.rank} / ${score.entryCount} 本榜"
    else -> "#${score.rank} · 仅本榜"
}

internal fun rankPositionRatio(score: ScoreDto): Float? {
    if (score.rank <= 0 || score.entryCount <= 0) return null
    return (1f - (score.rank - 1).toFloat() / score.entryCount).coerceIn(0.02f, 1f)
}

internal fun rankPercentBandLabel(score: ScoreDto): String = when {
    score.rank <= 0 -> "名次未知"
    score.entryCount <= 0 -> "第 ${score.rank} 名"
    else -> {
        val topPercent = (score.rank * 100.0 / score.entryCount).roundToInt().coerceIn(1, 100)
        "前 $topPercent%"
    }
}

internal fun scoreValueLabel(score: ScoreDto): String {
    val value = score.score?.takeIf { it.isFinite() }?.let {
        String.format(Locale.US, "%.1f", it)
    } ?: return "—"
    val ci = score.scoreCi?.takeIf { it.isFinite() }?.let {
        " ±${String.format(Locale.US, "%.1f", it)}"
    }.orEmpty()
    val unit = score.board?.metric?.unit?.trim().orEmpty()
    return value + ci + when {
        unit.isEmpty() -> ""
        unit == "%" -> "%"
        else -> " $unit"
    }
}

internal fun metricLabel(score: ScoreDto?): String {
    val board = score?.board
    val metric = board?.metric
    val sourceName = board?.source?.name?.trim().orEmpty()
    val metricName = metric?.name?.trim().orEmpty()
        .removePrefix(sourceName)
        .removePrefix("${sourceName}.")
        .trim()
        .takeIf { it.isNotBlank() }
    val unit = metric?.unit?.trim()?.takeIf { it.isNotBlank() }
    if (metricName == null) {
        return unit ?: score?.scoreType?.takeIf { it.isNotBlank() } ?: "榜内"
    }
    return when {
        unit == null || metricName.contains(unit) -> metricName
        unit == "%" -> "$metricName（%）"
        else -> "$metricName（$unit）"
    }
}

internal data class ModelDisplayParts(
    val name: String,
    val strength: String?,
)

internal fun modelDisplayParts(displayName: String): ModelDisplayParts {
    val match = Regex(
        "\\s*\\((xhigh|high|medium|low|max|non-reasoning|reasoning)( with fallback)?\\)$",
        RegexOption.IGNORE_CASE,
    ).find(displayName) ?: return ModelDisplayParts(displayName, null)
    val label = match.groupValues[1].replaceFirstChar { it.uppercase(Locale.ROOT) } +
        if (match.groupValues[2].isNotBlank()) " + FB" else ""
    return ModelDisplayParts(displayName.removeRange(match.range), label)
}

internal fun representativePricedScore(scores: List<ScoreDto>): ScoreDto? = scores
    .filter { it.priceIn != null || it.priceOut != null }
    .sortedWith(compareBy<ScoreDto> { it.boardSlug != "overall" }.thenBy { it.boardSlug }).firstOrNull()

internal fun currencyLabel(currency: String?): String = when (currency?.trim()?.uppercase(Locale.ROOT)) {
    "USD" -> "USD"
    "CNY", "RMB" -> "CNY"
    else -> currency?.trim()?.takeIf { it.isNotBlank() }?.let { "$it（未换汇）" } ?: "币种未提供"
}

internal fun formatModelPrice(score: ScoreDto): String {
    fun price(value: Double?): String = value?.takeIf { it.isFinite() && it >= 0 }
        ?.let { String.format(Locale.US, "%.4f", it) } ?: "未获取"
    return "输入 ${price(score.priceIn)} / 输出 ${price(score.priceOut)} ${currencyLabel(score.currency)} / 百万 tokens"
}

internal fun formatUnitPrice(value: Double?, currency: String?): String {
    if (value == null || !value.isFinite() || value < 0) return "未获取"
    val prefix = when (currency?.trim()?.uppercase(Locale.ROOT)) {
        "USD" -> "$"
        "CNY", "RMB" -> "¥"
        else -> currency?.trim()?.takeIf { it.isNotBlank() }?.let { "$it " } ?: ""
    }
    return prefix + String.format(Locale.US, "%.2f", value)
}

internal fun estimatePrice(score: ScoreDto, inputText: String, outputText: String): String {
    val input = inputText.trim().toDoubleOrNull()
    val output = outputText.trim().toDoubleOrNull()
    if (input == null || output == null || !input.isFinite() || !output.isFinite() || input < 0 || output < 0) {
        return "请输入非负有限数字，单位为百万 tokens"
    }
    fun valid(price: Double?) = price != null && price.isFinite() && price >= 0
    if (!valid(score.priceIn) || !valid(score.priceOut)) return "价格未获取完整，无法估算总价（缺失不按0计算）"
    if (score.currency.isNullOrBlank()) return "币种未提供，无法估算总价"
    val cost = input * score.priceIn!! + output * score.priceOut!!
    if (!cost.isFinite()) return "计算结果超出范围，请减小用量"
    return "约 ${String.format(Locale.US, "%.4f", cost)} ${currencyLabel(score.currency)}（仅按此来源单价估算）"
}

/** Stable reference, not the numerically largest result across unrelated benchmarks. */
internal fun primaryDetailScore(scores: List<ScoreDto>): ScoreDto? =
    scores.firstOrNull {
        it.boardSlug == "overall" && it.dimension != "usage" && it.score?.isFinite() == true
    } ?: scores.firstOrNull { it.dimension != "usage" && it.score?.isFinite() == true }

internal fun usageScore(score: ScoreDto): Boolean =
    score.dimension == "usage" || score.boardSlug == "openrouter-weekly-usage"

internal fun usageScoreValue(score: ScoreDto): String {
    val value = score.score?.takeIf { it.isFinite() }?.let {
        String.format(Locale.US, if (it == it.toLong().toDouble()) "%.0f" else "%.1f", it)
    } ?: return "使用量未获取"
    val unit = score.board?.metric?.unit?.takeIf { it.isNotBlank() } ?: "万亿 tokens/周"
    return "$value $unit"
}

internal fun abilityScores(scores: List<ScoreDto>): List<ScoreDto> = scores
    .filterNot { usageScore(it) || it.scoreType == "api_price" }
    .sortedWith(
        compareBy<ScoreDto>(
            { detailDimensionOrder(it.dimension) },
            { if (it.rank > 0) it.rank else Int.MAX_VALUE },
            { it.boardName },
        ),
    )

internal fun bestAbilityRank(scores: List<ScoreDto>): ScoreDto? = scores
    .filter { !usageScore(it) && it.rank > 0 }
    .minWithOrNull(compareBy<ScoreDto> { it.rank }.thenBy { it.boardName })

private fun detailDimensionOrder(value: String): Int = when (value.lowercase(Locale.ROOT)) {
    "overall" -> 0
    "agent" -> 1
    "coding" -> 2
    "reasoning" -> 3
    "math" -> 4
    "knowledge" -> 5
    "multimodal" -> 6
    "instruction" -> 7
    "analysis" -> 8
    "writing" -> 9
    "search" -> 10
    else -> 20
}

internal fun detailSpecifications(model: ModelDetailDto): List<Pair<String, String?>> = listOf(
    "上下文" to model.contextWindow?.takeIf { it.isNotBlank() },
    "参数" to model.paramsB?.takeIf { it.isFinite() && it > 0 }?.let { "$it B" },
    "许可" to model.license?.takeIf { it.isNotBlank() },
    "发布日期" to model.releaseDate?.takeIf { it.isNotBlank() },
)
