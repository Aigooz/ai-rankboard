package com.ai.rankboard.ui.devices

import com.ai.rankboard.data.HardwareOfferDto
import com.ai.rankboard.data.HardwareProductDto
import com.ai.rankboard.data.HardwareReviewDto
import com.ai.rankboard.data.HardwareSnapshotDto
import com.ai.rankboard.data.HardwareSourceDto
import com.ai.rankboard.data.HardwareSpecDto
import com.ai.rankboard.data.HardwareUpcomingDto
import com.ai.rankboard.data.HardwareUpcomingSignalDto
import com.ai.rankboard.data.HardwareUpcomingSourceDto
import com.ai.rankboard.data.matchesModelQuery
import com.google.gson.JsonElement
import java.math.BigDecimal
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale

val HARDWARE_FIELD_ORDER = listOf(
    "display_size", "display_type", "resolution", "refresh_rate", "peak_brightness",
    "soc", "cpu_name", "cpu_cores", "cpu_clock", "gpu", "gpu_cores", "npu", "neural_cores",
    "process", "battery", "battery_life", "charging_power", "wireless_charging",
    "weight", "dimensions", "water_resistance", "screen_material",
    "storage", "memory", "rear_camera", "front_camera",
    "wifi", "bluetooth", "nfc", "usb", "uwb", "sim", "network",
)

private fun JsonElement?.plainValue(): String? {
    if (this == null || isJsonNull) return null
    if (isJsonPrimitive) {
        return if (asJsonPrimitive.isNumber) {
            runCatching {
                BigDecimal(asJsonPrimitive.asString).stripTrailingZeros().toPlainString()
            }.getOrDefault(asJsonPrimitive.asString)
        } else {
            asJsonPrimitive.asString
        }.takeIf { it.isNotBlank() }
    }
    return toString().takeIf { it.isNotBlank() && it != "null" }
}

fun hardwareValueText(
    value: JsonElement?,
    unit: String? = null,
    status: String? = null,
): String {
    if (status == "conflicted") return "存在冲突"
    val text = value.plainValue() ?: return "未获取"
    val suffix = unit?.trim().orEmpty()
    return if (suffix.isEmpty() || text.contains(suffix)) text else "$text $suffix"
}

fun hardwareSpecText(spec: HardwareSpecDto?): String =
    hardwareValueText(spec?.value, spec?.unit, spec?.status)

fun hardwareClaimText(claim: com.ai.rankboard.data.HardwareSpecClaimDto): String =
    hardwareValueText(claim.value, claim.unit)

fun phoneBatteryText(specs: Map<String, HardwareSpecDto>): String {
    val battery = specs["battery"]
    if (battery?.value != null && hardwareSpecText(battery) != "未获取") {
        return hardwareSpecText(battery)
    }
    val life = specs["battery_life"]
    if (life?.value != null && hardwareSpecText(life) != "未获取") {
        val label = life.label.orEmpty()
        val prefix = when {
            "视频" in label -> "视频续航"
            "续航" in label -> label.removeSuffix("时长")
            else -> "官方续航"
        }
        return "$prefix ${hardwareSpecText(life)}"
    }
    return "未获取"
}

fun phoneDisplayText(specs: Map<String, HardwareSpecDto>): String = listOfNotNull(
    hardwareSpecText(specs["display_size"]).takeUnless { it == "未获取" },
    hardwareSpecText(specs["resolution"]).takeUnless { it == "未获取" },
    hardwareSpecText(specs["refresh_rate"]).takeUnless { it == "未获取" },
).joinToString(" · ").ifBlank { "未获取" }

fun phoneChargingText(specs: Map<String, HardwareSpecDto>): String = listOfNotNull(
    hardwareSpecText(specs["charging_power"]).takeUnless { it == "未获取" }
        ?.let { "快充条件 $it" },
    hardwareSpecText(specs["wireless_charging"]).takeUnless { it == "未获取" }
        ?.let { "无线 $it" },
).joinToString(" · ").ifBlank { "未获取" }

fun sortedHardwareSpecs(specs: Map<String, HardwareSpecDto>): List<Pair<String, HardwareSpecDto>> =
    specs.entries.sortedWith(
        compareBy<Map.Entry<String, HardwareSpecDto>> {
            HARDWARE_FIELD_ORDER.indexOf(it.key).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
        }.thenBy { it.value.label.orEmpty().ifBlank { it.key } },
    ).map { it.key to it.value }

fun verifiedSpecCount(specs: Map<String, HardwareSpecDto>): Int =
    specs.values.count { it.status == "verified" && it.value != null }

fun conflictedSpecCount(specs: Map<String, HardwareSpecDto>): Int =
    specs.values.count { it.status == "conflicted" }

fun productsFor(
    hardware: HardwareSnapshotDto,
    kind: String,
    query: String,
): List<HardwareProductDto> {
    val specs = hardware.resolvedSpecsByProduct
    return hardware.products.filter { product ->
        product.kind == kind && (
            matchesModelQuery(query, product.brand, product.displayName, product.modelCode, product.slug) ||
                specs[product.slug].orEmpty().values.any {
                    matchesModelQuery(query, it.label, hardwareSpecText(it))
                }
            )
    }
}

fun hasHardwareContent(hardware: HardwareSnapshotDto): Boolean =
    hardware.products.isNotEmpty() ||
        hardware.reviews.isNotEmpty() ||
        hardware.reviewsByProduct.values.any { it.isNotEmpty() } ||
        hardware.sources.isNotEmpty() ||
        hardware.upcomingSignals.signals.isNotEmpty() ||
        hardware.upcomingSignals.sources.isNotEmpty()

fun upcomingSignalsFor(
    upcoming: HardwareUpcomingDto,
    query: String,
): List<HardwareUpcomingSignalDto> {
    val brandAliases = listOf("三星", "Samsung")
    return upcoming.signals.filter { signal ->
        val localizedBrand = if (
            signal.brand.equals("Samsung", ignoreCase = true) ||
            signal.productHint.orEmpty().startsWith("Galaxy", ignoreCase = true)
        ) brandAliases.joinToString(" ") else ""
        matchesModelQuery(
            query,
            signal.title,
            signal.brand,
            localizedBrand,
            signal.productHint,
            signal.category,
            upcomingCategoryLabel(signal.category),
            signal.sourceName,
            signal.sourceId,
        )
    }
}

fun chipCarriers(
    chip: HardwareProductDto,
    products: List<HardwareProductDto>,
): List<HardwareProductDto> = products.filter {
    it.kind == "phone" && it.socSlug == chip.slug
}

fun productOffers(
    hardware: HardwareSnapshotDto,
    productSlug: String,
): List<HardwareOfferDto> =
    hardware.offersByProduct[productSlug].orEmpty().filter { it.price == null }

fun collectHardwareReviews(hardware: HardwareSnapshotDto): List<HardwareReviewDto> {
    val nested = hardware.reviewsByProduct.values.flatten()
    val seen = mutableSetOf<String>()
    return (hardware.reviews + nested).filter { review ->
        val id = review.id?.trim().orEmpty()
        val key = id.ifBlank {
            listOf(review.sourceId, review.title, review.url).joinToString("|")
        }
        seen.add(key)
    }.filter { !it.url.isNullOrBlank() }
        .sortedWith(
            compareByDescending<HardwareReviewDto> { it.observedAt.orEmpty() }
                .thenBy { it.title.orEmpty() },
        )
}

fun hardwareThirdPartySources(hardware: HardwareSnapshotDto): List<HardwareSourceDto> =
    hardware.sources.filter {
        it.collectionMode == "link_only" &&
            it.id in setOf("antutu", "dxomark", "socpk", "geekerwan")
    }

fun hardwareSource(hardware: HardwareSnapshotDto, sourceId: String?): HardwareSourceDto? =
    hardware.sources.firstOrNull { it.id == sourceId }

fun hardwareSourceKindLabel(kind: String?): String = when (kind) {
    "independent_benchmark" -> "独立性能榜"
    "independent_review" -> "独立评测"
    "independent_database" -> "芯片资料库"
    "manufacturer" -> "厂商官方"
    "chipset_manufacturer" -> "芯片厂商"
    "retail" -> "零售渠道"
    else -> kind?.takeIf { it.isNotBlank() } ?: "来源类型未提供"
}

fun hardwareCollectionModeLabel(mode: String?): String =
    if (mode == "curated") "人工核验" else "仅链接，未自动采集"

fun shortHardwareSourceName(source: HardwareSourceDto): String = when (source.id) {
    "geekerwan" -> "极客湾"
    "socpk" -> "SOCPK"
    "antutu" -> "安兔兔"
    "dxomark" -> "DXOMARK"
    else -> source.name.ifBlank { source.id }
}

fun upcomingEvidenceLabel(level: String?): String = when (level?.lowercase(Locale.ROOT)) {
    "rumor" -> "传闻"
    "reported" -> "媒体报道"
    "teased" -> "官方预告"
    "announced" -> "官方公布"
    else -> "证据未标注"
}

fun upcomingFreshnessLabel(freshness: String?): String = when (freshness?.lowercase(Locale.ROOT)) {
    "new" -> "刚发布"
    "recent" -> "近期"
    "aging" -> "较早"
    "stale" -> "缓存信号"
    else -> "时效未标注"
}

fun upcomingRadarStatusLabel(status: String?): String = when (status?.lowercase(Locale.ROOT)) {
    "live" -> "信号在线"
    "degraded" -> "部分来源异常"
    "stale" -> "仅展示缓存"
    "empty" -> "暂无新信号"
    "unavailable" -> "暂不可用"
    else -> "状态未提供"
}

fun upcomingSourceStatusLabel(status: String?): String = when (status?.lowercase(Locale.ROOT)) {
    "ok" -> "正常"
    "error" -> "异常"
    "stale" -> "陈旧"
    "degraded" -> "部分可用"
    else -> "状态未提供"
}

fun upcomingCategoryLabel(category: String?): String = when (category?.lowercase(Locale.ROOT)) {
    "phone" -> "手机"
    "chip", "chipset" -> "芯片"
    "device", "hardware" -> "设备"
    else -> category?.trim()?.takeIf { it.isNotBlank() } ?: "分类未标注"
}

fun upcomingExpectedWindowText(window: String?): String =
    window?.trim()?.takeIf { it.isNotBlank() } ?: "官方未公布"

private fun upcomingInstant(value: String?): Instant? {
    val text = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { Instant.parse(text) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
}

fun upcomingPublicationAgeLabel(
    publishedAt: String?,
    now: Instant = Instant.now(),
): String {
    val published = upcomingInstant(publishedAt) ?: return "发布时间未提供"
    val elapsed = Duration.between(published, now).coerceAtLeast(Duration.ZERO)
    val hours = elapsed.toHours()
    val days = elapsed.toDays()
    return when {
        elapsed.toMinutes() < 1 -> "刚刚"
        hours < 1 -> "${elapsed.toMinutes()} 分钟前"
        hours < 24 -> "$hours 小时前"
        days < 30 -> "$days 天前"
        days < 365 -> "${days / 30} 个月前"
        else -> "${days / 365} 年前"
    }
}

fun upcomingPublicationDateLabel(publishedAt: String?): String {
    val text = publishedAt?.trim()?.takeIf { it.isNotBlank() } ?: return "日期未提供"
    return runCatching { OffsetDateTime.parse(text).toLocalDate().toString() }.getOrNull()
        ?: upcomingInstant(text)?.atZone(ZoneOffset.UTC)?.toLocalDate()?.toString()
        ?: "日期未提供"
}

fun safeUpcomingUrl(raw: String?): String? = runCatching {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return@runCatching null
    val uri = URI(value)
    val safe = uri.scheme?.equals("https", ignoreCase = true) == true &&
        uri.isAbsolute &&
        !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null &&
        uri.rawAuthority?.contains('@') == false &&
        value.none { it.isWhitespace() || it == '\\' || it.isISOControl() }
    value.takeIf { safe }
}.getOrNull()

fun upcomingSourceFailures(upcoming: HardwareUpcomingDto): List<HardwareUpcomingSourceDto> =
    upcoming.sources.filter { !it.status.equals("ok", ignoreCase = true) }

fun upcomingSignalSource(
    signal: HardwareUpcomingSignalDto,
    upcoming: HardwareUpcomingDto,
): HardwareUpcomingSourceDto? =
    upcoming.sources.firstOrNull { it.id == signal.sourceId }
