package com.zenflix.app

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zenflix.app.ui.FloatingFrostedNavBar
import com.zenflix.app.ui.FloatingNavTab
import com.zenflix.app.ui.MobileBrowseScreen
import com.zenflix.app.ui.MobileDetailScreen
import com.zenflix.app.ui.MobileDiscoverHubScreen
import com.zenflix.app.ui.MobileHomeScreen
import com.zenflix.app.ui.MobileLibraryScreen
import com.zenflix.app.ui.MobileMangaDetailScreen
import com.zenflix.app.ui.MobileMangaHomeScreen
import com.zenflix.app.ui.MobileMangaReaderScreen
import com.zenflix.app.ui.MobilePlayerScreen
import com.zenflix.app.ui.MobileSearchScreen
import com.zenflix.app.ui.MobileSettingsScreen
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.MangaKeyCodec
import com.zenflix.core.ui.components.MobileAppUpdateDialog
import com.zenflix.core.ui.components.ObserveResumeForUpdateInstaller
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalBottomOverlayPadding
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTheme
import com.zenflix.core.ui.vm.AppUpdateViewModel
import com.zenflix.core.ui.vm.BrowseViewModel
import com.zenflix.core.ui.vm.DetailViewModel
import com.zenflix.core.ui.vm.FranchisesViewModel
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.LibraryViewModel
import com.zenflix.core.ui.vm.MangaBrowseViewModel
import com.zenflix.core.ui.vm.MangaDetailViewModel
import com.zenflix.core.ui.vm.MangaReaderViewModel
import com.zenflix.core.ui.vm.PlayerViewModel
import com.zenflix.core.ui.vm.ScheduleViewModel
import com.zenflix.core.ui.vm.SearchViewModel
import com.zenflix.core.ui.vm.TonightViewModel
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var prefs: ZenflixPrefs
    @Inject lateinit var deviceProfiler: DeviceProfiler

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = com.zenflix.core.model.PlayerSettingsPrefs())
            val isLite = deviceProfiler.shouldUseLiteEffects(settings.liteGraphicsMode)

            ZenflixTheme(isLiteMode = isLite) {
                val updateVm: AppUpdateViewModel = hiltViewModel()
                val updateState by updateVm.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    updateVm.initAutoCheck(
                        currentVersionName = BuildConfig.VERSION_NAME,
                        flavor = AppFlavor.MOBILE
                    )
                }
                ObserveResumeForUpdateInstaller(onResumed = updateVm::onHostResumed)

                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route

                val tabs = listOf(
                    FloatingNavTab("home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
                    FloatingNavTab("browse", "Browse", ZenflixIcons.Browse, ZenflixIcons.BrowseFill),
                    FloatingNavTab("read", "Read", ZenflixIcons.BookOpen, ZenflixIcons.BookOpenFill),
                    FloatingNavTab("search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill),
                    FloatingNavTab("discover", "Tonight+", ZenflixIcons.Tonight, ZenflixIcons.TonightFill),
                    FloatingNavTab("library", "Library", ZenflixIcons.Library, ZenflixIcons.LibraryFill),
                    FloatingNavTab("settings", "Settings", ZenflixIcons.Settings, ZenflixIcons.SettingsFill)
                )
                val showBottomBar = currentRoute == null || currentRoute == "main"
                var selectedTab by rememberSaveable { mutableStateOf("home") }
                val visitedTabs = remember { mutableStateListOf("home") }
                val hazeState = rememberHazeState(blurEnabled = !isLite)

                fun selectTab(route: String) {
                    if (route !in visitedTabs) {
                        visitedTabs.add(route)
                    }
                    selectedTab = route
                }

                Scaffold(
                    containerColor = ZenflixColors.Background,
                    bottomBar = {
                        if (showBottomBar) {
                            FloatingFrostedNavBar(
                                tabs = tabs,
                                currentRoute = selectedTab,
                                hazeState = hazeState,
                                onSelectTab = ::selectTab
                            )
                        }
                    }
                ) { innerPadding ->
                    CompositionLocalProvider(
                        LocalBottomOverlayPadding provides if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = "main",
                            enterTransition = { fadeIn(animationSpec = tween(150)) },
                            exitTransition = { fadeOut(animationSpec = tween(120)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(150)) },
                            popExitTransition = { fadeOut(animationSpec = tween(120)) },
                            modifier = if (showBottomBar) {
                                Modifier.padding(top = innerPadding.calculateTopPadding())
                            } else {
                                Modifier.padding(innerPadding)
                            }
                        ) {
                        composable("main") {
                            val homeVm: HomeViewModel = hiltViewModel()
                            val browseVm: BrowseViewModel = hiltViewModel()
                            val searchVm: SearchViewModel = hiltViewModel()
                            val mangaVm: MangaBrowseViewModel = hiltViewModel()
                            val scheduleVm: ScheduleViewModel = hiltViewModel()
                            val tonightVm: TonightViewModel = hiltViewModel()
                            val franchisesVm: FranchisesViewModel = hiltViewModel()
                            val libraryVm: LibraryViewModel = hiltViewModel()

                            InstantTabContainer(
                                activeRoute = selectedTab,
                                visitedTabs = visitedTabs,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .hazeSource(state = hazeState)
                            ) { route ->
                                when (route) {
                                    "home" -> MobileHomeScreen(
                                        vm = homeVm,
                                        onOpenTitle = { id -> navController.navigate("detail/$id") },
                                        onPlayTitle = { id, s, e ->
                                            navController.navigate("player/$id/${s ?: 0}/${e ?: 0}")
                                        },
                                        onOpenBrowseCategory = { type, cat, genre ->
                                            navController.navigate("browse?type=$type&cat=$cat&genre=$genre")
                                        },
                                        onOpenProfiles = { selectTab("library") },
                                        onOpenSearch = { selectTab("search") },
                                        availableUpdate = updateState.latestInfo,
                                        onOpenUpdate = updateVm::openAvailableUpdateDialog
                                    )
                                    "browse" -> MobileBrowseScreen(
                                        vm = browseVm,
                                        onOpenTitle = { id -> navController.navigate("detail/$id") }
                                    )
                                    "read" -> MobileMangaHomeScreen(
                                        vm = mangaVm,
                                        onOpenManga = { card ->
                                            navController.navigate("manga/${MangaKeyCodec.encode(card.key)}")
                                        },
                                        onOpenReader = { progress ->
                                            navController.navigate(
                                                "manga/read/${MangaKeyCodec.encode(progress.mangaKey)}/" +
                                                    MangaKeyCodec.encode(progress.chapterId)
                                            )
                                        }
                                    )
                                    "search" -> MobileSearchScreen(
                                        vm = searchVm,
                                        onOpenTitle = { id -> navController.navigate("detail/$id") }
                                    )
                                    "discover" -> MobileDiscoverHubScreen(
                                        scheduleVm = scheduleVm,
                                        tonightVm = tonightVm,
                                        franchisesVm = franchisesVm,
                                        onOpenTitle = { id -> navController.navigate("detail/$id") }
                                    )
                                    "library" -> MobileLibraryScreen(
                                        vm = libraryVm,
                                        onOpenTitle = { id -> navController.navigate("detail/$id") },
                                        onPlayOffline = { id -> navController.navigate("player/$id/0/0") },
                                        onOpenManga = { card ->
                                            navController.navigate("manga/${MangaKeyCodec.encode(card.key)}")
                                        },
                                        onOpenMangaReader = { progress ->
                                            navController.navigate(
                                                "manga/read/${MangaKeyCodec.encode(progress.mangaKey)}/" +
                                                    MangaKeyCodec.encode(progress.chapterId)
                                            )
                                        },
                                        updateState = updateState,
                                        onOpenUpdate = updateVm::openAvailableUpdateDialog
                                    )
                                    "settings" -> MobileSettingsScreen(
                                        vm = libraryVm,
                                        updateState = updateState,
                                        onCheckUpdates = {
                                            updateVm.checkForUpdatesManual(
                                                currentVersionName = BuildConfig.VERSION_NAME,
                                                flavor = AppFlavor.MOBILE
                                            )
                                        },
                                        onOpenUpdate = updateVm::openAvailableUpdateDialog
                                    )
                                }
                            }
                        }

                        composable(
                            route = "browse?type={type}&cat={cat}&genre={genre}",
                            arguments = listOf(
                                navArgument("type") { defaultValue = "" },
                                navArgument("cat") { defaultValue = "" },
                                navArgument("genre") { defaultValue = "" }
                            )
                        ) { entry ->
                            val vm: BrowseViewModel = hiltViewModel()
                            val t = entry.arguments?.getString("type").orEmpty()
                            val c = entry.arguments?.getString("cat").orEmpty()
                            val g = entry.arguments?.getString("genre").orEmpty()
                            if (t.isNotEmpty() || c.isNotEmpty() || g.isNotEmpty()) {
                                LaunchedEffect(t, c, g) {
                                    vm.setPresetCategory(type = t, cat = c, genre = g)
                                }
                            }
                            MobileBrowseScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") }
                            )
                        }

                        composable(
                            route = "detail/{titleId}",
                            arguments = listOf(navArgument("titleId") { type = NavType.StringType })
                        ) {
                            val vm: DetailViewModel = hiltViewModel()
                            MobileDetailScreen(
                                vm = vm,
                                onBack = { navController.popBackStack() },
                                onPlay = { id, s, e ->
                                    navController.navigate("player/$id/${s ?: 0}/${e ?: 0}")
                                },
                                onOpenTitle = { id -> navController.navigate("detail/$id") },
                                onOpenFranchise = {
                                    selectTab("discover")
                                    navController.popBackStack("main", inclusive = false)
                                }
                            )
                        }

                        composable(
                            route = "manga/{mangaKey}",
                            arguments = listOf(navArgument("mangaKey") { type = NavType.StringType })
                        ) { entry ->
                            val vm: MangaDetailViewModel = hiltViewModel()
                            val keyArg = entry.arguments?.getString("mangaKey").orEmpty()
                            MobileMangaDetailScreen(
                                vm = vm,
                                onBack = { navController.popBackStack() },
                                onReadChapter = { chapterSourceId ->
                                    navController.navigate(
                                        "manga/read/$keyArg/${MangaKeyCodec.encode(chapterSourceId)}"
                                    )
                                }
                            )
                        }

                        composable(
                            route = "manga/read/{mangaKey}/{chapterKey}",
                            arguments = listOf(
                                navArgument("mangaKey") { type = NavType.StringType },
                                navArgument("chapterKey") { type = NavType.StringType }
                            )
                        ) {
                            val vm: MangaReaderViewModel = hiltViewModel()
                            MobileMangaReaderScreen(
                                vm = vm,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = "player/{titleId}/{season}/{episode}",
                            arguments = listOf(
                                navArgument("titleId") { type = NavType.StringType },
                                navArgument("season") { type = NavType.IntType },
                                navArgument("episode") { type = NavType.IntType }
                            )
                        ) {
                            val vm: PlayerViewModel = hiltViewModel()
                            MobilePlayerScreen(
                                vm = vm,
                                onBack = { navController.popBackStack() },
                                onEnterPip = { enterPipIfSupported() }
                            )
                        }
                    }

                    BackHandler(enabled = showBottomBar && selectedTab != "home") {
                        selectTab("home")
                    }
                    }
                }

                MobileAppUpdateDialog(
                    state = updateState,
                    onDownload = updateVm::startDownload,
                    onSkip = updateVm::skipVersion,
                    onOpenInstallPermission = updateVm::openInstallPermissionSettings,
                    onInstallReady = updateVm::triggerReadyInstall,
                    onDismiss = updateVm::dismissDialog
                )
            }
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

/**
 * Keeps already-visited top-level tab compositions warm in memory while measuring and placing
 * only [activeRoute], giving single-frame tab switching with zero re-composition lag.
 */
@Composable
private fun InstantTabContainer(
    activeRoute: String,
    visitedTabs: List<String>,
    modifier: Modifier = Modifier,
    content: @Composable (route: String) -> Unit
) {
    Layout(
        modifier = modifier,
        content = {
            visitedTabs.forEach { route ->
                key(route) {
                    Box(Modifier.fillMaxSize()) {
                        content(route)
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val activeIndex = visitedTabs.indexOf(activeRoute)
        val activePlaceable = if (activeIndex in measurables.indices) {
            measurables[activeIndex].measure(constraints)
        } else {
            null
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            activePlaceable?.placeRelative(0, 0)
        }
    }
}
