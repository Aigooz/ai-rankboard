import Foundation
import SwiftUI
import UIKit

struct DevicesView: View {
    @ObservedObject var store: SnapshotStore
    var embedsNavigation = true
    @State private var section: HardwareSection = .phones
    @State private var searchText = ""

    private var hardware: HardwareCatalog { store.snapshot.hardware }

    private var phoneProducts: [HardwareProduct] {
        hardware.products
            .filter { $0.kindCaseInsensitive == "phone" }
            .sorted {
                let brandOrder = $0.brand.localizedStandardCompare($1.brand)
                return brandOrder == .orderedSame
                    ? $0.displayName.localizedStandardCompare($1.displayName) == .orderedAscending
                    : brandOrder == .orderedAscending
            }
    }

    private var chipProducts: [HardwareProduct] {
        hardware.products
            .filter { $0.kindCaseInsensitive == "chip" }
            .sorted { $0.displayName.localizedStandardCompare($1.displayName) == .orderedAscending }
    }

    private var thirdPartySources: [HardwareSource] {
        hardware.sources
            .filter {
                $0.normalizedKind.contains("independent")
                    && hardwareWebURL($0.url) != nil
            }
            .sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
    }

    private var upcomingSignals: [UpcomingSignal] {
        let normalized = normalizedHardwareSearch(searchText)
        return (hardware.upcomingSignals?.signals ?? [])
            .filter { signal in
                hardwareWebURL(signal.url) != nil
                    && (normalized.isEmpty || upcomingSearchFields(signal).contains {
                        normalizedHardwareSearch($0).contains(normalized)
                    })
            }
            .sorted { ($0.publishedAt ?? "") > ($1.publishedAt ?? "") }
    }

    private var upcomingSources: [UpcomingSource] {
        (hardware.upcomingSignals?.sources ?? [])
            .sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
    }

    private var healthyUpcomingSources: Int {
        upcomingSources.filter { $0.normalizedStatus == "ok" }.count
    }

    private var currentRadarStatus: UpcomingStatusStyle {
        upcomingStatusStyle(hardware.upcomingSignals?.status ?? "")
    }

    private func upcomingSourceHealthLabel() -> String {
        guard !upcomingSources.isEmpty else {
            return "雷达来源未提供"
        }
        return "\(healthyUpcomingSources)/\(upcomingSources.count) 个来源正常"
    }

    private var hasCatalogData: Bool {
        !hardware.products.isEmpty
            || !hardware.reviews.isEmpty
            || !hardware.sources.isEmpty
            || hardware.upcomingSignals != nil
    }

    var body: some View {
        if embedsNavigation {
            NavigationStack {
                catalog
            }
        } else {
            catalog
        }
    }

    private var catalog: some View {
        Group {
            if !hasCatalogData {
                ContentUnavailableView(
                    "暂无硬件数据",
                    systemImage: "iphone",
                    description: Text(
                        store.message.isEmpty
                            ? "当前快照尚未包含设备目录，请刷新后再试。"
                            : "当前快照尚未包含设备目录。"
                    )
                )
            } else {
                List {
                    Section {
                        devicesHeader
                            .listRowInsets(EdgeInsets())
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                    }

                    Section {
                        sectionSelector
                            .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
                            .listRowBackground(Color.clear)
                            .listRowSeparator(.hidden)
                    }

                    if section == .phones || section == .chips {
                        statusSection
                    }

                    content
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
                .background(Color(.systemGroupedBackground))
                .searchable(
                    text: $searchText,
                    placement: .navigationBarDrawer(displayMode: .automatic),
                    prompt: searchPrompt
                )
            }
        }
        .navigationTitle("设备库")
        .toolbarTitleDisplayMode(.inline)
        .refreshable {
            await store.refresh()
        }
    }

    private var devicesHeader: some View {
        VStack(alignment: .leading, spacing: 12) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .top, spacing: 12) {
                    devicesHeaderTitle
                    Spacer(minLength: 8)
                    devicesHeaderSignalBadge
                }
                VStack(alignment: .leading, spacing: 10) {
                    devicesHeaderTitle
                    devicesHeaderSignalBadge
                }
            }

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 14) {
                    devicesHeaderVerification
                    devicesHeaderSourceHealth
                }
                VStack(alignment: .leading, spacing: 6) {
                    devicesHeaderVerification
                    devicesHeaderSourceHealth
                }
            }

            Text(
                "\(phoneProducts.count) 款手机 · \(chipProducts.count) 款芯片"
                    + " · \(upcomingSignals.count) 条在途线索"
            )
            .font(.caption2.monospacedDigit())
            .foregroundStyle(Color.white.opacity(0.68))
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(devicesDeepTeal, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .stroke(Color.white.opacity(0.08), lineWidth: 1)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 4)
    }

    private var devicesHeaderTitle: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Image(systemName: "antenna.radiowaves.left.and.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(devicesAmber)
                Text("设备与芯片情报")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(.white)
            }
            Text("事实规格与新品线索分开呈现")
                .font(.caption)
                .foregroundStyle(Color.white.opacity(0.72))
                .fixedSize(horizontal: false, vertical: true)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private var devicesHeaderSignalBadge: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("\(upcomingSignals.count)")
                .font(.title3.weight(.bold).monospacedDigit())
                .foregroundStyle(devicesAmber)
            Text("条在途线索")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Color.white.opacity(0.78))
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .stroke(devicesAmber.opacity(0.34), lineWidth: 1)
        }
        .fixedSize(horizontal: true, vertical: true)
    }

    private var devicesHeaderVerification: some View {
        Label(
            "\(hardware.dataStatus?.verifiedClaims ?? 0) 项规格已核验",
            systemImage: "checkmark.seal.fill"
        )
        .foregroundStyle(devicesGreen)
    }

    private var devicesHeaderSourceHealth: some View {
        Label(
            upcomingSourceHealthLabel(),
            systemImage: currentRadarStatus.icon
        )
        .foregroundStyle(currentRadarStatus.color)
    }

    private var sectionSelector: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(HardwareSection.allCases) { item in
                    let selected = section == item
                    Button {
                        section = item
                    } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 6) {
                            Image(systemName: item.icon)
                                .font(.caption.weight(.semibold))
                            Text(item.title)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                            if item == .radar {
                                Text("\(upcomingSignals.count)")
                                    .font(.caption2.weight(.bold).monospacedDigit())
                                    .foregroundStyle(selected ? Color.white : evidenceAmber)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(
                                        selected
                                            ? Color.white.opacity(0.16)
                                            : evidenceAmber.opacity(0.12),
                                        in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                                    )
                            }
                        }
                        .foregroundStyle(selected ? Color.white : Color.primary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .background(
                            selected ? devicesDeepTeal : Color(.secondarySystemGroupedBackground),
                            in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                        )
                        .overlay {
                            RoundedRectangle(cornerRadius: 9, style: .continuous)
                                .stroke(
                                    selected ? Color.clear : Color.secondary.opacity(0.22),
                                    lineWidth: 1
                                )
                        }
                        .contentShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(item.title)
                    .accessibilityValue(selected ? "已选择" : "")
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(.vertical, 1)
        }
        .scrollClipDisabled()
        .accessibilityElement(children: .contain)
        .accessibilityLabel("设备目录分区")
    }

    private var searchPrompt: String {
        switch section {
        case .phones: return "搜索手机品牌、型号或规格"
        case .chips: return "搜索芯片、制程或规格"
        case .radar: return "搜索新品型号、品牌或来源"
        case .reviews: return "搜索第三方来源"
        }
    }

    private var statusSection: some View {
        Section {
            VStack(alignment: .leading, spacing: 7) {
                if let dataStatus = hardware.dataStatus {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 12) {
                            Label("\(dataStatus.verifiedClaims) 项已核验", systemImage: "checkmark.seal.fill")
                                .foregroundStyle(.green)
                            if dataStatus.conflictedClaims > 0 {
                                Label(
                                    "\(dataStatus.conflictedClaims) 项存在冲突",
                                    systemImage: "exclamationmark.triangle.fill"
                                )
                                .foregroundStyle(.red)
                            }
                            Spacer(minLength: 0)
                            observedLabel
                        }
                        VStack(alignment: .leading, spacing: 5) {
                            Label("\(dataStatus.verifiedClaims) 项已核验", systemImage: "checkmark.seal.fill")
                                .foregroundStyle(.green)
                            if dataStatus.conflictedClaims > 0 {
                                Label(
                                    "\(dataStatus.conflictedClaims) 项存在冲突",
                                    systemImage: "exclamationmark.triangle.fill"
                                )
                                .foregroundStyle(.red)
                            }
                            observedLabel
                        }
                    }
                } else {
                    observedLabel
                }

                Text("\(phoneProducts.count) 款手机 · \(chipProducts.count) 款芯片 · \(hardware.reviews.count) 个第三方评测入口")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .font(.caption.weight(.semibold))
            .padding(.vertical, 2)
        }
    }

    private var observedLabel: some View {
        Text("观察日期 \(shortDate(hardware.observedAt))")
            .font(.caption)
            .foregroundStyle(.secondary)
    }

    @ViewBuilder
    private var content: some View {
        switch section {
        case .phones:
            let filtered = filteredProducts(phoneProducts)
            if filtered.isEmpty {
                emptySection(
                    "没有匹配的手机",
                    message: searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        ? "当前快照没有手机目录。"
                        : "换一个品牌或型号关键词试试。"
                )
            } else {
                Section("手机") {
                    ForEach(filtered) { product in
                        productRow(product, kind: .phone)
                    }
                }
            }
        case .chips:
            let filtered = filteredProducts(chipProducts)
            if filtered.isEmpty {
                emptySection(
                    "没有匹配的芯片",
                    message: searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        ? "当前快照没有移动芯片目录。"
                        : "换一个芯片名称或参数关键词试试。"
                )
            } else {
                Section("芯片") {
                    ForEach(filtered) { product in
                        productRow(product, kind: .chip)
                    }
                }
            }
        case .reviews:
            let filteredReviews = filteredThirdPartyReviews
            let filteredSources = filteredThirdPartySources
            if filteredReviews.isEmpty {
                if filteredSources.isEmpty {
                    emptySection("暂无第三方评测", message: "当前快照没有可用的第三方评测入口。")
                } else {
                    Section {
                        Text("当前快照未附评测说明，以下仅保留已验证可用的原始页面入口。")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                        ForEach(filteredSources.indices, id: \.self) { index in
                            let source = filteredSources[index]
                            sourceLinkRow(
                                title: source.name,
                                sourceName: source.name,
                                kind: source.normalizedKind,
                                url: hardwareWebURL(source.url)
                            )
                        }
                    } header: {
                        Text("第三方评测")
                    }
                }
            } else {
                Section {
                    ForEach(filteredReviews.indices, id: \.self) { index in
                        reviewRow(filteredReviews[index])
                    }
                } header: {
                    Text("第三方评测")
                } footer: {
                    Text("仅保留来源入口、测试口径与观察日期，不转载或推测分数、名次。")
                }
            }
        case .radar:
            radarContent
        }
    }

    private var filteredThirdPartyReviews: [HardwareReview] {
        let normalized = normalizedHardwareSearch(searchText)
        guard !normalized.isEmpty else { return hardware.reviews }
        return hardware.reviews.filter { review in
            [
                review.title,
                review.methodology,
                review.sourceId,
                hardware.source(id: review.sourceId)?.name,
            ]
            .compactMap { $0 }
            .contains { normalizedHardwareSearch($0).contains(normalized) }
        }
    }

    private var filteredThirdPartySources: [HardwareSource] {
        let normalized = normalizedHardwareSearch(searchText)
        guard !normalized.isEmpty else { return thirdPartySources }
        return thirdPartySources.filter {
            normalizedHardwareSearch(
                [$0.name, $0.kind, $0.note]
                    .compactMap { $0 }
                    .joined(separator: " ")
            )
                .contains(normalized)
        }
    }

    private func filteredProducts(_ products: [HardwareProduct]) -> [HardwareProduct] {
        let normalized = normalizedHardwareSearch(searchText)
        guard !normalized.isEmpty else { return products }
        return products.filter { product in
            let specs = (hardware.resolvedSpecsByProduct[product.slug] ?? [:])
                .values
                .flatMap { [$0.label, $0.visibleDisplayValue] }
            return ([product.brand, product.displayName, product.modelCode, product.slug] + specs)
                .compactMap { $0 }
                .contains { normalizedHardwareSearch($0).contains(normalized) }
        }
    }

    @ViewBuilder
    private var radarContent: some View {
        if let radar = hardware.upcomingSignals {
            Section {
                radarOverview(radar)
            }

            if upcomingSignals.isEmpty {
                Section {
                    radarEmptyState(radar)
                }
            } else {
                Section {
                    radarEvidenceSummary(upcomingSignals)
                } header: {
                    Text("证据构成")
                }

                Section {
                    ForEach(upcomingSignals.indices, id: \.self) { index in
                        upcomingSignalRow(upcomingSignals[index])
                    }
                } header: {
                    Text("在途线索")
                } footer: {
                    Text("线索只用于观察公开信号，不生成手机规格、芯片参数或发布日期。")
                }
            }

            if !upcomingSources.isEmpty {
                Section {
                    ForEach(upcomingSources.indices, id: \.self) { index in
                        upcomingSourceRow(upcomingSources[index])
                    }
                } header: {
                    Text("来源状态")
                } footer: {
                    Text("来源异常时，缓存线索会标注时效；恢复抓取后再更新状态。")
                }
            }

            Section {
                upcomingRadarBoundary
            }
        } else {
            emptySection(
                "暂无新品雷达",
                message: "当前快照尚未包含手机与芯片的新品线索。"
            )
        }
    }

    private func radarOverview(_ radar: UpcomingSignals) -> some View {
        let status = upcomingStatusStyle(radar.status)

        return VStack(alignment: .leading, spacing: 9) {
            Text("新品雷达")
                .font(.headline)
                .fixedSize(horizontal: false, vertical: true)

            Text("只收录仍处有效期、可回到原始报道的手机与芯片线索。")
                .font(.caption)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            upcomingStatusBadge(status)

            Text(status.detail)
                .font(.caption)
                .fixedSize(horizontal: false, vertical: true)

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) {
                    Text(upcomingObservationLabel(radar))
                    Text(upcomingSourceHealthLabel())
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(upcomingObservationLabel(radar))
                    Text(upcomingSourceHealthLabel())
                }
            }
            .font(.caption2.monospacedDigit())
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 4)
    }

    private func radarEvidenceSummary(_ signals: [UpcomingSignal]) -> some View {
        LazyVGrid(
            columns: [GridItem(.adaptive(minimum: 116), alignment: .leading)],
            alignment: .leading,
            spacing: 7
        ) {
            ForEach(["rumor", "reported", "teased", "announced"], id: \.self) { level in
                let style = upcomingEvidenceStyle(level)
                let count = signals.filter { $0.evidenceLevel == level }.count

                VStack(alignment: .leading, spacing: 2) {
                    Label(style.label, systemImage: style.icon)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(style.color)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("\(count)")
                        .font(.subheadline.weight(.bold).monospacedDigit())
                }
            }
        }
        .padding(.vertical, 2)
    }

    private func upcomingSignalRow(_ signal: UpcomingSignal) -> some View {
        let evidence = upcomingEvidenceStyle(signal.evidenceLevel)
        let freshness = upcomingFreshnessStyle(signal.freshness)
        let originalURL = hardwareWebURL(signal.url)

        return VStack(alignment: .leading, spacing: 9) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    upcomingEvidenceBadge(evidence)
                    upcomingFreshnessBadge(freshness)
                }
                VStack(alignment: .leading, spacing: 6) {
                    upcomingEvidenceBadge(evidence)
                    upcomingFreshnessBadge(freshness)
                }
            }

            Text(upcomingProductLabel(signal))
                .font(.subheadline.weight(.semibold))
                .fixedSize(horizontal: false, vertical: true)

            Text(upcomingTitle(signal))
                .font(.headline)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)

            VStack(alignment: .leading, spacing: 8) {
                upcomingSignalFact(
                    label: "发布时间",
                    value: upcomingPublicationLabel(signal.publishedAt)
                )
                upcomingSignalFact(
                    label: "预期窗口",
                    value: upcomingExpectedWindow(signal.expectedWindow)
                )
                upcomingSignalFact(
                    label: "来源署名",
                    value: upcomingAttribution(signal)
                )
            }
            .padding(10)
            .background(
                Color.secondary.opacity(0.06),
                in: RoundedRectangle(cornerRadius: 9, style: .continuous)
            )

            if let originalURL {
                Link(destination: originalURL) {
                    Label("查看原始报道", systemImage: "arrow.up.right.square")
                        .font(.caption.weight(.semibold))
                }
            } else {
                Label("原始链接未通过安全校验", systemImage: "exclamationmark.triangle")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.leading, 10)
        .padding(.vertical, 6)
        .overlay(alignment: .leading) {
            Capsule()
                .fill(evidence.color.opacity(signal.freshness == "stale" ? 0.5 : 0.78))
                .frame(width: 3)
                .padding(.vertical, 4)
        }
    }

    private func upcomingSourceRow(_ source: UpcomingSource) -> some View {
        let healthy = source.normalizedStatus == "ok"
        let color = healthy ? evidenceGreen : evidenceAmber
        let name = hardwareFirstNonEmpty(source.name, source.id) ?? "来源未标注"

        return VStack(alignment: .leading, spacing: 6) {
            Text(name)
                .font(.subheadline.weight(.semibold))
                .fixedSize(horizontal: false, vertical: true)

            Label(
                upcomingSourceStatusLabel(source.normalizedStatus),
                systemImage: healthy ? "checkmark.circle.fill" : "exclamationmark.circle.fill"
            )
            .font(.caption.weight(.semibold))
            .foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true)

            Text("\(max(0, source.itemCount)) 条线索 · \(upcomingTierLabel(source.tier))")
                .font(.caption2.monospacedDigit())
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            if let lastSuccessAt = hardwareFirstNonEmpty(source.lastSuccessAt) {
                Text("最近成功 \(shortDate(lastSuccessAt))")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }

            if let checkedAt = hardwareFirstNonEmpty(source.checkedAt) {
                Text("最近检查 \(shortDate(checkedAt))")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }

            if !healthy, let error = hardwareFirstNonEmpty(source.error) {
                Text(error)
                    .font(.caption2)
                    .foregroundStyle(evidenceAmber)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if let sourceURL = hardwareWebURL(source.url) {
                Link(destination: sourceURL) {
                    Label("打开来源主页", systemImage: "arrow.up.right.square")
                        .font(.caption2.weight(.semibold))
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func radarEmptyState(_ radar: UpcomingSignals) -> some View {
        let status = upcomingStatusStyle(radar.status)
        let title: String
        let detail: String

        switch status.key {
        case "unavailable":
            title = "新品雷达暂不可用"
            detail = "当前没有可用来源或缓存，本站不会生成替代线索。"
        case "degraded", "stale":
            title = "暂无仍可展示的线索"
            detail = "来源状态异常，且当前没有通过时效与安全链接校验的缓存线索。"
        case "empty":
            title = "暂无在途线索"
            detail = "来源已检查，但最近公开内容中没有符合型号与时效条件的线索。"
        default:
            title = "暂无在途线索"
            detail = "当前没有通过时效与安全链接校验的新品线索。"
        }

        return VStack(alignment: .leading, spacing: 7) {
            Label(title, systemImage: status.icon)
                .font(.headline)
                .foregroundStyle(status.color)
                .fixedSize(horizontal: false, vertical: true)
            Text(detail)
                .font(.caption)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Text("这不代表没有新品；没有原始来源时不会补齐参数或发布日期。")
                .font(.caption2)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 8)
    }

    private var upcomingRadarBoundary: some View {
        VStack(alignment: .leading, spacing: 5) {
            Label("证据边界", systemImage: "shield.lefthalf.filled")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.primary)
            Text("传闻、媒体报道、官方预热和官宣分开显示；预期窗口只复述原文。")
                .font(.caption2)
                .fixedSize(horizontal: false, vertical: true)
            Text("信号不进入规格事实，也不转换为发布日期。")
                .font(.caption2)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 3)
    }

    private func upcomingSignalFact(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(.secondary)
            Text(value)
                .font(.subheadline.weight(.medium))
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func upcomingEvidenceBadge(_ style: UpcomingEvidenceStyle) -> some View {
        ViewThatFits(in: .horizontal) {
            Label(style.label, systemImage: style.icon)
                .fixedSize(horizontal: true, vertical: true)
            Label(style.label, systemImage: style.icon)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)
        }
        .font(.caption.weight(.semibold))
        .foregroundStyle(style.color)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(
            style.color.opacity(0.1),
            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
        )
    }

    private func upcomingFreshnessBadge(_ style: UpcomingFreshnessStyle) -> some View {
        ViewThatFits(in: .horizontal) {
            Label(style.label, systemImage: style.icon)
                .fixedSize(horizontal: true, vertical: true)
            Label(style.label, systemImage: style.icon)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)
        }
        .font(.caption2.weight(.semibold))
        .foregroundStyle(style.color)
        .padding(.horizontal, 7)
        .padding(.vertical, 3)
        .background(
            style.color.opacity(0.08),
            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
        )
    }

    private func upcomingStatusBadge(_ style: UpcomingStatusStyle) -> some View {
        ViewThatFits(in: .horizontal) {
            Label(style.label, systemImage: style.icon)
                .fixedSize(horizontal: true, vertical: true)
            Label(style.label, systemImage: style.icon)
                .lineLimit(2)
                .fixedSize(horizontal: false, vertical: true)
        }
        .font(.caption.weight(.semibold))
        .foregroundStyle(style.color)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(
            style.color.opacity(0.1),
            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
        )
    }

    private func productRow(_ product: HardwareProduct, kind: HardwareProductKind) -> some View {
        NavigationLink {
            HardwareDetailView(product: product, catalog: hardware)
        } label: {
            VStack(alignment: .leading, spacing: 9) {
                HStack(alignment: .top, spacing: 10) {
                    Image(systemName: kind.icon)
                        .font(.title3)
                        .foregroundStyle(.tint)
                        .frame(width: 24)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(product.displayName)
                            .font(.headline)
                            .lineLimit(2)
                        Text(productSubtitle(product))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(2)
                    }
                }

                if kind == .phone {
                    highlightGrid(phoneHighlights(product))
                } else {
                    highlightGrid(chipHighlights(product))
                    let phoneNames = hardware.phones(using: product).map(\.displayName)
                    if !phoneNames.isEmpty {
                        Text("搭载机型：\(phoneNames.joined(separator: "、"))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(3)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }

                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    specStatusSummary(for: product)
                    Spacer(minLength: 4)
                    if !availableSearchOffers(for: product).isEmpty {
                        Text("京东 / 淘宝")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.vertical, 5)
        }
    }

    private func productSubtitle(_ product: HardwareProduct) -> String {
        var parts = [product.brand]
        if let releaseYear = product.releaseYear {
            parts.append(String(releaseYear))
        }
        if let modelCode = product.modelCode,
           !modelCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           modelCode != product.displayName {
            parts.append(modelCode)
        }
        return parts.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    @ViewBuilder
    private func highlightGrid(_ highlights: [HardwareHighlight]) -> some View {
        if !highlights.isEmpty {
            LazyVGrid(
                columns: [
                    GridItem(.flexible(), alignment: .leading),
                    GridItem(.flexible(), alignment: .leading),
                ],
                alignment: .leading,
                spacing: 6
            ) {
                ForEach(highlights.indices, id: \.self) { index in
                    let highlight = highlights[index]
                    if highlight.label.isEmpty {
                        Text(highlight.value)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(2)
                            .fixedSize(horizontal: false, vertical: true)
                    } else {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(highlight.label)
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            Text(highlight.value)
                                .font(.caption.weight(.medium))
                                .lineLimit(2)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
        }
    }

    private func phoneHighlights(_ product: HardwareProduct) -> [HardwareHighlight] {
        let specs = specsByField(for: product)
        var result: [HardwareHighlight] = []

        if let battery = specs["battery"] ?? specs["battery_capacity"], !battery.visibleDisplayValue.isEmpty {
            result.append(HardwareHighlight(label: "电池", value: battery.visibleDisplayValue))
        } else if let batteryLife = specs["battery_life"], !batteryLife.visibleDisplayValue.isEmpty {
            let prefix = batteryLife.label.localizedCaseInsensitiveContains("视频")
                ? "视频续航"
                : (batteryLife.label.isEmpty ? "续航" : batteryLife.label)
            result.append(HardwareHighlight(label: "", value: "\(prefix) \(batteryLife.visibleDisplayValue)"))
        }

        for (key, label) in [
            ("display_size", "屏幕"),
            ("soc", "芯片"),
            ("weight", "重量"),
        ] {
            if let spec = specs[key], !spec.visibleDisplayValue.isEmpty {
                result.append(HardwareHighlight(label: label, value: spec.visibleDisplayValue))
            }
        }
        return Array(result.prefix(6))
    }

    private func chipHighlights(_ product: HardwareProduct) -> [HardwareHighlight] {
        let specs = specsByField(for: product)
        let keys = [
            "process",
            "cpu_name",
            "cpu",
            "cpu_cores",
            "gpu",
            "gpu_cores",
            "npu",
            "neural_cores",
            "cpu_clock",
        ]
        var seen: Set<String> = []
        var result: [HardwareHighlight] = []
        for key in keys {
            guard let spec = specs[key],
                  !spec.visibleDisplayValue.isEmpty,
                  seen.insert(spec.fieldKey).inserted else {
                continue
            }
            result.append(HardwareHighlight(label: spec.label, value: spec.visibleDisplayValue))
        }
        return Array(result.prefix(7))
    }

    private func specsByField(for product: HardwareProduct) -> [String: HardwareResolvedSpec] {
        hardware.resolvedSpecsByProduct[product.slug] ?? [:]
    }

    private func specStatusSummary(for product: HardwareProduct) -> some View {
        let specs = hardware.specs(for: product)
        let verified = specs.filter(\.isVerified).count
        let conflicted = specs.filter(\.isConflicted).count
        return HStack(spacing: 7) {
            if verified > 0 {
                Label("\(verified) 项已核验", systemImage: "checkmark.seal.fill")
                    .foregroundStyle(.green)
            }
            if conflicted > 0 {
                Label("\(conflicted) 项冲突", systemImage: "exclamationmark.triangle.fill")
                    .foregroundStyle(.red)
            }
        }
        .font(.caption2.weight(.semibold))
        .lineLimit(1)
        .minimumScaleFactor(0.8)
    }

    private func reviewRow(_ review: HardwareReview) -> some View {
        let source = hardware.source(id: review.sourceId)
        let kind = source?.normalizedKind ?? ""
        let url = hardwareWebURL(review.url) ?? hardwareWebURL(source?.url)
        let note = [review.methodology, review.note]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .first { !$0.isEmpty }

        return VStack(alignment: .leading, spacing: 7) {
            Text(review.title.isEmpty ? source?.name ?? review.id : review.title)
                .font(.headline)
                .fixedSize(horizontal: false, vertical: true)

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(source?.name ?? review.sourceId)
                        .fontWeight(.medium)
                    Text("·")
                    Text(hardwareSourceKindLabel(kind))
                }
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(2)

                if let note, !note.isEmpty {
                    Text(note)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                if let observedAt = hardwareFirstNonEmpty(review.observedAt) {
                    Text("观察日期 \(shortDate(observedAt))")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }

            if let url {
                Link(destination: url) {
                    Label("打开原始页面", systemImage: "arrow.up.right.square")
                        .font(.caption.weight(.medium))
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func sourceLinkRow(
        title: String,
        sourceName: String,
        kind: String,
        url: URL?
    ) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .fixedSize(horizontal: false, vertical: true)
            Text("\(sourceName) · \(hardwareSourceKindLabel(kind))")
                .font(.caption)
                .foregroundStyle(.secondary)
            if let url {
                Link(destination: url) {
                    Label("打开原始页面", systemImage: "arrow.up.right.square")
                        .font(.caption.weight(.medium))
                }
            }
        }
        .padding(.vertical, 3)
    }

    private func emptySection(_ title: String, message: String) -> some View {
        Section {
            ContentUnavailableView(
                title,
                systemImage: "tray",
                description: Text(message)
            )
            .frame(maxWidth: .infinity)
        }
    }

    private func availableSearchOffers(for product: HardwareProduct) -> [HardwareOffer] {
        hardware.offers(for: product).filter { offer in
            hardwareCommerceChannel(offer) != nil && hardwareWebURL(offer.url) != nil
        }
    }
}

private struct HardwareDetailView: View {
    let product: HardwareProduct
    let catalog: HardwareCatalog

    private var specs: [HardwareResolvedSpec] {
        catalog.specs(for: product)
    }

    private var specGroups: [HardwareSpecGroup] {
        Dictionary(grouping: specs) { spec in
            hardwareSpecCategory(spec.category ?? hardwareCategory(for: spec.fieldKey))
        }
        .map { category, groupSpecs in
            HardwareSpecGroup(
                category: category,
                title: hardwareCategoryLabel(category),
                specs: groupSpecs.sorted { left, right in
                    let order = hardwareSpecOrder(left.fieldKey, right.fieldKey)
                    return order == .orderedSame
                        ? left.label.localizedStandardCompare(right.label) == .orderedAscending
                        : order == .orderedAscending
                }
            )
        }
        .sorted { left, right in
            hardwareCategoryOrder(left.category) < hardwareCategoryOrder(right.category)
        }
    }

    private var linkedChip: HardwareProduct? {
        guard let socSlug = product.socSlug else { return nil }
        return catalog.product(slug: socSlug)
    }

    private var associatedPhones: [HardwareProduct] {
        catalog.phones(using: product)
    }

    private var sourceLinks: [HardwareSourceLink] {
        var links: [HardwareSourceLink] = []
        var seenURLs: Set<String> = []

        func append(id: String?, explicitURL: String? = nil, isThirdParty: Bool) {
            let source = catalog.source(id: id)
            guard let rawURL = hardwareFirstNonEmpty(explicitURL ?? source?.url),
                  let url = hardwareWebURL(rawURL),
                  seenURLs.insert(url.absoluteString).inserted else {
                return
            }
            links.append(
                HardwareSourceLink(
                    name: source?.name ?? id ?? "来源",
                    kind: source?.normalizedKind ?? "",
                    url: url,
                    isThirdParty: isThirdParty
                )
            )
        }

        append(id: product.sourceId, explicitURL: product.sourceUrl, isThirdParty: false)
        for sourceId in Set(specs.compactMap(\.effectiveSourceId)) {
            append(
                id: sourceId,
                explicitURL: specs.first { $0.effectiveSourceId == sourceId }?.effectiveSourceURL,
                isThirdParty: false
            )
        }

        let thirdPartyIDs: [String]
        if product.kindCaseInsensitive == "chip" {
            thirdPartyIDs = ["socpk", "geekerwan"]
        } else {
            thirdPartyIDs = ["antutu", "dxomark"]
        }
        for sourceID in thirdPartyIDs {
            append(id: sourceID, isThirdParty: true)
        }
        return links
    }

    private var offers: [(offer: HardwareOffer, title: String, icon: String, url: URL)] {
        catalog.offers(for: product).compactMap { offer in
            guard let channel = hardwareCommerceChannel(offer),
                  let url = hardwareWebURL(offer.url) else {
                return nil
            }
            let title = channel == "京东" ? "在京东搜索" : "在淘宝搜索"
            let icon = "magnifyingglass"
            return (offer: offer, title: title, icon: icon, url: url)
        }
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .top, spacing: 12) {
                        Image(systemName: product.kindCaseInsensitive == "chip" ? "cpu" : "iphone")
                            .font(.title2)
                            .foregroundStyle(.tint)
                            .frame(width: 30)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(product.displayName)
                                .font(.title3.weight(.bold))
                                .fixedSize(horizontal: false, vertical: true)
                            Text(detailSubtitle)
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }

                    HStack(spacing: 10) {
                        Label("\(specs.filter(\.isVerified).count) 项已核验", systemImage: "checkmark.seal.fill")
                            .foregroundStyle(.green)
                        let conflicts = specs.filter(\.isConflicted).count
                        if conflicts > 0 {
                            Label("\(conflicts) 项冲突", systemImage: "exclamationmark.triangle.fill")
                                .foregroundStyle(.red)
                        }
                    }
                    .font(.caption.weight(.semibold))
                    .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.vertical, 3)
            }

            if let linkedChip {
                Section("关联芯片") {
                    NavigationLink {
                        HardwareDetailView(product: linkedChip, catalog: catalog)
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(linkedChip.displayName)
                            Text("由 soc_slug 关联")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }

            if !associatedPhones.isEmpty {
                Section("搭载机型") {
                    ForEach(associatedPhones) { phone in
                        NavigationLink {
                            HardwareDetailView(product: phone, catalog: catalog)
                        } label: {
                            Text(phone.displayName)
                        }
                    }
                }
            }

            ForEach(specGroups) { group in
                Section(group.title) {
                    ForEach(group.specs) { spec in
                        specRow(spec)
                    }
                }
            }

            if !sourceLinks.isEmpty {
                Section("官方与第三方来源") {
                    ForEach(sourceLinks.indices, id: \.self) { index in
                        let source = sourceLinks[index]
                        Link(destination: source.url) {
                            HStack(alignment: .top, spacing: 10) {
                                Image(systemName: source.isThirdParty ? "building.columns" : "checkmark.seal")
                                    .foregroundStyle(source.isThirdParty ? Color.gray : Color.green)
                                    .frame(width: 20)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(source.name)
                                        .foregroundStyle(.primary)
                                    Text(hardwareSourceKindLabel(source.kind))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 8)
                                Image(systemName: "arrow.up.right.square")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }

            if !offers.isEmpty {
                Section("搜索入口") {
                    ForEach(offers.indices, id: \.self) { index in
                        let item = offers[index]
                        Link(destination: item.url) {
                            Label(item.title, systemImage: item.icon)
                        }
                    }
                } footer: {
                    Text("仅提供京东或淘宝的站内搜索入口，不展示或推测零售价格。")
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(product.displayName)
        .navigationBarTitleDisplayMode(.inline)
    }

    private var detailSubtitle: String {
        var parts = [product.brand]
        if let releaseDate = product.releaseDate, !releaseDate.isEmpty {
            parts.append(shortDate(releaseDate))
        } else if let releaseYear = product.releaseYear {
            parts.append(String(releaseYear))
        }
        if let modelCode = product.modelCode, !modelCode.isEmpty, modelCode != product.displayName {
            parts.append(modelCode)
        }
        return parts.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func specRow(_ spec: HardwareResolvedSpec) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(spec.label.isEmpty ? spec.fieldKey : spec.label)
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 8)
                Text(
                    spec.isConflicted
                        ? "冲突，主值暂不采用"
                        : (spec.displayValue.isEmpty ? "未获取" : spec.displayValue)
                )
                    .font(.subheadline.weight(.semibold))
                    .multilineTextAlignment(.trailing)
                    .foregroundStyle(spec.isConflicted ? Color.red : Color.primary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            HStack(alignment: .firstTextBaseline, spacing: 8) {
                hardwareStatusBadge(spec)
                Text(sourceName(for: spec.effectiveSourceId))
                    .lineLimit(1)
                Spacer(minLength: 4)
                Text(shortDate(spec.effectiveObservedAt))
                    .monospacedDigit()
            }
            .font(.caption2)
            .foregroundStyle(.secondary)

            if let url = hardwareWebURL(spec.effectiveSourceURL) {
                Link(destination: url) {
                    Label("打开规格原文", systemImage: "arrow.up.right.square")
                        .font(.caption2.weight(.medium))
                }
            }

            if spec.isConflicted {
                claimList(spec.claims, visible: true)
            } else if !spec.claims.isEmpty {
                DisclosureGroup("核验记录 \(spec.claims.count)") {
                    claimList(spec.claims, visible: true)
                }
                .font(.caption)
            }
        }
        .padding(.vertical, 4)
    }

    private func claimList(_ claims: [HardwareSpecClaim], visible: Bool) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            if visible, claims.isEmpty {
                Text("没有可展示的核验记录")
                    .foregroundStyle(.secondary)
            }
            ForEach(claims.indices, id: \.self) { index in
                let claim = claims[index]
                VStack(alignment: .leading, spacing: 3) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(claim.displayValue.isEmpty ? "值未提供" : claim.displayValue)
                            .fontWeight(.medium)
                            .fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 8)
                        if claim.isConflicted {
                            Text("冲突")
                                .foregroundStyle(.red)
                        }
                    }
                    Text("\(sourceName(for: claim.sourceId)) · \(shortDate(claim.observedAt))")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    if let url = hardwareWebURL(claim.sourceUrl) {
                        Link(destination: url) {
                            Label("核验原文", systemImage: "arrow.up.right.square")
                                .font(.caption2)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func hardwareStatusBadge(_ spec: HardwareResolvedSpec) -> some View {
        if spec.isConflicted {
            Label("存在冲突", systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.red)
        } else if spec.isVerified {
            Label("已核验", systemImage: "checkmark.seal.fill")
                .foregroundStyle(.green)
        } else {
            Text(hardwareStatusLabel(spec.status))
        }
    }

    private func sourceName(for id: String?) -> String {
        guard let id, !id.isEmpty else { return "来源未标注" }
        return catalog.source(id: id)?.name ?? id
    }
}

private enum HardwareSection: String, CaseIterable, Identifiable, Hashable {
    case phones
    case chips
    case reviews
    case radar

    var id: String { rawValue }

    var title: String {
        switch self {
        case .phones: return "手机"
        case .chips: return "芯片"
        case .reviews: return "第三方评测"
        case .radar: return "新品雷达"
        }
    }

    var icon: String {
        switch self {
        case .phones: return "iphone"
        case .chips: return "cpu"
        case .reviews: return "text.quote"
        case .radar: return "antenna.radiowaves.left.and.right"
        }
    }
}

private func normalizedHardwareSearch(_ value: String?) -> String {
    (value ?? "")
        .folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: .current)
        .filter { !$0.isWhitespace && !$0.isPunctuation }
}

private func upcomingSearchFields(_ signal: UpcomingSignal) -> [String] {
    let localizedBrand = signal.brand?.caseInsensitiveCompare("Samsung") == .orderedSame
        || signal.productHint?.localizedCaseInsensitiveContains("Galaxy") == true
        ? "三星"
        : ""
    return [
        signal.title,
        signal.brand ?? "",
        localizedBrand,
        signal.productHint ?? "",
        signal.category,
        signal.sourceName,
        signal.sourceId,
    ]
}

private enum HardwareProductKind: Equatable {
    case phone
    case chip

    var icon: String {
        switch self {
        case .phone: return "iphone"
        case .chip: return "cpu"
        }
    }
}

private struct HardwareHighlight {
    let label: String
    let value: String
}

private struct HardwareSpecGroup: Identifiable {
    let category: String
    let title: String
    let specs: [HardwareResolvedSpec]

    var id: String { category }
}

private struct HardwareSourceLink {
    let name: String
    let kind: String
    let url: URL
    let isThirdParty: Bool
}

private struct UpcomingEvidenceStyle {
    let label: String
    let icon: String
    let color: Color
}

private struct UpcomingFreshnessStyle {
    let label: String
    let icon: String
    let color: Color
}

private struct UpcomingStatusStyle {
    let key: String
    let label: String
    let icon: String
    let color: Color
    let detail: String
}

private let devicesDeepTeal = Color(red: 0.055, green: 0.145, blue: 0.16)
private let devicesAmber = Color(red: 0.91, green: 0.68, blue: 0.34)
private let devicesGreen = Color(red: 0.43, green: 0.77, blue: 0.58)
private let evidenceAmber = Color(uiColor: UIColor { traits in
    traits.userInterfaceStyle == .dark
        ? UIColor(red: 0.91, green: 0.68, blue: 0.34, alpha: 1)
        : UIColor(red: 0.58, green: 0.39, blue: 0.08, alpha: 1)
})
private let evidenceGreen = Color(uiColor: UIColor { traits in
    traits.userInterfaceStyle == .dark
        ? UIColor(red: 0.43, green: 0.77, blue: 0.58, alpha: 1)
        : UIColor(red: 0.07, green: 0.43, blue: 0.28, alpha: 1)
})
private let evidenceSlate = Color(uiColor: UIColor { traits in
    traits.userInterfaceStyle == .dark
        ? UIColor(red: 0.48, green: 0.70, blue: 0.74, alpha: 1)
        : UIColor(red: 0.18, green: 0.39, blue: 0.43, alpha: 1)
})

private func upcomingEvidenceStyle(_ rawValue: String) -> UpcomingEvidenceStyle {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "rumor":
        return UpcomingEvidenceStyle(label: "传闻", icon: "quote.bubble", color: evidenceAmber)
    case "reported":
        return UpcomingEvidenceStyle(label: "媒体报道", icon: "newspaper", color: evidenceSlate)
    case "teased":
        return UpcomingEvidenceStyle(label: "官方预热", icon: "sparkles", color: evidenceAmber)
    case "announced":
        return UpcomingEvidenceStyle(label: "官方已官宣", icon: "megaphone.fill", color: evidenceGreen)
    default:
        return UpcomingEvidenceStyle(label: "待核验", icon: "questionmark.circle", color: .secondary)
    }
}

private func upcomingFreshnessStyle(_ rawValue: String) -> UpcomingFreshnessStyle {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "new":
        return UpcomingFreshnessStyle(label: "新线索", icon: "bolt.fill", color: evidenceGreen)
    case "recent":
        return UpcomingFreshnessStyle(label: "近期线索", icon: "clock", color: .secondary)
    case "aging":
        return UpcomingFreshnessStyle(label: "线索渐旧", icon: "hourglass", color: evidenceAmber)
    case "stale":
        return UpcomingFreshnessStyle(label: "缓存线索", icon: "archivebox", color: evidenceAmber)
    default:
        return UpcomingFreshnessStyle(label: "时效待确认", icon: "questionmark.circle", color: .secondary)
    }
}

private func upcomingStatusStyle(_ rawValue: String) -> UpcomingStatusStyle {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "live":
        return UpcomingStatusStyle(
            key: "live",
            label: "雷达在线",
            icon: "checkmark.circle.fill",
            color: evidenceGreen,
            detail: "公开来源正常，当前线索仍在证据有效期内。"
        )
    case "degraded":
        return UpcomingStatusStyle(
            key: "degraded",
            label: "部分来源降级",
            icon: "exclamationmark.triangle.fill",
            color: evidenceAmber,
            detail: "部分来源抓取失败，仍展示可用来源提供的线索。"
        )
    case "stale":
        return UpcomingStatusStyle(
            key: "stale",
            label: "显示缓存线索",
            icon: "clock.fill",
            color: evidenceAmber,
            detail: "当前来源不可用，正在展示仍在有效期内的缓存线索。"
        )
    case "empty":
        return UpcomingStatusStyle(
            key: "empty",
            label: "暂无在途线索",
            icon: "tray",
            color: .secondary,
            detail: "来源检查完成，但暂无符合条件的新品线索。"
        )
    case "unavailable", "error":
        return UpcomingStatusStyle(
            key: "unavailable",
            label: "来源暂不可用",
            icon: "slash.circle",
            color: .secondary,
            detail: "尚无可用来源或缓存，雷达不会生成替代内容。"
        )
    default:
        return UpcomingStatusStyle(
            key: "unknown",
            label: "状态待确认",
            icon: "questionmark.circle",
            color: .secondary,
            detail: "当前快照未提供明确的雷达状态。"
        )
    }
}

private func upcomingTitle(_ signal: UpcomingSignal) -> String {
    hardwareFirstNonEmpty(signal.title) ?? "标题未提供"
}

private func upcomingProductLabel(_ signal: UpcomingSignal) -> String {
    let category = upcomingCategoryLabel(signal.category)
    let brand = hardwareFirstNonEmpty(signal.brand) ?? ""
    let hint = hardwareFirstNonEmpty(signal.productHint) ?? ""
    var seen: Set<String> = []
    let product = [brand, hint]
        .filter { value in
            !value.isEmpty && seen.insert(value.lowercased()).inserted
        }
        .joined(separator: " · ")

    return product.isEmpty ? "\(category) · 产品型号待确认" : "\(category) · \(product)"
}

private func upcomingCategoryLabel(_ rawValue: String) -> String {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "phone": return "手机"
    case "chip": return "芯片"
    case "device": return "移动设备"
    default: return "移动设备"
    }
}

private func upcomingExpectedWindow(_ rawValue: String?) -> String {
    hardwareFirstNonEmpty(rawValue) ?? "官方未公布"
}

private func upcomingAttribution(_ signal: UpcomingSignal) -> String {
    let name = hardwareFirstNonEmpty(signal.sourceName, signal.sourceId) ?? "来源未标注"
    return [
        name,
        upcomingSourceKindLabel(signal.sourceKind),
        upcomingTierLabel(signal.sourceTier),
    ]
    .filter { !$0.isEmpty }
    .joined(separator: " · ")
}

private func upcomingSourceKindLabel(_ rawValue: String) -> String {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "manufacturer_newsroom": return "厂商新闻室"
    case "news_media": return "新闻媒体"
    case "": return "来源类型未标注"
    default: return rawValue.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

private func upcomingTierLabel(_ rawValue: String) -> String {
    let trimmed = rawValue.trimmingCharacters(in: .whitespacesAndNewlines)
    switch trimmed.uppercased() {
    case "S0": return "厂商官方"
    case "S1": return "权威来源"
    case "S2": return "专业媒体"
    case "S3": return "公开来源"
    case "": return "来源层级未标注"
    default: return trimmed
    }
}

private func upcomingSourceStatusLabel(_ rawValue: String) -> String {
    switch rawValue.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "ok": return "来源正常"
    case "error": return "来源异常"
    case "": return "来源状态未标注"
    default: return rawValue.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

private func upcomingObservationLabel(_ radar: UpcomingSignals) -> String {
    if let observedAt = hardwareFirstNonEmpty(radar.observedAt) {
        return "最近观测 \(shortDate(observedAt))"
    }
    if let generatedAt = hardwareFirstNonEmpty(radar.generatedAt) {
        return "快照生成 \(shortDate(generatedAt))"
    }
    return "观测时间未提供"
}

private func upcomingPublicationLabel(_ rawValue: String?) -> String {
    guard let publishedAt = hardwareFirstNonEmpty(rawValue) else {
        return "发布时间未提供"
    }
    let date = String(publishedAt.prefix(10))
    guard let age = upcomingAgeLabel(publishedAt) else {
        return "\(date) · 时间待核对"
    }
    return "\(date) · \(age)"
}

private func upcomingAgeLabel(_ rawValue: String?, now: Date = Date()) -> String? {
    guard let date = upcomingDate(rawValue) else { return nil }
    let elapsed = now.timeIntervalSince(date)
    guard elapsed >= -300 else { return "发布时间待核对" }
    if elapsed < 3_600 {
        return "刚发布"
    }
    let hours = Int(elapsed / 3_600)
    if hours < 24 {
        return "\(hours) 小时前"
    }
    let days = hours / 24
    if days < 30 {
        return "\(days) 天前"
    }
    let months = days / 30
    if months < 12 {
        return "\(months) 个月前"
    }
    return "\(months / 12) 年前"
}

private func upcomingDate(_ rawValue: String?) -> Date? {
    guard let rawValue = hardwareFirstNonEmpty(rawValue) else { return nil }

    let internetFormatter = ISO8601DateFormatter()
    internetFormatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    if let date = internetFormatter.date(from: rawValue) {
        return date
    }

    internetFormatter.formatOptions = [.withInternetDateTime]
    if let date = internetFormatter.date(from: rawValue) {
        return date
    }

    let dateOnlyFormatter = DateFormatter()
    dateOnlyFormatter.calendar = Calendar(identifier: .gregorian)
    dateOnlyFormatter.locale = Locale(identifier: "en_US_POSIX")
    dateOnlyFormatter.timeZone = TimeZone(secondsFromGMT: 0)
    dateOnlyFormatter.dateFormat = "yyyy-MM-dd"
    return dateOnlyFormatter.date(from: rawValue)
}

private func hardwareWebURL(_ rawValue: String?) -> URL? {
    guard let rawValue else { return nil }
    let trimmed = rawValue.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !trimmed.isEmpty,
          !trimmed.contains("\\"),
          trimmed.range(of: #"[\u0000-\u0020\u007f]"#, options: .regularExpression) == nil,
          let url = URL(string: trimmed),
          let scheme = url.scheme?.lowercased(),
          ["http", "https"].contains(scheme),
          url.host?.isEmpty == false,
          url.user == nil,
          url.password == nil else {
        return nil
    }
    return url
}

private func hardwareCommerceChannel(_ offer: HardwareOffer) -> String? {
    let channelID = offer.channelId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    let channelName = offer.channel.trimmingCharacters(in: .whitespacesAndNewlines)
    if channelID == "jd" || channelName == "京东" {
        return "京东"
    }
    if channelID == "taobao" || channelName == "淘宝" {
        return "淘宝"
    }
    return nil
}

private func hardwareSourceKindLabel(_ kind: String) -> String {
    switch kind.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "manufacturer", "chipset_manufacturer":
        return "厂商官方"
    case "independent_benchmark":
        return "第三方跑分"
    case "independent_review":
        return "第三方评测"
    case "independent_database":
        return "第三方资料"
    case "retail":
        return "购买入口"
    case "":
        return "来源类型未标注"
    default:
        return kind
    }
}

private func hardwareStatusLabel(_ status: String) -> String {
    switch status.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "verified":
        return "已核验"
    case "conflict", "conflicted", "disputed":
        return "存在冲突"
    case "third_party_only", "thirdpartyonly":
        return "仅第三方"
    case "unverified":
        return "未核验"
    case "stale":
        return "可能过期"
    case "":
        return "状态未标注"
    default:
        return status
    }
}

private func hardwareCategory(for fieldKey: String) -> String {
    switch fieldKey {
    case "display_size", "display_type", "resolution", "refresh_rate", "peak_brightness",
         "pwm_dimming", "touch_sampling", "screen_material":
        return "display"
    case "weight", "dimensions", "water_resistance":
        return "body"
    case "soc", "process", "cpu", "cpu_name", "cpu_cores", "cpu_clock", "gpu", "gpu_cores",
         "npu", "neural_cores", "modem":
        return "performance"
    case "battery", "battery_capacity", "battery_rated", "battery_life", "charging_power",
         "charging_protocols", "wireless_charging", "wireless_reverse":
        return "battery"
    case "ram", "ram_type", "storage", "storage_type", "storage_card":
        return "memory"
    case "rear_camera", "front_camera":
        return "camera"
    case "wifi", "bluetooth", "nfc", "usb", "uwb", "sim", "satellite", "starflash":
        return "connectivity"
    default:
        return "other"
    }
}

private func hardwareSpecCategory(_ raw: String) -> String {
    switch raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
    case "display", "body", "performance", "battery", "memory", "camera", "connectivity", "other":
        return raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    default:
        return "other"
    }
}

private func hardwareCategoryLabel(_ category: String) -> String {
    switch category {
    case "display": return "显示"
    case "body": return "机身"
    case "performance": return "性能"
    case "battery": return "电池与充电"
    case "memory": return "存储与内存"
    case "camera": return "影像"
    case "connectivity": return "连接"
    default: return "其他规格"
    }
}

private func hardwareCategoryOrder(_ category: String) -> Int {
    [
        "display": 0,
        "body": 1,
        "performance": 2,
        "battery": 3,
        "memory": 4,
        "camera": 5,
        "connectivity": 6,
        "other": 7,
    ][category] ?? 8
}

private func hardwareSpecOrder(_ left: String, _ right: String) -> ComparisonResult {
    let order = [
        "soc", "process", "cpu_name", "cpu", "cpu_cores", "cpu_clock",
        "gpu", "gpu_cores", "npu", "neural_cores", "modem",
        "display_size", "display_type", "resolution", "refresh_rate",
        "battery", "battery_capacity", "battery_rated", "battery_life",
        "charging_power", "wireless_charging",
    ]
    let leftIndex = order.firstIndex(of: left) ?? Int.max
    let rightIndex = order.firstIndex(of: right) ?? Int.max
    if leftIndex == rightIndex { return .orderedSame }
    return leftIndex < rightIndex ? .orderedAscending : .orderedDescending
}

private func shortDate(_ value: String?) -> String {
    guard let value = value?.trimmingCharacters(in: .whitespacesAndNewlines), !value.isEmpty else {
        return "日期未提供"
    }
    return String(value.prefix(10))
}

private func hardwareFirstNonEmpty(_ values: String?...) -> String? {
    for value in values {
        if let value, !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return value
        }
    }
    return nil
}

