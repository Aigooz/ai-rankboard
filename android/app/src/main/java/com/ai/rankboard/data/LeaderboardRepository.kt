package com.ai.rankboard.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ai.rankboard.BuildConfig
import androidx.room.withTransaction
import java.util.concurrent.ConcurrentHashMap

class LeaderboardRepository(
    private val local: LocalSnapshotDataSource,
    private val db: AppDatabase,
    private val snapshotStore: SnapshotStore? = null,
    private val snapshotUrlProvider: () -> String = { BuildConfig.SNAPSHOT_URL },
) {
    private val dao get() = db.dao()
    private data class CachedBoards(
        val identity: BoardCacheIdentity?,
        val boards: List<BoardDto>,
    )
    private val boardsCache = ConcurrentHashMap<String, CachedBoards>()

    private fun currentCacheIdentity(): BoardCacheIdentity? = snapshotStore?.snapshotCacheIdentity()

    fun boards(): List<BoardDto> = local.boards()

    fun sources(): List<SnapshotSourceDto> = local.sources()

    fun historyByBoard(): Map<String, List<BoardHistoryDto>> = local.historyByBoard()

    /** Loads the deferred historical captures if the startup snapshot omitted them. */
    suspend fun ensureHistoryLoaded() {
        snapshotStore?.ensureHistoryLoaded()
    }

    fun usageRanking(): UsageRankingDto? = local.usageRanking()

    fun news(): NewsDto? = local.news()

    fun benchmarkReference(id: String): BenchmarkReferenceDto? = local.benchmarkReference(id)

    suspend fun vendorModels(model: ModelDetailDto): List<ModelDetailDto> =
        withContext(Dispatchers.Default) { local.vendorModels(model) }

    fun modelOptions(query: String = ""): List<ModelDetailDto> = local.modelOptions(query)

    suspend fun recentlyReleasedModels(days: Int = 30, limit: Int = 12): List<EntryDto> =
        withContext(Dispatchers.Default) { local.recentlyReleasedModels(days, limit) }

    suspend fun relayRanking(url: String): RelayRanking {
        val models = RelayModelClient().fetchModels(url)
        return RelayModelRanking.rank(models, snapshotStore?.snapshot ?: Snapshot())
            .copy(url = url.trim())
    }

    fun periodOptions(dimension: String): List<PeriodOption> = local.periodOptions(dimension)

    suspend fun favoriteModels(): List<ModelDetailDto> = withContext(Dispatchers.Default) {
        favorites().first().map { favorite ->
            local.modelDetail(favorite.modelSlug)?.model
                ?: ModelDetailDto(
                    slug = favorite.modelSlug,
                    displayName = favorite.displayName,
                )
        }
    }

    suspend fun boardsForDimension(dimension: String): List<BoardDto>? {
        val identity = currentCacheIdentity()
        val cached = boardsCache[dimension]
        if (cached != null && cached.identity == identity) {
            return cached.boards.ifEmpty { null }
        }
        val boards = local.boardsForDimension(dimension)
        // A background refresh may finish while boards are being read. Only
        // publish the entry when the snapshot generation is still the same.
        if (currentCacheIdentity() == identity) {
            boardsCache[dimension] = CachedBoards(identity, boards)
        }
        return boards.ifEmpty { null }
    }

    suspend fun page(
        boardSlug: String,
        sort: String,
        query: String?,
        vendor: Set<String>,
        license: Set<String>,
        limit: Int,
        offset: Int,
        periodDimension: String? = null,
        period: String? = null,
        region: ModelRegion = ModelRegion.ALL,
    ): EntriesResponse? = withContext(Dispatchers.Default) {
        local.page(
            boardSlug = boardSlug,
            sort = sort,
            query = query?.takeIf { it.isNotBlank() },
            vendor = vendor,
            license = license,
            limit = limit,
            offset = offset,
            periodDimension = periodDimension,
            period = period,
            region = region,
        )
    }

    suspend fun vendorOptions(
        boardSlug: String,
        periodDimension: String? = null,
        period: String? = null,
    ): List<String> = withContext(Dispatchers.Default) {
        local.vendorOptions(boardSlug, periodDimension, period)
    }

    suspend fun cachedEntries(boardSlug: String): List<CachedEntryEntity> = dao.cachedEntries(boardSlug)

    suspend fun saveEntries(boardSlug: String, entries: List<EntryDto>) {
        val cached = entries.map { it.toCachedEntity(boardSlug) }
        db.withTransaction {
            dao.clearBoard(boardSlug)
            dao.upsertEntries(cached)
        }
    }

    /** 翻页时只追加，不清空已有缓存，离线数据随浏览逐渐变全。 */
    suspend fun appendEntries(boardSlug: String, entries: List<EntryDto>) {
        dao.upsertEntries(entries.map { it.toCachedEntity(boardSlug) })
    }

    private fun EntryDto.toCachedEntity(boardSlug: String) = CachedEntryEntity(
        boardSlug = boardSlug,
        modelSlug = slug,
        displayName = displayName,
        vendor = vendor,
        paramsB = paramsB,
        license = license,
        contextWindow = contextWindow,
        releaseDate = releaseDate,
        sourceUrl = sourceUrl,
        rank = rank,
        score = score,
        weeklyChange = weeklyChange,
        priceIn = priceIn,
        priceOut = priceOut,
        currency = currency,
        fetchedAt = fetchedAt,
    )

    suspend fun modelDetail(slug: String): ModelDetailResponse? =
        withContext(Dispatchers.Default) { local.modelDetail(slug) }

    fun snapshotInfo(): SnapshotInfo? = snapshotStore?.info()

    suspend fun refreshSnapshot(): SnapshotUpdateResult {
        val store = snapshotStore ?: return SnapshotUpdateResult(
            SnapshotUpdateStatus.SKIPPED,
            "未配置远端快照地址",
        )
        val result = store.refresh(snapshotUrlProvider())
        if (result.status == SnapshotUpdateStatus.UPDATED) {
            boardsCache.clear()
        }
        return result
    }

    fun favorites(): Flow<List<FavoriteEntity>> = dao.favorites()

    fun favoriteSlugs(): Flow<List<String>> = dao.favoriteSlugs()

    suspend fun favoriteList(): List<FavoriteEntity> = dao.favoriteList()

    suspend fun cachedEntryCount(): Int = dao.cachedEntryCount()

    suspend fun clearCache() {
        dao.clearCachedEntries()
    }

    suspend fun importFavorites(favorites: List<FavoriteEntity>) {
        favorites.forEach { dao.addFavorite(it) }
    }

    /** 按目标状态（而不是"读库后取反"）设置收藏，连续调用结果可预期。 */
    suspend fun setFavorite(
        slug: String,
        name: String,
        favorite: Boolean,
        savedAt: Long = System.currentTimeMillis(),
    ) {
        if (favorite) {
            dao.addFavorite(FavoriteEntity(modelSlug = slug, displayName = name, savedAt = savedAt))
        } else {
            dao.removeFavorite(slug)
        }
    }
}
