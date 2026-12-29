package com.zenflix.core.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.CatalogRepository
import com.zenflix.core.data.ProfileRepository
import com.zenflix.core.data.UserDataRepository
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.HomeFeed
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    val isRefreshing: Boolean = false,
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
    private val freshRailsState = MutableStateFlow<List<HomeRail>>(emptyList())
    private val personalRailsState = MutableStateFlow<List<HomeRail>>(emptyList())
    private val loadingState = MutableStateFlow(true)
    private val refreshingState = MutableStateFlow(false)
    private val errorState = MutableStateFlow<String?>(null)
    @Volatile private var lastRefreshedAtMs: Long = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    private val continueWatchingFlow = profileRepo.activeProfile.flatMapLatest { profile ->
        userDataRepo.observeContinueWatching(profile.id)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        profileRepo.activeProfile,
        prefs.settings,
        continueWatchingFlow,
        feedState,
        freshRailsState,
        personalRailsState,
        loadingState,
        refreshingState,
        errorState
    ) { values ->
        val profile = values[0] as UserProfile
        val settings = values[1] as com.zenflix.core.model.PlayerSettingsPrefs
        @Suppress("UNCHECKED_CAST")
        val cw = values[2] as List<WatchProgress>
        val feed = values[3] as HomeFeed?
        @Suppress("UNCHECKED_CAST")
        val freshRails = values[4] as List<HomeRail>
        @Suppress("UNCHECKED_CAST")
        val personal = values[5] as List<HomeRail>
        val loading = values[6] as Boolean
        val refreshing = values[7] as Boolean
        val err = values[8] as String?

        val filteredCw = if (profile.isKids) {
            cw.filter { entry ->
                val age = entry.titleSnapshot?.age ?: 0
                age in 1..(profile.kidMaxAge ?: 0)
            }
        } else {
            cw
        }
        val allowAdultAnime = settings.allowAdultAnimeSources && !profile.isKids
        val cwIds = filteredCw.mapTo(HashSet()) { it.titleId }
        val curatedHero = catalogRepo.filterForProfile(feed?.heroItems.orEmpty(), profile, allowAdultAnime)
        val filteredFresh = freshRails.mapNotNull { rail ->
            val items = catalogRepo.filterForProfile(rail.items, profile, allowAdultAnime)
            if (items.isEmpty()) null else rail.copy(items = items)
        }
        val filteredCuratedRails = feed?.rails.orEmpty().mapNotNull { rail ->
            val items = catalogRepo.filterForProfile(rail.items, profile, allowAdultAnime)
            if (items.isEmpty()) null else rail.copy(items = items)
        }
        val mergedRails = mergeHomeRails(filteredFresh, filteredCuratedRails)
        val filteredPersonal = personal.mapNotNull { rail ->
            val items = catalogRepo.filterForProfile(rail.items, profile, allowAdultAnime)
            if (items.isEmpty()) null else rail.copy(items = items)
        }
        val freshHero = buildDailyHeroList(
            curatedHero = curatedHero,
            freshRails = filteredFresh,
            continueWatchingIds = cwIds
        )

        HomeUiState(
            isLoading = loading && feed == null,
            isRefreshing = refreshing,
            error = err,
            activeProfile = profile,
            isLiteMode = deviceProfiler.shouldUseLiteEffects(settings.liteGraphicsMode),
            heroItems = freshHero,
            continueWatching = filteredCw,
            rails = mergedRails,
            personalRails = filteredPersonal,
            spotlight = feed?.spotlight?.let { s ->
                catalogRepo.filterForProfile(listOf(s), profile, allowAdultAnime).firstOrNull()
            },
            genres = feed?.genres.orEmpty()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        loadHome()
        viewModelScope.launch { catalogRepo.warmLocalSearchIndex() }
    }

    fun refreshIfStale(nowMs: Long = System.currentTimeMillis()) {
        val last = lastRefreshedAtMs
        if (last > 0L && nowMs - last >= STALE_REFRESH_MS && !loadingState.value && !refreshingState.value) {
            loadHome(isUserRefresh = true)
        }
    }

    fun loadHome(isUserRefresh: Boolean = false) {
        viewModelScope.launch {
            if (isUserRefresh && feedState.value != null) {
                refreshingState.value = true
            } else {
                loadingState.value = true
            }
            errorState.value = null
            if (feedState.value == null) {
                catalogRepo.getCachedHomeFeed()?.let { cached ->
                    feedState.value = cached
                }
            }
            coroutineScope {
                val mainFeedJob = async {
                    runCatching { catalogRepo.refreshHomeFeed() }
                }
                val newReleasesJob = async {
                    runCatching {
                        catalogRepo.browse(BrowseFilter(sort = "new", playableOnly = true), offset = 0, size = 20).items
                    }.getOrDefault(emptyList())
                }
                val newAnimeJob = async {
                    val ratedNew = runCatching {
                        catalogRepo.browse(
                            BrowseFilter(cat = "anime", sort = "new", minRating = "6", playableOnly = false),
                            offset = 0,
                            size = 40
                        ).items
                    }.getOrDefault(emptyList())
                    if (ratedNew.isNotEmpty()) {
                        ratedNew
                    } else {
                        runCatching {
                            catalogRepo.browse(BrowseFilter(cat = "anime", sort = "new", playableOnly = false), offset = 0, size = 40).items
                        }.getOrDefault(emptyList())
                    }
                }
                val topAnimeJob = async {
                    runCatching {
                        catalogRepo.browse(BrowseFilter(cat = "anime", sort = "popular", playableOnly = false), offset = 0, size = 12).items
                    }.getOrDefault(emptyList())
                }

                val feedRes = mainFeedJob.await()
                val newReleases = newReleasesJob.await()
                val newAnime = newAnimeJob.await()
                val topAnime = topAnimeJob.await()

                val builtFreshRails = buildList {
                    if (newReleases.isNotEmpty()) {
                        add(HomeRail(id = "r-new-releases", title = "Latest Releases", items = newReleases))
                    }
                    if (newAnime.isNotEmpty()) {
                        add(HomeRail(id = "r-new-anime", title = "New & Airing Anime", items = newAnime))
                    } else if (topAnime.isNotEmpty()) {
                        add(HomeRail(id = "r-new-anime", title = "Featured Anime", items = topAnime))
                    }
                }
                if (builtFreshRails.isNotEmpty()) {
                    freshRailsState.value = builtFreshRails
                }

                feedRes.onSuccess { fresh ->
                    feedState.value = fresh
                    lastRefreshedAtMs = System.currentTimeMillis()
                    loadingState.value = false
                    refreshingState.value = false
                }.onFailure { e ->
                    loadingState.value = false
                    refreshingState.value = false
                    if (feedState.value == null) {
                        errorState.value = e.message ?: "Unable to load catalog"
                    }
                }
            }
            refreshPersonalRails()
        }
    }

    internal companion object {
        private const val DAY_MS = 24L * 3600_000L
        private const val STALE_REFRESH_MS = 2L * 3600_000L
        private const val MAX_HERO_ITEMS = 10

        internal fun buildDailyHeroList(
            curatedHero: List<TitleCard>,
            freshRails: List<HomeRail>,
            continueWatchingIds: Set<String>,
            dayBucket: Long = System.currentTimeMillis() / DAY_MS
        ): List<TitleCard> {
            val freshCandidates = freshRails.flatMap { it.items }
                .filter { it.backdrop != null || it.poster != null }
                .take(8)
            val pool = (curatedHero + freshCandidates)
                .distinctBy { it.id }
                .sortedWith(
                    compareBy<TitleCard>(
                        { it.id in continueWatchingIds },
                        { it.backdrop == null }
                    )
                )
            if (pool.size <= 1) return pool
            val rotatePoolSize = minOf(pool.size, MAX_HERO_ITEMS)
            val head = pool.take(rotatePoolSize)
            val shift = ((dayBucket % rotatePoolSize) + rotatePoolSize).toInt() % rotatePoolSize
            return if (shift == 0) head else head.drop(shift) + head.take(shift)
        }

        internal fun mergeHomeRails(
            freshRails: List<HomeRail>,
            curatedRails: List<HomeRail>
        ): List<HomeRail> {
            if (freshRails.isEmpty()) return curatedRails
            if (curatedRails.isEmpty()) return freshRails
            val freshIds = freshRails.mapTo(HashSet()) { it.id }
            return freshRails + curatedRails.filterNot { it.id in freshIds }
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
