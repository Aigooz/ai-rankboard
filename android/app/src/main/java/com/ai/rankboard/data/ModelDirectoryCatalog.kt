package com.ai.rankboard.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Room
import android.content.Context

/** A persisted, queryable index for the large models.dev directory asset. */
@Entity(
    tableName = "model_directory_catalog",
    indices = [
        Index(value = ["mergeKey"]),
        Index(value = ["year", "month"]),
        Index(value = ["vendorLabel"]),
        Index(value = ["familyKey"]),
        Index(value = ["region"]),
    ],
)
data class ModelDirectoryCatalogEntity(
    @androidx.room.PrimaryKey val slug: String,
    val provider: String,
    val providerName: String,
    val name: String,
    val sourceType: String,
    val date: String?,
    val input: Double?,
    val output: Double?,
    val score: Double?,
    val observedAt: String,
    val mergeKey: String,
    val year: Int?,
    val month: Int?,
    val vendorLabel: String,
    val familyKey: String?,
    val region: String,
)

data class ModelDirectoryYearCount(val year: Int, val modelCount: Int)
data class ModelDirectoryMonthCount(val month: Int, val modelCount: Int)
data class ModelDirectoryYearMonthCount(val year: Int, val month: Int, val modelCount: Int)
data class ModelDirectoryMonthVendorCount(val year: Int, val month: Int, val vendorLabel: String, val modelCount: Int)
data class ModelDirectoryVendorCount(val vendorLabel: String, val modelCount: Int)
data class ModelDirectoryFamilyCount(val familyKey: String, val modelCount: Int)
data class ModelDirectoryRegionCount(val region: String, val modelCount: Int)
data class ModelDirectoryCatalogGroup(
    val mergeKey: String,
    val slug: String,
    val name: String,
    val vendorLabel: String,
    val date: String?,
    val year: Int?,
    val month: Int?,
    val familyKey: String?,
    val region: String,
    val sourceType: String,
    val provider: String,
    val providerName: String,
    val input: Double?,
    val output: Double?,
    val score: Double?,
)

data class ModelDirectoryCatalogSummary(
    val totalEntries: Int,
    val mergedModels: Int,
    val datedModels: Int,
    val vendorCount: Int,
    val familyCount: Int,
    val familyModelCount: Int,
    val domesticCount: Int,
    val internationalCount: Int,
    val unknownRegionCount: Int,
)

data class ModelDirectoryCatalogPage(
    val items: List<ModelDirectoryCatalogEntity>,
    val total: Int,
)

private const val FILTER = """
    (:query = '' OR lower(name) LIKE '%' || lower(:query) || '%' OR
        lower(providerName) LIKE '%' || lower(:query) || '%' OR
        lower(provider) LIKE '%' || lower(:query) || '%')
    AND (:region = 'ALL' OR region = :region)
    AND (:vendorsEnabled = 0 OR vendorLabel IN (:vendors))
    AND (:familiesEnabled = 0 OR familyKey IN (:families))
    AND (:year IS NULL OR (:year = -1 AND year IS NULL) OR year = :year)
    AND (:month IS NULL OR month = :month)
    AND (:source = 'ALL' OR sourceType = :source)
"""

@Dao
interface ModelDirectoryCatalogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<ModelDirectoryCatalogEntity>)

    @Query("DELETE FROM model_directory_catalog")
    suspend fun clear()

    @Query("DELETE FROM model_directory_catalog WHERE sourceType = :source")
    suspend fun clearSource(source: String)

    @Query("SELECT COUNT(*) FROM model_directory_catalog WHERE sourceType = 'directory'")
    suspend fun totalEntries(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory'")
    suspend fun mergedModels(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND year IS NOT NULL")
    suspend fun datedModels(): Int

    @Query("SELECT COUNT(DISTINCT vendorLabel) FROM model_directory_catalog WHERE sourceType = 'directory'")
    suspend fun vendorCount(): Int

    @Query("SELECT COUNT(DISTINCT familyKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND familyKey IS NOT NULL")
    suspend fun familyCount(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND familyKey IS NOT NULL")
    suspend fun familyModelCount(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND region = 'DOMESTIC'")
    suspend fun domesticCount(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND region = 'INTERNATIONAL'")
    suspend fun internationalCount(): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE sourceType = 'directory' AND region = 'ALL'")
    suspend fun unknownRegionCount(): Int

    @Query("SELECT * FROM model_directory_catalog WHERE slug = :slug LIMIT 1")
    suspend fun findBySlug(slug: String): ModelDirectoryCatalogEntity?

    @Query("SELECT * FROM model_directory_catalog WHERE sourceType = :source ORDER BY slug LIMIT :limit OFFSET :offset")
    suspend fun rowsBySource(source: String, limit: Int, offset: Int): List<ModelDirectoryCatalogEntity>

    @Query("""
        SELECT mergeKey,
            COALESCE(MIN(CASE WHEN sourceType = 'ranked' THEN slug END), MIN(slug)) AS slug,
            MIN(name) AS name, MIN(vendorLabel) AS vendorLabel, MAX(date) AS date,
            MAX(year) AS year, MAX(month) AS month,
            MAX(familyKey) AS familyKey,
            CASE MAX(CASE WHEN region = 'DOMESTIC' THEN 2 WHEN region = 'INTERNATIONAL' THEN 1 ELSE 0 END)
                WHEN 2 THEN 'DOMESTIC' WHEN 1 THEN 'INTERNATIONAL' ELSE 'ALL' END AS region,
            CASE MIN(CASE WHEN sourceType = 'ranked' THEN 0 ELSE 1 END) WHEN 0 THEN 'ranked' ELSE 'directory' END AS sourceType,
            MIN(provider) AS provider, MIN(providerName) AS providerName,
            MAX(input) AS input, MAX(output) AS output, MAX(score) AS score
        FROM model_directory_catalog
        WHERE $FILTER
        GROUP BY mergeKey
        ORDER BY year DESC, month DESC, date DESC, name COLLATE NOCASE ASC, slug ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun modelGroupsPage(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
        limit: Int,
        offset: Int,
    ): List<ModelDirectoryCatalogGroup>

    @Query("""
        SELECT mergeKey,
            COALESCE(MIN(CASE WHEN sourceType = 'ranked' THEN slug END), MIN(slug)) AS slug,
            MIN(name) AS name, MIN(vendorLabel) AS vendorLabel, MAX(date) AS date,
            MAX(year) AS year, MAX(month) AS month,
            MAX(familyKey) AS familyKey,
            CASE MAX(CASE WHEN region = 'DOMESTIC' THEN 2 WHEN region = 'INTERNATIONAL' THEN 1 ELSE 0 END)
                WHEN 2 THEN 'DOMESTIC' WHEN 1 THEN 'INTERNATIONAL' ELSE 'ALL' END AS region,
            CASE MIN(CASE WHEN sourceType = 'ranked' THEN 0 ELSE 1 END) WHEN 0 THEN 'ranked' ELSE 'directory' END AS sourceType,
            MIN(provider) AS provider, MIN(providerName) AS providerName,
            MAX(input) AS input, MAX(output) AS output, MAX(score) AS score
        FROM model_directory_catalog
        WHERE year = :selectedYear AND month = :selectedMonth AND $FILTER
        GROUP BY mergeKey
        ORDER BY date ASC, name COLLATE NOCASE ASC, slug ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun monthModelGroupsPage(
        selectedYear: Int,
        selectedMonth: Int,
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
        limit: Int,
        offset: Int,
    ): List<ModelDirectoryCatalogGroup>

    @Query("""
        SELECT mergeKey,
            COALESCE(MIN(CASE WHEN sourceType = 'ranked' THEN slug END), MIN(slug)) AS slug,
            MIN(name) AS name, MIN(vendorLabel) AS vendorLabel, MAX(date) AS date,
            MAX(year) AS year, MAX(month) AS month,
            MAX(familyKey) AS familyKey,
            CASE MAX(CASE WHEN region = 'DOMESTIC' THEN 2 WHEN region = 'INTERNATIONAL' THEN 1 ELSE 0 END)
                WHEN 2 THEN 'DOMESTIC' WHEN 1 THEN 'INTERNATIONAL' ELSE 'ALL' END AS region,
            CASE MIN(CASE WHEN sourceType = 'ranked' THEN 0 ELSE 1 END) WHEN 0 THEN 'ranked' ELSE 'directory' END AS sourceType,
            MIN(provider) AS provider, MIN(providerName) AS providerName,
            MAX(input) AS input, MAX(output) AS output, MAX(score) AS score
        FROM model_directory_catalog
        WHERE $FILTER
        GROUP BY mergeKey
        ORDER BY CASE WHEN MAX(year) IS NULL THEN 1 ELSE 0 END ASC,
            MAX(year) ASC, MAX(month) ASC, MAX(date) ASC, name COLLATE NOCASE ASC, slug ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun evolutionGroupsPage(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
        limit: Int,
        offset: Int,
    ): List<ModelDirectoryCatalogGroup>

    @Query("""
        SELECT catalog.* FROM model_directory_catalog AS catalog
        INNER JOIN (
            SELECT mergeKey, MIN(slug) AS slug FROM model_directory_catalog
            WHERE $FILTER GROUP BY mergeKey
        ) AS selected ON selected.slug = catalog.slug
        ORDER BY catalog.year DESC, catalog.month DESC, catalog.date DESC, catalog.name COLLATE NOCASE ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun page(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
        limit: Int,
        offset: Int,
    ): List<ModelDirectoryCatalogEntity>

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE $FILTER")
    suspend fun filteredCount(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): Int

    @Query("SELECT COUNT(DISTINCT mergeKey) FROM model_directory_catalog WHERE year IS NULL AND $FILTER")
    suspend fun unknownDateCount(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): Int

    @Query("SELECT vendorLabel, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE year IS NULL AND $FILTER GROUP BY vendorLabel ORDER BY modelCount DESC, vendorLabel ASC")
    suspend fun unknownDateVendorCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryVendorCount>

    @Query("""
        SELECT COUNT(*) AS totalEntries,
            COUNT(DISTINCT mergeKey) AS mergedModels,
            COUNT(DISTINCT CASE WHEN year IS NOT NULL THEN mergeKey END) AS datedModels,
            COUNT(DISTINCT vendorLabel) AS vendorCount,
            COUNT(DISTINCT familyKey) AS familyCount,
            COUNT(DISTINCT CASE WHEN familyKey IS NOT NULL THEN mergeKey END) AS familyModelCount,
            COUNT(DISTINCT CASE WHEN region = 'DOMESTIC' THEN mergeKey END) AS domesticCount,
            COUNT(DISTINCT CASE WHEN region = 'INTERNATIONAL' THEN mergeKey END) AS internationalCount,
            COUNT(DISTINCT CASE WHEN region = 'ALL' THEN mergeKey END) AS unknownRegionCount
        FROM model_directory_catalog
    """)
    suspend fun summary(): ModelDirectoryCatalogSummary

    @Query("SELECT year, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE year IS NOT NULL AND $FILTER GROUP BY year ORDER BY year ASC")
    suspend fun yearCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryYearCount>

    @Query("SELECT month, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE year = :year AND month IS NOT NULL AND $FILTER GROUP BY month ORDER BY month ASC")
    suspend fun monthCounts(
        year: Int,
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        month: Int?,
        source: String,
    ): List<ModelDirectoryMonthCount>

    @Query("SELECT year, month, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE year IS NOT NULL AND month IS NOT NULL AND $FILTER GROUP BY year, month ORDER BY year ASC, month ASC")
    suspend fun yearMonthCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryYearMonthCount>

    @Query("SELECT year, month, vendorLabel, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE year IS NOT NULL AND month IS NOT NULL AND $FILTER GROUP BY year, month, vendorLabel ORDER BY year ASC, month ASC, modelCount DESC, vendorLabel ASC")
    suspend fun monthVendorCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryMonthVendorCount>

    @Query("SELECT vendorLabel, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE $FILTER GROUP BY vendorLabel ORDER BY modelCount DESC, vendorLabel ASC")
    suspend fun vendorCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryVendorCount>

    @Query("SELECT familyKey AS familyKey, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE familyKey IS NOT NULL AND $FILTER GROUP BY familyKey ORDER BY modelCount DESC, familyKey ASC")
    suspend fun familyCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryFamilyCount>

    @Query("SELECT region, COUNT(DISTINCT mergeKey) AS modelCount FROM model_directory_catalog WHERE $FILTER GROUP BY region ORDER BY region ASC")
    suspend fun regionCounts(
        query: String,
        region: String,
        vendorsEnabled: Int,
        vendors: List<String>,
        familiesEnabled: Int,
        families: List<String>,
        year: Int?,
        month: Int?,
        source: String,
    ): List<ModelDirectoryRegionCount>
}

@Database(entities = [ModelDirectoryCatalogEntity::class], version = 1, exportSchema = false)
abstract class ModelDirectoryCatalogDatabase : RoomDatabase() {
    abstract fun dao(): ModelDirectoryCatalogDao

    companion object {
        fun build(context: Context): ModelDirectoryCatalogDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                ModelDirectoryCatalogDatabase::class.java,
                "model-directory.db",
            ).build()
    }
}
