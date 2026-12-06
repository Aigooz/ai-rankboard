package com.ai.rankboard.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeNetworkTest {
    @Test
    fun acceptsSafeHttpsAndRejectsDowngradesOrCredentials() {
        assertTrue(isSafeHttpsUrl("https://example.com/data.json"))
        assertTrue(isSafeHttpsUrl("https://localhost:8443/data.json"))
        assertFalse(isSafeHttpsUrl("http://example.com/data.json"))
        assertFalse(isSafeHttpsUrl("https://user:pass@example.com/data.json"))

        assertEquals(
            "https://cdn.example.com/file.json",
            resolveSafeRedirectUrl("https://example.com/start", "https://cdn.example.com/file.json"),
        )
        assertEquals(
            "https://example.com/next",
            resolveSafeRedirectUrl("https://example.com/start", "/next"),
        )
        assertNull(resolveSafeRedirectUrl("https://example.com/start", "http://example.com/next"))
        assertNull(resolveSafeRedirectUrl("https://example.com/start", "https://user@example.com/next"))
    }

    @Test
    fun rejectsKnownAndUnknownLengthBodiesAtTheHardLimit() {
        assertThrows(ResponseTooLargeException::class.java) {
            readLimitedBytes(ByteArrayInputStream(ByteArray(0)), maxBytes = 4, declaredLength = 5)
        }
        assertThrows(ResponseTooLargeException::class.java) {
            readLimitedBytes(ByteArrayInputStream(ByteArray(9)), maxBytes = 8)
        }
        assertEquals(
            8,
            readLimitedBytes(ByteArrayInputStream(ByteArray(8)), maxBytes = 8).size,
        )
    }

    @Test
    fun gzipExpansionIsMeasuredAfterDecompression() {
        val compressed = ByteArrayOutputStream().also { bytes ->
            GZIPOutputStream(bytes).use { gzip -> gzip.write(ByteArray(128 * 1024)) }
        }.toByteArray()
        val inflated = GZIPInputStream(ByteArrayInputStream(compressed))

        assertThrows(ResponseTooLargeException::class.java) {
            readLimitedBytes(inflated, maxBytes = 16 * 1024)
        }
    }

    @Test
    fun retryClassificationSeparatesTransientAndPermanentFailures() {
        assertTrue(isRetryableHttpStatus(408))
        assertTrue(isRetryableHttpStatus(429))
        assertTrue(isRetryableHttpStatus(503))
        assertFalse(isRetryableHttpStatus(404))
        assertFalse(isRetryableHttpStatus(400))
        assertTrue(isRetryableNetworkFailure(HttpStatusException(502, "https://example.com")))
        assertFalse(isRetryableNetworkFailure(HttpStatusException(404, "https://example.com")))
        assertFalse(isRetryableNetworkFailure(ResponseTooLargeException(1024)))
        assertTrue(isRetryableNetworkFailure(RetryableProbeException("offline")))
    }
}
