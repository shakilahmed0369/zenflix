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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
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

enum class SearchMediaType(
    val label: String,
    val apiType: String = "",
    val apiCat: String = "",
    val isAnimeFamily: Boolean = false
) {
    ALL("All"),
    FILM("Movies", apiType = "movie"),
    SERIES("Series", apiType = "tv"),
    LIMITED("Limited", apiType = "mini"),
    ANIME("Anime", apiCat = "anime", isAnimeFamily = true),
    ANIME_SERIES("Anime Series", apiType = "tv", apiCat = "anime", isAnimeFamily = true),
    ANIME_FILM("Anime Movies", apiType = "movie", apiCat = "anime", isAnimeFamily = true),
    KDRAMA("K-Drama", apiCat = "kdrama"),
    ASIAN_DRAMA("Asian Drama", apiCat = "asian"),
    CARTOONS("Cartoons", apiCat = "cartoons"),
    SHORT("Shorts", apiType = "short");

    val isSeriesLike: Boolean
        get() = this == SERIES || this == LIMITED || this == ANIME || this == ANIME_SERIES ||
            this == KDRAMA || this == ASIAN_DRAMA || this == CARTOONS

    val requiresServerCategory: Boolean
        get() = this == LIMITED || this == KDRAMA || this == ASIAN_DRAMA ||
            this == CARTOONS || this == SHORT
}

enum class SearchYearRange(val label: String, val apiValue: String = "") {
    ANY("Any Year"),
    RECENT("2024+"),
    YEAR_2020S("2020s"),
    YEAR_2010S("2010s", "2010s"),
    YEAR_2000S("2000s", "2000s"),
    YEAR_1990S("1990s", "1990s"),
    CLASSIC("Pre-2000", "old");

    fun matches(year: Int): Boolean = when (this) {
        ANY -> true
        RECENT -> year >= 2024
        YEAR_2020S -> year in 2020..2029
        YEAR_2010S -> year in 2010..2019
        YEAR_2000S -> year in 2000..2009
        YEAR_1990S -> year in 1990..1999
        CLASSIC -> year in 1..1999
    }
}

enum class SearchRuntimeRange(val label: String, val apiValue: String) {
    ANY("Any Length", ""),
    SHORT("< 30m", "s"),
    MEDIUM("30–60m", "m"),
    UNDER_90("< 90m", "u90"),
    FEATURE("1–2 hrs", "l"),
    EPIC("2–3 hrs", "xl"),
    MARATHON("3+ hrs", "xxl");

    fun matches(minutes: Int): Boolean = when (this) {
        ANY -> true
        SHORT -> minutes in 1..29
        MEDIUM -> minutes in 30..59
        UNDER_90 -> minutes in 1..89
        FEATURE -> minutes in 60..119
        EPIC -> minutes in 120..179
        MARATHON -> minutes >= 180
    }
}

enum class SearchSeriesStatus(val label: String, val apiValue: String) {
    ANY("Any Status", ""),
    AIRING("Airing", "airing"),
    ENDED("Ended", "ended");

    fun matches(status: Int?): Boolean = when (this) {
        ANY -> true
        AIRING -> status == null || status == 1
        ENDED -> status == null || status == 2
    }
}

enum class SearchSort(val label: String, val apiValue: String) {
    RELEVANCE("Relevance", "popular"),
    POPULAR("Most Popular", "popular"),
    RATING("Top Rated", "rating"),
    MOST_VOTED("Most Voted", "votes"),
    NEWEST("Newest", "new"),
    OLDEST("Oldest First", "old"),
    LONGEST("Longest", "long"),
    TITLE_AZ("A–Z", "az")
}

data class SearchFilterOption(
    val apiValue: String,
    val label: String
)

data class SearchDiscoveryPreset(
    val title: String,
    val subtitle: String,
    val filter: SearchFilter
)

val SEARCH_EXACT_YEARS: List<Int> = listOf(2026, 2025, 2024, 2023, 2022, 2021, 2020)

val DEFAULT_SEARCH_GENRES: List<String> = listOf(
    "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
    "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
    "Mystery", "Romance", "Sci-Fi", "Thriller", "Ecchi", "Harem",
    "Supernatural", "Psychological", "Music", "Musical", "Sport",
    "War", "Western", "Film Noir", "Reality TV", "Game Show",
    "Talk Show", "News", "Short"
)

val ANIME_SEARCH_GENRES: List<String> = listOf(
    "Action", "Adventure", "Fantasy", "Supernatural", "Comedy", "Drama",
    "Romance", "Sci-Fi", "Slice of Life", "Mystery", "Psychological",
    "Ecchi", "Harem", "Isekai", "Mecha", "Sports", "Horror",
    "Shounen", "Seinen", "Shoujo", "Josei", "Mahou Shoujo",
    "Martial Arts", "School", "Demons", "Vampire", "Historical",
    "Military", "Magic", "Samurai", "Parody", "Music", "Thriller"
)

val ADULT_SEARCH_GENRES: List<String> = listOf("Hentai", "Adult")

val SEARCH_COUNTRY_OPTIONS: List<SearchFilterOption> = listOf(
    SearchFilterOption("united-states", "USA"),
    SearchFilterOption("japan", "Japan"),
    SearchFilterOption("south-korea", "South Korea"),
    SearchFilterOption("united-kingdom", "UK"),
    SearchFilterOption("india", "India"),
    SearchFilterOption("france", "France"),
    SearchFilterOption("germany", "Germany"),
    SearchFilterOption("spain", "Spain"),
    SearchFilterOption("china", "China"),
    SearchFilterOption("hong-kong", "Hong Kong"),
    SearchFilterOption("italy", "Italy"),
    SearchFilterOption("canada", "Canada")
)

val SEARCH_LANGUAGE_OPTIONS: List<SearchFilterOption> = listOf(
    SearchFilterOption("en", "English"),
    SearchFilterOption("ja", "Japanese"),
    SearchFilterOption("ko", "Korean"),
    SearchFilterOption("es", "Spanish"),
    SearchFilterOption("hi", "Hindi"),
    SearchFilterOption("fr", "French"),
    SearchFilterOption("de", "German"),
    SearchFilterOption("zh", "Mandarin"),
    SearchFilterOption("it", "Italian"),
    SearchFilterOption("pt", "Portuguese"),
    SearchFilterOption("ta", "Tamil"),
    SearchFilterOption("te", "Telugu")
)

val SEARCH_SERVICE_OPTIONS: List<SearchFilterOption> = listOf(
    SearchFilterOption("netflix", "Netflix"),
    SearchFilterOption("prime", "Prime Video"),
    SearchFilterOption("disney", "Disney+"),
    SearchFilterOption("hbo", "HBO Max"),
    SearchFilterOption("hulu", "Hulu"),
    SearchFilterOption("apple", "Apple TV+"),
    SearchFilterOption("crunchyroll", "Crunchyroll"),
    SearchFilterOption("paramount", "Paramount+"),
    SearchFilterOption("peacock", "Peacock"),
    SearchFilterOption("mubi", "MUBI")
)

val SEARCH_DISCOVERY_PRESETS: List<SearchDiscoveryPreset> = listOf(
    SearchDiscoveryPreset(
        title = "Action & Fantasy Anime",
        subtitle = "Anime · Action + Fantasy",
        filter = SearchFilter(
            type = SearchMediaType.ANIME,
            genres = listOf("Action", "Fantasy"),
            sort = SearchSort.POPULAR
        )
    ),
    SearchDiscoveryPreset(
        title = "Mind-Bending Sci-Fi Films",
        subtitle = "Movies · Sci-Fi + Thriller · 7+",
        filter = SearchFilter(
            type = SearchMediaType.FILM,
            genres = listOf("Sci-Fi", "Thriller"),
            minRating = 7.0,
            sort = SearchSort.RATING
        )
    ),
    SearchDiscoveryPreset(
        title = "Trending K-Dramas",
        subtitle = "K-Drama · Top Rated",
        filter = SearchFilter(
            type = SearchMediaType.KDRAMA,
            minRating = 7.0,
            sort = SearchSort.POPULAR
        )
    ),
    SearchDiscoveryPreset(
        title = "Dark Psychological Anime",
        subtitle = "Anime Series · Mystery + Psychological",
        filter = SearchFilter(
            type = SearchMediaType.ANIME_SERIES,
            genres = listOf("Mystery", "Psychological"),
            sort = SearchSort.RATING
        )
    ),
    SearchDiscoveryPreset(
        title = "Airing Anime Right Now",
        subtitle = "Anime Series · Airing",
        filter = SearchFilter(
            type = SearchMediaType.ANIME_SERIES,
            status = SearchSeriesStatus.AIRING,
            sort = SearchSort.POPULAR
        )
    ),
    SearchDiscoveryPreset(
        title = "Quick Movies (< 90m)",
        subtitle = "Movies · Under 90 min · 7+",
        filter = SearchFilter(
            type = SearchMediaType.FILM,
            runtimeRange = SearchRuntimeRange.UNDER_90,
            minRating = 7.0,
            sort = SearchSort.POPULAR
        )
    ),
    SearchDiscoveryPreset(
        title = "Anime Movies Night",
        subtitle = "Anime Movies · Top Rated",
        filter = SearchFilter(
            type = SearchMediaType.ANIME_FILM,
            minRating = 7.5,
            sort = SearchSort.RATING
        )
    ),
    SearchDiscoveryPreset(
        title = "Binge-Worthy Netflix Series",
        subtitle = "Series · Netflix · 8+",
        filter = SearchFilter(
            type = SearchMediaType.SERIES,
            service = "netflix",
            minRating = 8.0,
            sort = SearchSort.RATING
        )
    )
)

data class SearchFilter(
    val type: SearchMediaType = SearchMediaType.ALL,
    val genres: List<String> = emptyList(),
    val minRating: Double? = null,
    val yearRange: SearchYearRange = SearchYearRange.ANY,
    val exactYear: Int? = null,
    val runtimeRange: SearchRuntimeRange = SearchRuntimeRange.ANY,
    val status: SearchSeriesStatus = SearchSeriesStatus.ANY,
    val country: String = "",
    val language: String = "",
    val service: String = "",
    val uhdOnly: Boolean = false,
    val playableOnly: Boolean = false,
    val sort: SearchSort = SearchSort.RELEVANCE
) {
    val activeCount: Int
        get() = genres.size + listOfNotNull(
            type.takeIf { it != SearchMediaType.ALL },
            minRating,
            exactYear ?: yearRange.takeIf { it != SearchYearRange.ANY },
            runtimeRange.takeIf { it != SearchRuntimeRange.ANY },
            status.takeIf { it != SearchSeriesStatus.ANY },
            country.takeIf { it.isNotBlank() },
            language.takeIf { it.isNotBlank() },
            service.takeIf { it.isNotBlank() },
            uhdOnly.takeIf { it },
            playableOnly.takeIf { it },
            sort.takeIf { it != SearchSort.RELEVANCE }
        ).size

    val isDefault: Boolean get() = activeCount == 0

    val hasServerOnlyFilters: Boolean
        get() = type.requiresServerCategory ||
            country.isNotBlank() ||
            language.isNotBlank() ||
            service.isNotBlank() ||
            status != SearchSeriesStatus.ANY

    fun hasGenre(genre: String): Boolean =
        genres.any { genreEquals(it, genre) }

    fun toggleGenre(genre: String): SearchFilter {
        val trimmed = genre.trim()
        if (trimmed.isEmpty()) return this
        val next = if (hasGenre(trimmed)) {
            genres.filterNot { genreEquals(it, trimmed) }
        } else {
            genres + trimmed
        }
        return copy(genres = next)
    }

    fun toBrowseFilter(forQuery: Boolean = false): BrowseFilter {
        val yearParam = when {
            exactYear != null -> exactYear.toString()
            else -> yearRange.apiValue
        }
        val sortParam = when {
            sort != SearchSort.RELEVANCE -> sort.apiValue
            !forQuery && yearRange == SearchYearRange.RECENT -> "new"
            forQuery -> ""
            else -> "popular"
        }
        val genreSlug = genres
            .map { toGenreApiSlug(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(",")
        return BrowseFilter(
            type = type.apiType,
            cat = type.apiCat,
            genre = genreSlug,
            year = yearParam,
            minRating = minRating?.let {
                if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            }.orEmpty(),
            len = runtimeRange.apiValue,
            country = country.trim(),
            lang = language.trim(),
            service = service.trim(),
            status = status.apiValue,
            sort = sortParam,
            playableOnly = playableOnly && !type.isAnimeFamily
        )
    }
}

private fun normalizeGenreToken(value: String): String =
    value.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-")

private fun genreEquals(a: String, b: String): Boolean {
    val na = normalizeGenreToken(a)
    val nb = normalizeGenreToken(b)
    if (na == nb) return true
    if ((na == "sport" && nb == "sports") || (na == "sports" && nb == "sport")) return true
    if ((na == "sci-fi" && nb == "science-fiction") || (na == "science-fiction" && nb == "sci-fi")) return true
    return false
}

fun toGenreApiSlug(label: String): String = normalizeGenreToken(label)

fun resolveCardGenres(card: TitleCard, indexGenres: List<String> = emptyList()): List<String> {
    if (card.genres.isNotEmpty()) return card.genres
    if (indexGenres.isEmpty() || card.genreIndices.isEmpty()) return emptyList()
    return card.genreIndices.mapNotNull { idx -> indexGenres.getOrNull(idx) }
}

fun applySearchFilters(
    items: List<TitleCard>,
    filter: SearchFilter,
    indexGenres: List<String> = emptyList(),
    trustServerScopedFilters: Boolean = false
): List<TitleCard> {
    if (items.isEmpty()) return emptyList()

    val filtered = items.filter { card ->
        val matchesType = when (filter.type) {
            SearchMediaType.ALL -> true
            SearchMediaType.FILM -> !card.isSeries && !card.isAnime
            SearchMediaType.SERIES -> card.isSeries && !card.isAnime
            SearchMediaType.LIMITED ->
                trustServerScopedFilters ||
                    card.kind.equals("tvMiniSeries", ignoreCase = true) ||
                    (card.isSeries && !card.isAnime && card.seasonCount == 1)
            SearchMediaType.ANIME -> card.isAnime
            SearchMediaType.ANIME_SERIES -> card.isAnime && card.isSeries
            SearchMediaType.ANIME_FILM -> card.isAnime && !card.isSeries
            SearchMediaType.KDRAMA,
            SearchMediaType.ASIAN_DRAMA ->
                trustServerScopedFilters || (card.isSeries && !card.isAnime)
            SearchMediaType.CARTOONS ->
                trustServerScopedFilters ||
                    (!card.isAnime && resolveCardGenres(card, indexGenres).any { genreEquals(it, "Animation") })
            SearchMediaType.SHORT ->
                trustServerScopedFilters ||
                    card.kind.equals("short", ignoreCase = true) ||
                    (card.runtimeMinutes in 1..40 && !card.isSeries)
        }
        if (!matchesType) return@filter false

        if (filter.genres.isNotEmpty()) {
            val cardGenres = resolveCardGenres(card, indexGenres)
            val matchesAllGenres = filter.genres.all { target ->
                cardGenres.any { g -> genreEquals(g, target) }
            }
            if (!matchesAllGenres) return@filter false
        }

        val minR = filter.minRating
        if (minR != null && (card.rating ?: 0.0) < minR) return@filter false

        val exactYr = filter.exactYear
        if (exactYr != null) {
            if (card.year != exactYr) return@filter false
        } else if (!filter.yearRange.matches(card.year)) {
            return@filter false
        }

        if (filter.runtimeRange != SearchRuntimeRange.ANY && card.runtimeMinutes > 0) {
            if (!filter.runtimeRange.matches(card.runtimeMinutes)) return@filter false
        } else if (filter.runtimeRange != SearchRuntimeRange.ANY && card.runtimeMinutes <= 0 && !trustServerScopedFilters) {
            return@filter false
        }

        if (filter.status != SearchSeriesStatus.ANY && !filter.status.matches(card.status)) {
            return@filter false
        }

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
        SearchSort.OLDEST -> filtered.sortedWith(
            compareBy<TitleCard> { if (it.year > 0) it.year else Int.MAX_VALUE }
                .thenByDescending { it.rating ?: -1.0 }
        )
        SearchSort.POPULAR -> filtered.sortedByDescending { it.votes }
        SearchSort.MOST_VOTED -> filtered.sortedByDescending { it.votes }
        SearchSort.LONGEST -> filtered.sortedWith(
            compareByDescending<TitleCard> { it.runtimeMinutes }.thenByDescending { it.votes }
        )
        SearchSort.TITLE_AZ -> filtered.sortedBy { it.title.lowercase() }
    }
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter(),
    val defaultBrowseEnabled: Boolean = false,
    val allowAdultContent: Boolean = false,
    val isKidsProfile: Boolean = false,
    val instantResults: List<TitleCard> = emptyList(),
    val remoteResults: List<TitleCard> = emptyList(),
    val filteredInstantResults: List<TitleCard> = emptyList(),
    val filteredRemoteResults: List<TitleCard> = emptyList(),
    val availableGenres: List<String> = DEFAULT_SEARCH_GENRES,
    val total: Int = 0,
    val remoteOffset: Int = 0,
    val hasMoreRemote: Boolean = false,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val surpriseTitleId: String? = null,
    val recentSearches: List<String> = emptyList(),
    val error: String? = null
) {
    val hasActiveQuery: Boolean get() = query.trim().length >= 2

    val isDiscoveryMode: Boolean get() = !hasActiveQuery && (!filter.isDefault || defaultBrowseEnabled)

    val displayedResults: List<TitleCard>
        get() = when {
            isDiscoveryMode -> filteredRemoteResults
            remoteResults.isNotEmpty() -> filteredRemoteResults
            else -> filteredInstantResults
        }

    val rawDisplayedCount: Int
        get() = when {
            isDiscoveryMode -> remoteResults.size
            remoteResults.isNotEmpty() -> remoteResults.size
            else -> instantResults.size
        }

    val canLoadMore: Boolean
        get() = (hasActiveQuery || isDiscoveryMode) &&
            !isSearching &&
            !isLoadingMore &&
            hasMoreRemote &&
            remoteResults.isNotEmpty() &&
            remoteOffset < total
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
    private var loadMoreJob: Job? = null
    private var indexGenres: List<String> = emptyList()

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentSearches: StateFlow<List<String>> = profileRepo.activeProfile
        .flatMapLatest { userDataRepo.observeRecentSearches(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            catalogRepo.warmLocalSearchIndex()
            indexGenres = catalogRepo.getIndexGenres()
            val profile = profileRepo.getActiveProfileSnapshot()
            val allowAdult = prefs.settings.first().allowAdultAnimeSources && !profile.isKids
            _state.update { cur ->
                cur.copy(
                    allowAdultContent = allowAdult,
                    isKidsProfile = profile.isKids,
                    availableGenres = mergeGenres(
                        type = cur.filter.type,
                        idxGenres = indexGenres,
                        allowAdult = allowAdult && !profile.isKids
                    )
                )
            }
        }

        viewModelScope.launch {
            combine(profileRepo.activeProfile, prefs.settings) { profile, settings ->
                Triple(profile.id, profile.isKids, settings.allowAdultAnimeSources && !profile.isKids)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect { (_, isKids, allowAdult) ->
                    val cleanedGenres = if (allowAdult && !isKids) {
                        _state.value.filter.genres
                    } else {
                        _state.value.filter.genres.filterNot { g ->
                            ADULT_SEARCH_GENRES.any { it.equals(g, ignoreCase = true) }
                        }
                    }
                    val nextFilter = _state.value.filter.copy(genres = cleanedGenres)
                    _state.update { cur ->
                        cur.copy(
                            allowAdultContent = allowAdult,
                            isKidsProfile = isKids,
                            filter = nextFilter,
                            availableGenres = mergeGenres(
                                type = nextFilter.type,
                                idxGenres = indexGenres,
                                instant = cur.instantResults,
                                remote = cur.remoteResults,
                                allowAdult = allowAdult && !isKids
                            )
                        )
                    }
                    val trimmed = _state.value.query.trim()
                    when {
                        trimmed.length >= 2 -> {
                            searchJob?.cancel()
                            executeTextSearch(trimmed, nextFilter, debounceMs = 0L)
                        }
                        !nextFilter.isDefault || _state.value.defaultBrowseEnabled -> {
                            searchJob?.cancel()
                            executeDiscoveryBrowse(nextFilter, debounceMs = 0L)
                        }
                    }
                }
        }
    }

    fun enableDefaultBrowse() {
        val cur = _state.value
        if (cur.defaultBrowseEnabled) return
        _state.update { it.copy(defaultBrowseEnabled = true) }
        if (!cur.hasActiveQuery && cur.filter.isDefault && cur.remoteResults.isEmpty() && !cur.isSearching) {
            _state.update { it.copy(isSearching = true, error = null) }
            executeDiscoveryBrowse(cur.filter)
        }
    }

    fun setPresetCategory(
        type: String = "",
        cat: String = "",
        genre: String = "",
        sort: String = ""
    ) {
        val mappedType = when {
            cat.equals("anime", ignoreCase = true) && type.equals("tv", ignoreCase = true) -> SearchMediaType.ANIME_SERIES
            cat.equals("anime", ignoreCase = true) && type.equals("movie", ignoreCase = true) -> SearchMediaType.ANIME_FILM
            cat.equals("anime", ignoreCase = true) || type.equals("anime", ignoreCase = true) -> SearchMediaType.ANIME
            cat.equals("kdrama", ignoreCase = true) || type.equals("kdrama", ignoreCase = true) -> SearchMediaType.KDRAMA
            cat.equals("asian", ignoreCase = true) || type.equals("asian", ignoreCase = true) -> SearchMediaType.ASIAN_DRAMA
            cat.equals("cartoons", ignoreCase = true) || type.equals("cartoons", ignoreCase = true) -> SearchMediaType.CARTOONS
            type.equals("mini", ignoreCase = true) -> SearchMediaType.LIMITED
            type.equals("tv", ignoreCase = true) -> SearchMediaType.SERIES
            type.equals("movie", ignoreCase = true) -> SearchMediaType.FILM
            else -> SearchMediaType.ALL
        }
        val mappedGenre = genre.trim()
        val mappedSort = when (sort.lowercase()) {
            "rating" -> SearchSort.RATING
            "votes" -> SearchSort.MOST_VOTED
            "new" -> SearchSort.NEWEST
            "old" -> SearchSort.OLDEST
            "long" -> SearchSort.LONGEST
            "az" -> SearchSort.TITLE_AZ
            else -> SearchSort.RELEVANCE
        }
        _state.update { it.copy(defaultBrowseEnabled = true, query = "") }
        updateFilter {
            SearchFilter(
                type = mappedType,
                genres = if (mappedGenre.isNotBlank()) listOf(mappedGenre.replaceFirstChar { c -> c.uppercase() }) else emptyList(),
                sort = mappedSort
            )
        }
    }

    fun pickSurprise() {
        val current = _state.value.displayedResults
        if (current.isNotEmpty()) {
            _state.update { it.copy(surpriseTitleId = current.random().id) }
        }
    }

    fun clearSurprise() {
        _state.update { it.copy(surpriseTitleId = null) }
    }

    fun onQueryChange(newQuery: String) {
        val previousTrimmed = _state.value.query.trim()
        searchJob?.cancel()
        loadMoreJob?.cancel()
        val trimmed = newQuery.trim()
        val curState = _state.value
        val currentFilter = curState.filter

        if (trimmed.length < 2) {
            if (!currentFilter.isDefault || curState.defaultBrowseEnabled) {
                _state.update { cur ->
                    cur.copy(
                        query = newQuery,
                        instantResults = emptyList(),
                        remoteResults = emptyList(),
                        filteredInstantResults = emptyList(),
                        filteredRemoteResults = emptyList(),
                        total = 0,
                        remoteOffset = 0,
                        hasMoreRemote = false,
                        isSearching = true,
                        isLoadingMore = false,
                        error = null
                    )
                }
                executeDiscoveryBrowse(currentFilter)
            } else {
                _state.update { cur ->
                    cur.copy(
                        query = newQuery,
                        instantResults = emptyList(),
                        remoteResults = emptyList(),
                        filteredInstantResults = emptyList(),
                        filteredRemoteResults = emptyList(),
                        isSearching = false,
                        isLoadingMore = false,
                        total = 0,
                        remoteOffset = 0,
                        hasMoreRemote = false,
                        error = null
                    )
                }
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
                    remoteOffset = 0,
                    hasMoreRemote = false,
                    isSearching = true,
                    isLoadingMore = false,
                    error = null
                )
            } else {
                cur.copy(query = newQuery, error = null)
            }
        }
        if (!queryChanged && (_state.value.remoteResults.isNotEmpty() || _state.value.instantResults.isNotEmpty())) {
            return
        }
        executeTextSearch(trimmed, currentFilter, debounceMs = 250L)
    }

    fun updateFilter(transform: (SearchFilter) -> SearchFilter) {
        val prev = _state.value
        val nextFilter = transform(prev.filter)
        if (nextFilter == prev.filter) return

        searchJob?.cancel()
        loadMoreJob?.cancel()

        val trimmed = prev.query.trim()
        val clearStaleRemote = prev.filter.type != nextFilter.type ||
            prev.filter.country != nextFilter.country ||
            prev.filter.language != nextFilter.language ||
            prev.filter.service != nextFilter.service ||
            prev.filter.status != nextFilter.status ||
            prev.filter.exactYear != nextFilter.exactYear ||
            prev.filter.yearRange != nextFilter.yearRange ||
            prev.filter.runtimeRange != nextFilter.runtimeRange

        _state.update { cur ->
            cur.copy(
                filter = nextFilter,
                availableGenres = mergeGenres(
                    nextFilter.type,
                    indexGenres,
                    cur.instantResults,
                    if (clearStaleRemote) emptyList() else cur.remoteResults,
                    allowAdult = cur.allowAdultContent && !cur.isKidsProfile
                ),
                filteredInstantResults = if (nextFilter.hasServerOnlyFilters) {
                    emptyList()
                } else {
                    applySearchFilters(cur.instantResults, nextFilter, indexGenres, trustServerScopedFilters = false)
                },
                remoteResults = if (clearStaleRemote) emptyList() else cur.remoteResults,
                filteredRemoteResults = if (clearStaleRemote) {
                    emptyList()
                } else {
                    applySearchFilters(
                        cur.remoteResults,
                        nextFilter,
                        indexGenres,
                        trustServerScopedFilters = !needsRemoteRefetch(prev.filter, nextFilter)
                    )
                },
                remoteOffset = if (clearStaleRemote) 0 else cur.remoteOffset,
                hasMoreRemote = if (clearStaleRemote) false else cur.hasMoreRemote,
                isSearching = trimmed.length >= 2 || !nextFilter.isDefault || prev.defaultBrowseEnabled,
                isLoadingMore = false,
                error = null
            )
        }

        when {
            trimmed.length >= 2 -> executeTextSearch(trimmed, nextFilter, debounceMs = 150L)
            !nextFilter.isDefault || prev.defaultBrowseEnabled -> executeDiscoveryBrowse(nextFilter, debounceMs = 120L)
            else -> _state.update { cur ->
                cur.copy(
                    instantResults = emptyList(),
                    remoteResults = emptyList(),
                    filteredInstantResults = emptyList(),
                    filteredRemoteResults = emptyList(),
                    total = 0,
                    remoteOffset = 0,
                    hasMoreRemote = false,
                    isSearching = false
                )
            }
        }
    }

    fun toggleGenre(genre: String) {
        updateFilter { it.toggleGenre(genre) }
    }

    fun applyPreset(preset: SearchDiscoveryPreset) {
        updateFilter { preset.filter }
    }

    fun resetFilters() {
        updateFilter { SearchFilter() }
    }

    fun loadMore() {
        val cur = _state.value
        if (!cur.canLoadMore) return
        val offset = cur.remoteOffset
        val filter = cur.filter
        val trimmed = cur.query.trim()

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, error = null) }
            val profile = profileRepo.getActiveProfileSnapshot()
            val allowAdultAnime = prefs.settings.first().allowAdultAnimeSources && !profile.isKids
            val pageSize = if (filter.uhdOnly || filter.yearRange == SearchYearRange.RECENT || filter.yearRange == SearchYearRange.YEAR_2020S) 80 else 40
            val browseFilter = filter.toBrowseFilter(forQuery = trimmed.length >= 2)

            runCatching {
                if (trimmed.length >= 2) {
                    catalogRepo.searchRemote(trimmed, offset = offset, size = pageSize, filter = browseFilter)
                } else {
                    catalogRepo.browse(browseFilter, offset = offset, size = pageSize)
                }
            }.onSuccess { resp ->
                val profileFiltered = catalogRepo.filterForProfile(resp.items, profile, allowAdultAnime)
                _state.update { state ->
                    val mergedRemote = (state.remoteResults + profileFiltered).distinctBy { it.id }
                    val filteredMerged = applySearchFilters(
                        mergedRemote,
                        state.filter,
                        indexGenres,
                        trustServerScopedFilters = true
                    )
                    val nextOffset = state.remoteOffset + resp.items.size
                    state.copy(
                        remoteResults = mergedRemote,
                        filteredRemoteResults = filteredMerged,
                        availableGenres = mergeGenres(
                            state.filter.type,
                            indexGenres,
                            state.instantResults,
                            mergedRemote,
                            allowAdult = allowAdultAnime
                        ),
                        total = resp.total,
                        remoteOffset = nextOffset,
                        hasMoreRemote = resp.items.isNotEmpty() && nextOffset < resp.total,
                        isLoadingMore = false
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(isLoadingMore = false, error = e.message) }
            }
        }
    }

    private fun needsRemoteRefetch(oldFilter: SearchFilter, newFilter: SearchFilter): Boolean =
        oldFilter.type != newFilter.type ||
            oldFilter.genres != newFilter.genres ||
            oldFilter.minRating != newFilter.minRating ||
            oldFilter.yearRange != newFilter.yearRange ||
            oldFilter.exactYear != newFilter.exactYear ||
            oldFilter.runtimeRange != newFilter.runtimeRange ||
            oldFilter.status != newFilter.status ||
            oldFilter.country != newFilter.country ||
            oldFilter.language != newFilter.language ||
            oldFilter.service != newFilter.service ||
            oldFilter.playableOnly != newFilter.playableOnly ||
            oldFilter.sort != newFilter.sort

    private fun executeTextSearch(query: String, filter: SearchFilter, debounceMs: Long) {
        searchJob = viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val allowAdultAnime = prefs.settings.first().allowAdultAnimeSources && !profile.isKids

            val localTask = async {
                if (filter.hasServerOnlyFilters) return@async
                val instant = runCatching { catalogRepo.searchInstantLocal(query, profile, allowAdultAnime) }
                    .getOrDefault(emptyList())
                if (indexGenres.isEmpty()) {
                    indexGenres = runCatching { catalogRepo.getIndexGenres() }.getOrDefault(emptyList())
                }
                _state.update { cur ->
                    val filteredInstant = applySearchFilters(
                        instant,
                        cur.filter,
                        indexGenres,
                        trustServerScopedFilters = false
                    )
                    cur.copy(
                        instantResults = instant,
                        filteredInstantResults = filteredInstant,
                        availableGenres = mergeGenres(
                            cur.filter.type,
                            indexGenres,
                            instant,
                            cur.remoteResults,
                            allowAdult = allowAdultAnime
                        )
                    )
                }
            }

            val remoteTask = async {
                delay(debounceMs)
                val fetchSize = if (filter.uhdOnly || filter.yearRange == SearchYearRange.RECENT || filter.yearRange == SearchYearRange.YEAR_2020S) 80 else 60
                val browseFilter = filter.toBrowseFilter(forQuery = true)
                runCatching {
                    catalogRepo.searchRemote(query, offset = 0, size = fetchSize, filter = browseFilter)
                }.onSuccess { resp ->
                    val filteredForProfile = catalogRepo.filterForProfile(resp.items, profile, allowAdultAnime)
                    _state.update { cur ->
                        val filteredRemote = applySearchFilters(
                            filteredForProfile,
                            cur.filter,
                            indexGenres,
                            trustServerScopedFilters = true
                        )
                        cur.copy(
                            remoteResults = filteredForProfile,
                            filteredRemoteResults = filteredRemote,
                            availableGenres = mergeGenres(
                                cur.filter.type,
                                indexGenres,
                                cur.instantResults,
                                filteredForProfile,
                                allowAdult = allowAdultAnime
                            ),
                            total = resp.total,
                            remoteOffset = resp.items.size,
                            hasMoreRemote = resp.items.isNotEmpty() && resp.items.size < resp.total,
                            isSearching = false
                        )
                    }
                }.onFailure { e ->
                    _state.update { it.copy(isSearching = false, error = e.message) }
                }
            }

            remoteTask.await()
            localTask.await()
            _state.update { it.copy(isSearching = false) }
        }
    }

    private fun executeDiscoveryBrowse(filter: SearchFilter, debounceMs: Long = 0L) {
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val profile = profileRepo.getActiveProfileSnapshot()
            val allowAdultAnime = prefs.settings.first().allowAdultAnimeSources && !profile.isKids
            val fetchSize = if (filter.uhdOnly || filter.yearRange == SearchYearRange.RECENT || filter.yearRange == SearchYearRange.YEAR_2020S) 80 else 40
            val browseFilter = filter.toBrowseFilter(forQuery = false)

            runCatching {
                catalogRepo.browse(browseFilter, offset = 0, size = fetchSize)
            }.onSuccess { resp ->
                val filteredForProfile = catalogRepo.filterForProfile(resp.items, profile, allowAdultAnime)
                _state.update { cur ->
                    val filteredRemote = applySearchFilters(
                        filteredForProfile,
                        cur.filter,
                        indexGenres,
                        trustServerScopedFilters = true
                    )
                    cur.copy(
                        remoteResults = filteredForProfile,
                        filteredRemoteResults = filteredRemote,
                        availableGenres = mergeGenres(
                            cur.filter.type,
                            indexGenres,
                            cur.instantResults,
                            filteredForProfile,
                            allowAdult = allowAdultAnime
                        ),
                        total = resp.total,
                        remoteOffset = resp.items.size,
                        hasMoreRemote = resp.items.isNotEmpty() && resp.items.size < resp.total,
                        isSearching = false,
                        error = null
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(isSearching = false, error = e.message ?: "Could not load matching titles") }
            }
        }
    }

    private fun mergeGenres(
        type: SearchMediaType,
        idxGenres: List<String>,
        instant: List<TitleCard> = emptyList(),
        remote: List<TitleCard> = emptyList(),
        allowAdult: Boolean = false
    ): List<String> {
        val seen = LinkedHashMap<String, String>()
        val baseGenres = if (type.isAnimeFamily) ANIME_SEARCH_GENRES else DEFAULT_SEARCH_GENRES
        val adultList = if (allowAdult) ADULT_SEARCH_GENRES else emptyList()
        val all = adultList + baseGenres + idxGenres +
            (instant + remote).flatMap { resolveCardGenres(it, idxGenres) }
        all.forEach { g ->
            val trimmed = g.trim()
            val isExplicit = trimmed.equals("Adult", ignoreCase = true) ||
                trimmed.equals("Hentai", ignoreCase = true) ||
                trimmed.equals("Erotica", ignoreCase = true)
            if (trimmed.isNotEmpty() && (allowAdult || !isExplicit)) {
                seen.putIfAbsent(normalizeGenreToken(trimmed), trimmed)
            }
        }
        return seen.values.toList()
    }

    fun commitSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.addSearchQuery(profile.id, trimmed)
        }
    }

    fun removeRecent(query: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.removeSearchQuery(profile.id, query)
        }
    }
}
