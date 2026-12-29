package com.ai.rankboard.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreColorTest {
    @Test
    fun normalizedScoreUsesBoardRangeInsteadOfAbsoluteScale() {
        assertEquals(0f, normalizedScoreRatio(900.0, 900.0, 4000.0))
        assertEquals(1f, normalizedScoreRatio(4000.0, 900.0, 4000.0))
        assertEquals(0.5f, normalizedScoreRatio(2450.0, 900.0, 4000.0))
    }

    @Test
    fun lowScoreReadsRedAndHighScoreReadsGreen() {
        val low = scoreGradientColor(0f, dark = true)
        val high = scoreGradientColor(1f, dark = true)

        assertTrue("low score should lean red", low.red > low.green)
        assertTrue("high score should lean green", high.green > high.red)
    }

    @Test
    fun midpointBlendsTowardAmberInsteadOfBrown() {
        val mid = scoreGradientColor(0.5f, dark = true)

        // Amber keeps both red and green high; a plain red->green lerp would
        // leave green low at the midpoint.
        assertTrue("mid score should keep red high", mid.red > 0.6f)
        assertTrue("mid score should keep green high", mid.green > 0.6f)
    }
}
