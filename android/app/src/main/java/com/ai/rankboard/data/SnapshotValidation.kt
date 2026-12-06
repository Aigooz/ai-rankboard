package com.ai.rankboard.data

/**
 * Rejects structurally broken remote snapshots before any bytes replace the
 * known-good local cache. Empty optional collections remain valid; required
 * identities and required display fields do not.
 */
internal fun snapshotValidationError(snapshot: Snapshot): String? {
    if (snapshot.schemaVersion !in 1..3) {
        return "不支持快照 schema ${snapshot.schemaVersion}"
    }
    if (snapshot.generatedAt.isBlank()) return "快照缺少 generatedAt"
    snapshot.revision?.let { revision ->
        if (parseSnapshotRevision(revision.toString()) == null) {
            return "快照 revision 无效"
        }
    }
    if (snapshot.boards.isEmpty()) return "快照缺少榜单"

    val boardSlugs = HashSet<String>(snapshot.boards.size)
    snapshot.boards.forEach { board ->
        if (board.slug.isBlank() || board.name.isBlank() || board.dimension.isBlank()) {
            return "榜单缺少 slug/name/dimension"
        }
        if (!boardSlugs.add(board.slug)) return "榜单 slug 重复：${board.slug}"
    }

    snapshot.models.forEach { (key, model) ->
        if (key.isBlank() || model.slug.isBlank() || model.displayName.isBlank()) {
            return "模型缺少 slug/display_name"
        }
        if (key != model.slug) return "模型键与 slug 不一致：$key"
    }

    snapshot.entriesByBoard.forEach { (boardSlug, entries) ->
        if (boardSlug.isBlank() || boardSlug !in boardSlugs) {
            return "条目引用了不存在的榜单：$boardSlug"
        }
        val entrySlugs = HashSet<String>(entries.size)
        entries.forEach { entry ->
            if (entry.slug.isBlank() || entry.displayName.isBlank()) {
                return "条目缺少 slug/display_name（榜单 $boardSlug）"
            }
            if (!entrySlugs.add(entry.slug)) {
                return "条目 slug 重复：$boardSlug/${entry.slug}"
            }
        }
    }
    return null
}
