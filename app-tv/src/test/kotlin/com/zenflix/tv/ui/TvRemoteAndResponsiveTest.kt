package com.zenflix.tv.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.PlayerSettingsPrefs
import com.zenflix.core.model.SeasonItem
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleDataJson
import com.zenflix.core.model.TitleDetailBundle
import com.zenflix.core.model.UserProfile
import com.zenflix.core.player.PlayerRuntimeState
import com.zenflix.core.player.ResolvedPlayableSource
import com.zenflix.core.player.SourceKind
import com.zenflix.core.player.VideoQualityOption
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.ZenflixTheme
import com.zenflix.core.ui.vm.AppUpdateUiState
import com.zenflix.core.ui.vm.BrowseUiState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.zenflix.core.ui.vm.DetailUiState
import com.zenflix.core.ui.vm.HomeUiState
import com.zenflix.core.ui.vm.LibraryUiState
import com.zenflix.core.ui.vm.PlayerScreenUiState
import com.zenflix.core.ui.vm.SearchFilter
import com.zenflix.core.ui.vm.SearchUiState
import com.zenflix.core.ui.vm.SmartPlayTarget
import com.zenflix.core.ui.vm.TonightUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TvRemoteAndResponsiveTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun configureNonTouchTvMode() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, false)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    private fun SemanticsNodeInteraction.pressRemoteSelect(): SemanticsNodeInteraction {
        performSemanticsAction(SemanticsActions.RequestFocus)
        performKeyInput { pressKey(Key.DirectionCenter) }
        return this
    }

    private fun sampleCard(id: String, title: String, isSeries: Boolean = false) = TitleCard(
        id = id,
        title = title,
        isSeriesFlag = if (isSeries) 1 else 0,
        year = 2025,
        rating = 8.4,
        genres = listOf("Action", "Sci-Fi"),
        uhd = 1,
        isPlayable = 1
    )

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-hdpi") // 24-inch 720p compact TV
    fun tvHome_24inchCompact_dpadNavigatesHeroAndRails() {
        var playedId: String? = null
        var openedId: String? = null
        val hero = sampleCard("tt_hero", "Edge Runner", isSeries = true)
        val railCard = sampleCard("tt_r1", "Neon Skies")

        composeRule.setContent {
            ZenflixTheme(isLiteMode = true) {
                TvHomeContent(
                    state = HomeUiState(
                        isLoading = false,
                        heroItems = listOf(hero),
                        rails = listOf(HomeRail(id = "r1", title = "Trending", items = listOf(railCard)))
                    ),
                    onRetry = {},
                    onOpenTitle = { openedId = it },
                    onPlayTitle = { id, _, _ -> playedId = id }
                )
            }
        }
        composeRule.waitForIdle()

        // Play button receives initial focus inside LazyColumn item and stays visible on 24" compact TV
        composeRule.onNodeWithText("Play").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("More Info").assertIsDisplayed()

        // Press remote Center on Play
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals("tt_hero", playedId)

        // Remote D-pad Right -> More Info, press Center
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText("More Info").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals("tt_hero", openedId)

        // Remote D-pad Down -> Trending rail card
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Neon Skies").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun tvHome_offlineError_focusesRetryButton() {
        var retried = false
        composeRule.setContent {
            ZenflixTheme {
                TvHomeContent(
                    state = HomeUiState(isLoading = false, error = "Network offline"),
                    onRetry = { retried = true },
                    onOpenTitle = {},
                    onPlayTitle = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Network offline").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertIsDisplayed().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertTrue(retried)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi") // 32-inch 1080p TV
    fun tvBrowse_32inch1080p_dpadFiltersPaginationAndSurprise() {
        var loadMoreCalled = false
        var surpriseCalled = false
        var resetCalled = false
        val items = (1..12).map { sampleCard("tt_$it", "Catalog Title $it") }
        var uiState by mutableStateOf(BrowseUiState(items = items, total = 80))

        composeRule.setContent {
            ZenflixTheme {
                TvBrowseContent(
                    state = uiState,
                    onApplyFilter = {},
                    onResetFilters = { resetCalled = true },
                    onLoadMore = { loadMoreCalled = true },
                    onPickSurprise = { surpriseCalled = true },
                    onOpenTitle = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Browse Catalog (80)").assertIsDisplayed()
        composeRule.onNodeWithText("Surprise Me").assertIsDisplayed().pressRemoteSelect()
        assertTrue(surpriseCalled)
        assertTrue(loadMoreCalled)

        // Empty filter recovery on TV
        uiState = BrowseUiState(items = emptyList(), total = 0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Reset Filters").assertIsDisplayed().pressRemoteSelect()
        assertTrue(resetCalled)
    }

    @Test
    fun tvSearch_dpadDownEscapesTextField_andHandlesRecentsAndEmptyFilters() {
        var selectedQuery = ""
        var resetClicked = false
        var uiState by mutableStateOf(SearchUiState(query = ""))

        composeRule.setContent {
            ZenflixTheme {
                TvSearchContent(
                    state = uiState,
                    recentSearches = listOf("Inception", "Interstellar"),
                    onQueryChange = { selectedQuery = it },
                    onUpdateFilter = {},
                    onResetFilters = { resetClicked = true },
                    onOpenTitle = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Pressing D-pad Down from search box escapes directly onto the first filter chip
        composeRule.onNodeWithText("Search movies, TV, anime, cast...").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("All").assertIsFocused()

        composeRule.onNodeWithText("Recent Searches").assertIsDisplayed()
        composeRule.onNodeWithText("Inception").assertIsDisplayed().pressRemoteSelect()
        assertEquals("Inception", selectedQuery)

        // Empty filtered results state offers focusable Reset Filters
        uiState = SearchUiState(
            query = "bat",
            filter = SearchFilter(uhdOnly = true),
            instantResults = listOf(sampleCard("tt1", "Bat"))
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No titles match the active search filters").assertIsDisplayed()
        composeRule.onNodeWithText("Reset Filters").assertIsDisplayed().pressRemoteSelect()
        assertTrue(resetClicked)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-xxxhdpi") // 64-inch 4K TV
    fun tvTonightAndLibrary_64inch4k_moodChipsAndEmptyLibrary() {
        var pickedMood = ""
        var switchedProfile = ""

        composeRule.setContent {
            ZenflixTheme {
                TvTonightAndLibraryContent(
                    tonightState = TonightUiState(mood = "", maxMinutes = 120, picks = emptyList()),
                    libraryState = LibraryUiState(
                        profiles = listOf(
                            UserProfile("main", "Me", 38),
                            UserProfile("kids", "Kids", 120, kidMaxAge = 12)
                        ),
                        activeProfile = UserProfile("main", "Me", 38),
                        libraryItems = emptyList(),
                        settings = PlayerSettingsPrefs(liteGraphicsMode = LiteGraphicsMode.AUTO)
                    ),
                    onSelectMood = { pickedMood = it },
                    onSelectMaxMinutes = {},
                    onRollPicks = {},
                    onSwitchProfile = { switchedProfile = it },
                    onOpenTitle = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Mind-bending").assertIsDisplayed().pressRemoteSelect()
        assertEquals("mind-bending", pickedMood)

        composeRule.onNodeWithText("Kids (Kids)").assertIsDisplayed().pressRemoteSelect()
        assertEquals("kids", switchedProfile)

        composeRule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(2)
        composeRule.onNodeWithText("No saved titles yet — open any title and select Add to Library.")
            .assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("TV Performance Mode").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-xhdpi")
    fun tvSettings_64inch4k_switchesLiteModeAndPreferences() {
        var pickedLite: LiteGraphicsMode? = null
        var dubToggled = false

        composeRule.setContent {
            ZenflixTheme {
                TvSettingsContent(
                    libraryState = LibraryUiState(
                        activeProfile = UserProfile("main", "Me", 38),
                        settings = PlayerSettingsPrefs(liteGraphicsMode = LiteGraphicsMode.AUTO)
                    ),
                    onSetLiteMode = { pickedLite = it },
                    onUpdateSettings = { transform ->
                        val updated = transform(PlayerSettingsPrefs())
                        if (updated.preferDubForAnime) dubToggled = true
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Lite (Fast)").assertIsDisplayed().pressRemoteSelect()
        assertEquals(LiteGraphicsMode.LITE, pickedLite)

        composeRule.onNodeWithText("Prefer Dub: OFF").assertIsDisplayed().pressRemoteSelect()
        assertTrue(dubToggled)
    }

    @Test
    fun tvDetail_rendersOver100Episodes_andOfflineRetryFocus() {
        val episodes = (1..120).map { EpisodeItem(number = it, title = "Episode $it") }
        val bundle = TitleDetailBundle(
            data = TitleDataJson(
                id = "al21",
                row = sampleCard("al21", "Long Anime", isSeries = true),
                story = "Epic adventure",
                seasons = listOf(SeasonItem(number = 1, eps = episodes))
            )
        )
        var detailState by mutableStateOf(
            DetailUiState(
                isLoading = false,
                bundle = bundle,
                selectedSeason = 1,
                smartPlay = SmartPlayTarget("Play S1 E1", "", 1, 1)
            )
        )
        var retried = false
        var backed = false

        composeRule.setContent {
            ZenflixTheme {
                TvDetailContent(
                    titleId = "al21",
                    state = detailState,
                    onRetry = { retried = true },
                    onSelectSeason = {},
                    onToggleLibrary = {},
                    onBack = { backed = true },
                    onPlay = { _, _, _ -> },
                    onOpenTitle = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Play S1 E1").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Season 1").assertIsDisplayed()
        composeRule.onNodeWithText("E1 · Episode 1").assertIsDisplayed()

        // Verify offline detail state provides auto-focused Retry + Back
        detailState = DetailUiState(isLoading = false, bundle = null, error = "Timeout")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Retry").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertTrue(retried)
        composeRule.onNodeWithText("Back").pressRemoteSelect()
        assertTrue(backed)
    }

    @Test
    fun tvPlayer_remoteKeysQualityDrawerSeekAndErrorOverlay() {
        var seekDeltaTotal = 0L
        var toggledPlay = 0
        var chosenQuality: VideoQualityOption? = null
        var backed = false
        var retried = false

        val src = ResolvedPlayableSource("hls_0", "Beamcube Primary (1080p)", SourceKind.NATIVE_HLS, "https://example.com/master.m3u8")
        val q1080 = VideoQualityOption(0, 0, 1080, 5_000_000, "1080p", isSelected = false)
        val q720 = VideoQualityOption(0, 1, 720, 2_500_000, "720p", isSelected = true)

        var playerState by mutableStateOf(
            PlayerScreenUiState(
                isResolving = false,
                titleData = TitleDataJson("tt1", sampleCard("tt1", "Dexter")),
                season = 1,
                episode = 1,
                sources = listOf(src),
                activeSource = src,
                subtitles = listOf(SubtitleTrackDto(language = "en", label = "English", src = "https://example.com/en.vtt")),
                runtime = PlayerRuntimeState(
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 60_000L,
                    durationMs = 600_000L,
                    bufferedMs = 120_000L,
                    videoHeight = 720,
                    videoQualities = listOf(q1080, q720),
                    isAutoQuality = true,
                    activeSkip = SkipSegment(start = 50.0, end = 80.0, kind = "intro")
                )
            )
        )

        composeRule.setContent {
            ZenflixTheme {
                TvPlayerContent(
                    state = playerState,
                    onTogglePlayPause = { toggledPlay++ },
                    onSeekBy = { seekDeltaTotal += it },
                    onSkipActive = {},
                    onSelectQuality = { chosenQuality = it },
                    onSelectSource = {},
                    onSelectAudio = {},
                    onSelectSubtitle = {},
                    onSelectSpeed = {},
                    onSelectAspect = {},
                    onNextEpisode = {},
                    onRetryLoad = { retried = true },
                    onBack = { backed = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Quality button is visible on 32" TV HUD, open Quality drawer via remote Select and choose 1080p
        composeRule.onNodeWithText("Auto (720p)").assertIsDisplayed().pressRemoteSelect()
        composeRule.onNodeWithText("1080p").assertIsDisplayed().pressRemoteSelect()
        assertEquals(1080, chosenQuality?.height)
        composeRule.onNodeWithText("Auto (720p)").assertIsFocused()

        // Open Sources drawer -> auto-focuses first source; Back closes drawer and restores focus to Sources
        composeRule.onNodeWithText("Sources").assertIsDisplayed().pressRemoteSelect()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Beamcube Primary (1080p)").assertIsDisplayed().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.Back) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sources").assertIsFocused()

        // Back hides HUD, then D-pad Right seeks +10s and displays +10s pill
        composeRule.onRoot().performKeyInput { pressKey(Key.Back) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(10_000L, seekDeltaTotal)
        composeRule.onNodeWithText("+10s").assertIsDisplayed()

        // Media Rewind seeks -10s and Media Play/Pause toggles playback
        composeRule.onRoot().performKeyInput { pressKey(Key.MediaRewind) }
        assertEquals(0L, seekDeltaTotal)
        composeRule.onRoot().performKeyInput { pressKey(Key.MediaPlayPause) }
        assertEquals(1, toggledPlay)

        // Playback error state shows D-pad focusable Retry + Switch Source + Exit
        playerState = PlayerScreenUiState(
            isResolving = false,
            sources = listOf(src),
            runtime = PlayerRuntimeState(isBuffering = false),
            error = "Stream unavailable"
        )
        composeRule.waitUntil(3000) {
            composeRule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasText("Retry")).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertTrue(retried)
        composeRule.onNodeWithText("Exit").pressRemoteSelect()
        assertTrue(backed)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun tvFloatingTopBar_rendersTabsProfileAndSkeletons() {
        var selectedTab = "tv_home"
        var openedProfiles = false
        val tabs = listOf(
            TvNavTab("tv_home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
            TvNavTab("tv_browse", "Browse", ZenflixIcons.Browse, ZenflixIcons.BrowseFill),
            TvNavTab("tv_search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill),
            TvNavTab("tv_library", "Library & Tonight", ZenflixIcons.Library, ZenflixIcons.LibraryFill),
            TvNavTab("tv_settings", "Settings", ZenflixIcons.Settings, ZenflixIcons.SettingsFill)
        )

        composeRule.setContent {
            ZenflixTheme {
                val hazeState = rememberHazeState(blurEnabled = true)
                val metrics = rememberTvMetrics()
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).hazeSource(hazeState)) {
                        TvHomeSkeleton(metrics = metrics)
                    }
                    TvFloatingTopBar(
                        tabs = tabs,
                        selectedIdx = 0,
                        activeProfile = UserProfile("main", "Me", 357),
                        updateState = AppUpdateUiState(),
                        hazeState = hazeState,
                        metrics = metrics,
                        onSelectTab = { selectedTab = it },
                        onOpenProfiles = { openedProfiles = true },
                        onOpenUpdateDialog = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ZENFLIX").assertIsDisplayed()
        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithText("Browse").assertIsDisplayed().pressRemoteSelect()
        assertEquals("tv_browse", selectedTab)

        composeRule.onNodeWithText("Settings").assertIsDisplayed().pressRemoteSelect()
        assertEquals("tv_settings", selectedTab)

        composeRule.onNodeWithText("Me").assertIsDisplayed().pressRemoteSelect()
        assertTrue(openedProfiles)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun tvHome_topBarRoundTrip_andHeroScrollRecovery() {
        val hero = sampleCard("tt_hero", "Dexter Resurrection", isSeries = true)
        val rails = (1..4).map { r ->
            HomeRail(id = "r$r", title = "Rail $r", items = listOf(sampleCard("tt_${r}_1", "Show $r")))
        }
        val tabs = listOf(
            TvNavTab("tv_home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
            TvNavTab("tv_browse", "Browse", ZenflixIcons.Browse, ZenflixIcons.BrowseFill)
        )

        composeRule.setContent {
            ZenflixTheme {
                val hazeState = rememberHazeState(blurEnabled = false)
                val metrics = rememberTvMetrics()
                val tabRequesters = remember { List(tabs.size) { FocusRequester() } }
                var downNonce by remember { mutableIntStateOf(0) }

                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalTvTopBarClearance provides metrics.topBarClearance) {
                        TvHomeContent(
                            state = HomeUiState(
                                isLoading = false,
                                heroItems = listOf(hero),
                                rails = rails
                            ),
                            onRetry = {},
                            onOpenTitle = {},
                            onPlayTitle = { _, _, _ -> },
                            moveDownToContentNonce = downNonce,
                            onMoveUpToTopBar = { runCatching { tabRequesters[0].requestFocus() } }
                        )
                    }
                    TvFloatingTopBar(
                        tabs = tabs,
                        selectedIdx = 0,
                        activeProfile = UserProfile("main", "Me", 357),
                        updateState = AppUpdateUiState(),
                        hazeState = hazeState,
                        metrics = metrics,
                        onSelectTab = {},
                        onOpenProfiles = {},
                        onOpenUpdateDialog = {},
                        tabFocusRequesters = tabRequesters,
                        onMoveDownToContent = { downNonce++ },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Hero Play receives initial focus
        composeRule.onNodeWithText("Play").assertIsDisplayed().assertIsFocused()

        // D-pad Up from Hero Play -> TopBar Home tab
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Home").assertIsFocused()

        // D-pad Down from Home tab -> back to Hero Play
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Play").assertIsDisplayed().assertIsFocused()

        // D-pad Down past Hero through all 4 rails (scrolling Hero off-screen)
        repeat(4) {
            composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Show 4").assertIsDisplayed().assertIsFocused()

        // D-pad Up all the way back to top -> restores & focuses Hero Play, then Up -> Home tab
        repeat(4) {
            composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Play").assertIsDisplayed().assertIsFocused()

        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Home").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun tvSearch_cursorAtEndOnRefocus_backspaceDeletes_andDpadUpEscapesToTopBar() {
        val tabs = listOf(
            TvNavTab("tv_home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
            TvNavTab("tv_search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill)
        )
        var searchState by mutableStateOf(SearchUiState(query = "Dexter"))

        composeRule.setContent {
            ZenflixTheme {
                val hazeState = rememberHazeState(blurEnabled = false)
                val metrics = rememberTvMetrics()
                val tabRequesters = remember { List(tabs.size) { FocusRequester() } }
                var downNonce by remember { mutableIntStateOf(0) }

                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalTvTopBarClearance provides metrics.topBarClearance) {
                        TvSearchContent(
                            state = searchState,
                            recentSearches = emptyList(),
                            onQueryChange = { q -> searchState = searchState.copy(query = q) },
                            onUpdateFilter = {},
                            onResetFilters = {},
                            onOpenTitle = {},
                            moveDownToContentNonce = downNonce,
                            onMoveUpToTopBar = { runCatching { tabRequesters[1].requestFocus() } }
                        )
                    }
                    TvFloatingTopBar(
                        tabs = tabs,
                        selectedIdx = 1,
                        activeProfile = UserProfile("main", "Me", 357),
                        updateState = AppUpdateUiState(),
                        hazeState = hazeState,
                        metrics = metrics,
                        onSelectTab = {},
                        onOpenProfiles = {},
                        onOpenUpdateDialog = {},
                        tabFocusRequesters = tabRequesters,
                        onMoveDownToContent = { downNonce++ },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Move from Search tab down into Search field, then Down to All chip, then Up back into Search field
        composeRule.onNodeWithText("Search").pressRemoteSelect()
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("All").assertIsFocused()

        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()

        // Backspace should delete the LAST character ('r') because cursor moved to the end, not index 0
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.Backspace) }
        composeRule.waitForIdle()
        assertEquals("Dexte", searchState.query)

        // D-pad Up from Search input should escape straight to the Search navigation tab
        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Search").assertIsFocused()
    }
}
