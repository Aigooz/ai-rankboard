package com.ai.rankboard.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader

/**
 * Streaming snapshot deserialization that reuses Gson for every top-level field
 * except [Snapshot.historyByBoard], which is skipped. This lets the app parse the
 * core data needed for first paint without constructing the large, startup-
 * irrelevant history object graph.
 */
internal fun parseSnapshotCore(gson: Gson, bytes: ByteArray): Snapshot? = runCatching {
    JsonReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).use { reader ->
        reader.isLenient = true
        var schemaVersion = 0
        var generatedAt = ""
        var revision: Long? = null
        var source: SnapshotSourceDto? = null
        var sources: List<SnapshotSourceDto> = emptyList()
        var boards: List<BoardDto> = emptyList()
        var entriesByBoard: Map<String, List<EntryDto>> = emptyMap()
        var models: Map<String, ModelDetailDto> = emptyMap()
        var usageRanking: UsageRankingDto? = null
        var news: NewsDto? = null
        var benchmarkReferences: Map<String, BenchmarkReferenceDto>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "schemaVersion" -> schemaVersion = gson.fromJson(reader, Int::class.java) ?: 0
                "generatedAt" -> generatedAt = gson.fromJson(reader, String::class.java) ?: ""
                "revision" -> revision = gson.fromJson(reader, java.lang.Long::class.java)
                "source" -> source = gson.fromJson(reader, SnapshotSourceDto::class.java)
                "sources" -> sources = gson.fromJson(
                    reader, object : TypeToken<List<SnapshotSourceDto>>() {}.type,
                ) ?: emptyList()
                "boards" -> boards = gson.fromJson(
                    reader, object : TypeToken<List<BoardDto>>() {}.type,
                ) ?: emptyList()
                "entriesByBoard" -> entriesByBoard = gson.fromJson(
                    reader, object : TypeToken<Map<String, List<EntryDto>>>() {}.type,
                ) ?: emptyMap()
                "models" -> models = gson.fromJson(
                    reader, object : TypeToken<Map<String, ModelDetailDto>>() {}.type,
                ) ?: emptyMap()
                "usageRanking" -> usageRanking = gson.fromJson(reader, UsageRankingDto::class.java)
                "news" -> news = gson.fromJson(reader, NewsDto::class.java)
                "benchmarkReferences" -> benchmarkReferences = gson.fromJson(
                    reader, object : TypeToken<Map<String, BenchmarkReferenceDto>>() {}.type,
                )
                "historyByBoard" -> reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        Snapshot(
            schemaVersion = schemaVersion,
            generatedAt = generatedAt,
            revision = revision,
            source = source,
            sources = sources,
            boards = boards,
            entriesByBoard = entriesByBoard,
            models = models,
            usageRanking = usageRanking,
            news = news,
            historyByBoard = null,
            benchmarkReferences = benchmarkReferences,
        )
    }
}.onFailure { android.util.Log.w("SnapshotParser", "core parse failed", it) }.getOrNull()

/** Parse only [Snapshot.historyByBoard] from a snapshot's raw bytes. */
internal fun parseSnapshotHistory(
    gson: Gson,
    bytes: ByteArray,
): Map<String, List<BoardHistoryDto>>? = runCatching {
    JsonReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)).use { reader ->
        reader.isLenient = true
        var history: Map<String, List<BoardHistoryDto>>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "historyByBoard") {
                history = gson.fromJson(
                    reader, object : TypeToken<Map<String, List<BoardHistoryDto>>>() {}.type,
                )
            } else {
                reader.skipValue()
            }
        }
        reader.endObject()
        history
    }
}.onFailure { android.util.Log.w("SnapshotParser", "history parse failed", it) }.getOrNull()
