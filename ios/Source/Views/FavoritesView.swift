import SwiftUI

struct FavoritesView: View {
    @ObservedObject var snapshotStore: SnapshotStore
    @ObservedObject var favorites: FavoritesStore

    private struct FavoriteContext: Identifiable {
        let board: Board
        let entry: Entry
        let boardCount: Int

        var id: String { entry.slug }
    }

    private var favoriteContexts: [FavoriteContext] {
        let snapshot = snapshotStore.snapshot
        var counts: [String: Int] = [:]
        var best: [String: (board: Board, entry: Entry)] = [:]

        for board in snapshot.boards {
            for entry in snapshot.entries(board: board.slug) where favorites.contains(entry.slug) {
                counts[entry.slug, default: 0] += 1
                if let current = best[entry.slug] {
                    if entry.rank < current.entry.rank
                        || (entry.rank == current.entry.rank
                            && board.name.localizedCaseInsensitiveCompare(current.board.name) == .orderedAscending) {
                        best[entry.slug] = (board, entry)
                    }
                } else {
                    best[entry.slug] = (board, entry)
                }
            }
        }

        return best.map { slug, value in
            FavoriteContext(board: value.board, entry: value.entry, boardCount: counts[slug, default: 1])
        }
        .sorted {
            if $0.entry.rank != $1.entry.rank { return $0.entry.rank < $1.entry.rank }
            return $0.entry.displayName.localizedCaseInsensitiveCompare($1.entry.displayName) == .orderedAscending
        }
    }

    var body: some View {
        NavigationStack {
            List {
                if favoriteContexts.isEmpty {
                    Text("还没有收藏模型")
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 32)
                } else {
                    ForEach(favoriteContexts) { context in
                        NavigationLink {
                            ModelDetailView(
                                entry: context.entry,
                                snapshot: snapshotStore.snapshot,
                                favorites: favorites
                            )
                        } label: {
                            HStack(spacing: 10) {
                                VendorIcon(vendor: context.entry.vendor, size: 28)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(formatName(context.entry.displayName).0)
                                        .font(.subheadline.weight(.semibold))
                                        .lineLimit(1)
                                    Text(context.board.name)
                                        .font(.caption)
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text(contextLabel(context))
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(2)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    Text(context.entry.score.map { String(format: "%.1f", $0) } ?? "-")
                                        .font(.subheadline.weight(.bold).monospacedDigit())
                                    Text("本榜 #\(context.entry.rank)")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                favorites.toggle(context.entry.slug)
                            } label: {
                                Label("取消收藏", systemImage: "star.slash")
                            }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("我的收藏")
        }
    }

    private func contextLabel(_ context: FavoriteContext) -> String {
        var parts = [context.entry.vendor ?? "未知厂商"]
        parts.append(context.board.metric?.name ?? context.board.scoreType ?? "榜单指标")
        if context.boardCount > 1 {
            parts.append("共 \(context.boardCount) 个榜")
        }
        return parts.joined(separator: " · ")
    }
}
