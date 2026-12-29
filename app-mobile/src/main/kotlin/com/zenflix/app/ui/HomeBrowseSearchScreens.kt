package com.zenflix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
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
import com.zenflix.core.ui.vm.BrowseViewModel
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.SearchMediaType
import com.zenflix.core.ui.vm.SearchSort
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileBrowseScreen(
    vm: BrowseViewModel,
    onOpenTitle: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showFilterSheet by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(state.surpriseTitleId) {
        val pick = state.surpriseTitleId
        if (pick != null) {
            vm.clearSurprise()
            onOpenTitle(pick)
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= state.items.size - 8 && state.items.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) vm.loadMore()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Browse", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (state.total > 0) {
                    val formatted = java.text.NumberFormat.getIntegerInstance().format(state.total)
                    Text("$formatted titles", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                }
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
                    modifier = Modifier.zenflixGlass(shape = CircleShape, alpha = 0.72f)
                ) {
                    Icon(ZenflixIcons.Filter, contentDescription = "Filters", tint = Color.White)
                }
            }
        }

        // Quick Type Chips
        LazyRow(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val chips = listOf(
                Triple("All", "", ""),
                Triple("Films", "movie", ""),
                Triple("Series", "tv", ""),
                Triple("Anime", "", "anime"),
                Triple("K-Drama", "", "kdrama"),
                Triple("Cartoons", "", "cartoons")
            )
            items(chips) { (label, t, c) ->
                val selected = state.filter.type == t && state.filter.cat == c
                ZenflixFilterPill(
                    label = label,
                    selected = selected,
                    onClick = { vm.applyFilter { it.copy(type = t, cat = c) } }
                )
            }
        }

        val bottomClearance = LocalBottomOverlayPadding.current
        if (state.isLoading && state.items.isEmpty()) {
            PosterGridSkeleton(bottomClearance = bottomClearance)
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = bottomClearance + 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.items, key = { it.id }) { card ->
                    PosterCard(
                        card = card,
                        onClick = { onOpenTitle(card.id) },
                        widthDp = 120
                    )
                }
                if (state.isLoadingMore) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = ZenflixColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Filters & Sort", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { vm.resetFilters(); showFilterSheet = false }) { Text("Reset") }
                }
                Text("Sort By", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val sorts = listOf("popular" to "Popular", "rating" to "Top Rated", "votes" to "Most Voted", "new" to "Newest", "box" to "Box Office", "az" to "A–Z")
                    items(sorts) { (key, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.sort == key,
                            onClick = { vm.applyFilter { it.copy(sort = key) } }
                        )
                    }
                }
                Text("Minimum Rating", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("" to "Any", "6" to "6+", "7" to "7+", "8" to "8+")) { (valStr, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.minRating == valStr,
                            onClick = { vm.applyFilter { it.copy(minRating = valStr) } }
                        )
                    }
                }
                Text("Genre", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val genres = listOf("", "action", "adventure", "animation", "comedy", "crime", "drama", "fantasy", "horror", "mystery", "romance", "sci-fi", "thriller")
                    items(genres) { g ->
                        ZenflixFilterPill(
                            label = if (g.isEmpty()) "All" else g.replaceFirstChar { it.uppercase() },
                            selected = state.filter.genre == g,
                            onClick = { vm.applyFilter { it.copy(genre = g) } }
                        )
                    }
                }
                Text("Awards", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("" to "Any", "oscar" to "Oscar", "emmy" to "Emmy", "bafta" to "BAFTA")) { (k, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.award == k,
                            onClick = { vm.applyFilter { it.copy(award = k) } }
                        )
                    }
                }
                Button(
                    onClick = { showFilterSheet = false },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) { Text("Done") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileSearchScreen(
    vm: SearchViewModel,
    onOpenTitle: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val recents by vm.recentSearches.collectAsStateWithLifecycle()
    val displayed = state.displayedResults
    var showFilterSheet by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(start = 16.dp, top = 12.dp, end = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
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
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Search titles, actors, anime...",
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
            IconButton(
                onClick = { showFilterSheet = true },
                modifier = Modifier
                    .size(50.dp)
                    .zenflixGlass(
                        shape = RoundedCornerShape(14.dp),
                        alpha = 0.78f,
                        borderAlphaTop = if (state.filter.isDefault) 0.22f else 0.34f,
                        baseColor = if (state.filter.isDefault) ZenflixColors.Surface else ZenflixColors.Primary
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
                        ZenflixIcons.Filter,
                        contentDescription = "Search Filters",
                        tint = if (state.filter.isDefault) Color.White else ZenflixColors.Secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(SearchMediaType.entries) { mediaType ->
                ZenflixFilterPill(
                    label = mediaType.label,
                    selected = state.filter.type == mediaType,
                    onClick = { vm.updateFilter { it.copy(type = mediaType) } }
                )
            }
            item {
                ZenflixFilterPill(
                    label = "4K UHD",
                    selected = state.filter.uhdOnly,
                    onClick = { vm.updateFilter { it.copy(uhdOnly = !it.uhdOnly) } }
                )
            }
            item {
                ZenflixFilterPill(
                    label = "7+ ★",
                    selected = state.filter.minRating == 7.0,
                    onClick = {
                        vm.updateFilter {
                            it.copy(minRating = if (it.minRating == 7.0) null else 7.0)
                        }
                    }
                )
            }
            if (state.filter.genre.isNotBlank()) {
                item {
                    ZenflixFilterPill(
                        label = "${state.filter.genre} ×",
                        selected = true,
                        onClick = { vm.updateFilter { it.copy(genre = "") } }
                    )
                }
            }
            if (state.filter.yearRange != SearchYearRange.ANY) {
                item {
                    ZenflixFilterPill(
                        label = "${state.filter.yearRange.label} ×",
                        selected = true,
                        onClick = { vm.updateFilter { it.copy(yearRange = SearchYearRange.ANY) } }
                    )
                }
            }
            if (!state.filter.isDefault) {
                item {
                    ZenflixFilterPill(
                        label = "Reset",
                        selected = false,
                        onClick = vm::resetFilters
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (state.query.trim().length < 2) {
            if (recents.isNotEmpty()) {
                Text("Recent Searches", color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recents) { q ->
                        ZenflixFilterPill(
                            label = q,
                            selected = false,
                            onClick = { vm.onQueryChange(q) }
                        )
                    }
                }
            } else {
                Text(
                    "Type at least 2 characters to search, or preset your filters above.",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            val countLabel = when {
                state.isSearching && displayed.isEmpty() -> "Searching..."
                !state.filter.isDefault && state.rawDisplayedCount > 0 -> "${displayed.size} of ${state.rawDisplayedCount} results"
                else -> "${displayed.size} results"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(countLabel, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                Text(
                    "Sort: ${state.filter.sort.label}",
                    color = ZenflixColors.Secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { showFilterSheet = true }
                )
            }

            val bottomClearance = LocalBottomOverlayPadding.current
            if (state.isSearching && displayed.isEmpty()) {
                ListRowsSkeleton(rowCount = 6, showThumb = true, bottomClearance = bottomClearance)
            } else if (!state.isSearching && displayed.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (state.rawDisplayedCount > 0 && !state.filter.isDefault) {
                            "No matches for the selected filters"
                        } else {
                            "No results found for \"${state.query.trim()}\""
                        },
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 14.sp
                    )
                    if (!state.filter.isDefault) {
                        OutlinedButton(onClick = vm::resetFilters) {
                            Text("Reset Filters")
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = bottomClearance + 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayed, key = { it.id }) { card ->
                        SearchResultRow(card = card) {
                            vm.commitSearch(state.query)
                            onOpenTitle(card.id)
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = ZenflixColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Search Filters", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { vm.resetFilters(); showFilterSheet = false }) {
                        Text("Reset")
                    }
                }

                Text("Type", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchMediaType.entries) { mediaType ->
                        ZenflixFilterPill(
                            label = mediaType.label,
                            selected = state.filter.type == mediaType,
                            onClick = { vm.updateFilter { it.copy(type = mediaType) } }
                        )
                    }
                }

                Text("Sort By", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchSort.entries) { sortOpt ->
                        ZenflixFilterPill(
                            label = sortOpt.label,
                            selected = state.filter.sort == sortOpt,
                            onClick = { vm.updateFilter { it.copy(sort = sortOpt) } }
                        )
                    }
                }

                Text("Genre", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "All",
                            selected = state.filter.genre.isBlank(),
                            onClick = { vm.updateFilter { it.copy(genre = "") } }
                        )
                    }
                    items(state.availableGenres) { genre ->
                        ZenflixFilterPill(
                            label = genre,
                            selected = state.filter.genre.equals(genre, ignoreCase = true),
                            onClick = {
                                vm.updateFilter {
                                    it.copy(genre = if (it.genre.equals(genre, ignoreCase = true)) "" else genre)
                                }
                            }
                        )
                    }
                }

                Text("Release Year", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchYearRange.entries) { yr ->
                        ZenflixFilterPill(
                            label = yr.label,
                            selected = state.filter.yearRange == yr,
                            onClick = { vm.updateFilter { it.copy(yearRange = yr) } }
                        )
                    }
                }

                Text("Minimum Rating", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(null to "Any", 6.0 to "6+", 7.0 to "7+", 8.0 to "8+")) { (ratingVal, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.minRating == ratingVal,
                            onClick = { vm.updateFilter { it.copy(minRating = ratingVal) } }
                        )
                    }
                }

                Text("Quality & Availability", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZenflixFilterPill(
                        label = "4K UHD Only",
                        selected = state.filter.uhdOnly,
                        onClick = { vm.updateFilter { it.copy(uhdOnly = !it.uhdOnly) } }
                    )
                    ZenflixFilterPill(
                        label = "Playable Only",
                        selected = state.filter.playableOnly,
                        onClick = { vm.updateFilter { it.copy(playableOnly = !it.playableOnly) } }
                    )
                }

                Button(
                    onClick = { showFilterSheet = false },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) { Text("Done") }
            }
        }
    }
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
            val info = listOfNotNull(
                card.year.takeIf { it > 0 }?.toString(),
                if (card.isAnime) "Anime" else if (card.isSeries) "Series" else "Film",
                card.runtimeMinutes.takeIf { it > 0 }?.let { formatDurationMinutes(it) },
                card.rating?.let { "★ %.1f".format(it) }
            ).joinToString(" · ")
            if (info.isNotBlank()) {
                Text(info, color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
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
