package com.zenflix.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.PlayerSettingsPrefs
import com.zenflix.core.ui.components.ObserveResumeForUpdateInstaller
import com.zenflix.core.ui.components.TvAppUpdateDialog
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTheme
import com.zenflix.core.ui.vm.AppUpdateViewModel
import com.zenflix.core.ui.vm.BrowseViewModel
import com.zenflix.core.ui.vm.DetailViewModel
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.LibraryViewModel
import com.zenflix.core.ui.vm.PlayerViewModel
import com.zenflix.core.ui.vm.SearchViewModel
import com.zenflix.core.ui.vm.TonightViewModel
import com.zenflix.tv.ui.LocalTvTopBarClearance
import com.zenflix.tv.ui.TvBrowseScreen
import com.zenflix.tv.ui.TvDetailScreen
import com.zenflix.tv.ui.TvFloatingTopBar
import com.zenflix.tv.ui.TvHomeScreen
import com.zenflix.tv.ui.TvNavTab
import com.zenflix.tv.ui.TvPlayerScreen
import com.zenflix.tv.ui.TvSearchScreen
import com.zenflix.tv.ui.TvSettingsScreen
import com.zenflix.tv.ui.TvTonightAndLibraryScreen
import com.zenflix.tv.ui.rememberTvMetrics
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import javax.inject.Inject

@AndroidEntryPoint
class TvMainActivity : ComponentActivity() {

    @Inject lateinit var prefs: ZenflixPrefs
    @Inject lateinit var deviceProfiler: DeviceProfiler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = PlayerSettingsPrefs())
            val isLite = deviceProfiler.shouldUseLiteEffects(settings.liteGraphicsMode)

            ZenflixTheme(isLiteMode = isLite) {
                val updateVm: AppUpdateViewModel = hiltViewModel()
                val updateState by updateVm.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    updateVm.initAutoCheck(
                        currentVersionName = BuildConfig.VERSION_NAME,
                        flavor = AppFlavor.TV
                    )
                }
                ObserveResumeForUpdateInstaller(onResumed = updateVm::onHostResumed)

                val homeVm: HomeViewModel = hiltViewModel()
                val browseVm: BrowseViewModel = hiltViewModel()
                val searchVm: SearchViewModel = hiltViewModel()
                val tonightVm: TonightViewModel = hiltViewModel()
                val libraryVm: LibraryViewModel = hiltViewModel()
                val libraryState by libraryVm.uiState.collectAsStateWithLifecycle()

                val navController = rememberNavController()
                var currentTab by rememberSaveable { mutableStateOf("tv_home") }
                val tabDownNonces = remember { mutableStateMapOf<String, Int>() }
                val triggerTabContentFocus: (String) -> Unit = { route ->
                    tabDownNonces[route] = (tabDownNonces[route] ?: 0) + 1
                }
                val metrics = rememberTvMetrics(LocalConfiguration.current)
                val hazeState = rememberHazeState(blurEnabled = !isLite)

                val topTabs = remember {
                    listOf(
                        TvNavTab("tv_home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
                        TvNavTab("tv_browse", "Browse", ZenflixIcons.Browse, ZenflixIcons.BrowseFill),
                        TvNavTab("tv_search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill),
                        TvNavTab("tv_library", "Library & Tonight", ZenflixIcons.Library, ZenflixIcons.LibraryFill),
                        TvNavTab("tv_settings", "Settings", ZenflixIcons.Settings, ZenflixIcons.SettingsFill)
                    )
                }
                val tabFocusRequesters = remember(topTabs.size) { List(topTabs.size) { FocusRequester() } }
                val selectedIdx = topTabs.indexOfFirst { it.route == currentTab }.coerceAtLeast(0)
                val requestTopBarFocus: () -> Unit = {
                    runCatching { tabFocusRequesters[selectedIdx].requestFocus() }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ZenflixColors.Background)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = "tv_tabs",
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable("tv_tabs") {
                            BackHandler(enabled = currentTab != "tv_home") {
                                currentTab = "tv_home"
                                triggerTabContentFocus("tv_home")
                            }

                            Box(modifier = Modifier.fillMaxSize()) {
                                CompositionLocalProvider(LocalTvTopBarClearance provides metrics.topBarClearance) {
                                    InstantTvTabContainer(
                                        currentTab = currentTab,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .hazeSource(state = hazeState)
                                    ) { tabRoute ->
                                        when (tabRoute) {
                                            "tv_home" -> TvHomeScreen(
                                                vm = homeVm,
                                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                                onPlayTitle = { id, s, e -> navController.navigate("tv_player/$id/${s ?: 0}/${e ?: 0}") },
                                                moveDownToContentNonce = tabDownNonces["tv_home"] ?: 0,
                                                onMoveUpToTopBar = requestTopBarFocus
                                            )
                                            "tv_browse" -> TvBrowseScreen(
                                                vm = browseVm,
                                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                                moveDownToContentNonce = tabDownNonces["tv_browse"] ?: 0,
                                                onMoveUpToTopBar = requestTopBarFocus
                                            )
                                            "tv_search" -> TvSearchScreen(
                                                vm = searchVm,
                                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                                moveDownToContentNonce = tabDownNonces["tv_search"] ?: 0,
                                                onMoveUpToTopBar = requestTopBarFocus
                                            )
                                            "tv_library" -> TvTonightAndLibraryScreen(
                                                tonightVm = tonightVm,
                                                libraryVm = libraryVm,
                                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                                moveDownToContentNonce = tabDownNonces["tv_library"] ?: 0,
                                                onMoveUpToTopBar = requestTopBarFocus
                                            )
                                            "tv_settings" -> TvSettingsScreen(
                                                libraryVm = libraryVm,
                                                updateState = updateState,
                                                onCheckUpdates = {
                                                    updateVm.checkForUpdatesManual(
                                                        currentVersionName = BuildConfig.VERSION_NAME,
                                                        flavor = AppFlavor.TV
                                                    )
                                                },
                                                moveDownToContentNonce = tabDownNonces["tv_settings"] ?: 0,
                                                onMoveUpToTopBar = requestTopBarFocus
                                            )
                                        }
                                    }
                                }

                                TvFloatingTopBar(
                                    tabs = topTabs,
                                    selectedIdx = selectedIdx,
                                    activeProfile = libraryState.activeProfile,
                                    updateState = updateState,
                                    hazeState = hazeState,
                                    metrics = metrics,
                                    onSelectTab = { route ->
                                        if (currentTab == route) {
                                            triggerTabContentFocus(route)
                                        } else {
                                            currentTab = route
                                        }
                                    },
                                    onOpenProfiles = {
                                        currentTab = "tv_library"
                                        triggerTabContentFocus("tv_library")
                                    },
                                    onOpenUpdateDialog = updateVm::openAvailableUpdateDialog,
                                    tabFocusRequesters = tabFocusRequesters,
                                    onMoveDownToContent = { triggerTabContentFocus(currentTab) },
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        }

                        composable(
                            route = "tv_detail/{titleId}",
                            arguments = listOf(navArgument("titleId") { type = NavType.StringType })
                        ) {
                            val vm: DetailViewModel = hiltViewModel()
                            TvDetailScreen(
                                vm = vm,
                                onBack = { navController.popBackStack() },
                                onPlay = { id, s, e -> navController.navigate("tv_player/$id/${s ?: 0}/${e ?: 0}") },
                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") }
                            )
                        }

                        composable(
                            route = "tv_player/{titleId}/{season}/{episode}",
                            arguments = listOf(
                                navArgument("titleId") { type = NavType.StringType },
                                navArgument("season") { type = NavType.IntType },
                                navArgument("episode") { type = NavType.IntType }
                            )
                        ) {
                            val vm: PlayerViewModel = hiltViewModel()
                            TvPlayerScreen(vm = vm, onBack = { navController.popBackStack() })
                        }
                    }

                    TvAppUpdateDialog(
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
    }
}

@Composable
private fun InstantTvTabContainer(
    currentTab: String,
    modifier: Modifier = Modifier,
    content: @Composable (String) -> Unit
) {
    val stateHolder = rememberSaveableStateHolder()
    Box(modifier = modifier) {
        stateHolder.SaveableStateProvider(key = currentTab) {
            content(currentTab)
        }
    }
}
