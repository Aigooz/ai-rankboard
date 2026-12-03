package com.ai.rankboard.ui.devices

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.HardwareOfferDto
import com.ai.rankboard.data.HardwareProductDto
import com.ai.rankboard.data.HardwareReviewDto
import com.ai.rankboard.data.HardwareSnapshotDto
import com.ai.rankboard.data.HardwareSourceDto
import com.ai.rankboard.data.HardwareSpecDto
import com.ai.rankboard.ui.common.AppCard
import com.ai.rankboard.ui.common.RankboardSegmentedTab
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.SectionHeader
import com.ai.rankboard.ui.common.SoftTag
import com.ai.rankboard.ui.common.isSafeBrowserUrl
import com.ai.rankboard.ui.common.openUrl
import java.time.Instant

private enum class DeviceSection(val label: String) {
    PHONES("手机"),
    CHIPS("芯片"),
    REVIEWS("第三方"),
    UPCOMING("新品"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(
    onBack: () -> Unit,
    isRoot: Boolean = false,
    vm: DeviceViewModel = viewModel(
        factory = DeviceViewModel.factory(
            LocalContext.current.applicationContext as RankboardApp,
        ),
    ),
) {
    val state by vm.state.collectAsState()
    var section by rememberSaveable { mutableStateOf(DeviceSection.PHONES) }
    var query by rememberSaveable { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            com.ai.rankboard.ui.common.MobilePageHeader(
                eyebrow = "DEVICES / 设备",
                title = "手机与芯片情报",
                subtitle = "已核验规格、第三方评测与新品线索分开呈现。",
                onBack = if (isRoot) null else onBack,
                trailing = {
                    com.ai.rankboard.ui.common.HeaderIconAction(
                        icon = Icons.Default.Refresh,
                        contentDescription = "刷新设备资料",
                        onClick = vm::refresh,
                        enabled = !state.refreshing,
                    )
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val hardware = state.hardware
            if (hardware == null || !hasHardwareContent(hardware)) {
                EmptyDevices(Modifier.fillMaxSize())
            } else {
                val upcoming = hardware.upcomingSignals
                val phones = hardware.products.filter { it.kind == "phone" }
                val chips = hardware.products.filter { it.kind == "chip" }
                val reviews = collectHardwareReviews(hardware)
                val visibleSignals = upcomingSignalsFor(upcoming, query)
                val visibleProducts = if (section == DeviceSection.PHONES) {
                    productsFor(hardware, "phone", query)
                } else if (section == DeviceSection.CHIPS) {
                    productsFor(hardware, "chip", query)
                } else {
                    emptyList()
                }
                val now = remember(upcoming.generatedAt, upcoming.observedAt) { Instant.now() }
                val showSourceHealth = upcoming.status.equals("degraded", ignoreCase = true) ||
                    upcoming.status.equals("stale", ignoreCase = true) ||
                    upcomingSourceFailures(upcoming).isNotEmpty()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "hardware-overview") {
                        HardwareOverview(
                            hardware = hardware,
                            phoneCount = phones.size,
                            chipCount = chips.size,
                            upcomingCount = upcoming.signals.size,
                        )
                    }
                    item(key = "hardware-sections") {
                        SectionTabs(
                            selected = section,
                            phoneCount = phones.size,
                            chipCount = chips.size,
                            reviewCount = reviews.size,
                            upcomingCount = upcoming.signals.size,
                            onSelect = { section = it },
                        )
                    }
                    if (section == DeviceSection.PHONES ||
                        section == DeviceSection.CHIPS ||
                        section == DeviceSection.UPCOMING
                    ) {
                        item(key = "hardware-search") {
                            SearchField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = when (section) {
                                    DeviceSection.PHONES -> "搜索品牌、型号或规格"
                                    DeviceSection.CHIPS -> "搜索芯片、制程或规格"
                                    DeviceSection.UPCOMING -> "搜索品牌、型号或来源"
                                    else -> "搜索"
                                },
                            )
                        }
                    }
                    if (section == DeviceSection.UPCOMING && showSourceHealth) {
                        item(key = "upcoming-source-health") {
                            UpcomingSourceHealth(upcoming)
                        }
                    }
                    if (state.message.isNotBlank()) {
                        item(key = "hardware-message") {
                            Text(
                                state.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    when (section) {
                        DeviceSection.PHONES -> {
                            if (visibleProducts.isEmpty()) {
                                item(key = "phone-empty") { SectionEmpty("没有匹配的手机") }
                            }
                            items(visibleProducts, key = { "phone-${it.slug}" }) { product ->
                                ProductCard(product, hardware, isPhone = true)
                            }
                        }
                        DeviceSection.CHIPS -> {
                            if (visibleProducts.isEmpty()) {
                                item(key = "chip-empty") { SectionEmpty("没有匹配的芯片") }
                            }
                            items(visibleProducts, key = { "chip-${it.slug}" }) { product ->
                                ProductCard(product, hardware, isPhone = false)
                            }
                        }
                        DeviceSection.REVIEWS -> {
                            if (reviews.isEmpty()) {
                                val sources = hardwareThirdPartySources(hardware)
                                if (sources.isEmpty()) {
                                    item(key = "review-empty") { SectionEmpty("暂无第三方评测入口") }
                                }
                                items(sources, key = { "review-source-${it.id}" }) {
                                    ThirdPartySourceCard(it)
                                }
                            } else {
                                items(reviews, key = { "review-${it.id ?: it.url}" }) {
                                    ThirdPartyReviewCard(it, hardware)
                                }
                            }
                        }
                        DeviceSection.UPCOMING -> {
                            item(key = "upcoming-radar-header") {
                                UpcomingRadarHeader(upcoming)
                            }
                            if (visibleSignals.isEmpty()) {
                                item(key = "upcoming-empty") {
                                    if (upcoming.signals.isEmpty()) {
                                        UpcomingEmptyState(upcoming)
                                    } else {
                                        SectionEmpty("没有匹配的新品线索")
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = visibleSignals,
                                    key = { index, signal ->
                                        "upcoming-" + signal.id.ifBlank {
                                            signal.url.orEmpty().ifBlank { index.toString() }
                                        }
                                    },
                                ) { _, signal ->
                                    UpcomingSignalCard(signal, upcoming, now)
                                }
                            }
                        }
                    }
                    item(key = "hardware-policy") { HardwarePolicy(hardware) }
                }
            }
        }
    }
}

@Composable
private fun HardwareOverview(
    hardware: HardwareSnapshotDto,
    phoneCount: Int,
    chipCount: Int,
    upcomingCount: Int,
) {
    val status = hardware.dataStatus
    val fontScale = LocalDensity.current.fontScale
    val metricColumns = when {
        fontScale >= 1.8f -> 1
        fontScale >= 1.3f -> 2
        else -> 4
    }
    val metrics = listOf(
        "已核验参数" to (status.curatedClaims.takeIf { it > 0 } ?: status.verifiedClaims).toString(),
        "手机" to phoneCount.toString(),
        "芯片" to chipCount.toString(),
        "雷达信号" to upcomingCount.toString(),
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Icon(
                        Icons.Default.Devices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "设备情报",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "核验目录 v${hardware.version} · " +
                            "资料核验 ${hardware.observedAt?.take(10).orEmpty().ifBlank { "日期未提供" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                SoftTag(
                    "官方规格已核验",
                    selected = true,
                    tint = MaterialTheme.colorScheme.primary,
                )
                SoftTag(
                    upcomingRadarStatusLabel(hardware.upcomingSignals.status),
                    selected = hardware.upcomingSignals.status.equals("live", ignoreCase = true),
                    tint = when {
                        hardware.upcomingSignals.status.equals("live", ignoreCase = true) ->
                            MaterialTheme.colorScheme.secondary
                        hardware.upcomingSignals.status.equals("degraded", ignoreCase = true) ||
                            hardware.upcomingSignals.status.equals("stale", ignoreCase = true) ->
                            MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                SoftTag("${status.linkOnlySources} 个仅链接来源")
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                metrics.chunked(metricColumns).forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        row.forEach { (label, value) ->
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    value,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        repeat(metricColumns - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Text(
                "核验规格与在途新品分栏展示；缺失参数不补零，信号不用于推断价格或发布日期。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionTabs(
    selected: DeviceSection,
    phoneCount: Int,
    chipCount: Int,
    reviewCount: Int,
    upcomingCount: Int,
    onSelect: (DeviceSection) -> Unit,
) {
    val useStackedLabels = LocalDensity.current.fontScale >= 1.2f
    val tabHeight = if (useStackedLabels) 56.dp else 48.dp
    val counts = mapOf(
        DeviceSection.PHONES to phoneCount,
        DeviceSection.CHIPS to chipCount,
        DeviceSection.REVIEWS to reviewCount,
        DeviceSection.UPCOMING to upcomingCount,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth(),
    ) {
        DeviceSection.entries.forEach { section ->
            val active = section == selected
            RankboardSegmentedTab(
                selected = active,
                onClick = { onSelect(section) },
                modifier = Modifier.weight(1f),
                minHeight = tabHeight,
            ) {
                if (useStackedLabels) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            section.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            (counts[section] ?: 0).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        "${section.label} ${counts[section] ?: 0}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductCard(
    product: HardwareProductDto,
    hardware: HardwareSnapshotDto,
    isPhone: Boolean,
) {
    val context = LocalContext.current
    val specs = hardware.resolvedSpecsByProduct[product.slug].orEmpty()
    var expanded by rememberSaveable(product.slug) { mutableStateOf(false) }
    val conflicts = conflictedSpecCount(specs)
    val carriers = if (isPhone) emptyList() else chipCarriers(product, hardware.products)
    val offers = if (isPhone) productOffers(hardware, product.slug) else emptyList()

    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        product.brand.orEmpty().ifBlank { if (isPhone) "品牌未提供" else "芯片厂商未提供" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    Text(
                        product.displayName.orEmpty().ifBlank { product.slug },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (!product.modelCode.isNullOrBlank() && product.modelCode != product.displayName) {
                        Text(
                            product.modelCode.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                SoftTag(
                    if (conflicts > 0) "$conflicts 项冲突" else "官方核验",
                    selected = conflicts == 0,
                    tint = if (conflicts > 0) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.secondary,
                )
            }

            if (isPhone) {
                CompactSpec("芯片", hardwareSpecText(specs["soc"]))
                CompactSpec("屏幕", phoneDisplayText(specs))
                CompactSpec("电池", phoneBatteryText(specs))
                CompactSpec("充电", phoneChargingText(specs))
                CompactSpec("重量", hardwareSpecText(specs["weight"]))
            } else {
                CompactSpec("制程", hardwareSpecText(specs["process"]))
                CompactSpec(
                    "CPU",
                    listOf(
                        hardwareSpecText(specs["cpu_name"]),
                        hardwareSpecText(specs["cpu_cores"]),
                    ).filter { it != "未获取" }.joinToString(" · ").ifBlank { "未获取" },
                )
                CompactSpec("GPU", hardwareSpecText(specs["gpu"]))
                CompactSpec("NPU", hardwareSpecText(specs["npu"] ?: specs["neural_cores"]))
                CompactSpec("频率", hardwareSpecText(specs["cpu_clock"]))
                if (carriers.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "搭载",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(58.dp).padding(top = 4.dp),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            carriers.forEach { phone ->
                                SoftTag(phone.displayName.orEmpty().ifBlank { phone.slug })
                            }
                        }
                    }
                }
            }

            LinkRow(
                links = buildList {
                    add(Triple("官方规格", product.sourceUrl, null))
                    offers.forEach { offer ->
                        add(Triple(offer.channel.orEmpty().ifBlank { "购买入口" }, offer.url, offer))
                    }
                },
                onOpen = { raw -> openUrl(context, raw) },
            )

            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
            ) {
                Text(if (expanded) "收起全部规格" else "展开全部 ${specs.size} 项参数")
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).size(18.dp),
                )
            }

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                if (specs.isEmpty()) {
                    Text(
                        "暂无可展示的已核验参数。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    sortedHardwareSpecs(specs).forEach { (_, spec) ->
                        HardwareSpecRow(spec) { raw -> openUrl(context, raw) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSpec(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp).padding(top = 1.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HardwareSpecRow(
    spec: HardwareSpecDto,
    onOpen: (String?) -> Unit,
) {
    val conflicted = spec.status == "conflicted"
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(vertical = 5.dp),
    ) {
        Text(
            spec.label.orEmpty().ifBlank { spec.fieldKey.orEmpty() },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            hardwareSpecText(spec),
            style = MaterialTheme.typography.bodyMedium,
            color = if (conflicted) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                listOfNotNull(
                    when (spec.status) {
                        "verified" -> "官方核验"
                        "conflicted" -> "冲突，主值暂不采用"
                        "third_party_only" -> "第三方仅参考"
                        else -> "状态未提供"
                    },
                    spec.observedAt?.take(10)?.takeIf { it.isNotBlank() }?.let { "核验 $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = if (conflicted) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (isSafeBrowserUrl(spec.sourceUrl)) {
                TextButton(
                    onClick = { onOpen(spec.sourceUrl) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text("来源", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (conflicted && spec.claims.isNotEmpty()) {
            spec.claims.forEach { claim ->
                Row {
                    Text(
                        "· ${hardwareClaimText(claim)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSafeBrowserUrl(claim.sourceUrl)) {
                        TextButton(
                            onClick = { onOpen(claim.sourceUrl) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        ) {
                            Text(claim.sourceId ?: "来源", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(
    links: List<Triple<String, String?, HardwareOfferDto?>>,
    onOpen: (String?) -> Unit,
) {
    val safeLinks = links.filter { isSafeBrowserUrl(it.second) }
    if (safeLinks.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        safeLinks.forEach { (label, url, _) ->
            TextButton(
                onClick = { onOpen(url) },
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 3.dp).size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun ThirdPartyReviewCard(
    review: HardwareReviewDto,
    hardware: HardwareSnapshotDto,
) {
    val context = LocalContext.current
    val source = hardwareSource(hardware, review.sourceId)
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        source?.name.orEmpty().ifBlank { review.sourceId.orEmpty().ifBlank { "第三方来源" } },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        review.title.orEmpty().ifBlank { source?.name ?: "第三方入口" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                SoftTag(hardwareSourceKindLabel(source?.kind))
            }
            val detail = review.methodology?.takeIf { it.isNotBlank() }
                ?: review.note?.takeIf { it.isNotBlank() }
                ?: source?.note
            if (!detail.isNullOrBlank()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(
                        review.observedAt?.take(10)?.takeIf { it.isNotBlank() }?.let { "核验 $it" },
                        hardwareCollectionModeLabel(review.collectionMode ?: source?.collectionMode),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (isSafeBrowserUrl(review.url)) {
                    TextButton(
                        onClick = { openUrl(context, review.url) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("打开原页", style = MaterialTheme.typography.labelMedium)
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.padding(start = 3.dp).size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThirdPartySourceCard(source: HardwareSourceDto) {
    val context = LocalContext.current
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row {
                Text(
                    source.name.ifBlank { source.id },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                SoftTag(hardwareSourceKindLabel(source.kind))
            }
            source.note?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isSafeBrowserUrl(source.url)) {
                TextButton(
                    onClick = { openUrl(context, source.url) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) {
                    Text("打开原页")
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 4.dp).size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HardwarePolicy(hardware: HardwareSnapshotDto) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        SectionHeader("来源与边界")
        Text(
            "官方规格仅在厂商来源页明确披露时录入；缺失值显示“未获取”，不以商品页推断规格。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "京东、淘宝仅作搜索购买入口，价格留空。安兔兔、DXOMARK、SOCPK、极客湾只保留原页入口，不镜像第三方名次或分数。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "新品雷达只展示公开信号及其来源标注；传闻、报道、官方预热和官宣的等级、原文窗口与缓存状态全部独立于官方规格。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "资料核验 ${hardware.observedAt?.take(10).orEmpty().ifBlank { "日期未提供" }} · 目录版本 ${hardware.version} · 快照生成 ${hardware.generatedAt?.take(10).orEmpty().ifBlank { "日期未提供" }}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyDevices(modifier: Modifier = Modifier) {
    Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Default.Devices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                "设备资料暂未提供",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "当前快照未包含设备目录；更新快照后会自动显示，不根据旧榜单推断手机规格。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionEmpty(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 20.dp),
        )
    }
}
