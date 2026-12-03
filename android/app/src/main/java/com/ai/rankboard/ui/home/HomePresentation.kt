package com.ai.rankboard.ui.home

internal fun overviewRankLabel(rank: Int): String =
    if (rank > 0) "#$rank" else "未提供"

internal fun releaseDateLabel(releaseDate: String?): String {
    val date = releaseDate?.trim().orEmpty()
    return if (date.length >= 10 && date.take(10).matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
        "发布 ${date.take(10)}"
    } else {
        "发布日期待核实"
    }
}
