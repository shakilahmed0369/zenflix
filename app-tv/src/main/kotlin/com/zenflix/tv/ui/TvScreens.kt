package com.zenflix.tv.ui

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.TitleCard
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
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

@Immutable
data class TvMetrics(
    val isCompact: Boolean,
    val horizontalPadding: Dp,
    val heroHeight: Dp,
    val detailHeroHeight: Dp,
    val heroContentMaxWidth: Dp,
    val posterWidth: Dp,
    val gridMinCellWidth: Dp
)

@Composable
fun rememberTvMetrics(configuration: Configuration = LocalConfiguration.current): TvMetrics {
    val w = configuration.screenWidthDp
    val h = configuration.screenHeightDp
    return remember(w, h) {
        val compact = w < 860 || h < 480
        val ultraWide = w >= 1120
        TvMetrics(
            isCompact = compact,
            horizontalPadding = when {
                w < 740 -> 28.dp
                ultraWide -> 56.dp
                else -> 48.dp
            },
            heroHeight = when {
                h < 420 -> 220.dp
                h < 500 -> 280.dp
                else -> 340.dp
            },
            detailHeroHeight = when {
                h < 420 -> 230.dp
                h < 500 -> 300.dp
                else -> 360.dp
            },
            heroContentMaxWidth = if (compact) 420.dp else 560.dp,
            posterWidth = when {
                w < 740 -> 122.dp
                ultraWide -> 152.dp
                else -> 142.dp
            },
            gridMinCellWidth = when {
                w < 740 -> 126.dp
                ultraWide -> 154.dp
                else -> 146.dp
            }
        )
    }
}

@Composable
fun TvFocusPosterCard(
    card: TitleCard,
    onClick: () -> Unit,
    rankNumber: Int? = null,
    widthDp: Dp = 142.dp,
    modifier: Modifier = Modifier
) {
    val posterUrl = ImageUrlResolver.resolvePoster(card.poster, 360)
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
        scale = CardDefaults.scale(focusedScale = 1.07f),
        border = CardDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        colors = CardDefaults.colors(containerColor = ZenflixColors.SurfaceCard),
        modifier = modifier.width(widthDp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
            ) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (card.isUhd) {
                    BadgePill(
                        "4K",
                        containerColor = Color.Black.copy(alpha = 0.75f),
                        textColor = ZenflixColors.Secondary,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    )
                }
                if (rankNumber != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(topEnd = 8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("#$rankNumber", color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    }
                }
            }
            Column(Modifier.padding(8.dp)) {
                Text(
                    text = card.title,
                    color = ZenflixColors.OnSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    card.year.takeIf { it > 0 }?.toString(),
                    card.rating?.let { "★ %.1f".format(it) }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(sub, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                }
            }
        }
    }
}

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

@Composable
fun TvHomeContent(
    state: HomeUiState,
    onRetry: () -> Unit,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit
) {
    val isLite = LocalLiteMode.current
    val metrics = rememberTvMetrics()

    if (state.isLoading && state.rails.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ZenflixColors.Primary)
        }
        return
    }

    if (state.error != null && state.rails.isEmpty() && state.heroItems.isEmpty()) {
        val retryFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ZenflixColors.Background)
                .padding(metrics.horizontalPadding),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.error ?: "Could not load catalog", color = Color.White, fontSize = 16.sp)
            Spacer(Modifier.height(14.dp))
            Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) {
                Text("Retry")
            }
        }
        return
    }

    val heroPlayFocus = remember { FocusRequester() }
    val hero = state.heroItems.firstOrNull()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        // 10-foot Hero Spotlight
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isLite) {
                                    Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.9f), 0.7f to Color.Transparent)
                                } else {
                                    Brush.horizontalGradient(0f to ZenflixColors.Background, 0.75f to Color.Transparent)
                                }
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to ZenflixColors.Background))
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = metrics.horizontalPadding, vertical = 20.dp)
                            .widthIn(max = metrics.heroContentMaxWidth)
                    ) {
                        if (logoUrl != null) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = hero.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .height(if (metrics.isCompact) 54.dp else 74.dp)
                                    .width(if (metrics.isCompact) 210.dp else 280.dp)
                            )
                        } else {
                            Text(
                                hero.title,
                                color = Color.White,
                                fontSize = if (metrics.isCompact) 24.sp else 32.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = listOfNotNull(
                                hero.year.takeIf { it > 0 }?.toString(),
                                hero.genres.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                                hero.rating?.let { "★ %.1f".format(it) }
                            ).joinToString("  •  "),
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = if (metrics.isCompact) 12.sp else 14.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Button(
                                onClick = {
                                    onPlayTitle(hero.id, if (hero.isSeries) 1 else null, if (hero.isSeries) 1 else null)
                                },
                                colors = ButtonDefaults.colors(containerColor = accent, contentColor = Color.Black),
                                modifier = Modifier.focusRequester(heroPlayFocus)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Play", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { onOpenTitle(hero.id) }) {
                                Text("More Info")
                            }
                        }
                    }
                }
            }
        }

        // Continue Watching Rail
        if (state.continueWatching.isNotEmpty()) {
            item(key = "tv_cw") {
                Column(Modifier.padding(top = 12.dp)) {
                    Text(
                        "Continue Watching",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        items(state.continueWatching, key = { "${it.titleId}_${it.episodeKey}" }) { cw ->
                            val card = cw.titleSnapshot ?: return@items
                            val img = ImageUrlResolver.resolveBackdrop(card.backdrop, 480)
                                ?: ImageUrlResolver.resolvePoster(card.poster, 360)
                            Card(
                                onClick = { onOpenTitle(cw.titleId) },
                                scale = CardDefaults.scale(focusedScale = 1.07f),
                                border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                                colors = CardDefaults.colors(containerColor = ZenflixColors.SurfaceCard),
                                modifier = Modifier.width(if (metrics.isCompact) 200.dp else 240.dp)
                            ) {
                                Column {
                                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                        AsyncImage(model = img, contentDescription = card.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        LinearProgressIndicator(
                                            progress = { cw.progressFraction },
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp)
                                        )
                                    }
                                    Column(Modifier.padding(10.dp)) {
                                        Text(card.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${if (cw.episodeKey == "m") "Movie" else cw.episodeKey.uppercase()} · ${cw.remainingMinutes}m left",
                                            color = ZenflixColors.Secondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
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

@Composable
private fun TvHomeRailSection(rail: HomeRail, metrics: TvMetrics, onOpenTitle: (String) -> Unit) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(
            text = rail.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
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

@OptIn(ExperimentalTvMaterial3Api::class)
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

@OptIn(ExperimentalTvMaterial3Api::class)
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
            .padding(horizontal = metrics.horizontalPadding, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Browse Catalog (${state.total})",
                color = Color.White,
                fontSize = if (metrics.isCompact) 18.sp else 22.sp,
                fontWeight = FontWeight.Bold
            )
            Button(onClick = onPickSurprise) {
                Icon(Icons.Filled.Casino, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Surprise Me")
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(
            modifier = Modifier.focusGroup(),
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
                FilterChip(
                    selected = state.filter.type == t && state.filter.cat == c,
                    onClick = { onApplyFilter { it.copy(type = t, cat = c) } },
                    content = { Text(label) }
                )
            }
            items(listOf("popular" to "Popular", "rating" to "Top Rated", "new" to "Newest")) { (s, label) ->
                FilterChip(
                    selected = state.filter.sort == s,
                    onClick = { onApplyFilter { it.copy(sort = s) } },
                    content = { Text(label) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.isLoading && state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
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
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                items(state.items, key = { it.id }) { card ->
                    TvFocusPosterCard(
                        card = card,
                        widthDp = metrics.posterWidth,
                        onClick = { onOpenTitle(card.id) }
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
}

@OptIn(ExperimentalTvMaterial3Api::class)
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

@OptIn(ExperimentalTvMaterial3Api::class)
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
    val focusManager = LocalFocusManager.current
    val firstFilterFocus = remember { FocusRequester() }
    val displayed = state.displayedResults

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(horizontal = metrics.horizontalPadding, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search movies, TV, anime, cast...") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        runCatching { firstFilterFocus.requestFocus() }
                            .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                    }
                ),
                modifier = Modifier
                    .weight(1f)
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
            if (!state.filter.isDefault) {
                OutlinedButton(onClick = onResetFilters) {
                    Text("Reset (${state.filter.activeCount})")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(
            modifier = Modifier.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(SearchMediaType.entries) { idx, mediaType ->
                FilterChip(
                    selected = state.filter.type == mediaType,
                    onClick = { onUpdateFilter { it.copy(type = mediaType) } },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFilterFocus) else Modifier,
                    content = { Text(mediaType.label) }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.uhdOnly,
                    onClick = { onUpdateFilter { it.copy(uhdOnly = !it.uhdOnly) } },
                    content = { Text("4K UHD") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.minRating == 7.0,
                    onClick = {
                        onUpdateFilter {
                            it.copy(minRating = if (it.minRating == 7.0) null else 7.0)
                        }
                    },
                    content = { Text("7+ ★") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.playableOnly,
                    onClick = { onUpdateFilter { it.copy(playableOnly = !it.playableOnly) } },
                    content = { Text("Playable") }
                )
            }
            items(SearchYearRange.entries.filter { it != SearchYearRange.ANY }) { yr ->
                FilterChip(
                    selected = state.filter.yearRange == yr,
                    onClick = {
                        onUpdateFilter {
                            it.copy(yearRange = if (it.yearRange == yr) SearchYearRange.ANY else yr)
                        }
                    },
                    content = { Text(yr.label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyRow(
            modifier = Modifier.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(SearchSort.entries) { sortOpt ->
                FilterChip(
                    selected = state.filter.sort == sortOpt,
                    onClick = { onUpdateFilter { it.copy(sort = sortOpt) } },
                    content = { Text("Sort: ${sortOpt.label}") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.genre.isBlank(),
                    onClick = { onUpdateFilter { it.copy(genre = "") } },
                    content = { Text("All Genres") }
                )
            }
            items(state.availableGenres) { genre ->
                FilterChip(
                    selected = state.filter.genre.equals(genre, ignoreCase = true),
                    onClick = {
                        onUpdateFilter {
                            it.copy(genre = if (it.genre.equals(genre, ignoreCase = true)) "" else genre)
                        }
                    },
                    content = { Text(genre) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        if (state.query.trim().length < 2) {
            if (recentSearches.isNotEmpty()) {
                Text("Recent Searches", color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentSearches) { recent ->
                        FilterChip(
                            selected = false,
                            onClick = { onQueryChange(recent) },
                            content = { Text(recent) }
                        )
                    }
                }
            } else {
                Text(
                    "Type at least 2 characters or select a recent search to browse results.",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 14.sp
                )
            }
        } else {
            val summary = if (!state.filter.isDefault && state.rawDisplayedCount > 0) {
                "${displayed.size} of ${state.rawDisplayedCount} matches"
            } else {
                "${displayed.size} results"
            }
            Text(summary, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))

            if (state.isSearching && displayed.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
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
                        Button(onClick = onResetFilters, modifier = Modifier.focusRequester(resetFocus)) {
                            Text("Reset Filters")
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(metrics.gridMinCellWidth),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    items(displayed, key = { it.id }) { card ->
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

@OptIn(ExperimentalTvMaterial3Api::class)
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

@OptIn(ExperimentalTvMaterial3Api::class)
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tonight Picker", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Button(onClick = onRollPicks) { Text("Spin 5 Picks") }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(
                modifier = Modifier.focusGroup(),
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
                    FilterChip(
                        selected = tonightState.mood == key,
                        onClick = { onSelectMood(key) },
                        content = { Text(label) }
                    )
                }
                items(listOf(null to "Any Length", 90 to "≤90m", 120 to "≤2h")) { (mins, label) ->
                    FilterChip(
                        selected = tonightState.maxMinutes == mins,
                        onClick = { onSelectMaxMinutes(mins) },
                        content = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (tonightState.picks.isEmpty()) {
                Text(
                    text = if (tonightState.isLoading) "Picking titles for tonight..." else "Press Spin 5 Picks for suggestions.",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 14.sp
                )
            } else {
                LazyRow(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(tonightState.picks, key = { it.id }) { card ->
                        TvFocusPosterCard(card = card, widthDp = metrics.posterWidth, onClick = { onOpenTitle(card.id) })
                    }
                }
            }
        }

        item {
            Text("Profiles (${libraryState.profiles.size}/5) — Active: ${libraryState.activeProfile.name}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(
                modifier = Modifier.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(libraryState.profiles, key = { it.id }) { p ->
                    FilterChip(
                        selected = p.id == libraryState.activeProfile.id,
                        onClick = { onSwitchProfile(p.id) },
                        content = { Text(if (p.isKids) "${p.name} (Kids)" else p.name) }
                    )
                }
            }
        }

        item {
            Text("Saved Library (${libraryState.libraryItems.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (libraryState.libraryItems.isEmpty()) {
                Text("No saved titles yet — open any title and select Add to Library.", color = ZenflixColors.OnSurfaceMuted, fontSize = 14.sp)
            } else {
                LazyRow(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(libraryState.libraryItems, key = { it.titleId }) { entry ->
                        entry.titleSnapshot?.let { card ->
                            TvFocusPosterCard(card = card, widthDp = metrics.posterWidth, onClick = { onOpenTitle(card.id) })
                        }
                    }
                }
            }
        }

        item {
            Text("TV Performance Mode", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(
                modifier = Modifier.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(LiteGraphicsMode.entries) { mode ->
                    FilterChip(
                        selected = libraryState.settings.liteGraphicsMode == mode,
                        onClick = { onSetLiteMode(mode) },
                        content = { Text(mode.label) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "App Version: v${updateState.currentVersion}",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    updateState.statusText?.let { status ->
                        Text(status, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                    }
                }
                Button(
                    onClick = onCheckUpdates,
                    enabled = !updateState.isChecking
                ) {
                    Text(if (updateState.isChecking) "Checking..." else "Check for Updates")
                }
            }
        }
    }
}
