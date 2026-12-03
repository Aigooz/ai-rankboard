package com.ai.rankboard.data

import com.ai.rankboard.ui.devices.chipCarriers
import com.ai.rankboard.ui.devices.collectHardwareReviews
import com.ai.rankboard.ui.devices.hardwareSpecText
import com.ai.rankboard.ui.devices.hasHardwareContent
import com.ai.rankboard.ui.devices.phoneBatteryText
import com.ai.rankboard.ui.devices.productOffers
import com.ai.rankboard.ui.devices.productsFor
import com.ai.rankboard.ui.devices.upcomingSignalsFor
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareSnapshotTest {
    private fun bundledSnapshot(): Snapshot {
        val asset = java.io.File("src/main/assets/leaderboards.json").takeIf { it.isFile }
            ?: java.io.File("app/src/main/assets/leaderboards.json")
        return Gson().fromJson(asset.readText(), Snapshot::class.java)
    }

    @Test
    fun bundledHardwareCatalogParsesMixedValuesAndProvenance() {
        val hardware = bundledSnapshot().hardware
        assertNotNull(hardware)
        requireNotNull(hardware)

        assertEquals(2, hardware.version)
        assertEquals(11, hardware.products.size)
        assertEquals(8, hardware.products.count { it.kind == "phone" })
        assertEquals(3, hardware.products.count { it.kind == "chip" })
        assertEquals(222, hardware.dataStatus.curatedClaims)
        assertEquals(9, hardware.dataStatus.officialSources)
        assertEquals(6, hardware.dataStatus.linkOnlySources)
        assertEquals(4, hardware.reviews.size)
        assertEquals(16, hardware.offers.size)
        assertEquals(15, hardware.sources.size)
        assertEquals(4, hardware.upcomingSignals.signals.size)
        assertEquals(11, hardware.upcomingSignals.sources.size)
        assertTrue(hardware.upcomingSignals.status in setOf("live", "degraded"))

        val iphone = hardware.resolvedSpecsByProduct.getValue("iphone-17-pro")
        assertEquals("6.3 英寸", hardwareSpecText(iphone["display_size"]))
        assertEquals("超视网膜 XDR OLED", hardwareSpecText(iphone["display_type"]))
        assertEquals("视频续航 31 小时", phoneBatteryText(iphone))
        assertTrue(iphone.values.count { it.status == "verified" } >= 20)

        val chipSpecs = hardware.resolvedSpecsByProduct.getValue("apple-a19-pro")
        assertTrue(chipSpecs.values.any {
            it.value != null && (it.value.isJsonPrimitive || it.value.isJsonNull)
        })
    }

    @Test
    fun phoneAndChipCatalogExposeRetailAndThirdPartyEntries() {
        val hardware = requireNotNull(bundledSnapshot().hardware)
        val phones = productsFor(hardware, "phone", "iPhone")
        assertEquals(listOf("iphone-17-pro"), phones.map { it.slug })
        assertTrue(productsFor(hardware, "phone", "A19").any { it.slug == "iphone-17-pro" })

        val offers = productOffers(hardware, "iphone-17-pro")
        assertEquals(setOf("jd", "taobao"), offers.mapNotNull { it.channelId }.toSet())
        assertTrue(offers.all { it.price == null })

        val chip = hardware.products.first { it.slug == "apple-a19-pro" }
        assertEquals(
            setOf("iphone-17-pro"),
            chipCarriers(chip, hardware.products).map { it.slug }.toSet(),
        )

        val reviewSourceIds = collectHardwareReviews(hardware).mapNotNull { it.sourceId }.toSet()
        assertTrue(reviewSourceIds.containsAll(setOf("antutu", "dxomark", "socpk", "geekerwan")))
    }

    @Test
    fun oldSnapshotWithoutHardwareRemainsCompatible() {
        val snapshot = Gson().fromJson(
            """{"schemaVersion":3,"generatedAt":"2026-01-01T00:00:00Z","boards":[]}""",
            Snapshot::class.java,
        )
        assertEquals(null, snapshot.hardware)
    }

    @Test
    fun oldHardwareCatalogWithoutSignalsParsesAsUnavailable() {
        val snapshot = Gson().fromJson(
            """{"schemaVersion":3,"hardware":{"version":2,"products":[],"sources":[]}}""",
            Snapshot::class.java,
        )
        val hardware = requireNotNull(snapshot.hardware)
        assertEquals("unavailable", hardware.upcomingSignals.status)
        assertTrue(hardware.upcomingSignals.signals.isEmpty())
        assertTrue(hardware.upcomingSignals.sources.isEmpty())
        assertTrue(!hasHardwareContent(hardware))
    }

    @Test
    fun signalsOnlyHardwareCatalogIsStillVisibleAndSearchable() {
        val hardware = Gson().fromJson(
            """
            {
              "version": 2,
              "products": [],
              "sources": [],
              "upcomingSignals": {
                "status": "live",
                "signals": [{
                  "id": "signal-1",
                  "sourceId": "gsmarena",
                  "sourceName": "GSMArena",
                  "sourceUrl": "https://www.gsmarena.com/",
                  "sourceKind": "news_media",
                  "sourceTier": "S2",
                  "title": "Galaxy S27 Ultra camera leak",
                  "url": "https://www.gsmarena.com/galaxy-s27",
                  "publishedAt": "2026-11-28T08:00:00+00:00",
                  "evidenceLevel": "rumor",
                  "brand": "Samsung",
                  "productHint": "Galaxy S27 Ultra",
                  "category": "phone",
                  "freshness": "recent"
                }],
                "sources": []
              }
            }
            """.trimIndent(),
            HardwareSnapshotDto::class.java,
        )
        assertTrue(hasHardwareContent(hardware))
        assertEquals(
            listOf("signal-1"),
            upcomingSignalsFor(hardware.upcomingSignals, "三星").map { it.id },
        )
        assertEquals(
            listOf("signal-1"),
            upcomingSignalsFor(hardware.upcomingSignals, "gsmarena").map { it.id },
        )
        assertTrue(upcomingSignalsFor(hardware.upcomingSignals, "Pixel").isEmpty())
    }
}
