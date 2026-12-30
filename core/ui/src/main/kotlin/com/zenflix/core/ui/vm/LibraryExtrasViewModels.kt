package com.zenflix.core.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.DownloadRepository
import com.zenflix.core.data.MangaRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.data.WatchHistoryEntry
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.CustomList
import com.zenflix.core.model.DownloadItem
import com.zenflix.core.model.FranchiseDetail
import com.zenflix.core.model.FranchiseSummary
import com.zenflix.core.model.LibraryEntry
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaProgress
import com.zenflix.core.model.MangaSavedItem
import com.zenflix.core.model.PlayerSettingsPrefs
import com.zenflix.core.model.ScheduleEntry
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleReviewRating
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val profiles: List<UserProfile> = emptyList(),
    val activeProfile: UserProfile = UserProfile("main", "Me", 357),
    val libraryItems: List<LibraryEntry> = emptyList(),
    val continueWatching: List<WatchProgress> = emptyList(),
    val customLists: List<CustomList> = emptyList(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val ratings: List<TitleReviewRating> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val mangaProgress: List<MangaProgress> = emptyList(),
    val savedManga: List<MangaSavedItem> = emptyList(),
    val settings: PlayerSettingsPrefs = PlayerSettingsPrefs(),
    val statusMessage: String? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository,
    private val downloadRepo: DownloadRepository,
    private val mangaRepo: MangaRepository,
    private val prefs: ZenflixPrefs
) : ViewModel() {

    private val messageState = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val profileDataFlow = profileRepo.activeProfile.flatMapLatest { profile ->
        val videoFlow = combine(
            userDataRepo.observeLibrary(profile.id),
            userDataRepo.observeContinueWatching(profile.id),
            userDataRepo.observeCustomLists(profile.id),
            userDataRepo.observeHistory(profile.id),
            userDataRepo.observeAllRatings(profile.id)
        ) { lib, cw, lists, hist, ratings ->
            VideoDataTuple(lib, cw, lists, hist, ratings)
        }
        combine(
            videoFlow,
            mangaRepo.observeProgress(profile.id),
            mangaRepo.observeSaved(profile.id)
        ) { video, mangaProg, mangaSaved ->
            ProfileDataTuple(
                library = video.library,
                continueWatching = video.continueWatching,
                lists = video.lists,
                history = video.history,
                ratings = video.ratings,
                mangaProgress = mangaProg,
                savedManga = mangaSaved
            )
        }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        profileRepo.profiles,
        profileRepo.activeProfile,
        profileDataFlow,
        downloadRepo.observeDownloads(),
        prefs.settings,
        messageState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profiles = values[0] as List<UserProfile>
        val active = values[1] as UserProfile
        val tuple = values[2] as ProfileDataTuple
        @Suppress("UNCHECKED_CAST")
        val downloads = values[3] as List<DownloadItem>
        val settings = values[4] as PlayerSettingsPrefs
        val msg = values[5] as String?

        LibraryUiState(
            profiles = profiles,
            activeProfile = active,
            libraryItems = tuple.library,
            continueWatching = tuple.continueWatching,
            customLists = tuple.lists,
            history = tuple.history,
            ratings = tuple.ratings,
            downloads = downloads,
            mangaProgress = tuple.mangaProgress,
            savedManga = tuple.savedManga,
            settings = settings,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState())

    fun createProfile(name: String, kidMaxAge: Int?, pin: String?) {
        viewModelScope.launch {
            val created = profileRepo.createProfile(name, kidMaxAge, pin)
            messageState.value = if (created != null) "Created ${created.name}" else "Max 5 profiles reached"
        }
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            profileRepo.switchProfile(profileId)
        }
    }

    suspend fun verifyPin(profileId: String, pin: String): Boolean =
        profileRepo.verifyProfilePin(profileId, pin)

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            val ok = profileRepo.deleteProfile(profileId)
            messageState.value = if (ok) "Profile deleted" else "Cannot delete the only profile"
        }
    }

    fun moveLibraryFolder(title: TitleCard, folder: LibraryFolder) {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            userDataRepo.setLibraryFolder(p.id, title, folder)
        }
    }

    fun removeFromLibrary(titleId: String) {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            userDataRepo.removeFromLibrary(p.id, titleId)
        }
    }

    fun createCustomList(name: String) {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            userDataRepo.createCustomList(p.id, name)
            messageState.value = "Created list \"$name\""
        }
    }

    fun deleteCustomList(listId: String) {
        viewModelScope.launch {
            userDataRepo.deleteCustomList(listId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            userDataRepo.clearHistory(p.id)
            messageState.value = "Watch history cleared"
        }
    }

    fun removeMangaProgress(mangaKey: String) {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            mangaRepo.clearProgress(p.id, mangaKey)
        }
    }

    fun clearMangaHistory() {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            mangaRepo.clearAllProgress(p.id)
            messageState.value = "Comic reading history cleared"
        }
    }

    fun removeSavedManga(mangaKey: String) {
        viewModelScope.launch {
            val p = profileRepo.getActiveProfileSnapshot()
            mangaRepo.removeSaved(p.id, mangaKey)
        }
    }

    fun deleteDownload(downloadId: String) {
        viewModelScope.launch {
            downloadRepo.cancelOrDelete(downloadId)
        }
    }

    fun updateSettings(transform: (PlayerSettingsPrefs) -> PlayerSettingsPrefs) {
        viewModelScope.launch {
            prefs.updateSettings(transform)
        }
    }

    fun setLiteMode(mode: LiteGraphicsMode) {
        updateSettings { it.copy(liteGraphicsMode = mode) }
    }

    suspend fun exportBackupJson(): String = userDataRepo.exportBackupJson()

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            runCatching { userDataRepo.importBackupJson(rawJson) }
                .onSuccess { messageState.value = "Backup restored locally" }
                .onFailure { messageState.value = "Invalid backup file" }
        }
    }

    fun clearMessage() {
        messageState.value = null
    }

    private data class VideoDataTuple(
        val library: List<LibraryEntry>,
        val continueWatching: List<WatchProgress>,
        val lists: List<CustomList>,
        val history: List<WatchHistoryEntry>,
        val ratings: List<TitleReviewRating>
    )

    private data class ProfileDataTuple(
        val library: List<LibraryEntry>,
        val continueWatching: List<WatchProgress>,
        val lists: List<CustomList>,
        val history: List<WatchHistoryEntry>,
        val ratings: List<TitleReviewRating>,
        val mangaProgress: List<MangaProgress>,
        val savedManga: List<MangaSavedItem>
    )
}

data class ScheduleUiState(
    val isLoading: Boolean = true,
    val allEntries: List<ScheduleEntry> = emptyList(),
    val selectedKind: String = "", // "", "episode", "anime", "theatre", "digital"
    val mineOnly: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository
) : ViewModel() {
    private val _state = MutableStateFlow(ScheduleUiState())
    val uiState: StateFlow<ScheduleUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            runCatching { catalogRepo.getSchedule() }
                .onSuccess { list ->
                    _state.update { it.copy(isLoading = false, allEntries = list) }
                }
                .onFailure { e ->
                    _state.update { it.copy(isLoading = false, error = e.message) }
                }
        }
    }

    fun setKind(kind: String) {
        _state.update { it.copy(selectedKind = kind) }
    }

    fun toggleMineOnly() {
        _state.update { it.copy(mineOnly = !it.mineOnly) }
    }
}

data class TonightUiState(
    val mood: String = "",
    val maxMinutes: Int? = 120,
    val picks: List<TitleCard> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class TonightViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository
) : ViewModel() {
    private val _state = MutableStateFlow(TonightUiState())
    val uiState: StateFlow<TonightUiState> = _state.asStateFlow()

    init {
        rollPicks()
    }

    fun setMood(mood: String) {
        _state.update { it.copy(mood = mood) }
        rollPicks()
    }

    fun setMaxMinutes(maxMinutes: Int?) {
        _state.update { it.copy(maxMinutes = maxMinutes) }
        rollPicks()
    }

    fun rollPicks() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            val profile = profileRepo.getActiveProfileSnapshot()
            val seeds = userDataRepo.getTasteSeeds(profile.id, limit = 6)
            runCatching {
                catalogRepo.getTonightPicks(
                    mood = _state.value.mood,
                    maxMinutes = _state.value.maxMinutes,
                    seedIds = seeds,
                    listIds = emptyList()
                )
            }.onSuccess { resp ->
                val filtered = catalogRepo.filterForProfile(resp.items, profile).take(5)
                _state.update { it.copy(isLoading = false, picks = filtered) }
            }.onFailure { e ->
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }
}

data class FranchisesUiState(
    val isLoading: Boolean = true,
    val franchises: List<FranchiseSummary> = emptyList(),
    val selectedDetail: FranchiseDetail? = null,
    val error: String? = null
)

@HiltViewModel
class FranchisesViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository
) : ViewModel() {
    private val _state = MutableStateFlow(FranchisesUiState())
    val uiState: StateFlow<FranchisesUiState> = _state.asStateFlow()

    init {
        loadFranchises()
    }

    fun loadFranchises() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            runCatching { catalogRepo.getFranchises() }
                .onSuccess { list -> _state.update { it.copy(isLoading = false, franchises = list) } }
                .onFailure { e -> _state.update { it.copy(isLoading = false, error = e.message) } }
        }
    }

    fun openFranchise(slug: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val profile = profileRepo.getActiveProfileSnapshot()
            runCatching { catalogRepo.getFranchiseDetail(slug) }
                .onSuccess { detail ->
                    val filtered = detail.copy(titles = catalogRepo.filterForProfile(detail.titles, profile))
                    _state.update { it.copy(isLoading = false, selectedDetail = filtered) }
                }
                .onFailure { e -> _state.update { it.copy(isLoading = false, error = e.message) } }
        }
    }

    fun addAllToLibrary(detail: FranchiseDetail) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            detail.titles.forEach { card ->
                userDataRepo.setLibraryFolder(profile.id, card, LibraryFolder.PLAN)
            }
        }
    }
}
