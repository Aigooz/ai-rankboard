package com.ai.rankboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.time.Instant

class SnapshotStoreFreshnessTest {
    @Test
    fun `snapshot older than interval is not fresh`() {
        val now = Instant.parse("2026-10-05T12:00:00Z")
        val generatedAt = "2026-10-04T11:00:00Z"

        assertFalse(SnapshotStore.isSnapshotFresh(generatedAt, 24, now))
    }

    @Test
    fun `snapshot inside interval is fresh`() {
        val now = Instant.parse("2026-10-05T12:00:00Z")
        val generatedAt = "2026-10-05T01:00:00Z"

        assertTrue(SnapshotStore.isSnapshotFresh(generatedAt, 24, now))
        assertTrue(SnapshotStore.isSnapshotFresh(generatedAt, 168, now))
    }

    @Test
    fun `invalid generated time is not fresh`() {
        val now = Instant.parse("2026-10-05T12:00:00Z")

        assertFalse(SnapshotStore.isSnapshotFresh("", 24, now))
        assertFalse(SnapshotStore.isSnapshotFresh("not-a-date", 24, now))
    }

    @Test
    fun `check due uses last check time rather than snapshot timestamp`() {
        val hour = 60L * 60L * 1000L

        assertTrue(SnapshotStore.isCheckDue(0L, 6, nowMillis = 1_000L))
        assertFalse(SnapshotStore.isCheckDue(1_000L, 6, nowMillis = 1_000L + 5 * hour))
        assertTrue(SnapshotStore.isCheckDue(1_000L, 6, nowMillis = 1_000L + 6 * hour))
    }

    @Test
    fun `failed sync can record an attempt for foreground and scheduled throttling`() {
        assertTrue(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.UPDATED))
        assertTrue(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.UP_TO_DATE))
        assertFalse(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.ERROR))
        assertTrue(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.ERROR, recordFailure = true))
        assertFalse(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.SKIPPED))
        assertFalse(SnapshotStore.shouldRecordCheckTime(SnapshotUpdateStatus.SKIPPED, recordFailure = true))
    }

    @Test
    fun `foreground check is throttled at fifteen minutes`() {
        val now = 1_000_000L
        val minute = 60_000L

        assertTrue(SnapshotStore.isForegroundCheckDue(0L, now))
        assertFalse(SnapshotStore.isForegroundCheckDue(now - 14 * minute, now))
        assertTrue(SnapshotStore.isForegroundCheckDue(now - 15 * minute, now))
    }

    @Test
    fun `clock rollback does not suppress scheduled or foreground checks`() {
        val now = 1_000_000L
        val future = now + 60L * 60L * 1000L

        assertTrue(SnapshotStore.isCheckDue(future, 6, nowMillis = now))
        assertTrue(SnapshotStore.isForegroundCheckDue(future, now))
    }

    @Test
    fun `scheduled interval is clamped to supported bounds`() {
        assertEquals(1, SnapshotStore.scheduledIntervalHours(0))
        assertEquals(1, SnapshotStore.scheduledIntervalHours(1))
        assertEquals(168, SnapshotStore.scheduledIntervalHours(168))
        assertEquals(168, SnapshotStore.scheduledIntervalHours(169))
    }

    @Test
    fun `scheduled due requires both interval and minimum throttle`() {
        val hour = 60L * 60L * 1000L
        val checkedAt = 10_000L

        assertFalse(SnapshotStore.isCheckDue(checkedAt, 1, checkedAt + hour - 1, minIntervalMinutes = 120))
        assertTrue(SnapshotStore.isCheckDue(checkedAt, 1, checkedAt + 2 * hour, minIntervalMinutes = 120))
        assertFalse(SnapshotStore.isCheckDue(checkedAt, 6, checkedAt + hour, minIntervalMinutes = 0))
    }

    @Test
    fun `older revision is rejected before generation time fallback`() {
        assertTrue(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = 4L,
            incomingGeneratedAt = "2026-11-28T12:00:00+08:00",
            currentRevision = 5L,
            currentGeneratedAt = "2026-11-27T12:00:00+08:00",
            allowOlder = false,
        ))
        assertFalse(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = 6L,
            incomingGeneratedAt = "2026-11-27T12:00:00+08:00",
            currentRevision = 5L,
            currentGeneratedAt = "2026-11-28T12:00:00+08:00",
            allowOlder = false,
        ))
        assertTrue(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = null,
            incomingGeneratedAt = "2026-11-27T12:00:00+08:00",
            currentRevision = null,
            currentGeneratedAt = "2026-11-28T12:00:00+08:00",
            allowOlder = false,
        ))
    }

    @Test
    fun `manifest json accepts camel and snake case metadata`() {
        val hash = "a".repeat(64)
        val camel = SnapshotStore.parseSnapshotManifest(
            """{"schemaVersion":1,"revision":42,"dataSha256":"$hash","generatedAt":"2026-11-28T12:00:00+08:00","dataUrl":"leaderboards.json"}""".trimIndent(),
        )
        val snake = SnapshotStore.parseSnapshotManifest(
            """{"schema_version":1,"revision":42,"data_sha256":"$hash","generated_at":"2026-11-28T12:00:00+08:00","data_url":"./leaderboards.json"}""".trimIndent(),
        )

        assertEquals(hash, camel?.dataSha256)
        assertEquals(42L, camel?.revision)
        assertEquals("leaderboards.json", camel?.dataUrl)
        assertEquals(hash, snake?.dataSha256)
        assertEquals("./leaderboards.json", snake?.dataUrl)
        assertNull(SnapshotStore.parseSnapshotManifest(
            """{"schemaVersion":2,"dataSha256":"$hash","revision":42}""".trimIndent(),
        ))
    }

    @Test
    fun `manifest matching never relies on generated time alone`() {
        val hash = "c".repeat(64)

        assertFalse(snapshotManifestMatches(
            dataSha256 = hash,
            revision = 7L,
            currentHash = "d".repeat(64),
            currentRevision = 7L,
        ))
        assertFalse(snapshotManifestMatches(
            dataSha256 = hash,
            revision = 8L,
            currentHash = hash,
            currentRevision = 7L,
        ))
        assertTrue(snapshotManifestMatches(
            dataSha256 = hash,
            revision = 7L,
            currentHash = hash,
            currentRevision = 7L,
        ))
        assertTrue(snapshotManifestMatches(
            dataSha256 = hash,
            revision = null,
            currentHash = hash,
            currentRevision = null,
        ))
        assertFalse(snapshotManifestMatches(
            dataSha256 = hash,
            revision = null,
            currentHash = hash,
            currentRevision = 7L,
        ))
    }

    @Test
    fun `manifest parser rejects invalid revisions`() {
        val hash = "e".repeat(64)

        listOf("0", "-1", "9223372036854775808", "1.5", "not-a-number").forEach { revision ->
            assertNull(
                SnapshotStore.parseSnapshotManifest(
                    """{"schemaVersion":1,"revision":"$revision","dataSha256":"$hash"}""",
                ),
            )
        }
        assertEquals(
            Long.MAX_VALUE,
            SnapshotStore.parseSnapshotManifest(
                """{"schemaVersion":1,"revision":${Long.MAX_VALUE},"dataSha256":"$hash"}""",
            )?.revision,
        )
    }

    @Test
    fun `github contents envelope is decoded before manifest parsing`() {
        val hash = "f".repeat(64)
        val manifest = """{"schemaVersion":1,"revision":9,"dataSha256":"$hash","dataUrl":"leaderboards.json"}"""
        val encoded = Base64.getEncoder().encodeToString(manifest.toByteArray())
        val envelope = """{"content":"${encoded.chunked(32).joinToString("\\n")}","encoding":"base64"}"""

        assertEquals(9L, SnapshotStore.parseSnapshotManifestResponse(envelope)?.revision)
        assertEquals(hash, SnapshotStore.parseSnapshotManifestResponse(manifest)?.dataSha256)
        assertNull(SnapshotStore.parseSnapshotManifestResponse(
            """{"content":"$encoded","encoding":"gzip"}""",
        ))
    }

    @Test
    fun `payload revision must agree with manifest when authenticated`() {
        assertTrue(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = 12L,
            manifestRevision = 12L,
            requireManifestMatch = true,
        ))
        assertFalse(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = 11L,
            manifestRevision = 12L,
            requireManifestMatch = true,
        ))
        assertFalse(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = 0L,
            manifestRevision = 12L,
            requireManifestMatch = true,
        ))
        assertFalse(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = 12L,
            manifestRevision = 0L,
            requireManifestMatch = true,
        ))
        assertFalse(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = null,
            manifestRevision = 12L,
            requireManifestMatch = true,
        ))
        assertFalse(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = null,
            manifestRevision = null,
            requireManifestMatch = true,
            requirePayloadRevision = false,
        ))
        assertTrue(snapshotPayloadRevisionMatchesManifest(
            payloadRevision = null,
            manifestRevision = 12L,
            requireManifestMatch = false,
        ))
    }

    @Test
    fun `revision-bearing cache cannot accept unversioned legacy payload`() {
        assertTrue(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = null,
            incomingGeneratedAt = "2026-11-29T12:00:00+08:00",
            currentRevision = 9L,
            currentGeneratedAt = "2026-11-28T12:00:00+08:00",
            allowOlder = false,
        ))
        assertTrue(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = 0L,
            incomingGeneratedAt = "2026-11-29T12:00:00+08:00",
            currentRevision = 9L,
            currentGeneratedAt = "2026-11-28T12:00:00+08:00",
            allowOlder = false,
        ))
    }

    @Test
    fun `revision comparison is disabled when switching snapshot source`() {
        assertFalse(SnapshotStore.shouldRejectSnapshotRevision(
            incomingRevision = 2L,
            incomingGeneratedAt = "2026-12-01T00:00:00Z",
            currentRevision = 99L,
            currentGeneratedAt = "2026-12-06T00:00:00Z",
            allowOlder = false,
            sameSource = false,
        ))
    }

    @Test
    fun `legacy checksum file remains a valid hash source`() {
        val hash = "b".repeat(64)
        val manifest = SnapshotStore.parseSnapshotManifest("$hash  leaderboards.json")

        assertEquals(hash, manifest?.dataSha256)
        assertNull(manifest?.revision)
    }
}
