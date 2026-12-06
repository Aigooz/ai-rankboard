package com.ai.rankboard.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.Keep
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.ai.rankboard.BuildConfig
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Keep
data class AppUpdateInfo(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val mirrorUrls: List<String> = emptyList(),
    val sha256: String = "",
    val notes: String = "",
    val sizeBytes: Long = 0L,
)

enum class AppUpdateStatus {
    AVAILABLE,
    UP_TO_DATE,
    DOWNLOADED,
    ERROR,
}


data class AppUpdateResult(
    val status: AppUpdateStatus,
    val message: String,
    val info: AppUpdateInfo? = null,
    val retryable: Boolean = true,
)

data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0) {
            (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

object AppUpdater {
    private const val APK_FILE_NAME = "update.apk"
    const val APK_FILE_PATH = "app_update/update.apk"
    private val downloadMutex = Mutex()

    fun canInstall(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun installPermissionIntent(context: Context): Intent {
        return Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )
    }

    suspend fun checkUpdate(context: Context, url: String): AppUpdateResult {
        if (url.isBlank()) {
            return AppUpdateResult(AppUpdateStatus.ERROR, "未配置应用更新地址", retryable = false)
        }
        if (!isSafeHttpsUrl(url)) {
            return AppUpdateResult(
                AppUpdateStatus.ERROR,
                "应用更新地址必须使用不含凭据的 HTTPS",
                retryable = false,
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val info = fetchManifest(url) ?: throw IllegalStateException("更新清单解析失败")
                if (info.versionCode <= BuildConfig.VERSION_CODE) {
                    AppUpdateResult(
                        AppUpdateStatus.UP_TO_DATE,
                        "应用已是最新版本 v${BuildConfig.VERSION_NAME}",
                    )
                } else {
                    validateUpdateInfo(info)
                    val sizeBytes = if (info.sizeBytes > 0) info.sizeBytes else remoteFileSize(info.apkUrl)
                    if (sizeBytes > MAX_APK_BYTES) {
                        throw NonRetryableNetworkException("APK 超过 ${MAX_APK_BYTES} 字节上限")
                    }
                    AppUpdateResult(
                        AppUpdateStatus.AVAILABLE,
                        "发现新版本 v${info.versionName.ifBlank { info.versionCode.toString() }}",
                        info.copy(sizeBytes = sizeBytes),
                    )
                }
            } catch (exc: CancellationException) {
                throw exc
            } catch (exc: Exception) {
                android.util.Log.w("AppUpdater", "Update check failed", exc)
                updateErrorResult(exc, "暂时无法连接更新服务，请检查网络后重试")
            }
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        info: AppUpdateInfo,
        onProgress: suspend (DownloadProgress) -> Unit = {},
    ): AppUpdateResult {
        if (info.versionCode <= BuildConfig.VERSION_CODE) {
            return AppUpdateResult(
                AppUpdateStatus.UP_TO_DATE,
                "应用已是最新版本 v${BuildConfig.VERSION_NAME}",
            )
        }
        val validationError = updateInfoValidationError(info)
        if (validationError != null) {
            return AppUpdateResult(AppUpdateStatus.ERROR, validationError, retryable = false)
        }

        return withContext(Dispatchers.IO) {
            try {
                downloadAndVerify(context, info, onProgress)
                context.startActivity(installIntent(context, apkFile(context)))
                AppUpdateResult(
                    AppUpdateStatus.DOWNLOADED,
                    "已下载 v${info.versionName.ifBlank { info.versionCode.toString() }}，请确认安装",
                    info,
                )
            } catch (exc: CancellationException) {
                throw exc
            } catch (exc: Exception) {
                updateErrorResult(exc, "应用更新失败")
            }
        }
    }

    suspend fun prepareUpdate(context: Context, url: String): AppUpdateResult {
        if (url.isBlank()) {
            return AppUpdateResult(AppUpdateStatus.ERROR, "未配置应用更新地址", retryable = false)
        }
        if (!isSafeHttpsUrl(url)) {
            return AppUpdateResult(
                AppUpdateStatus.ERROR,
                "应用更新地址必须使用不含凭据的 HTTPS",
                retryable = false,
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val info = fetchManifest(url)
                    ?: throw IllegalStateException("更新清单解析失败")
                if (info.versionCode <= BuildConfig.VERSION_CODE) {
                    return@withContext AppUpdateResult(
                        AppUpdateStatus.UP_TO_DATE,
                        "应用已是最新版本 v${BuildConfig.VERSION_NAME}",
                    )
                }
                validateUpdateInfo(info)

                downloadAndVerify(context, info)
                AppUpdateResult(
                    AppUpdateStatus.DOWNLOADED,
                    "已下载 v${info.versionName.ifBlank { info.versionCode.toString() }}，可在通知中点击安装",
                    info,
                )
            } catch (exc: CancellationException) {
                throw exc
            } catch (exc: Exception) {
                updateErrorResult(exc, "应用更新失败")
            }
        }
    }

    /**
     * 下载并完成完整性校验，但不调起安装界面。
     * 后台 Worker 用它替代“下载后直接 startActivity”——Android 10+ 禁止
     * 后台启动 Activity，直接调起会被系统拦截并导致无限重试。
     */
    private suspend fun downloadAndVerify(
        context: Context,
        info: AppUpdateInfo,
        onProgress: suspend (DownloadProgress) -> Unit = {},
    ) {
        downloadMutex.withLock {
            val apkFile = apkFile(context)
            if (reuseVerifiedApk(context, apkFile, info)) return

            downloadWithFallback(context, info, onProgress)
        }
    }

    /** 已存在校验和与版本都匹配的安装包时直接复用，避免重试反复整包重下。 */
    private fun reuseVerifiedApk(context: Context, apkFile: File, info: AppUpdateInfo): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) return false
        val hashMatches = runCatching { sha256(apkFile).equals(info.sha256, ignoreCase = true) }
            .getOrDefault(false)
        if (!hashMatches) return false
        val versionMatches = runCatching {
            verifyArchive(context, apkFile, info.versionCode)
            true
        }.getOrDefault(false)
        return versionMatches
    }

    private fun verifyArchive(context: Context, apkFile: File, expectedVersionCode: Int) {
        val archiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        val archiveVersionCode = archiveInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
        if (
            archiveInfo == null ||
            archiveInfo.packageName != context.packageName ||
            archiveVersionCode != expectedVersionCode.toLong()
        ) {
            throw IllegalStateException("APK 包名或版本不匹配")
        }
    }

    fun installIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return intent
    }

    private fun apkFile(context: Context): File {
        val dir = File(context.cacheDir, "app_update")
        dir.mkdirs()
        return File(dir, APK_FILE_NAME)
    }

    private fun parseManifest(bytes: ByteArray): AppUpdateInfo? {
        return runCatching {
            Gson().fromJson(bytes.decodeToString(), AppUpdateInfo::class.java)
        }.getOrNull()
    }

    private fun manifestCandidates(url: String): List<String> {
        val freshUrl = withCacheBust(url, System.currentTimeMillis())
        return buildList {
            add(freshUrl)
            if (url.contains("raw.githubusercontent.com", ignoreCase = true)) {
                add("https://ghfast.top/$freshUrl")
                add("https://gh-proxy.com/$freshUrl")
            }
        }.distinct()
    }

    private fun fetchManifest(url: String): AppUpdateInfo? {
        var lastError: Exception? = null
        for (candidate in manifestCandidates(url)) {
            try {
                val info = parseManifest(httpBytes(candidate))
                    ?: throw NonRetryableNetworkException("更新清单解析失败")
                if (info.versionCode <= 0 || info.versionName.isBlank()) {
                    throw NonRetryableNetworkException("更新清单缺少 versionCode/versionName")
                }
                return info
            } catch (exc: Exception) {
                lastError = exc
            }
        }
        throw lastError ?: NonRetryableNetworkException("更新清单解析失败")
    }

    private fun httpBytes(url: String): ByteArray {
        val safeUrl = parseSafeHttpsUrl(url)
            ?: throw UnsafeHttpsUrlException("更新地址必须使用不含凭据的 HTTPS：$url")
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val request = Request.Builder()
            .url(safeUrl)
            .header("User-Agent", "AI-Rankboard-Updater/${BuildConfig.VERSION_NAME}")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .build()
        client.executeHttpsFollowingRedirects(request).use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, safeUrl.toString())
            }
            val body = response.body ?: throw NonRetryableNetworkException("空响应：$url")
            return body.bytesLimited(MAX_APP_UPDATE_MANIFEST_BYTES)
        }
    }

    private suspend fun downloadApk(
        context: Context,
        target: File,
        info: AppUpdateInfo,
        rawUrl: String,
        onProgress: suspend (DownloadProgress) -> Unit,
    ) {
        val safeUrl = parseSafeHttpsUrl(rawUrl)
            ?: throw UnsafeHttpsUrlException("APK 地址必须使用不含凭据的 HTTPS：$rawUrl")
        if (info.sizeBytes > MAX_APK_BYTES) {
            throw NonRetryableNetworkException("APK 超过 ${MAX_APK_BYTES} 字节上限")
        }
        // CDN 会按完整 URL 缓存，APK 下载与清单一样带时间戳穿透，避免发版窗口内下到旧包。
        val url = withCacheBust(safeUrl.toString(), System.currentTimeMillis())
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "AI-Rankboard-Updater/${BuildConfig.VERSION_NAME}")
            .build()
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        client.executeHttpsFollowingRedirects(request).use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, url)
            }
            val body = response.body ?: throw NonRetryableNetworkException("空响应：$url")
            val headerLength = response.header("Content-Length")?.toLongOrNull()
            val bodyLength = body.contentLength()
            if (headerLength != null && headerLength > MAX_APK_BYTES) {
                throw ResponseTooLargeException(MAX_APK_BYTES)
            }
            if (bodyLength > MAX_APK_BYTES) {
                throw ResponseTooLargeException(MAX_APK_BYTES)
            }
            val totalBytes = bodyLength.takeIf { it > 0 }
                ?: info.sizeBytes.takeIf { it > 0 }
                ?: 0L
            ensureCacheSpace(context, totalBytes)
            var bytesRead = 0L
            var lastProgressBytes = 0L
            var lastProgressAt = System.currentTimeMillis()

            body.byteStream().use { input ->
                FileOutputStream(target, false).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (read > 0) {
                            if (bytesRead + read > MAX_APK_BYTES) {
                                throw ResponseTooLargeException(MAX_APK_BYTES)
                            }
                            output.write(buffer, 0, read)
                            bytesRead += read
                        }

                        val now = System.currentTimeMillis()
                        if (now - lastProgressAt >= 200L) {
                            val elapsed = (now - lastProgressAt).coerceAtLeast(1L)
                            val bytesPerSecond = (bytesRead - lastProgressBytes) * 1_000L / elapsed
                            // Speed is informational only. A flowing slow stream must be allowed to finish.
                            onProgress(DownloadProgress(bytesRead, totalBytes, bytesPerSecond))
                            lastProgressAt = now
                            lastProgressBytes = bytesRead
                        }
                    }
                    output.flush()
                    onProgress(DownloadProgress(bytesRead, totalBytes, 0L))
                }
            }

            if (bodyLength > 0 && bytesRead != bodyLength) {
                throw RetryableProbeException("APK 下载不完整")
            }
            if (info.sizeBytes > 0 && bytesRead != info.sizeBytes) {
                throw NonRetryableNetworkException("APK 大小与更新清单不一致")
            }
        }
    }

    private suspend fun downloadWithFallback(
        context: Context,
        info: AppUpdateInfo,
        onProgress: suspend (DownloadProgress) -> Unit,
    ) {
        val urls = buildList {
            if (isSafeHttpsUrl(info.apkUrl)) add(info.apkUrl)
            addAll(info.mirrorUrls.filter { isSafeHttpsUrl(it) && it != info.apkUrl })
        }.distinct()
        if (urls.isEmpty()) {
            throw NonRetryableNetworkException("更新清单没有可用的 HTTPS APK 地址")
        }

        val target = apkFile(context)
        val directory = target.parentFile
            ?: throw NonRetryableNetworkException("无法创建 APK 缓存目录")
        directory.mkdirs()
        val temporary = File.createTempFile("update-", ".apk.part", directory)
        var lastError: Exception? = null
        try {
            for ((index, url) in urls.withIndex()) {
                try {
                    downloadApk(context, temporary, info, url, onProgress)
                    if (!sha256(temporary).equals(info.sha256, ignoreCase = true)) {
                        throw NonRetryableNetworkException("APK SHA-256 校验失败")
                    }
                    verifyArchive(context, temporary, info.versionCode)
                    replaceVerifiedApk(temporary, target)
                    return
                } catch (exc: CancellationException) {
                    throw exc
                } catch (exc: Exception) {
                    lastError = exc
                    onProgress(DownloadProgress(0L, info.sizeBytes, 0L))
                    if (index == urls.lastIndex) throw exc
                }
            }
            throw lastError ?: IllegalStateException("APK 下载失败")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun remoteFileSize(url: String): Long {
        val safeUrl = parseSafeHttpsUrl(url)
            ?: throw UnsafeHttpsUrlException("APK 地址必须使用不含凭据的 HTTPS：$url")
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val request = Request.Builder()
            .url(safeUrl)
            .head()
            .header("User-Agent", "AI-Rankboard-Updater/${BuildConfig.VERSION_NAME}")
            .build()
        client.executeHttpsFollowingRedirects(request).use { response ->
            if (!response.isSuccessful) {
                if (isRetryableHttpStatus(response.code)) {
                    throw HttpStatusException(response.code, safeUrl.toString())
                }
                return 0L
            }
            val length = response.header("Content-Length")?.toLongOrNull() ?: 0L
            if (length > MAX_APK_BYTES) throw ResponseTooLargeException(MAX_APK_BYTES)
            return length.takeIf { it > 0 } ?: 0L
        }
    }

    private fun updateInfoValidationError(info: AppUpdateInfo): String? {
        if (info.versionCode <= 0) return "更新清单 versionCode 无效"
        if (info.versionName.isBlank()) return "更新清单缺少 versionName"
        if (info.sizeBytes > MAX_APK_BYTES) {
            return "APK 超过 ${MAX_APK_BYTES} 字节上限"
        }
        if (!isSafeHttpsUrl(info.apkUrl)) {
            return "更新清单缺少有效的 HTTPS APK 地址"
        }
        if (!isSha256(info.sha256)) {
            return "更新清单缺少有效的 APK SHA-256"
        }
        return null
    }

    private fun validateUpdateInfo(info: AppUpdateInfo) {
        updateInfoValidationError(info)?.let { error ->
            throw NonRetryableNetworkException(error)
        }
    }

    private fun updateErrorResult(failure: Exception, fallback: String): AppUpdateResult =
        AppUpdateResult(
            status = AppUpdateStatus.ERROR,
            message = failure.message?.takeIf { it.isNotBlank() } ?: fallback,
            retryable = isRetryableNetworkFailure(failure),
        )

    private fun ensureCacheSpace(context: Context, expectedBytes: Long) {
        val reserve = expectedBytes.takeIf { it > 0 } ?: (4L * 1024L * 1024L)
        val required = reserve + 2L * 1024L * 1024L
        val available = context.cacheDir.usableSpace
        if (available in 1 until required) {
            throw NonRetryableNetworkException("缓存空间不足，无法安全下载更新包")
        }
    }

    private fun replaceVerifiedApk(source: File, target: File) {
        runCatching {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }.recoverCatching {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrThrow()
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "未知大小"
        if (bytes < 1024L * 1024L) return "%.0f KB".format(bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return "%.1f MB".format(bytes / (1024.0 * 1024.0))
        return "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
