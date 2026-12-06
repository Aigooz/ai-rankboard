import Foundation
import CryptoKit

private let maxSnapshotManifestBytes = 64 * 1024
private let maxSnapshotDataBytes = 32 * 1024 * 1024
private let maxSnapshotResponseBytes = 40 * 1024 * 1024

enum RefreshPolicy {
    static func shouldCheck(
        lastAttempt: Date?,
        now: Date = Date(),
        minimumSeconds: TimeInterval
    ) -> Bool {
        guard let lastAttempt else { return true }
        // A clock rollback must not suppress checks until wall time catches up.
        if now < lastAttempt { return true }
        return now.timeIntervalSince(lastAttempt) >= max(0, minimumSeconds)
    }
}

struct iOSSnapshotManifest: Decodable {
    var schemaVersion: Int?
    var revision: Int64?
    var dataSha256: String?
    var generatedAt: String?
    var dataUrl: String?

    enum CodingKeys: String, CodingKey {
        case schemaVersion
        case schemaVersionSnake = "schema_version"
        case revision
        case dataSha256
        case dataSha256Snake = "data_sha256"
        case generatedAt
        case generatedAtSnake = "generated_at"
        case dataUrl
        case dataUrlSnake = "data_url"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        schemaVersion = try container.decodeIfPresent(Int.self, forKey: .schemaVersion)
            ?? container.decodeIfPresent(Int.self, forKey: .schemaVersionSnake)
        revision = try container.decodeIfPresent(Int64.self, forKey: .revision)
        dataSha256 = try container.decodeIfPresent(String.self, forKey: .dataSha256)
            ?? container.decodeIfPresent(String.self, forKey: .dataSha256Snake)
        generatedAt = try container.decodeIfPresent(String.self, forKey: .generatedAt)
            ?? container.decodeIfPresent(String.self, forKey: .generatedAtSnake)
        dataUrl = try container.decodeIfPresent(String.self, forKey: .dataUrl)
            ?? container.decodeIfPresent(String.self, forKey: .dataUrlSnake)
    }

    init(
        schemaVersion: Int? = 1,
        revision: Int64?,
        dataSha256: String,
        generatedAt: String?,
        dataUrl: String?
    ) {
        self.schemaVersion = schemaVersion
        self.revision = revision
        self.dataSha256 = dataSha256
        self.generatedAt = generatedAt
        self.dataUrl = dataUrl
    }

    var normalizedDataSHA256: String? {
        let hash = dataSha256?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
        return Self.isSHA256(hash) ? hash : nil
    }

    static func isSHA256(_ value: String) -> Bool {
        value.count == 64 && value.allSatisfy(\.isHexDigit)
    }
}

enum iOSSnapshotSelection {
    case upToDate(URL)
    case download(manifest: iOSSnapshotManifest, manifestURL: URL, dataURL: URL?)
    case legacy(dataURL: URL?, hashURL: URL, expectedHash: String)
}

struct iOSManifestCandidate {
    let manifest: iOSSnapshotManifest
    let manifestURL: URL
    let sourceURL: URL
}

private enum SnapshotError: LocalizedError {
    case invalidHashURL
    case invalidHash
    case invalidSnapshot
    case olderSnapshot
    case httpFailure
    case responseTooLarge

    var errorDescription: String? {
        switch self {
        case .invalidHashURL:
            return "快照地址无法生成校验地址"
        case .invalidHash:
            return "快照校验文件无效"
        case .invalidSnapshot:
            return "快照内容格式不支持"
        case .olderSnapshot:
            return "远端版本较旧，已保留本地快照"
        case .httpFailure:
            return "远端服务器返回错误"
        case .responseTooLarge:
            return "远端响应超过大小限制"
        }
    }
}

@MainActor
final class SnapshotStore: ObservableObject {
    static let defaultRemoteURL = "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json"
    static let resumeRefreshMinimumSeconds: TimeInterval = 15 * 60

    @Published private(set) var snapshot: Snapshot = .empty
    @Published private(set) var isLoading = false
    @Published private(set) var message = ""
    @Published private(set) var lastCheckedAt: Date?

    private var decoder = JSONDecoder()
    private let fileManager = FileManager.default
    private let remoteURLKey = "remoteSnapshotURL"
    private let legacyRemoteTokenKey = "remoteSnapshotToken"
    private let lastRefreshKey = "lastSnapshotRefreshAt"
    private let lastCheckAttemptKey = "lastSnapshotCheckAttemptAt"
    private var refreshInFlight = false

    var remoteURLString: String {
        get { UserDefaults.standard.string(forKey: remoteURLKey) ?? Self.defaultRemoteURL }
        set {
            UserDefaults.standard.set(newValue.trimmingCharacters(in: .whitespacesAndNewlines), forKey: remoteURLKey)
        }
    }

    var remoteTokenString: String {
        get {
            let legacy = UserDefaults.standard.string(forKey: legacyRemoteTokenKey) ?? ""
            if !legacy.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                let token = legacy.trimmingCharacters(in: .whitespacesAndNewlines)
                if KeychainTokenStore.save(token) {
                    UserDefaults.standard.removeObject(forKey: legacyRemoteTokenKey)
                }
                return token
            }
            return KeychainTokenStore.read()
        }
        set {
            let token = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            if token.isEmpty {
                if KeychainTokenStore.delete() {
                    UserDefaults.standard.removeObject(forKey: legacyRemoteTokenKey)
                }
            } else if KeychainTokenStore.save(token) {
                UserDefaults.standard.removeObject(forKey: legacyRemoteTokenKey)
            }
        }
    }

    static func shouldCheckOnResume(
        lastAttempt: Date?,
        now: Date = Date(),
        minimumSeconds: TimeInterval = resumeRefreshMinimumSeconds
    ) -> Bool {
        RefreshPolicy.shouldCheck(
            lastAttempt: lastAttempt,
            now: now,
            minimumSeconds: minimumSeconds
        )
    }

    static func manifestURL(for dataURL: URL) -> URL? {
        manifestURLs(for: dataURL).first
    }

    nonisolated static func manifestURLs(for dataURL: URL) -> [URL] {
        guard var components = URLComponents(url: dataURL, resolvingAgainstBaseURL: false) else {
            return []
        }
        guard let filename = components.path.split(separator: "/").last, !filename.isEmpty else {
            return []
        }
        let base = String(components.path.dropLast(filename.count))
        // Look for a sidecar named after the configured snapshot as well as
        // the default name; this keeps custom `*.json` endpoints working.
        let sidecar = base + "leaderboards.manifest.json"
        components.path = sidecar
        let jsonURL = components.url
        components.path = base + String(filename) + ".manifest.json"
        let customJSON = components.url
        return [jsonURL, customJSON].compactMap { $0 }
    }

    nonisolated static func hashURL(for dataURL: URL) -> URL? {
        guard var components = URLComponents(url: dataURL, resolvingAgainstBaseURL: false),
              components.path.split(separator: "/").last != nil else {
            return nil
        }
        // Keep custom snapshot filenames working; only append the checksum suffix.
        components.path += ".sha256"
        return components.url
    }

    static func sourceCandidates(for configuredURL: URL) -> [URL] {
        let rawPrefix = "https://raw.githubusercontent.com/"
        let host = configuredURL.host?.lowercased() ?? ""
        guard configuredURL.scheme?.lowercased() == "https",
              host == "raw.githubusercontent.com"
        else {
            return [configuredURL]
        }
        var candidates = [configuredURL]
        let absolute = configuredURL.absoluteString
        if absolute.hasPrefix(rawPrefix) {
            let suffix = absolute.dropFirst(rawPrefix.count)
            candidates.append(URL(string: "https://cdn.jsdelivr.net/gh/\(suffix)")!)
            candidates.append(URL(string: "https://gh-proxy.com/\(absolute)")!)
            candidates.append(URL(string: "https://ghfast.top/\(absolute)")!)
        }
        return candidates
    }

    static func resolveRelativeDataURL(_ declared: String?, manifestURL: URL) -> URL? {
        let value = declared?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if value.hasPrefix("//")
            || value.contains("\\")
            || value.range(of: #"[\u0000-\u0020\u007f]"#, options: .regularExpression) != nil {
            return nil
        }
        guard let resolved = URL(
            string: value.isEmpty ? "leaderboards.json" : value,
            relativeTo: manifestURL
        )?.absoluteURL else {
            return nil
        }
        return resolved.scheme?.lowercased() == "https" && resolved.host == manifestURL.host ? resolved : nil
    }

    static func compareManifests(_ left: iOSManifestCandidate, _ right: iOSManifestCandidate) -> Bool {
        let leftRevision = left.manifest.revision ?? .min
        let rightRevision = right.manifest.revision ?? .min
        if leftRevision != rightRevision { return leftRevision < rightRevision }
        let leftDate = left.manifest.generatedAt.flatMap(parseISO8601Date)?.timeIntervalSince1970 ?? .leastNonzeroMagnitude
        let rightDate = right.manifest.generatedAt.flatMap(parseISO8601Date)?.timeIntervalSince1970 ?? .leastNonzeroMagnitude
        return leftDate < rightDate
    }

    static func isPublishAuthority(_ candidate: iOSManifestCandidate, configuredURL: URL) -> Bool {
        let host = candidate.sourceURL.host?.lowercased() ?? ""
        return host == "raw.githubusercontent.com"
            || host == "api.github.com"
            || (candidate.sourceURL == configuredURL
                && !["cdn.jsdelivr.net", "gh-proxy.com", "ghfast.top"].contains(host))
    }

    static func rejectOlder(
        revision: Int64?,
        generatedAt: String?,
        currentRevision: Int64?,
        currentGeneratedAt: String?,
        allowOlder: Bool = false
    ) -> Bool {
        if allowOlder { return false }
        if let revision, let currentRevision, revision < currentRevision {
            return true
        }
        guard let generated = generatedAt.flatMap(parseISO8601Date),
              let current = currentGeneratedAt.flatMap(parseISO8601Date) else {
            return false
        }
        return generated < current
    }

    nonisolated static func legacyHash(from text: String) -> String? {
        let hash = text.split(whereSeparator: \.isWhitespace).first.map(String.init)?.lowercased() ?? ""
        return iOSSnapshotManifest.isSHA256(hash) ? hash : nil
    }

    nonisolated static func parseManifest(_ text: String) -> iOSSnapshotManifest? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if trimmed.hasPrefix("{") {
            guard let data = trimmed.data(using: .utf8),
                  let manifest = try? JSONDecoder().decode(iOSSnapshotManifest.self, from: data),
                  manifest.schemaVersion == nil || manifest.schemaVersion == 1,
                  manifest.normalizedDataSHA256 != nil,
                  manifest.revision.map({ $0 > 0 }) ?? true else {
                return nil
            }
            return manifest
        }
        guard let hash = legacyHash(from: trimmed) else { return nil }
        let fields = trimmed.split(whereSeparator: \.isWhitespace).reduce(into: [String: String]()) { result, token in
            let value = String(token)
            guard let separator = value.firstIndex(of: "=") else { return }
            result[value[..<separator].lowercased()] = String(value[value.index(after: separator)...])
        }
        return iOSSnapshotManifest(
            schemaVersion: nil,
            revision: fields["revision"].flatMap(Int64.init).flatMap { $0 > 0 ? $0 : nil },
            dataSha256: hash,
            generatedAt: fields["generatedat"] ?? fields["generated_at"],
            dataUrl: fields["dataurl"] ?? fields["data_url"]
        )
    }

    static func parseISO8601Date(_ value: String) -> Date? {
        let value = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return nil }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: value)
    }

    init() {
        Task {
            await loadInitial()
            await refreshIfStale()
        }
    }

    func loadInitial() async {
        if loadDownloadedSnapshot() {
            return
        }
        loadBundledSnapshot()
    }

    func refreshIfForegroundDue() async {
        let last = UserDefaults.standard.object(forKey: lastCheckAttemptKey) as? Date
        guard Self.shouldCheckOnResume(lastAttempt: last) else { return }
        await refresh()
    }

    func loadBundledSnapshot() {
        guard let url = Bundle.main.url(forResource: "leaderboards", withExtension: "json"),
              let data = try? Data(contentsOf: url) else {
            message = "内置榜单数据缺失"
            return
        }
        decodeAndApply(data, downloaded: false)
    }

    private func loadDownloadedSnapshot() -> Bool {
        guard let cached = loadCachedSnapshot() else { return false }
        return decodeAndApply(cached.data, downloaded: true)
    }

    @discardableResult
    private func decodeAndApply(_ data: Data, downloaded: Bool) -> Bool {
        if let decoded = try? decoder.decode(Snapshot.self, from: data) {
            snapshot = decoded
            message = downloaded ? "已加载远端快照" : "已加载内置快照"
            return true
        }
        message = "榜单数据解析失败"
        return false
    }

    func refresh() async {
        if refreshInFlight { return }
        let urlString = remoteURLString.isEmpty
            ? Self.defaultRemoteURL
            : remoteURLString
        guard let url = URL(string: urlString) else {
            message = "远端快照地址无效"
            return
        }
        isLoading = true
        refreshInFlight = true
        defer { isLoading = false }
        defer { refreshInFlight = false }
        let attempt = Date()
        lastCheckedAt = attempt
        UserDefaults.standard.set(attempt, forKey: lastCheckAttemptKey)

        do {
            let selection = try await selectRemoteSnapshot(configuredURL: url)
            switch selection {
            case .upToDate:
                message = "榜单数据已是最新"
                UserDefaults.standard.set(Date(), forKey: lastRefreshKey)
                return
            case let .download(manifest, manifestURL, declaredDataURL):
                let expectedHash = manifest.normalizedDataSHA256!
                let data = try await downloadSnapshotData(
                    manifest: manifest,
                    manifestURL: manifestURL,
                    preferredDataURL: declaredDataURL,
                    configuredURL: url,
                    expectedHash: expectedHash
                )
                try applyRemoteSnapshot(
                    data,
                    expectedHash: expectedHash,
                    expectedRevision: manifest.revision
                )
            case let .legacy(dataURL, _, expectedHash):
                if let existing = loadCachedSnapshot(),
                   verify(existing.data, expectedHash: expectedHash) {
                    message = "榜单数据已是最新"
                    UserDefaults.standard.set(Date(), forKey: lastRefreshKey)
                    return
                }
                // The authoritative checksum may come from GitHub while the
                // bytes are fetched from a faster mirror. Every endpoint must
                // match that same checksum before it can be applied.
                var accepted: Data?
                for endpoint in Self.sourceCandidates(for: dataURL ?? url) {
                    if let candidate = try? await fetchData(endpoint, source: endpoint),
                       verify(candidate, expectedHash: expectedHash) {
                        accepted = candidate
                        break
                    }
                }
                guard let data = accepted else { throw SnapshotError.invalidHash }
                try applyRemoteSnapshot(data, expectedHash: expectedHash)
            }
            try? fileManager.createDirectory(at: documentsDirectory, withIntermediateDirectories: true)
            message = "榜单数据已更新"
            UserDefaults.standard.set(Date(), forKey: lastRefreshKey)
        } catch {
            message = "更新失败：\(error.localizedDescription)"
        }
    }

    private func selectRemoteSnapshot(configuredURL: URL) async throws -> iOSSnapshotSelection {
        let sources = Self.sourceCandidates(for: configuredURL)
        let manifestResults = await withTaskGroup(of: iOSManifestCandidate?.self) { group in
            for source in sources {
                let token = await MainActor.run { self.remoteTokenString }
                group.addTask {
                    for manifestURL in Self.manifestURLs(for: source) {
                        guard let text = await Self.authenticatedManifestText(manifestURL, token: token),
                              let manifest = Self.parseManifest(text),
                              manifest.normalizedDataSHA256 != nil
                        else { continue }
                        return iOSManifestCandidate(
                            manifest: manifest,
                            manifestURL: manifestURL,
                            sourceURL: source
                        )
                    }
                    return nil
                }
            }
            var candidates: [iOSManifestCandidate] = []
            for await candidate in group {
                if let candidate { candidates.append(candidate) }
            }
            return candidates
        }
        // GitHub and the configured endpoint are publish authorities. A mirror
        // may accelerate transfers, but it must not win selection merely by
        // claiming a higher revision; only fall back to mirrors when neither
        // authority produced a manifest.
        let authorities = manifestResults.filter { candidate in
            Self.isPublishAuthority(candidate, configuredURL: configuredURL)
        }
        // A mirror manifest is not a signature. If no authority produced a
        // manifest, fall through to an authoritative checksum sidecar instead
        // of trusting a mirror's self-declared revision and hash.
        let manifests = authorities.sorted(by: Self.compareManifests)
        if let selected = manifests.last {
            guard !Self.rejectOlder(
                revision: selected.manifest.revision,
                generatedAt: selected.manifest.generatedAt,
                currentRevision: snapshot.revision,
                currentGeneratedAt: snapshot.generatedAt
            ) else {
                return .upToDate(selected.manifestURL)
            }
            let expectedHash = selected.manifest.normalizedDataSHA256!
            if let existing = loadCachedSnapshot(),
               existing.expectedHash == expectedHash,
               verify(existing.data, expectedHash: expectedHash) {
                return .upToDate(selected.manifestURL)
            }
            return .download(
                manifest: selected.manifest,
                manifestURL: selected.manifestURL,
                dataURL: Self.resolveRelativeDataURL(selected.manifest.dataUrl, manifestURL: selected.manifestURL)
            )
        }

        let legacyResults = await withTaskGroup(of: (URL, URL, String)?.self) { group in
            for source in sources {
                let token = await MainActor.run { self.remoteTokenString }
                group.addTask {
                    guard let hashURL = Self.hashURL(for: source),
                          let text = await Self.authenticatedManifestText(hashURL, token: token),
                          let hash = Self.legacyHash(from: text)
                    else { return nil }
                    return (source, hashURL, hash)
                }
            }
            var candidates: [(URL, URL, String)] = []
            for await candidate in group {
                if let candidate { candidates.append(candidate) }
            }
            return candidates
        }
        let authoritativeLegacy = legacyResults.filter { candidate in
            let source = candidate.0
            let host = source.host?.lowercased() ?? ""
            return host == "raw.githubusercontent.com"
                || host == "api.github.com"
                || source == configuredURL
        }
        if let selected = authoritativeLegacy.first {
            return .legacy(dataURL: selected.0, hashURL: selected.1, expectedHash: selected.2)
        }
        throw SnapshotError.invalidHash
    }

    private func downloadSnapshotData(
        manifest: iOSSnapshotManifest,
        manifestURL: URL,
        preferredDataURL: URL?,
        configuredURL: URL,
        expectedHash: String
    ) async throws -> Data {
        let sources = Self.sourceCandidates(for: configuredURL)
        var endpoints: [URL] = preferredDataURL.map { [$0] } ?? sources
        if let preferredDataURL,
           let source = sources.first(where: { candidate in
               guard let candidateManifest = Self.manifestURL(for: candidate) else { return false }
               return candidateManifest.host == manifestURL.host
                   && candidateManifest.path == manifestURL.path
           }) {
            endpoints.append(source)
        }
        endpoints.append(contentsOf: sources)
        let unique = endpoints.reduce(into: [URL]()) { result, url in
            if !result.contains(url) { result.append(url) }
        }
        for endpoint in unique {
            do {
                let data = try await fetchData(endpoint, source: endpoint)
                if verify(data, expectedHash: expectedHash) { return data }
            } catch {
                continue
            }
        }
        throw SnapshotError.invalidHash
    }

    private func applyRemoteSnapshot(
        _ data: Data,
        expectedHash: String,
        expectedRevision: Int64? = nil
    ) throws {
        guard verify(data, expectedHash: expectedHash) else {
            throw SnapshotError.invalidHash
        }
        guard let decoded = try? decoder.decode(Snapshot.self, from: data) else {
            throw SnapshotError.invalidSnapshot
        }
        if let expectedRevision {
            guard decoded.revision == expectedRevision else {
                throw SnapshotError.invalidSnapshot
            }
        }
        guard decoded.schemaVersion >= 1, !decoded.boards.isEmpty,
              !Self.rejectOlder(
                revision: decoded.revision,
                generatedAt: decoded.generatedAt,
                currentRevision: snapshot.revision,
                currentGeneratedAt: snapshot.generatedAt
              ) else {
            throw SnapshotError.olderSnapshot
        }
        try publishCachedSnapshot(data, expectedHash: expectedHash)
        snapshot = decoded
    }

    /// Probe manifests and checksums with the same authenticated request path
    /// used for the payload. Private GitHub repositories otherwise fail before
    /// the download stage even when a valid token is configured.
    nonisolated private static func authenticatedManifestText(
        _ url: URL,
        token: String
    ) async -> String? {
        guard let data = await fetchData(url, token: token) else { return nil }
        return String(data: decodeGithubContentsData(data, url: url), encoding: .utf8)
    }

    private func fetchData(_ url: URL, source: URL) async throws -> Data {
        let data = try await Self.boundedData(
            for: request(for: url, source: source),
            maxBytes: maxSnapshotResponseBytes
        )
        let decoded = Self.decodeGithubContentsData(data, url: url)
        guard decoded.count <= maxSnapshotDataBytes else {
            throw SnapshotError.responseTooLarge
        }
        return decoded
    }

    nonisolated private static func fetchData(_ url: URL, token: String = "") async -> Data? {
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        request.setValue("application/vnd.github.raw+json", forHTTPHeaderField: "Accept")
        request.setValue("AI-Rankboard-iOS", forHTTPHeaderField: "User-Agent")
        let host = url.host?.lowercased() ?? ""
        let githubHosts = ["api.github.com", "raw.githubusercontent.com", "github.com"]
        if !token.isEmpty, githubHosts.contains(host) {
            request.setValue("token \(token)", forHTTPHeaderField: "Authorization")
        }
        guard let data = try? await boundedData(
            for: request,
            maxBytes: maxSnapshotManifestBytes
        ) else { return nil }
        let decoded = decodeGithubContentsData(data, url: url)
        return decoded.count <= maxSnapshotManifestBytes ? decoded : nil
    }

    nonisolated private static func boundedData(
        for request: URLRequest,
        maxBytes: Int
    ) async throws -> Data {
        let (bytes, response) = try await URLSession.shared.bytes(for: request)
        guard let response = response as? HTTPURLResponse else {
            throw SnapshotError.httpFailure
        }
        guard 200..<300 ~= response.statusCode else {
            throw SnapshotError.httpFailure
        }
        if response.expectedContentLength > Int64(maxBytes) {
            throw SnapshotError.responseTooLarge
        }

        var data = Data()
        if response.expectedContentLength > 0 {
            data.reserveCapacity(Int(response.expectedContentLength))
        }
        for try await byte in bytes {
            data.append(byte)
            if data.count > maxBytes {
                throw SnapshotError.responseTooLarge
            }
        }
        return data
    }

    /// GitHub Contents API returns a JSON envelope unless raw media type is
    /// honoured by every proxy on the path. Decode that shape before parsing
    /// a manifest, checksum, or snapshot body.
    nonisolated private static func decodeGithubContentsData(_ data: Data, url: URL) -> Data {
        guard url.host?.lowercased() == "api.github.com",
              let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              object["encoding"] as? String == "base64",
              let content = object["content"] as? String,
              let decoded = Data(base64Encoded: content.replacingOccurrences(of: "\n", with: "")) else {
            return data
        }
        return decoded
    }

    private func verify(_ data: Data, expectedHash: String) -> Bool {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined() == expectedHash.lowercased()
    }

    private func request(for url: URL, source: URL? = nil) -> URLRequest {
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        request.setValue("application/vnd.github.raw+json", forHTTPHeaderField: "Accept")
        request.setValue("AI-Rankboard-iOS", forHTTPHeaderField: "User-Agent")

        let token = remoteTokenString
        let authorizedHost = source?.host?.lowercased() ?? url.host?.lowercased() ?? ""
        let host = url.host?.lowercased() ?? ""
        let githubHosts = ["api.github.com", "raw.githubusercontent.com", "github.com"]
        if !token.isEmpty, githubHosts.contains(host), githubHosts.contains(authorizedHost) {
            request.setValue("token \(token)", forHTTPHeaderField: "Authorization")
        }
        return request
    }

    private var documentsDirectory: URL {
        fileManager.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }

    private var snapshotCacheDirectoryURL: URL {
        documentsDirectory.appendingPathComponent("snapshot-cache", isDirectory: true)
    }

    private var activeCachePointerURL: URL {
        snapshotCacheDirectoryURL.appendingPathComponent("current", isDirectory: false)
    }

    private struct CachedSnapshot {
        let data: Data
        let expectedHash: String
    }

    private func loadCachedSnapshot() -> CachedSnapshot? {
        if let directory = activeCacheDirectory(),
           let cached = loadCachedSnapshot(at: directory) {
            return cached
        }
        // Read caches written by earlier app versions after the versioned cache
        // is unavailable or invalid. No files are removed during this fallback.
        return loadCachedSnapshot(at: documentsDirectory)
    }

    private func loadCachedSnapshot(at directory: URL) -> CachedSnapshot? {
        let dataURL = directory.appendingPathComponent("leaderboards.json")
        let hashURL = directory.appendingPathComponent("leaderboards.json.sha256")
        if let attributes = try? fileManager.attributesOfItem(atPath: dataURL.path),
           let size = attributes[.size] as? NSNumber,
           size.intValue > maxSnapshotDataBytes {
            return nil
        }
        guard let data = try? Data(contentsOf: dataURL),
              let hashText = try? String(contentsOf: hashURL, encoding: .ascii),
              let expectedHash = Self.legacyHash(from: hashText),
              verify(data, expectedHash: expectedHash) else {
            return nil
        }
        return CachedSnapshot(data: data, expectedHash: expectedHash)
    }

    private func activeCacheDirectory() -> URL? {
        guard let rawName = try? String(contentsOf: activeCachePointerURL, encoding: .utf8) else {
            return nil
        }
        let name = rawName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty,
              name.hasPrefix("snapshot-"),
              !name.contains("/"),
              !name.contains("\\"),
              name != ".",
              name != ".." else {
            return nil
        }
        let directory = snapshotCacheDirectoryURL.appendingPathComponent(name, isDirectory: true)
        var isDirectory: ObjCBool = false
        guard fileManager.fileExists(atPath: directory.path, isDirectory: &isDirectory),
              isDirectory.boolValue else {
            return nil
        }
        return directory
    }

    private func publishCachedSnapshot(_ data: Data, expectedHash: String) throws {
        try fileManager.createDirectory(at: snapshotCacheDirectoryURL, withIntermediateDirectories: true)

        let versionName = "snapshot-\(Int(Date().timeIntervalSince1970))-\(UUID().uuidString.lowercased())"
        let temporaryDirectory = snapshotCacheDirectoryURL.appendingPathComponent(
            ".tmp-\(UUID().uuidString.lowercased())",
            isDirectory: true
        )
        let publishedDirectory = snapshotCacheDirectoryURL.appendingPathComponent(
            versionName,
            isDirectory: true
        )

        try fileManager.createDirectory(at: temporaryDirectory, withIntermediateDirectories: false)
        do {
            try data.write(
                to: temporaryDirectory.appendingPathComponent("leaderboards.json"),
                options: .atomic
            )
            try (expectedHash + "  leaderboards.json\n").write(
                to: temporaryDirectory.appendingPathComponent("leaderboards.json.sha256"),
                atomically: true,
                encoding: .ascii
            )
            try fileManager.moveItem(at: temporaryDirectory, to: publishedDirectory)
            try (versionName + "\n").write(
                to: activeCachePointerURL,
                atomically: true,
                encoding: .utf8
            )
        } catch {
            try? fileManager.removeItem(at: temporaryDirectory)
            try? fileManager.removeItem(at: publishedDirectory)
            throw error
        }

        cleanupInactiveCaches(keeping: publishedDirectory)
    }

    private func cleanupInactiveCaches(keeping activeDirectory: URL) {
        guard let entries = try? fileManager.contentsOfDirectory(
            at: snapshotCacheDirectoryURL,
            includingPropertiesForKeys: nil
        ) else {
            return
        }
        for entry in entries {
            let name = entry.lastPathComponent
            guard entry.standardizedFileURL != activeDirectory.standardizedFileURL,
                  (name.hasPrefix("snapshot-") || name.hasPrefix(".tmp-")) else {
                continue
            }
            try? fileManager.removeItem(at: entry)
        }
    }

    private func refreshIfStale() async {
        let last = UserDefaults.standard.object(forKey: lastRefreshKey) as? Date
        guard RefreshPolicy.shouldCheck(
            lastAttempt: last,
            now: Date(),
            minimumSeconds: 60 * 60
        ) else { return }
        await refresh()
    }
}
