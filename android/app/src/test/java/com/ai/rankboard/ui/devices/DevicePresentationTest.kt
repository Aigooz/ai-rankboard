package com.ai.rankboard.ui.devices

import com.ai.rankboard.data.HardwareSpecDto
import com.ai.rankboard.data.HardwareUpcomingDto
import com.ai.rankboard.data.HardwareUpcomingSignalDto
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePresentationTest {
    @Test
    fun mixedJsonValuesKeepReadableFormatting() {
        val numeric = HardwareSpecDto(
            fieldKey = "weight",
            value = JsonParser.parseString("204"),
            unit = "克",
            status = "verified",
        )
        val text = HardwareSpecDto(
            fieldKey = "display_type",
            value = JsonParser.parseString("\"OLED\""),
            status = "verified",
        )
        assertEquals("204 克", hardwareSpecText(numeric))
        assertEquals("OLED", hardwareSpecText(text))
    }

    @Test
    fun missingAndConflictedSpecsNeverLeakUnverifiedMainValue() {
        assertEquals("未获取", hardwareSpecText(null))
        val conflicted = HardwareSpecDto(
            value = JsonParser.parseString("999"),
            unit = "瓦",
            status = "conflicted",
        )
        assertEquals("存在冲突", hardwareSpecText(conflicted))
    }

    @Test
    fun batteryLifeIsAnExplicitFallbackForPhonesWithoutCapacity() {
        val specs = mapOf(
            "battery_life" to HardwareSpecDto(
                fieldKey = "battery_life",
                label = "视频播放最长续航",
                value = JsonParser.parseString("31"),
                unit = "小时",
                status = "verified",
            ),
        )
        assertEquals("视频续航 31 小时", phoneBatteryText(specs))
    }

    @Test
    fun fieldOrderPutsCoreHardwareFactsFirst() {
        val specs = mapOf(
            "rear_camera" to HardwareSpecDto(label = "后置摄像头"),
            "display_size" to HardwareSpecDto(label = "显示屏尺寸"),
            "soc" to HardwareSpecDto(label = "芯片"),
        )
        assertEquals(listOf("display_size", "soc"), sortedHardwareSpecs(specs).take(2).map { it.first })
        assertTrue(sortedHardwareSpecs(specs).last().first == "rear_camera")
    }

    @Test
    fun upcomingSearchCoversProductBrandAndPublisherButRejectsUnrelatedText() {
        val upcoming = HardwareUpcomingDto(
            status = "live",
            signals = listOf(
                HardwareUpcomingSignalDto(
                    id = "iphone",
                    sourceName = "Google Pixel Blog",
                    title = "iPhone 18 production reportedly delayed",
                    brand = "Apple",
                    productHint = "iPhone 18",
                    category = "phone",
                ),
                HardwareUpcomingSignalDto(
                    id = "galaxy",
                    sourceName = "GSMArena",
                    title = "Galaxy S27 Ultra camera leak",
                    brand = "Samsung",
                    productHint = "Galaxy S27 Ultra",
                    category = "phone",
                ),
            ),
        )
        assertEquals(listOf("iphone"), upcomingSignalsFor(upcoming, "iphone18").map { it.id })
        assertEquals(listOf("iphone"), upcomingSignalsFor(upcoming, "Google Pixel").map { it.id })
        assertEquals(listOf("galaxy"), upcomingSignalsFor(upcoming, "三星").map { it.id })
        assertTrue(upcomingSignalsFor(upcoming, "unrelated").isEmpty())
    }
}
