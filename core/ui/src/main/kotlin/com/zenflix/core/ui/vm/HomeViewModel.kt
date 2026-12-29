package com.zenflix.core.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.HomeFeed
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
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

data class HomeUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val activeProfile: UserProfile = UserProfile("main", "Me", 357),
    val isLiteMode: Boolean = false,
    val heroItems: List<TitleCard> = emptyList(),
    val continueWatching: List<WatchProgress> = emptyList(),
    val rails: List<HomeRail> = emptyList(),
    val personalRails: List<HomeRail> = emptyList(),
    val spotlight: TitleCard? = null,
    val genres: List<String> = emptyList()
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepo: CatalogRepository,
    private val profileRepo: ProfileRepository,
    private val userDataRepo: UserDataRepository,
    private val prefs: ZenflixPrefs,
    private val deviceProfiler: DeviceProfiler
) : ViewModel() {

    private val feedState = MutableStateFlow<HomeFeed?>(null)
    private val personalRailsState = MutableStateFlow<List<HomeRail>>(emptyList())
    private val loadingState = MutableStateFlow(true)
    private val errorState = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val continueWatchingFlow = profileRepo.activeProfile.flatMapLatest { profile ->
        userDataRepo.observeContinueWatching(profile.id)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        profileRepo.activeProfile,
        prefs.settings,
        continueWatchingFlow,
        feedState,
        personalRailsState,
        loadingState,
        errorState
    ) { values ->
        val profile = values[0] as UserProfile
        val settings = values[1] as com.zenflix.core.model.PlayerSettingsPrefs
        @Suppress("UNCHECKED_CAST")
        val cw = values[2] as List<WatchProgress>
        val feed = values[3] as HomeFeed?
        @Suppress("UNCHECKED_CAST")
        val personal = values[4] as List<HomeRail>
        val loading = values[5] as Boolean
        val err = values[6] as String?

        val filteredHero = catalogRepo.filterForProfile(feed?.heroItems.orEmpty(), profile)
        val filteredRails = feed?.rails.orEmpty().mapNotNull { rail ->
            val items = catalogRepo.filterForProfile(rail.items, profile)
            if (items.isEmpty()) null else rail.copy(items = items)
        }
        val filteredPersonal = personal.mapNotNull { rail ->
            val items = catalogRepo.filterForProfile(rail.items, profile)
            if (items.isEmpty()) null else rail.copy(items = items)
        }
        val filteredCw = if (profile.isKids) {
            cw.filter { entry ->
                val age = entry.titleSnapshot?.age ?: 0
                age in 1..(profile.kidMaxAge ?: 0)
            }
        } else {
            cw
        }

        HomeUiState(
            isLoading = loading && feed == null,
            error = err,
            activeProfile = profile,
            isLiteMode = deviceProfiler.shouldUseLiteEffects(settings.liteGraphicsMode),
            heroItems = filteredHero,
            continueWatching = filteredCw,
            rails = filteredRails,
            personalRails = filteredPersonal,
            spotlight = feed?.spotlight?.let { s ->
                catalogRepo.filterForProfile(listOf(s), profile).firstOrNull()
            },
            genres = feed?.genres.orEmpty()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        loadHome()
        viewModelScope.launch { catalogRepo.warmLocalSearchIndex() }
    }

    fun loadHome() {
        viewModelScope.launch {
            loadingState.value = true
            errorState.value = null
            catalogRepo.getCachedHomeFeed()?.let { cached ->
                feedState.value = cached
            }
            runCatching { catalogRepo.refreshHomeFeed() }
                .onSuccess { fresh ->
                    feedState.value = fresh
                    loadingState.value = false
                }
                .onFailure { e ->
                    loadingState.value = false
                    if (feedState.value == null) {
                        errorState.value = e.message ?: "Unable to load catalog"
                    }
                }
            refreshPersonalRails()
        }
    }

    fun refreshPersonalRails() {
        viewModelScope.launch {
            val profile = profileRepo.getActiveProfileSnapshot()
            val seeds = userDataRepo.getTasteSeeds(profile.id)
            if (seeds.isEmpty()) {
                personalRailsState.value = emptyList()
                return@launch
            }
            runCatching { catalogRepo.getRecommendations(seeds) }.onSuccess { like ->
                val combined = (like.movie.take(12) + like.tv.take(12))
                    .distinctBy { it.id }
                    .take(20)
                val rails = mutableListOf<HomeRail>()
                if (combined.isNotEmpty()) {
                    rails.add(HomeRail(id = "r-foryou", title = "For You", items = combined))
                }
                val lastSeed = seeds.firstOrNull()?.first
                if (lastSeed != null) {
                    runCatching { catalogRepo.getRecommendations(listOf(lastSeed to 2)) }.onSuccess { because ->
                        val items = (because.movie + because.tv).distinctBy { it.id }.take(18)
                        if (items.isNotEmpty()) {
                            rails.add(HomeRail(id = "r-because", title = "Because you watched", items = items))
                        }
                    }
                }
                personalRailsState.value = rails
            }
        }
    }
}
