package com.zenflix.core.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.TitleCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
    private val profileRepo: ProfileRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    private val _state = MutableStateFlow(BrowseUiState())
    val uiState: StateFlow<BrowseUiState> = _state.asStateFlow()
    private var fetchJob: Job? = null

    init {
        load(reset = true)
    }

    fun applyFilter(updateFn: (BrowseFilter) -> BrowseFilter) {
        val cur = _state.value.filter
        val rawNext = updateFn(cur)
        val next = when {
            rawNext.cat.equals("anime", ignoreCase = true) -> rawNext.copy(playableOnly = false)
            cur.cat.equals("anime", ignoreCase = true) && !rawNext.cat.equals("anime", ignoreCase = true) ->
                rawNext.copy(playableOnly = true)
            else -> rawNext
        }
        _state.update { it.copy(filter = next) }
        load(reset = true)
    }

    fun setPresetCategory(type: String = "", cat: String = "", genre: String = "", sort: String = "popular") {
        _state.update {
            it.copy(
                filter = BrowseFilter(
                    type = type,
                    cat = cat,
                    genre = genre,
                    sort = sort,
                    playableOnly = !cat.equals("anime", ignoreCase = true)
                )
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
            val allowAdultAnime = prefs.settings.first().allowAdultAnimeSources && !profile.isKids
            runCatching { catalogRepo.browse(_state.value.filter, offset = offset, size = 40) }
                .onSuccess { resp ->
                    val filtered = catalogRepo.filterForProfile(resp.items, profile, allowAdultAnime)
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

enum class SearchMediaType(val label: String) {
    ALL("All"),
    FILM("Films"),
    SERIES("Series"),
    ANIME("Anime")
}

enum class SearchYearRange(val label: String) {
    ANY("Any Year"),
    RECENT("2024+"),
    YEAR_2020S("2020s"),
    YEAR_2010S("2010s"),
    YEAR_2000S("2000s"),
    CLASSIC("Pre-2000");

    fun matches(year: Int): Boolean = when (this) {
        ANY -> true
        RECENT -> year >= 2024
        YEAR_2020S -> year in 2020..2029
        YEAR_2010S -> year in 2010..2019
        YEAR_2000S -> year in 2000..2009
        CLASSIC -> year in 1..1999
    }
}

enum class SearchSort(val label: String) {
    RELEVANCE("Relevance"),
    RATING("Top Rated"),
    NEWEST("Newest"),
    POPULAR("Most Popular"),
    TITLE_AZ("A–Z")
}

data class SearchFilter(
    val type: SearchMediaType = SearchMediaType.ALL,
    val genre: String = "",
    val minRating: Double? = null,
    val yearRange: SearchYearRange = SearchYearRange.ANY,
    val uhdOnly: Boolean = false,
    val playableOnly: Boolean = false,
    val sort: SearchSort = SearchSort.RELEVANCE
) {
    val activeCount: Int
        get() = listOfNotNull(
            type.takeIf { it != SearchMediaType.ALL },
            genre.takeIf { it.isNotBlank() },
            minRating,
            yearRange.takeIf { it != SearchYearRange.ANY },
            uhdOnly.takeIf { it },
            playableOnly.takeIf { it },
            sort.takeIf { it != SearchSort.RELEVANCE }
        ).size

    val isDefault: Boolean get() = activeCount == 0
}

val DEFAULT_SEARCH_GENRES: List<String> = listOf(
    "Action", "Adventure", "Animation", "Comedy", "Crime",
    "Documentary", "Drama", "Fantasy", "Horror", "Mystery",
    "Romance", "Sci-Fi", "Thriller"
)

fun resolveCardGenres(card: TitleCard, indexGenres: List<String> = emptyList()): List<String> {
    if (card.genres.isNotEmpty()) return card.genres
    if (indexGenres.isEmpty() || card.genreIndices.isEmpty()) return emptyList()
    return card.genreIndices.mapNotNull { idx -> indexGenres.getOrNull(idx) }
}

fun applySearchFilters(
    items: List<TitleCard>,
    filter: SearchFilter,
    indexGenres: List<String> = emptyList()
): List<TitleCard> {
    if (items.isEmpty()) return emptyList()

    val normalizedGenre = filter.genre.trim().lowercase()
    val filtered = items.filter { card ->
        val matchesType = when (filter.type) {
            SearchMediaType.ALL -> true
            SearchMediaType.FILM -> !card.isSeries && !card.isAnime
            SearchMediaType.SERIES -> card.isSeries && !card.isAnime
            SearchMediaType.ANIME -> card.isAnime
        }
        if (!matchesType) return@filter false

        if (normalizedGenre.isNotEmpty()) {
            val cardGenres = resolveCardGenres(card, indexGenres)
            val hasGenre = cardGenres.any { it.equals(normalizedGenre, ignoreCase = true) }
            if (!hasGenre) return@filter false
        }

        val minR = filter.minRating
        if (minR != null && (card.rating ?: 0.0) < minR) return@filter false

        if (!filter.yearRange.matches(card.year)) return@filter false
        if (filter.uhdOnly && !card.isUhd) return@filter false
        if (filter.playableOnly && !card.isAvailableToPlay) return@filter false

        true
    }

    return when (filter.sort) {
        SearchSort.RELEVANCE -> filtered
        SearchSort.RATING -> filtered.sortedWith(
            compareByDescending<TitleCard> { it.rating ?: -1.0 }.thenByDescending { it.votes }
        )
        SearchSort.NEWEST -> filtered.sortedWith(
            compareByDescending<TitleCard> { it.year }.thenByDescending { it.rating ?: -1.0 }
        )
        SearchSort.POPULAR -> filtered.sortedByDescending { it.votes }
        SearchSort.TITLE_AZ -> filtered.sortedBy { it.title.lowercase() }
    }
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter(),
    val instantResults: List<TitleCard> = emptyList(),
    val remoteResults: List<TitleCard> = emptyList(),
    val filteredInstantResults: List<TitleCard> = emptyList(),
    val filteredRemoteResults: List<TitleCard> = emptyList(),
    val availableGenres: List<String> = DEFAULT_SEARCH_GENRES,
    val total: Int = 0,
    val isSearching: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val error: String? = null
) {
    val displayedResults: List<TitleCard>
        get() = if (remoteResults.isNotEmpty()) filteredRemoteResults else filteredInstantResults

    val rawDisplayedCount: Int
        get() = if (remoteResults.isNotEmpty()) remoteResults.size else instantResults.size
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var indexGenres: List<String> = emptyList()

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentSearches: StateFlow<List<String>> = profileRepo.activeProfile
        .flatMapLatest { userDataRepo.observeRecentSearches(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            catalogRepo.warmLocalSearchIndex()
            indexGenres = catalogRepo.getIndexGenres()
            if (indexGenres.isNotEmpty()) {
                _state.update { cur ->
                    cur.copy(availableGenres = mergeGenres(indexGenres))
                }
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        val previousTrimmed = _state.value.query.trim()
        searchJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            _state.update {
                it.copy(
                    query = newQuery,
                    instantResults = emptyList(),
                    remoteResults = emptyList(),
                    filteredInstantResults = emptyList(),
                    filteredRemoteResults = emptyList(),
                    isSearching = false,
                    total = 0,
                    error = null
                )
            }
            return
        }
        val queryChanged = !trimmed.equals(previousTrimmed, ignoreCase = false)
        _state.update { cur ->
            if (queryChanged) {
                cur.copy(
                    query = newQuery,
                    instantResults = emptyList(),
                    remoteResults = emptyList(),
                    filteredInstantResults = emptyList(),
                    filteredRemoteResults = emptyList(),
                    total = 0,
                    isSearching = true,
                    error = null
                )
            } else {
                cur.copy(query = newQuery, error = null)
            }
        }
        if (!queryChanged && (_state.value.remoteResults.isNotEmpty() || _state.value.instantResults.isNotEmpty())) {
            return
        }
        searchJob = viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val allowAdultAnime = prefs.settings.first().allowAdultAnimeSources && !profile.isKids
            val localTask = async {
                val instant = runCatching { catalogRepo.searchInstantLocal(trimmed, profile, allowAdultAnime) }
                    .getOrDefault(emptyList())
                if (indexGenres.isEmpty()) {
                    indexGenres = runCatching { catalogRepo.getIndexGenres() }.getOrDefault(emptyList())
                }
                _state.update { cur ->
                    val filteredInstant = applySearchFilters(instant, cur.filter, indexGenres)
                    cur.copy(
                        instantResults = instant,
                        filteredInstantResults = filteredInstant,
                        availableGenres = mergeGenres(indexGenres, instant, cur.remoteResults)
                    )
                }
            }
            val remoteTask = async {
                delay(250L)
                runCatching { catalogRepo.searchRemote(trimmed, offset = 0, size = 80) }
                    .onSuccess { resp ->
                        val filteredForProfile = catalogRepo.filterForProfile(resp.items, profile, allowAdultAnime)
                        _state.update { cur ->
                            val filteredRemote = applySearchFilters(filteredForProfile, cur.filter, indexGenres)
                            cur.copy(
                                remoteResults = filteredForProfile,
                                filteredRemoteResults = filteredRemote,
                                availableGenres = mergeGenres(indexGenres, cur.instantResults, filteredForProfile),
                                total = resp.total,
                                isSearching = false
                            )
                        }
                    }
                    .onFailure { e ->
                        _state.update { it.copy(isSearching = false, error = e.message) }
                    }
            }
            remoteTask.await()
            localTask.await()
            _state.update { it.copy(isSearching = false) }
        }
    }

    fun updateFilter(transform: (SearchFilter) -> SearchFilter) {
        _state.update { cur ->
            val nextFilter = transform(cur.filter)
            cur.copy(
                filter = nextFilter,
                filteredInstantResults = applySearchFilters(cur.instantResults, nextFilter, indexGenres),
                filteredRemoteResults = applySearchFilters(cur.remoteResults, nextFilter, indexGenres)
            )
        }
    }

    fun resetFilters() {
        updateFilter { SearchFilter() }
    }

    private fun mergeGenres(
        idxGenres: List<String>,
        instant: List<TitleCard> = emptyList(),
        remote: List<TitleCard> = emptyList()
    ): List<String> {
        val seen = LinkedHashMap<String, String>()
        val all = DEFAULT_SEARCH_GENRES + idxGenres +
            (instant + remote).flatMap { resolveCardGenres(it, idxGenres) }
        all.forEach { g ->
            val trimmed = g.trim()
            if (trimmed.isNotEmpty()) {
                seen.putIfAbsent(trimmed.lowercase(), trimmed)
            }
        }
        return seen.values.toList()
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
