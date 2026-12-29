@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.zenflix.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.profileAvatarColor
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.AppUpdateUiState
import com.zenflix.core.ui.vm.BrowseUiState
import com.zenflix.core.ui.vm.BrowseViewModel
import com.zenflix.core.ui.vm.HomeUiState
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.LibraryUiState
import com.zenflix.core.ui.vm.LibraryViewModel
import com.zenflix.core.ui.vm.SearchFilter
import com.zenflix.core.ui.vm.SearchMediaType
import com.zenflix.core.ui.vm.SearchSort
import com.zenflix.core.ui.vm.SearchUiState
import com.zenflix.core.ui.vm.SearchViewModel
import com.zenflix.core.ui.vm.SearchYearRange
import com.zenflix.core.ui.vm.TonightUiState
import com.zenflix.core.ui.vm.TonightViewModel

@Composable
fun TvHomeScreen(
    vm: HomeViewModel,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    TvHomeContent(
        state = state,
        onRetry = vm::loadHome,
        onOpenTitle = onOpenTitle,
        onPlayTitle = onPlayTitle
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHomeContent(
    state: HomeUiState,
    onRetry: () -> Unit,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit
) {
    val isLite = LocalLiteMode.current
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current

    if (state.isLoading && state.rails.isEmpty()) {
        TvHomeSkeleton(metrics = metrics)
        return
    }

    if (state.error != null && state.rails.isEmpty() && state.heroItems.isEmpty()) {
        val retryFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ZenflixColors.Background)
                .padding(horizontal = metrics.horizontalPadding, vertical = topBarClearance),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.85f
                    )
                    .padding(horizontal = 36.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.error ?: "Could not load catalog", color = Color.White, fontSize = 16.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.colors(containerColor = ZenflixColors.Primary, contentColor = Color.White),
                    modifier = Modifier.focusRequester(retryFocus)
                ) {
                    Text("Retry", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val heroPlayFocus = remember { FocusRequester() }
    var heroIdx by remember(state.heroItems) { mutableIntStateOf(0) }
    val hero = state.heroItems.getOrNull(heroIdx) ?: state.heroItems.firstOrNull()

    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(ZenflixColors.Background),
            contentPadding = PaddingValues(bottom = 44.dp)
        ) {
        // Widescreen 10-foot Hero Spotlight
        if (hero != null) {
            item(key = "tv_hero") {
                LaunchedEffect(hero.id) {
                    runCatching { heroPlayFocus.requestFocus() }
                }
                val backdropUrl = ImageUrlResolver.resolveBackdrop(hero.backdrop, 1280)
                    ?: ImageUrlResolver.resolvePoster(hero.poster, 480)
                val logoUrl = ImageUrlResolver.resolveLogo(hero.logo, 400)
                val accent = parseHexColorOrDefault(hero.accentHex, ZenflixColors.Primary)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(metrics.heroHeight)
                ) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = hero.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Deep cinematic horizontal scrim for left spotlight info
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isLite) {
                                    Brush.horizontalGradient(
                                        0f to Color.Black.copy(alpha = 0.94f),
                                        0.52f to Color.Black.copy(alpha = 0.65f),
                                        0.85f to Color.Transparent
                                    )
                                } else {
                                    Brush.horizontalGradient(
                                        0f to ZenflixColors.Background,
                                        0.48f to ZenflixColors.Background.copy(alpha = 0.72f),
                                        0.82f to Color.Transparent
                                    )
                                }
                            )
                    )
                    // Bottom edge dissolve into main catalog rail background
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.48f to Color.Transparent,
                                    1f to ZenflixColors.Background
                                )
                            )
                    )

                    // Left spotlight metadata & CTAs
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(
                                start = metrics.horizontalPadding,
                                end = metrics.horizontalPadding,
                                top = topBarClearance + 8.dp,
                                bottom = if (metrics.isCompact) 18.dp else 28.dp
                            )
                            .widthIn(max = metrics.heroContentMaxWidth)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BadgePill(
                                text = if (hero.isSeries) "SERIES" else "MOVIE",
                                containerColor = accent.copy(alpha = 0.90f),
                                textColor = Color.White
                            )
                            if (hero.isUhd) {
                                BadgePill(
                                    text = "4K UHD",
                                    containerColor = Color(0xFF0A0F1A).copy(alpha = 0.78f),
                                    textColor = ZenflixColors.Secondary
                                )
                            }
                            hero.rating?.let { r ->
                                BadgePill(
                                    text = "★ %.1f".format(r),
                                    containerColor = Color(0xFF0A0F1A).copy(alpha = 0.78f),
                                    textColor = ZenflixColors.Gold
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        if (logoUrl != null) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = hero.title,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .height(if (metrics.isCompact) 54.dp else 82.dp)
                                    .width(if (metrics.isCompact) 220.dp else 320.dp)
                            )
                        } else {
                            Text(
                                text = hero.title,
                                color = Color.White,
                                fontSize = if (metrics.isCompact) 24.sp else 36.sp,
                                fontWeight = FontWeight.Black,
                                lineHeight = if (metrics.isCompact) 28.sp else 40.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        val metaText = listOfNotNull(
                            hero.year.takeIf { it > 0 }?.toString(),
                            hero.genres.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                            when {
                                hero.isSeries && hero.seasonCount > 0 -> "${hero.seasonCount} Seasons"
                                hero.runtimeMinutes > 0 -> "${hero.runtimeMinutes} min"
                                else -> null
                            }
                        ).joinToString("  •  ")
                        if (metaText.isNotBlank()) {
                            Text(
                                text = metaText,
                                color = ZenflixColors.OnSurfaceMuted,
                                fontSize = if (metrics.isCompact) 12.sp else 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    onPlayTitle(hero.id, if (hero.isSeries) 1 else null, if (hero.isSeries) 1 else null)
                                },
                                colors = ButtonDefaults.colors(
                                    containerColor = accent,
                                    contentColor = Color.Black,
                                    focusedContainerColor = Color.White,
                                    focusedContentColor = Color.Black
                                ),
                                border = ButtonDefaults.border(
                                    focusedBorder = Border(BorderStroke(2.dp, Color.White))
                                ),
                                modifier = Modifier.focusRequester(heroPlayFocus)
                            ) {
                                Icon(ZenflixIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Play", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onOpenTitle(hero.id) },
                                colors = OutlinedButtonDefaults.colors(
                                    containerColor = ZenflixColors.Surface.copy(alpha = 0.72f),
                                    contentColor = Color.White,
                                    focusedContainerColor = Color.White.copy(alpha = 0.22f),
                                    focusedContentColor = Color.White
                                ),
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))),
                                    focusedBorder = Border(BorderStroke(2.dp, Color.White))
                                )
                            ) {
                                Text("More Info", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Bottom-right spotlight indicator dots + next spotlight button when multiple heroes
                    if (state.heroItems.size > 1) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(horizontal = metrics.horizontalPadding, vertical = 28.dp)
                                .zenflixGlass(
                                    shape = CircleShape,
                                    alpha = 0.68f,
                                    borderAlphaTop = 0.22f,
                                    borderAlphaBottom = 0.06f
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.heroItems.forEachIndexed { idx, _ ->
                                val active = idx == heroIdx
                                Surface(
                                    onClick = { heroIdx = idx },
                                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (active) Color.White else Color.White.copy(alpha = 0.30f),
                                        focusedContainerColor = ZenflixColors.Primary
                                    ),
                                    modifier = Modifier.size(width = if (active) 18.dp else 7.dp, height = 7.dp)
                                ) {}
                            }
                        }
                    }
                }
            }
        }

        // Continue Watching Rail
        if (state.continueWatching.isNotEmpty()) {
            item(key = "tv_cw") {
                Column(Modifier.padding(top = 10.dp)) {
                    Text(
                        text = "Continue Watching",
                        color = Color.White,
                        fontSize = if (metrics.isCompact) 17.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        items(state.continueWatching, key = { "${it.titleId}_${it.episodeKey}" }) { cw ->
                            val card = cw.titleSnapshot ?: return@items
                            TvContinueWatchingCard(
                                cw = cw,
                                card = card,
                                widthDp = metrics.continueWidth,
                                onClick = { onOpenTitle(cw.titleId) }
                            )
                        }
                    }
                }
            }
        }

        // Personal & Curated Rails
        items(state.personalRails + state.rails, key = { it.id }) { rail ->
            TvHomeRailSection(rail = rail, metrics = metrics, onOpenTitle = onOpenTitle)
        }
    }
    }
}

@Composable
private fun TvHomeRailSection(rail: HomeRail, metrics: TvMetrics, onOpenTitle: (String) -> Unit) {
    Column(Modifier.padding(top = 16.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = metrics.horizontalPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = rail.title,
                color = Color.White,
                fontSize = if (metrics.isCompact) 17.sp else 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (rail.isRanked) {
                BadgePill(
                    text = "TOP ${rail.items.size}",
                    containerColor = ZenflixColors.Primary.copy(alpha = 0.22f),
                    textColor = ZenflixColors.Secondary
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.focusGroup()
        ) {
            itemsIndexed(rail.items, key = { _, item -> "${rail.id}_${item.id}" }) { idx, item ->
                TvFocusPosterCard(
                    card = item,
                    rankNumber = if (rail.isRanked) idx + 1 else null,
                    widthDp = metrics.posterWidth,
                    onClick = { onOpenTitle(item.id) }
                )
            }
        }
    }
}

@Composable
fun TvBrowseScreen(
    vm: BrowseViewModel,
    onOpenTitle: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.surpriseTitleId) {
        state.surpriseTitleId?.let {
            vm.clearSurprise()
            onOpenTitle(it)
        }
    }

    TvBrowseContent(
        state = state,
        onApplyFilter = vm::applyFilter,
        onResetFilters = vm::resetFilters,
        onLoadMore = vm::loadMore,
        onPickSurprise = vm::pickSurprise,
        onOpenTitle = onOpenTitle
    )
}

@Composable
fun TvBrowseContent(
    state: BrowseUiState,
    onApplyFilter: ((BrowseFilter) -> BrowseFilter) -> Unit,
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onPickSurprise: () -> Unit,
    onOpenTitle: (String) -> Unit
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember(state.items.size) {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= state.items.size - 8 && state.items.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(
                start = metrics.horizontalPadding,
                end = metrics.horizontalPadding,
                top = topBarClearance + 12.dp
            )
    ) {
        // Sleek widescreen Browse Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Browse Catalog (${state.total})",
                    color = Color.White,
                    fontSize = if (metrics.isCompact) 20.sp else 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Filter by category, rating, or sort order with your remote",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 12.sp
                )
            }
            Row(
                modifier = Modifier.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.filter != BrowseFilter()) {
                    OutlinedButton(
                        onClick = onResetFilters,
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))),
                            focusedBorder = Border(BorderStroke(2.dp, Color.White))
                        )
                    ) {
                        Text("Reset")
                    }
                }
                Button(
                    onClick = onPickSurprise,
                    colors = ButtonDefaults.colors(
                        containerColor = ZenflixColors.Primary,
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black
                    ),
                    border = ButtonDefaults.border(
                        focusedBorder = Border(BorderStroke(2.dp, Color.White))
                    )
                ) {
                    Icon(ZenflixIcons.Dice, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Surprise Me", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Grouped Frosted Filter Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zenflixGlass(
                    shape = RoundedCornerShape(14.dp),
                    alpha = 0.72f,
                    borderAlphaTop = 0.20f,
                    borderAlphaBottom = 0.06f
                )
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier.focusGroup(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val filters = listOf(
                    Triple("All", "", ""),
                    Triple("Movies", "movie", ""),
                    Triple("Series", "tv", ""),
                    Triple("Anime", "", "anime"),
                    Triple("K-Drama", "", "kdrama"),
                    Triple("Cartoons", "", "cartoons")
                )
                items(filters) { (label, t, c) ->
                    TvGlassChip(
                        label = label,
                        selected = state.filter.type == t && state.filter.cat == c,
                        onClick = { onApplyFilter { it.copy(type = t, cat = c) } }
                    )
                }
            }

            LazyRow(
                modifier = Modifier.focusGroup(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    listOf(
                        "popular" to "Popular",
                        "rating" to "Top Rated",
                        "new" to "Newest",
                        "votes" to "Most Voted"
                    )
                ) { (s, label) ->
                    TvGlassChip(
                        label = label,
                        selected = state.filter.sort == s,
                        onClick = { onApplyFilter { it.copy(sort = s) } }
                    )
                }
                items(listOf("" to "Any ★", "7" to "7+ ★", "8" to "8+ ★")) { (rating, label) ->
                    TvGlassChip(
                        label = label,
                        selected = state.filter.minRating == rating,
                        onClick = { onApplyFilter { it.copy(minRating = rating) } }
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.isLoading && state.items.isEmpty()) {
            TvPosterGridSkeleton(metrics = metrics)
        } else if (state.error != null && state.items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.error ?: "Could not load catalog", color = Color.White, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onResetFilters) { Text("Retry") }
            }
        } else if (state.items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No titles match these filters", color = ZenflixColors.OnSurfaceMuted, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onResetFilters) { Text("Reset Filters") }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(metrics.gridMinCellWidth),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp)
            ) {
                items(state.items, key = { it.id }) { card ->
                    TvFocusPosterCard(
                        card = card,
                        fillWidth = true,
                        onClick = { onOpenTitle(card.id) }
                    )
                }
                if (state.isLoadingMore) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = ZenflixColors.Primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvSearchScreen(
    vm: SearchViewModel,
    onOpenTitle: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val recents by vm.recentSearches.collectAsStateWithLifecycle()

    TvSearchContent(
        state = state,
        recentSearches = recents,
        onQueryChange = vm::onQueryChange,
        onUpdateFilter = vm::updateFilter,
        onResetFilters = vm::resetFilters,
        onOpenTitle = { id ->
            vm.commitSearch(state.query)
            onOpenTitle(id)
        }
    )
}

@Composable
fun TvSearchContent(
    state: SearchUiState,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onResetFilters: () -> Unit,
    onOpenTitle: (String) -> Unit
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val focusManager = LocalFocusManager.current
    val firstFilterFocus = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    val displayed = state.displayedResults

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(
                start = metrics.horizontalPadding,
                end = metrics.horizontalPadding,
                top = topBarClearance + 14.dp
            )
    ) {
        // Frosted-Glass Widescreen Search Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .zenflixGlass(
                        shape = RoundedCornerShape(14.dp),
                        alpha = 0.82f,
                        borderAlphaTop = if (searchFocused) 0.55f else 0.24f,
                        borderAlphaBottom = if (searchFocused) 0.30f else 0.08f,
                        borderWidthDp = if (searchFocused) 1.5f else 1.0f
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = ZenflixIcons.Search,
                    contentDescription = null,
                    tint = if (searchFocused) Color.White else ZenflixColors.OnSurfaceMuted,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(ZenflixColors.Secondary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            runCatching { firstFilterFocus.requestFocus() }
                                .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                        }
                    ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (state.query.isEmpty()) {
                                Text(
                                    text = "Search movies, TV, anime, cast...",
                                    color = ZenflixColors.OnSurfaceMuted,
                                    fontSize = 15.sp
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { searchFocused = it.isFocused }
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                            ) {
                                val focused = runCatching { firstFilterFocus.requestFocus(); true }.getOrDefault(false)
                                if (!focused) focusManager.moveFocus(FocusDirection.Down)
                                true
                            } else {
                                false
                            }
                        }
                )
                if (state.query.isNotEmpty()) {
                    Surface(
                        onClick = { onQueryChange("") },
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            focusedContainerColor = ZenflixColors.Primary
                        )
                    ) {
                        Icon(
                            imageVector = ZenflixIcons.Close,
                            contentDescription = "Clear",
                            tint = Color.White,
                            modifier = Modifier.padding(6.dp).size(16.dp)
                        )
                    }
                }
            }
            if (!state.filter.isDefault) {
                OutlinedButton(
                    onClick = onResetFilters,
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ZenflixColors.Primary.copy(alpha = 0.25f),
                        contentColor = Color.White,
                        focusedContainerColor = ZenflixColors.Primary,
                        focusedContentColor = Color.White
                    ),
                    border = OutlinedButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, ZenflixColors.Primary)),
                        focusedBorder = Border(BorderStroke(2.dp, Color.White))
                    )
                ) {
                    Text("Reset (${state.filter.activeCount})")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Grouped Frosted Filter Pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .zenflixGlass(
                    shape = RoundedCornerShape(14.dp),
                    alpha = 0.70f,
                    borderAlphaTop = 0.18f,
                    borderAlphaBottom = 0.06f
                )
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier.focusGroup(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(SearchMediaType.entries) { idx, mediaType ->
                    TvGlassChip(
                        label = mediaType.label,
                        selected = state.filter.type == mediaType,
                        onClick = { onUpdateFilter { it.copy(type = mediaType) } },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFilterFocus) else Modifier
                    )
                }
                item {
                    TvGlassChip(
                        label = "4K UHD",
                        selected = state.filter.uhdOnly,
                        onClick = { onUpdateFilter { it.copy(uhdOnly = !it.uhdOnly) } }
                    )
                }
                item {
                    TvGlassChip(
                        label = "7+ ★",
                        selected = state.filter.minRating == 7.0,
                        onClick = {
                            onUpdateFilter {
                                it.copy(minRating = if (it.minRating == 7.0) null else 7.0)
                            }
                        }
                    )
                }
                item {
                    TvGlassChip(
                        label = "Playable",
                        selected = state.filter.playableOnly,
                        onClick = { onUpdateFilter { it.copy(playableOnly = !it.playableOnly) } }
                    )
                }
                items(SearchYearRange.entries.filter { it != SearchYearRange.ANY }) { yr ->
                    TvGlassChip(
                        label = yr.label,
                        selected = state.filter.yearRange == yr,
                        onClick = {
                            onUpdateFilter {
                                it.copy(yearRange = if (it.yearRange == yr) SearchYearRange.ANY else yr)
                            }
                        }
                    )
                }
            }

            LazyRow(
                modifier = Modifier.focusGroup(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(SearchSort.entries) { sortOpt ->
                    TvGlassChip(
                        label = "Sort: ${sortOpt.label}",
                        selected = state.filter.sort == sortOpt,
                        onClick = { onUpdateFilter { it.copy(sort = sortOpt) } }
                    )
                }
                item {
                    TvGlassChip(
                        label = "All Genres",
                        selected = state.filter.genre.isBlank(),
                        onClick = { onUpdateFilter { it.copy(genre = "") } }
                    )
                }
                items(state.availableGenres) { genre ->
                    TvGlassChip(
                        label = genre,
                        selected = state.filter.genre.equals(genre, ignoreCase = true),
                        onClick = {
                            onUpdateFilter {
                                it.copy(genre = if (it.genre.equals(genre, ignoreCase = true)) "" else genre)
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.query.trim().length < 2) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(16.dp),
                        alpha = 0.68f
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (recentSearches.isNotEmpty()) {
                    Text(
                        text = "Recent Searches",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(recentSearches) { recent ->
                            TvGlassChip(
                                label = recent,
                                selected = false,
                                onClick = { onQueryChange(recent) },
                                leadingIcon = ZenflixIcons.Search
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Type at least 2 characters or select a recent search to browse results.",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            val summary = if (!state.filter.isDefault && state.rawDisplayedCount > 0) {
                "${displayed.size} of ${state.rawDisplayedCount} matches"
            } else {
                "${displayed.size} results"
            }
            Text(summary, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))

            if (state.isSearching && displayed.isEmpty()) {
                TvPosterGridSkeleton(metrics = metrics)
            } else if (displayed.isEmpty()) {
                val resetFocus = remember { FocusRequester() }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (state.rawDisplayedCount > 0 && !state.filter.isDefault) {
                            "No titles match the active search filters"
                        } else {
                            "No results found"
                        },
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 16.sp
                    )
                    if (!state.filter.isDefault) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onResetFilters,
                            colors = ButtonDefaults.colors(containerColor = ZenflixColors.Primary, contentColor = Color.White),
                            modifier = Modifier.focusRequester(resetFocus)
                        ) {
                            Text("Reset Filters", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(metrics.gridMinCellWidth),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp)
                ) {
                    items(displayed, key = { it.id }) { card ->
                        TvFocusPosterCard(
                            card = card,
                            fillWidth = true,
                            onClick = { onOpenTitle(card.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvTonightAndLibraryScreen(
    tonightVm: TonightViewModel,
    libraryVm: LibraryViewModel,
    onOpenTitle: (String) -> Unit,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdates: () -> Unit = {}
) {
    val tState by tonightVm.uiState.collectAsStateWithLifecycle()
    val lState by libraryVm.uiState.collectAsStateWithLifecycle()
    TvTonightAndLibraryContent(
        tonightState = tState,
        libraryState = lState,
        onSelectMood = tonightVm::setMood,
        onSelectMaxMinutes = tonightVm::setMaxMinutes,
        onRollPicks = tonightVm::rollPicks,
        onSwitchProfile = libraryVm::switchProfile,
        onSetLiteMode = libraryVm::setLiteMode,
        onOpenTitle = onOpenTitle,
        updateState = updateState,
        onCheckUpdates = onCheckUpdates
    )
}

@Composable
fun TvTonightAndLibraryContent(
    tonightState: TonightUiState,
    libraryState: LibraryUiState,
    onSelectMood: (String) -> Unit,
    onSelectMaxMinutes: (Int?) -> Unit,
    onRollPicks: () -> Unit,
    onSwitchProfile: (String) -> Unit,
    onSetLiteMode: (LiteGraphicsMode) -> Unit,
    onOpenTitle: (String) -> Unit,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdates: () -> Unit = {}
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(
            start = metrics.horizontalPadding,
            end = metrics.horizontalPadding,
            top = topBarClearance + 14.dp,
            bottom = 44.dp
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Index 0: Tonight Picker Widescreen Panel
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.78f,
                        borderAlphaTop = 0.24f,
                        borderAlphaBottom = 0.06f
                    )
                    .padding(vertical = 20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Tonight Picker",
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 20.sp else 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick a vibe & max runtime, then spin 5 tailored recommendations",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 12.sp
                        )
                    }
                    Button(
                        onClick = onRollPicks,
                        colors = ButtonDefaults.colors(
                            containerColor = ZenflixColors.Primary,
                            contentColor = Color.White,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black
                        ),
                        border = ButtonDefaults.border(
                            focusedBorder = Border(BorderStroke(2.dp, Color.White))
                        )
                    ) {
                        Icon(ZenflixIcons.Dice, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Spin 5 Picks", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(14.dp))

                LazyRow(
                    modifier = Modifier.focusGroup(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val moods = listOf(
                        "" to "Any Mood",
                        "feel-good" to "Feel-good",
                        "mind-bending" to "Mind-bending",
                        "dark" to "Dark",
                        "fast" to "Fast-paced",
                        "comedy" to "Comedy",
                        "family" to "Family"
                    )
                    items(moods) { (key, label) ->
                        TvGlassChip(
                            label = label,
                            selected = tonightState.mood == key,
                            onClick = { onSelectMood(key) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyRow(
                    modifier = Modifier.focusGroup(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(listOf(null to "Any Length", 90 to "≤90m", 120 to "≤2h")) { (mins, label) ->
                        TvGlassChip(
                            label = label,
                            selected = tonightState.maxMinutes == mins,
                            onClick = { onSelectMaxMinutes(mins) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (tonightState.picks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .background(ZenflixColors.SurfaceCard.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .padding(vertical = 22.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (tonightState.isLoading) "Picking titles for tonight..." else "Press Spin 5 Picks for suggestions.",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyRow(
                        modifier = Modifier.focusGroup(),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(tonightState.picks, key = { it.id }) { card ->
                            TvFocusPosterCard(
                                card = card,
                                widthDp = metrics.posterWidth,
                                onClick = { onOpenTitle(card.id) }
                            )
                        }
                    }
                }
            }
        }

        // Index 1: Profiles Glass Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.74f
                    )
                    .padding(20.dp)
            ) {
                Text(
                    text = "Profiles (${libraryState.profiles.size}/5) — Active: ${libraryState.activeProfile.name}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(libraryState.profiles, key = { it.id }) { p ->
                        val isActive = p.id == libraryState.activeProfile.id
                        val avatarColor = profileAvatarColor(p)
                        Surface(
                            onClick = { onSwitchProfile(p.id) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isActive) ZenflixColors.SurfaceElevated else ZenflixColors.SurfaceCard,
                                contentColor = Color.White,
                                focusedContainerColor = ZenflixColors.SurfaceElevated,
                                focusedContentColor = Color.White
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) ZenflixColors.Primary else Color.White.copy(alpha = 0.14f)
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, Color.White))
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .zenflixGlass(
                                            shape = CircleShape,
                                            alpha = 0.96f,
                                            borderAlphaTop = 0.30f,
                                            borderAlphaBottom = 0.08f,
                                            baseColor = avatarColor
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = p.name.take(1).uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (p.isKids) "${p.name} (Kids)" else p.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (isActive) {
                                        Text(
                                            text = "Active",
                                            color = ZenflixColors.Secondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Index 2: Saved Library Rail
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.74f
                    )
                    .padding(20.dp)
            ) {
                Text(
                    text = "Saved Library (${libraryState.libraryItems.size})",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                if (libraryState.libraryItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ZenflixColors.SurfaceCard.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .padding(vertical = 20.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No saved titles yet — open any title and select Add to Library.",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyRow(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(libraryState.libraryItems, key = { it.titleId }) { entry ->
                            entry.titleSnapshot?.let { card ->
                                TvFocusPosterCard(
                                    card = card,
                                    widthDp = metrics.posterWidth,
                                    onClick = { onOpenTitle(card.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Index 3: TV Performance Mode
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.74f
                    )
                    .padding(20.dp)
            ) {
                Text(
                    text = "TV Performance Mode",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(LiteGraphicsMode.entries) { mode ->
                        TvGlassChip(
                            label = mode.label,
                            selected = libraryState.settings.liteGraphicsMode == mode,
                            onClick = { onSetLiteMode(mode) }
                        )
                    }
                }
            }
        }

        // Index 4: App Version & Updates
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.74f
                    )
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "App Version: v${updateState.currentVersion}",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    updateState.statusText?.let { status ->
                        Spacer(Modifier.height(4.dp))
                        Text(status, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                    }
                }
                Button(
                    onClick = onCheckUpdates,
                    enabled = !updateState.isChecking,
                    colors = ButtonDefaults.colors(
                        containerColor = ZenflixColors.SurfaceElevated,
                        contentColor = Color.White,
                        focusedContainerColor = ZenflixColors.Primary,
                        focusedContentColor = Color.White
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))),
                        focusedBorder = Border(BorderStroke(2.dp, Color.White))
                    )
                ) {
                    Text(if (updateState.isChecking) "Checking..." else "Check for Updates")
                }
            }
        }
    }
}
