package com.ai.rankboard.ui.devices

import com.ai.rankboard.data.Snapshot
import com.google.gson.Gson
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingSignalPresentationTest {
    @Test
    fun upcomingSignalsParseWithAttributionAndPolicy() {
        val hardware = requireNotNull(
            Gson().fromJson(upcomingJson, Snapshot::class.java).hardware,
        )
        val upcoming = hardware.upcomingSignals

        assertEquals(1, upcoming.version)
        assertEquals("degraded", upcoming.status)
        assertEquals("2026-11-28T12:00:00+00:00", upcoming.observedAt)
        assertEquals(1, upcoming.signals.size)
        assertEquals(1, upcoming.sources.size)

        val signal = upcoming.signals.single()
        assertEquals("Samsung", signal.brand)
        assertEquals("Galaxy S27", signal.productHint)
        assertEquals("rumor", signal.evidenceLevel)
        assertEquals("recent", signal.freshness)
        assertEquals("https://example.com/story", signal.url)

        val source = upcoming.sources.single()
        assertEquals("https://example.com/feed", source.feedUrl)
        assertEquals("error", source.status)
        assertEquals("timeout", source.error)

        assertTrue(upcoming.policy.attributionRequired)
        assertFalse(upcoming.policy.specsFromSignals)
        assertFalse(upcoming.policy.releaseDatesInferred)
    }

    @Test
    fun missingRadarObjectUsesUnavailableDefaults() {
        val hardware = requireNotNull(
            Gson().fromJson("""{"hardware":{"version":2}}""", Snapshot::class.java).hardware,
        )
        val upcoming = hardware.upcomingSignals

        assertEquals("unavailable", upcoming.status)
        assertTrue(upcoming.signals.isEmpty())
        assertTrue(upcoming.sources.isEmpty())
        assertFalse(upcoming.policy.attributionRequired)
    }

    @Test
    fun labelsAndWindowStayExplicit() {
        assertEquals("传闻", upcomingEvidenceLabel("rumor"))
        assertEquals("媒体报道", upcomingEvidenceLabel("reported"))
        assertEquals("官方预告", upcomingEvidenceLabel("teased"))
        assertEquals("官方公布", upcomingEvidenceLabel("announced"))
        assertEquals("缓存信号", upcomingFreshnessLabel("stale"))
        assertEquals("部分来源异常", upcomingRadarStatusLabel("degraded"))

        assertEquals("官方未公布", upcomingExpectedWindowText(null))
        assertEquals("官方未公布", upcomingExpectedWindowText("  "))
        assertEquals("September 2026", upcomingExpectedWindowText(" September 2026 "))

        val now = Instant.parse("2026-11-28T12:00:00Z")
        assertEquals(
            "3 小时前",
            upcomingPublicationAgeLabel("2026-11-28T09:00:00Z", now),
        )
        assertEquals(
            "2 天前",
            upcomingPublicationAgeLabel("2026-11-26T09:00:00Z", now),
        )
        assertEquals(
            "2026-11-28",
            upcomingPublicationDateLabel("2026-11-28T09:00:00+00:00"),
        )
    }

    @Test
    fun radarLinksRequireCleanHttpsUrls() {
        assertEquals(
            "https://www.example.com/story?q=1",
            safeUpcomingUrl("  https://www.example.com/story?q=1  "),
        )
        listOf(
            "http://example.com/story",
            "javascript:alert(1)",
            "intent://example.com/story",
            "file:///tmp/story",
            "//example.com/story",
            "https://user:password@example.com/story",
            "https:///story",
            "https://example.com/bad path",
            "https:\\\\example.com\\story",
            "https://example.com/\u0000",
            null,
        ).forEach { unsafe ->
            assertNull(unsafe, safeUpcomingUrl(unsafe))
        }
    }

    private val upcomingJson = """
        {
          "hardware": {
            "version": 2,
            "upcomingSignals": {
              "version": 1,
              "generatedAt": "2026-11-28T12:00:00+00:00",
              "observedAt": "2026-11-28T12:00:00+00:00",
              "status": "degraded",
              "signals": [{
                "id": "signal-1",
                "sourceId": "example-feed",
                "sourceName": "Example Feed",
                "sourceUrl": "https://example.com/",
                "sourceKind": "news_media",
                "sourceTier": "S2",
                "title": "Galaxy S27 report",
                "url": "https://example.com/story",
                "publishedAt": "2026-11-28T09:00:00+00:00",
                "fetchedAt": "2026-11-28T10:00:00+00:00",
                "evidenceLevel": "rumor",
                "brand": "Samsung",
                "productHint": "Galaxy S27",
                "category": "phone",
                "expectedWindow": null,
                "expiresAt": "2026-11-30T09:00:00+00:00",
                "freshness": "recent"
              }],
              "sources": [{
                "id": "example-feed",
                "name": "Example Feed",
                "url": "https://example.com/",
                "feedUrl": "https://example.com/feed",
                "kind": "news_media",
                "tier": "S2",
                "status": "error",
                "checkedAt": "2026-11-28T12:00:00+00:00",
                "lastSuccessAt": "2026-11-28T10:00:00+00:00",
                "itemCount": 0,
                "error": "timeout"
              }],
              "policy": {
                "rumorHours": 48,
                "reportedHours": 72,
                "teasedHours": 720,
                "announcedHours": 2160,
                "staleGraceHours": 24,
                "specsFromSignals": false,
                "releaseDatesInferred": false,
                "attributionRequired": true
              }
            }
          }
        }
    """.trimIndent()
}
