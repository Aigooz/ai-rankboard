import Foundation
import SwiftUI
import UIKit

@MainActor
final class AppUpdateStore: ObservableObject {
    static let defaultManifestURL = URL(
        string: "https://raw.githubusercontent.com/Aigooz/ai-rankboard-updates/main/app-update.json"
    )!

    @Published private(set) var update: AppUpdate?
    @Published private(set) var isChecking = false
    @Published private(set) var message = ""
    @Published private(set) var lastCheckedAt: Date?
    @Published var isUpdatePresented = false

    private let lastCheckKey = "lastAppUpdateCheckAt"
    private let updateCheckInterval: TimeInterval = 6 * 60 * 60
    private static let maxManifestBytes = 64 * 1024

    var currentVersionName: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "-"
    }

    var currentVersionCode: Int {
        let raw = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String
        return raw.flatMap(Int.init) ?? 0
    }

    func checkIfNeeded() async {
        let last = UserDefaults.standard.object(forKey: lastCheckKey) as? Date
        guard RefreshPolicy.shouldCheck(
            lastAttempt: last,
            now: Date(),
            minimumSeconds: updateCheckInterval
        ) else {
            return
        }
        await check()
    }

    func check() async {
        guard !isChecking else { return }
        isChecking = true
        lastCheckedAt = Date()
        defer { isChecking = false }

        do {
            let manifest = try await loadManifest()
            let latest = try manifest.iOSUpdate()

            if latest.versionCode <= currentVersionCode {
                update = nil
                message = "应用已是最新版本 v\(currentVersionName)"
            } else {
                update = latest
                message = "发现新版本 v\(latest.versionName)"
                isUpdatePresented = true
            }

            UserDefaults.standard.set(Date(), forKey: lastCheckKey)
        } catch {
            message = "应用更新检查失败：\(error.localizedDescription)"
        }
    }

    func open(_ update: AppUpdate) {
        UIApplication.shared.open(update.installURL)
    }

    nonisolated static func validatedInstallURL(_ rawValue: String?) -> URL? {
        let allowedInstallHosts: Set<String> = [
            "apps.apple.com",
            "testflight.apple.com",
            "github.com",
            "raw.githubusercontent.com",
            "objects.githubusercontent.com",
        ]
        guard let rawValue else { return nil }
        let value = rawValue.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty,
              value.rangeOfCharacter(from: .whitespacesAndNewlines) == nil,
              value.rangeOfCharacter(from: .controlCharacters) == nil,
              let components = URLComponents(string: value),
              components.scheme?.lowercased() == "https",
              let host = components.host?.lowercased(),
              allowedInstallHosts.contains(host),
              components.user == nil,
              components.password == nil,
              components.port == nil,
              components.fragment == nil else {
            return nil
        }
        return components.url
    }

    private func loadManifest() async throws -> AppUpdateManifest {
        let (bytes, response) = try await URLSession.shared.bytes(for: request(for: Self.defaultManifestURL))
        guard let response = response as? HTTPURLResponse else {
            throw AppUpdateError.http(-1)
        }
        guard (200..<300).contains(response.statusCode) else {
            throw AppUpdateError.http(response.statusCode)
        }
        if response.expectedContentLength > Int64(Self.maxManifestBytes) {
            throw AppUpdateError.responseTooLarge
        }

        var data = Data()
        if response.expectedContentLength > 0 {
            data.reserveCapacity(Int(response.expectedContentLength))
        }
        for try await byte in bytes {
            data.append(byte)
            if data.count > Self.maxManifestBytes {
                throw AppUpdateError.responseTooLarge
            }
        }
        return try JSONDecoder().decode(AppUpdateManifest.self, from: data)
    }

    private func request(for url: URL) -> URLRequest {
        var request = URLRequest(url: url)
        request.timeoutInterval = 20
        request.setValue("AI-Rankboard-iOS-Updater/\(currentVersionName)", forHTTPHeaderField: "User-Agent")
        return request
    }
}

struct AppUpdate: Identifiable {
    let versionCode: Int
    let versionName: String
    let notes: String?
    let installURL: URL
    let sizeBytes: Int64?

    var id: Int { versionCode }

    var summary: String {
        var lines: [String] = []
        if let size = sizeBytes, size > 0 {
            lines.append("安装包大小：\(formatByteCount(size))")
        }
        if let notes, !notes.isEmpty {
            lines.append(notes)
        }
        return lines.joined(separator: "\n")
    }
}

private struct AppUpdateManifest: Decodable {
    let iOSVersionCode: Int?
    let iOSVersionName: String?
    let iOSNotes: String?
    let iOSInstallURL: String?
    let iOSSizeBytes: Int64?

    enum CodingKeys: String, CodingKey {
        case iOSVersionCode = "iosVersionCode"
        case iOSVersionName = "iosVersionName"
        case iOSNotes = "iosNotes"
        case iOSInstallURL = "iosInstallUrl"
        case iOSSizeBytes = "iosSizeBytes"
    }

    func iOSUpdate() throws -> AppUpdate {
        guard let versionCode = iOSVersionCode, versionCode > 0,
              let versionName = iOSVersionName?.trimmingCharacters(in: .whitespacesAndNewlines),
              !versionName.isEmpty else {
            throw AppUpdateError.incompleteIOSMetadata
        }
        guard let installURL = AppUpdateStore.validatedInstallURL(iOSInstallURL) else {
            throw AppUpdateError.invalidInstallURL
        }
        return AppUpdate(
            versionCode: versionCode,
            versionName: versionName,
            notes: iOSNotes,
            installURL: installURL,
            sizeBytes: iOSSizeBytes
        )
    }
}

private func formatByteCount(_ bytes: Int64) -> String {
    ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
}

private enum AppUpdateError: LocalizedError {
    case http(Int)
    case responseTooLarge
    case incompleteIOSMetadata
    case invalidInstallURL

    var errorDescription: String? {
        switch self {
        case .http(let code):
            return "HTTP \(code)"
        case .responseTooLarge:
            return "更新清单超过大小限制"
        case .incompleteIOSMetadata:
            return "更新清单缺少完整的 iOS 版本号或版本名称"
        case .invalidInstallURL:
            return "更新清单的 iOS 安装地址不是受控 HTTPS 地址"
        }
    }
}
