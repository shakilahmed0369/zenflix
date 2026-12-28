package com.zenflix.core.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.TitleCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BrowseUiState(
    val filter: BrowseFilter = BrowseFilter(),
    val items: List<TitleCard> = emptyList(),
    val total: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val surpriseTitleId: String? = null
)

@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BrowseUiState())
    val uiState: StateFlow<BrowseUiState> = _state.asStateFlow()
    private var fetchJob: Job? = null

    init {
        load(reset = true)
    }

    fun applyFilter(updateFn: (BrowseFilter) -> BrowseFilter) {
        val next = updateFn(_state.value.filter)
        _state.update { it.copy(filter = next) }
        load(reset = true)
    }

    fun setPresetCategory(type: String = "", cat: String = "", genre: String = "", sort: String = "popular") {
        _state.update {
            it.copy(
                filter = BrowseFilter(type = type, cat = cat, genre = genre, sort = sort)
            )
        }
        load(reset = true)
    }

    fun resetFilters() {
        _state.update { it.copy(filter = BrowseFilter()) }
        load(reset = true)
    }

    fun loadMore() {
        val cur = _state.value
        if (cur.isLoading || cur.isLoadingMore || cur.items.size >= cur.total) return
        load(reset = false)
    }

    fun pickSurprise() {
        val current = _state.value.items
        if (current.isNotEmpty()) {
            val pick = current.random()
            _state.update { it.copy(surpriseTitleId = pick.id) }
        }
    }

    fun clearSurprise() {
        _state.update { it.copy(surpriseTitleId = null) }
    }

    private fun load(reset: Boolean) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val offset = if (reset) 0 else _state.value.items.size
            _state.update {
                if (reset) it.copy(isLoading = true, error = null)
                else it.copy(isLoadingMore = true, error = null)
            }
            val profile = profileRepo.getActiveProfileSnapshot()
            runCatching { catalogRepo.browse(_state.value.filter, offset = offset, size = 40) }
                .onSuccess { resp ->
                    val filtered = catalogRepo.filterForProfile(resp.items, profile)
                    _state.update { cur ->
                        val merged = if (reset) filtered else (cur.items + filtered).distinctBy { it.id }
                        cur.copy(
                            items = merged,
                            total = resp.total,
                            isLoading = false,
                            isLoadingMore = false
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            error = e.message ?: "Could not load catalog"
                        )
                    }
                }
        }
    }
}

data class SearchUiState(
    val query: String = "",
    val instantResults: List<TitleCard> = emptyList(),
    val remoteResults: List<TitleCard> = emptyList(),
    val total: Int = 0,
    val isSearching: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _state.asStateFlow()
    private var searchJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentSearches: StateFlow<List<String>> = profileRepo.activeProfile
        .flatMapLatest { userDataRepo.observeRecentSearches(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { catalogRepo.warmLocalSearchIndex() }
    }

    fun onQueryChange(newQuery: String) {
        _state.update { it.copy(query = newQuery, error = null) }
        searchJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            _state.update { it.copy(instantResults = emptyList(), remoteResults = emptyList(), isSearching = false, total = 0) }
            return
        }
        searchJob = viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val instant = catalogRepo.searchInstantLocal(trimmed, profile)
            _state.update { it.copy(instantResults = instant, isSearching = true) }

            delay(250L)
            runCatching { catalogRepo.searchRemote(trimmed, offset = 0, size = 40) }
                .onSuccess { resp ->
                    val filtered = catalogRepo.filterForProfile(resp.items, profile)
                    _state.update {
                        it.copy(
                            remoteResults = filtered,
                            total = resp.total,
                            isSearching = false
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(isSearching = false, error = e.message) }
                }
        }
    }

    fun commitSearch(query: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.addSearchQuery(profile.id, query)
        }
    }

    fun removeRecent(query: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.removeSearchQuery(profile.id, query)
        }
    }
}
