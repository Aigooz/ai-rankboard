package com.ai.rankboard.data

import java.time.LocalDate
import java.util.Locale

internal data class ModelCatalogClassification(
    val familyKey: String?,
    val vendorLabel: String,
    val region: ModelRegion,
)

internal fun classifyDirectoryModel(model: DirectoryModel): ModelCatalogClassification {
    val family = detectCatalogFamily(model.name, model.id)
    val vendor = family?.vendor ?: canonicalCatalogVendor(model.providerName)
    val region = family?.region ?: modelRegion(model.providerName) ?: modelRegion(model.provider) ?: ModelRegion.ALL
    return ModelCatalogClassification(family?.key, vendor, region)
}

internal fun DirectoryModel.toCatalogEntity(observedAt: String): ModelDirectoryCatalogEntity {
    val dateValue = normalizeCatalogDate(date)
    val classification = classifyDirectoryModel(this)
    val normalizedName = name.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    val mergeKey = "${dateValue ?: "unknown"}|$normalizedName"
    return ModelDirectoryCatalogEntity(
        slug = "models.dev:$provider/$id",
        provider = provider,
        providerName = providerName,
        name = name,
        sourceType = "directory",
        date = dateValue,
        input = input,
        output = output,
        score = null,
        observedAt = observedAt,
        mergeKey = mergeKey,
        year = dateValue?.take(4)?.toIntOrNull(),
        month = dateValue?.substring(5, 7)?.toIntOrNull(),
        vendorLabel = classification.vendorLabel,
        familyKey = classification.familyKey,
        region = classification.region.name,
    )
}

internal fun snapshotCatalogEntityBatches(
    snapshot: Snapshot,
    batchSize: Int = 250,
): Sequence<List<ModelDirectoryCatalogEntity>> {
    val entryGroups = snapshot.entriesByBoard.values.asSequence().flatten().groupBy(EntryDto::slug)
    val slugs = LinkedHashSet<String>(snapshot.models.size + entryGroups.size).apply {
        addAll(snapshot.models.keys)
        addAll(entryGroups.keys)
    }
    return slugs.asSequence().mapNotNull { slug ->
        val model = snapshot.models[slug]
        val modelEntries = entryGroups[slug].orEmpty()
        val entry = modelEntries.firstOrNull()
        val name = model?.displayName?.takeIf(String::isNotBlank)
            ?: entry?.displayName?.takeIf(String::isNotBlank)
            ?: return@mapNotNull null
        val vendor = model?.vendor?.takeIf(String::isNotBlank)
            ?: modelEntries.firstNotNullOfOrNull { it.vendor?.takeIf(String::isNotBlank) }.orEmpty()
        val date = normalizeCatalogDate(model?.releaseDate)
            ?: modelEntries.firstNotNullOfOrNull { normalizeCatalogDate(it.releaseDate) }
        val classification = classifyDirectoryModel(
            DirectoryModel(slug, "snapshot", vendor, name, date),
        )
        val normalizedName = name.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
        val score = modelEntries.mapNotNull(EntryDto::score).maxOrNull()
        ModelDirectoryCatalogEntity(
            slug = slug,
            provider = "snapshot",
            providerName = vendor.ifBlank { classification.vendorLabel },
            name = name,
            sourceType = "ranked",
            date = date,
            input = null,
            output = null,
            score = score,
            observedAt = snapshot.generatedAt,
            mergeKey = "${date ?: "unknown"}|$normalizedName",
            year = date?.take(4)?.toIntOrNull(),
            month = date?.substring(5, 7)?.toIntOrNull(),
            vendorLabel = classification.vendorLabel,
            familyKey = classification.familyKey,
            region = classification.region.name,
        )
    }.chunked(batchSize.coerceAtLeast(1))
}

internal fun snapshotCatalogEntities(snapshot: Snapshot): List<ModelDirectoryCatalogEntity> =
    snapshotCatalogEntityBatches(snapshot).flatten().toList()

private fun normalizeCatalogDate(value: String?): String? = value?.trim()?.take(10)?.takeIf { date ->
    runCatching { LocalDate.parse(date) }.isSuccess && date >= "1950-01-01" && date != "1970-01-01"
}

private data class CatalogFamily(
    val key: String,
    val vendor: String,
    val region: ModelRegion,
    val markers: List<String>,
)

private val catalogFamilies = listOf(
    CatalogFamily("DEEPSEEK", "DeepSeek", ModelRegion.DOMESTIC, listOf("deepseek", "深度求索")),
    CatalogFamily("GPT", "OpenAI", ModelRegion.INTERNATIONAL, listOf("gpt", "openaigpt")),
    CatalogFamily("CLAUDE", "Anthropic", ModelRegion.INTERNATIONAL, listOf("claude")),
    CatalogFamily("GEMINI", "Google", ModelRegion.INTERNATIONAL, listOf("gemini", "gemma")),
    CatalogFamily("QWEN", "阿里巴巴", ModelRegion.DOMESTIC, listOf("qwen", "tongyi", "通义", "千问")),
    CatalogFamily("LLAMA", "Meta", ModelRegion.INTERNATIONAL, listOf("llama")),
    CatalogFamily("MISTRAL", "Mistral", ModelRegion.INTERNATIONAL, listOf("mistral", "mixtral", "codestral", "ministral", "pixtral")),
    CatalogFamily("GROK", "xAI", ModelRegion.INTERNATIONAL, listOf("grok")),
    CatalogFamily("KIMI", "月之暗面", ModelRegion.DOMESTIC, listOf("kimi")),
    CatalogFamily("GLM", "智谱", ModelRegion.DOMESTIC, listOf("glm", "chatglm")),
    CatalogFamily("MINIMAX", "MiniMax", ModelRegion.DOMESTIC, listOf("minimax")),
    CatalogFamily("DOUBAO", "字节跳动", ModelRegion.DOMESTIC, listOf("doubao", "豆包")),
    CatalogFamily("ERNIE", "百度", ModelRegion.DOMESTIC, listOf("ernie", "文心")),
    CatalogFamily("HUNYUAN", "腾讯", ModelRegion.DOMESTIC, listOf("hunyuan", "混元")),
    CatalogFamily("COMMAND", "Cohere", ModelRegion.INTERNATIONAL, listOf("command-r", "command")),
)

private fun detectCatalogFamily(vararg values: String?): CatalogFamily? {
    val text = values.joinToString(" ").lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    return catalogFamilies.firstOrNull { family ->
        family.markers.any { marker -> text.contains(marker.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)) }
    }
}

private fun canonicalCatalogVendor(value: String): String {
    val key = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    return when (key) {
        "openai" -> "OpenAI"
        "anthropic" -> "Anthropic"
        "google", "googledeepmind", "deepmind" -> "Google"
        "alibaba", "alibabaqwen", "alibabaath", "qwen", "tongyi" -> "阿里巴巴"
        "bytedance", "volcengine", "volcengine豆包", "volcengineark" -> "字节跳动"
        "zai", "zhipu", "zhipuai" -> "智谱"
        "moonshot", "moonshotai", "moonshotkimi" -> "月之暗面"
        "minimax", "稀宇科技" -> "MiniMax"
        "baidu", "baiduai" -> "百度"
        "tencent", "hunyuan" -> "腾讯"
        "mistralai" -> "Mistral"
        "metaai", "meta" -> "Meta"
        "spacexai", "xai" -> "xAI"
        else -> value.trim().ifBlank { "未知厂商" }
    }
}
