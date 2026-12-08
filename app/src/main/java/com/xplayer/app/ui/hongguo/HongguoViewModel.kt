package com.xplayer.app.ui.hongguo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplayer.app.AppContainer
import com.xplayer.app.data.hongguo.HongguoFormatters
import com.xplayer.app.data.hongguo.HongguoPreviewMeta
import dev.openhongguo.FilterRow
import dev.openhongguo.HotSearch
import dev.openhongguo.NewRelease
import dev.openhongguo.Person
import dev.openhongguo.RankBoard
import dev.openhongguo.RankContent
import dev.openhongguo.RankItem
import dev.openhongguo.SeriesSummary
import dev.openhongguo.Suggestion
import dev.openhongguo.Work
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class HongguoTab {
    DISCOVER,
    RANKING,
    FILTER,
    NEW_RELEASES,
}

data class PersonWorksState(
    val userId: String,
    val person: Person? = null,
    val works: List<Work> = emptyList(),
    val hasMore: Boolean = false,
    val cursor: String = "",
    val loading: Boolean = false,
    val error: String? = null,
)

class HongguoViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.hongguoRepository

    val previewMeta: StateFlow<Map<String, HongguoPreviewMeta>> = repo.previewMeta

    private val _activeTab = MutableStateFlow(HongguoTab.DISCOVER)
    val activeTab: StateFlow<HongguoTab> = _activeTab.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

    // ---- 发现频道 ----
    private val _selectedChannel = MutableStateFlow(HongguoFormatters.DISCOVER_CHANNELS.first())
    val selectedChannel: StateFlow<String> = _selectedChannel.asStateFlow()

    private val _discoverItems = MutableStateFlow<List<SeriesSummary>>(emptyList())
    val discoverItems: StateFlow<List<SeriesSummary>> = _discoverItems.asStateFlow()

    private val _discoverHasMore = MutableStateFlow(false)
    val discoverHasMore: StateFlow<Boolean> = _discoverHasMore.asStateFlow()

    private val _discoverLoading = MutableStateFlow(false)
    val discoverLoading: StateFlow<Boolean> = _discoverLoading.asStateFlow()

    private val _discoverError = MutableStateFlow<String?>(null)
    val discoverError: StateFlow<String?> = _discoverError.asStateFlow()

    private var discoverCursor: String = ""
    private var discoverJob: Job? = null

    // ---- 排行榜 ----
    private val _rankContents = MutableStateFlow<List<RankContent>>(emptyList())
    val rankContents: StateFlow<List<RankContent>> = _rankContents.asStateFlow()

    private val _selectedRankContentId = MutableStateFlow("")
    val selectedRankContentId: StateFlow<String> = _selectedRankContentId.asStateFlow()

    private val _rankBoards = MutableStateFlow<List<RankBoard>>(emptyList())
    val rankBoards: StateFlow<List<RankBoard>> = _rankBoards.asStateFlow()

    private val _selectedRankBoardId = MutableStateFlow("")
    val selectedRankBoardId: StateFlow<String> = _selectedRankBoardId.asStateFlow()

    private val _rankItems = MutableStateFlow<List<RankItem>>(emptyList())
    val rankItems: StateFlow<List<RankItem>> = _rankItems.asStateFlow()

    private val _rankHasMore = MutableStateFlow(false)
    val rankHasMore: StateFlow<Boolean> = _rankHasMore.asStateFlow()

    private val _rankLoading = MutableStateFlow(false)
    val rankLoading: StateFlow<Boolean> = _rankLoading.asStateFlow()

    private val _rankError = MutableStateFlow<String?>(null)
    val rankError: StateFlow<String?> = _rankError.asStateFlow()

    private var rankCursor: String = ""
    private var rankLoadedOnce = false
    private var rankJob: Job? = null

    // ---- 分类筛选 ----
    private val _filterRows = MutableStateFlow<List<FilterRow>>(emptyList())
    val filterRows: StateFlow<List<FilterRow>> = _filterRows.asStateFlow()

    private val _filterSelections = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val filterSelections: StateFlow<Map<String, List<String>>> = _filterSelections.asStateFlow()

    private val _filterItems = MutableStateFlow<List<SeriesSummary>>(emptyList())
    val filterItems: StateFlow<List<SeriesSummary>> = _filterItems.asStateFlow()

    private val _filterHasMore = MutableStateFlow(false)
    val filterHasMore: StateFlow<Boolean> = _filterHasMore.asStateFlow()

    private val _filterLoading = MutableStateFlow(false)
    val filterLoading: StateFlow<Boolean> = _filterLoading.asStateFlow()

    private val _filterError = MutableStateFlow<String?>(null)
    val filterError: StateFlow<String?> = _filterError.asStateFlow()

    private var filterCursor: String = ""
    private var filterLoadedOnce = false
    private var filterJob: Job? = null

    // ---- 上新日历 ----
    private val _releaseDates = MutableStateFlow<List<String>>(emptyList())
    val releaseDates: StateFlow<List<String>> = _releaseDates.asStateFlow()

    private val _selectedReleaseDate = MutableStateFlow("")
    val selectedReleaseDate: StateFlow<String> = _selectedReleaseDate.asStateFlow()

    private val _releaseItems = MutableStateFlow<List<NewRelease>>(emptyList())
    val releaseItems: StateFlow<List<NewRelease>> = _releaseItems.asStateFlow()

    private val _releaseHasMore = MutableStateFlow(false)
    val releaseHasMore: StateFlow<Boolean> = _releaseHasMore.asStateFlow()

    private val _releaseLoading = MutableStateFlow(false)
    val releaseLoading: StateFlow<Boolean> = _releaseLoading.asStateFlow()

    private val _releaseError = MutableStateFlow<String?>(null)
    val releaseError: StateFlow<String?> = _releaseError.asStateFlow()

    private var releaseCursor: String = ""
    private var releasesLoadedOnce = false
    private var releaseJob: Job? = null

    // ---- 搜索与热搜 ----
    private val _searchActive = MutableStateFlow(false)
    val searchActive: StateFlow<Boolean> = _searchActive.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchTab = MutableStateFlow(HongguoFormatters.SEARCH_TABS.first())
    val searchTab: StateFlow<String> = _searchTab.asStateFlow()

    private val _searchFilters = MutableStateFlow<Set<String>>(emptySet())
    val searchFilters: StateFlow<Set<String>> = _searchFilters.asStateFlow()

    private val _hotSearch = MutableStateFlow<HotSearch?>(null)
    val hotSearch: StateFlow<HotSearch?> = _hotSearch.asStateFlow()

    private val _searchCues = MutableStateFlow<List<String>>(emptyList())
    val searchCues: StateFlow<List<String>> = _searchCues.asStateFlow()

    private val _hotSearchLoading = MutableStateFlow(false)
    val hotSearchLoading: StateFlow<Boolean> = _hotSearchLoading.asStateFlow()

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())
    val suggestions: StateFlow<List<Suggestion>> = _suggestions.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SeriesSummary>>(emptyList())
    val searchResults: StateFlow<List<SeriesSummary>> = _searchResults.asStateFlow()

    private val _searchHasMore = MutableStateFlow(false)
    val searchHasMore: StateFlow<Boolean> = _searchHasMore.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _searchSubmitted = MutableStateFlow(false)
    val searchSubmitted: StateFlow<Boolean> = _searchSubmitted.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private var searchCursor: String = ""
    private var suggestJob: Job? = null
    private var searchJob: Job? = null

    // ---- 演员/创作者作品 ----
    private val _personState = MutableStateFlow<PersonWorksState?>(null)
    val personState: StateFlow<PersonWorksState?> = _personState.asStateFlow()

    private var personJob: Job? = null

    init {
        loadDiscover(reset = true)
    }

    fun selectTab(tab: HongguoTab) {
        _activeTab.value = tab
        when (tab) {
            HongguoTab.DISCOVER -> if (_discoverItems.value.isEmpty() && !_discoverLoading.value) loadDiscover(reset = true)
            HongguoTab.RANKING -> if (!rankLoadedOnce && !_rankLoading.value) loadRank(reset = true)
            HongguoTab.FILTER -> if (!filterLoadedOnce && !_filterLoading.value) loadFilterInit()
            HongguoTab.NEW_RELEASES -> if (!releasesLoadedOnce && !_releaseLoading.value) loadNewReleases(reset = true)
        }
    }

    fun refreshCurrentTab() {
        if (_searchActive.value && _searchSubmitted.value && _searchQuery.value.isNotBlank()) {
            executeSearch(reset = true)
            return
        }
        when (_activeTab.value) {
            HongguoTab.DISCOVER -> loadDiscover(reset = true)
            HongguoTab.RANKING -> loadRank(reset = true)
            HongguoTab.FILTER -> if (_filterRows.value.isEmpty()) loadFilterInit() else executeFilter(reset = true)
            HongguoTab.NEW_RELEASES -> loadNewReleases(reset = true)
        }
    }

    // ---- 发现 ----
    fun selectChannel(channel: String) {
        if (_selectedChannel.value == channel && _discoverItems.value.isNotEmpty()) return
        _selectedChannel.value = channel
        _discoverItems.value = emptyList()
        loadDiscover(reset = true)
    }

    fun loadMoreDiscover() {
        if (_discoverLoading.value || !_discoverHasMore.value) return
        loadDiscover(reset = false)
    }

    private fun loadDiscover(reset: Boolean) {
        discoverJob?.cancel()
        discoverJob = viewModelScope.launch {
            _discoverLoading.value = true
            if (reset) {
                discoverCursor = ""
                _discoverError.value = null
            }
            val result = repo.discover(
                channel = _selectedChannel.value,
                cursor = if (reset) null else discoverCursor,
            )
            result.onSuccess { page ->
                val incoming = page.items.filter { it.id.isNotBlank() && it.title.isNotBlank() }
                _discoverItems.value = if (reset) {
                    incoming
                } else {
                    (_discoverItems.value + incoming).distinctBy { it.id }
                }
                discoverCursor = page.cursor
                _discoverHasMore.value = page.hasMore && page.cursor.isNotBlank()
                _discoverError.value = null
                if (incoming.isNotEmpty()) {
                    launch { repo.prefetchPreviewMeta(incoming.map { it.id }) }
                }
            }.onFailure { err ->
                _discoverError.value = err.message ?: err.javaClass.simpleName
            }
            _discoverLoading.value = false
        }
    }

    // ---- 排行 ----
    fun selectRankContent(contentId: String) {
        if (_selectedRankContentId.value == contentId) return
        _selectedRankContentId.value = contentId
        val content = _rankContents.value.firstOrNull { it.id == contentId }
        val boards = content?.boards.orEmpty()
        _rankBoards.value = boards
        val defaultBoard = boards.firstOrNull { it.selected }?.id ?: boards.firstOrNull()?.id.orEmpty()
        _selectedRankBoardId.value = defaultBoard
        _rankItems.value = emptyList()
        loadRank(reset = true)
    }

    fun selectRankBoard(boardId: String) {
        if (_selectedRankBoardId.value == boardId) return
        _selectedRankBoardId.value = boardId
        _rankItems.value = emptyList()
        loadRank(reset = true)
    }

    fun loadMoreRank() {
        if (_rankLoading.value || !_rankHasMore.value) return
        loadRank(reset = false)
    }

    private fun loadRank(reset: Boolean) {
        rankJob?.cancel()
        rankJob = viewModelScope.launch {
            _rankLoading.value = true
            if (reset) {
                rankCursor = ""
                _rankError.value = null
            }
            val result = repo.shortRank(
                content = _selectedRankContentId.value.takeIf { it.isNotBlank() },
                board = _selectedRankBoardId.value.takeIf { it.isNotBlank() },
                cursor = if (reset) null else rankCursor,
            )
            result.onSuccess { ranking ->
                rankLoadedOnce = true
                if (ranking.contents.isNotEmpty()) {
                    _rankContents.value = ranking.contents
                    val activeContentId = ranking.content.ifBlank {
                        ranking.contents.firstOrNull { it.selected }?.id ?: ranking.contents.first().id
                    }
                    _selectedRankContentId.value = activeContentId
                    val boards = ranking.contents.firstOrNull { it.id == activeContentId }?.boards.orEmpty()
                    _rankBoards.value = boards
                    val activeBoardId = ranking.board.ifBlank {
                        boards.firstOrNull { it.selected }?.id ?: boards.firstOrNull()?.id.orEmpty()
                    }
                    _selectedRankBoardId.value = activeBoardId
                }
                _rankItems.value = if (reset) {
                    ranking.items
                } else {
                    _rankItems.value + ranking.items
                }
                rankCursor = ranking.cursor
                _rankHasMore.value = ranking.hasMore && ranking.cursor.isNotBlank()
                _rankError.value = null
            }.onFailure { err ->
                _rankError.value = err.message ?: err.javaClass.simpleName
            }
            _rankLoading.value = false
        }
    }

    // ---- 分类筛选 ----
    private fun loadFilterInit() {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            _filterLoading.value = true
            _filterError.value = null
            repo.filterPanel().onSuccess { rows ->
                _filterRows.value = rows
            }
            executeFilterSync(reset = true)
        }
    }

    fun toggleFilterOption(rowKey: String, value: String) {
        val current = _filterSelections.value.toMutableMap()
        val list = current[rowKey].orEmpty()
        if (value in list) {
            val next = list - value
            if (next.isEmpty()) current.remove(rowKey) else current[rowKey] = next
        } else {
            current[rowKey] = listOf(value)
        }
        _filterSelections.value = current
        _filterItems.value = emptyList()
        executeFilter(reset = true)
    }

    fun clearFilters() {
        if (_filterSelections.value.isEmpty()) return
        _filterSelections.value = emptyMap()
        _filterItems.value = emptyList()
        executeFilter(reset = true)
    }

    fun loadMoreFilter() {
        if (_filterLoading.value || !_filterHasMore.value) return
        executeFilter(reset = false)
    }

    private fun executeFilter(reset: Boolean) {
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            _filterLoading.value = true
            executeFilterSync(reset = reset)
        }
    }

    private suspend fun executeFilterSync(reset: Boolean) {
        if (reset) {
            filterCursor = ""
            _filterError.value = null
        }
        val result = repo.shortFilter(
            selections = _filterSelections.value,
            cursor = if (reset) null else filterCursor,
        )
        result.onSuccess { page ->
            filterLoadedOnce = true
            val incoming = page.items.filter { it.id.isNotBlank() && it.title.isNotBlank() }
            _filterItems.value = if (reset) {
                incoming
            } else {
                (_filterItems.value + incoming).distinctBy { it.id }
            }
            filterCursor = page.cursor
            _filterHasMore.value = page.hasMore && page.cursor.isNotBlank()
            _filterError.value = null
            if (incoming.isNotEmpty()) {
                viewModelScope.launch { repo.prefetchPreviewMeta(incoming.map { it.id }) }
            }
        }.onFailure { err ->
            _filterError.value = err.message ?: err.javaClass.simpleName
        }
        _filterLoading.value = false
    }

    // ---- 上新日历 ----
    fun selectReleaseDate(date: String) {
        if (_selectedReleaseDate.value == date && _releaseItems.value.isNotEmpty()) return
        _selectedReleaseDate.value = date
        _releaseItems.value = emptyList()
        loadNewReleases(reset = true)
    }

    fun loadMoreReleases() {
        if (_releaseLoading.value || !_releaseHasMore.value) return
        loadNewReleases(reset = false)
    }

    private fun loadNewReleases(reset: Boolean) {
        releaseJob?.cancel()
        releaseJob = viewModelScope.launch {
            _releaseLoading.value = true
            if (reset) {
                releaseCursor = ""
                _releaseError.value = null
            }
            val result = repo.newReleases(
                date = _selectedReleaseDate.value.takeIf { it.isNotBlank() },
                cursor = if (reset) null else releaseCursor,
            )
            result.onSuccess { page ->
                releasesLoadedOnce = true
                if (page.dates.isNotEmpty()) {
                    _releaseDates.value = page.dates
                }
                if (page.date.isNotBlank()) {
                    _selectedReleaseDate.value = page.date
                }
                val incoming = page.items.filter { it.seriesId.isNotBlank() && it.title.isNotBlank() }
                _releaseItems.value = if (reset) {
                    incoming
                } else {
                    (_releaseItems.value + incoming).distinctBy { it.seriesId }
                }
                releaseCursor = page.cursor
                _releaseHasMore.value = page.hasMore && page.cursor.isNotBlank()
                _releaseError.value = null
            }.onFailure { err ->
                _releaseError.value = err.message ?: err.javaClass.simpleName
            }
            _releaseLoading.value = false
        }
    }

    // ---- 搜索 ----
    fun openSearch() {
        _searchActive.value = true
        val needHot = _hotSearch.value == null
        val needCues = _searchCues.value.isEmpty()
        if (needHot || needCues) {
            viewModelScope.launch {
                _hotSearchLoading.value = true
                val hotJob = if (needHot) {
                    launch { repo.hotSearch().onSuccess { _hotSearch.value = it } }
                } else {
                    null
                }
                val cuesJob = if (needCues) {
                    launch { repo.searchCues().onSuccess { _searchCues.value = it } }
                } else {
                    null
                }
                hotJob?.join()
                cuesJob?.join()
                _hotSearchLoading.value = false
            }
        }
    }

    fun closeSearch() {
        _searchActive.value = false
        clearSearch()
    }

    fun onSearchQueryChange(newQuery: String) {
        _searchQuery.value = newQuery
        if (newQuery.isBlank()) {
            _suggestions.value = emptyList()
            _searchSubmitted.value = false
            _searchResults.value = emptyList()
            _searchError.value = null
            return
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            delay(250L)
            repo.suggest(newQuery).onSuccess { list ->
                if (_searchQuery.value == newQuery) {
                    _suggestions.value = list
                }
            }
        }
    }

    fun submitSearch(queryOverride: String? = null) {
        val q = (queryOverride ?: _searchQuery.value).trim()
        if (q.isEmpty()) return
        _searchQuery.value = q
        _suggestions.value = emptyList()
        _searchSubmitted.value = true
        _searchResults.value = emptyList()
        executeSearch(reset = true)
    }

    fun selectSearchTab(tab: String) {
        if (_searchTab.value == tab) return
        _searchTab.value = tab
        if (_searchSubmitted.value && _searchQuery.value.isNotBlank()) {
            _searchResults.value = emptyList()
            executeSearch(reset = true)
        }
    }

    fun toggleSearchFilter(code: String) {
        val cur = _searchFilters.value
        _searchFilters.value = if (code in cur) cur - code else cur + code
        if (_searchSubmitted.value && _searchQuery.value.isNotBlank()) {
            _searchResults.value = emptyList()
            executeSearch(reset = true)
        }
    }

    fun loadMoreSearch() {
        if (_searchLoading.value || !_searchHasMore.value) return
        executeSearch(reset = false)
    }

    fun clearSearch() {
        suggestJob?.cancel()
        searchJob?.cancel()
        _searchQuery.value = ""
        _suggestions.value = emptyList()
        _searchSubmitted.value = false
        _searchResults.value = emptyList()
        _searchHasMore.value = false
        _searchError.value = null
        searchCursor = ""
    }

    private fun executeSearch(reset: Boolean) {
        val q = _searchQuery.value.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchLoading.value = true
            if (reset) {
                searchCursor = ""
                _searchError.value = null
            }
            val result = repo.search(
                query = q,
                tab = _searchTab.value,
                filters = _searchFilters.value.toList().takeIf { it.isNotEmpty() },
                cursor = if (reset) null else searchCursor,
            )
            result.onSuccess { page ->
                val incoming = page.items.filter { it.id.isNotBlank() && it.title.isNotBlank() }
                _searchResults.value = if (reset) {
                    incoming
                } else {
                    (_searchResults.value + incoming).distinctBy { it.id }
                }
                searchCursor = page.cursor
                _searchHasMore.value = page.hasMore && page.cursor.isNotBlank()
                _searchError.value = null
                if (incoming.isNotEmpty()) {
                    launch { repo.prefetchPreviewMeta(incoming.map { it.id }) }
                }
            }.onFailure { err ->
                _searchError.value = err.message ?: err.javaClass.simpleName
            }
            _searchLoading.value = false
        }
    }

    // ---- 演员/主创作品 ----
    fun openPerson(userId: String) {
        if (userId.isBlank()) return
        personJob?.cancel()
        _personState.value = PersonWorksState(userId = userId, loading = true)
        personJob = viewModelScope.launch {
            repo.loadPerson(userId).onSuccess { (person, workPage) ->
                _personState.value = PersonWorksState(
                    userId = userId,
                    person = person,
                    works = workPage.items,
                    hasMore = workPage.hasMore && workPage.cursor.isNotBlank(),
                    cursor = workPage.cursor,
                    loading = false,
                )
            }.onFailure { err ->
                _personState.value = PersonWorksState(
                    userId = userId,
                    loading = false,
                    error = err.message ?: err.javaClass.simpleName,
                )
            }
        }
    }

    fun loadMorePersonWorks() {
        val state = _personState.value ?: return
        if (state.loading || !state.hasMore || state.cursor.isBlank()) return
        personJob?.cancel()
        _personState.value = state.copy(loading = true)
        personJob = viewModelScope.launch {
            repo.loadPerson(state.userId, state.cursor).onSuccess { (person, workPage) ->
                _personState.value = state.copy(
                    person = state.person ?: person,
                    works = (state.works + workPage.items).distinctBy { it.seriesId },
                    hasMore = workPage.hasMore && workPage.cursor.isNotBlank(),
                    cursor = workPage.cursor,
                    loading = false,
                )
            }.onFailure { err ->
                _personState.value = state.copy(
                    loading = false,
                    error = err.message ?: err.javaClass.simpleName,
                )
            }
        }
    }

    fun dismissPerson() {
        personJob?.cancel()
        _personState.value = null
    }

    fun resetAnonymousDevice(successMessage: String, failPrefix: String) {
        viewModelScope.launch {
            repo.resetAnonymousDevice()
                .onSuccess {
                    _toastMessage.emit(successMessage)
                    refreshCurrentTab()
                }
                .onFailure { err ->
                    _toastMessage.emit("$failPrefix: ${err.message ?: err.javaClass.simpleName}")
                }
        }
    }
}
