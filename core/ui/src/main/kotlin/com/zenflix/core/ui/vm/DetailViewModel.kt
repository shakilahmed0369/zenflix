package com.zenflix.core.ui.vm

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.DownloadRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.CustomList
import com.zenflix.core.model.DirectFileEntry
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.LibraryEntry
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.SeasonItem
import com.zenflix.core.model.TitleDetailBundle
import com.zenflix.core.model.TitleReviewRating
import com.zenflix.core.model.WatchProgress
import com.zenflix.core.network.ImageUrlResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SmartPlayTarget(
    val buttonLabel: String,
    val subLabel: String,
    val season: Int?,
    val episode: Int?
)

data class DetailUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val bundle: TitleDetailBundle? = null,
    val selectedSeason: Int = 1,
    val progressMap: Map<String, WatchProgress> = emptyMap(),
    val libraryEntry: LibraryEntry? = null,
    val customLists: List<CustomList> = emptyList(),
    val ratingReview: TitleReviewRating? = null,
    val smartPlay: SmartPlayTarget = SmartPlayTarget("Play", "", null, null),
    val spoilerGuard: Boolean = false,
    val episodeRowsMode: Boolean = false,
    val directFiles: List<DirectFileEntry> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository,
    private val downloadRepo: DownloadRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    val titleId: String = checkNotNull(savedStateHandle["titleId"])

    private val bundleState = MutableStateFlow<TitleDetailBundle?>(null)
    private val loadingState = MutableStateFlow(true)
    private val errorState = MutableStateFlow<String?>(null)
    private val selectedSeasonState = MutableStateFlow(1)
    private val filesState = MutableStateFlow<List<DirectFileEntry>>(emptyList())
    private val filesLoadingState = MutableStateFlow(false)
    private val messageState = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val userTupleFlow = profileRepo.activeProfile.flatMapLatest { profile ->
        combine(
            userDataRepo.observeProgressForTitle(profile.id, titleId),
            userDataRepo.observeLibraryItem(profile.id, titleId),
            userDataRepo.observeCustomLists(profile.id),
            userDataRepo.observeRating(profile.id, titleId)
        ) { progressList, lib, lists, rating ->
            Quad(progressList, lib, lists, rating)
        }
    }

    val uiState: StateFlow<DetailUiState> = combine(
        bundleState,
        loadingState,
        errorState,
        selectedSeasonState,
        userTupleFlow,
        prefs.settings,
        filesState,
        filesLoadingState,
        messageState
    ) { values ->
        val bundle = values[0] as TitleDetailBundle?
        val loading = values[1] as Boolean
        val error = values[2] as String?
        val selSeason = values[3] as Int
        @Suppress("UNCHECKED_CAST")
        val tuple = values[4] as Quad<List<WatchProgress>, LibraryEntry?, List<CustomList>, TitleReviewRating?>
        val settings = values[5] as com.zenflix.core.model.PlayerSettingsPrefs
        @Suppress("UNCHECKED_CAST")
        val files = values[6] as List<DirectFileEntry>
        val filesLoading = values[7] as Boolean
        val msg = values[8] as String?

        val progressMap = tuple.first.associateBy { it.episodeKey }
        val smartPlay = computeSmartPlay(bundle, progressMap)

        DetailUiState(
            isLoading = loading && bundle == null,
            error = error,
            bundle = bundle,
            selectedSeason = selSeason,
            progressMap = progressMap,
            libraryEntry = tuple.second,
            customLists = tuple.third,
            ratingReview = tuple.fourth,
            smartPlay = smartPlay,
            spoilerGuard = settings.spoilerGuardEnabled,
            episodeRowsMode = settings.episodeRowsMode,
            directFiles = files,
            isLoadingFiles = filesLoading,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DetailUiState())

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            loadingState.value = true
            errorState.value = null
            val profile = profileRepo.getActiveProfileSnapshot()
            val showPref = userDataRepo.getShowPref(profile.id, titleId)

            runCatching { catalogRepo.getTitleDetail(titleId) }
                .onSuccess { bundle ->
                    bundleState.value = bundle
                    val firstSeason = bundle.data.seasons.firstOrNull()?.number ?: 1
                    val chosenSeason = showPref?.preferredSeason?.takeIf { s ->
                        bundle.data.seasons.any { it.number == s }
                    } ?: firstSeason
                    selectedSeasonState.value = chosenSeason
                    loadingState.value = false
                }
                .onFailure { e ->
                    loadingState.value = false
                    errorState.value = e.message ?: "Failed to load title details"
                }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        selectedSeasonState.value = seasonNumber
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val existing = userDataRepo.getShowPref(profile.id, titleId)
                ?: com.zenflix.core.model.ShowPlaybackPref(profile.id, titleId)
            userDataRepo.saveShowPref(existing.copy(preferredSeason = seasonNumber))
        }
    }

    fun setLibraryFolder(folder: LibraryFolder?) {
        val card = bundleState.value?.data?.row ?: return
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            if (folder == null) {
                userDataRepo.removeFromLibrary(profile.id, titleId)
                messageState.value = "Removed from Library"
            } else {
                userDataRepo.setLibraryFolder(profile.id, card, folder)
                messageState.value = "Saved to ${folder.label}"
            }
        }
    }

    fun addToCustomList(listId: String) {
        val card = bundleState.value?.data?.row ?: return
        viewModelScope.launch {
            userDataRepo.addToCustomList(listId, card)
            messageState.value = "Added to list"
        }
    }

    fun toggleLike() {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.toggleLike(profile.id, titleId)
        }
    }

    fun saveRatingAndNote(score: Int?, note: String) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.saveRatingAndNote(profile.id, titleId, score, note)
            messageState.value = "Saved rating & note"
        }
    }

    fun toggleEpisodeWatched(season: Int, ep: EpisodeItem) {
        val card = bundleState.value?.data?.row ?: return
        val key = "s${season}e${ep.number}"
        val currentlyDone = uiState.value.progressMap[key]?.isCompleted == true
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.markEpisodeWatched(profile.id, card, key, !currentlyDone)
        }
    }

    fun markSeasonWatched(seasonItem: SeasonItem, watched: Boolean) {
        val card = bundleState.value?.data?.row ?: return
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            seasonItem.eps.forEach { ep ->
                userDataRepo.markEpisodeWatched(profile.id, card, "s${seasonItem.number}e${ep.number}", watched)
            }
        }
    }

    fun toggleSpoilerGuard() {
        viewModelScope.launch {
            prefs.updateSettings { it.copy(spoilerGuardEnabled = !it.spoilerGuardEnabled) }
        }
    }

    fun toggleEpisodeRowsMode() {
        viewModelScope.launch {
            prefs.updateSettings { it.copy(episodeRowsMode = !it.episodeRowsMode) }
        }
    }

    fun loadDirectFiles(dirUrl: String? = null) {
        viewModelScope.launch {
            filesLoadingState.value = true
            runCatching {
                if (dirUrl == null) catalogRepo.getDirectFiles(titleId)
                else catalogRepo.getDirectFilesAtDirectory(dirUrl)
            }.onSuccess { list ->
                filesState.value = list
                filesLoadingState.value = false
            }.onFailure {
                filesLoadingState.value = false
                messageState.value = "Could not load direct files"
            }
        }
    }

    fun downloadDirectFile(entry: DirectFileEntry, episodeKey: String = "m") {
        val card = bundleState.value?.data?.row ?: return
        viewModelScope.launch {
            downloadRepo.enqueueFileDownload(
                titleId = titleId,
                episodeKey = episodeKey,
                titleName = card.title,
                posterUrl = ImageUrlResolver.resolvePoster(card.poster, 240),
                entry = entry
            )
            messageState.value = "Download queued: ${entry.name}"
        }
    }

    fun clearMessage() {
        messageState.value = null
    }

    private fun computeSmartPlay(
        bundle: TitleDetailBundle?,
        progressMap: Map<String, WatchProgress>
    ): SmartPlayTarget {
        val data = bundle?.data ?: return SmartPlayTarget("Play", "", null, null)
        if (!data.row.isSeries || data.seasons.isEmpty()) {
            val prog = progressMap["m"]
            return when {
                prog != null && !prog.isCompleted && prog.positionMs > 10_000L ->
                    SmartPlayTarget("Resume", "${prog.remainingMinutes}m left", null, null)
                prog?.isCompleted == true -> SmartPlayTarget("Play again", "", null, null)
                else -> SmartPlayTarget("Play", "", null, null)
            }
        }

        // Find most recently updated episode in progress
        val latest = progressMap.values.maxByOrNull { it.updatedAt }
        if (latest != null) {
            val parsed = Regex("""s(\d+)e(\d+)""").find(latest.episodeKey)
            val s = parsed?.groupValues?.getOrNull(1)?.toIntOrNull()
            val e = parsed?.groupValues?.getOrNull(2)?.toIntOrNull()
            if (s != null && e != null) {
                if (!latest.isCompleted) {
                    return SmartPlayTarget(
                        buttonLabel = "Resume S$s E$e",
                        subLabel = "${latest.remainingMinutes}m left",
                        season = s,
                        episode = e
                    )
                }
                // Advance to next episode
                val allEps = data.seasons.flatMap { season ->
                    season.eps.map { season.number to it }
                }
                val idx = allEps.indexOfFirst { it.first == s && it.second.number == e }
                val next = allEps.getOrNull(idx + 1)
                if (next != null) {
                    return SmartPlayTarget(
                        buttonLabel = "Play S${next.first} E${next.second.number}",
                        subLabel = "Up next: ${next.second.title}",
                        season = next.first,
                        episode = next.second.number
                    )
                }
            }
        }

        val firstS = data.seasons.first().number
        val firstE = data.seasons.first().eps.firstOrNull()?.number ?: 1
        return SmartPlayTarget("Play S$firstS E$firstE", "", firstS, firstE)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
