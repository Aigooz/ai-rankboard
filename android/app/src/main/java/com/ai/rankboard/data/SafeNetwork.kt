package com.ai.rankboard.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

internal const val MAX_SNAPSHOT_RESPONSE_BYTES = 24L * 1024L * 1024L
internal const val MAX_SNAPSHOT_METADATA_BYTES = 512L * 1024L
internal const val MAX_RELAY_RESPONSE_BYTES = 4L * 1024L * 1024L
internal const val MAX_APP_UPDATE_MANIFEST_BYTES = 512L * 1024L
internal const val MAX_APK_BYTES = 300L * 1024L * 1024L
internal const val MAX_HTTPS_REDIRECTS = 5

internal open class NonRetryableNetworkException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

internal class UnsafeHttpsUrlException(message: String) : NonRetryableNetworkException(message)

internal class ResponseTooLargeException(limitBytes: Long) :
    NonRetryableNetworkException("响应超过硬上限 ${limitBytes} 字节")

internal class RetryableProbeException(message: String) : IOException(message)

internal class HttpStatusException(
    val statusCode: Int,
    url: String,
) : IOException("HTTP $statusCode for $url") {
    val retryable: Boolean get() = isRetryableHttpStatus(statusCode)
}

internal fun isRetryableHttpStatus(statusCode: Int): Boolean =
    statusCode == 408 || statusCode == 429 || statusCode in 500..599

internal fun isRetryableNetworkFailure(failure: Throwable): Boolean = when (failure) {
    is NonRetryableNetworkException -> false
    is HttpStatusException -> failure.retryable
    is IOException -> true
    else -> false
}

internal fun parseSafeHttpsUrl(value: String): HttpUrl? {
    val parsed = value.trim().toHttpUrlOrNull() ?: return null
    if (!parsed.isHttps) return null
    if (parsed.host.isBlank()) return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
    return parsed
}

internal fun isSafeHttpsUrl(value: String): Boolean = parseSafeHttpsUrl(value) != null

internal fun resolveSafeRedirectUrl(currentUrl: String, location: String): String? {
    val current = parseSafeHttpsUrl(currentUrl) ?: return null
    val target = current.resolve(location) ?: return null
    return parseSafeHttpsUrl(target.toString())?.toString()
}

/**
 * Redirects are followed manually so an HTTPS endpoint can never downgrade to
 * HTTP and every intermediate/final URL is validated before its body is read.
 */
internal fun OkHttpClient.executeHttpsFollowingRedirects(
    request: Request,
    maxRedirects: Int = MAX_HTTPS_REDIRECTS,
): Response {
    val safeClient = newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    var current = request
    var redirectCount = 0
    while (true) {
        val requestUrl = current.url.toString()
        if (!isSafeHttpsUrl(requestUrl)) {
            throw UnsafeHttpsUrlException("请求地址必须使用不含凭据的 HTTPS：$requestUrl")
        }

        val response = safeClient.newCall(current).execute()
        val finalUrl = response.request.url.toString()
        if (!isSafeHttpsUrl(finalUrl)) {
            response.close()
            throw UnsafeHttpsUrlException("重定向后的地址不安全：$finalUrl")
        }
        if (!response.isRedirect) return response

        val nextUrl = try {
            val location = response.header("Location")
                ?: throw UnsafeHttpsUrlException("重定向缺少 Location：$finalUrl")
            resolveSafeRedirectUrl(finalUrl, location)
                ?: throw UnsafeHttpsUrlException("重定向目标必须使用不含凭据的 HTTPS：$location")
        } finally {
            response.close()
        }
        if (redirectCount >= maxRedirects) {
            throw UnsafeHttpsUrlException("重定向次数超过 $maxRedirects 次")
        }
        redirectCount++
        current = current.newBuilder().url(nextUrl).build()
    }
}

internal fun readLimitedBytes(
    input: InputStream,
    maxBytes: Long,
    declaredLength: Long = -1L,
    onChunk: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
): ByteArray {
    if (maxBytes <= 0L) throw IllegalArgumentException("maxBytes must be positive")
    if (declaredLength > maxBytes) throw ResponseTooLargeException(maxBytes)

    val initialCapacity = declaredLength
        .takeIf { it in 1..maxBytes }
        ?.coerceAtMost(64L * 1024L)
        ?.toInt()
        ?: 64 * 1024
    val output = ByteArrayOutputStream(initialCapacity)
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read == -1) break
        if (read <= 0) continue
        if (total + read > maxBytes) throw ResponseTooLargeException(maxBytes)
        output.write(buffer, 0, read)
        total += read
        onChunk?.invoke(total, declaredLength)
    }
    return output.toByteArray()
}

internal fun ResponseBody.bytesLimited(maxBytes: Long): ByteArray =
    readLimitedBytes(byteStream(), maxBytes, contentLength())

internal fun ResponseBody.stringLimited(maxBytes: Long): String =
    bytesLimited(maxBytes).decodeToString()
