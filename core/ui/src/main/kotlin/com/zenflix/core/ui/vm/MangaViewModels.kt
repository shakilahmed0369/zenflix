@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.zenflix.core.ui.vm

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.MangaRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaDemographicFilter
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaDiscoveryPreset
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaKeyCodec
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProgress
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaProviderDescriptor
import com.zenflix.core.model.MangaReaderMode
import com.zenflix.core.model.MangaSavedItem
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.model.isExplicitAdultMangaGenre
import com.zenflix.core.model.mangaGenreEquals
import com.zenflix.core.model.resolvedFor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MangaSourceOption(
    val descriptor: MangaProviderDescriptor,
    val enabled: Boolean
)

data class MangaBrowseUiState(
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val popular: List<MangaCard> = emptyList(),
    val latest: List<MangaCard> = emptyList(),
    val continueReading: List<MangaProgress> = emptyList(),
    val saved: List<MangaSavedItem> = emptyList(),
    val searchQuery: String = "",
    val filter: MangaSearchFilter = MangaSearchFilter(),
    val rawDiscoverResults: List<MangaCard> = emptyList(),
    val searchResults: List<MangaCard> = emptyList(),
    val isSearching: Boolean = false,
    val isLoadingMoreDiscover: Boolean = false,
    val discoverPage: Int = 0,
    val canLoadMoreDiscover: Boolean = false,
    val hasSearched: Boolean = false,
    val searchError: String? = null,
    val disabledProviders: Set<String> = emptySet(),
    val allowAdult: Boolean = false,
    val isKidsProfile: Boolean = false,
    val preferredLanguage: String = MangaLanguageCatalog.DEFAULT,
    val providers: List<MangaSourceOption> = emptyList(),
    val page: Int = 0,
    val canLoadMore: Boolean = true
) {
    val hasActiveQuery: Boolean get() = searchQuery.trim().length >= 2

    val isFilterOrSearchActive: Boolean
        get() = hasActiveQuery || !filter.isDefault || searchQuery.isNotBlank() || hasSearched
}

private val SERVER_TAG_FILTER_PROVIDERS = setOf("mangadex", "asurascans", "weebcentral")
private val SERVER_FORMAT_STATUS_PROVIDERS = setOf("mangadex", "comix", "asurascans", "weebcentral")
private val SERVER_DEMOGRAPHIC_PROVIDERS = setOf("mangadex", "weebcentral")

fun applyMangaFilters(
    items: List<MangaCard>,
    filter: MangaSearchFilter,
    trustProviderScoped: Boolean = false
): List<MangaCard> {
    if (items.isEmpty()) return emptyList()

    val targetFormat = filter.format.format
    val filtered = items.filter { card ->
        val pid = card.providerId.lowercase()

        if (targetFormat != null) {
            val matchesFormat = when {
                card.format != MangaFormat.UNKNOWN -> card.format == targetFormat
                trustProviderScoped && pid in SERVER_FORMAT_STATUS_PROVIDERS -> true
                else -> false
            }
            if (!matchesFormat) return@filter false
        }

        if (filter.genres.isNotEmpty()) {
            val matchesGenres = filter.genres.all { target ->
                if (isExplicitAdultMangaGenre(target)) {
                    card.tags.any { tag ->
                        isExplicitAdultMangaGenre(tag) || tag.equals(MangaProviderCatalog.ADULT_CONTENT_TAG, ignoreCase = true)
                    } || (trustProviderScoped && pid in setOf("mangadex", "weebcentral"))
                } else if (card.tags.isNotEmpty()) {
                    card.tags.any { tag -> mangaGenreEquals(tag, target) }
                } else {
                    trustProviderScoped && pid in SERVER_TAG_FILTER_PROVIDERS
                }
            }
            if (!matchesGenres) return@filter false
        }

        if (filter.status != MangaStatusFilter.ANY) {
            val matchesStatus = when {
                !card.status.isNullOrBlank() -> filter.status.matches(card.status)
                trustProviderScoped && pid in SERVER_FORMAT_STATUS_PROVIDERS -> true
                else -> false
            }
            if (!matchesStatus) return@filter false
        }

        if (filter.demographic != MangaDemographicFilter.ANY) {
            val targetDemo = filter.demographic.label
            val matchesDemo = when {
                card.tags.any { mangaGenreEquals(it, targetDemo) } -> true
                trustProviderScoped && pid in SERVER_DEMOGRAPHIC_PROVIDERS -> true
                else -> false
            }
            if (!matchesDemo) return@filter false
        }

        val minR = filter.minRating
        if (minR != null && (card.rating == null || card.rating!! < minR)) {
            return@filter false
        }

        val targetYear = filter.year
        if (targetYear != null) {
            val matchesYear = when {
                card.year != null -> card.year == targetYear
                trustProviderScoped && pid == "mangadex" -> true
                else -> false
            }
            if (!matchesYear) return@filter false
        }

        true
    }

    return when (filter.sort) {
        MangaSort.POPULAR,
        MangaSort.LATEST -> filtered
        MangaSort.RATING -> filtered.sortedWith(
            compareByDescending<MangaCard> { it.rating ?: -1.0 }
                .thenByDescending { it.year ?: -1 }
        )
        MangaSort.NEWEST -> filtered.sortedWith(
            compareByDescending<MangaCard> { it.year ?: -1 }
                .thenByDescending { it.rating ?: -1.0 }
        )
        MangaSort.TITLE_AZ -> filtered.sortedBy { it.title.lowercase() }
    }
}

@HiltViewModel
class MangaBrowseViewModel @Inject constructor(
    private val mangaRepo: MangaRepository,
    private val profileRepo: ProfileRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    private val _uiState = MutableStateFlow(MangaBrowseUiState())
    val uiState: StateFlow<MangaBrowseUiState> = _uiState.asStateFlow()

    private var browseJob: Job? = null
    private var searchJob: Job? = null
    private var loadMoreDiscoverJob: Job? = null

    init {
        load(reset = true)

        viewModelScope.launch {
            profileRepo.activeProfile.flatMapLatest { profile ->
                combine(
                    mangaRepo.observeProgress(profile.id),
                    mangaRepo.observeSaved(profile.id)
                ) { progress, saved -> progress to saved }
            }.collect { (progress, saved) ->
                _uiState.update { it.copy(continueReading = progress, saved = saved) }
            }
        }

        viewModelScope.launch {
            combine(profileRepo.activeProfile, prefs.settings) { profile, settings ->
                BrowsingConfig(
                    profileId = profile.id,
                    isKids = profile.isKids,
                    allowAdult = settings.allowAdultMangaSources && !profile.isKids,
                    disabled = settings.disabledMangaProviders,
                    preferredLanguage = MangaLanguageCatalog.normalize(settings.preferredMangaLanguage)
                )
            }
                .distinctUntilChanged()
                .drop(1)
                .collect { config ->
                    val currentState = _uiState.value
                    val cleanedGenres = if (config.allowAdult && !config.isKids) {
                        currentState.filter.genres
                    } else {
                        currentState.filter.genres.filterNot { isExplicitAdultMangaGenre(it) }
                    }
                    val nextFilter = if (cleanedGenres != currentState.filter.genres) {
                        currentState.filter.copy(genres = cleanedGenres)
                    } else {
                        currentState.filter
                    }
                    if (nextFilter != currentState.filter) {
                        _uiState.update { it.copy(filter = nextFilter) }
                    }
                    load(reset = true)
                    val cur = _uiState.value
                    if (cur.hasActiveQuery || !nextFilter.isDefault) {
                        searchJob?.cancel()
                        loadMoreDiscoverJob?.cancel()
                        searchJob = viewModelScope.launch {
                            performDiscover(cur.searchQuery.trim(), nextFilter, page = 0, reset = true)
                        }
                    }
                }
        }
    }

    fun load(reset: Boolean = true) {
        if (!reset && !_uiState.value.canLoadMore) return
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val settings = prefs.settings.first()
            val allowAdult = settings.allowAdultMangaSources && !profile.isKids
            val disabled = settings.disabledMangaProviders
            val preferredLanguage = MangaLanguageCatalog.normalize(settings.preferredMangaLanguage)
            val options = MangaProviderCatalog.selectableProviders(allowAdult).map { descriptor ->
                MangaSourceOption(descriptor, descriptor.id !in disabled)
            }
            val targetPage = if (reset) 0 else _uiState.value.page + 1
            _uiState.update {
                it.copy(
                    isLoading = reset,
                    isLoadingMore = !reset,
                    error = null,
                    allowAdult = allowAdult,
                    isKidsProfile = profile.isKids,
                    disabledProviders = disabled,
                    preferredLanguage = preferredLanguage,
                    providers = options
                )
            }
            if (MangaProviderCatalog.eligibleProviders(disabled, allowAdult).isEmpty()) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        popular = emptyList(),
                        latest = emptyList(),
                        canLoadMore = false,
                        error = "No manga sources enabled. Enable a source from the filter."
                    )
                }
                return@launch
            }
            val results = coroutineScope {
                val popularDeferred = async {
                    runCatching { mangaRepo.popular(targetPage, disabled, allowAdult, preferredLanguage) }
                }
                val latestDeferred = async {
                    runCatching { mangaRepo.latest(targetPage, disabled, allowAdult, preferredLanguage) }
                }
                popularDeferred.await() to latestDeferred.await()
            }
            val (popularResult, latestResult) = results
            if (popularResult.isFailure && latestResult.isFailure) {
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = popularResult.exceptionOrNull()?.message
                            ?: latestResult.exceptionOrNull()?.message
                            ?: "Could not load manga"
                    )
                }
                return@launch
            }
            val popularList = popularResult.getOrDefault(emptyList())
            val latestList = latestResult.getOrDefault(emptyList())
            _uiState.update { state ->
                val popular = if (reset) popularList else (state.popular + popularList).distinctBy { it.key }
                val latest = if (reset) latestList else (state.latest + latestList).distinctBy { it.key }
                state.copy(
                    popular = popular,
                    latest = latest,
                    page = targetPage,
                    isLoading = false,
                    isLoadingMore = false,
                    canLoadMore = popularList.isNotEmpty() || latestList.isNotEmpty(),
                    error = if (reset && popular.isEmpty() && latest.isEmpty()) {
                        "No manga found from the enabled sources."
                    } else null
                )
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        loadMoreDiscoverJob?.cancel()
        val trimmed = query.trim()
        val currentFilter = _uiState.value.filter
        if (trimmed.isEmpty()) {
            if (!currentFilter.isDefault) {
                searchJob = viewModelScope.launch {
                    performDiscover("", currentFilter, page = 0, reset = true)
                }
            } else {
                _uiState.update {
                    it.copy(
                        rawDiscoverResults = emptyList(),
                        searchResults = emptyList(),
                        isSearching = false,
                        isLoadingMoreDiscover = false,
                        discoverPage = 0,
                        canLoadMoreDiscover = false,
                        hasSearched = false,
                        searchError = null
                    )
                }
            }
            return
        }
        if (trimmed.length < 2) return
        searchJob = viewModelScope.launch {
            delay(420)
            performDiscover(trimmed, currentFilter, page = 0, reset = true)
        }
    }

    fun submitSearch() {
        val cur = _uiState.value
        val query = cur.searchQuery.trim()
        if (query.isEmpty() && cur.filter.isDefault) return
        searchJob?.cancel()
        loadMoreDiscoverJob?.cancel()
        searchJob = viewModelScope.launch {
            performDiscover(query, cur.filter, page = 0, reset = true)
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        loadMoreDiscoverJob?.cancel()
        val currentFilter = _uiState.value.filter
        if (!currentFilter.isDefault) {
            _uiState.update { it.copy(searchQuery = "", searchError = null) }
            searchJob = viewModelScope.launch {
                performDiscover("", currentFilter, page = 0, reset = true)
            }
        } else {
            _uiState.update {
                it.copy(
                    searchQuery = "",
                    rawDiscoverResults = emptyList(),
                    searchResults = emptyList(),
                    isSearching = false,
                    isLoadingMoreDiscover = false,
                    discoverPage = 0,
                    canLoadMoreDiscover = false,
                    hasSearched = false,
                    searchError = null
                )
            }
        }
    }

    fun updateFilter(transform: (MangaSearchFilter) -> MangaSearchFilter) {
        val prev = _uiState.value
        val nextFilter = transform(prev.filter)
        if (nextFilter == prev.filter) return

        searchJob?.cancel()
        loadMoreDiscoverJob?.cancel()
        val trimmed = prev.searchQuery.trim()
        val clearStale = prev.filter.format != nextFilter.format ||
            prev.filter.status != nextFilter.status ||
            prev.filter.demographic != nextFilter.demographic ||
            prev.filter.genres != nextFilter.genres ||
            prev.filter.year != nextFilter.year ||
            prev.filter.sort != nextFilter.sort

        if (nextFilter.isDefault && trimmed.length < 2) {
            _uiState.update {
                it.copy(
                    filter = nextFilter,
                    rawDiscoverResults = emptyList(),
                    searchResults = emptyList(),
                    isSearching = false,
                    isLoadingMoreDiscover = false,
                    discoverPage = 0,
                    canLoadMoreDiscover = false,
                    hasSearched = false,
                    searchError = null
                )
            }
            return
        }

        _uiState.update { cur ->
            val preview = if (clearStale) {
                emptyList()
            } else {
                applyMangaFilters(cur.rawDiscoverResults, nextFilter, trustProviderScoped = true)
            }
            cur.copy(
                filter = nextFilter,
                rawDiscoverResults = if (clearStale) emptyList() else cur.rawDiscoverResults,
                searchResults = preview,
                discoverPage = 0,
                isSearching = true,
                isLoadingMoreDiscover = false,
                hasSearched = true,
                searchError = null
            )
        }
        searchJob = viewModelScope.launch {
            delay(150L)
            performDiscover(trimmed, nextFilter, page = 0, reset = true)
        }
    }

    fun toggleGenre(genre: String) {
        updateFilter { it.toggleGenre(genre) }
    }

    fun applyPreset(preset: MangaDiscoveryPreset) {
        updateFilter { preset.filter }
    }

    fun resetFilters() {
        updateFilter { MangaSearchFilter() }
    }

    fun loadMoreDiscover() {
        val cur = _uiState.value
        if (cur.isSearching || cur.isLoadingMoreDiscover || !cur.canLoadMoreDiscover) return
        if (!cur.hasActiveQuery && cur.filter.isDefault) return
        val nextPage = cur.discoverPage + 1
        loadMoreDiscoverJob?.cancel()
        loadMoreDiscoverJob = viewModelScope.launch {
            performDiscover(cur.searchQuery.trim(), cur.filter, page = nextPage, reset = false)
        }
    }

    private suspend fun performDiscover(
        query: String,
        filter: MangaSearchFilter,
        page: Int,
        reset: Boolean
    ) {
        val profile = profileRepo.getActiveProfileSnapshot()
        val settings = prefs.settings.first()
        val allowAdult = settings.allowAdultMangaSources && !profile.isKids
        val disabled = settings.disabledMangaProviders
        val preferredLanguage = MangaLanguageCatalog.normalize(settings.preferredMangaLanguage)
        val options = MangaProviderCatalog.selectableProviders(allowAdult).map { descriptor ->
            MangaSourceOption(descriptor, descriptor.id !in disabled)
        }
        _uiState.update {
            if (reset) {
                it.copy(
                    isSearching = true,
                    isLoadingMoreDiscover = false,
                    hasSearched = true,
                    searchError = null,
                    allowAdult = allowAdult,
                    isKidsProfile = profile.isKids,
                    disabledProviders = disabled,
                    preferredLanguage = preferredLanguage,
                    providers = options
                )
            } else {
                it.copy(
                    isLoadingMoreDiscover = true,
                    searchError = null
                )
            }
        }
        if (MangaProviderCatalog.eligibleProviders(disabled, allowAdult).isEmpty()) {
            _uiState.update {
                if (it.searchQuery.trim() != query || it.filter != filter) it
                else it.copy(
                    rawDiscoverResults = emptyList(),
                    searchResults = emptyList(),
                    isSearching = false,
                    isLoadingMoreDiscover = false,
                    canLoadMoreDiscover = false,
                    searchError = "No manga sources enabled."
                )
            }
            return
        }
        runCatching {
            if (filter.isDefault && query.isNotEmpty()) {
                mangaRepo.search(query, page, disabled, allowAdult, preferredLanguage)
            } else {
                mangaRepo.discover(filter, query, page, disabled, allowAdult, preferredLanguage)
            }
        }.fold(
            onSuccess = { results ->
                _uiState.update { cur ->
                    if (cur.searchQuery.trim() != query || cur.filter != filter) {
                        cur
                    } else {
                        val mergedRaw = if (reset) results else (cur.rawDiscoverResults + results).distinctBy { it.key }
                        val filtered = applyMangaFilters(mergedRaw, filter, trustProviderScoped = !filter.isDefault)
                        cur.copy(
                            rawDiscoverResults = mergedRaw,
                            searchResults = filtered,
                            discoverPage = page,
                            canLoadMoreDiscover = results.isNotEmpty(),
                            isSearching = false,
                            isLoadingMoreDiscover = false
                        )
                    }
                }
            },
            onFailure = { error ->
                _uiState.update { cur ->
                    if (cur.searchQuery.trim() != query || cur.filter != filter) {
                        cur
                    } else {
                        cur.copy(
                            rawDiscoverResults = if (reset) emptyList() else cur.rawDiscoverResults,
                            searchResults = if (reset) emptyList() else cur.searchResults,
                            isSearching = false,
                            isLoadingMoreDiscover = false,
                            searchError = error.message ?: "Could not load manga results"
                        )
                    }
                }
            }
        )
    }

    fun toggleProvider(providerId: String) {
        viewModelScope.launch {
            prefs.updateSettings { current ->
                val disabled = current.disabledMangaProviders
                val next = if (providerId.lowercase() in disabled) {
                    disabled - providerId.lowercase()
                } else {
                    disabled + providerId.lowercase()
                }
                current.copy(disabledMangaProviders = next)
            }
        }
    }

    fun setPreferredLanguage(languageCode: String) {
        viewModelScope.launch {
            val normalized = MangaLanguageCatalog.normalize(languageCode)
            prefs.updateSettings { it.copy(preferredMangaLanguage = normalized) }
        }
    }

    fun removeFromContinueReading(mangaKey: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            mangaRepo.clearProgress(profile.id, mangaKey)
        }
    }

    fun removeSaved(mangaKey: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            mangaRepo.removeSaved(profile.id, mangaKey)
        }
    }

    private data class BrowsingConfig(
        val profileId: String,
        val isKids: Boolean,
        val allowAdult: Boolean,
        val disabled: Set<String>,
        val preferredLanguage: String
    )
}

data class MangaDetailUiState(
    val isLoading: Boolean = true,
    val isChaptersLoading: Boolean = false,
    val error: String? = null,
    val detail: MangaDetail? = null,
    val isSaved: Boolean = false,
    val progress: MangaProgress? = null,
    val selectedLanguage: String = MangaLanguageCatalog.DEFAULT,
    val availableLanguages: List<String> = emptyList(),
    val languageNotice: String? = null
)

@HiltViewModel
class MangaDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mangaRepo: MangaRepository,
    private val profileRepo: ProfileRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    val encodedKey: String = savedStateHandle.get<String>("mangaKey").orEmpty()
    val mangaKey: String = MangaKeyCodec.decode(encodedKey) ?: encodedKey
    private val providerId: String = mangaKey.substringBefore(':', "")
    private val sourceId: String = mangaKey.substringAfter(':', "")

    private val _uiState = MutableStateFlow(MangaDetailUiState())
    val uiState: StateFlow<MangaDetailUiState> = _uiState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            profileRepo.activeProfile.flatMapLatest { profile ->
                combine(
                    mangaRepo.observeSaved(profile.id).map { list -> list.any { it.mangaKey == mangaKey } },
                    mangaRepo.observeProgress(profile.id).map { list -> list.firstOrNull { it.mangaKey == mangaKey } }
                ) { saved, progress -> saved to progress }
            }.collect { (saved, progress) ->
                _uiState.update { it.copy(isSaved = saved, progress = progress) }
            }
        }
    }

    fun load(languageOverride: String? = null) {
        viewModelScope.launch {
            val isInitial = _uiState.value.detail == null
            _uiState.update {
                it.copy(
                    isLoading = isInitial,
                    isChaptersLoading = !isInitial,
                    error = null,
                    languageNotice = null
                )
            }
            if (providerId.isBlank() || sourceId.isBlank()) {
                _uiState.update { it.copy(isLoading = false, isChaptersLoading = false, error = "Invalid manga link") }
                return@launch
            }
            val profile = profileRepo.getActiveProfileSnapshot()
            val settings = prefs.settings.first()
            val allowAdult = settings.allowAdultMangaSources && !profile.isKids
            val explicitPick = languageOverride != null
            val savedOverride = prefs.getMangaLanguageOverride(profile.id, mangaKey)
            val requestedLang = MangaLanguageCatalog.normalize(
                languageOverride ?: savedOverride ?: settings.preferredMangaLanguage
            )
            if (explicitPick) {
                prefs.setMangaLanguageOverride(profile.id, mangaKey, requestedLang)
            }
            val placeholder = MangaCard(providerId = providerId, sourceId = sourceId, title = "")
            val fallbackIfEmpty = !explicitPick
            runCatching { mangaRepo.getDetail(placeholder, allowAdult, requestedLang, fallbackIfEmpty) }.fold(
                onSuccess = { detail ->
                    val available = (detail.availableLanguages + detail.chapters.map { it.language })
                        .map { MangaLanguageCatalog.normalize(it) }
                        .distinct()
                    val chapterMatch = detail.chapters.any {
                        MangaLanguageCatalog.matchesPreferred(it.language, requestedLang)
                    }
                    val effectiveLang = when {
                        explicitPick -> requestedLang
                        MangaLanguageCatalog.isAll(requestedLang) -> MangaLanguageCatalog.ALL
                        chapterMatch -> requestedLang
                        available.isNotEmpty() -> MangaLanguageCatalog.ALL
                        else -> requestedLang
                    }
                    val notice = when {
                        !explicitPick && !MangaLanguageCatalog.isAll(requestedLang) && !chapterMatch && detail.chapters.isNotEmpty() ->
                            "No readable ${MangaLanguageCatalog.labelOf(requestedLang)} chapters on ${detail.card.providerLabel} — showing all available languages"
                        explicitPick && !MangaLanguageCatalog.isAll(requestedLang) && detail.chapters.isEmpty() ->
                            "No readable ${MangaLanguageCatalog.labelOf(requestedLang)} chapters on ${detail.card.providerLabel} (may link externally). Try All or another language."
                        else -> null
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isChaptersLoading = false,
                            detail = detail,
                            error = null,
                            selectedLanguage = effectiveLang,
                            availableLanguages = available,
                            languageNotice = notice
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isChaptersLoading = false,
                            error = if (isInitial) (error.message ?: "Could not load manga details") else null,
                            languageNotice = if (!isInitial) (error.message ?: "Could not switch language") else null
                        )
                    }
                }
            )
        }
    }

    fun selectLanguage(langCode: String) {
        val normalized = MangaLanguageCatalog.normalize(langCode)
        if (_uiState.value.selectedLanguage == normalized && _uiState.value.detail != null && !_uiState.value.isChaptersLoading) return
        load(languageOverride = normalized)
    }

    fun retry() = load(languageOverride = _uiState.value.selectedLanguage.takeIf { _uiState.value.detail != null })

    fun toggleSaved() {
        val detail = _uiState.value.detail ?: return
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            mangaRepo.toggleSaved(profile.id, detail.card)
        }
    }

    fun clearProgress() {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            mangaRepo.clearProgress(profile.id, mangaKey)
        }
    }
}

data class MangaReaderUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val detail: MangaDetail? = null,
    val chapter: MangaChapter? = null,
    val pages: List<MangaPage> = emptyList(),
    val chapterIndex: Int = -1,
    val hasPrev: Boolean = false,
    val hasNext: Boolean = false,
    val initialPage: Int = 0,
    val initialScrollOffset: Int = 0,
    val readerModeSetting: MangaReaderMode = MangaReaderMode.AUTO,
    val pagedRtl: Boolean = false
) {
    val resolvedMode: MangaReaderMode
        get() = readerModeSetting.resolvedFor(detail?.format ?: MangaFormat.UNKNOWN)
    val chapterCount: Int
        get() = detail?.chapters?.size ?: 0
}

@HiltViewModel
class MangaReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mangaRepo: MangaRepository,
    private val profileRepo: ProfileRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    private val encodedMangaKey: String = savedStateHandle.get<String>("mangaKey").orEmpty()
    private val encodedChapterKey: String = savedStateHandle.get<String>("chapterKey").orEmpty()
    val mangaKey: String = MangaKeyCodec.decode(encodedMangaKey) ?: encodedMangaKey
    private val initialChapterSourceId: String = MangaKeyCodec.decode(encodedChapterKey) ?: encodedChapterKey
    private val providerId: String = mangaKey.substringBefore(':', "")
    private val sourceId: String = mangaKey.substringAfter(':', "")

    private val _uiState = MutableStateFlow(MangaReaderUiState())
    val uiState: StateFlow<MangaReaderUiState> = _uiState.asStateFlow()

    private var profileId: String = ""
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.settings.collect { settings ->
                _uiState.update {
                    it.copy(
                        readerModeSetting = settings.mangaReaderMode,
                        pagedRtl = settings.mangaPagedRtl
                    )
                }
            }
        }
        loadInitial()
    }

    private fun loadInitial() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            if (providerId.isBlank() || sourceId.isBlank()) {
                _uiState.update { it.copy(isLoading = false, error = "Invalid manga link") }
                return@launch
            }
            val profile = profileRepo.getActiveProfileSnapshot()
            profileId = profile.id
            val settings = prefs.settings.first()
            val allowAdult = settings.allowAdultMangaSources && !profile.isKids
            val preferredLanguage = MangaLanguageCatalog.normalize(
                prefs.getMangaLanguageOverride(profile.id, mangaKey) ?: settings.preferredMangaLanguage
            )
            val placeholder = MangaCard(providerId = providerId, sourceId = sourceId, title = "")
            var detailResult = runCatching { mangaRepo.getDetail(placeholder, allowAdult, preferredLanguage) }
            var detail = detailResult.getOrElse { error ->
                _uiState.update {
                    it.copy(isLoading = false, error = error.message ?: "Could not load manga")
                }
                return@launch
            }
            if (initialChapterSourceId.isNotBlank() &&
                detail.chapters.none { it.sourceId == initialChapterSourceId } &&
                !MangaLanguageCatalog.isAll(preferredLanguage)
            ) {
                detailResult = runCatching { mangaRepo.getDetail(placeholder, allowAdult, MangaLanguageCatalog.ALL) }
                detailResult.getOrNull()?.let { expanded ->
                    if (expanded.chapters.any { it.sourceId == initialChapterSourceId }) {
                        detail = expanded
                    }
                }
            }
            if (detail.chapters.isEmpty()) {
                _uiState.update {
                    it.copy(isLoading = false, detail = detail, error = "No chapters available for this title")
                }
                return@launch
            }
            _uiState.update { it.copy(detail = detail) }
            val startIndex = detail.chapters.indexOfFirst { it.sourceId == initialChapterSourceId }
                .takeIf { it >= 0 }
                ?: 0
            val progress = runCatching { mangaRepo.getProgress(profile.id, mangaKey) }.getOrNull()
            val startChapter = detail.chapters[startIndex]
            val sameChapter = progress?.chapterId == startChapter.sourceId
            loadChapterInternal(
                detail = detail,
                index = startIndex,
                startPage = if (sameChapter) progress?.pageIndex ?: 0 else 0,
                startScroll = if (sameChapter) progress?.scrollOffset ?: 0 else 0,
                saveAfterLoad = true
            )
        }
    }

    private suspend fun loadChapterInternal(
        detail: MangaDetail,
        index: Int,
        startPage: Int,
        startScroll: Int,
        saveAfterLoad: Boolean
    ) {
        val chapter = detail.chapters.getOrNull(index) ?: return
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                chapter = chapter,
                chapterIndex = index,
                hasPrev = index > 0,
                hasNext = index < detail.chapters.lastIndex,
                pages = emptyList(),
                initialPage = startPage.coerceAtLeast(0),
                initialScrollOffset = startScroll.coerceAtLeast(0)
            )
        }
        runCatching { mangaRepo.getPages(chapter) }.fold(
            onSuccess = { result ->
                val safePage = if (result.pages.isEmpty()) 0
                else startPage.coerceIn(0, result.pages.lastIndex)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = null,
                        detail = detail,
                        chapter = result.chapter,
                        pages = result.pages,
                        chapterIndex = index,
                        hasPrev = index > 0,
                        hasNext = index < detail.chapters.lastIndex,
                        initialPage = safePage,
                        initialScrollOffset = startScroll.coerceAtLeast(0)
                    )
                }
                if (result.pages.isEmpty()) {
                    _uiState.update { it.copy(error = "This chapter has no pages") }
                    return@fold
                }
                if (saveAfterLoad) {
                    saveProgressNow(result.chapter, safePage, startScroll, result.pages.size)
                }
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "Could not load chapter pages"
                    )
                }
            }
        )
    }

    fun retry() {
        val state = _uiState.value
        if (state.detail == null) {
            loadInitial()
        } else {
            loadJob?.cancel()
            loadJob = viewModelScope.launch {
                val detail = state.detail
                loadChapterInternal(
                    detail = detail,
                    index = state.chapterIndex.coerceAtLeast(0),
                    startPage = state.initialPage,
                    startScroll = state.initialScrollOffset,
                    saveAfterLoad = state.pages.isNotEmpty()
                )
            }
        }
    }

    fun openAdjacent(delta: Int) {
        val state = _uiState.value
        val detail = state.detail ?: return
        val targetIndex = state.chapterIndex + delta
        if (targetIndex !in detail.chapters.indices) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loadChapterInternal(
                detail = detail,
                index = targetIndex,
                startPage = 0,
                startScroll = 0,
                saveAfterLoad = true
            )
        }
    }

    fun onPageChanged(pageIndex: Int, scrollOffset: Int = 0) {
        val state = _uiState.value
        val detail = state.detail ?: return
        val chapter = state.chapter ?: return
        if (state.pages.isEmpty()) return
        val safePage = pageIndex.coerceIn(0, state.pages.lastIndex)
        val safeOffset = scrollOffset.coerceAtLeast(0)
        _uiState.update {
            if (it.initialPage == safePage && it.initialScrollOffset == safeOffset) it
            else it.copy(initialPage = safePage, initialScrollOffset = safeOffset)
        }
        viewModelScope.launch {
            saveProgressNow(chapter, safePage, safeOffset, state.pages.size, detail = detail)
        }
    }

    private suspend fun saveProgressNow(
        chapter: MangaChapter,
        pageIndex: Int,
        scrollOffset: Int,
        pageCount: Int,
        detail: MangaDetail? = _uiState.value.detail
    ) {
        val activeDetail = detail ?: return
        val activeProfile = profileId.ifBlank {
            profileRepo.getActiveProfileSnapshot().id.also { profileId = it }
        }
        runCatching {
            mangaRepo.saveProgress(
                profileId = activeProfile,
                manga = activeDetail.card,
                chapter = chapter,
                pageIndex = pageIndex,
                scrollOffset = scrollOffset,
                pageCount = pageCount
            )
        }
    }

    fun toggleReaderMode() {
        val next = if (_uiState.value.resolvedMode == MangaReaderMode.VERTICAL) {
            MangaReaderMode.PAGED
        } else {
            MangaReaderMode.VERTICAL
        }
        _uiState.update { it.copy(readerModeSetting = next) }
        viewModelScope.launch {
            prefs.updateSettings { it.copy(mangaReaderMode = next) }
        }
    }

    fun togglePagedRtl() {
        val next = !_uiState.value.pagedRtl
        _uiState.update { it.copy(pagedRtl = next) }
        viewModelScope.launch {
            prefs.updateSettings { it.copy(mangaPagedRtl = next) }
        }
    }
}
