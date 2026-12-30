package com.zenflix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.TitleCard
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.ContinueWatchingCard
import com.zenflix.core.ui.components.HomeSkeleton
import com.zenflix.core.ui.components.ListRowsSkeleton
import com.zenflix.core.ui.components.PosterCard
import com.zenflix.core.ui.components.PosterGridSkeleton
import com.zenflix.core.ui.components.ZenflixFilterPill
import com.zenflix.core.ui.components.formatDurationMinutes
import com.zenflix.core.ui.components.profileAvatarColor
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalBottomOverlayPadding
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTypography
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.ANIME_SEARCH_GENRES
import com.zenflix.core.ui.vm.DEFAULT_SEARCH_GENRES
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.SEARCH_COUNTRY_OPTIONS
import com.zenflix.core.ui.vm.SEARCH_DISCOVERY_PRESETS
import com.zenflix.core.ui.vm.SEARCH_EXACT_YEARS
import com.zenflix.core.ui.vm.SEARCH_LANGUAGE_OPTIONS
import com.zenflix.core.ui.vm.SEARCH_SERVICE_OPTIONS
import com.zenflix.core.ui.vm.SearchDiscoveryPreset
import com.zenflix.core.ui.vm.SearchFilter
import com.zenflix.core.ui.vm.SearchMediaType
import com.zenflix.core.ui.vm.SearchRuntimeRange
import com.zenflix.core.ui.vm.SearchSeriesStatus
import com.zenflix.core.ui.vm.SearchSort
import com.zenflix.core.ui.vm.SearchUiState
import com.zenflix.core.ui.vm.SearchViewModel
import com.zenflix.core.ui.vm.SearchYearRange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileHomeScreen(
    vm: HomeViewModel,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit,
    onOpenBrowseCategory: (type: String, cat: String, genre: String) -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSearch: () -> Unit,
    availableUpdate: AppUpdateInfo? = null,
    onOpenUpdate: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val isLite = LocalLiteMode.current
    val bottomClearance = LocalBottomOverlayPadding.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (state.isLoading && state.rails.isEmpty()) {
        HomeSkeleton(bottomClearance = bottomClearance)
        return
    }

    if (state.error != null && state.rails.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.error ?: "Error loading Flicx", color = ZenflixColors.OnSurface)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { vm.loadHome() }) { Text("Retry") }
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { vm.loadHome(isUserRefresh = true) },
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomClearance + 16.dp)
        ) {
        // Top Header Overlay
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "ZENFLIX",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp
                    )
                    if (state.activeProfile.isKids) {
                        Spacer(Modifier.width(8.dp))
                        BadgePill("KIDS", containerColor = ZenflixColors.Secondary, textColor = Color.Black)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (availableUpdate != null) {
                        IconButton(onClick = onOpenUpdate) {
                            BadgedBox(
                                badge = {
                                    Badge(containerColor = ZenflixColors.Primary)
                                }
                            ) {
                                Icon(
                                    imageVector = ZenflixIcons.UpdateAvailable,
                                    contentDescription = "Update ${availableUpdate.versionTag} available",
                                    tint = ZenflixColors.Secondary
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(ZenflixIcons.Search, contentDescription = "Search", tint = ZenflixColors.OnSurface)
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .zenflixGlass(
                                shape = CircleShape,
                                alpha = 0.96f,
                                borderAlphaTop = 0.30f,
                                borderAlphaBottom = 0.08f,
                                baseColor = profileAvatarColor(state.activeProfile)
                            )
                            .clickable(onClick = onOpenProfiles),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.activeProfile.name.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Quick Category Pills (Netflix + Flicx style)
        item(key = "quick_cats") {
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickTabs = listOf(
                    Triple("Movies", "movie", ""),
                    Triple("Series", "tv", ""),
                    Triple("Anime", "", "anime"),
                    Triple("K-Drama", "", "kdrama"),
                    Triple("Cartoons", "", "cartoons"),
                    Triple("Asian Drama", "", "asian")
                )
                items(quickTabs, key = { it.first }) { (label, t, c) ->
                    ZenflixFilterPill(
                        label = label,
                        selected = false,
                        onClick = { onOpenBrowseCategory(t, c, "") }
                    )
                }
            }
        }

        // Hero Carousel (auto-rotates every 5s when idle)
        if (state.heroItems.isNotEmpty()) {
            item(key = "hero") {
                val pagerState = rememberPagerState(pageCount = { state.heroItems.size })
                LaunchedEffect(state.heroItems.size) {
                    if (state.heroItems.size > 1) {
                        while (true) {
                            delay(5_000L)
                            if (!pagerState.isScrollInProgress) {
                                val next = (pagerState.currentPage + 1) % state.heroItems.size
                                pagerState.animateScrollToPage(next)
                            }
                        }
                    }
                }
                Column {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                    ) { page ->
                        val item = state.heroItems[page]
                        val backdropUrl = ImageUrlResolver.resolveBackdrop(item.backdrop, 1280)
                            ?: ImageUrlResolver.resolvePoster(item.poster, 480)
                        val logoUrl = ImageUrlResolver.resolveLogo(item.logo, 400)
                        val accent = parseHexColorOrDefault(item.accentHex, MaterialTheme.colorScheme.primary)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                                .zenflixGlass(
                                    shape = RoundedCornerShape(18.dp),
                                    alpha = 0.90f,
                                    borderAlphaTop = 0.20f,
                                    borderAlphaBottom = 0.05f,
                                    baseColor = ZenflixColors.SurfaceCard
                                )
                                .clickable { onOpenTitle(item.id) }
                        ) {
                            AsyncImage(
                                model = backdropUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        if (isLite) {
                                            Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))
                                        } else {
                                            Brush.verticalGradient(0.25f to Color.Transparent, 1f to ZenflixColors.Background)
                                        }
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(16.dp)
                            ) {
                                if (logoUrl != null) {
                                    AsyncImage(
                                        model = logoUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .height(54.dp)
                                            .width(210.dp)
                                    )
                                } else {
                                    Text(
                                        text = item.title,
                                        color = Color.White,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = listOfNotNull(
                                        item.year.takeIf { it > 0 }?.toString(),
                                        item.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() },
                                        item.rating?.let { "★ %.1f".format(it) }
                                    ).joinToString("  •  "),
                                    color = ZenflixColors.OnSurfaceMuted,
                                    fontSize = 12.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            onPlayTitle(
                                                item.id,
                                                if (item.isSeries) 1 else null,
                                                if (item.isSeries) 1 else null
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black)
                                    ) {
                                        Icon(ZenflixIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play", fontWeight = FontWeight.Bold)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .zenflixGlass(
                                                shape = CircleShape,
                                                alpha = 0.60f,
                                                borderAlphaTop = 0.28f,
                                                borderAlphaBottom = 0.08f,
                                                baseColor = Color(0xFF0A0F1A)
                                            )
                                            .clickable { onOpenTitle(item.id) }
                                            .padding(horizontal = 18.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Details", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (state.heroItems.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.heroItems.forEachIndexed { idx, _ ->
                                val active = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) Color.White else Color.White.copy(alpha = 0.28f))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Continue Watching Rail
        if (state.continueWatching.isNotEmpty()) {
            item(key = "continue_watching") {
                Column(modifier = Modifier.padding(top = 18.dp)) {
                    Text(
                        text = "Continue Watching",
                        style = ZenflixTypography.RailTitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.continueWatching, key = { "${it.titleId}_${it.episodeKey}" }) { progress ->
                            ContinueWatchingCard(
                                item = progress,
                                onClick = { onOpenTitle(progress.titleId) }
                            )
                        }
                    }
                }
            }
        }

        // Personal Rails (For You / Because You Watched)
        items(state.personalRails, key = { it.id }) { rail ->
            HomeRailRow(rail = rail, onOpenTitle = onOpenTitle)
        }

        // Curated Home Rails
        items(state.rails, key = { it.id }) { rail ->
            HomeRailRow(rail = rail, onOpenTitle = onOpenTitle)
        }

        // Genres Cloud
        if (state.genres.isNotEmpty()) {
            item(key = "genres") {
                Column(modifier = Modifier.padding(top = 18.dp)) {
                    Text(
                        text = "Browse by Genre",
                        style = ZenflixTypography.RailTitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.genres, key = { it }) { genre ->
                            ZenflixFilterPill(
                                label = genre,
                                selected = false,
                                onClick = { onOpenBrowseCategory("", "", genre.lowercase()) }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun HomeRailRow(
    rail: HomeRail,
    onOpenTitle: (String) -> Unit
) {
    Column(modifier = Modifier.padding(top = 18.dp)) {
        Text(
            text = rail.title,
            style = ZenflixTypography.RailTitle,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(rail.items, key = { _, item -> "${rail.id}_${item.id}" }) { index, item ->
                PosterCard(
                    card = item,
                    rankNumber = if (rail.isRanked) index + 1 else null,
                    onClick = { onOpenTitle(item.id) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MobileBrowseScreen(
    vm: SearchViewModel,
    onOpenTitle: (String) -> Unit,
    focusSearchNonce: Int = 0
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val recents by vm.recentSearches.collectAsStateWithLifecycle()
    val displayed = state.displayedResults
    var showFilterSheet by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val resultsListState = rememberLazyListState()
    val bottomClearance = LocalBottomOverlayPadding.current

    LaunchedEffect(Unit) {
        vm.enableDefaultBrowse()
    }

    LaunchedEffect(focusSearchNonce) {
        if (focusSearchNonce > 0) {
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(state.surpriseTitleId) {
        val pick = state.surpriseTitleId
        if (pick != null) {
            vm.clearSurprise()
            onOpenTitle(pick)
        }
    }

    val shouldLoadMoreGrid by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.canLoadMore && !state.hasActiveQuery && displayed.isNotEmpty() && lastVisible >= displayed.size - 8
        }
    }
    LaunchedEffect(shouldLoadMoreGrid) {
        if (shouldLoadMoreGrid) vm.loadMore()
    }

    val shouldLoadMoreList by remember {
        derivedStateOf {
            val lastVisible = resultsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.canLoadMore && state.hasActiveQuery && displayed.isNotEmpty() && lastVisible >= displayed.size - 8
        }
    }
    LaunchedEffect(shouldLoadMoreList) {
        if (shouldLoadMoreList) vm.loadMore()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        // Unified Header: Browse title + count subtitle + Surprise Me + Filters badge button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Browse", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                val formattedTotal = remember(state.total) {
                    java.text.NumberFormat.getIntegerInstance().format(state.total)
                }
                val subtitle = when {
                    state.hasActiveQuery && state.isSearching && displayed.isEmpty() -> "Searching..."
                    state.hasActiveQuery && !state.filter.isDefault && state.rawDisplayedCount > 0 ->
                        "${displayed.size} of ${state.rawDisplayedCount} results"
                    state.hasActiveQuery -> "${displayed.size} results"
                    state.isSearching && displayed.isEmpty() -> "Loading titles..."
                    state.total > 0 && !state.filter.isDefault -> "$formattedTotal matches"
                    state.total > 0 -> "$formattedTotal titles"
                    else -> "Movies, series, anime & more"
                }
                Text(subtitle, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = vm::pickSurprise,
                    modifier = Modifier.zenflixGlass(shape = CircleShape, alpha = 0.72f)
                ) {
                    Icon(ZenflixIcons.Dice, contentDescription = "Surprise Me", tint = ZenflixColors.Secondary)
                }
                IconButton(
                    onClick = { showFilterSheet = true },
                    modifier = Modifier.zenflixGlass(
                        shape = CircleShape,
                        alpha = 0.78f,
                        borderAlphaTop = if (state.filter.isDefault) 0.22f else 0.42f,
                        baseColor = if (state.filter.isDefault) ZenflixColors.Surface else ZenflixColors.SurfaceElevated
                    )
                ) {
                    BadgedBox(
                        badge = {
                            if (state.filter.activeCount > 0) {
                                Badge(containerColor = ZenflixColors.Primary) {
                                    Text("${state.filter.activeCount}", color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                    ) {
                        Icon(
                            ZenflixIcons.Tune,
                            contentDescription = "Filters & Sort",
                            tint = if (state.filter.isDefault) Color.White else ZenflixColors.Secondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Inline Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(48.dp)
                .zenflixGlass(
                    shape = RoundedCornerShape(14.dp),
                    alpha = 0.78f,
                    borderAlphaTop = if (searchFocused) 0.36f else 0.22f,
                    borderAlphaBottom = if (searchFocused) 0.12f else 0.06f,
                    borderWidthDp = if (searchFocused) 1.0f else 0.85f
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ZenflixIcons.Search,
                contentDescription = null,
                tint = if (searchFocused) Color.White else ZenflixColors.OnSurfaceMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.query.isEmpty()) {
                    Text(
                        text = "Search movies, series, anime, cast...",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.query,
                    onValueChange = vm::onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(ZenflixColors.Secondary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (state.query.trim().length >= 2) {
                                vm.commitSearch(state.query)
                            }
                            focusManager.clearFocus()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester)
                        .onFocusChanged { searchFocused = it.isFocused }
                )
            }
            if (state.query.isNotEmpty()) {
                IconButton(
                    onClick = { vm.onQueryChange("") },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = ZenflixIcons.Close,
                        contentDescription = "Clear",
                        tint = ZenflixColors.OnSurfaceMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        val hasActiveFilterChips = state.filter.type != SearchMediaType.ALL ||
            state.filter.genres.isNotEmpty() ||
            state.filter.minRating != null ||
            state.filter.exactYear != null ||
            state.filter.yearRange != SearchYearRange.ANY ||
            state.filter.runtimeRange != SearchRuntimeRange.ANY ||
            state.filter.status != SearchSeriesStatus.ANY ||
            state.filter.country.isNotBlank() ||
            state.filter.language.isNotBlank() ||
            state.filter.service.isNotBlank() ||
            state.filter.uhdOnly ||
            state.filter.playableOnly

        if (hasActiveFilterChips) {
            Spacer(Modifier.height(10.dp))

            // Single compact strip of active removable filters only
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.filter.type != SearchMediaType.ALL) {
                    item(key = "sel_type") {
                        ZenflixFilterPill(
                            label = "${state.filter.type.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(type = SearchMediaType.ALL) } }
                        )
                    }
                }
                items(state.filter.genres, key = { "sel_$it" }) { selectedGenre ->
                    ZenflixFilterPill(
                        label = "$selectedGenre ×",
                        selected = true,
                        onClick = { vm.toggleGenre(selectedGenre) }
                    )
                }
                if (state.filter.minRating != null) {
                    item(key = "sel_rating") {
                        val rLabel = if (state.filter.minRating!! % 1.0 == 0.0) {
                            "${state.filter.minRating!!.toInt()}+ ★ ×"
                        } else {
                            "${state.filter.minRating}+ ★ ×"
                        }
                        ZenflixFilterPill(
                            label = rLabel,
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(minRating = null) } }
                        )
                    }
                }
                if (state.filter.exactYear != null) {
                    item(key = "sel_exact_year") {
                        ZenflixFilterPill(
                            label = "${state.filter.exactYear} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(exactYear = null) } }
                        )
                    }
                } else if (state.filter.yearRange != SearchYearRange.ANY) {
                    item(key = "sel_year_range") {
                        ZenflixFilterPill(
                            label = "${state.filter.yearRange.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(yearRange = SearchYearRange.ANY) } }
                        )
                    }
                }
                if (state.filter.runtimeRange != SearchRuntimeRange.ANY) {
                    item(key = "sel_runtime") {
                        ZenflixFilterPill(
                            label = "${state.filter.runtimeRange.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(runtimeRange = SearchRuntimeRange.ANY) } }
                        )
                    }
                }
                if (state.filter.status != SearchSeriesStatus.ANY) {
                    item(key = "sel_status") {
                        ZenflixFilterPill(
                            label = "${state.filter.status.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(status = SearchSeriesStatus.ANY) } }
                        )
                    }
                }
                if (state.filter.country.isNotBlank()) {
                    val cLabel = SEARCH_COUNTRY_OPTIONS.firstOrNull { it.apiValue == state.filter.country }?.label
                        ?: state.filter.country
                    item(key = "sel_country") {
                        ZenflixFilterPill(
                            label = "$cLabel ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(country = "") } }
                        )
                    }
                }
                if (state.filter.language.isNotBlank()) {
                    val lLabel = SEARCH_LANGUAGE_OPTIONS.firstOrNull { it.apiValue == state.filter.language }?.label
                        ?: state.filter.language.uppercase()
                    item(key = "sel_lang") {
                        ZenflixFilterPill(
                            label = "$lLabel ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(language = "") } }
                        )
                    }
                }
                if (state.filter.service.isNotBlank()) {
                    val sLabel = SEARCH_SERVICE_OPTIONS.firstOrNull { it.apiValue == state.filter.service }?.label
                        ?: state.filter.service
                    item(key = "sel_service") {
                        ZenflixFilterPill(
                            label = "$sLabel ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(service = "") } }
                        )
                    }
                }
                if (state.filter.uhdOnly) {
                    item(key = "sel_uhd") {
                        ZenflixFilterPill(
                            label = "4K UHD ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(uhdOnly = false) } }
                        )
                    }
                }
                if (state.filter.playableOnly) {
                    item(key = "sel_playable") {
                        ZenflixFilterPill(
                            label = "Playable ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(playableOnly = false) } }
                        )
                    }
                }
                item(key = "quick_reset") {
                    ZenflixFilterPill(
                        label = "Reset",
                        selected = false,
                        onClick = vm::resetFilters
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (searchFocused && !state.hasActiveQuery && state.filter.isDefault) {
            SearchEmptyDiscoveryHub(
                recentSearches = recents,
                bottomClearance = bottomClearance,
                onSelectRecent = {
                    vm.onQueryChange(it)
                    focusManager.clearFocus()
                },
                onApplyPreset = { preset ->
                    vm.applyPreset(preset)
                    focusManager.clearFocus()
                },
                onPickGenre = { genre ->
                    vm.toggleGenre(genre)
                    focusManager.clearFocus()
                },
                onOpenAllFilters = {
                    focusManager.clearFocus()
                    showFilterSheet = true
                },
                onDismissSearch = { focusManager.clearFocus() }
            )
        } else {
            val formattedTotal = remember(state.total) {
                java.text.NumberFormat.getIntegerInstance().format(state.total)
            }
            val captionLabel = when {
                state.hasActiveQuery && state.isSearching && displayed.isEmpty() -> "Searching catalog..."
                state.hasActiveQuery -> "Matching titles"
                state.isSearching && displayed.isEmpty() -> "Finding matching titles..."
                !state.filter.isDefault && state.total > 0 ->
                    if (displayed.size < state.rawDisplayedCount) {
                        "${displayed.size} shown of $formattedTotal matches"
                    } else {
                        "Filtered results"
                    }
                else -> "Popular catalog"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(captionLabel, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                Text(
                    text = "Sort: ${state.filter.sort.label}",
                    color = ZenflixColors.Secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { showFilterSheet = true }
                )
            }

            if (state.isSearching && displayed.isEmpty()) {
                if (state.hasActiveQuery) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        ListRowsSkeleton(rowCount = 6, showThumb = true, bottomClearance = bottomClearance)
                    }
                } else {
                    PosterGridSkeleton(bottomClearance = bottomClearance)
                }
            } else if (!state.isSearching && displayed.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = when {
                            state.hasActiveQuery && state.rawDisplayedCount > 0 && !state.filter.isDefault ->
                                "No matches for \"${state.query.trim()}\" with these filters"
                            state.hasActiveQuery -> "No results found for \"${state.query.trim()}\""
                            else -> "No titles match these combined filters"
                        },
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 14.sp
                    )
                    if (state.error != null) {
                        Text(
                            text = state.error ?: "",
                            color = ZenflixColors.OnSurfaceMuted.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { showFilterSheet = true }) {
                            Text("Adjust Filters")
                        }
                        if (!state.filter.isDefault) {
                            OutlinedButton(onClick = vm::resetFilters) {
                                Text("Reset Filters")
                            }
                        }
                    }
                }
            } else if (state.hasActiveQuery) {
                LazyColumn(
                    state = resultsListState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 4.dp,
                        end = 16.dp,
                        bottom = bottomClearance + 16.dp
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayed, key = { it.id }) { card ->
                        SearchResultRow(card = card) {
                            vm.commitSearch(state.query)
                            onOpenTitle(card.id)
                        }
                    }
                    if (state.isLoadingMore) {
                        item(key = "loading_more_list") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 4.dp,
                        end = 16.dp,
                        bottom = bottomClearance + 20.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayed, key = { it.id }) { card ->
                        PosterCard(
                            card = card,
                            onClick = { onOpenTitle(card.id) },
                            widthDp = 120
                        )
                    }
                    if (state.isLoadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        SearchFilterModalSheet(
            state = state,
            onDismiss = { showFilterSheet = false },
            onUpdateFilter = vm::updateFilter,
            onToggleGenre = vm::toggleGenre,
            onReset = {
                vm.resetFilters()
                showFilterSheet = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchEmptyDiscoveryHub(
    recentSearches: List<String>,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onSelectRecent: (String) -> Unit,
    onApplyPreset: (SearchDiscoveryPreset) -> Unit,
    onPickGenre: (String) -> Unit,
    onOpenAllFilters: () -> Unit,
    onDismissSearch: () -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomClearance + 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (recentSearches.isNotEmpty()) {
            item(key = "recents") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Recent Searches",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Back to grid",
                            color = ZenflixColors.Secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable(onClick = onDismissSearch)
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentSearches) { q ->
                            ZenflixFilterPill(
                                label = q,
                                selected = false,
                                onClick = { onSelectRecent(q) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "presets_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Discover by Filter Combos",
                        style = ZenflixTypography.RailTitle.copy(fontSize = 17.sp)
                    )
                    Text(
                        text = "Pick a combination or use Filters without typing",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (recentSearches.isEmpty()) {
                        Text(
                            text = "Grid",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable(onClick = onDismissSearch)
                        )
                    }
                    Text(
                        text = "Custom",
                        color = ZenflixColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onOpenAllFilters)
                    )
                }
            }
        }

        items(SEARCH_DISCOVERY_PRESETS.chunked(2)) { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { preset ->
                    SearchPresetCard(
                        preset = preset,
                        onClick = { onApplyPreset(preset) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        item(key = "genre_starter") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Explore Genres",
                    style = ZenflixTypography.RailTitle.copy(fontSize = 16.sp)
                )
                val starterGenres = listOf(
                    "Action", "Adventure", "Fantasy", "Sci-Fi", "Thriller",
                    "Comedy", "Drama", "Mystery", "Horror", "Romance",
                    "Supernatural", "Slice of Life", "Psychological", "Mecha", "Shounen"
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    starterGenres.forEach { genre ->
                        ZenflixFilterPill(
                            label = genre,
                            selected = false,
                            onClick = { onPickGenre(genre) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPresetCard(
    preset: SearchDiscoveryPreset,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .zenflixGlass(
                shape = RoundedCornerShape(14.dp),
                alpha = 0.78f,
                borderAlphaTop = 0.22f,
                borderAlphaBottom = 0.06f
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = preset.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = preset.subtitle,
            color = ZenflixColors.Secondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterModalSheet(
    state: SearchUiState,
    onDismiss: () -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onToggleGenre: (String) -> Unit,
    onReset: () -> Unit
) {
    var showAllGenres by remember { mutableStateOf(false) }
    val genreChoices = remember(state.availableGenres, state.filter.type, state.filter.genres, showAllGenres) {
        val base = if (state.filter.type.isAnimeFamily) ANIME_SEARCH_GENRES else DEFAULT_SEARCH_GENRES
        val combined = (base + state.availableGenres + state.filter.genres)
            .distinctBy { it.trim().lowercase() }
        if (showAllGenres || combined.size <= 14) combined else {
            val selectedFirst = state.filter.genres
            val rest = combined.filterNot { g -> selectedFirst.any { it.equals(g, ignoreCase = true) } }
            (selectedFirst + rest).take(14)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ZenflixColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Search & Discovery Filters", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (state.filter.isDefault) {
                            "Combine type, multiple genres, era, runtime & more"
                        } else {
                            "${state.filter.activeCount} active filter${if (state.filter.activeCount == 1) "" else "s"}"
                        },
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp
                    )
                }
                TextButton(onClick = onReset) {
                    Text("Reset All")
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FilterSectionHeader("Type & Category")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SearchMediaType.entries.forEach { mediaType ->
                        ZenflixFilterPill(
                            label = mediaType.label,
                            selected = state.filter.type == mediaType,
                            onClick = { onUpdateFilter { it.copy(type = mediaType) } }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterSectionHeader(
                        if (state.filter.type.isAnimeFamily) "Anime Genres (Combine Multiple)"
                        else "Genres (Combine Multiple)"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.filter.genres.isNotEmpty()) {
                            Text(
                                text = "Clear (${state.filter.genres.size})",
                                color = ZenflixColors.Secondary,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    onUpdateFilter { it.copy(genres = emptyList()) }
                                }
                            )
                        }
                        if (state.availableGenres.size > 14) {
                            Text(
                                text = if (showAllGenres) "Less" else "Show all",
                                color = ZenflixColors.Secondary,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { showAllGenres = !showAllGenres }
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ZenflixFilterPill(
                        label = "All Genres",
                        selected = state.filter.genres.isEmpty(),
                        onClick = { onUpdateFilter { it.copy(genres = emptyList()) } }
                    )
                    genreChoices.forEach { genre ->
                        ZenflixFilterPill(
                            label = genre,
                            selected = state.filter.hasGenre(genre),
                            onClick = { onToggleGenre(genre) }
                        )
                    }
                }

                FilterSectionHeader("Sort By")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchSort.entries) { sortOpt ->
                        ZenflixFilterPill(
                            label = sortOpt.label,
                            selected = state.filter.sort == sortOpt,
                            onClick = { onUpdateFilter { it.copy(sort = sortOpt) } }
                        )
                    }
                }

                FilterSectionHeader("Minimum Rating")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(null to "Any", 6.0 to "6+", 7.0 to "7+", 7.5 to "7.5+", 8.0 to "8+", 8.5 to "8.5+")) { (ratingVal, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.minRating == ratingVal,
                            onClick = { onUpdateFilter { it.copy(minRating = ratingVal) } }
                        )
                    }
                }

                FilterSectionHeader("Release Year & Era")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Any Year",
                            selected = state.filter.exactYear == null && state.filter.yearRange == SearchYearRange.ANY,
                            onClick = { onUpdateFilter { it.copy(yearRange = SearchYearRange.ANY, exactYear = null) } }
                        )
                    }
                    items(SEARCH_EXACT_YEARS) { yr ->
                        ZenflixFilterPill(
                            label = yr.toString(),
                            selected = state.filter.exactYear == yr,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(
                                        exactYear = if (it.exactYear == yr) null else yr,
                                        yearRange = SearchYearRange.ANY
                                    )
                                }
                            }
                        )
                    }
                    items(SearchYearRange.entries.filter { it != SearchYearRange.ANY }) { yr ->
                        ZenflixFilterPill(
                            label = yr.label,
                            selected = state.filter.exactYear == null && state.filter.yearRange == yr,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(
                                        yearRange = if (it.yearRange == yr) SearchYearRange.ANY else yr,
                                        exactYear = null
                                    )
                                }
                            }
                        )
                    }
                }

                FilterSectionHeader("Runtime / Length")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchRuntimeRange.entries) { rt ->
                        ZenflixFilterPill(
                            label = rt.label,
                            selected = state.filter.runtimeRange == rt,
                            onClick = { onUpdateFilter { it.copy(runtimeRange = rt) } }
                        )
                    }
                }

                if (state.filter.type == SearchMediaType.ALL || state.filter.type.isSeriesLike) {
                    FilterSectionHeader("Series & Anime Status")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchSeriesStatus.entries.forEach { st ->
                            ZenflixFilterPill(
                                label = st.label,
                                selected = state.filter.status == st,
                                onClick = { onUpdateFilter { it.copy(status = st) } }
                            )
                        }
                    }
                }

                FilterSectionHeader("Country / Region")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Any Country",
                            selected = state.filter.country.isBlank(),
                            onClick = { onUpdateFilter { it.copy(country = "") } }
                        )
                    }
                    items(SEARCH_COUNTRY_OPTIONS) { opt ->
                        ZenflixFilterPill(
                            label = opt.label,
                            selected = state.filter.country == opt.apiValue,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(country = if (it.country == opt.apiValue) "" else opt.apiValue)
                                }
                            }
                        )
                    }
                }

                FilterSectionHeader("Original Language")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Any Language",
                            selected = state.filter.language.isBlank(),
                            onClick = { onUpdateFilter { it.copy(language = "") } }
                        )
                    }
                    items(SEARCH_LANGUAGE_OPTIONS) { opt ->
                        ZenflixFilterPill(
                            label = opt.label,
                            selected = state.filter.language == opt.apiValue,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(language = if (it.language == opt.apiValue) "" else opt.apiValue)
                                }
                            }
                        )
                    }
                }

                FilterSectionHeader("Streaming Platform")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Any Service",
                            selected = state.filter.service.isBlank(),
                            onClick = { onUpdateFilter { it.copy(service = "") } }
                        )
                    }
                    items(SEARCH_SERVICE_OPTIONS) { opt ->
                        ZenflixFilterPill(
                            label = opt.label,
                            selected = state.filter.service == opt.apiValue,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(service = if (it.service == opt.apiValue) "" else opt.apiValue)
                                }
                            }
                        )
                    }
                }

                FilterSectionHeader("Quality & Availability")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZenflixFilterPill(
                        label = "4K UHD Only",
                        selected = state.filter.uhdOnly,
                        onClick = { onUpdateFilter { it.copy(uhdOnly = !it.uhdOnly) } }
                    )
                    ZenflixFilterPill(
                        label = "Playable Only",
                        selected = state.filter.playableOnly,
                        onClick = { onUpdateFilter { it.copy(playableOnly = !it.playableOnly) } }
                    )
                }

                Spacer(Modifier.height(6.dp))
            }

            val buttonLabel = when {
                state.isSearching -> "Loading Results..."
                state.total > 0 && !state.filter.isDefault -> {
                    val fmt = java.text.NumberFormat.getIntegerInstance().format(state.total)
                    "Show $fmt Matches"
                }
                state.displayedResults.isNotEmpty() -> "Show ${state.displayedResults.size} Results"
                else -> "Done"
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Text(buttonLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun FilterSectionHeader(text: String) {
    Text(
        text = text,
        color = ZenflixColors.OnSurfaceMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SearchResultRow(card: TitleCard, onClick: () -> Unit) {
    val posterUrl = ImageUrlResolver.resolvePoster(card.poster, 240)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zenflixGlass(
                shape = RoundedCornerShape(12.dp),
                alpha = 0.86f,
                borderAlphaTop = 0.14f,
                borderAlphaBottom = 0.04f,
                borderWidthDp = 0.75f
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = posterUrl,
            contentDescription = card.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .background(ZenflixColors.SurfaceCard)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(card.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val typeLabel = when {
                card.isAnime && card.isSeries -> "Anime Series"
                card.isAnime -> "Anime Movie"
                card.isSeries -> "Series"
                else -> "Movie"
            }
            val info = listOfNotNull(
                card.year.takeIf { it > 0 }?.toString(),
                typeLabel,
                card.runtimeMinutes.takeIf { it > 0 }?.let { formatDurationMinutes(it) },
                card.rating?.let { "★ %.1f".format(it) }
            ).joinToString(" · ")
            if (info.isNotBlank()) {
                Text(info, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (card.genres.isNotEmpty()) {
                Text(
                    text = card.genres.take(3).joinToString(" · "),
                    color = ZenflixColors.OnSurfaceMuted.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (card.why.size >= 2) {
                Text("Match: ${card.why[1]}", color = ZenflixColors.Secondary, fontSize = 11.sp)
            }
        }
        if (card.isUhd) {
            BadgePill("4K", textColor = ZenflixColors.Secondary)
        }
    }
}
