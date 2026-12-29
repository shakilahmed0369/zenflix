package com.zenflix.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.PlayerSettingsPrefs
import com.zenflix.core.ui.components.ObserveResumeForUpdateInstaller
import com.zenflix.core.ui.components.TvAppUpdateDialog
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
import com.zenflix.tv.ui.TvBrowseScreen
import com.zenflix.tv.ui.TvDetailScreen
import com.zenflix.tv.ui.TvHomeScreen
import com.zenflix.tv.ui.TvPlayerScreen
import com.zenflix.tv.ui.TvSearchScreen
import com.zenflix.tv.ui.TvTonightAndLibraryScreen
import com.zenflix.tv.ui.rememberTvMetrics
import dagger.hilt.android.AndroidEntryPoint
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

                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val route = backStack?.destination?.route
                val metrics = rememberTvMetrics(LocalConfiguration.current)

                val topRoutes = listOf(
                    "tv_home" to "Home",
                    "tv_browse" to "Browse",
                    "tv_search" to "Search",
                    "tv_library" to "Library & Tonight"
                )
                val selectedIdx = topRoutes.indexOfFirst { it.first == route }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ZenflixColors.Background)
                ) {
                    if (selectedIdx >= 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ZENFLIX",
                                color = ZenflixColors.Primary,
                                fontSize = if (metrics.isCompact) 18.sp else 22.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 2.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TabRow(selectedTabIndex = selectedIdx) {
                                    topRoutes.forEachIndexed { idx, (r, label) ->
                                        Tab(
                                            selected = selectedIdx == idx,
                                            onFocus = {},
                                            onClick = {
                                                navController.navigate(r) {
                                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            }
                                        ) {
                                            Text(
                                                text = label,
                                                modifier = Modifier.padding(
                                                    horizontal = if (metrics.isCompact) 12.dp else 16.dp,
                                                    vertical = 8.dp
                                                )
                                            )
                                        }
                                    }
                                }
                                updateState.latestInfo?.let { info ->
                                    OutlinedButton(onClick = updateVm::openAvailableUpdateDialog) {
                                        Box {
                                            Icon(
                                                imageVector = Icons.Filled.SystemUpdate,
                                                contentDescription = "Update ${info.versionTag}",
                                                tint = ZenflixColors.Secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(ZenflixColors.Primary)
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(info.versionTag, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = "tv_home",
                        modifier = Modifier.weight(1f)
                    ) {
                        composable("tv_home") {
                            val vm: HomeViewModel = hiltViewModel()
                            TvHomeScreen(
                                vm = vm,
                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                onPlayTitle = { id, s, e -> navController.navigate("tv_player/$id/${s ?: 0}/${e ?: 0}") }
                            )
                        }
                        composable("tv_browse") {
                            val vm: BrowseViewModel = hiltViewModel()
                            TvBrowseScreen(vm = vm, onOpenTitle = { id -> navController.navigate("tv_detail/$id") })
                        }
                        composable("tv_search") {
                            val vm: SearchViewModel = hiltViewModel()
                            TvSearchScreen(vm = vm, onOpenTitle = { id -> navController.navigate("tv_detail/$id") })
                        }
                        composable("tv_library") {
                            val tonightVm: TonightViewModel = hiltViewModel()
                            val libraryVm: LibraryViewModel = hiltViewModel()
                            TvTonightAndLibraryScreen(
                                tonightVm = tonightVm,
                                libraryVm = libraryVm,
                                onOpenTitle = { id -> navController.navigate("tv_detail/$id") },
                                updateState = updateState,
                                onCheckUpdates = {
                                    updateVm.checkForUpdatesManual(
                                        currentVersionName = BuildConfig.VERSION_NAME,
                                        flavor = AppFlavor.TV
                                    )
                                }
                            )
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
