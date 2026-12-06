package com.ai.rankboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotSourcesTest {

    private val rawUrl = "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json"
    private val apiUrl = "https://api.github.com/repos/Aigooz/ai-rankboard/contents/leaderboards.json?ref=main"

    @Test fun apiContentsUrlNormalizesToRaw() {
        assertEquals(rawUrl, canonicalRawUrl(apiUrl))
        assertEquals(rawUrl, canonicalRawUrl(rawUrl))
    }

    @Test fun customUrlIsNeverRewrittenToMirrors() {
        val custom = "https://example.com/data/leaderboards.json"
        assertNull(canonicalRawUrl(custom))
        val candidates = snapshotSourceCandidates(custom)
        assertEquals(listOf(custom), candidates.map { it.url })
        assertEquals("自定义数据源", candidates.single().label)
    }

    @Test fun officialSourceProvidesMirrorsAndKeepsApiLast() {
        val candidates = snapshotSourceCandidates(apiUrl)
        assertEquals(rawUrl, candidates.first().url)
        assertTrue(candidates.first { it.host == "raw.githubusercontent.com" }.isManifestAuthority)
        assertTrue(candidates.last().isManifestAuthority)
        assertTrue(candidates.any { it.host == "gh-proxy.com" })
        assertTrue(candidates.any { it.host == "ghfast.top" })
        assertTrue(candidates.any { it.host == "cdn.jsdelivr.net" })
        assertEquals("GitHub API", candidates.last().label)
        assertTrue(
            candidates
                .filter { it.host != "raw.githubusercontent.com" && it.host != "api.github.com" }
                .none { it.isManifestAuthority },
        )
        // 每个入口都必须能推出自己的校验文件地址。
        candidates.forEach { candidate ->
            val hashUrl = snapshotHashUrl(candidate.url)
            val path = hashUrl.substringBefore('?').substringBefore('#')
            assertTrue(path.endsWith(".sha256"))
        }
    }

    @Test fun preferredHostMovesToFrontWithoutDroppingSources() {
        val baseline = snapshotSourceCandidates(rawUrl)
        val reordered = snapshotSourceCandidates(rawUrl, preferredHost = "gh-proxy.com")
        assertEquals("gh-proxy.com", reordered.first().host)
        assertEquals(baseline.map { it.url }.toSet(), reordered.map { it.url }.toSet())
    }

    @Test fun unknownPreferredHostIsIgnored() {
        val baseline = snapshotSourceCandidates(rawUrl)
        val reordered = snapshotSourceCandidates(rawUrl, preferredHost = "mirror.example.com")
        assertEquals(baseline.map { it.url }, reordered.map { it.url })
    }

    @Test fun hashUrlKeepsQueryAndFragment() {
        assertEquals(
            "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json.sha256",
            snapshotHashUrl(rawUrl),
        )
        assertEquals(
            "https://api.github.com/repos/o/r/contents/leaderboards.json.sha256?ref=dev#x",
            snapshotHashUrl("https://api.github.com/repos/o/r/contents/leaderboards.json?ref=dev#x"),
        )
    }

    @Test fun manifestUrlUsesJsonEndpointWithChecksumFallback() {
        assertEquals(
            "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.manifest.json",
            snapshotManifestUrl(rawUrl),
        )
        assertEquals(
            "https://api.github.com/repos/o/r/contents/leaderboards.manifest.json?ref=dev#x",
            snapshotManifestUrl("https://api.github.com/repos/o/r/contents/leaderboards.json?ref=dev#x"),
        )
        assertEquals(
            "https://api.github.com/repos/o/r/contents/leaderboards.manifest.json.sha256?ref=dev#x",
            snapshotManifestHashUrl("https://api.github.com/repos/o/r/contents/leaderboards.json?ref=dev#x"),
        )
    }

    @Test fun manifestRelativeDataUrlResolvesAgainstManifestWithoutChangingHost() {
        val manifestUrl = "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.manifest.json"
        assertEquals(
            "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json",
            resolveSnapshotManifestDataUrl(manifestUrl, "leaderboards.json"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json",
            resolveSnapshotManifestDataUrl(manifestUrl, null),
        )
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "https://evil.example/leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "http://raw.githubusercontent.com/leaderboards.json"))
    }

    @Test fun manifestDataUrlRejectsUnsafeUrlFormsAndHostChanges() {
        val manifestUrl = "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.manifest.json"
        val apiManifestUrl =
            "https://api.github.com/repos/Aigooz/ai-rankboard/contents/leaderboards.manifest.json?ref=main"

        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "//evil.example/leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "\\\\evil.example\\leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "http://raw.githubusercontent.com/leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "https://cdn.jsdelivr.net/leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl(manifestUrl, "https://user:pass@raw.githubusercontent.com/leaderboards.json"))
        assertNull(resolveSnapshotManifestDataUrl("https://user@raw.githubusercontent.com/a/b/leaderboards.manifest.json", null))
        assertEquals(
            "https://api.github.com/repos/Aigooz/ai-rankboard/contents/leaderboards.json?ref=main",
            resolveSnapshotManifestDataUrl(apiManifestUrl, "leaderboards.json"),
        )
        assertNull(resolveSnapshotManifestDataUrl(
            apiManifestUrl,
            "https://api.github.com/repos/evil/repo/contents/leaderboards.json?ref=main",
        ))
        assertNull(resolveSnapshotManifestDataUrl(apiManifestUrl, "//api.github.com/repos/evil/repo/contents/x"))
    }

    @Test fun customManifestAuthorityStaysOnConfiguredOrigin() {
        val custom = "https://example.com/data/leaderboards.json"
        val source = snapshotSourceCandidates(custom).single()

        assertTrue(source.isManifestAuthority)
        assertEquals("example.com", source.host)
    }

    @Test fun skipDownloadOnlyWhenHashMatches() {
        val hash = "ABCDEF".repeat(10) + "ABCD"
        assertTrue(shouldSkipSnapshotDownload(hash, hash.lowercase()))
        assertFalse(shouldSkipSnapshotDownload(hash, "0".repeat(64)))
        assertFalse(shouldSkipSnapshotDownload(null, hash))
        assertFalse(shouldSkipSnapshotDownload(hash, null))
        assertFalse(shouldSkipSnapshotDownload("  ", "  "))
    }

    @Test fun malformedHashIsRejected() {
        assertFalse(isSha256("1234"))
        assertFalse(isSha256("z".repeat(64)))
        assertTrue(isSha256("a".repeat(64)))
    }

    @Test fun cacheBustPreservesQueryAndFragment() {
        assertEquals(
            "https://example.com/data.json?ref=main&sync=123#part",
            withCacheBust("https://example.com/data.json?ref=main#part", 123),
        )
        assertEquals(
            "https://example.com/data.json?sync=123",
            withCacheBust("https://example.com/data.json", 123),
        )
    }

    @Test fun blankConfigurationYieldsNoCandidates() {
        assertTrue(snapshotSourceCandidates("   ").isEmpty())
    }

    @Test fun snapshotSourcesRequireSafeHttps() {
        assertTrue(snapshotSourceCandidates("http://example.com/leaderboards.json").isEmpty())
        assertTrue(snapshotSourceCandidates("https://user:pass@example.com/leaderboards.json").isEmpty())
        assertNotNull(snapshotSourceUrlError("http://example.com/leaderboards.json"))
        assertNull(snapshotSourceUrlError("https://example.com/leaderboards.json"))
    }

    @Test fun sourceIdentitySeparatesRevisionNamespaces() {
        assertEquals(
            "https://example.com/data/leaderboards.json?ref=main",
            snapshotSourceIdentity("https://example.com/data/leaderboards.json?ref=main#section"),
        )
        assertFalse(
            snapshotSourceIdentity("https://a.example/data.json") ==
                snapshotSourceIdentity("https://b.example/data.json"),
        )
    }
}
