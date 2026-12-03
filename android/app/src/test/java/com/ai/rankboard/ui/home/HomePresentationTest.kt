package com.ai.rankboard.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomePresentationTest {
    @Test
    fun `overview keeps original board ranks after filtering`() {
        assertEquals(listOf("#3", "#9", "#13"), listOf(3, 9, 13).map(::overviewRankLabel))
        assertEquals("#1", overviewRankLabel(1))
    }

    @Test
    fun `missing rank never becomes a first place label`() {
        assertEquals("未提供", overviewRankLabel(0))
        assertEquals("未提供", overviewRankLabel(-1))
    }

    @Test
    fun `release date label is explicit and never uses raw placeholder`() {
        assertEquals("发布 2026-11-16", releaseDateLabel("2026-11-16"))
        assertEquals("发布 2026-11-16", releaseDateLabel("2026-11-16T08:00:00+08:00"))
        assertEquals("发布日期待核实", releaseDateLabel(null))
        assertEquals("发布日期待核实", releaseDateLabel(""))
        assertEquals("发布日期待核实", releaseDateLabel("日期未提供"))
        assertEquals("发布日期待核实", releaseDateLabel("2026-11"))
    }
}
