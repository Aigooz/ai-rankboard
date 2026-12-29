package com.ai.rankboard.ui.chronicle

import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.data.modelRegion
import java.util.Locale

internal enum class ModelFamily(
    val label: String,
    val vendor: String,
    val region: ModelRegion,
) {
    DEEPSEEK("DeepSeek", "DeepSeek", ModelRegion.DOMESTIC),
    GPT("GPT", "OpenAI", ModelRegion.INTERNATIONAL),
    CLAUDE("Claude", "Anthropic", ModelRegion.INTERNATIONAL),
    GEMINI("Gemini", "Google", ModelRegion.INTERNATIONAL),
    QWEN("Qwen", "阿里巴巴", ModelRegion.DOMESTIC),
    LLAMA("Llama", "Meta", ModelRegion.INTERNATIONAL),
    MISTRAL("Mistral", "Mistral", ModelRegion.INTERNATIONAL),
    GROK("Grok", "xAI", ModelRegion.INTERNATIONAL),
    KIMI("Kimi", "月之暗面", ModelRegion.DOMESTIC),
    GLM("GLM", "智谱", ModelRegion.DOMESTIC),
    MINIMAX("MiniMax", "MiniMax", ModelRegion.DOMESTIC),
    DOUBAO("豆包", "字节跳动", ModelRegion.DOMESTIC),
    ERNIE("文心", "百度", ModelRegion.DOMESTIC),
    HUNYUAN("混元", "腾讯", ModelRegion.DOMESTIC),
    COMMAND("Command", "Cohere", ModelRegion.INTERNATIONAL),
}

private data class FamilyMarker(
    val family: ModelFamily,
    val tokens: List<String>,
)

private val FAMILY_MARKERS = listOf(
    FamilyMarker(ModelFamily.DEEPSEEK, listOf("deepseek", "深度求索")),
    FamilyMarker(ModelFamily.GPT, listOf("gpt", "openaigpt")),
    FamilyMarker(ModelFamily.CLAUDE, listOf("claude")),
    FamilyMarker(ModelFamily.GEMINI, listOf("gemini", "gemma")),
    FamilyMarker(ModelFamily.QWEN, listOf("qwen", "tongyi", "通义", "千问")),
    FamilyMarker(ModelFamily.LLAMA, listOf("llama")),
    FamilyMarker(ModelFamily.MISTRAL, listOf("mistral", "mixtral", "codestral", "ministral", "pixtral")),
    FamilyMarker(ModelFamily.GROK, listOf("grok")),
    FamilyMarker(ModelFamily.KIMI, listOf("kimi")),
    FamilyMarker(ModelFamily.GLM, listOf("glm", "chatglm")),
    FamilyMarker(ModelFamily.MINIMAX, listOf("minimax")),
    FamilyMarker(ModelFamily.DOUBAO, listOf("doubao", "豆包")),
    FamilyMarker(ModelFamily.ERNIE, listOf("ernie", "文心")),
    FamilyMarker(ModelFamily.HUNYUAN, listOf("hunyuan", "混元")),
    FamilyMarker(ModelFamily.COMMAND, listOf("command-r", "command")),
)

private fun normalizedFamilyText(value: String?): String =
    value.orEmpty().lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

internal fun detectModelFamily(vararg values: String?): ModelFamily? {
    val normalized = values.map(::normalizedFamilyText)
    return FAMILY_MARKERS.firstOrNull { marker ->
        marker.tokens.any { token ->
            val normalizedToken = normalizedFamilyText(token)
            normalized.any { it.contains(normalizedToken) }
        }
    }?.family
}

internal fun ChronicleRecord.detectedFamily(): ModelFamily? = detectModelFamily(
    model.displayName,
    model.slug,
    directoryEntry?.id,
)

internal fun ChronicleRecord.vendorLabel(): String = detectedFamily()?.vendor
    ?: canonicalVendorName(model.vendor ?: directoryEntry?.providerName)

internal fun canonicalVendorName(rawVendor: String?): String {
    val vendor = rawVendor?.trim()?.takeIf(String::isNotBlank) ?: return "未知厂商"
    val key = vendor.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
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
        "spacexai" -> "xAI"
        "xai" -> "xAI"
        else -> vendor
    }
}

internal fun ChronicleRecord.detectedRegion(): ModelRegion {
    catalogRegion?.let { return it }
    detectedFamily()?.region?.let { return it }
    return modelRegion(model.vendor)
        ?: modelRegion(directoryEntry?.providerName)
        ?: ModelRegion.ALL
}

internal fun ChronicleGroup.familySet(): Set<ModelFamily> =
    members.mapNotNull(ChronicleRecord::detectedFamily).toSet()

internal fun ChronicleGroup.vendorLabels(): Set<String> =
    members.map(ChronicleRecord::vendorLabel).toSet()

internal fun ChronicleGroup.regionSet(): Set<ModelRegion> =
    members.map(ChronicleRecord::detectedRegion).filter { it != ModelRegion.ALL }.toSet()

internal fun ChronicleGroup.matchesFamily(family: ModelFamily?): Boolean =
    family == null || family in familySet()

internal fun ChronicleGroup.matchesRegion(region: ModelRegion): Boolean =
    region == ModelRegion.ALL || region in regionSet()
