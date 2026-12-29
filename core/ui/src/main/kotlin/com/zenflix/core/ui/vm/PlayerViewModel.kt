package com.zenflix.core.ui.vm

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.CaptionStylePrefs
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.NextUpResponse
import com.zenflix.core.model.PlaybackBookmark
import com.zenflix.core.model.ShowPlaybackPref
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleDataJson
import com.zenflix.core.player.AudioTrackOption
import com.zenflix.core.player.PlaybackSourceResolver
import com.zenflix.core.player.PlayerRuntimeState
import com.zenflix.core.player.ResolvedPlayableSource
import com.zenflix.core.player.SourceKind
import com.zenflix.core.player.VideoQualityOption
import com.zenflix.core.player.ZenflixPlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class PlayerScreenUiState(
    val isResolving: Boolean = true,
    val titleData: TitleDataJson? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val sources: List<ResolvedPlayableSource> = emptyList(),
    val activeSource: ResolvedPlayableSource? = null,
    val subtitles: List<SubtitleTrackDto> = emptyList(),
    val selectedPrimarySub: SubtitleTrackDto? = null,
    val selectedSecondarySub: SubtitleTrackDto? = null,
    val subtitleDelayMs: Long = 0L,
    val captionStyle: CaptionStylePrefs = CaptionStylePrefs(),
    val bookmarks: List<PlaybackBookmark> = emptyList(),
    val nextEpisode: Pair<Int, EpisodeItem>? = null,
    val nextUpRecommendation: NextUpResponse? = null,
    val runtime: PlayerRuntimeState = PlayerRuntimeState(),
    val error: String? = null
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalogRepo: CatalogRepository,
    private val sourceResolver: PlaybackSourceResolver,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository,
    private val prefs: ZenflixPrefs,
    val playerController: ZenflixPlayerController
) : ViewModel() {

    private val initialTitleId: String = checkNotNull(savedStateHandle["titleId"])
    private val initialSeason: Int? = savedStateHandle.get<Int>("season")?.takeIf { it > 0 }
    private val initialEpisode: Int? = savedStateHandle.get<Int>("episode")?.takeIf { it > 0 }

    private val resolvingState = MutableStateFlow(true)
    private val titleDataState = MutableStateFlow<TitleDataJson?>(null)
    private val seasonState = MutableStateFlow(initialSeason)
    private val episodeState = MutableStateFlow(initialEpisode)
    private val sourcesState = MutableStateFlow<List<ResolvedPlayableSource>>(emptyList())
    private val activeSourceState = MutableStateFlow<ResolvedPlayableSource?>(null)
    private val subtitlesState = MutableStateFlow<List<SubtitleTrackDto>>(emptyList())
    private val primarySubState = MutableStateFlow<SubtitleTrackDto?>(null)
    private val secondarySubState = MutableStateFlow<SubtitleTrackDto?>(null)
    private val delayState = MutableStateFlow(0L)
    private val bookmarksState = MutableStateFlow<List<PlaybackBookmark>>(emptyList())
    private val nextUpState = MutableStateFlow<NextUpResponse?>(null)
    private val errorState = MutableStateFlow<String?>(null)

    private var loadEpisodeJob: Job? = null
    private var bookmarksJob: Job? = null
    private var currentSkips: List<SkipSegment> = emptyList()

    val uiState: StateFlow<PlayerScreenUiState> = combine(
        resolvingState,
        titleDataState,
        seasonState,
        episodeState,
        sourcesState,
        activeSourceState,
        subtitlesState,
        primarySubState,
        secondarySubState,
        delayState,
        prefs.settings,
        bookmarksState,
        nextUpState,
        playerController.state,
        errorState
    ) { values ->
        val resolving = values[0] as Boolean
        val tData = values[1] as TitleDataJson?
        val s = values[2] as Int?
        val e = values[3] as Int?
        @Suppress("UNCHECKED_CAST")
        val sources = values[4] as List<ResolvedPlayableSource>
        val activeSrc = values[5] as ResolvedPlayableSource?
        @Suppress("UNCHECKED_CAST")
        val subs = values[6] as List<SubtitleTrackDto>
        val priSub = values[7] as SubtitleTrackDto?
        val secSub = values[8] as SubtitleTrackDto?
        val delayMs = values[9] as Long
        val settings = values[10] as com.zenflix.core.model.PlayerSettingsPrefs
        @Suppress("UNCHECKED_CAST")
        val bookmarks = values[11] as List<PlaybackBookmark>
        val nextUp = values[12] as NextUpResponse?
        val runtime = values[13] as PlayerRuntimeState
        val err = values[14] as String?

        PlayerScreenUiState(
            isResolving = resolving,
            titleData = tData,
            season = s,
            episode = e,
            sources = sources,
            activeSource = activeSrc,
            subtitles = subs,
            selectedPrimarySub = priSub,
            selectedSecondarySub = secSub,
            subtitleDelayMs = delayMs,
            captionStyle = settings.captionStyle,
            bookmarks = bookmarks,
            nextEpisode = findNextEpisode(tData, s, e),
            nextUpRecommendation = nextUp,
            runtime = runtime,
            error = err ?: runtime.errorMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerScreenUiState())

    init {
        playerController.onProgressHeartbeat = { pos, dur ->
            saveProgress(pos, dur, recordHistory = false)
        }
        playerController.onPlaybackEnded = {
            val dur = playerController.state.value.durationMs
            if (dur > 0L) saveProgress(dur, dur, recordHistory = true)
            fetchPostPlayNextUp()
        }
        loadEpisode(initialSeason, initialEpisode)
    }

    fun loadEpisode(season: Int?, episode: Int?) {
        loadEpisodeJob?.cancel()
        loadEpisodeJob = viewModelScope.launch {
            resolvingState.value = true
            errorState.value = null
            seasonState.value = season
            episodeState.value = episode

            val profile = profileRepo.getActiveProfileSnapshot()
            val settings = prefs.settings.first()
            val showPref = userDataRepo.getShowPref(profile.id, initialTitleId)

            val tData = titleDataState.value ?: runCatching {
                catalogRepo.getTitleDetail(initialTitleId).data
            }.getOrNull()
            titleDataState.value = tData

            val epKey = if (season != null && episode != null) "s${season}e${episode}" else "m"
            val resumeMs = userDataRepo.getSavedPositionMs(profile.id, initialTitleId, epKey)

            delayState.value = showPref?.subtitleDelayMs ?: 0L
            playerController.setSubtitleDelay(delayState.value)

            bookmarksJob?.cancel()
            bookmarksJob = viewModelScope.launch {
                userDataRepo.observeBookmarks(profile.id, initialTitleId, epKey).collect {
                    bookmarksState.value = it
                }
            }

            runCatching {
                sourceResolver.resolve(
                    titleId = initialTitleId,
                    season = season,
                    episode = episode,
                    preferDubForAnime = settings.preferDubForAnime,
                    preferredSubLang = showPref?.preferredSubLang ?: settings.defaultSubLang,
                    isSeries = tData?.row?.isSeries == true
                )
            }.onSuccess { bundle ->
                currentSkips = bundle.skips
                sourcesState.value = bundle.sources
                subtitlesState.value = bundle.subtitles

                val preferredSrc = showPref?.preferredServerName?.let { name ->
                    bundle.sources.firstOrNull { it.label == name }
                } ?: bundle.defaultSource

                activeSourceState.value = preferredSrc
                resolvingState.value = false

                // Load preferred subtitle track automatically
                val targetSubLang = showPref?.preferredSubLang ?: settings.defaultSubLang
                if (targetSubLang != "off") {
                    val matchSub = bundle.subtitles.firstOrNull {
                        it.language.equals(targetSubLang, ignoreCase = true) && !it.sdh
                    } ?: bundle.subtitles.firstOrNull {
                        it.language.equals(targetSubLang, ignoreCase = true)
                    }
                    if (matchSub != null) {
                        selectPrimarySubtitle(matchSub)
                    }
                }

                if (preferredSrc != null && preferredSrc.kind != SourceKind.EMBED_WEB) {
                    playerController.playSource(
                        source = preferredSrc,
                        resumePositionMs = resumeMs,
                        skips = bundle.skips,
                        autoSkipIntro = settings.autoSkipIntro,
                        autoSkipCredits = settings.autoSkipCredits
                    )
                    playerController.setSpeed(showPref?.playbackRate ?: settings.defaultSpeed)
                    playerController.setAspectMode(showPref?.aspectMode ?: settings.defaultAspectMode)
                } else if (preferredSrc == null) {
                    errorState.value = "No playable sources found for this title."
                }
            }.onFailure { e ->
                resolvingState.value = false
                errorState.value = e.message ?: "Failed to load stream"
            }
        }
    }

    fun selectSource(source: ResolvedPlayableSource) {
        applySourceSelection(source, preferredLabel = source.label)
    }

    private fun applySourceSelection(source: ResolvedPlayableSource, preferredLabel: String) {
        val resumePos = playerController.state.value.positionMs
        activeSourceState.value = source
        if (source.kind == SourceKind.EMBED_WEB) {
            playerController.clearMediaSession()
            playerController.pause()
        } else {
            viewModelScope.launch {
                val settings = prefs.settings.first()
                playerController.playSource(
                    source = source,
                    resumePositionMs = resumePos,
                    skips = currentSkips,
                    autoSkipIntro = settings.autoSkipIntro,
                    autoSkipCredits = settings.autoSkipCredits
                )
            }
        }
        saveShowPref { it.copy(preferredServerName = preferredLabel) }
    }

    fun promoteSniffedStream(url: String, referer: String? = null, isHls: Boolean = true) {
        val current = activeSourceState.value
        if (current?.kind != SourceKind.EMBED_WEB) return
        val existing = sourcesState.value.firstOrNull { it.url == url && it.kind == SourceKind.NATIVE_HLS }
        if (existing != null) {
            applySourceSelection(existing, preferredLabel = current.label)
            return
        }
        val nativeSource = ResolvedPlayableSource(
            id = "sniffed_${System.currentTimeMillis()}",
            label = "${current.label} (Native)",
            kind = SourceKind.NATIVE_HLS,
            url = url,
            lang = current.lang,
            qualityLabel = current.qualityLabel.ifBlank { "HD" },
            requestReferer = referer,
            propagateStreamToken = referer != null,
            mimeType = if (isHls) ResolvedPlayableSource.MIME_TYPE_HLS else null
        )
        sourcesState.value = listOf(nativeSource) + sourcesState.value
        // Automatically switch out of WebView to pure ad-free native Media3 playback.
        // Keep the original source label as the show preference so the next episode
        // still prefers the provider instead of an unsynthesized "(Native)" label.
        applySourceSelection(nativeSource, preferredLabel = current.label)
    }

    fun selectPrimarySubtitle(track: SubtitleTrackDto?) {
        primarySubState.value = track
        playerController.loadPrimarySubtitle(track)
        saveShowPref { it.copy(preferredSubLang = track?.language ?: "off") }
    }

    fun selectSecondarySubtitle(track: SubtitleTrackDto?) {
        secondarySubState.value = track
        playerController.loadSecondarySubtitle(track)
        saveShowPref { it.copy(preferredSecondarySubLang = track?.language) }
    }

    fun loadLocalSubtitleText(rawText: String, label: String = "Local file") {
        primarySubState.value = SubtitleTrackDto(language = "local", label = label, src = "")
        playerController.loadPrimarySubtitleFromText(rawText)
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        val next = (delayState.value + deltaMs).coerceIn(-15_000L, 15_000L)
        delayState.value = next
        playerController.setSubtitleDelay(next)
        saveShowPref { it.copy(subtitleDelayMs = next) }
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        playerController.selectAudioTrack(option)
        saveShowPref { it.copy(preferredAudioLang = option.language) }
    }

    fun selectVideoQuality(option: VideoQualityOption?) {
        playerController.selectVideoQuality(option)
    }

    fun setSpeed(speed: Float) {
        playerController.setSpeed(speed)
        saveShowPref { it.copy(playbackRate = speed) }
    }

    fun setAspectMode(mode: AspectMode) {
        playerController.setAspectMode(mode)
        saveShowPref { it.copy(aspectMode = mode) }
    }

    fun updateCaptionStyle(transform: (CaptionStylePrefs) -> CaptionStylePrefs) {
        viewModelScope.launch {
            prefs.updateSettings { it.copy(captionStyle = transform(it.captionStyle)) }
        }
    }

    fun addBookmarkHere() {
        val pos = playerController.state.value.positionMs
        val s = seasonState.value
        val e = episodeState.value
        val epKey = if (s != null && e != null) "s${s}e${e}" else "m"
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            userDataRepo.addBookmark(profile.id, initialTitleId, epKey, pos)
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { userDataRepo.deleteBookmark(id) }
    }

    fun playNextEpisodeIfAvailable(): Boolean {
        val next = uiState.value.nextEpisode ?: return false
        loadEpisode(next.first, next.second.number)
        return true
    }

    fun persistProgressOnExit() {
        val state = playerController.state.value
        if (state.durationMs > 0L) {
            saveProgress(state.positionMs, state.durationMs, recordHistory = true)
        }
    }

    private fun saveProgress(posMs: Long, durMs: Long, recordHistory: Boolean) {
        val card = titleDataState.value?.row ?: TitleCard(id = initialTitleId, title = initialTitleId)
        val s = seasonState.value
        val e = episodeState.value
        val epKey = if (s != null && e != null) "s${s}e${e}" else "m"
        viewModelScope.launch {
            withContext(NonCancellable) {
                val profile = profileRepo.getActiveProfileSnapshot()
                userDataRepo.savePlaybackProgress(profile.id, card, epKey, posMs, durMs, recordHistory)
            }
        }
    }

    private fun saveShowPref(transform: (ShowPlaybackPref) -> ShowPlaybackPref) {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val cur = userDataRepo.getShowPref(profile.id, initialTitleId)
                ?: ShowPlaybackPref(profile.id, initialTitleId)
            userDataRepo.saveShowPref(transform(cur))
        }
    }

    private fun fetchPostPlayNextUp() {
        if (uiState.value.nextEpisode != null) return
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            runCatching { catalogRepo.getNextUp(initialTitleId, profile) }
                .onSuccess { nextUpState.value = it }
        }
    }

    private fun findNextEpisode(
        tData: TitleDataJson?,
        season: Int?,
        episode: Int?
    ): Pair<Int, EpisodeItem>? {
        if (tData == null || season == null || episode == null) return null
        val all = tData.seasons.flatMap { s -> s.eps.map { s.number to it } }
        val idx = all.indexOfFirst { it.first == season && it.second.number == episode }
        return if (idx >= 0) all.getOrNull(idx + 1) else null
    }

    override fun onCleared() {
        persistProgressOnExit()
        playerController.release()
        super.onCleared()
    }
}
