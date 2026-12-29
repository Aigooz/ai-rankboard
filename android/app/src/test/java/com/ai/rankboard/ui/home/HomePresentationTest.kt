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
    fun `progress reports preview and complete ranges without implying all rows are visible`() {
        assertEquals("暂无结果", loadedProgressLabel(0, 0))
        assertEquals("已显示 5 / 427", loadedProgressLabel(5, 427))
        assertEquals("全部 427 个", loadedProgressLabel(427, 427))
    }

    @Test
    fun `release date is shown directly without a redundant prefix`() {
        assertEquals("2026-11-16", releaseDateLabel("2026-11-16"))
        assertEquals("2026-11-16", releaseDateLabel("2026-11-16T08:00:00+08:00"))
        assertEquals("发布日期待核实", releaseDateLabel(null))
        assertEquals("发布日期待核实", releaseDateLabel(""))
        assertEquals("发布日期待核实", releaseDateLabel("日期未提供"))
        assertEquals("发布日期待核实", releaseDateLabel("2026-11"))
    }

    @Test
    fun `redundant vendor prefix is stripped from display names`() {
        assertEquals(
            "DeepSeek V4.1 Flash 1017 (batch)",
            stripVendorPrefix("DeepSeek: DeepSeek V4.1 Flash 1017 (batch)", "DeepSeek"),
        )
        // Full-width colon variant.
        assertEquals(
            "GPT-6.2 Astra",
            stripVendorPrefix("OpenAI：GPT-6.2 Astra", "OpenAI"),
        )
        // Names without a vendor prefix are untouched.
        assertEquals("Claude Fable 5.2", stripVendorPrefix("Claude Fable 5.2", "Anthropic"))
        // Non-matching vendor never strips.
        assertEquals("Gemini 4 Neon", stripVendorPrefix("Gemini 4 Neon", ""))
    }
}
