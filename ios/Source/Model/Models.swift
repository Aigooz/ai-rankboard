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

func releaseDateLabel(_ value: String?) -> String {
    let text = (value ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    guard text.range(of: #"^\d{4}-\d{2}-\d{2}"#, options: .regularExpression) != nil else {
        return "发布日期待核实"
    }
    return "发布 \(String(text.prefix(10)))"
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
