package com.ai.rankboard.ui.chronicle

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.rankboard.ui.common.SearchField
import com.ai.rankboard.ui.common.VendorIcon
import java.util.Locale

/** Paginated model list used by the Room-backed all-time timeline. */
@Composable
internal fun CatalogAllTimeList(
    groups: List<ChronicleGroup>,
    years: List<Int>,
    total: Int,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenJumpPicker: () -> Unit,
    expandedSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "catalog-timeline-summary") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("模型时间线", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(
                    "$total 个模型 · 已加载 ${groups.size} 个",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenJumpPicker) { Text("按年月快速跳转") }
            }
        }
        items(groups, key = { "catalog-all-${it.canonical.model.slug}" }) { group ->
            CatalogModelRow(group, expandedSlug, onToggleModel, onOpenModel)
        }
        if (hasMore) {
            item(key = "catalog-load-more") {
                TextButton(
                    onClick = onLoadMore,
                    enabled = !loadingMore,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (loadingMore) "正在加载…" else "加载更多")
                }
            }
        }
    }
}

/** Select a specific month directly from the all-time view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YearMonthJumpDialog(
    monthsByYear: Map<Int, List<ChronicleMonthBucket>>,
    onSelect: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转到年月") },
        text = {
            LazyColumn(modifier = Modifier.height(420.dp)) {
                monthsByYear.toSortedMap(compareByDescending { it }).forEach { (year, months) ->
                    stickyHeader(key = "year-month-jump-header-$year") {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            Text("$year 年", Modifier.fillMaxWidth().padding(vertical = 8.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                    items(months, key = { "year-month-jump-${it.key}" }) { month ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                val selectedYear = month.year ?: return@clickable
                                val selectedMonth = month.month ?: return@clickable
                                onSelect(selectedYear, selectedMonth)
                            }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${month.month}月", Modifier.weight(1f))
                            Text("${month.modelCount} 个", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** Month-scoped list with vendor sections and the same pagination contract. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogMonthList(
    year: Int,
    month: Int,
    count: Int,
    vendorCounts: Map<String, Int>,
    groups: List<ChronicleGroup>,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    expandedSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val loadedSections = remember(groups) { groups.groupBy { it.canonical.vendorLabel() } }
    val sectionNames = (vendorCounts.keys + loadedSections.keys).sorted()
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp),
    ) {
        item(key = "catalog-month-summary-$year-$month") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("${year}年${month}月 · $count 个模型", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("已加载 ${groups.size} 个", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        sectionNames.forEach { vendor ->
            val members = loadedSections[vendor].orEmpty()
            val sectionKey = "catalog-month:$vendor"
            val collapsed = sectionKey in collapsedSections
            stickyHeader(key = "catalog-vendor-header-$vendor") {
                CatalogVendorHeader(vendor, vendorCounts[vendor] ?: members.size, !collapsed) { onToggleSection(sectionKey) }
            }
            if (!collapsed) {
                items(members, key = { "catalog-month-$year-$month-${it.canonical.model.slug}" }) { group ->
                    CatalogModelRow(group, expandedSlug, onToggleModel, onOpenModel)
                }
            }
        }
        if (hasMore) {
            item(key = "catalog-month-load-more") {
                TextButton(onClick = onLoadMore, enabled = !loadingMore, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loadingMore) "正在加载…" else "加载更多")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CatalogUnknownDateList(
    groups: List<ChronicleGroup>,
    total: Int,
    vendorCounts: Map<String, Int>,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    collapsedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    expandedSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val loadedSections = remember(groups) { groups.groupBy { it.canonical.vendorLabel() } }
    val sectionNames = (vendorCounts.keys + loadedSections.keys).sorted()
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp),
    ) {
        item(key = "unknown-date-summary") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("${UNKNOWN_YEAR} · $total 个模型", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("已加载 ${groups.size} 个", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        sectionNames.forEach { vendor ->
            val members = loadedSections[vendor].orEmpty()
            val sectionKey = "unknown-date:$vendor"
            val collapsed = sectionKey in collapsedSections
            stickyHeader(key = "unknown-date-vendor-$vendor") {
                CatalogVendorHeader(vendor, vendorCounts[vendor] ?: members.size, !collapsed) { onToggleSection(sectionKey) }
            }
            if (!collapsed) {
                items(members, key = { "unknown-date-${it.canonical.model.slug}" }) { group ->
                    CatalogModelRow(group, expandedSlug, onToggleModel, onOpenModel)
                }
            }
        }
        if (hasMore) item(key = "unknown-date-load-more") {
            TextButton(onClick = onLoadMore, enabled = !loadingMore, modifier = Modifier.fillMaxWidth()) {
                Text(if (loadingMore) "正在加载…" else "加载更多")
            }
        }
    }
}

@Composable
private fun CatalogModelRow(
    group: ChronicleGroup,
    expandedSlug: String?,
    onToggleModel: (String) -> Unit,
    onOpenModel: (String) -> Unit,
) {
    val record = group.canonical
    val slug = record.model.slug
    val vendor = record.vendorLabel()
    val expanded = expandedSlug == slug
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            VendorIcon(vendor = vendor, size = 27.dp)
            Column(
                modifier = Modifier.weight(1f).clickable { onOpenModel(slug) }.padding(horizontal = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(record.model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(record.date?.toString() ?: UNKNOWN_YEAR, vendor).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            record.results.firstNotNullOfOrNull { it.score }?.let { score ->
                Text(catalogNumber(score), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { onToggleModel(slug) }) {
                Icon(Icons.Filled.ExpandMore, contentDescription = if (expanded) "收起模型来源" else "展开模型来源", modifier = Modifier.rotate(if (expanded) 180f else 0f))
            }
        }
        if (expanded) {
            Column(Modifier.padding(start = 36.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                group.members.forEach { member ->
                    member.directoryEntry?.let { entry ->
                        Text(entry.providerName, style = MaterialTheme.typography.labelLarge)
                        Text("输入 ${entry.input?.let(::catalogNumber) ?: "未知"} · 输出 ${entry.output?.let(::catalogNumber) ?: "未知"} USD / 百万 token", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

@Composable
private fun CatalogVendorHeader(vendor: String, count: Int, expanded: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        VendorIcon(vendor = vendor, size = 22.dp)
        Text(vendor, modifier = Modifier.weight(1f).padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
        Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Filled.ExpandMore, null, modifier = Modifier.rotate(if (expanded) 180f else 0f))
    }
    HorizontalDivider()
}

@Composable
internal fun VendorPickerDialog(
    vendors: List<Pair<String, Int>>,
    query: String,
    onQueryChange: (String) -> Unit,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择厂商") },
        text = {
            Column {
                SearchField(value = query, onValueChange = onQueryChange, placeholder = "搜索厂商")
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    items(vendors.filter { it.first.contains(query, ignoreCase = true) }, key = { "catalog-vendor-${it.first}" }) { (vendor, count) ->
                        Row(Modifier.fillMaxWidth().clickable { onToggle(vendor) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            VendorIcon(vendor = vendor, size = 23.dp)
                            Text(vendor, modifier = Modifier.weight(1f).padding(start = 9.dp))
                            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (vendor in selected) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}

@Composable
internal fun FamilyPickerDialog(
    families: Map<ModelFamily, Int>,
    selected: Set<ModelFamily>,
    onToggle: (ModelFamily) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择系列") },
        text = {
            LazyColumn(modifier = Modifier.height(360.dp)) {
                items(families.entries.sortedByDescending { it.value }, key = { "catalog-family-${it.key.name}" }) { (family, count) ->
                    Row(Modifier.fillMaxWidth().clickable { onToggle(family) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(family.label, modifier = Modifier.weight(1f))
                        Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (family in selected) Text("  ✓", color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}

@Composable
internal fun YearJumpDialog(years: List<Int>, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转到年份") },
        text = {
            LazyColumn(modifier = Modifier.height(360.dp)) {
                items(years, key = { "catalog-year-$it" }) { year ->
                    Text("${year}年", modifier = Modifier.fillMaxWidth().clickable { onSelect(year) }.padding(vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

private fun catalogNumber(value: Double): String = String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')
