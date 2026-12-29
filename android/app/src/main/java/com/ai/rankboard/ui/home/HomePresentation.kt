package com.ai.rankboard.ui.home

internal const val OVERVIEW_PREVIEW_SIZE = 5

internal fun overviewRankLabel(rank: Int): String =
    if (rank > 0) "#$rank" else "未提供"

internal fun loadedProgressLabel(shown: Int, total: Int): String = when {
    total <= 0 -> "暂无结果"
    shown <= 0 -> "0 / $total"
    shown >= total -> "全部 $total 个"
    else -> "已显示 $shown / $total"
}

internal fun releaseDateLabel(releaseDate: String?): String {
    val date = releaseDate?.trim().orEmpty()
    return if (date.length >= 10 && date.take(10).matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
        date.take(10)
    } else {
        "发布日期待核实"
    }
}

/**
 * Upstream labels frequently carry a redundant "Vendor: " prefix, e.g.
 * "DeepSeek: DeepSeek V4.1 Flash 1017". Strip it when it matches the entry's
 * vendor so rows read "DeepSeek V4.1 Flash 1017" instead of duplicating it.
 */
internal fun stripVendorPrefix(displayName: String, vendor: String?): String {
    val name = displayName.trim()
    val vendorName = vendor?.trim().orEmpty()
    if (vendorName.isEmpty()) return name
    for (separator in listOf(":", "：")) {
        val prefix = "$vendorName$separator"
        if (name.startsWith(prefix, ignoreCase = true)) {
            val stripped = name.substring(prefix.length).trim()
            if (stripped.isNotEmpty()) return stripped
        }
    }
    return name
}
