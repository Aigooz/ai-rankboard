package com.ai.rankboard.data

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import com.ai.rankboard.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.selects.select
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

enum class SnapshotUpdateStatus { UPDATED, UP_TO_DATE, SKIPPED, ERROR }

data class SnapshotUpdateResult(
    val status: SnapshotUpdateStatus,
    val message: String,
    val addedModels: List<String> = emptyList(),
    val retryable: Boolean = true,
)

data class SnapshotInfo(
    val generatedAt: String,
    val sourceId: String,
    val sourceName: String,
    val isDownloaded: Boolean,
    val verified: Boolean,
)

data class SnapshotCheckState(
    val checking: Boolean = false,
    val checkedAt: Long = 0L,
    val result: SnapshotUpdateResult? = null,
)

internal data class SnapshotManifest(
    val dataSha256: String,
    val revision: Long? = null,
    val generatedAt: String? = null,
    val dataUrl: String? = null,
)

internal data class SnapshotManifestDto(
    @SerializedName(value = "schemaVersion", alternate = ["schema_version"])
    val schemaVersion: Int? = null,
    val revision: Long? = null,
    @SerializedName(value = "dataSha256", alternate = ["data_sha256"])
    val dataSha256: String? = null,
    @SerializedName(value = "generatedAt", alternate = ["generated_at"])
    val generatedAt: String? = null,
    @SerializedName(value = "dataUrl", alternate = ["data_url"])
    val dataUrl: String? = null,
)

internal fun parseSnapshotRevision(value: String): Long? =
    value.trim().toLongOrNull()?.takeIf { it in 1..Long.MAX_VALUE }

internal fun snapshotManifestMatches(
    dataSha256: String?,
    revision: Long?,
    currentHash: String?,
    currentRevision: Long?,
): Boolean {
    if (!shouldSkipSnapshotDownload(dataSha256, currentHash)) return false
    return currentRevision == null || (revision != null && revision == currentRevision)
}

internal fun snapshotPayloadRevisionMatchesManifest(
    payloadRevision: Long?,
    manifestRevision: Long?,
    requireManifestMatch: Boolean,
    requirePayloadRevision: Boolean = true,
): Boolean {
    if (payloadRevision != null && parseSnapshotRevision(payloadRevision.toString()) == null) {
        return false
    }
    if (!requireManifestMatch) return true
    val validManifestRevision = manifestRevision?.takeIf {
        parseSnapshotRevision(it.toString()) != null
    } ?: return false
    if (payloadRevision == null) return !requirePayloadRevision
    return payloadRevision == validManifestRevision
}

class SnapshotStore(private val context: Context) {
    private val refreshMutex = Mutex()
    private val initialLoadMutex = Mutex()
    private val historyLoadMutex = Mutex()
    private val prefs = context.getSharedPreferences("snapshot_checks", Context.MODE_PRIVATE)
    private val _checkState = MutableStateFlow(SnapshotCheckState(checkedAt = prefs.getLong("checked_at", 0L)))
    val checkState: StateFlow<SnapshotCheckState> = _checkState.asStateFlow()
    private val gson = Gson()
    // 连接超时压到 6 秒：被墙的地址应尽快失败并切换镜像，而不是让用户等 45 秒。
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    private val hashClient = client.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val _progress = MutableStateFlow<SnapshotSyncProgress?>(null)
    val progress: StateFlow<SnapshotSyncProgress?> = _progress.asStateFlow()

    @Volatile
    private var verified = true

    // The bundled snapshot is several MB of JSON. Parsing it eagerly in the
    // constructor (which runs on the main thread during Application.onCreate)
    // blocks the first frame, so start empty and load it on IO instead.
    private val _snapshot = MutableStateFlow(Snapshot())
    private val publishedSnapshot = AtomicReference(BoardCacheIdentity(0L, _snapshot.value))
    val snapshot: Snapshot get() = publishedSnapshot.get().snapshot
    val snapshotGeneration: Long get() = publishedSnapshot.get().generation
    val snapshotFlow: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private val _ready = MutableStateFlow(false)
    /** True once the initial snapshot has loaded (or failed), so the UI can leave the splash. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    @Volatile private var initialLoadCompleted = false
    @Volatile private var historyResolved = false

    // Raw snapshot bytes kept so the heavy history section can be parsed on demand
    // without re-reading disk. The core load skips it to cut cold-start parse time.
    @Volatile private var retainedBytes: ByteArray? = null

    internal fun snapshotCacheIdentity(): BoardCacheIdentity = publishedSnapshot.get()

    val isDownloaded: Boolean get() = jsonFile.exists() && hashFile.exists()

    private val jsonFile: File
        get() = File(context.filesDir, SNAPSHOT_FILE_NAME)

    private val hashFile: File
        get() = File(context.filesDir, SNAPSHOT_HASH_FILE_NAME)

    fun info(): SnapshotInfo {
        val snapshot = this.snapshot
        return SnapshotInfo(
            generatedAt = snapshot.generatedAt,
            sourceId = snapshot.source?.id.orEmpty(),
            sourceName = snapshot.source?.name.orEmpty(),
            isDownloaded = isDownloaded,
            verified = verified,
        )
    }

    fun updateFromBytes(data: Snapshot) {
        publishSnapshot(data)
    }

    private fun publishSnapshot(data: Snapshot) {
        val nextGeneration = publishedSnapshot.get().generation + 1L
        publishedSnapshot.set(BoardCacheIdentity(nextGeneration, data))
        _snapshot.value = data
    }

    /**
     * Loads the bundled/downloaded snapshot off the main thread. Safe to call
     * from any coroutine context; concurrent callers share a single load. Only
     * publishes the parsed snapshot if no newer one (e.g. a background refresh)
     * has already been installed.
     */
    suspend fun ensureInitialLoaded() {
        if (initialLoadCompleted) return
        initialLoadMutex.withLock {
            if (initialLoadCompleted) return
            val loaded = withContext(Dispatchers.IO) {
                runCatching { initialSnapshot() }.getOrDefault(Snapshot())
            }
            historyResolved = loaded.historyByBoard != null
            val current = publishedSnapshot.get()
            if (current.generation == 0L) {
                val next = BoardCacheIdentity(1L, loaded)
                if (publishedSnapshot.compareAndSet(current, next)) {
                    _snapshot.value = loaded
                }
            }
            initialLoadCompleted = true
            _ready.value = true
        }
    }

    /**
     * Parses the heavy [historyByBoard] section on demand (only the Trend screen
     * needs it). The core snapshot published at startup omits it so first paint
     * is not blocked by several MB of historical captures. Republishing a copy
     * keeps revision/generatedAt stable, so list screens do not recompute.
     */
    suspend fun ensureHistoryLoaded() {
        ensureInitialLoaded()
        if (historyResolved) return
        historyLoadMutex.withLock {
            if (historyResolved) return
            val bytes = retainedBytes
            val history = if (bytes == null) null else withContext(Dispatchers.IO) {
                runCatching { parseHistoryOnly(bytes) }.getOrNull()
            }
            if (history != null) {
                val currentSnapshot = publishedSnapshot.get().snapshot
                if (currentSnapshot.historyByBoard == null) {
                    publishSnapshot(currentSnapshot.copy(historyByBoard = history))
                }
            }
            historyResolved = true
            retainedBytes = null
        }
    }

    suspend fun refresh(
        url: String,
        allowOlderRevision: Boolean = false,
        recordCheckOnFailure: Boolean = false,
    ): SnapshotUpdateResult {
        if (url.isBlank()) {
            return SnapshotUpdateResult(SnapshotUpdateStatus.SKIPPED, "未配置远端快照地址")
        }

        // Compare revisions against the real snapshot, never the empty placeholder.
        ensureInitialLoaded()
        return refreshMutex.withLock {
            refreshUnderLock(url, allowOlderRevision, recordCheckOnFailure)
        }
    }

    private suspend fun refreshUnderLock(
        url: String,
        allowOlderRevision: Boolean = false,
        recordCheckOnFailure: Boolean = false,
    ): SnapshotUpdateResult {
        _checkState.value = _checkState.value.copy(checking = true)
        _progress.value = SnapshotSyncProgress(SnapshotSyncPhase.CONNECTING)
        return try {
            snapshotSourceUrlError(url)?.let { error ->
                return SnapshotUpdateResult(
                    SnapshotUpdateStatus.ERROR,
                    error,
                    retryable = false,
                )
            }
            val startedAt = System.currentTimeMillis()
            val sourceIdentity = snapshotSourceIdentity(url)
            val storedSourceIdentity = prefs.getString(PREF_SNAPSHOT_SOURCE_KEY, null)
            val sameSource = storedSourceIdentity != null && storedSourceIdentity == sourceIdentity
            val result = withContext(Dispatchers.IO) {
                refreshRemote(
                    url = url,
                    startedAt = startedAt,
                    allowOlderRevision = allowOlderRevision,
                    sourceIdentity = sourceIdentity,
                    sameSource = sameSource,
                )
            }
            val checkedAt = System.currentTimeMillis()
            val recordedCheckedAt = if (
                shouldRecordCheckTime(result.status, recordCheckOnFailure)
            ) {
                prefs.edit().putLong("checked_at", checkedAt).apply()
                checkedAt
            } else {
                prefs.getLong("checked_at", 0L)
            }
            _checkState.value = SnapshotCheckState(checkedAt = recordedCheckedAt, result = result)
            result
        } finally {
            _progress.value = null
            _checkState.value = _checkState.value.copy(checking = false)
        }
    }

    private suspend fun refreshRemote(
        url: String,
        startedAt: Long,
        allowOlderRevision: Boolean,
        sourceIdentity: String,
        sameSource: Boolean,
    ): SnapshotUpdateResult {
        val candidates = snapshotSourceCandidates(url, prefs.getString(PREFERRED_HOST_KEY, null))
        if (candidates.isEmpty()) {
            return SnapshotUpdateResult(
                SnapshotUpdateStatus.ERROR,
                "快照地址不受支持",
                retryable = false,
            )
        }
        var lastError: Exception? = null
        try {
            // Manifest first: a tiny, revision-bearing file lets us avoid both the
            // full JSON body and ambiguous "fastest mirror wins" selection.
            val manifestProbes = probeSnapshotManifests(candidates, startedAt)
            val authoritativeManifests = manifestProbes.filter { it.source.isManifestAuthority }
            // A mirror can accelerate a download but cannot become the source of
            // truth just by advertising a revision. Without an authoritative
            // manifest, fall back to a same-source checksum rather than trusting
            // the mirror's self-reported revision.
            val newestManifest = authoritativeManifests
                .maxWithOrNull(manifestComparator())
            if (newestManifest != null &&
                shouldRejectSnapshotRevision(
                    incomingRevision = newestManifest.manifest.revision,
                    incomingGeneratedAt = newestManifest.manifest.generatedAt,
                    currentRevision = if (sameSource) snapshot.revision else null,
                    currentGeneratedAt = if (sameSource) snapshot.generatedAt else null,
                    allowOlder = allowOlderRevision,
                    sameSource = sameSource,
                )
            ) {
                return SnapshotUpdateResult(
                    SnapshotUpdateStatus.UP_TO_DATE,
                    "已是最新，忽略较旧镜像（${elapsedSeconds(startedAt)} 秒）",
                )
            }
            if (newestManifest != null && sameSource && newestManifest.manifest.matches(
                    currentHash = currentHash(),
                    currentRevision = snapshot.revision,
                )
            ) {
                return SnapshotUpdateResult(
                    SnapshotUpdateStatus.UP_TO_DATE,
                    "已是最新，无需下载（${elapsedSeconds(startedAt)} 秒）",
                )
            }

            // Existing sources without a manifest keep the original checksum path.
            val hashProbe = if (newestManifest != null) {
                SnapshotHashProbe(newestManifest.manifest.dataSha256, newestManifest.source)
            } else {
                val outcome = probeLegacyHash(candidates, startedAt)
                outcome.probe ?: if (outcome.retryable) {
                    throw RetryableProbeException("所有权威数据源暂时不可用")
                } else {
                    throw NonRetryableNetworkException("所有权威数据源均未返回可用校验值")
                }
            }
            val authoritativeHash = hashProbe.hash
            val currentHash = if (sameSource) currentHash() else null
            if (
                sameSource &&
                shouldSkipSnapshotDownload(authoritativeHash, currentHash) &&
                (
                    newestManifest == null ||
                        newestManifest.manifest.matches(
                            currentHash = currentHash,
                            currentRevision = snapshot.revision,
                        )
                    )
            ) {
                return SnapshotUpdateResult(
                    SnapshotUpdateStatus.UP_TO_DATE,
                    "已是最新，无需下载（${elapsedSeconds(startedAt)} 秒）",
                )
            }

            // Prefer the manifest-selected origin, then every mirror. Each response
            // must match the same manifest hash before it can replace local data.
            val manifestDownloadUrls = authoritativeManifests.mapNotNull {
                it.manifest.resolvedDataUrl(it.manifestUrl)
            }.distinct()
            val downloadCandidates = (
                manifestDownloadUrls.map { SnapshotSource(it, "manifest 数据地址") } +
                    listOf(hashProbe.source) +
                    candidates
                ).distinctBy { it.url }.toMutableList()
            if (newestManifest == null) {
                // A legacy checksum is trusted only together with bytes from the
                // same origin. Mixing a mirror's checksum with another host's data
                // would not authenticate a manifest and is unsafe.
                downloadCandidates.clear()
                downloadCandidates.add(hashProbe.source)
            }
            // 每个入口都必须匹配同一个可信校验值，响应异常时可以安全切换到下一个源。
            var lastCandidate: SnapshotSource? = null
            for (candidate in downloadCandidates) {
                try {
                    lastCandidate = candidate
                    val jsonBytes = httpBytes(
                        withCacheBust(candidate.url, startedAt),
                        candidate.label,
                        onProgress = { received, total ->
                        _progress.value = SnapshotSyncProgress(
                            SnapshotSyncPhase.DOWNLOADING, candidate.label, received, total,
                        )
                        },
                    )
                    // Every mirror must match the same trusted hash. Never accept a
                    // response merely because its self-calculated hash is consistent.
                    if (!verify(jsonBytes, authoritativeHash)) {
                        throw IllegalStateException("snapshot checksum mismatch")
                    }
                    _progress.value = SnapshotSyncProgress(SnapshotSyncPhase.PARSING, candidate.label)
                    val result = applySnapshot(
                        jsonBytes = jsonBytes,
                        expectedHash = authoritativeHash,
                        allowOlderRevision = allowOlderRevision,
                        manifestRevision = newestManifest?.manifest?.revision,
                        requireManifestRevisionMatch = newestManifest != null,
                        requirePayloadRevision = newestManifest?.manifest?.revision != null,
                        allowOlderRevisionComparison = sameSource,
                        sourceIdentity = sourceIdentity,
                    )
                    rememberPreferredHost(candidate)
                    return result.copy(message = "${result.message}（${elapsedSeconds(startedAt)} 秒）")
                } catch (exc: CancellationException) {
                    throw exc
                } catch (exc: Exception) {
                    lastError = exc
                }
            }
            if (newestManifest == null && lastCandidate != null) {
                return SnapshotUpdateResult(
                    SnapshotUpdateStatus.ERROR,
                    "同源校验文件与快照不一致，已拒绝未认证数据（${elapsedSeconds(startedAt)} 秒）",
                )
            }
            throw lastError ?: IllegalStateException("所有数据源均不可用")
        } catch (exc: CancellationException) {
            throw exc
        } catch (exc: Exception) {
            android.util.Log.w("SnapshotStore", "Snapshot check failed", exc)
            val tried = candidates.size
            return SnapshotUpdateResult(
                SnapshotUpdateStatus.ERROR,
                if (isRetryableNetworkFailure(exc)) {
                    "同步失败（已尝试 $tried 个数据源，${elapsedSeconds(startedAt)} 秒）。已保留现有榜单，可稍后重试。"
                } else {
                    "快照配置或清单无效（已尝试 $tried 个数据源，${elapsedSeconds(startedAt)} 秒）。已保留现有榜单。"
                },
                retryable = isRetryableNetworkFailure(exc),
            )
        }
    }

    private data class SnapshotHashProbe(
        val hash: String,
        val source: SnapshotSource,
    )

    private data class SnapshotManifestProbe(
        val manifest: SnapshotManifest,
        val source: SnapshotSource,
        val manifestUrl: String,
    )

    private fun SnapshotManifest.matches(currentHash: String?, currentRevision: Long?): Boolean =
        snapshotManifestMatches(
            dataSha256 = dataSha256,
            revision = revision,
            currentHash = currentHash,
            currentRevision = currentRevision,
        )

    private fun SnapshotManifest.resolvedDataUrl(manifestUrl: String): String? =
        resolveSnapshotManifestDataUrl(manifestUrl, dataUrl)

    private fun manifestComparator(): Comparator<SnapshotManifestProbe> {
        return compareBy<SnapshotManifestProbe> {
            it.manifest.revision ?: Long.MIN_VALUE
        }.thenBy {
            parseIsoInstant(it.manifest.generatedAt)?.toEpochMilli() ?: Long.MIN_VALUE
        }.thenByDescending {
            // Prefer the official source when two mirrors advertise the same revision.
            it.source.host == "raw.githubusercontent.com"
        }
    }

    /**
     * Probe manifests concurrently and retain every valid candidate. A CDN can
     * regress while GitHub is updated, so selection is by monotonic revision and
     * then generation time, never by whichever response arrived first.
     */
    private suspend fun probeSnapshotManifests(
        candidates: List<SnapshotSource>,
        startedAt: Long,
    ): List<SnapshotManifestProbe> = supervisorScope {
        val probes = candidates.filter { it.isManifestAuthority }.map { candidate ->
            async(Dispatchers.IO) {
                for (manifestUrl in listOf(snapshotManifestUrl(candidate.url)).distinct()) {
                    try {
                        val text = httpBytes(
                            withCacheBust(manifestUrl, startedAt),
                            candidate.label,
                            httpClient = hashClient,
                        ).decodeToString()
                        parseSnapshotManifestResponse(text)?.let {
                            return@async SnapshotManifestProbe(it, candidate, manifestUrl)
                        }
                    } catch (exc: CancellationException) {
                        throw exc
                    } catch (_: Exception) {
                        // Try the checksum-only compatibility endpoint next.
                    }
                }
                null
            }
        }
        probes.awaitAllOrNull().filterNotNull()
    }

    private suspend fun <T> List<Deferred<T>>.awaitAllOrNull(): List<T?> =
        map { deferred -> withTimeoutOrNull(12_000L) { deferred.await() } }

    /**
     * Probe checksums concurrently, but never allow a mirror checksum to become
     * the authority for a different host's payload. Without an authoritative
     * manifest, a legacy response is accepted only together with its own source.
     */
    private suspend fun probeLegacyHash(
        candidates: List<SnapshotSource>,
        startedAt: Long,
    ): LegacyHashProbeOutcome = supervisorScope {
        val authoritativeCandidates = candidates.filter { it.isManifestAuthority }
        if (authoritativeCandidates.isEmpty()) {
            return@supervisorScope LegacyHashProbeOutcome(null, retryable = false)
        }
        val probes = authoritativeCandidates.map { candidate ->
            candidate to async(Dispatchers.IO) {
                try {
                    _progress.value = SnapshotSyncProgress(SnapshotSyncPhase.CONNECTING, candidate.label)
                    val text = httpBytes(
                        withCacheBust(snapshotHashUrl(candidate.url), startedAt),
                        candidate.label,
                        httpClient = hashClient,
                    ).decodeToString()
                    val hash = parseHash(text).takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("校验文件为空")
                    hash
                } catch (exc: CancellationException) {
                    throw exc
                } catch (exc: Exception) {
                    exc
                }
            }
        }
        val pending = probes.map { it.second }.toMutableSet()
        val failures = mutableListOf<Throwable>()
        while (pending.isNotEmpty()) {
            val completed = withTimeoutOrNull(12_000L) {
                select<Triple<SnapshotSource, Deferred<Any>, Any>> {
                    probes.filter { it.second in pending }.forEach { (source, deferred) ->
                        deferred.onAwait { Triple(source, deferred, it) }
                    }
                }
            }
            if (completed == null) {
                failures += IOException("校验文件探测超时")
                break
            }
            pending.remove(completed.second)
            val value = completed.third
            if (value is String && isSha256(value)) {
                pending.forEach { it.cancel() }
                return@supervisorScope LegacyHashProbeOutcome(
                    SnapshotHashProbe(value, completed.first),
                    retryable = false,
                )
            }
            if (value is Throwable) {
                failures += value
            }
        }
        val retryable = failures.any(::isRetryableNetworkFailure)
        LegacyHashProbeOutcome(null, retryable)
    }

    private data class LegacyHashProbeOutcome(
        val probe: SnapshotHashProbe?,
        val retryable: Boolean,
    )

    /** 校验通过后写入本地并返回结果；只有内容真的变化才报告更新。 */
    private fun applySnapshot(
        jsonBytes: ByteArray,
        expectedHash: String,
        allowOlderRevision: Boolean,
        manifestRevision: Long? = null,
        requireManifestRevisionMatch: Boolean = false,
        requirePayloadRevision: Boolean = false,
        allowOlderRevisionComparison: Boolean = true,
        sourceIdentity: String? = null,
    ): SnapshotUpdateResult {
        val parsed = parse(jsonBytes) ?: throw IllegalStateException("snapshot parse failed")
        snapshotValidationError(parsed)?.let { error ->
            throw NonRetryableNetworkException(error)
        }
        if (!snapshotPayloadRevisionMatchesManifest(
                payloadRevision = parsed.revision,
                manifestRevision = manifestRevision,
                requireManifestMatch = requireManifestRevisionMatch,
                requirePayloadRevision = requirePayloadRevision,
            )
        ) {
            throw IllegalStateException("snapshot revision does not match manifest")
        }
        if (shouldRejectSnapshotRevision(
                incomingRevision = parsed.revision,
                incomingGeneratedAt = parsed.generatedAt,
                currentRevision = if (allowOlderRevisionComparison) snapshot.revision else null,
                currentGeneratedAt = if (allowOlderRevisionComparison) snapshot.generatedAt else null,
                allowOlder = allowOlderRevision,
                sameSource = allowOlderRevisionComparison,
            )
        ) {
            return SnapshotUpdateResult(
                SnapshotUpdateStatus.UP_TO_DATE,
                "已是最新，忽略较旧快照",
            )
        }

        // 与旧快照对比找出新增模型；旧快照为空（首装）时不提示，避免全部算作新增。
        val previousSlugs = if (allowOlderRevisionComparison) snapshot.models.keys else emptySet()
        val addedModels = if (previousSlugs.isEmpty()) {
            emptyList()
        } else {
            parsed.models.keys
                .minus(previousSlugs)
                .sortedByDescending { slug -> parsed.models[slug]?.releaseDate.orEmpty() }
        }

        writeSnapshotAtomically(jsonBytes, "$expectedHash  $SNAPSHOT_FILE_NAME\n")
        val editor = prefs.edit().putInt(SNAPSHOT_APP_VERSION_KEY, BuildConfig.VERSION_CODE)
        sourceIdentity?.let { editor.putString(PREF_SNAPSHOT_SOURCE_KEY, it) }
        editor.apply()
        verified = true
        retainedBytes = jsonBytes
        historyResolved = parsed.historyByBoard != null
        publishSnapshot(parsed)
        return SnapshotUpdateResult(
            SnapshotUpdateStatus.UPDATED,
            "已同步新快照；各榜抓取状态与上游版本请查看榜单说明",
            addedModels,
        )
    }

    private fun elapsedSeconds(startedAt: Long): String {
        val ms = System.currentTimeMillis() - startedAt
        return String.format(java.util.Locale.US, "%.1f", ms / 1000.0)
    }

    private fun rememberPreferredHost(source: SnapshotSource) {
        if (source.host.isBlank()) return
        prefs.edit().putString(PREFERRED_HOST_KEY, source.host).apply()
    }

    private suspend fun httpBytes(
        url: String,
        sourceLabel: String = "",
        onProgress: ((Long, Long) -> Unit)? = null,
        httpClient: OkHttpClient = client,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (sourceLabel.isBlank()) throw UnsafeHttpsUrlException("快照请求缺少来源标签")
        val safeUrl = parseSafeHttpsUrl(url)
            ?: throw UnsafeHttpsUrlException("快照请求地址必须使用不含凭据的 HTTPS：$url")
        val acceptsGithubContents = safeUrl.host == "api.github.com"
        val request = Request.Builder()
            .url(safeUrl)
            .header(
                "Accept",
                if (acceptsGithubContents) "application/vnd.github.raw+json" else "application/vnd.github.raw",
            )
            .header("User-Agent", "AI-Rankboard/${BuildConfig.VERSION_NAME}")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .build()
        httpClient.executeHttpsFollowingRedirects(request).use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code, safeUrl.toString())
            }
            val body = response.body ?: throw IllegalStateException("空响应")
            val limit = if (onProgress == null) {
                MAX_SNAPSHOT_METADATA_BYTES
            } else {
                MAX_SNAPSHOT_RESPONSE_BYTES
            }
            readLimitedBytes(
                input = body.byteStream(),
                maxBytes = limit,
                declaredLength = body.contentLength(),
                onChunk = { received, total ->
                    onProgress?.invoke(received, total.takeIf { it > 0 } ?: 0L)
                },
            )
        }
    }

    private fun initialSnapshot(): Snapshot {
        val discardDownloaded = shouldDiscardDownloadedSnapshot(
            prefs.getInt(SNAPSHOT_APP_VERSION_KEY, 0), BuildConfig.VERSION_CODE,
        )
        if (discardDownloaded) {
            // A checksum-valid old cache can still hide boards/features bundled with the new APK.
            // Ignore it for this launch even if filesystem deletion unexpectedly fails.
            jsonFile.delete()
            hashFile.delete()
        }
        if (!discardDownloaded || (!jsonFile.exists() && !hashFile.exists())) {
            prefs.edit().putInt(SNAPSHOT_APP_VERSION_KEY, BuildConfig.VERSION_CODE).apply()
        }
        if (!discardDownloaded) readDownloaded()?.let { return it }
        val bytes = context.assets.open(ASSET_SNAPSHOT_FILE).use {
            readLimitedBytes(it, MAX_SNAPSHOT_RESPONSE_BYTES)
        }
        val expectedHash = runCatching {
            context.assets.open(ASSET_SNAPSHOT_HASH).use {
                parseHash(readLimitedBytes(it, 1024L).decodeToString())
            }.takeIf(::isSha256)
        }.getOrNull()
        verified = expectedHash != null && verify(bytes, expectedHash)
        retainedBytes = bytes
        return parseStartup(bytes)
            ?.takeIf { snapshotValidationError(it) == null }
            ?: Snapshot()
    }

    private fun readDownloaded(): Snapshot? {
        if (!jsonFile.exists() || !hashFile.exists()) return null
        return runCatching {
            val bytes = jsonFile.inputStream().use {
                readLimitedBytes(it, MAX_SNAPSHOT_RESPONSE_BYTES, jsonFile.length())
            }
            val storedHash = hashFile.inputStream().use {
                parseHash(readLimitedBytes(it, 1024L).decodeToString())
            }
            if (!verify(bytes, storedHash)) {
                jsonFile.delete()
                hashFile.delete()
                verified = false
                null
            } else {
                retainedBytes = bytes
                parseStartup(bytes)?.takeIf { snapshotValidationError(it) == null }
            }
        }.getOrNull().also {
            if (it == null) {
                jsonFile.delete()
                hashFile.delete()
                verified = false
            }
        }
    }

    private fun parse(bytes: ByteArray): Snapshot? = runCatching {
        gson.fromJson(bytes.decodeToString(), Snapshot::class.java)
    }.getOrNull()

    /**
     * Startup parse: skip the heavy history section, but only trust the streaming
     * result when it validates. Otherwise fall back to a full parse so a parser
     * regression can never produce a silently empty snapshot.
     */
    private fun parseStartup(bytes: ByteArray): Snapshot? {
        val core = parseCoreSnapshot(bytes)
        if (core != null && snapshotValidationError(core) == null) return core
        return parse(bytes)
    }

    private fun parseCoreSnapshot(bytes: ByteArray): Snapshot? = parseSnapshotCore(gson, bytes)

    private fun parseHistoryOnly(bytes: ByteArray): Map<String, List<BoardHistoryDto>>? =
        parseSnapshotHistory(gson, bytes)

    private fun currentHash(): String? = runCatching {
        parseHash(hashFile.readText(Charsets.US_ASCII))
    }.getOrNull()

    private fun verify(bytes: ByteArray, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return false
        return sha256(bytes).equals(expected, ignoreCase = true)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun parseHash(content: String): String =
        content.trim().split(Regex("\\s+")).firstOrNull()
            ?.takeIf { isSha256(it) }
            .orEmpty()

    private fun writeSnapshotAtomically(jsonBytes: ByteArray, hashText: String) {
        val jsonTemp = File.createTempFile("leaderboards-", ".json", context.filesDir)
        val hashTemp = File.createTempFile("leaderboards-", ".sha256", context.filesDir)
        try {
            jsonTemp.writeBytes(jsonBytes)
            hashTemp.writeText(hashText, Charsets.US_ASCII)
            atomicReplace(jsonTemp, jsonFile)
            atomicReplace(hashTemp, hashFile)
        } finally {
            jsonTemp.delete()
            hashTemp.delete()
        }
    }

    private fun atomicReplace(source: File, target: File) {
        runCatching {
            Files.move(
                source.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }.recoverCatching {
            Files.move(
                source.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrThrow()
    }

    fun scheduleDailyUpdate(url: String, intervalHours: Int = 1) {
        if (url.isBlank()) return
        val safeHours = intervalHours.coerceIn(1, 7 * 24)
        val request = PeriodicWorkRequestBuilder<SnapshotUpdateWorker>(safeHours.toLong(), TimeUnit.HOURS)
            .setInputData(androidx.work.Data.Builder().putString(SnapshotUpdateWorker.KEY_URL, url).build())
            .setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                15,
                TimeUnit.MINUTES,
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_UPDATE_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    suspend fun refreshIfDue(url: String, intervalHours: Int = 1): SnapshotUpdateResult {
        ensureInitialLoaded()
        return refreshMutex.withLock {
            if (!isCheckDue(prefs.getLong("checked_at", 0L), intervalHours)) {
                return@withLock SnapshotUpdateResult(
                    SnapshotUpdateStatus.SKIPPED,
                    "榜单快照未到检查周期",
                )
            }
            if (url.isBlank()) {
                return@withLock SnapshotUpdateResult(SnapshotUpdateStatus.SKIPPED, "未配置远端快照地址")
            }
            // A scheduled/manual attempt that fails should still consume its
            // cadence; otherwise every resume can immediately retry the same
            // dead endpoint. Foreground checks use their own shorter throttle.
            refreshUnderLock(url, recordCheckOnFailure = true)
        }
    }

    /** Foreground checks are intentionally separate from the user-selected WorkManager cadence. */
    suspend fun refreshIfForegroundDue(
        url: String,
        minIntervalMinutes: Int = FOREGROUND_CHECK_MINUTES,
    ): SnapshotUpdateResult {
        ensureInitialLoaded()
        return refreshMutex.withLock {
            // Read and stamp the interval while holding the mutex. Otherwise
            // concurrent resumes can all pass the stale check and queue
            // duplicate network probes behind one another.
            val checkedAt = System.currentTimeMillis()
            if (!isForegroundCheckDue(
                    checkedAtMillis = prefs.getLong("checked_at", 0L),
                    nowMillis = checkedAt,
                    minIntervalMinutes = minIntervalMinutes,
                )) {
                return@withLock SnapshotUpdateResult(SnapshotUpdateStatus.SKIPPED, "前台检查尚未到 15 分钟")
            }
            if (url.isBlank()) {
                return@withLock SnapshotUpdateResult(SnapshotUpdateStatus.SKIPPED, "未配置远端快照地址")
            }
            prefs.edit().putLong("checked_at", checkedAt).apply()
            refreshUnderLock(url, recordCheckOnFailure = true)
        }
    }

    fun setDailyUpdateEnabled(enabled: Boolean, url: String, intervalHours: Int = 1) {
        if (enabled) {
            scheduleDailyUpdate(url, intervalHours)
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(DAILY_UPDATE_WORK)
        }
    }

    companion object {
        const val SNAPSHOT_FILE_NAME = "leaderboards.json"
        const val SNAPSHOT_HASH_FILE_NAME = "leaderboards.json.sha256"
        const val SNAPSHOT_MANIFEST_FILE_NAME = "leaderboards.manifest.json"
        const val ASSET_SNAPSHOT_FILE = "leaderboards.json"
        const val ASSET_SNAPSHOT_HASH = "leaderboards.json.sha256"
        const val DAILY_UPDATE_WORK = "snapshot-daily-update"
        const val SNAPSHOT_APP_VERSION_KEY = "snapshot_app_version"
        private const val PREFERRED_HOST_KEY = "preferred_host"
        private const val PREF_SNAPSHOT_SOURCE_KEY = "snapshot_source_identity"
        const val FOREGROUND_CHECK_MINUTES = 15

        fun shouldDiscardDownloadedSnapshot(recordedVersionCode: Int, currentVersionCode: Int): Boolean =
            recordedVersionCode < currentVersionCode

        fun isSnapshotFresh(
            generatedAt: String?,
            intervalHours: Int,
            now: Instant = Instant.now(),
        ): Boolean {
            val generated = parseInstant(generatedAt) ?: return false
            return Duration.between(generated, now).toHours() < intervalHours
        }

        fun isCheckDue(
            checkedAtMillis: Long,
            intervalHours: Int,
            nowMillis: Long = System.currentTimeMillis(),
            minIntervalMinutes: Int = 0,
        ): Boolean {
            if (checkedAtMillis <= 0L) return true
            // A clock rollback must not suppress the scheduled check until
            // wall time catches up with the stored timestamp.
            if (nowMillis < checkedAtMillis) return true
            val intervalMs = intervalHours.coerceAtLeast(1) * 60L * 60L * 1000L
            val minimumMs = minIntervalMinutes.coerceAtLeast(0) * 60L * 1000L
            return nowMillis - checkedAtMillis >= intervalMs &&
                nowMillis - checkedAtMillis >= minimumMs
        }

        fun scheduledIntervalHours(intervalHours: Int): Int = intervalHours.coerceIn(1, 7 * 24)

        fun isForegroundCheckDue(
            checkedAtMillis: Long,
            nowMillis: Long = System.currentTimeMillis(),
            minIntervalMinutes: Int = FOREGROUND_CHECK_MINUTES,
        ): Boolean {
            if (checkedAtMillis <= 0L) return true
            // A clock rollback must not suppress foreground checks indefinitely.
            if (nowMillis < checkedAtMillis) return true
            return nowMillis - checkedAtMillis >=
                minIntervalMinutes.coerceAtLeast(0) * 60L * 1000L
        }

        fun shouldRecordCheckTime(
            status: SnapshotUpdateStatus,
            recordFailure: Boolean = false,
        ): Boolean = status == SnapshotUpdateStatus.UPDATED ||
            status == SnapshotUpdateStatus.UP_TO_DATE ||
            (recordFailure && status == SnapshotUpdateStatus.ERROR)

        fun hashUrl(url: String): String = snapshotHashUrl(url)

        fun manifestUrl(url: String): String = snapshotManifestUrl(url)

        fun manifestHashUrl(url: String): String = snapshotManifestHashUrl(url)

        internal fun shouldRejectSnapshotRevision(
            incomingRevision: Long?,
            incomingGeneratedAt: String?,
            currentRevision: Long?,
            currentGeneratedAt: String?,
            allowOlder: Boolean,
            sameSource: Boolean = true,
        ): Boolean {
            if (allowOlder) return false
            if (!sameSource) return false
            if (
                incomingRevision != null &&
                parseSnapshotRevision(incomingRevision.toString()) == null
            ) {
                return true
            }
            if (currentRevision != null && parseSnapshotRevision(currentRevision.toString()) == null) {
                return true
            }
            if (incomingRevision != null && currentRevision != null) {
                return incomingRevision < currentRevision
            }
            if (currentRevision != null) {
                // An unversioned update cannot replace a revision-tracked cache.
                return true
            }
            val incoming = parseIsoInstant(incomingGeneratedAt)
            val current = parseIsoInstant(currentGeneratedAt)
            return incoming != null && current != null && incoming < current
        }

        internal fun parseSnapshotManifestResponse(content: String): SnapshotManifest? {
            val decoded = decodeGitHubContentsContent(content) ?: return null
            return parseSnapshotManifest(decoded)
        }

        internal fun decodeGitHubContentsContent(content: String): String? {
            val trimmed = content.trim()
            if (!trimmed.startsWith("{")) return content
            return runCatching {
                val envelope = JsonParser.parseString(trimmed).asJsonObject
                val encoded = envelope.get("content")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: return content
                val encoding = envelope.get("encoding")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: return null
                if (!encoding.equals("base64", ignoreCase = true)) return null
                val normalized = encoded.filterNot(Char::isWhitespace)
                if (normalized.isBlank()) return null
                java.util.Base64.getDecoder().decode(normalized).decodeToString()
            }.getOrNull()
        }

        internal fun parseSnapshotManifest(content: String): SnapshotManifest? {
            val trimmed = content.trim()
            if (trimmed.startsWith("{")) {
                return runCatching {
                    val parsed = JsonParser.parseString(trimmed).asJsonObject
                    val revisionValue = parsed.get("revision")
                    if (
                        revisionValue != null &&
                        (!revisionValue.isJsonPrimitive || !revisionValue.asJsonPrimitive.isNumber)
                    ) {
                        return null
                    }
                    val dto = Gson().fromJson(parsed, SnapshotManifestDto::class.java)
                        ?: return null
                    val hash = dto.dataSha256?.trim().orEmpty()
                    if (!isSha256(hash)) return null
                    if (dto.schemaVersion != null && dto.schemaVersion != 1) return null
                    val revision = dto.revision?.let {
                        parseSnapshotRevision(it.toString()) ?: return null
                    }
                    SnapshotManifest(
                        dataSha256 = hash.lowercase(),
                        revision = revision,
                        generatedAt = dto.generatedAt?.trim()?.takeIf { it.isNotBlank() },
                        dataUrl = dto.dataUrl?.trim()?.takeIf { it.isNotBlank() },
                    )
                }.getOrNull()
            }
            // Future .sha256-only manifests can carry optional key=value metadata.
            val first = trimmed.split(Regex("\\s+")).firstOrNull()
                ?.takeIf(::isSha256)
                .orEmpty()
            if (first.isBlank()) return null
            val fields = trimmed.lineSequence()
                .flatMap { it.split(Regex("\\s+")).asSequence() }
                .mapNotNull { token ->
                    val separator = token.indexOf('=').takeIf { it > 0 } ?: return@mapNotNull null
                    token.substring(0, separator).lowercase() to token.substring(separator + 1)
                }
                .toMap()
            val revision = fields["revision"]?.let {
                parseSnapshotRevision(it) ?: return null
            }
            return SnapshotManifest(
                dataSha256 = first,
                revision = revision,
                generatedAt = fields["generatedat"] ?: fields["generated_at"],
                dataUrl = fields["dataurl"] ?: fields["data_url"],
            )
        }

        private fun parseIsoInstant(value: String?): Instant? {
            val text = value?.trim().orEmpty()
            if (text.isBlank()) return null
            return runCatching { Instant.parse(text) }
                .recoverCatching {
                    runCatching { OffsetDateTime.parse(text).toInstant() }
                        .getOrElse {
                            LocalDateTime.parse(text).toInstant(ZoneOffset.UTC)
                        }
                }
                .getOrNull()
        }

        private fun parseInstant(value: String?): Instant? = parseIsoInstant(value)
    }
}
