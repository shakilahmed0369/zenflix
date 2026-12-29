package com.zenflix.app

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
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
import com.zenflix.app.ui.MobilePlayerScreen
import com.zenflix.app.ui.MobileSearchScreen
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AppFlavor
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
                    FloatingNavTab("search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill),
                    FloatingNavTab("discover", "Tonight+", ZenflixIcons.Tonight, ZenflixIcons.TonightFill),
                    FloatingNavTab("library", "Library", ZenflixIcons.Library, ZenflixIcons.LibraryFill)
                )
                val showBottomBar = tabs.any { it.route == currentRoute }
                val tabRoutes = tabs.map { it.route }.toSet()
                val hazeState = rememberHazeState(blurEnabled = !isLite)

                fun navigateToTab(route: String) {
                    if (currentRoute == route) return
                    val startDestination = navController.graph.findStartDestination()
                    if (route == startDestination.route) {
                        if (!navController.popBackStack(startDestination.id, inclusive = false, saveState = true)) {
                            navController.navigate(route) {
                                popUpTo(startDestination.id) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    } else {
                        navController.navigate(route) {
                            popUpTo(startDestination.id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }

                Scaffold(
                    containerColor = ZenflixColors.Background,
                    bottomBar = {
                        if (showBottomBar) {
                            FloatingFrostedNavBar(
                                tabs = tabs,
                                currentRoute = currentRoute,
                                hazeState = hazeState,
                                onSelectTab = ::navigateToTab
                            )
                        }
                    }
                ) { innerPadding ->
                    CompositionLocalProvider(
                        LocalBottomOverlayPadding provides if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = "home",
                            enterTransition = {
                                val from = initialState.destination.route
                                val to = targetState.destination.route
                                if (from in tabRoutes && to in tabRoutes) {
                                    EnterTransition.None
                                } else {
                                    fadeIn(animationSpec = tween(150))
                                }
                            },
                            exitTransition = {
                                val from = initialState.destination.route
                                val to = targetState.destination.route
                                if (from in tabRoutes && to in tabRoutes) {
                                    ExitTransition.None
                                } else {
                                    fadeOut(animationSpec = tween(120))
                                }
                            },
                            popEnterTransition = {
                                val from = initialState.destination.route
                                val to = targetState.destination.route
                                if (from in tabRoutes && to in tabRoutes) {
                                    EnterTransition.None
                                } else {
                                    fadeIn(animationSpec = tween(150))
                                }
                            },
                            popExitTransition = {
                                val from = initialState.destination.route
                                val to = targetState.destination.route
                                if (from in tabRoutes && to in tabRoutes) {
                                    ExitTransition.None
                                } else {
                                    fadeOut(animationSpec = tween(120))
                                }
                            },
                            modifier = if (showBottomBar) {
                                Modifier
                                    .padding(top = innerPadding.calculateTopPadding())
                                    .hazeSource(state = hazeState)
                            } else {
                                Modifier.padding(innerPadding)
                            }
                        ) {
                        composable("home") {
                            val vm: HomeViewModel = hiltViewModel()
                            MobileHomeScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") },
                                onPlayTitle = { id, s, e ->
                                    navController.navigate("player/$id/${s ?: 0}/${e ?: 0}")
                                },
                                onOpenBrowseCategory = { type, cat, genre ->
                                    navController.navigate("browse?type=$type&cat=$cat&genre=$genre")
                                },
                                onOpenProfiles = { navigateToTab("library") },
                                onOpenSearch = { navigateToTab("search") },
                                availableUpdate = updateState.latestInfo,
                                onOpenUpdate = updateVm::openAvailableUpdateDialog
                            )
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
                                androidx.compose.runtime.LaunchedEffect(t, c, g) {
                                    vm.setPresetCategory(type = t, cat = c, genre = g)
                                }
                            }
                            MobileBrowseScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") }
                            )
                        }

                        composable("browse") {
                            val vm: BrowseViewModel = hiltViewModel()
                            MobileBrowseScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") }
                            )
                        }

                        composable("search") {
                            val vm: SearchViewModel = hiltViewModel()
                            MobileSearchScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") }
                            )
                        }

                        composable("discover") {
                            val scheduleVm: ScheduleViewModel = hiltViewModel()
                            val tonightVm: TonightViewModel = hiltViewModel()
                            val franchisesVm: FranchisesViewModel = hiltViewModel()
                            MobileDiscoverHubScreen(
                                scheduleVm = scheduleVm,
                                tonightVm = tonightVm,
                                franchisesVm = franchisesVm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") }
                            )
                        }

                        composable("library") {
                            val vm: LibraryViewModel = hiltViewModel()
                            MobileLibraryScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("detail/$id") },
                                onPlayOffline = { id -> navController.navigate("player/$id/0/0") },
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
                                onOpenFranchise = { navController.navigate("discover") }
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
