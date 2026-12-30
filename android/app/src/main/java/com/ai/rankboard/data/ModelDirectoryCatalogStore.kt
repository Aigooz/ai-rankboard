package com.ai.rankboard.data

import android.content.Context
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ModelDirectoryCatalogFilter(
    val query: String = "",
    val vendors: Set<String> = emptySet(),
    val families: Set<String> = emptySet(),
    val region: ModelRegion = ModelRegion.ALL,
    val year: Int? = null,
    val month: Int? = null,
    val source: String = "ALL",
)

const val UNKNOWN_RELEASE_YEAR = -1

/** Normalize user-facing source labels before they reach Room SQL. */
fun normalizeModelDirectoryCatalogSource(value: String?): String = when (value?.trim()) {
    null, "", "全部来源", "ALL", "all" -> "ALL"
    "榜单档案", "ranked", "RANKED" -> "ranked"
    "API 目录", "directory", "DIRECTORY" -> "directory"
    else -> value.trim()
}

class ModelDirectoryCatalogStore(context: Context) {
    private val appContext = context.applicationContext
    private val database = ModelDirectoryCatalogDatabase.build(appContext)
    private val dao = database.dao()
    private val mutex = Mutex()

    // The bundled directory asset is immutable for the lifetime of the process,
    // so remember that the one-time import already happened. This lets the hot
    // query path skip a COUNT(*) + summary() aggregate on every call.
    @Volatile private var directoryIndexed = false

    suspend fun ensureIndexed(): ModelDirectoryCatalogSummary = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureDirectoryIndexedLocked()
            dao.summary()
        }
    }

    suspend fun syncRankedArchive(snapshot: Snapshot): ModelDirectoryCatalogSummary = withContext(Dispatchers.IO) {
        mutex.withLock {
            syncRankedArchiveLocked(snapshot)
            dao.summary()
        }
    }

    /**
     * Sync the ranked rows without paying for the summary aggregate. Used on hot
     * paths (e.g. the model overview re-querying on every filter change) where
     * the summary itself is not needed.
     */
    suspend fun ensureRankedSynced(snapshot: Snapshot) = withContext(Dispatchers.IO) {
        mutex.withLock { syncRankedArchiveLocked(snapshot) }
    }

    suspend fun summary(): ModelDirectoryCatalogSummary = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureDirectoryIndexedLocked()
            dao.summary()
        }
    }

    suspend fun yearCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryYearCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.yearCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun monthCounts(year: Int, filter: ModelDirectoryCatalogFilter): List<ModelDirectoryMonthCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.monthCounts(
            year = year, query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun yearMonthCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryYearMonthCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.yearMonthCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun monthVendorCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryMonthVendorCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.monthVendorCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun vendorCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryVendorCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.vendorCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun familyCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryFamilyCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.familyCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun regionCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryRegionCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.regionCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun filteredCount(filter: ModelDirectoryCatalogFilter): Int = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.filteredCount(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun unknownDateCount(filter: ModelDirectoryCatalogFilter): Int = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.unknownDateCount(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun unknownDateVendorCounts(filter: ModelDirectoryCatalogFilter): List<ModelDirectoryVendorCount> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.unknownDateVendorCounts(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
        )
    }

    suspend fun modelGroupsPage(
        filter: ModelDirectoryCatalogFilter,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ModelDirectoryCatalogGroup> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.modelGroupsPage(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
            limit = limit.coerceIn(1, 200), offset = offset.coerceAtLeast(0),
        )
    }

    suspend fun evolutionGroupsPage(
        filter: ModelDirectoryCatalogFilter,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ModelDirectoryCatalogGroup> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.evolutionGroupsPage(
            query = filter.query.trim(), region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(), vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(), families = filter.families.sqlValues(),
            year = filter.year, month = filter.month, source = filter.normalizedSource(),
            limit = limit.coerceIn(1, 200), offset = offset.coerceAtLeast(0),
        )
    }

    /**
     * Returns one page for a selected month without materializing the rest of
     * the directory. The explicit month is kept separate from the optional
     * filter month so callers can reuse the same filter for the timeline.
     */
    suspend fun monthModelGroupsPage(
        year: Int,
        month: Int,
        filter: ModelDirectoryCatalogFilter,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ModelDirectoryCatalogGroup> = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.monthModelGroupsPage(
            selectedYear = year,
            selectedMonth = month,
            query = filter.query.trim(),
            region = filter.region.name,
            vendorsEnabled = filter.vendors.toFlag(),
            vendors = filter.vendors.sqlValues(),
            familiesEnabled = filter.families.toFlag(),
            families = filter.families.sqlValues(),
            year = filter.year,
            month = filter.month,
            source = filter.normalizedSource(),
            limit = limit.coerceIn(1, 200),
            offset = offset.coerceAtLeast(0),
        )
    }

    suspend fun findBySlug(slug: String): ModelDirectoryCatalogEntity? = withContext(Dispatchers.IO) {
        ensureIndexedLockedOnIo()
        dao.findBySlug(slug)
    }

    private suspend fun ensureIndexedLockedOnIo() {
        mutex.withLock { ensureDirectoryIndexedLocked() }
    }

    private suspend fun syncRankedArchiveLocked(snapshot: Snapshot) {
        ensureDirectoryIndexedLocked()
        val snapshotIdentity = "${snapshot.revision}:${snapshot.generatedAt}:${snapshot.models.size}:${snapshot.entriesByBoard.values.sumOf { it.size }}"
        val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getString(SNAPSHOT_VERSION_KEY, null) != snapshotIdentity) {
            database.withTransaction {
                dao.clearSource("ranked")
                snapshotCatalogEntityBatches(snapshot, BATCH_SIZE).forEach { batch -> dao.insertAll(batch) }
            }
            preferences.edit().putString(SNAPSHOT_VERSION_KEY, snapshotIdentity).apply()
        }
    }

    private suspend fun ensureDirectoryIndexedLocked() {
        if (directoryIndexed) return
        val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val currentCount = dao.totalEntries()
        if (preferences.getString(VERSION_KEY, null) == ASSET_VERSION && currentCount > 0) {
            directoryIndexed = true
            return
        }

        val imported = database.withTransaction {
            dao.clearSource("directory")
            var observedAt = ""
            var count = 0
            val gson = Gson()
            appContext.assets.open(ASSET_NAME).bufferedReader().use { buffered ->
                JsonReader(buffered).use { reader ->
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "observedAt" -> observedAt = reader.nextString()
                            "models" -> {
                                reader.beginArray()
                                val batch = ArrayList<ModelDirectoryCatalogEntity>(BATCH_SIZE)
                                while (reader.hasNext()) {
                                    val model = gson.fromJson<DirectoryModel>(reader, DirectoryModel::class.java)
                                    batch += model.toCatalogEntity(observedAt)
                                    if (batch.size == BATCH_SIZE) {
                                        dao.insertAll(batch.toList())
                                        count += batch.size
                                        batch.clear()
                                    }
                                }
                                reader.endArray()
                                if (batch.isNotEmpty()) {
                                    dao.insertAll(batch)
                                    count += batch.size
                                }
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
            check(count > 0) { "Model directory asset contained no records" }
            count
        }
        preferences.edit().putString(VERSION_KEY, ASSET_VERSION).apply()
        check(dao.totalEntries() == imported)
        directoryIndexed = true
    }

    private fun Set<String>.toFlag(): Int = if (isEmpty()) 0 else 1
    private fun Set<String>.sqlValues(): List<String> = toList().ifEmpty { listOf("") }
    private fun ModelDirectoryCatalogFilter.normalizedSource(): String =
        normalizeModelDirectoryCatalogSource(source)

    private companion object {
        const val ASSET_NAME = "chronicle-models-dev.json"
        const val ASSET_VERSION = "models-dev-2026-12-14"
        const val PREFERENCES = "model_directory_catalog"
        const val VERSION_KEY = "asset_version"
        const val SNAPSHOT_VERSION_KEY = "snapshot_version"
        const val BATCH_SIZE = 250
    }
}
