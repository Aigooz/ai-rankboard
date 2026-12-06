package com.ai.rankboard.ui.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.FavoriteEntity
import com.ai.rankboard.data.LeaderboardRepository
import com.ai.rankboard.data.ModelDetailResponse
import com.ai.rankboard.data.SnapshotStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FavoritesUiState(
    val favorites: List<FavoriteEntity> = emptyList(),
    val details: Map<String, ModelDetailResponse?> = emptyMap(),
    val generation: String = "",
    val writeError: String? = null,
)

internal data class FavoriteSnapshotGeneration(
    val revision: Long?,
    val generatedAt: String,
) {
    val key: String get() = "${revision ?: 0}:$generatedAt"
}

internal data class FavoriteDetailCacheEntry(
    val generation: FavoriteSnapshotGeneration,
    val detail: ModelDetailResponse?,
)

internal fun favoriteDetailNeedsReload(
    cached: FavoriteDetailCacheEntry?,
    generation: FavoriteSnapshotGeneration,
): Boolean = cached == null || cached.generation != generation || cached.detail == null

class FavoritesViewModel(
    private val repository: LeaderboardRepository,
    snapshotStore: SnapshotStore,
) : ViewModel() {

    private val _state = MutableStateFlow(FavoritesUiState())
    val state: StateFlow<FavoritesUiState> = _state.asStateFlow()

    private val detailCache = mutableMapOf<String, FavoriteDetailCacheEntry>()

    // 收藏删除不依赖页面 composition/ViewModel 生命周期；用户点删除后立即返回也能完成落库。
    private val favoriteWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        viewModelScope.launch {
            combine(repository.favorites(), snapshotStore.snapshotFlow) { favorites, snapshot ->
                favorites to FavoriteSnapshotGeneration(snapshot.revision, snapshot.generatedAt)
            }
                .distinctUntilChanged()
                .collectLatest { (favorites, generation) ->
                    val slugs = favorites.mapTo(mutableSetOf()) { it.modelSlug }
                    detailCache.keys.retainAll(slugs)
                    detailCache.entries.removeAll { it.value.generation != generation }
                    _state.update {
                        it.copy(
                            favorites = favorites,
                            details = detailCache.mapValues { (_, entry) -> entry.detail },
                            generation = generation.key,
                        )
                    }

                    favorites.forEach { favorite ->
                        val cached = detailCache[favorite.modelSlug]
                        if (!favoriteDetailNeedsReload(cached, generation)) return@forEach
                        val detail = runCatching {
                            repository.modelDetail(favorite.modelSlug)
                        }.getOrNull()
                        currentCoroutineContext().ensureActive()
                        if (_state.value.generation != generation.key) return@forEach
                        detailCache[favorite.modelSlug] = FavoriteDetailCacheEntry(generation, detail)
                        _state.update {
                            it.copy(details = detailCache.mapValues { (_, entry) -> entry.detail })
                        }
                    }
                }
        }
    }

    fun removeFavorite(slug: String, displayName: String) {
        _state.update { current ->
            current.copy(favorites = current.favorites.filterNot { it.modelSlug == slug })
        }
        favoriteWriteScope.launch {
            runCatching { repository.setFavorite(slug, displayName, false) }
                .onFailure { error ->
                    _state.update { it.copy(writeError = error.message ?: "取消收藏失败") }
                }
        }
    }

    companion object {
        fun factory(app: RankboardApp): ViewModelProvider.Factory = viewModelFactory {
            initializer { FavoritesViewModel(app.repository, app.snapshotStore) }
        }
    }
}
