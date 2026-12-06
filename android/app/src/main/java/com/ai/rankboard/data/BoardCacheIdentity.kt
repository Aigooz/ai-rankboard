package com.ai.rankboard.data

/**
 * Snapshot-backed cache key. Snapshot equality is deep and expensive, so the
 * snapshot instance is compared by identity while the generation detects every
 * successful replacement.
 */
internal class BoardCacheIdentity(
    val generation: Long,
    val snapshot: Snapshot,
) {
    override fun equals(other: Any?): Boolean =
        other is BoardCacheIdentity &&
            generation == other.generation &&
            snapshot === other.snapshot

    override fun hashCode(): Int =
        31 * generation.hashCode() + System.identityHashCode(snapshot)
}
