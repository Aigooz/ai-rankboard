import Foundation

func matchesModelQuery(_ query: String, fields: String?...) -> Bool {
    let raw = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    guard !raw.isEmpty else { return true }
    func key(_ value: String?) -> String {
        (value ?? "").precomposedStringWithCompatibilityMapping.lowercased()
            .replacingOccurrences(of: #"[\s_\p{Pd}]+"#, with: "", options: .regularExpression)
    }
    let normalized = key(raw)
    return fields.contains { value in
        (value ?? "").lowercased().contains(raw) || (!normalized.isEmpty && key(value).contains(normalized))
    }
}

struct SnapshotSource: Codable, Hashable {
    var id: String = ""
    var name: String = ""
    var url: String = ""
}

struct Snapshot: Decodable, Hashable {
    var schemaVersion = 0
    var generatedAt = ""
    var revision: Int64?
    var sources: [SnapshotSource] = []
    var boards: [Board] = []
    var entriesByBoard: [String: [Entry]] = [:]
    var models: [String: ModelDetail] = [:]
    var hardware: HardwareCatalog = .empty

    static let empty = Snapshot()

    func board(_ slug: String) -> Board? {
        boards.first { $0.slug == slug }
    }

    func entries(board slug: String) -> [Entry] {
        entriesByBoard[slug] ?? []
    }

    func entries(dimension: String) -> [Entry] {
        boards
            .filter { $0.dimension == dimension }
            .flatMap { entries(board: $0.slug) }
            .reduce(into: [String: Entry]()) { result, entry in
                if let current = result[entry.slug] {
                    if entry.rank < current.rank || (entry.rank == current.rank && entry.score ?? -1 > current.score ?? -1) {
                        result[entry.slug] = entry
                    }
                } else {
                    result[entry.slug] = entry
                }
            }
            .values
            .sorted { $0.rank < $1.rank }
    }
}

struct Board: Codable, Hashable, Identifiable {
    var slug: String = ""
    var name: String = ""
    var dimension: String = ""
    var sourceId: String = "modelsage"
    var scoreType: String?
    var url: String?
    var lastSuccessAt: String?
    var modelCount = 0
    var metric: BoardMetric?
    var evaluation: BoardEvaluation?
    var health: BoardHealth?
    var historical = false

    var id: String { slug }
}

struct BoardMetric: Codable, Hashable {
    var name: String?
    var description: String?
    var unit: String?
    var higherIsBetter: Bool?
    var comparableAcrossBoards: Bool?
}

struct BoardEvaluation: Codable, Hashable {
    var version: String?
    var versionSource: String?
    var upstreamUpdatedAt: String?
}

struct BoardHealth: Codable, Hashable {
    var latestAttemptAt: String?
    var latestAttemptStatus: String?
    var lastSuccessAt: String?
    var stale: Bool?
    var staleAfterHours: Int?
}

func boardCacheStatus(_ board: Board) -> String? {
    if board.health?.latestAttemptStatus == "error" { return "最近抓取失败，显示上次成功数据" }
    let success = board.health?.lastSuccessAt ?? board.lastSuccessAt
    let formatter = ISO8601DateFormatter()
    let date = success.flatMap { formatter.date(from: $0) }
    if board.health?.stale == true || date.map({ Date().timeIntervalSince($0) > Double(board.health?.staleAfterHours ?? 48) * 3600 }) == true {
        return "缓存可能过期"
    }
    return date == nil ? "成功抓取时间未提供" : nil
}

struct Entry: Hashable, Identifiable {
    var slug: String = ""
    var displayName: String = ""
    var vendor: String?
    var paramsB: Double?
    var license: String?
    var contextWindow: String?
    var releaseDate: String?
    var firstSeenAt: String?
    var rank = 0
    var score: Double?
    var weeklyChange: String?
    var scoreCi: Double?
    var votes: Int?
    var priceIn: Double?
    var priceOut: Double?
    var currency: String = "CNY"
    var fetchedAt: String = ""
    var sourceUrl: String?

    var id: String { slug }
}

struct ModelDetail: Hashable, Identifiable {
    var slug: String = ""
    var displayName: String = ""
    var vendor: String?
    var paramsB: Double?
    var license: String?
    var contextWindow: String?
    var sourceUrl: String?
    var releaseDate: String?
    var firstSeenAt: String?
    var catalogSource: String?
    var catalogStatus: String?
    var hasScores = false

    var id: String { slug }
}

enum HardwareFlexibleValue: Codable, Hashable, CustomStringConvertible {
    case string(String)
    case number(Double)
    case boolean(Bool)

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .string("")
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(Bool.self) {
            self = .boolean(value)
        } else {
            throw DecodingError.typeMismatch(
                HardwareFlexibleValue.self,
                DecodingError.Context(
                    codingPath: decoder.codingPath,
                    debugDescription: "Expected a string, number, or boolean hardware value"
                )
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case let .string(value):
            try container.encode(value)
        case let .number(value):
            try container.encode(value)
        case let .boolean(value):
            try container.encode(value)
        }
    }

    var description: String {
        switch self {
        case let .string(value):
            return value.trimmingCharacters(in: .whitespacesAndNewlines)
        case let .number(value):
            guard value.isFinite else { return "" }
            let rounded = value.rounded()
            if abs(value - rounded) < 0.000_000_1, rounded.magnitude < 9_007_199_254_740_992 {
                return String(Int64(rounded))
            }
            return String(format: "%.15g", value)
        case let .boolean(value):
            return value ? "支持" : "不支持"
        }
    }
}

struct HardwareCatalog: Decodable, Hashable {
    var version: Int?
    var generatedAt = ""
    var observedAt = ""
    var products: [HardwareProduct] = []
    var specClaimsByProduct: [String: [HardwareSpecClaim]] = [:]
    var resolvedSpecsByProduct: [String: [String: HardwareResolvedSpec]] = [:]
    var reviewsByProduct: [String: [HardwareReview]] = [:]
    var offersByProduct: [String: [HardwareOffer]] = [:]
    var reviews: [HardwareReview] = []
    var offers: [HardwareOffer] = []
    var sources: [HardwareSource] = []
    var dataStatus: HardwareDataStatus?
    var upcomingSignals: UpcomingSignals?

    static let empty = HardwareCatalog()

    init() {}

    func product(slug: String) -> HardwareProduct? {
        products.first { $0.slug == slug }
    }

    func specs(for product: HardwareProduct) -> [HardwareResolvedSpec] {
        (resolvedSpecsByProduct[product.slug] ?? [:]).values
            .sorted { $0.fieldKey.localizedStandardCompare($1.fieldKey) == .orderedAscending }
    }

    func reviews(for product: HardwareProduct) -> [HardwareReview] {
        reviewsByProduct[product.slug] ?? []
    }

    func offers(for product: HardwareProduct) -> [HardwareOffer] {
        offersByProduct[product.slug] ?? []
    }

    func source(id: String?) -> HardwareSource? {
        guard let id, !id.isEmpty else { return nil }
        return sources.first { $0.id == id }
    }

    func phones(using chip: HardwareProduct) -> [HardwareProduct] {
        products
            .filter { $0.kindCaseInsensitive == "phone" && $0.socSlug == chip.slug }
            .sorted { $0.displayName.localizedStandardCompare($1.displayName) == .orderedAscending }
    }
}

struct HardwareProduct: Decodable, Hashable, Identifiable {
    var slug = ""
    var kind = ""
    var brand = ""
    var displayName = ""
    var modelCode: String?
    var releaseYear: Int?
    var releaseDate: String?
    var socSlug: String?
    var sourceId = ""
    var sourceUrl: String?

    var id: String { slug }
    var kindCaseInsensitive: String {
        kind.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
}

struct HardwareResolvedSpec: Decodable, Hashable, Identifiable {
    var fieldKey = ""
    var label = ""
    var value: HardwareFlexibleValue = .string("")
    var unit: String?
    var status = ""
    var sourceId: String?
    var sourceUrl: String?
    var observedAt: String?
    var claims: [HardwareSpecClaim] = []

    var id: String { fieldKey }

    var displayValue: String {
        let rawValue = value.description
        guard !rawValue.isEmpty, rawValue != "未获取", rawValue != "-" else {
            return ""
        }
        let rawUnit = unit?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return rawUnit.isEmpty ? rawValue : "\(rawValue) \(rawUnit)"
    }

    /// A conflicted main value must not be presented as if it were accepted.
    var visibleDisplayValue: String {
        isConflicted ? "" : displayValue
    }

    var normalizedStatus: String {
        status.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    var isVerified: Bool {
        normalizedStatus == "verified"
    }

    var isConflicted: Bool {
        normalizedStatus.contains("conflict") || normalizedStatus == "disputed"
            || claims.contains { $0.isConflicted }
    }

    var effectiveSourceId: String? {
        sourceId ?? claims.first?.sourceId
    }

    var effectiveSourceURL: String? {
        sourceUrl ?? claims.first?.sourceUrl
    }

    var effectiveObservedAt: String? {
        observedAt ?? claims.first?.observedAt
    }

    var category: String? {
        claims.first?.category
    }
}

struct HardwareSpecClaim: Decodable, Hashable {
    var productSlug = ""
    var fieldKey = ""
    var label = ""
    var value: HardwareFlexibleValue = .string("")
    var numericValue: Double?
    var unit: String?
    var category: String?
    var sourceId = ""
    var sourceUrl: String?
    var sourceTier: String?
    var verification: String?
    var observedAt = ""
    var status: String?

    var displayValue: String {
        let rawValue = value.description
        guard !rawValue.isEmpty else { return "" }
        let rawUnit = unit?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return rawUnit.isEmpty ? rawValue : "\(rawValue) \(rawUnit)"
    }

    var normalizedStatus: String {
        (status ?? verification ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    var isConflicted: Bool {
        normalizedStatus.contains("conflict") || normalizedStatus == "disputed"
    }
}

struct HardwareReview: Decodable, Hashable, Identifiable {
    var id = ""
    var productSlug: String?
    var sourceId = ""
    var title = ""
    var url = ""
    var publishedAt: String?
    var score: HardwareFlexibleValue?
    var scale: HardwareFlexibleValue?
    var methodology = ""
    var observedAt = ""
    var collectionMode = ""
    var note: String?
    var status: String?
}

struct HardwareOffer: Decodable, Hashable, Identifiable {
    var id = ""
    var productSlug: String?
    var channelId = ""
    var channel = ""
    var label = ""
    var url = ""
    var price: HardwareFlexibleValue?
    var currency: String?
    var region: String?
    var observedAt: String?
    var note: String?
}

struct HardwareSource: Decodable, Hashable, Identifiable {
    var id = ""
    var name = ""
    var tier = ""
    var kind = ""
    var url = ""
    var collectionMode = ""
    var note: String?
    var license: String?
    var licenseUrl: String?

    var normalizedKind: String {
        kind.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
}

struct HardwareDataStatus: Codable, Hashable {
    var status = ""
    var collectionMode = ""
    var verifiedClaims = 0
    var conflictedClaims = 0
    var thirdPartyOnlyClaims = 0
    var curatedClaims = 0
    var products = 0
    var officialSources = 0
    var linkOnlySources = 0
}

struct UpcomingSignals: Codable, Hashable {
    var version: Int?
    var generatedAt = ""
    var observedAt: String?
    var status = ""
    var signals: [UpcomingSignal] = []
    var sources: [UpcomingSource] = []
    var policy: UpcomingPolicy?

    static let empty = UpcomingSignals()

    init() {}
}

struct UpcomingSignal: Codable, Hashable {
    var id = ""
    var sourceId = ""
    var sourceName = ""
    var sourceUrl = ""
    var sourceKind = ""
    var sourceTier = ""
    var title = ""
    var url = ""
    var publishedAt: String?
    var fetchedAt: String?
    var evidenceLevel = ""
    var brand: String?
    var productHint: String?
    var category = ""
    var expectedWindow: String?
    var expiresAt: String?
    var freshness = ""
}

struct UpcomingSource: Codable, Hashable {
    var id = ""
    var name = ""
    var url = ""
    var feedUrl = ""
    var kind = ""
    var tier = ""
    var status = ""
    var checkedAt: String?
    var lastSuccessAt: String?
    var itemCount = 0
    var error: String?

    var normalizedStatus: String {
        status.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
}

struct UpcomingPolicy: Codable, Hashable {
    var rumorHours: Int?
    var reportedHours: Int?
    var teasedHours: Int?
    var announcedHours: Int?
    var staleGraceHours: Int?
    var specsFromSignals = false
    var releaseDatesInferred = false
    var attributionRequired = true
}

private extension KeyedDecodingContainer {
    func decodeDefaultedString(_ key: Key, defaultValue: String) throws -> String {
        (try decodeIfPresent(String.self, forKey: key) ?? defaultValue).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    func decodeDefaultedInt(_ key: Key, defaultValue: Int) throws -> Int {
        try decodeIfPresent(Int.self, forKey: key) ?? defaultValue
    }

    func decodeFirstIfPresent<T: Decodable>(_ type: T.Type, _ keys: [Key]) throws -> T? {
        for key in keys {
            if let value = try decodeIfPresent(type, forKey: key) {
                return value
            }
        }
        return nil
    }

    func decodeFirstDefaultedString(_ keys: [Key], defaultValue: String) throws -> String {
        (try decodeFirstIfPresent(String.self, keys) ?? defaultValue)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

extension Snapshot {
    private enum CodingKeys: String, CodingKey {
        case schemaVersion
        case generatedAt
        case revision
        case sources
        case boards
        case entriesByBoard
        case models
        case hardware
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        schemaVersion = try container.decodeDefaultedInt(.schemaVersion, defaultValue: 0)
        generatedAt = try container.decodeDefaultedString(.generatedAt, defaultValue: "")
        revision = try container.decodeIfPresent(Int64.self, forKey: .revision)
        sources = try container.decodeIfPresent([SnapshotSource].self, forKey: .sources) ?? []
        boards = try container.decodeIfPresent([Board].self, forKey: .boards) ?? []
        entriesByBoard = try container.decodeIfPresent([String: [Entry]].self, forKey: .entriesByBoard) ?? [:]
        models = try container.decodeIfPresent([String: ModelDetail].self, forKey: .models) ?? [:]
        hardware = try container.decodeIfPresent(HardwareCatalog.self, forKey: .hardware) ?? .empty
    }
}

extension Board {
    private enum CodingKeys: String, CodingKey {
        case slug
        case name
        case dimension
        case sourceId = "source_id"
        case scoreType = "score_type"
        case url
        case lastSuccessAt = "last_success_at"
        case modelCount = "model_count"
        case metric
        case evaluation
        case health
        case historical
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        slug = try container.decodeDefaultedString(.slug, defaultValue: "")
        name = try container.decodeDefaultedString(.name, defaultValue: "")
        dimension = try container.decodeDefaultedString(.dimension, defaultValue: "")
        sourceId = try container.decodeDefaultedString(.sourceId, defaultValue: "modelsage")
        scoreType = try container.decodeIfPresent(String.self, forKey: .scoreType)
        url = try container.decodeIfPresent(String.self, forKey: .url)
        lastSuccessAt = try container.decodeIfPresent(String.self, forKey: .lastSuccessAt)
        modelCount = try container.decodeDefaultedInt(.modelCount, defaultValue: 0)
        metric = try container.decodeIfPresent(BoardMetric.self, forKey: .metric)
        evaluation = try container.decodeIfPresent(BoardEvaluation.self, forKey: .evaluation)
        health = try container.decodeIfPresent(BoardHealth.self, forKey: .health)
        historical = try container.decodeIfPresent(Bool.self, forKey: .historical) ?? false
    }
}

extension Entry: Decodable {
    private enum CodingKeys: String, CodingKey {
        case slug
        case displayName = "display_name"
        case displayNameCamel = "displayName"
        case vendor
        case paramsB = "params_b"
        case paramsBCamel = "paramsB"
        case license
        case contextWindow = "context_window"
        case contextWindowCamel = "contextWindow"
        case releaseDate = "release_date"
        case releaseDateCamel = "releaseDate"
        case firstSeenAt = "first_seen_at"
        case firstSeenAtCamel = "firstSeenAt"
        case rank
        case score
        case weeklyChange = "weekly_change"
        case weeklyChangeCamel = "weeklyChange"
        case scoreCi = "score_ci"
        case scoreCiCamel = "scoreCi"
        case votes
        case priceIn = "price_in"
        case priceInCamel = "priceIn"
        case priceOut = "price_out"
        case priceOutCamel = "priceOut"
        case currency
        case fetchedAt = "fetched_at"
        case fetchedAtCamel = "fetchedAt"
        case sourceUrl = "source_url"
        case sourceUrlCamel = "sourceUrl"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        slug = try container.decodeFirstDefaultedString([.slug], defaultValue: "")
        displayName = try container.decodeFirstDefaultedString([.displayName, .displayNameCamel], defaultValue: "")
        vendor = try container.decodeIfPresent(String.self, forKey: .vendor)
        paramsB = try container.decodeFirstIfPresent(Double.self, [.paramsB, .paramsBCamel])
        license = try container.decodeIfPresent(String.self, forKey: .license)
        contextWindow = try container.decodeFirstIfPresent(String.self, [.contextWindow, .contextWindowCamel])
        releaseDate = try container.decodeFirstIfPresent(String.self, [.releaseDate, .releaseDateCamel])
        firstSeenAt = try container.decodeFirstIfPresent(String.self, [.firstSeenAt, .firstSeenAtCamel])
        rank = try container.decodeDefaultedInt(.rank, defaultValue: 0)
        score = try container.decodeIfPresent(Double.self, forKey: .score)
        weeklyChange = try container.decodeFirstIfPresent(String.self, [.weeklyChange, .weeklyChangeCamel])
        scoreCi = try container.decodeFirstIfPresent(Double.self, [.scoreCi, .scoreCiCamel])
        votes = try container.decodeIfPresent(Int.self, forKey: .votes)
        priceIn = try container.decodeFirstIfPresent(Double.self, [.priceIn, .priceInCamel])
        priceOut = try container.decodeFirstIfPresent(Double.self, [.priceOut, .priceOutCamel])
        currency = try container.decodeDefaultedString(.currency, defaultValue: "CNY")
        fetchedAt = try container.decodeFirstDefaultedString([.fetchedAt, .fetchedAtCamel], defaultValue: "")
        sourceUrl = try container.decodeFirstIfPresent(String.self, [.sourceUrl, .sourceUrlCamel])
    }
}

extension ModelDetail: Decodable {
    private enum CodingKeys: String, CodingKey {
        case slug
        case displayName = "display_name"
        case displayNameCamel = "displayName"
        case vendor
        case paramsB = "params_b"
        case paramsBCamel = "paramsB"
        case license
        case contextWindow = "context_window"
        case contextWindowCamel = "contextWindow"
        case sourceUrl = "source_url"
        case sourceUrlCamel = "sourceUrl"
        case releaseDate = "release_date"
        case releaseDateCamel = "releaseDate"
        case firstSeenAt = "first_seen_at"
        case firstSeenAtCamel = "firstSeenAt"
        case catalogSource = "catalog_source"
        case catalogSourceCamel = "catalogSource"
        case catalogStatus = "catalog_status"
        case catalogStatusCamel = "catalogStatus"
        case hasScores = "has_scores"
        case hasScoresCamel = "hasScores"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        slug = try container.decodeFirstDefaultedString([.slug], defaultValue: "")
        displayName = try container.decodeFirstDefaultedString([.displayName, .displayNameCamel], defaultValue: "")
        vendor = try container.decodeIfPresent(String.self, forKey: .vendor)
        paramsB = try container.decodeFirstIfPresent(Double.self, [.paramsB, .paramsBCamel])
        license = try container.decodeIfPresent(String.self, forKey: .license)
        contextWindow = try container.decodeFirstIfPresent(String.self, [.contextWindow, .contextWindowCamel])
        sourceUrl = try container.decodeFirstIfPresent(String.self, [.sourceUrl, .sourceUrlCamel])
        releaseDate = try container.decodeFirstIfPresent(String.self, [.releaseDate, .releaseDateCamel])
        firstSeenAt = try container.decodeFirstIfPresent(String.self, [.firstSeenAt, .firstSeenAtCamel])
        catalogSource = try container.decodeFirstIfPresent(String.self, [.catalogSource, .catalogSourceCamel])
        catalogStatus = try container.decodeFirstIfPresent(String.self, [.catalogStatus, .catalogStatusCamel])
        hasScores = try container.decodeFirstIfPresent(Bool.self, [.hasScores, .hasScoresCamel]) ?? false
    }
}

extension HardwareCatalog {
    private enum CodingKeys: String, CodingKey {
        case version
        case generatedAt
        case observedAt
        case products
        case specClaimsByProduct
        case resolvedSpecsByProduct
        case reviewsByProduct
        case offersByProduct
        case reviews
        case offers
        case sources
        case dataStatus
        case upcomingSignals
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        version = try container.decodeIfPresent(Int.self, forKey: .version)
        generatedAt = try container.decodeDefaultedString(.generatedAt, defaultValue: "")
        observedAt = try container.decodeDefaultedString(.observedAt, defaultValue: "")
        products = try container.decodeIfPresent([HardwareProduct].self, forKey: .products) ?? []
        specClaimsByProduct = try container.decodeIfPresent(
            [String: [HardwareSpecClaim]].self,
            forKey: .specClaimsByProduct
        ) ?? [:]
        resolvedSpecsByProduct = try container.decodeIfPresent(
            [String: [String: HardwareResolvedSpec]].self,
            forKey: .resolvedSpecsByProduct
        ) ?? [:]
        reviewsByProduct = try container.decodeIfPresent(
            [String: [HardwareReview]].self,
            forKey: .reviewsByProduct
        ) ?? [:]
        offersByProduct = try container.decodeIfPresent(
            [String: [HardwareOffer]].self,
            forKey: .offersByProduct
        ) ?? [:]
        reviews = try container.decodeIfPresent([HardwareReview].self, forKey: .reviews) ?? []
        offers = try container.decodeIfPresent([HardwareOffer].self, forKey: .offers) ?? []
        sources = try container.decodeIfPresent([HardwareSource].self, forKey: .sources) ?? []
        dataStatus = try container.decodeIfPresent(HardwareDataStatus.self, forKey: .dataStatus)
        upcomingSignals = try container.decodeIfPresent(UpcomingSignals.self, forKey: .upcomingSignals)
    }
}

extension UpcomingSignals {
    private enum CodingKeys: String, CodingKey {
        case version
        case generatedAt
        case observedAt
        case status
        case signals
        case sources
        case policy
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        version = try container.decodeIfPresent(Int.self, forKey: .version)
        generatedAt = try container.decodeDefaultedString(.generatedAt, defaultValue: "")
        observedAt = try container.decodeIfPresent(String.self, forKey: .observedAt)
        status = try container.decodeDefaultedString(.status, defaultValue: "")
        signals = try container.decodeIfPresent([UpcomingSignal].self, forKey: .signals) ?? []
        sources = try container.decodeIfPresent([UpcomingSource].self, forKey: .sources) ?? []
        policy = try container.decodeIfPresent(UpcomingPolicy.self, forKey: .policy)
    }
}

extension UpcomingSignal {
    private enum CodingKeys: String, CodingKey {
        case id
        case sourceId
        case sourceName
        case sourceUrl
        case sourceKind
        case sourceTier
        case title
        case url
        case publishedAt
        case fetchedAt
        case evidenceLevel
        case brand
        case productHint
        case category
        case expectedWindow
        case expiresAt
        case freshness
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decodeDefaultedString(.id, defaultValue: "")
        sourceId = try container.decodeDefaultedString(.sourceId, defaultValue: "")
        sourceName = try container.decodeDefaultedString(.sourceName, defaultValue: "")
        sourceUrl = try container.decodeDefaultedString(.sourceUrl, defaultValue: "")
        sourceKind = try container.decodeDefaultedString(.sourceKind, defaultValue: "")
        sourceTier = try container.decodeDefaultedString(.sourceTier, defaultValue: "")
        title = try container.decodeDefaultedString(.title, defaultValue: "")
        url = try container.decodeDefaultedString(.url, defaultValue: "")
        publishedAt = try container.decodeIfPresent(String.self, forKey: .publishedAt)
        fetchedAt = try container.decodeIfPresent(String.self, forKey: .fetchedAt)
        evidenceLevel = try container.decodeDefaultedString(.evidenceLevel, defaultValue: "")
        brand = try container.decodeIfPresent(String.self, forKey: .brand)
        productHint = try container.decodeIfPresent(String.self, forKey: .productHint)
        category = try container.decodeDefaultedString(.category, defaultValue: "")
        expectedWindow = try container.decodeIfPresent(String.self, forKey: .expectedWindow)
        expiresAt = try container.decodeIfPresent(String.self, forKey: .expiresAt)
        freshness = try container.decodeDefaultedString(.freshness, defaultValue: "")
    }
}

extension UpcomingSource {
    private enum CodingKeys: String, CodingKey {
        case id
        case name
        case url
        case feedUrl
        case kind
        case tier
        case status
        case checkedAt
        case lastSuccessAt
        case itemCount
        case error
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let decodedID = try container.decodeDefaultedString(.id, defaultValue: "")
        id = decodedID
        name = try container.decodeDefaultedString(.name, defaultValue: decodedID)
        url = try container.decodeDefaultedString(.url, defaultValue: "")
        feedUrl = try container.decodeDefaultedString(.feedUrl, defaultValue: "")
        kind = try container.decodeDefaultedString(.kind, defaultValue: "")
        tier = try container.decodeDefaultedString(.tier, defaultValue: "")
        status = try container.decodeDefaultedString(.status, defaultValue: "")
        checkedAt = try container.decodeIfPresent(String.self, forKey: .checkedAt)
        lastSuccessAt = try container.decodeIfPresent(String.self, forKey: .lastSuccessAt)
        itemCount = try container.decodeDefaultedInt(.itemCount, defaultValue: 0)
        error = try container.decodeIfPresent(String.self, forKey: .error)
    }
}

extension UpcomingPolicy {
    private enum CodingKeys: String, CodingKey {
        case rumorHours
        case reportedHours
        case teasedHours
        case announcedHours
        case staleGraceHours
        case specsFromSignals
        case releaseDatesInferred
        case attributionRequired
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        rumorHours = try container.decodeIfPresent(Int.self, forKey: .rumorHours)
        reportedHours = try container.decodeIfPresent(Int.self, forKey: .reportedHours)
        teasedHours = try container.decodeIfPresent(Int.self, forKey: .teasedHours)
        announcedHours = try container.decodeIfPresent(Int.self, forKey: .announcedHours)
        staleGraceHours = try container.decodeIfPresent(Int.self, forKey: .staleGraceHours)
        specsFromSignals = try container.decodeIfPresent(Bool.self, forKey: .specsFromSignals) ?? false
        releaseDatesInferred = try container.decodeIfPresent(Bool.self, forKey: .releaseDatesInferred) ?? false
        attributionRequired = try container.decodeIfPresent(Bool.self, forKey: .attributionRequired) ?? true
    }
}

extension HardwareProduct {
    private enum CodingKeys: String, CodingKey {
        case slug
        case kind
        case type
        case brand
        case displayName = "display_name"
        case displayNameCamel = "displayName"
        case modelCode = "model_code"
        case modelCodeCamel = "modelCode"
        case releaseYear = "release_year"
        case releaseYearCamel = "releaseYear"
        case releaseDate = "release_date"
        case releaseDateCamel = "releaseDate"
        case socSlug = "soc_slug"
        case socSlugCamel = "socSlug"
        case sourceId = "source_id"
        case sourceIdCamel = "sourceId"
        case sourceUrl = "source_url"
        case sourceUrlCamel = "sourceUrl"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        slug = try container.decodeDefaultedString(.slug, defaultValue: "")
        kind = try container.decodeFirstDefaultedString([.kind, .type], defaultValue: "")
        brand = try container.decodeDefaultedString(.brand, defaultValue: "")
        displayName = try container.decodeFirstDefaultedString([.displayName, .displayNameCamel], defaultValue: slug)
        modelCode = try container.decodeFirstIfPresent(String.self, [.modelCode, .modelCodeCamel])
        releaseYear = try container.decodeFirstIfPresent(Int.self, [.releaseYear, .releaseYearCamel])
        releaseDate = try container.decodeFirstIfPresent(String.self, [.releaseDate, .releaseDateCamel])
        socSlug = try container.decodeFirstIfPresent(String.self, [.socSlug, .socSlugCamel])
        sourceId = try container.decodeFirstDefaultedString([.sourceId, .sourceIdCamel], defaultValue: "")
        sourceUrl = try container.decodeFirstIfPresent(String.self, [.sourceUrl, .sourceUrlCamel])
    }
}

extension HardwareResolvedSpec {
    private enum CodingKeys: String, CodingKey {
        case fieldKey = "field_key"
        case fieldKeyCamel = "fieldKey"
        case label
        case value
        case unit
        case status
        case sourceId = "source_id"
        case sourceIdCamel = "sourceId"
        case sourceUrl = "source_url"
        case sourceUrlCamel = "sourceUrl"
        case observedAt = "observed_at"
        case observedAtCamel = "observedAt"
        case claims
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        fieldKey = try container.decodeFirstDefaultedString([.fieldKey, .fieldKeyCamel], defaultValue: "")
        label = try container.decodeDefaultedString(.label, defaultValue: fieldKey)
        value = try container.decodeIfPresent(HardwareFlexibleValue.self, forKey: .value) ?? .string("")
        unit = try container.decodeIfPresent(String.self, forKey: .unit)
        status = try container.decodeDefaultedString(.status, defaultValue: "")
        sourceId = try container.decodeFirstIfPresent(String.self, [.sourceId, .sourceIdCamel])
        sourceUrl = try container.decodeFirstIfPresent(String.self, [.sourceUrl, .sourceUrlCamel])
        observedAt = try container.decodeFirstIfPresent(String.self, [.observedAt, .observedAtCamel])
        claims = try container.decodeIfPresent([HardwareSpecClaim].self, forKey: .claims) ?? []
    }
}

extension HardwareSpecClaim {
    private enum CodingKeys: String, CodingKey {
        case productSlug = "product_slug"
        case productSlugCamel = "productSlug"
        case fieldKey = "field_key"
        case fieldKeyCamel = "fieldKey"
        case label
        case value
        case numericValue = "numeric_value"
        case numericValueCamel = "numericValue"
        case unit
        case category
        case sourceId = "source_id"
        case sourceIdCamel = "sourceId"
        case sourceUrl = "source_url"
        case sourceUrlCamel = "sourceUrl"
        case sourceTier = "source_tier"
        case sourceTierCamel = "sourceTier"
        case verification
        case observedAt = "observed_at"
        case observedAtCamel = "observedAt"
        case status
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        productSlug = try container.decodeFirstDefaultedString([.productSlug, .productSlugCamel], defaultValue: "")
        fieldKey = try container.decodeFirstDefaultedString([.fieldKey, .fieldKeyCamel], defaultValue: "")
        label = try container.decodeDefaultedString(.label, defaultValue: fieldKey)
        value = try container.decodeIfPresent(HardwareFlexibleValue.self, forKey: .value) ?? .string("")
        numericValue = try container.decodeFirstIfPresent(Double.self, [.numericValue, .numericValueCamel])
        unit = try container.decodeIfPresent(String.self, forKey: .unit)
        category = try container.decodeIfPresent(String.self, forKey: .category)
        sourceId = try container.decodeFirstDefaultedString([.sourceId, .sourceIdCamel], defaultValue: "")
        sourceUrl = try container.decodeFirstIfPresent(String.self, [.sourceUrl, .sourceUrlCamel])
        sourceTier = try container.decodeFirstIfPresent(String.self, [.sourceTier, .sourceTierCamel])
        verification = try container.decodeIfPresent(String.self, forKey: .verification)
        observedAt = try container.decodeFirstDefaultedString([.observedAt, .observedAtCamel], defaultValue: "")
        status = try container.decodeIfPresent(String.self, forKey: .status)
    }
}

extension HardwareReview {
    private enum CodingKeys: String, CodingKey {
        case id
        case productSlug = "product_slug"
        case productSlugCamel = "productSlug"
        case sourceId = "source_id"
        case sourceIdCamel = "sourceId"
        case title
        case url
        case publishedAt = "published_at"
        case publishedAtCamel = "publishedAt"
        case score
        case scale
        case methodology
        case observedAt = "observed_at"
        case observedAtCamel = "observedAt"
        case collectionMode = "collection_mode"
        case collectionModeCamel = "collectionMode"
        case note
        case status
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decodeDefaultedString(.id, defaultValue: "")
        productSlug = try container.decodeFirstIfPresent(String.self, [.productSlug, .productSlugCamel])
        sourceId = try container.decodeFirstDefaultedString([.sourceId, .sourceIdCamel], defaultValue: "")
        title = try container.decodeDefaultedString(.title, defaultValue: "")
        url = try container.decodeDefaultedString(.url, defaultValue: "")
        publishedAt = try container.decodeFirstIfPresent(String.self, [.publishedAt, .publishedAtCamel])
        score = try container.decodeIfPresent(HardwareFlexibleValue.self, forKey: .score)
        scale = try container.decodeIfPresent(HardwareFlexibleValue.self, forKey: .scale)
        methodology = try container.decodeDefaultedString(.methodology, defaultValue: "")
        observedAt = try container.decodeFirstDefaultedString([.observedAt, .observedAtCamel], defaultValue: "")
        collectionMode = try container.decodeFirstDefaultedString(
            [.collectionMode, .collectionModeCamel],
            defaultValue: ""
        )
        note = try container.decodeIfPresent(String.self, forKey: .note)
        status = try container.decodeIfPresent(String.self, forKey: .status)
    }
}

extension HardwareOffer {
    private enum CodingKeys: String, CodingKey {
        case id
        case productSlug = "product_slug"
        case productSlugCamel = "productSlug"
        case channelId = "channel_id"
        case channelIdCamel = "channelId"
        case channel
        case label
        case url
        case price
        case currency
        case region
        case observedAt = "observed_at"
        case observedAtCamel = "observedAt"
        case note
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decodeDefaultedString(.id, defaultValue: "")
        productSlug = try container.decodeFirstIfPresent(String.self, [.productSlug, .productSlugCamel])
        channelId = try container.decodeFirstDefaultedString([.channelId, .channelIdCamel], defaultValue: "")
        channel = try container.decodeDefaultedString(.channel, defaultValue: "")
        label = try container.decodeDefaultedString(.label, defaultValue: "")
        url = try container.decodeDefaultedString(.url, defaultValue: "")
        price = try container.decodeIfPresent(HardwareFlexibleValue.self, forKey: .price)
        currency = try container.decodeIfPresent(String.self, forKey: .currency)
        region = try container.decodeIfPresent(String.self, forKey: .region)
        observedAt = try container.decodeFirstIfPresent(String.self, [.observedAt, .observedAtCamel])
        note = try container.decodeIfPresent(String.self, forKey: .note)
    }
}

extension HardwareSource {
    private enum CodingKeys: String, CodingKey {
        case id
        case name
        case tier
        case kind
        case url
        case collectionMode = "collection_mode"
        case collectionModeCamel = "collectionMode"
        case note
        case license
        case licenseUrl = "license_url"
        case licenseUrlCamel = "licenseUrl"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decodeDefaultedString(.id, defaultValue: "")
        name = try container.decodeDefaultedString(.name, defaultValue: id)
        tier = try container.decodeDefaultedString(.tier, defaultValue: "")
        kind = try container.decodeDefaultedString(.kind, defaultValue: "")
        url = try container.decodeDefaultedString(.url, defaultValue: "")
        collectionMode = try container.decodeFirstDefaultedString(
            [.collectionMode, .collectionModeCamel],
            defaultValue: ""
        )
        note = try container.decodeIfPresent(String.self, forKey: .note)
        license = try container.decodeIfPresent(String.self, forKey: .license)
        licenseUrl = try container.decodeFirstIfPresent(String.self, [.licenseUrl, .licenseUrlCamel])
    }
}

extension HardwareDataStatus {
    private enum CodingKeys: String, CodingKey {
        case status
        case collectionMode
        case verifiedClaims
        case conflictedClaims
        case thirdPartyOnlyClaims
        case curatedClaims
        case products
        case officialSources
        case linkOnlySources
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        status = try container.decodeDefaultedString(.status, defaultValue: "")
        collectionMode = try container.decodeDefaultedString(.collectionMode, defaultValue: "")
        verifiedClaims = try container.decodeDefaultedInt(.verifiedClaims, defaultValue: 0)
        conflictedClaims = try container.decodeDefaultedInt(.conflictedClaims, defaultValue: 0)
        thirdPartyOnlyClaims = try container.decodeDefaultedInt(.thirdPartyOnlyClaims, defaultValue: 0)
        curatedClaims = try container.decodeDefaultedInt(.curatedClaims, defaultValue: 0)
        products = try container.decodeDefaultedInt(.products, defaultValue: 0)
        officialSources = try container.decodeDefaultedInt(.officialSources, defaultValue: 0)
        linkOnlySources = try container.decodeDefaultedInt(.linkOnlySources, defaultValue: 0)
    }
}
