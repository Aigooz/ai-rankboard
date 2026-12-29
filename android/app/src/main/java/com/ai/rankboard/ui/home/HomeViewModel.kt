package com.ai.rankboard.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.BoardDto
import com.ai.rankboard.data.EntryDto
import com.ai.rankboard.data.LeaderboardRepository
import com.ai.rankboard.data.ModelRegion
import com.ai.rankboard.data.PeriodOption
import com.ai.rankboard.data.Periods
import com.ai.rankboard.data.SnapshotInfo
import com.ai.rankboard.data.SourceCoverage
import com.ai.rankboard.data.SnapshotUpdateStatus
import com.ai.rankboard.data.sourceCoverage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeTab(val dimension: String, val label: String)

val HOME_TABS = listOf(
    HomeTab("overall", "综合榜"),
    HomeTab("coding", "代码榜"),
    HomeTab("writing", "写作榜"),
    HomeTab("multimodal", "多模态榜"),
    HomeTab(Periods.MONTH, "月榜"),
    HomeTab(Periods.QUARTER, "季榜"),
    HomeTab(Periods.YEAR, "年榜"),
    HomeTab("agent", "智能体榜"),
    HomeTab("search", "搜索榜"),
    HomeTab("speed", "速度榜"),
    HomeTab("value", "性价比榜"),
    HomeTab("math", "数学榜"),
    HomeTab("reasoning", "推理榜"),
    HomeTab("instruction", "指令遵循榜"),
    HomeTab("analysis", "数据分析榜"),
)

data class HomeUiState(
    val tab: String = HOME_TABS.first().dimension,
    val boardsForTab: List<BoardDto> = emptyList(),
    val selectedBoard: String = "",
    val allBoardsForTab: List<BoardDto> = emptyList(),
    val period: String? = null,
    val periodOptions: List<PeriodOption> = emptyList(),
    val sourceFilter: String? = null,
    val sort: String = "rank",
    val query: String = "",
    val vendorOptions: List<String> = emptyList(),
    val vendorFilter: Set<String> = emptySet(),
    val licenseFilter: Set<String> = emptySet(),
    val regionFilter: ModelRegion = ModelRegion.ALL,
    val entries: List<EntryDto> = emptyList(),
    val total: Int = 0,
    val scoreMin: Double? = null,
    val scoreMax: Double? = null,
    val recentModels: List<EntryDto> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val offline: Boolean = false,
    val snapshotInfo: SnapshotInfo? = null,
    val sourceCoverage: List<SourceCoverage> = emptyList(),
    val updateMessage: String = "",
    val hleReference: com.ai.rankboard.data.BenchmarkReferenceDto? = null,
)

class HomeViewModel(
    private val repository: LeaderboardRepository,
    initialTab: String = "overall",
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState(tab = initialTab.takeIf { tab -> HOME_TABS.any { it.dimension == tab } } ?: "overall"))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var boardsJob: Job? = null
    private var searchJob: Job? = null
    private var vendorJob: Job? = null
    private var loadKey: List<Any?>? = null
    private var requestVersion = 0L

    init {
        _state.update {
            it.copy(
                snapshotInfo = repository.snapshotInfo(),
                sourceCoverage = repositorySourceCoverage(),
                hleReference = repository.benchmarkReference("hle"),
            )
        }
        loadBoardsForTab(_state.value.tab)
        viewModelScope.launch {
            val recent = runCatching { repository.recentlyReleasedModels() }.getOrDefault(emptyList())
            _state.update { it.copy(recentModels = recent) }
        }
    }

    fun selectTab(dimension: String) {
        if (HOME_TABS.none { it.dimension == dimension }) return
        if (_state.value.tab == dimension) return
        beginRequest()
        searchJob?.cancel()
        _state.update {
            it.copy(
                tab = dimension,
                allBoardsForTab = emptyList(),
                sourceFilter = null,
                boardsForTab = emptyList(),
                selectedBoard = "",
                period = null,
                periodOptions = emptyList(),
                entries = emptyList(),
                total = 0,
                offline = false,
                loading = true,
                loadMoreError = null,
            )
        }
        loadBoardsForTab(dimension)
    }

    fun selectBoard(slug: String) {
        if (_state.value.selectedBoard == slug) return
        _state.update {
            it.copy(
                selectedBoard = slug,
                vendorFilter = emptySet(),
                licenseFilter = emptySet(),
            )
        }
        loadVendorOptions(slug)
        refresh(showLoading = true)
    }

    fun setSourceFilter(sourceId: String?) {
        if (_state.value.sourceFilter == sourceId) return
        beginRequest()
        searchJob?.cancel()
        _state.update {
            it.copy(
                sourceFilter = sourceId,
                selectedBoard = "",
                boardsForTab = emptyList(),
                entries = emptyList(),
                total = 0,
                vendorFilter = emptySet(),
                licenseFilter = emptySet(),
                loading = true,
                loadMoreError = null,
            )
        }
        loadBoardsForTab(_state.value.tab)
    }

    fun setSort(sort: String) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort) }
        refresh(showLoading = true)
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300)
            refresh(showLoading = _state.value.entries.isEmpty())
        }
    }

    fun setVendorFilter(value: String) {
        _state.update { it.copy(vendorFilter = it.vendorFilter.toggle(value)) }
        refresh(showLoading = true)
    }

    fun setLicenseFilter(value: String) {
        _state.update { it.copy(licenseFilter = it.licenseFilter.toggle(value)) }
        refresh(showLoading = true)
    }

    fun setRegionFilter(value: ModelRegion) {
        if (_state.value.regionFilter == value) return
        _state.update { it.copy(regionFilter = value) }
        refresh(showLoading = true)
    }

    fun clearValueFilters() {
        val changed = _state.value.vendorFilter.isNotEmpty() ||
            _state.value.licenseFilter.isNotEmpty() ||
            _state.value.regionFilter != ModelRegion.ALL
        if (!changed) return
        _state.update {
            it.copy(
                vendorFilter = emptySet(),
                licenseFilter = emptySet(),
                regionFilter = ModelRegion.ALL,
            )
        }
        refresh(showLoading = true)
    }

    fun setPeriod(value: String) {
        if (_state.value.period == value) return
        _state.update { it.copy(period = value) }
        refresh(showLoading = true)
    }

    fun refresh(showLoading: Boolean = false) {
        val board = _state.value.selectedBoard
        if (board.isEmpty()) return
        val version = beginRequest()
        loadJob = viewModelScope.launch {
            if (version != requestVersion) return@launch
            if (showLoading) {
                _state.update { it.copy(loading = true, loadMoreError = null) }
            }
            _state.update { it.copy(refreshing = true, loadMoreError = null) }
            try {
                fetchAllPages(board, version)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep the previous page visible; loading flags are reset below.
            } finally {
                if (version == requestVersion) {
                    _state.update { it.copy(loading = false, refreshing = false) }
                }
            }
        }
    }

    fun refreshFromUser() {
        val version = beginRequest()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val updateResult = runCatching { repository.refreshSnapshot() }.getOrNull()
                if (version != requestVersion) return@launch
                _state.update {
                    it.copy(
                        snapshotInfo = repository.snapshotInfo(),
                        sourceCoverage = repositorySourceCoverage(),
                        hleReference = repository.benchmarkReference("hle"),
                        updateMessage = updateResult?.message.orEmpty(),
                    )
                }
                if (updateResult?.status == SnapshotUpdateStatus.UPDATED) {
                    _state.update { it.copy(selectedBoard = "") }
                    loadBoardsForTab(_state.value.tab)
                } else {
                    fetchAllPages(_state.value.selectedBoard, version)
                }
            } finally {
                if (version == requestVersion) {
                    _state.update { it.copy(refreshing = false) }
                }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loadingMore || s.refreshing || s.entries.size >= s.total || s.selectedBoard.isEmpty()) return
        val board = s.selectedBoard
        val version = beginRequest()
        loadJob = viewModelScope.launch {
            if (version != requestVersion) return@launch
            _state.update { it.copy(loadingMore = true, loadMoreError = null) }
            try {
                val loaded = fetchPage(board, reset = false, requestVersion = version)
                if (!loaded && version == requestVersion) {
                    _state.update { it.copy(loadMoreError = "加载更多失败，请重试") }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (version == requestVersion) {
                    _state.update { it.copy(loadMoreError = "加载更多失败，请重试") }
                }
            } finally {
                if (version == requestVersion) {
                    _state.update { it.copy(loadingMore = false) }
                }
            }
        }
    }

    private fun loadBoardsForTab(dimension: String) {
        boardsJob?.cancel()
        boardsJob = viewModelScope.launch {
            if (dimension in Periods.supported) {
                val options = runCatching { repository.periodOptions(dimension) }
                    .getOrDefault(emptyList())
                if (_state.value.tab != dimension) return@launch
                if (options.isEmpty()) {
                    _state.update { it.copy(loading = false, entries = emptyList(), total = 0) }
                    return@launch
                }
                val selectedPeriod = _state.value.period
                    ?.takeIf { value -> options.any { it.id == value } }
                    ?: options.first().id
                val board = BoardDto(
                    slug = "overall",
                    name = "${Periods.label(dimension, selectedPeriod)}综合榜",
                    dimension = dimension,
                )
                if (_state.value.tab != dimension) return@launch
                _state.update {
                    it.copy(
                        period = selectedPeriod,
                        periodOptions = options,
                        selectedBoard = board.slug,
                        allBoardsForTab = listOf(board),
                        boardsForTab = listOf(board),
                        loading = false,
                    )
                }
                loadVendorOptions(board.slug)
                refresh(showLoading = true)
                return@launch
            }
            val allBoards = repository.boardsForDimension(dimension) ?: FALLBACK_BOARDS[dimension].orEmpty()
            if (_state.value.tab != dimension) return@launch
            val preferredSource = _state.value.sourceFilter
            val filtered = com.ai.rankboard.data.filterBoardsBySource(allBoards, preferredSource)
            val effectiveSource = when {
                filtered.isNotEmpty() -> preferredSource
                allBoards.isNotEmpty() -> null
                else -> preferredSource
            }
            val displayedBoards = when (effectiveSource) {
                null -> allBoards
                else -> filtered
            }
            val sortedBoards = com.ai.rankboard.data.orderedBoards(displayedBoards)
            if (_state.value.tab != dimension) return@launch
            _state.update {
                it.copy(
                    allBoardsForTab = allBoards,
                    boardsForTab = sortedBoards,
                    sourceFilter = effectiveSource,
                    loading = false,
                )
            }
            if (sortedBoards.isNotEmpty() && _state.value.selectedBoard.isEmpty()) {
                selectBoard(sortedBoards.first().slug)
            }
        }
    }

    private fun loadVendorOptions(boardSlug: String) {
        vendorJob?.cancel()
        vendorJob = viewModelScope.launch {
            val s = _state.value
            val options = runCatching {
                repository.vendorOptions(
                    boardSlug = boardSlug,
                    periodDimension = s.tab.takeIf { it in Periods.supported },
                    period = s.period,
                )
            }.getOrDefault(emptyList())
            if (_state.value.selectedBoard != boardSlug ||
                _state.value.tab != s.tab ||
                _state.value.period != s.period
            ) {
                return@launch
            }
            _state.update { it.copy(vendorOptions = options) }
        }
    }

    private fun repositorySourceCoverage(): List<SourceCoverage> =
        runCatching { sourceCoverage(repository.sources(), repository.boards()) }
            .getOrDefault(emptyList())

    private suspend fun fetchPage(
        boardSlug: String,
        reset: Boolean,
        requestVersion: Long,
    ): Boolean {
        if (requestVersion != this.requestVersion) return false
        val s = _state.value
        val key = pageRequestKey(boardSlug, s)
        loadKey = key
        val offset = if (reset) 0 else s.entries.size
        val response = repository.page(
            boardSlug = boardSlug,
            sort = s.sort,
            query = s.query,
            vendor = s.vendorFilter,
            license = s.licenseFilter,
            limit = com.ai.rankboard.data.PAGE_SIZE,
            offset = offset,
            periodDimension = s.tab.takeIf { it in Periods.supported },
            period = s.period,
            region = s.regionFilter,
        )
        if (!isCurrentRequest(requestVersion, key)) return false
        if (response != null) {
            val combined = if (reset) {
                response.entries
            } else {
                val existing = s.entries.map { it.slug }.toSet()
                s.entries + response.entries.filterNot { it.slug in existing }
            }
            _state.update {
                it.copy(
                    entries = combined,
                    total = response.total,
                    scoreMin = response.scoreMin,
                    scoreMax = response.scoreMax,
                    offline = false,
                )
            }
            if (reset) {
                runCatching { repository.saveEntries(boardSlug, response.entries) }
            } else {
                runCatching { repository.appendEntries(boardSlug, response.entries) }
            }
            return true
        } else {
            if (reset) {
                val cached = runCatching { repository.cachedEntries(boardSlug) }.getOrDefault(emptyList())
                    .filter { s.regionFilter.matches(it.vendor) }
                _state.update {
                    it.copy(
                        entries = cached.map { c -> c.toDto() },
                        total = cached.size,
                        scoreMin = null,
                        scoreMax = null,
                        offline = true,
                    )
                }
            } else {
                _state.update { it.copy(offline = true) }
            }
            return false
        }
    }

    /**
     * Load every page of the current board so the home leaderboard always
     * renders the full list instead of stopping at the first page. Bounded by
     * the reported total and guarded against no-progress loops.
     */
    private suspend fun fetchAllPages(
        boardSlug: String,
        requestVersion: Long,
    ): Boolean {
        if (!fetchPage(boardSlug, reset = true, requestVersion = requestVersion)) return false
        while (requestVersion == this.requestVersion &&
            _state.value.entries.size < _state.value.total
        ) {
            val before = _state.value.entries.size
            val loaded = fetchPage(boardSlug, reset = false, requestVersion = requestVersion)
            if (!loaded) {
                if (requestVersion == this.requestVersion) {
                    _state.update { it.copy(loadMoreError = "加载未完成，点击重试") }
                }
                return false
            }
            if (_state.value.entries.size <= before) {
                if (requestVersion == this.requestVersion &&
                    _state.value.entries.size < _state.value.total
                ) {
                    _state.update { it.copy(loadMoreError = "加载未完成，点击重试") }
                }
                break
            }
        }
        return true
    }

    private fun beginRequest(): Long {
        loadJob?.cancel()
        loadKey = null
        return ++requestVersion
    }

    private fun isCurrentRequest(version: Long, key: List<Any?>): Boolean =
        version == requestVersion &&
            loadKey == key &&
            pageRequestKey(_state.value.selectedBoard, _state.value) == key

    private fun pageRequestKey(boardSlug: String, state: HomeUiState): List<Any?> = listOf(
        boardSlug,
        state.query,
        state.regionFilter,
        state.sort,
        state.vendorFilter.sorted(),
        state.licenseFilter.sorted(),
        state.tab.takeIf { it in Periods.supported },
        state.period,
    )

    private fun com.ai.rankboard.data.CachedEntryEntity.toDto() = EntryDto(
        slug = modelSlug,
        displayName = displayName,
        vendor = vendor,
        paramsB = paramsB,
        license = license,
        contextWindow = contextWindow,
        releaseDate = releaseDate,
        sourceUrl = sourceUrl,
        rank = rank,
        score = score,
        weeklyChange = weeklyChange,
        priceIn = priceIn,
        priceOut = priceOut,
        currency = currency,
        fetchedAt = fetchedAt,
    )

    companion object {
        fun factory(app: RankboardApp, initialTab: String = "overall"): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(app.repository, initialTab) }
        }
    }
}

private val FALLBACK_BOARDS = mapOf(
    "overall" to listOf(BoardDto("overall", "综合能力", "overall")),
    "coding" to listOf(
        BoardDto("coding", "ModelSage 代码能力", "coding", sourceId = "modelsage"),
        BoardDto("livebench-coding", "LiveBench 代码", "coding", sourceId = "livebench"),
    ),
    "writing" to listOf(
        BoardDto("arena-text", "Arena 写作盲测", "writing"),
        BoardDto("livebench-writing", "LiveBench 语言", "writing", sourceId = "livebench"),
    ),
    "multimodal" to listOf(
        BoardDto("arena-vision", "Arena 视觉理解", "multimodal"),
        BoardDto("arena-image", "Arena 图像生成", "multimodal"),
        BoardDto("arena-video", "Arena 视频生成", "multimodal"),
    ),
    "math" to listOf(BoardDto("livebench-math", "LiveBench 数学", "math", sourceId = "livebench")),
    "reasoning" to listOf(BoardDto("livebench-reasoning", "LiveBench 推理", "reasoning", sourceId = "livebench")),
    "instruction" to listOf(BoardDto("livebench-instruction-following", "LiveBench 指令遵循", "instruction", sourceId = "livebench")),
    "analysis" to listOf(BoardDto("livebench-data-analysis", "LiveBench 数据分析", "analysis", sourceId = "livebench")),
)

private fun Set<String>.toggle(value: String): Set<String> =
    if (value in this) this - value else this + value
